package trainer;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Попытка выполнения упражнения (сущность ATTEMPT). */
public class Attempt {
    private final String id;
    private final Session session;
    private final int attemptNumber;
    private final String startedAt;
    private final String finishedAt;
    private final String status;
    private final String interruptionReason;

    private double totalScore;
    private boolean passed;
    private boolean notAdmitted;
    private int sequenceViolations;
    private int missedSteps;
    private double durationSec;

    private final List<ActionEvent> actions = new ArrayList<>();
    private final List<AttemptCriterionResult> criterionResults = new ArrayList<>();
    private final List<Recommendation> recommendations = new ArrayList<>();
    private List<String> equipmentIssues = new ArrayList<>();

    public Attempt(String id, Session session, int attemptNumber, String startedAt,
                   String finishedAt, String status, String interruptionReason) {
        this.id = id;
        this.session = session;
        this.attemptNumber = attemptNumber;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.status = status;
        this.interruptionReason = interruptionReason;
    }

    public String getId() {
        return id;
    }

    public Session getSession() {
        return session;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public String getStartedAt() {
        return startedAt;
    }

    public String getFinishedAt() {
        return finishedAt;
    }

    public String getStatus() {
        return status;
    }

    public String getInterruptionReason() {
        return interruptionReason;
    }

    public double getTotalScore() {
        return totalScore;
    }

    public boolean isPassed() {
        return passed;
    }

    /** Попытка не допущена из-за проблем с оборудованием. */
    public boolean isNotAdmitted() {
        return notAdmitted;
    }

    public int getSequenceViolations() {
        return sequenceViolations;
    }

    public int getMissedSteps() {
        return missedSteps;
    }

    public double getDurationSec() {
        return durationSec;
    }

    /** Неизменяемое представление списка действий попытки. */
    public List<ActionEvent> getActions() {
        return Collections.unmodifiableList(actions);
    }

    /** Неизменяемое представление результатов оценки по критериям. */
    public List<AttemptCriterionResult> getCriterionResults() {
        return Collections.unmodifiableList(criterionResults);
    }

    /** Неизменяемое представление рекомендаций по итогам попытки. */
    public List<Recommendation> getRecommendations() {
        return Collections.unmodifiableList(recommendations);
    }

    /** Неизменяемое представление проблем оборудования, выявленных до оценки. */
    public List<String> getEquipmentIssues() {
        return Collections.unmodifiableList(equipmentIssues);
    }

    /** Операция 3 (часть): зарегистрировать одно действие попытки. */
    public void registerAction(ActionEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("Событие попытки не задано");
        }
        actions.add(event);
    }

    /** Операция 3 (часть): зарегистрировать список действий. */
    public void registerActions(List<ActionEvent> events) {
        if (events == null) {
            throw new IllegalArgumentException("Список действий не задан");
        }
        for (ActionEvent event : events) {
            registerAction(event);
        }
    }

    /** Оценить попытку без сведений о проблемах оборудования. */
    public void evaluate(Scenario scenario) {
        evaluate(scenario, List.of());
    }

    /**
     * Операция 4. Оценить выполнение упражнения.
     *
     * Алгоритм 1 (O(n log n)): сортировка действий по времени и проход по
     * обязательной последовательности шагов сценария.
     * Алгоритм 2 (O(n * m)): внешний цикл по критериям, внутренний — по событиям
     * (реализован в методах evaluate() классов критериев — реализаций EvaluationRule).
     *
     * Длительность берётся из отметок started_at/finished_at; события используются
     * как проверка наличия действий. Пустая попытка не получает баллов по TIME и ACCURACY.
     * Попытка со статусом, отличным от completed, и попытка с проблемами оборудования
     * не засчитываются.
     */
    public void evaluate(Scenario scenario, List<String> equipmentIssues) {
        if (scenario == null) {
            throw new IllegalArgumentException("Сценарий не задан");
        }
        List<ActionEvent> orderedEvents = orderedActions();
        SequenceAnalysis sequence = analyzeSequence(scenario, orderedEvents);
        sequenceViolations = sequence.violations();
        missedSteps = sequence.missedSteps();
        durationSec = sequence.durationSec();

        this.equipmentIssues = equipmentIssues == null
                ? new ArrayList<>() : new ArrayList<>(equipmentIssues);
        this.notAdmitted = !this.equipmentIssues.isEmpty();

        criterionResults.clear();
        recommendations.clear();
        List<Recommendation> failedCriteria = new ArrayList<>();
        double total = 0.0;
        for (ScenarioCriterion scenarioCriterion : scenario.getCriteria()) {
            EvaluationRule rule = resolveRule(scenarioCriterion.getCriterion().getRuleType());
            AttemptCriterionResult result = rule.evaluate(
                    scenarioCriterion, orderedEvents, missedSteps, sequence.violationEventNos(), durationSec
            );
            criterionResults.add(result);
            total += scenarioCriterion.getWeight() * result.getScore();
            if (!result.isPassed()) {
                failedCriteria.add(rule.recommend(scenarioCriterion, result));
            }
        }
        totalScore = round1(total);
        passed = !notAdmitted && isCompleted() && totalScore >= scenario.getPassingScore();
        buildRecommendations(failedCriteria);
    }

