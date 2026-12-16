package trainer;

/** Ассоциативная сущность «Критерий сценария»: вес и порог критерия в сценарии. */
public class ScenarioCriterion {
    private final Scenario scenario;
    private final Criterion criterion;
    private final double weight;
    private final double thresholdValue;
    private final int sortOrder;

    public ScenarioCriterion(Scenario scenario, Criterion criterion, double weight, double thresholdValue, int sortOrder) {
        this.scenario = scenario;
        this.criterion = criterion;
        this.weight = weight;
        this.thresholdValue = thresholdValue;
        this.sortOrder = sortOrder;
    }

    public Scenario getScenario() {
        return scenario;
    }

    public Criterion getCriterion() {
        return criterion;
    }

    public double getWeight() {
        return weight;
    }

    public double getThresholdValue() {
        return thresholdValue;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
