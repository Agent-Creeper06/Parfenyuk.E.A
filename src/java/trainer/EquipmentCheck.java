package trainer;

/** Ассоциативная сущность «Проверка оборудования» (занятие — оборудование). */
public class EquipmentCheck {
    private final String id;
    private final Session session;
    private final Equipment equipment;
    private final String checkedAt;
    private final String result;
    private final String comment;

    public EquipmentCheck(String id, Session session, Equipment equipment, String checkedAt, String result, String comment) {
        this.id = id;
        this.session = session;
        this.equipment = equipment;
        this.checkedAt = checkedAt;
        this.result = result;
        this.comment = comment;
    }

    public String getId() {
        return id;
    }

    public Session getSession() {
        return session;
    }

    public Equipment getEquipment() {
        return equipment;
    }

    public String getCheckedAt() {
        return checkedAt;
    }

    public String getResult() {
        return result;
    }

    public String getComment() {
        return comment;
    }

    public boolean isPassed() {
        return "passed".equalsIgnoreCase(result == null ? "" : result.trim());
    }
}
