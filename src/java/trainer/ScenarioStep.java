package trainer;

/** Шаг сценария упражнения (сущность SCENARIO_STEP). */
public class ScenarioStep {
    private final String scenarioId;
    private final int stepNo;
    private final String actionCode;
    private final String title;

    public ScenarioStep(String scenarioId, int stepNo, String actionCode, String title) {
        this.scenarioId = scenarioId;
        this.stepNo = stepNo;
        this.actionCode = actionCode;
        this.title = title;
    }

    public String getScenarioId() {
        return scenarioId;
    }

    public int getStepNo() {
        return stepNo;
    }

    public String getActionCode() {
        return actionCode;
    }

    public String getTitle() {
        return title;
    }
}
