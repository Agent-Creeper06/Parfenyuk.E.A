package trainer;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Пропорциональное правило оценивания (реализация EvaluationRule).
 * Используется для критериев time_limit и accuracy:
 * при превышении порога балл равен 100 * threshold / rawValue.
 * Если события попытки отсутствуют, критерий считается непройденным и балл не начисляется.
 */
public class RatioRule implements EvaluationRule {
    @Override
    public AttemptCriterionResult evaluate(
            ScenarioCriterion scenarioCriterion,
            List<ActionEvent> orderedEvents,
            int missedSteps,
            Set<Integer> violationEventNos,
            double durationSec
    ) {
        Criterion criterion = scenarioCriterion.getCriterion();
        String ruleType = criterion.getRuleType();
        boolean hasEvents = !orderedEvents.isEmpty();
        boolean dataAvailable = hasEvents;
        double rawValue;
        if ("time_limit".equals(ruleType)) {
            rawValue = hasEvents ? durationSec : 0.0;
        } else if ("accuracy".equals(ruleType)) {
            double errorSum = 0.0;
            int errorCount = 0;
            for (ActionEvent event : orderedEvents) {
                if (event.hasTargetError()) {
                    errorSum += event.getTargetErrorM();
                    errorCount++;
                }
            }
            if (hasEvents && errorCount > 0) {
                rawValue = errorSum / errorCount;
            } else {
                rawValue = 0.0;
                dataAvailable = false;
            }
        } else {
            throw new IllegalArgumentException("RatioRule не поддерживает правило: " + ruleType);
        }

        double threshold = scenarioCriterion.getThresholdValue();
        boolean passed;
        double score;
        if (!dataAvailable) {
            passed = false;
            score = 0.0;
        } else {
            passed = rawValue <= threshold;
            if (rawValue <= threshold || rawValue == 0.0) {
                score = 100.0;
            } else {
                score = Math.max(0.0, 100.0 * threshold / rawValue);
            }
        }
        return new AttemptCriterionResult(
                criterion.getCode(), criterion.getName(), criterion.getUnit(),
                scenarioCriterion.getWeight(), threshold,
                round2(rawValue), round1(score), passed
        );
    }

    @Override
    public Recommendation recommend(ScenarioCriterion scenarioCriterion, AttemptCriterionResult result) {
        String ruleType = scenarioCriterion.getCriterion().getRuleType();
        double raw = result.getRawValue();
        double threshold = result.getThresholdValue();
        if ("time_limit".equals(ruleType)) {
            if (result.getScore() <= 0.0 && raw == 0.0) {
                return new Recommendation(result.getCriterionCode(), 2,
                        "Действия в попытке не зарегистрированы: время выполнения упражнения не определено.");
            }
            return new Recommendation(result.getCriterionCode(), 2, String.format(Locale.ROOT,
                    "Сократите время выполнения упражнения: %.1f с при допустимых %.1f с.",
                    raw, threshold));
        }
        if ("accuracy".equals(ruleType)) {
            if (result.getScore() <= 0.0 && raw == 0.0) {
                return new Recommendation(result.getCriterionCode(), 3,
                        "Действия в попытке не зарегистрированы: точность позиционирования не определена.");
            }
            return new Recommendation(result.getCriterionCode(), 3, String.format(Locale.ROOT,
                    "Отработайте точность позиционирования ковша: средняя ошибка %.2f м "
                            + "при допустимых %.2f м.", raw, threshold));
        }
        throw new IllegalArgumentException("RatioRule не поддерживает правило: " + ruleType);
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
