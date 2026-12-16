package trainer;

import java.util.ArrayList;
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
    private int sequenceViolations;
    private int missedSteps;
    private double durationSec;

    private final List<ActionEvent> actions = new ArrayList<>();
    private final List<AttemptCriterionResult> criterionResults = new ArrayList<>();
    private final List<Recommendation> recommendations = new ArrayList<>();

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

    public int getSequenceViolations() {
        return sequenceViolations;
    }

    public int getMissedSteps() {
        return missedSteps;
    }

    public double getDurationSec() {
        return durationSec;
    }

    public List<ActionEvent> getActions() {
        return actions;
    }

    public List<AttemptCriterionResult> getCriterionResults() {
        return criterionResults;
    }

    public List<Recommendation> getRecommendations() {
        return recommendations;
    }

    /** Операция 3 (часть): зарегистрировать одно действие попытки. */
    public void registerAction(ActionEvent event) {
        actions.add(event);
    }

    /** Операция 3 (часть): зарегистрировать список действий. */
    public void registerActions(List<ActionEvent> events) {
        for (ActionEvent event : events) {
            registerAction(event);
        }
    }

    /**
     * Операция 4. Оценить выполнение упражнения.
     *
     * Алгоритм 1 (O(n log n)): сортировка действий по времени и проход по
     * обязательной последовательности шагов сценария.
     * Алгоритм 2 (O(n * m)): внешний цикл по критериям, внутренний — по событиям
     * (реализован в методах evaluate() классов критериев — реализаций EvaluationRule).
     */
    public void evaluate(Scenario scenario) {
        List<ActionEvent> orderedEvents = new ArrayList<>(actions);
        orderedEvents.sort(Comparator
                .comparingDouble(ActionEvent::getEventTimeSec)
                .thenComparingInt(ActionEvent::getEventNo));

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
        sequenceViolations = violations;
        missedSteps = requiredActions.size() - expectedIndex;
        if (orderedEvents.size() >= 2) {
            durationSec = orderedEvents.get(orderedEvents.size() - 1).getEventTimeSec()
                    - orderedEvents.get(0).getEventTimeSec();
        } else {
            durationSec = 0.0;
        }

        criterionResults.clear();
        recommendations.clear();
        double total = 0.0;
        for (ScenarioCriterion scenarioCriterion : scenario.getCriteria()) {
            EvaluationRule rule = resolveRule(scenarioCriterion.getCriterion().getRuleType());
            AttemptCriterionResult result = rule.evaluate(
                    scenarioCriterion, orderedEvents, missedSteps, violationEventNos
            );
            criterionResults.add(result);
            total += scenarioCriterion.getWeight() * result.getScore();
        }
        totalScore = round1(total);
        passed = totalScore >= scenario.getPassingScore();
        buildRecommendations();
    }

    /** Выбор реализации интерфейса EvaluationRule по типу правила критерия. */
    private static EvaluationRule resolveRule(String ruleType) {
        return switch (ruleType) {
            case "sequence", "safety_events" -> new ThresholdRule();
            case "time_limit", "accuracy" -> new RatioRule();
            default -> throw new IllegalArgumentException("Неподдерживаемый тип правила критерия: " + ruleType);
        };
    }

    private void buildRecommendations() {
        for (AttemptCriterionResult result : criterionResults) {
            if (result.isPassed()) {
                continue;
            }
            String code = result.getCriterionCode();
            double raw = result.getRawValue();
            double threshold = result.getThresholdValue();
            String text;
            int priority;
            if ("SEQ".equals(code)) {
                text = String.format(Locale.ROOT,
                        "Повторите последовательность этапов упражнения: исправьте нарушения "
                                + "порядка действий и пропущенные шаги (всего ошибок: %.0f).", raw);
                priority = 1;
            } else if ("TIME".equals(code)) {
                text = String.format(Locale.ROOT,
                        "Сократите время выполнения упражнения: %.1f с при допустимых %.1f с.",
                        raw, threshold);
                priority = 2;
            } else if ("SAFETY".equals(code)) {
                text = String.format(Locale.ROOT,
                        "Устраните нарушения ограничений безопасности: зафиксировано инцидентов — %.0f.",
                        raw);
                priority = 1;
            } else {
                text = String.format(Locale.ROOT,
                        "Отработайте точность позиционирования ковша: средняя ошибка %.2f м "
                                + "при допустимых %.2f м.", raw, threshold);
                priority = 3;
            }
            recommendations.add(new Recommendation(code, priority, text));
        }
        if (recommendations.isEmpty()) {
            recommendations.add(new Recommendation(null, 4,
                    "Упражнение выполнено успешно. Можно перейти к следующему сценарию."));
        }
        recommendations.sort(Comparator.comparingInt(Recommendation::getPriority));
    }

    /** Операция 5. Сформировать текстовый отчёт о попытке. */
    public String buildReport(Scenario scenario, List<String> equipmentIssues) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Отчёт о попытке ").append(id).append(" ===\n");
        sb.append("Сценарий: ").append(scenario.getId()).append(" — ").append(scenario.getTitle()).append("\n");
        sb.append("Обучающийся: ").append(session.getTrainee().getFullName())
                .append(" (").append(session.getTrainee().getGroupCode()).append(")\n");
        sb.append("Инструктор: ").append(session.getInstructor().getFullName()).append("\n");
        if (equipmentIssues != null && !equipmentIssues.isEmpty()) {
            sb.append("Проверка оборудования: выявлены проблемы: ")
                    .append(String.join("; ", equipmentIssues)).append("\n");
        } else {
            sb.append("Проверка оборудования: готово\n");
        }
        sb.append("Статус попытки: ").append(status).append("\n");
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
        sb.append("Итоговый балл: ").append(fmt1(totalScore))
                .append(" из 100.0 (порог ").append(fmt1(scenario.getPassingScore()))
                .append(") — ").append(passed ? "зачтено" : "не зачтено").append("\n");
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
