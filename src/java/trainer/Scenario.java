package trainer;

import java.util.ArrayList;
import java.util.List;

/** Сценарий упражнения (сущность SCENARIO). */
public class Scenario {
    private final String id;
    private final String title;
    private final String machineType;
    private final String difficultyLevel;
    private final double passingScore;
    private final List<ScenarioStep> steps = new ArrayList<>();
    private final List<ScenarioCriterion> criteria = new ArrayList<>();

    public Scenario(String id, String title, String machineType, String difficultyLevel, double passingScore) {
        this.id = id;
        this.title = title;
        this.machineType = machineType;
        this.difficultyLevel = difficultyLevel;
        this.passingScore = passingScore;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getMachineType() {
        return machineType;
    }

    public String getDifficultyLevel() {
        return difficultyLevel;
    }

    public double getPassingScore() {
        return passingScore;
    }

    public List<ScenarioStep> getSteps() {
        return steps;
    }

    public List<ScenarioCriterion> getCriteria() {
        return criteria;
    }

    public void addStep(ScenarioStep step) {
        steps.add(step);
    }

    public void addCriterion(ScenarioCriterion criterion) {
        criteria.add(criterion);
    }

    /** Упорядоченный список обязательных действий сценария. */
    public List<String> getRequiredActions() {
        List<String> result = new ArrayList<>();
        for (ScenarioStep step : steps) {
            result.add(step.getActionCode());
        }
        return result;
    }
}
