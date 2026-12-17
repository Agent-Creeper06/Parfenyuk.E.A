-- Проверочные запросы к базе данных VR-тренажёра (H2).
-- Выполняются в H2 Shell, H2 Console или DBeaver после schema.sql + seed.sql
-- и, при необходимости, после evaluate/evaluate-all.

-- 1. Количество строк в справочниках и журналах.
SELECT 'instructor' AS table_name, COUNT(*) AS rows_count FROM instructor
UNION ALL SELECT 'trainee', COUNT(*) FROM trainee
UNION ALL SELECT 'scenario', COUNT(*) FROM scenario
UNION ALL SELECT 'scenario_step', COUNT(*) FROM scenario_step
UNION ALL SELECT 'criterion', COUNT(*) FROM criterion
UNION ALL SELECT 'scenario_criterion', COUNT(*) FROM scenario_criterion
UNION ALL SELECT 'equipment', COUNT(*) FROM equipment
UNION ALL SELECT 'session', COUNT(*) FROM session
UNION ALL SELECT 'equipment_check', COUNT(*) FROM equipment_check
UNION ALL SELECT 'attempt', COUNT(*) FROM attempt
UNION ALL SELECT 'action_event', COUNT(*) FROM action_event
UNION ALL SELECT 'attempt_criterion_result', COUNT(*) FROM attempt_criterion_result
UNION ALL SELECT 'recommendation', COUNT(*) FROM recommendation;

-- 2. Сумма весов критериев каждого сценария должна быть равна 1.0.
SELECT scenario_id, SUM(weight) AS weight_sum
FROM scenario_criterion
GROUP BY scenario_id
HAVING ABS(SUM(weight) - 1.0) > 0.000001;

-- 3. Проблемные проверки оборудования (не пройденные или неисправное оборудование).
SELECT ec.id_check, ec.id_session, e.id_equipment, e.name, ec.result, ec.comment, e.status
FROM equipment_check ec
JOIN equipment e ON e.id_equipment = ec.id_equipment
WHERE ec.result <> 'passed' OR e.status <> 'исправно'
ORDER BY ec.id_check;

-- 4. Попытки с результатами оценивания (NULL означает, что попытка ещё не оценена).
SELECT a.id_attempt, a.id_session, a.status, a.attempt_number,
       a.total_score, a.passed, a.interruption_reason
FROM attempt a
ORDER BY a.id_attempt;

-- 5. Результаты по критериям попытки с названиями, весами и порогами.
SELECT r.id_attempt, r.criterion_code, c.name, sc.weight, sc.threshold_value,
       r.raw_value, r.score, r.passed
FROM attempt_criterion_result r
JOIN attempt a ON a.id_attempt = r.id_attempt
JOIN session s ON s.id_session = a.id_session
JOIN criterion c ON c.criterion_code = r.criterion_code
JOIN scenario_criterion sc
     ON sc.scenario_id = s.id_scenario AND sc.criterion_code = r.criterion_code
WHERE r.id_attempt = 'A-2026-101-2'
ORDER BY sc.sort_order;

-- 6. Рекомендации по попытке.
SELECT id_recommendation, criterion_code, priority, text
FROM recommendation
WHERE id_attempt = 'A-2026-101-2'
ORDER BY priority, id_recommendation;

-- 7. Число событий по попыткам (пустая попытка даёт 0).
SELECT a.id_attempt, COUNT(ae.id_action) AS events_count,
       COALESCE(MAX(ae.event_no), 0) AS max_event_no
FROM attempt a
LEFT JOIN action_event ae ON ae.id_attempt = a.id_attempt
GROUP BY a.id_attempt
ORDER BY a.id_attempt;

-- 8. Контроль ссылочной целостности: результаты по критериям, не входящим
--    в сценарий попытки (запрос должен вернуть 0 строк).
SELECT r.id_attempt, r.criterion_code
FROM attempt_criterion_result r
JOIN attempt a ON a.id_attempt = r.id_attempt
JOIN session s ON s.id_session = a.id_session
LEFT JOIN scenario_criterion sc
       ON sc.scenario_id = s.id_scenario AND sc.criterion_code = r.criterion_code
WHERE sc.criterion_code IS NULL;

-- 9. Контроль: зачтённые попытки не должны иметь проблем оборудования
--    и незавершённого статуса (запрос должен вернуть 0 строк).
SELECT a.id_attempt, a.passed, a.status
FROM attempt a
JOIN session s ON s.id_session = a.id_session
WHERE a.passed = TRUE
  AND (a.status <> 'completed'
       OR EXISTS (
           SELECT 1
           FROM equipment_check ec
           JOIN equipment e ON e.id_equipment = ec.id_equipment
           WHERE ec.id_session = a.id_session
             AND (ec.result <> 'passed' OR e.status <> 'исправно')
       ));
