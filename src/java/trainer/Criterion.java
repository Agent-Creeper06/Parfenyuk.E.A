package trainer;

/** Критерий оценки (сущность CRITERION). */
public class Criterion {
    private final String code;
    private final String name;
    private final String ruleType;
    private final String unit;
    private final double penaltyPerUnit;

    public Criterion(String code, String name, String ruleType, String unit, double penaltyPerUnit) {
        this.code = code;
        this.name = name;
        this.ruleType = ruleType;
        this.unit = unit;
        this.penaltyPerUnit = penaltyPerUnit;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getRuleType() {
        return ruleType;
    }

    public String getUnit() {
        return unit;
    }

    public double getPenaltyPerUnit() {
        return penaltyPerUnit;
    }
}