    /**
     * Восстановить ранее сохранённую в БД оценку попытки для формирования отчёта
     * без повторного расчёта баллов. Алгоритм 1 (проверка последовательности и
     * длительность по отметкам времени) пересчитывается по загруженным событиям.
     */
    public void restoreEvaluation(Scenario scenario, double totalScore, boolean passed,
                                  List<AttemptCriterionResult> criterionResults,
                                  List<Recommendation> recommendations,
                                  List<String> equipmentIssues) {
        if (scenario == null) {
            throw new IllegalArgumentException("Сценарий не задан");
        }
        if (criterionResults == null || recommendations == null) {
            throw new IllegalArgumentException("Результаты оценки и рекомендации не заданы");
        }
        SequenceAnalysis sequence = analyzeSequence(scenario, orderedActions());
        this.sequenceViolations = sequence.violations();
        this.missedSteps = sequence.missedSteps();
        this.durationSec = sequence.durationSec();
        this.equipmentIssues = equipmentIssues == null
                ? new ArrayList<>() : new ArrayList<>(equipmentIssues);
        this.notAdmitted = !this.equipmentIssues.isEmpty();
        this.totalScore = totalScore;
        this.passed = passed && !notAdmitted && isCompleted();
        this.criterionResults.clear();
        this.criterionResults.addAll(criterionResults);
        this.recommendations.clear();
        this.recommendations.addAll(recommendations);
        this.recommendations.sort(Comparator.comparingInt(Recommendation::getPriority));
    }

    private List<ActionEvent> orderedActions() {
        List<ActionEvent> orderedEvents = new ArrayList<>(actions);
        orderedEvents.sort(Comparator
                .comparingDouble(ActionEvent::getEventTimeSec)
                .thenComparingInt(ActionEvent::getEventNo));
        return orderedEvents;
    }

    private SequenceAnalysis analyzeSequence(Scenario scenario, List<ActionEvent> orderedEvents) {
        List<String> requiredActions = scenario.getRequiredActions();
        int expectedIndex = 0;
        int violations = 0;
        Set<Integer> violationEventNos = new HashSet<>();
        for (ActionEvent event : orderedEvents) {
            if (expectedIndex < requiredActions.size()
                    && event.getActionCode().equals(requiredActions.get(expectedIndex))) {
                expectedIndex++;
            } else {
                violations++;
                violationEventNos.add(event.getEventNo());
            }
        }
        return new SequenceAnalysis(violations, requiredActions.size() - expectedIndex,
                computeDurationSec(orderedEvents), violationEventNos);
    }

    private record SequenceAnalysis(int violations, int missedSteps, double durationSec,
                                    Set<Integer> violationEventNos) {
    }

    /** Признак завершённой попытки: только completed может быть зачтена. */
    public boolean isCompleted() {
        return status != null && "completed".equalsIgnoreCase(status.trim());
    }

    /** Длительность попытки по started_at/finished_at; запасной вариант — по событиям. */
    private double computeDurationSec(List<ActionEvent> orderedEvents) {
        if (startedAt != null && finishedAt != null
                && !startedAt.trim().isEmpty() && !finishedAt.trim().isEmpty()) {
            try {
                LocalDateTime start = LocalDateTime.parse(startedAt.trim());
                LocalDateTime finish = LocalDateTime.parse(finishedAt.trim());
                double seconds = Duration.between(start, finish).toMillis() / 1000.0;
                if (seconds < 0) {
                    throw new IllegalArgumentException(
                            "Время окончания попытки " + id + " раньше времени начала");
                }
                return seconds;
            } catch (DateTimeParseException ignored) {
                // если отметки времени не разобрать, используем интервал событий
            }
        }
        if (orderedEvents.size() >= 2) {
            return orderedEvents.get(orderedEvents.size() - 1).getEventTimeSec()
                    - orderedEvents.get(0).getEventTimeSec();
        }
        return 0.0;
    }

