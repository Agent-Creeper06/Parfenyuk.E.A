package trainer;

/** Рекомендация по итогам попытки (сущность RECOMMENDATION). */
public class Recommendation {
    private final String criterionCode;
    private final int priority;
    private final String text;

    public Recommendation(String criterionCode, int priority, String text) {
        this.criterionCode = criterionCode;
        this.priority = priority;
        this.text = text;
    }

    public String getCriterionCode() {
        return criterionCode;
    }

    public int getPriority() {
        return priority;
    }

    public String getText() {
        return text;
    }
}
