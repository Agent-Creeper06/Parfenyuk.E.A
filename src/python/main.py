#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Процедурная реализация аналитического этапа учебной практики (КТ2).

Программа реализует автоматизируемые операции бизнес-процесса
«Проведение практического учебного занятия ... с использованием VR-тренажёра»
и два алгоритма оценивания попытки:
  1) analyze_sequence() — проверка последовательности и расчёт времени, O(n log n);
  2) score_criteria()   — расчёт оценок по критериям с вложенным циклом, O(n * m).

Стиль — процедурный: только функции и стандартные структуры данных
(dict, list, tuple, set); собственных классов нет.
Язык и версия: Python 3.12. Зависимости: только стандартная библиотека.
"""

import argparse
import csv
import sys
from datetime import datetime
from pathlib import Path

# Константы (не изменяемые глобальные структуры)
WEIGHT_SUM_TOLERANCE = 1e-6
PASSED_SCORE_LIMIT = 100.0
RECOMMENDATION_PRIORITY = {
    "sequence": 1,
    "safety_events": 1,
    "time_limit": 2,
    "accuracy": 3,
}


def read_csv_file(path):
    """Прочитать CSV-файл в список словарей (все значения — строки)."""
    with open(path, "r", encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def parse_bool(value):
    """Преобразовать строковое значение CSV в bool."""
    return str(value).strip().lower() in ("true", "1", "yes", "да")


def parse_optional_float(value):
    """Преобразовать значение в float или вернуть None для пустой строки."""
    text = str(value).strip()
    if text == "":
        return None
    return float(text)


def load_data(data_dir):
    """Загрузить все таблицы логической модели из CSV-файлов в память."""
    data_dir = Path(data_dir)
    required_files = (
        "instructors.csv", "trainees.csv", "scenarios.csv", "scenario_steps.csv",
        "criteria.csv", "scenario_criteria.csv", "equipment.csv", "sessions.csv",
        "equipment_checks.csv", "attempts.csv", "action_events.csv",
    )
    for file_name in required_files:
        if not (data_dir / file_name).is_file():
            raise FileNotFoundError("Не найден файл данных: " + str(data_dir / file_name))

    data = {}
    data["instructors"] = {
        row["instructor_id"]: row
        for row in read_csv_file(data_dir / "instructors.csv")
    }
    data["trainees"] = {
        row["trainee_id"]: row
        for row in read_csv_file(data_dir / "trainees.csv")
    }
    data["scenarios"] = {
        row["scenario_id"]: row
        for row in read_csv_file(data_dir / "scenarios.csv")
    }
    data["criteria"] = {
        row["criterion_code"]: {
            "criterion_code": row["criterion_code"],
            "name": row["name"],
            "rule_type": row["rule_type"],
            "unit": row["unit"],
            "penalty_per_unit": float(row["penalty_per_unit"]),
        }
        for row in read_csv_file(data_dir / "criteria.csv")
    }
    data["equipment"] = {
        row["equipment_id"]: row
        for row in read_csv_file(data_dir / "equipment.csv")
    }
    data["sessions"] = {
        row["session_id"]: row
        for row in read_csv_file(data_dir / "sessions.csv")
    }
    data["scenario_steps"] = []
    for row in read_csv_file(data_dir / "scenario_steps.csv"):
        data["scenario_steps"].append({
            "scenario_id": row["scenario_id"],
            "step_no": int(row["step_no"]),
            "action_code": row["action_code"],
            "title": row["title"],
        })
    data["scenario_criteria"] = []
    for row in read_csv_file(data_dir / "scenario_criteria.csv"):
        data["scenario_criteria"].append({
            "scenario_id": row["scenario_id"],
            "criterion_code": row["criterion_code"],
            "weight": float(row["weight"]),
            "threshold_value": float(row["threshold_value"]),
            "sort_order": int(row["sort_order"]),
        })
    data["equipment_checks"] = read_csv_file(data_dir / "equipment_checks.csv")
    data["attempts"] = {
        row["attempt_id"]: row
        for row in read_csv_file(data_dir / "attempts.csv")
    }
    data["action_events"] = []
    for row in read_csv_file(data_dir / "action_events.csv"):
        data["action_events"].append({
            "action_id": row["action_id"],
            "attempt_id": row["attempt_id"],
            "event_no": int(row["event_no"]),
            "event_time_sec": float(row["event_time_sec"]),
            "action_code": row["action_code"],
            "collision": parse_bool(row["collision"]),
            "zone_violation": parse_bool(row["zone_violation"]),
            "target_error_m": parse_optional_float(row["target_error_m"]),
        })
    return data


def load_scenario(scenario_id, data):
    """Операция 2. Загрузить сценарий упражнения и проверить его целостность."""
    scenario_row = data["scenarios"].get(scenario_id)
    if scenario_row is None:
        raise ValueError("Сценарий не найден: " + str(scenario_id))

    steps = sorted(
        (step for step in data["scenario_steps"] if step["scenario_id"] == scenario_id),
        key=lambda step: step["step_no"],
    )
    if not steps:
        raise ValueError("В сценарии отсутствуют шаги: " + str(scenario_id))

    criteria = []
    links = sorted(
        (link for link in data["scenario_criteria"] if link["scenario_id"] == scenario_id),
        key=lambda link: link["sort_order"],
    )
    if not links:
        raise ValueError("Для сценария не заданы критерии оценки: " + str(scenario_id))
    for link in links:
        criterion = data["criteria"].get(link["criterion_code"])
        if criterion is None:
            raise ValueError("Критерий не найден: " + str(link["criterion_code"]))
        criteria.append({
            "criterion_code": criterion["criterion_code"],
            "name": criterion["name"],
            "rule_type": criterion["rule_type"],
            "unit": criterion["unit"],
            "penalty_per_unit": criterion["penalty_per_unit"],
            "weight": link["weight"],
            "threshold_value": link["threshold_value"],
            "sort_order": link["sort_order"],
        })

    weight_sum = sum(item["weight"] for item in criteria)
    if abs(weight_sum - 1.0) > WEIGHT_SUM_TOLERANCE:
        raise ValueError("Сумма весов критериев сценария не равна 1.0: " + str(weight_sum))

    supported_rules = {"sequence", "time_limit", "safety_events", "accuracy"}
    for item in criteria:
        if item["rule_type"] not in supported_rules:
            raise ValueError("Неподдерживаемый тип правила критерия: " + item["rule_type"])

    return {
        "scenario_id": scenario_row["scenario_id"],
        "title": scenario_row["title"],
        "machine_type": scenario_row["machine_type"],
        "difficulty_level": scenario_row["difficulty_level"],
        "passing_score": float(scenario_row["passing_score"]),
        "steps": steps,
        "criteria": criteria,
    }


def check_equipment(session, equipment_checks, equipment):
    """Операция 1. Проверить готовность VR-оборудования.

    Возвращает список проблем. Пустой список означает, что оборудование готово.
    """
    session_checks = [
        check for check in equipment_checks
        if check["session_id"] == session["session_id"]
    ]
    issues = []
    if not session_checks:
        issues.append("Проверки оборудования отсутствуют")
        return issues
    for check in session_checks:
        item = equipment.get(check["equipment_id"])
        if item is None:
            issues.append("Оборудование не найдено: " + str(check["equipment_id"]))
            continue
        if check["result"].strip().lower() != "passed":
            result_text = check["result"].strip() or "нет результата"
            issues.append(
                "Проверка " + check["check_id"] + " (" + item["name"] + ") не пройдена: " + result_text
            )
        if item["status"].strip().lower() != "исправно":
            issues.append(
                "Оборудование " + item["equipment_id"] + " (" + item["name"] + ") неисправно: " + item["status"]
            )
    return issues


def register_actions(raw_events):
    """Операция 3. Зарегистрировать действия обучающегося.

    Проверяет корректность событий, присваивает порядковые номера и
    приводит значения к нужным типам. Возвращает новый список событий.
    """
    if not isinstance(raw_events, list):
        raise ValueError("Список действий должен быть списком")
    if not raw_events:
        return []

    registered = []
    for index, event in enumerate(raw_events, start=1):
        action_code = str(event.get("action_code", "")).strip()
        if not action_code:
            raise ValueError("Не указан код действия в событии " + str(index))

        try:
            event_time = float(event.get("event_time_sec"))
        except (TypeError, ValueError):
            raise ValueError("Некорректное время события " + str(index))
        if event_time < 0:
            raise ValueError("Отрицательное время события " + str(index))

        target_error = event.get("target_error_m")
        if target_error is not None:
            try:
                target_error = float(target_error)
            except (TypeError, ValueError):
                raise ValueError("Некорректная ошибка позиционирования в событии " + str(index))
            if target_error < 0:
                raise ValueError("Отрицательная ошибка позиционирования в событии " + str(index))

        registered.append({
            "action_id": str(event.get("action_id", "")),
            "attempt_id": str(event.get("attempt_id", "")),
            "event_no": index,
            "event_time_sec": event_time,
            "action_code": action_code,
            "collision": bool(event.get("collision", False)),
            "zone_violation": bool(event.get("zone_violation", False)),
            "target_error_m": target_error,
        })
    return registered


def analyze_sequence(events, scenario):
    """Алгоритм 1. Проверка последовательности и расчёт времени. O(n log n).

    n — количество событий (действий) в попытке.
    События копируются и упорядочиваются по времени (Timsort, O(n log n)),
    затем один раз просматриваются (O(n)). Отклонением считается событие,
    не совпавшее с ожидаемым следующим шагом сценария.
    """
    required_actions = [step["action_code"] for step in scenario["steps"]]
    ordered_events = [
        dict(event, sequence_violation=False)
        for event in sorted(events, key=lambda item: (item["event_time_sec"], item["event_no"]))
    ]

    expected_index = 0
    violations = 0
    step_completion_times = []
    for event in ordered_events:
        if (
            expected_index < len(required_actions)
            and event["action_code"] == required_actions[expected_index]
        ):
            expected_index += 1
            step_completion_times.append((
                expected_index,
                event["action_code"],
                event["event_time_sec"],
            ))
        else:
            event["sequence_violation"] = True
            violations += 1

    missed_steps = len(required_actions) - expected_index
    duration_sec = 0.0
    if len(ordered_events) >= 2:
        duration_sec = ordered_events[-1]["event_time_sec"] - ordered_events[0]["event_time_sec"]

    return {
        "ordered_events": ordered_events,
        "violations": violations,
        "missed_steps": missed_steps,
        "sequence_errors": violations + missed_steps,
        "duration_sec": duration_sec,
        "step_completion_times": step_completion_times,
    }


def score_criteria(events, criteria, missed_steps, duration_sec):
    """Алгоритм 2. Расчёт оценок по критериям с вложенным циклом. O(n * m).

    n — количество событий попытки, m — количество критериев сценария.
    Внешний цикл проходит по m критериям, внутренний — по n событиям;
    выбор правила и расчёт выполняются через ветвления if/elif.
    Длительность упражнения берётся из отметок started_at/finished_at (duration_sec),
    а события используются как проверка наличия действий. Пустая попытка не получает
    баллов по критериям time_limit и accuracy.
    """
    results = []
    has_events = bool(events)
    for criterion in criteria:
        rule_type = criterion["rule_type"]
        violations = 0
        incidents = 0
        error_sum = 0.0
        error_count = 0
        event_count = 0

        for event in events:
            event_count += 1
            if rule_type == "sequence":
                if event["sequence_violation"]:
                    violations += 1
            elif rule_type == "time_limit":
                # длительность уже известна из отметок времени попытки
                pass
            elif rule_type == "safety_events":
                if event["collision"] or event["zone_violation"]:
                    incidents += 1
            elif rule_type == "accuracy":
                if event["target_error_m"] is not None:
                    error_sum += event["target_error_m"]
                    error_count += 1

        has_events = event_count > 0
        threshold = float(criterion["threshold_value"])
        if rule_type == "sequence":
            raw_value = float(violations + missed_steps)
            passed = raw_value <= threshold
            if raw_value == 0:
                score = PASSED_SCORE_LIMIT
            else:
                score = max(
                    0.0,
                    PASSED_SCORE_LIMIT - float(criterion["penalty_per_unit"]) * raw_value,
                )
        elif rule_type == "time_limit":
            if has_events:
                raw_value = float(duration_sec)
                passed = raw_value <= threshold
                if raw_value <= threshold or raw_value == 0:
                    score = PASSED_SCORE_LIMIT
                else:
                    score = max(0.0, PASSED_SCORE_LIMIT * threshold / raw_value)
            else:
                raw_value = 0.0
                passed = False
                score = 0.0
        elif rule_type == "safety_events":
            raw_value = float(incidents)
            passed = raw_value <= threshold
            if raw_value == 0:
                score = PASSED_SCORE_LIMIT
            else:
                score = max(
                    0.0,
                    PASSED_SCORE_LIMIT - float(criterion["penalty_per_unit"]) * raw_value,
                )
        else:  # accuracy
            if has_events and error_count > 0:
                raw_value = error_sum / error_count
                passed = raw_value <= threshold
                if raw_value <= threshold or raw_value == 0:
                    score = PASSED_SCORE_LIMIT
                else:
                    score = max(0.0, PASSED_SCORE_LIMIT * threshold / raw_value)
            else:
                raw_value = 0.0
                passed = False
                score = 0.0

        results.append({
            "criterion_code": criterion["criterion_code"],
            "name": criterion["name"],
            "rule_type": rule_type,
            "unit": criterion["unit"],
            "weight": float(criterion["weight"]),
            "threshold_value": threshold,
            "raw_value": round(raw_value, 2),
            "score": round(score, 1),
            "passed": passed,
        })
    return results


def build_recommendations(criteria_results, status="completed", interruption_reason="",
                          equipment_issues=None):
    """Сформировать рекомендации по критериям, не прошедшим порог.

    Текст рекомендации выбирается по типу правила критерия (rule_type), а не по
    его коду, поэтому новый критерий с известным правилом получает корректный текст.
    """
    recommendations = []
    for result in criteria_results:
        if result["passed"]:
            continue
        rule_type = result["rule_type"]
        raw = result["raw_value"]
        threshold = result["threshold_value"]
        if rule_type == "sequence":
            text = (
                "Повторите последовательность этапов упражнения: исправьте нарушения "
                "порядка действий и пропущенные шаги (всего ошибок: {:.0f}).".format(raw)
            )
            priority = 1
        elif rule_type == "safety_events":
            text = (
                "Устраните нарушения ограничений безопасности: зафиксировано инцидентов — {:.0f}."
                .format(raw)
            )
            priority = 1
        elif rule_type == "time_limit":
            if result["score"] <= 0.0 and raw == 0.0:
                text = "Действия в попытке не зарегистрированы: время выполнения упражнения не определено."
            else:
                text = (
                    "Сократите время выполнения упражнения: {:.1f} с при допустимых {:.1f} с."
                    .format(raw, threshold)
                )
            priority = 2
        elif rule_type == "accuracy":
            if result["score"] <= 0.0 and raw == 0.0:
                text = "Действия в попытке не зарегистрированы: точность позиционирования не определена."
            else:
                text = (
                    "Отработайте точность позиционирования ковша: средняя ошибка {:.2f} м "
                    "при допустимых {:.2f} м.".format(raw, threshold)
                )
            priority = 3
        else:
            text = (
                "Отработайте критерий «{}»: значение {:.2f} при допустимом {:.2f}."
                .format(result["name"], raw, threshold)
            )
            priority = RECOMMENDATION_PRIORITY.get(rule_type, 4)
        recommendations.append({
            "criterion_code": result["criterion_code"],
            "priority": priority,
            "text": text,
        })
    if equipment_issues:
        recommendations.append({
            "criterion_code": None,
            "priority": 0,
            "text": (
                "Попытка не допущена: проверка оборудования не пройдена ("
                + "; ".join(equipment_issues)
                + "). Устраните неисправности и повторите упражнение."
            ),
        })
    if str(status).strip().lower() != "completed":
        reason = ""
        if interruption_reason and str(interruption_reason).strip():
            reason = ": " + str(interruption_reason).strip()
        recommendations.append({
            "criterion_code": None,
            "priority": 0,
            "text": (
                "Попытка не завершена (статус: " + str(status) + ")" + reason
                + ". Зачёт не выставлен; выполните упражнение повторно."
            ),
        })
    if not recommendations:
        recommendations.append({
            "criterion_code": None,
            "priority": 4,
            "text": "Упражнение выполнено успешно. Можно перейти к следующему сценарию.",
        })
    recommendations.sort(key=lambda item: item["priority"])
    return recommendations


def attempt_duration_sec(attempt, ordered_events):
    """Длительность попытки по started_at/finished_at; запасной вариант — по событиям."""
    started = str(attempt.get("started_at", "") or "").strip()
    finished = str(attempt.get("finished_at", "") or "").strip()
    if started and finished:
        try:
            start_dt = datetime.fromisoformat(started)
            finish_dt = datetime.fromisoformat(finished)
        except ValueError:
            start_dt = None
            finish_dt = None
        if start_dt is not None and finish_dt is not None:
            seconds = (finish_dt - start_dt).total_seconds()
            if seconds < 0:
                raise ValueError(
                    "Время окончания попытки " + str(attempt.get("attempt_id", "")) + " раньше времени начала"
                )
            return float(seconds)
    if len(ordered_events) >= 2:
        return float(ordered_events[-1]["event_time_sec"] - ordered_events[0]["event_time_sec"])
    return 0.0


def evaluate_attempt(registered_events, scenario, criteria, attempt=None, equipment_issues=None):
    """Операция 4. Оценить выполнение упражнения.

    Вызывает алгоритм 1 (analyze_sequence), затем алгоритм 2 (score_criteria),
    рассчитывает итоговый балл, признак зачёта и рекомендации. Попытка со статусом,
    отличным от completed, и попытка с проблемами оборудования не засчитываются.
    """
    sequence_result = analyze_sequence(registered_events, scenario)
    if attempt is not None:
        duration_sec = attempt_duration_sec(attempt, sequence_result["ordered_events"])
    else:
        duration_sec = sequence_result["duration_sec"]
    sequence_result["duration_sec"] = duration_sec
    criteria_results = score_criteria(
        sequence_result["ordered_events"],
        criteria,
        sequence_result["missed_steps"],
        duration_sec,
    )
    total_score = 0.0
    for criterion, result in zip(criteria, criteria_results):
        total_score += float(criterion["weight"]) * result["score"]
    total_score = round(total_score, 1)
    status = attempt.get("status", "") if attempt is not None else "completed"
    interruption_reason = attempt.get("interruption_reason", "") if attempt is not None else ""
    not_admitted = bool(equipment_issues)
    completed = str(status).strip().lower() == "completed"
    passed = (not not_admitted) and completed and total_score >= float(scenario["passing_score"])
    recommendations = build_recommendations(
        criteria_results, status, interruption_reason, equipment_issues
    )
    return {
        "sequence": sequence_result,
        "criteria_results": criteria_results,
        "total_score": total_score,
        "passed": passed,
        "not_admitted": not_admitted,
        "recommendations": recommendations,
    }


def generate_report(attempt, session, scenario, evaluation, equipment_issues):
    """Операция 5. Сформировать отчёт о попытке (для обучающегося и инструктора)."""
    sequence = evaluation["sequence"]
    lines = []
    lines.append("=== Отчёт о попытке " + attempt["attempt_id"] + " ===")
    lines.append("Сценарий: " + scenario["scenario_id"] + " — " + scenario["title"])
    lines.append("Обучающийся: " + session["trainee"]["full_name"] + " (" + session["trainee"]["group_code"] + ")")
    lines.append("Инструктор: " + session["instructor"]["full_name"])
    if equipment_issues:
        lines.append("Проверка оборудования: выявлены проблемы: " + "; ".join(equipment_issues))
    else:
        lines.append("Проверка оборудования: готово")
    lines.append("Статус попытки: " + ("не допущена" if evaluation.get("not_admitted") else attempt["status"]))
    interruption_reason = str(attempt.get("interruption_reason", "") or "").strip()
    if interruption_reason:
        lines.append("Причина прерывания: " + interruption_reason)
    lines.append("Длительность: {:.1f} с".format(sequence["duration_sec"]))
    lines.append(
        "Нарушений последовательности: {}, пропущено шагов: {}".format(
            sequence["violations"], sequence["missed_steps"]
        )
    )
    lines.append("Оценка по критериям:")
    for result in evaluation["criteria_results"]:
        lines.append(
            "  {} — {}: значение {:.2f} {}, балл {:.1f}, порог пройден: {}".format(
                result["criterion_code"],
                result["name"],
                result["raw_value"],
                result["unit"],
                result["score"],
                "да" if result["passed"] else "нет",
            )
        )
    if evaluation.get("not_admitted"):
        verdict = "не допущена"
    elif evaluation["passed"]:
        verdict = "зачтено"
    else:
        verdict = "не зачтено"
    lines.append(
        "Итоговый балл: {:.1f} из 100.0 (порог {:.1f}) — {}".format(
            evaluation["total_score"],
            float(scenario["passing_score"]),
            verdict,
        )
    )
    lines.append("Рекомендации:")
    for item in evaluation["recommendations"]:
        lines.append("  - " + item["text"])
    return "\n".join(lines)


def main(argv=None):
    """Точка входа командной строки."""
    script_dir = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description="Оценивание попытки оператора VR-тренажёра (процедурная версия)")
    parser.add_argument("--data-dir", default=str(script_dir / "data"), help="каталог с CSV-файлами данных")
    parser.add_argument("--attempts", nargs="*", default=None, help="идентификаторы попыток (по умолчанию все)")
    args = parser.parse_args(argv)

    data = load_data(args.data_dir)
    attempt_ids = list(data["attempts"].keys())
    if args.attempts:
        attempt_ids = args.attempts

    reports = []
    for attempt_id in attempt_ids:
        attempt = data["attempts"].get(attempt_id)
        if attempt is None:
            raise ValueError("Попытка не найдена: " + str(attempt_id))
        session_row = data["sessions"].get(attempt["session_id"])
        if session_row is None:
            raise ValueError("Занятие не найдено: " + str(attempt["session_id"]))
        session = {
            "session_id": session_row["session_id"],
            "instructor": data["instructors"][session_row["instructor_id"]],
            "trainee": data["trainees"][session_row["trainee_id"]],
            "scenario_id": session_row["scenario_id"],
            "scheduled_at": session_row["scheduled_at"],
            "status": session_row["status"],
        }
        scenario = load_scenario(session["scenario_id"], data)
        equipment_issues = check_equipment(session, data["equipment_checks"], data["equipment"])
        raw_events = [
            event for event in data["action_events"]
            if event["attempt_id"] == attempt_id
        ]
        registered_events = register_actions(raw_events)
        evaluation = evaluate_attempt(
            registered_events, scenario, scenario["criteria"], attempt, equipment_issues
        )
        report = generate_report(attempt, session, scenario, evaluation, equipment_issues)
        reports.append(report)
    print("\n\n".join(reports))
    return 0


if __name__ == "__main__":
    try:
        if hasattr(sys.stdout, "reconfigure"):
            sys.stdout.reconfigure(encoding="utf-8")
            sys.stderr.reconfigure(encoding="utf-8")
        sys.exit(main())
    except (ValueError, FileNotFoundError) as error:
        print("Ошибка: " + str(error), file=sys.stderr)
        sys.exit(1)
