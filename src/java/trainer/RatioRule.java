package trainer;

import java.util.List;
import java.util.Set;

/**
 * Пропорциональное правило оценивания (реализация EvaluationRule).
 * Используется для критериев time_limit и accuracy:
 * при превышении порога балл равен 100 * threshold / rawValue.
 */
public class RatioRule implements EvaluationRule {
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
        if ("time_limit".equals(ruleType)) {
            double minTime = Double.NaN;
            double maxTime = Double.NaN;
            for (ActionEvent event : orderedEvents) {
                double moment = event.getEventTimeSec();
                if (Double.isNaN(minTime) || moment < minTime) {
                    minTime = moment;
                }
                if (Double.isNaN(maxTime) || moment > maxTime) {
                    maxTime = moment;
                }
            }
            rawValue = Double.isNaN(minTime) || Double.isNaN(maxTime) ? 0.0 : maxTime - minTime;
        } else if ("accuracy".equals(ruleType)) {
            double errorSum = 0.0;
            int errorCount = 0;
            for (ActionEvent event : orderedEvents) {
                if (event.hasTargetError()) {
                    errorSum += event.getTargetErrorM();
                    errorCount++;
                }
            }
            rawValue = errorCount > 0 ? errorSum / errorCount : 0.0;
        } else {
            throw new IllegalArgumentException("RatioRule не поддерживает правило: " + ruleType);
        }

        double threshold = scenarioCriterion.getThresholdValue();
        boolean passed = rawValue <= threshold;
        double score;
        if (rawValue <= threshold || rawValue == 0.0) {
            score = 100.0;
        } else {
            score = Math.max(0.0, 100.0 * threshold / rawValue);
        }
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