    /** Выбор реализации интерфейса EvaluationRule по типу правила критерия. */
    private static EvaluationRule resolveRule(String ruleType) {
        return switch (ruleType) {
            case "sequence", "safety_events" -> new ThresholdRule();
            case "time_limit", "accuracy" -> new RatioRule();
            default -> throw new IllegalArgumentException("Неподдерживаемый тип правила критерия: " + ruleType);
        };
    }

    private void buildRecommendations(List<Recommendation> failedCriteria) {
        recommendations.addAll(failedCriteria);
        if (notAdmitted) {
            recommendations.add(new Recommendation(null, 0,
                    "Попытка не допущена: проверка оборудования не пройдена ("
                            + String.join("; ", equipmentIssues)
                            + "). Устраните неисправности и повторите упражнение."));
        }
        if (!isCompleted()) {
            StringBuilder text = new StringBuilder("Попытка не завершена (статус: ")
                    .append(status == null || status.trim().isEmpty() ? "не указан" : status.trim())
                    .append(")");
            if (interruptionReason != null && !interruptionReason.trim().isEmpty()) {
                text.append(": ").append(interruptionReason.trim());
            }
            text.append(". Зачёт не выставлен; выполните упражнение повторно.");
            recommendations.add(new Recommendation(null, 0, text.toString()));
        }
        if (recommendations.isEmpty()) {
            recommendations.add(new Recommendation(null, 4,
                    "Упражнение выполнено успешно. Можно перейти к следующему сценарию."));
        }
        recommendations.sort(Comparator.comparingInt(Recommendation::getPriority));
    }

    /** Операция 5. Сформировать текстовый отчёт о попытке. */
    public String buildReport(Scenario scenario, List<String> equipmentIssues) {
        List<String> issues = (equipmentIssues == null || equipmentIssues.isEmpty())
                ? this.equipmentIssues : equipmentIssues;
        StringBuilder sb = new StringBuilder();
        sb.append("=== Отчёт о попытке ").append(id).append(" ===\n");
        sb.append("Сценарий: ").append(scenario.getId()).append(" — ").append(scenario.getTitle()).append("\n");
        sb.append("Обучающийся: ").append(session.getTrainee().getFullName())
                .append(" (").append(session.getTrainee().getGroupCode()).append(")\n");
        sb.append("Инструктор: ").append(session.getInstructor().getFullName()).append("\n");
        if (issues != null && !issues.isEmpty()) {
            sb.append("Проверка оборудования: выявлены проблемы: ")
                    .append(String.join("; ", issues)).append("\n");
        } else {
            sb.append("Проверка оборудования: готово\n");
        }
        sb.append("Статус попытки: ").append(notAdmitted ? "не допущена" : status).append("\n");
        if (interruptionReason != null && !interruptionReason.trim().isEmpty()) {
            sb.append("Причина прерывания: ").append(interruptionReason.trim()).append("\n");
        }
        sb.append("Длительность: ").append(fmt1(durationSec)).append(" с\n");
        sb.append("Нарушений последовательности: ").append(sequenceViolations)
                .append(", пропущено шагов: ").append(missedSteps).append("\n");
        sb.append("Оценка по критериям:\n");
        for (AttemptCriterionResult result : criterionResults) {
            sb.append("  ").append(result.getCriterionCode())
                    .append(" — ").append(result.getCriterionName())
                    .append(": значение ").append(fmt2(result.getRawValue()))
                    .append(" ").append(result.getUnit())
                    .append(", балл ").append(fmt1(result.getScore()))
                    .append(", порог пройден: ").append(result.isPassed() ? "да" : "нет")
                    .append("\n");
        }
        String verdict = notAdmitted ? "не допущена" : (passed ? "зачтено" : "не зачтено");
        sb.append("Итоговый балл: ").append(fmt1(totalScore))
                .append(" из 100.0 (порог ").append(fmt1(scenario.getPassingScore()))
                .append(") — ").append(verdict).append("\n");
        sb.append("Рекомендации:\n");
        for (Recommendation recommendation : recommendations) {
            sb.append("  - ").append(recommendation.getText()).append("\n");
        }
        return sb.toString().stripTrailing();
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String fmt1(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String fmt2(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
