package trainer;

/** Абстрактный участник учебного процесса (общие поля Instructor и Trainee). */
public abstract class Person {
    private final String id;
    private final String fullName;

    protected Person(String id, String fullName) {
        this.id = id;
        this.fullName = fullName;
    }

    public String getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    /** Роль участника в процессе; переопределяется подклассами. */
    public abstract String getRole();

    @Override
    public String toString() {
        return getRole() + ": " + fullName;
    }
}
