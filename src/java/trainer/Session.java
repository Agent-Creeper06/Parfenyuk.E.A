package trainer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Учебное занятие (сущность SESSION). */
public class Session {
    private final String id;
    private final Instructor instructor;
    private final Trainee trainee;
    private final Scenario scenario;
    private final String scheduledAt;
    private final String status;
    private final List<EquipmentCheck> equipmentChecks = new ArrayList<>();
    private final List<Attempt> attempts = new ArrayList<>();

    public Session(String id, Instructor instructor, Trainee trainee, Scenario scenario, String scheduledAt, String status) {
        this.id = id;
        this.instructor = instructor;
        this.trainee = trainee;
        this.scenario = scenario;
        this.scheduledAt = scheduledAt;
        this.status = status;
    }

    public String getId() {
        return id;
    }

    public Instructor getInstructor() {
        return instructor;
    }

    public Trainee getTrainee() {
        return trainee;
    }

    public Scenario getScenario() {
        return scenario;
    }

    public String getScheduledAt() {
        return scheduledAt;
    }

    public String getStatus() {
        return status;
    }

    /** Неизменяемое представление списка проверок оборудования. */
    public List<EquipmentCheck> getEquipmentChecks() {
        return Collections.unmodifiableList(equipmentChecks);
    }

    /** Неизменяемое представление списка попыток занятия. */
    public List<Attempt> getAttempts() {
        return Collections.unmodifiableList(attempts);
    }

    public void addEquipmentCheck(EquipmentCheck check) {
        if (check == null) {
            throw new IllegalArgumentException("Проверка оборудования не задана");
        }
        equipmentChecks.add(check);
    }

    public void addAttempt(Attempt attempt) {
        if (attempt == null) {
            throw new IllegalArgumentException("Попытка не задана");
        }
        attempts.add(attempt);
    }

    /**
     * Операция 1. Проверить готовность VR-оборудования.
     * Возвращает список проблем; пустой список означает готовность.
     */
    public List<String> checkEquipment() {
        List<String> issues = new ArrayList<>();
        if (equipmentChecks.isEmpty()) {
            issues.add("Проверки оборудования отсутствуют");
            return issues;
        }
        for (EquipmentCheck check : equipmentChecks) {
            if (!check.isPassed()) {
                String result = check.getResult() == null || check.getResult().trim().isEmpty()
                        ? "нет результата" : check.getResult().trim();
                issues.add("Проверка " + check.getId() + " (" + check.getEquipment().getName()
                        + ") не пройдена: " + result);
            }
            if (!check.getEquipment().isServiceable()) {
                Equipment item = check.getEquipment();
                issues.add("Оборудование " + item.getId() + " (" + item.getName()
                        + ") неисправно: " + item.getStatus());
            }
        }
        return issues;
    }
}
