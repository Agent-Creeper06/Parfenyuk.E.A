package trainer;

/** Событие (действие) попытки (сущность ACTION_EVENT). */
public class ActionEvent {
    private final int eventNo;
    private final String actionCode;
    private final double eventTimeSec;
    private final boolean collision;
    private final boolean zoneViolation;
    private final Double targetErrorM;

    public ActionEvent(int eventNo, String actionCode, double eventTimeSec,
                       boolean collision, boolean zoneViolation, Double targetErrorM) {
        if (actionCode == null || actionCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Не указан код действия в событии " + eventNo);
        }
        if (eventTimeSec < 0) {
            throw new IllegalArgumentException("Отрицательное время события " + eventNo);
        }
        if (targetErrorM != null && targetErrorM < 0) {
            throw new IllegalArgumentException("Отрицательная ошибка позиционирования в событии " + eventNo);
        }
        this.eventNo = eventNo;
        this.actionCode = actionCode.trim();
        this.eventTimeSec = eventTimeSec;
        this.collision = collision;
        this.zoneViolation = zoneViolation;
        this.targetErrorM = targetErrorM;
    }

    public int getEventNo() {
        return eventNo;
    }

    public String getActionCode() {
        return actionCode;
    }

    public double getEventTimeSec() {
        return eventTimeSec;
    }

    public boolean isCollision() {
        return collision;
    }

    public boolean isZoneViolation() {
        return zoneViolation;
    }

    public Double getTargetErrorM() {
        return targetErrorM;
    }

    public boolean hasTargetError() {
        return targetErrorM != null;
    }
}
