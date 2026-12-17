package trainer;

import java.util.List;
import java.util.Set;

/**
 * Интерфейс правила оценивания по критерию.
 * Реализации: ThresholdRule (пороговые критерии sequence и safety_events)
 * и RatioRule (критерии time_limit и accuracy).
 */
public interface EvaluationRule {
    AttemptCriterionResult evaluate(
            ScenarioCriterion scenarioCriterion,
            List<ActionEvent> orderedEvents,
            int missedSteps,
            Set<Integer> violationEventNos,
            double durationSec
    );

    /** Сформировать рекомендацию по критерию, порог которого не пройден. */
    Recommendation recommend(ScenarioCriterion scenarioCriterion, AttemptCriterionResult result);
}
