package trainer;

import java.util.List;
import java.util.Set;

/**
 * Пороговое правило оценивания (реализация EvaluationRule).
 * Используется для критериев sequence и safety_events:
 * балл уменьшается на penalty_per_unit за каждую единицу превышения.
 */
public class ThresholdRule implements EvaluationRule {
    @Override
    public AttemptCriterionResult evaluate(
            ScenarioCriterion scenarioCriterion,
            List<ActionEvent> orderedEvents,
            int missedSteps,
            Set<Integer> violationEventNos
    ) {
        Criterion criterion = scenarioCriterion.getCriterion();
        String ruleType = criterion.getRuleType();
        double rawValue;
        if ("sequence".equals(ruleType)) {
            int violations = 0;
            for (ActionEvent event : orderedEvents) {
                if (violationEventNos.contains(event.getEventNo())) {
                    violations++;
                }
            }
            rawValue = violations + missedSteps;
        } else if ("safety_events".equals(ruleType)) {
            int incidents = 0;
            for (ActionEvent event : orderedEvents) {
                if (event.isCollision() || event.isZoneViolation()) {
                    incidents++;
                }
            }
            rawValue = incidents;
        } else {
            throw new IllegalArgumentException("ThresholdRule не поддерживает правило: " + ruleType);
        }

        double threshold = scenarioCriterion.getThresholdValue();
        boolean passed = rawValue <= threshold;
        double score = rawValue == 0.0
                ? 100.0
                : Math.max(0.0, 100.0 - criterion.getPenaltyPerUnit() * rawValue);
        return new AttemptCriterionResult(
                criterion.getCode(), criterion.getName(), criterion.getUnit(),
                scenarioCriterion.getWeight(), threshold,
                round2(rawValue), round1(score), passed
        );
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
