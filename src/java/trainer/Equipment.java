package trainer;

/** Единица VR-оборудования (сущность EQUIPMENT). */
public class Equipment {
    private final String id;
    private final String name;
    private final String equipmentType;
    private final String serialNumber;
    private final String status;

    public Equipment(String id, String name, String equipmentType, String serialNumber, String status) {
        this.id = id;
        this.name = name;
        this.equipmentType = equipmentType;
        this.serialNumber = serialNumber;
        this.status = status;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEquipmentType() {
        return equipmentType;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public String getStatus() {
        return status;
    }

    public boolean isServiceable() {
        return "исправно".equalsIgnoreCase(status == null ? "" : status.trim());
    }
}
