package trainer;

/** Ассоциативная сущность «Результат оценки попытки по критерию». */
public class AttemptCriterionResult {
    private final String criterionCode;
    private final String criterionName;
    private final String unit;
    private final double weight;
    private final double thresholdValue;
    private final double rawValue;
    private final double score;
    private final boolean passed;

    public AttemptCriterionResult(String criterionCode, String criterionName, String unit,
                                  double weight, double thresholdValue, double rawValue,
                                  double score, boolean passed) {
        this.criterionCode = criterionCode;
        this.criterionName = criterionName;
        this.unit = unit;
        this.weight = weight;
        this.thresholdValue = thresholdValue;
        this.rawValue = rawValue;
        this.score = score;
        this.passed = passed;
    }

    public String getCriterionCode() {
        return criterionCode;
    }

    public String getCriterionName() {
        return criterionName;
    }

    public String getUnit() {
        return unit;
    }

    public double getWeight() {
        return weight;
    }

    public double getThresholdValue() {
        return thresholdValue;
    }

    public double getRawValue() {
        return rawValue;
    }

    public double getScore() {
        return score;
    }

    public boolean isPassed() {
        return passed;
    }
}
