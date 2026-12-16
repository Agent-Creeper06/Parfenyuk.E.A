package trainer;

/** Инструктор — подкласс Person, добавляет квалификацию. */
public class Instructor extends Person {
    private final String qualification;

    public Instructor(String id, String fullName, String qualification) {
        super(id, fullName);
        this.qualification = qualification;
    }

    public String getQualification() {
        return qualification;
    }

    @Override
    public String getRole() {
        return "Инструктор";
    }
}
