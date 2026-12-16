package trainer;

/** Обучающийся — подкласс Person, добавляет группу и уровень подготовки. */
public class Trainee extends Person {
    private final String groupCode;
    private final String trainingLevel;

    public Trainee(String id, String fullName, String groupCode, String trainingLevel) {
        super(id, fullName);
        this.groupCode = groupCode;
        this.trainingLevel = trainingLevel;
    }

    public String getGroupCode() {
        return groupCode;
    }

    public String getTrainingLevel() {
        return trainingLevel;
    }

    @Override
    public String getRole() {
        return "Обучающийся";
    }
}
