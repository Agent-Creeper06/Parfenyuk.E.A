package trainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Тесты без сторонних библиотек (JUnit не подключён, чтобы сборка шла одной командой javac).
 * Запуск из каталога src/java: java -cp out trainer.TrainerTest
 */
public class TrainerTest {
    private static int total;
    private static int failed;

    @FunctionalInterface
    private interface TestBody {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    public static void main(String[] args) {
        System.setOut(new java.io.PrintStream(
                new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8));
        Path data = dataDir(args);
        run("вывод совпадает с expected_output.txt и README", () -> testExpectedOutput(data));
        run("длительность берётся из started_at/finished_at", () -> testDurationFromTimestamps(data));
        run("пустая попытка не получает баллов TIME и ACCURACY", () -> testEmptyAttempt(data));
        run("прерванная попытка не засчитывается и содержит причину", () -> testInterruptedAttempt(data));
        run("проблемы оборудования не допускают попытку к зачёту", () -> testEquipmentFailure(data));
        run("get-методы возвращают неизменяемые коллекции", () -> testEncapsulation(data));
        run("CSV: поля, кавычки, дубли id и ошибки чисел", () -> testCsvValidation(data));
        run("рекомендации выбираются по правилу критерия", () -> testRecommendationByRule());
        run("неизвестный тип правила отклоняется", () -> testUnknownRule());
        run("checkEquipment и конструктор ActionEvent", () -> testEquipmentAndEventChecks());

        System.out.println();
        System.out.println("Всего: " + total + ", провалено: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static Path dataDir(String[] args) {
        if (args.length > 0) {
            return Paths.get(args[0]);
        }
        String property = System.getProperty("trainer.data");
        if (property != null && !property.isBlank()) {
            return Paths.get(property);
        }
        Path local = Paths.get("data");
        if (Files.isDirectory(local)) {
            return local;
        }
        Path fromRoot = Paths.get("src", "java", "data");
        if (Files.isDirectory(fromRoot)) {
            return fromRoot;
        }
        return local;
    }

    private static void run(String name, TestBody body) {
        total++;
        try {
            body.run();
            System.out.println("OK    " + name);
        } catch (Throwable error) {
            failed++;
            System.out.println("FAIL  " + name + ": " + error.getMessage());
        }
    }

    private static void checkTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void checkEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": ожидалось [" + expected + "], получено [" + actual + "]");
        }
    }

    private static void checkDouble(double expected, double actual, String message) {
        if (Math.abs(expected - actual) > 1e-6) {
            throw new AssertionError(message + ": ожидалось " + expected + ", получено " + actual);
        }
    }

    private static <T extends Throwable> T expectThrows(Class<T> type, ThrowingRunnable body, String message) {
        try {
            body.run();
        } catch (Throwable error) {
            if (type.isInstance(error)) {
                return type.cast(error);
            }
            throw new AssertionError(message + ": ожидалось " + type.getSimpleName()
                    + ", получено " + error.getClass().getSimpleName() + " (" + error.getMessage() + ")");
        }
        throw new AssertionError(message + ": ожидалось исключение " + type.getSimpleName());
    }

    private static AttemptCriterionResult criterionResult(Attempt attempt, String code) {
        for (AttemptCriterionResult result : attempt.getCriterionResults()) {
            if (code.equals(result.getCriterionCode())) {
                return result;
            }
        }
        throw new AssertionError("Нет результата критерия " + code);
    }

    private static void testExpectedOutput(Path data) throws Exception {
        TrainingCenter center = new TrainingCenter();
        center.loadFromDirectory(data);
        center.evaluateAll();
        String actual = String.join("\n\n", center.buildReports()) + "\n";
        Path expectedPath = data.toAbsolutePath().getParent().resolve("expected_output.txt");
        String expected = Files.readString(expectedPath, StandardCharsets.UTF_8).replace("\r\n", "\n");
        checkEquals(expected, actual.replace("\r\n", "\n"),
                "вывод программы должен совпадать с expected_output.txt");
        checkTrue(actual.contains("Длительность: 90.0 с"), "длительность первой попытки должна быть 90.0 с");
        checkTrue(actual.contains("Итоговый балл: 100.0 из 100.0 (порог 80.0) — зачтено"),
                "первая попытка должна быть зачтена");
        checkTrue(actual.contains("Длительность: 135.0 с"), "длительность второй попытки должна быть 135.0 с");
        checkTrue(actual.contains("Итоговый балл: 32.2 из 100.0 (порог 80.0) — не зачтено"),
                "вторая попытка должна получить 32.2 балла");
    }

    private static void testDurationFromTimestamps(Path data) throws Exception {
        TrainingCenter center = new TrainingCenter();
        center.loadFromDirectory(data);
        center.evaluateAll();
        Attempt first = center.getAttempts().get("A-2026-101-1");
        Attempt second = center.getAttempts().get("A-2026-101-2");
        double eventSpan = first.getActions().get(first.getActions().size() - 1).getEventTimeSec()
                - first.getActions().get(0).getEventTimeSec();
        checkDouble(85.0, eventSpan, "интервал событий первой попытки");
        checkDouble(90.0, first.getDurationSec(), "длительность первой попытки по отметкам времени");
        checkDouble(135.0, second.getDurationSec(), "длительность второй попытки по отметкам времени");
        AttemptCriterionResult time = criterionResult(second, "TIME");
        checkDouble(135.0, time.getRawValue(), "значение критерия TIME");
        checkDouble(88.9, time.getScore(), "балл критерия TIME");
    }

    private static void testEmptyAttempt(Path data) throws Exception {
        TrainingCenter center = new TrainingCenter();
        center.loadFromDirectory(data);
        Session session = center.getSessions().get("S-2026-101");
        Scenario scenario = center.getScenarios().get("SC-001");
        Attempt empty = new Attempt("A-EMPTY", session, 3,
                "2026-11-01T10:20:00", "2026-11-01T10:21:30", "completed", null);
        empty.evaluate(scenario, session.checkEquipment());
        checkDouble(90.0, empty.getDurationSec(), "длительность пустой попытки по отметкам времени");
        checkDouble(25.0, empty.getTotalScore(), "итоговый балл пустой попытки");
        checkTrue(!empty.isPassed(), "пустая попытка не должна быть зачтена");
        AttemptCriterionResult time = criterionResult(empty, "TIME");
        AttemptCriterionResult accuracy = criterionResult(empty, "ACCURACY");
        checkDouble(0.0, time.getScore(), "балл TIME пустой попытки");
        checkTrue(!time.isPassed(), "TIME пустой попытки не должен быть пройден");
        checkDouble(0.0, accuracy.getScore(), "балл ACCURACY пустой попытки");
        checkTrue(!accuracy.isPassed(), "ACCURACY пустой попытки не должен быть пройден");
        String report = empty.buildReport(scenario, empty.getEquipmentIssues());
        checkTrue(report.contains("Действия в попытке не зарегистрированы"),
                "в отчёте должно быть пояснение об отсутствии действий");
    }

    private static void testInterruptedAttempt(Path data) throws Exception {
        TrainingCenter center = new TrainingCenter();
        center.loadFromDirectory(data);
        Session session = center.getSessions().get("S-2026-101");
        Scenario scenario = center.getScenarios().get("SC-001");
        Attempt interrupted = new Attempt("A-INT", session, 3,
                "2026-11-01T10:20:00", "2026-11-01T10:21:30", "interrupted", "сбой шлема");
        interrupted.registerActions(center.getAttempts().get("A-2026-101-1").getActions());
        interrupted.evaluate(scenario, session.checkEquipment());
        checkDouble(100.0, interrupted.getTotalScore(), "балл прерванной попытки по критериям");
        checkTrue(!interrupted.isPassed(), "прерванная попытка не должна быть зачтена");
        String report = interrupted.buildReport(scenario, interrupted.getEquipmentIssues());
        checkTrue(report.contains("Статус попытки: interrupted"), "в отчёте должен быть статус interrupted");
        checkTrue(report.contains("Причина прерывания: сбой шлема"), "в отчёте должна быть причина прерывания");
        checkTrue(report.contains("— не зачтено"), "прерванная попытка должна быть не зачтена");
        boolean hasReason = interrupted.getRecommendations().stream()
                .anyMatch(item -> item.getText().contains("Попытка не завершена")
                        && item.getText().contains("сбой шлема"));
        checkTrue(hasReason, "в рекомендациях должна быть причина прерывания");
        boolean hasSuccess = interrupted.getRecommendations().stream()
                .anyMatch(item -> item.getText().contains("выполнено успешно"));
        checkTrue(!hasSuccess, "для прерванной попытки не должно быть рекомендации об успехе");
    }

    private static void testEquipmentFailure(Path data) throws Exception {
        TrainingCenter center = new TrainingCenter();
        center.loadFromDirectory(data);
        Session session = center.getSessions().get("S-2026-101");
        Equipment helmet = center.getEquipment().get("EQ-01");
        session.addEquipmentCheck(new EquipmentCheck("CH-TEST", session, helmet,
                "2026-11-01T09:50:00", "failed", "шлем не отвечает"));
        center.evaluateAll();
        List<String> reports = center.buildReports();
        Attempt first = center.getAttempts().get("A-2026-101-1");
        checkTrue(first.isNotAdmitted(), "попытка должна быть не допущена");
        checkTrue(!first.isPassed(), "попытка с неисправным оборудованием не должна быть зачтена");
        checkTrue(!reports.isEmpty(), "отчёты должны быть сформированы");
        String report = reports.get(0);
        checkTrue(report.contains("Проверка оборудования: выявлены проблемы"),
                "в отчёте должны быть перечислены проблемы оборудования");
        checkTrue(report.contains("CH-TEST"), "в отчёте должна быть указана проблемная проверка");
        checkTrue(report.contains("Статус попытки: не допущена"), "статус попытки должен быть «не допущена»");
        checkTrue(report.contains("— не допущена"), "итоговая строка должна содержать «не допущена»");
        boolean hasReason = first.getRecommendations().stream()
                .anyMatch(item -> item.getText().contains("Попытка не допущена"));
        checkTrue(hasReason, "в рекомендациях должна быть причина недопуска");
    }

    private static void testEncapsulation(Path data) throws Exception {
        TrainingCenter center = new TrainingCenter();
        center.loadFromDirectory(data);
        center.evaluateAll();
        Scenario scenario = center.getScenarios().get("SC-001");
        Attempt attempt = center.getAttempts().get("A-2026-101-1");
        Session session = center.getSessions().get("S-2026-101");

        expectThrows(UnsupportedOperationException.class, () -> center.getInstructors().clear(),
                "getInstructors() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> center.getTrainees().clear(),
                "getTrainees() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> center.getScenarios().clear(),
                "getScenarios() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> center.getCriteria().clear(),
                "getCriteria() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> center.getEquipment().clear(),
                "getEquipment() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> center.getSessions().clear(),
                "getSessions() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> center.getAttempts().clear(),
                "getAttempts() должен возвращать неизменяемую карту");
        expectThrows(UnsupportedOperationException.class, () -> scenario.getSteps().clear(),
                "getSteps() должен возвращать неизменяемый список");
        expectThrows(UnsupportedOperationException.class, () -> scenario.getCriteria().clear(),
                "getCriteria() должен возвращать неизменяемый список");
        expectThrows(UnsupportedOperationException.class, () -> attempt.getActions().clear(),
                "getActions() должен возвращать неизменяемый список");
        expectThrows(UnsupportedOperationException.class, () -> attempt.getCriterionResults().clear(),
                "getCriterionResults() должен возвращать неизменяемый список");
        expectThrows(UnsupportedOperationException.class, () -> attempt.getRecommendations().clear(),
                "getRecommendations() должен возвращать неизменяемый список");
        expectThrows(UnsupportedOperationException.class, () -> session.getEquipmentChecks().clear(),
                "getEquipmentChecks() должен возвращать неизменяемый список");
        expectThrows(UnsupportedOperationException.class, () -> session.getAttempts().clear(),
                "getAttempts() должен возвращать неизменяемый список");

        Scenario custom = new Scenario("SC-SORT", "Сортировка", "Экскаватор", "Базовый", 80.0);
        custom.addStep(new ScenarioStep("SC-SORT", 2, "B", "Второй"));
        custom.addStep(new ScenarioStep("SC-SORT", 1, "A", "Первый"));
        Criterion criterion = new Criterion("C", "Критерий", "sequence", "нарушений", 10.0);
        custom.addCriterion(new ScenarioCriterion(custom, criterion, 1.0, 0.0, 2));
        custom.addCriterion(new ScenarioCriterion(custom, criterion, 1.0, 0.0, 1));
        custom.sortByOrder();
        checkEquals(1, custom.getSteps().get(0).getStepNo(), "шаги должны сортироваться внутри Scenario");
        checkEquals(1, custom.getCriteria().get(0).getSortOrder(),
                "критерии должны сортироваться внутри Scenario");
    }

    private static void testCsvValidation(Path data) throws Exception {
        Path tempMissing = copyData(data);
        try {
            replaceLine(tempMissing.resolve("equipment.csv"), "EQ-02", "EQ-02,Левый контроллер");
            IllegalArgumentException error = expectThrows(IllegalArgumentException.class,
                    () -> new TrainingCenter().loadFromDirectory(tempMissing),
                    "строка с недостающими полями должна отклоняться");
            checkTrue(error.getMessage().contains("equipment.csv"), "в ошибке должно быть имя файла");
            checkTrue(error.getMessage().contains("строка 3"), "в ошибке должен быть номер строки");
            checkTrue(error.getMessage().contains("ожидалось 5 полей"), "в ошибке должно быть число полей");
        } finally {
            deleteDirectory(tempMissing);
        }

        Path tempQuoted = copyData(data);
        try {
            replaceLine(tempQuoted.resolve("instructors.csv"), "I-01",
                    "I-01,\"Иванов, И. И.\",Инструктор производственного обучения");
            TrainingCenter center = new TrainingCenter();
            center.loadFromDirectory(tempQuoted);
            checkEquals("Иванов, И. И.", center.getInstructors().get("I-01").getFullName(),
                    "поле в кавычках с запятой должно читаться целиком");
            center.evaluateAll();
            checkTrue(center.buildReports().get(0).contains("Инструктор: Иванов, И. И."),
                    "ФИО инструктора с запятой должно попасть в отчёт");
        } finally {
            deleteDirectory(tempQuoted);
        }

        Path tempDuplicate = copyData(data);
        try {
            appendLine(tempDuplicate.resolve("instructors.csv"), "I-01,Другой Инструктор,Инструктор");
            IllegalArgumentException error = expectThrows(IllegalArgumentException.class,
                    () -> new TrainingCenter().loadFromDirectory(tempDuplicate),
                    "повторяющийся идентификатор должен отклоняться");
            checkTrue(error.getMessage().contains("instructors.csv"), "в ошибке должно быть имя файла");
            checkTrue(error.getMessage().contains("повторяющийся идентификатор"),
                    "в ошибке должно быть указано на повтор идентификатора");
            checkTrue(error.getMessage().contains("I-01"), "в ошибке должен быть указан идентификатор");
        } finally {
            deleteDirectory(tempDuplicate);
        }

        Path tempNumber = copyData(data);
        try {
            replaceLine(tempNumber.resolve("scenarios.csv"), "SC-001",
                    "SC-001,Разработка грунта в котловане (базовое упражнение),"
                            + "Гидравлический экскаватор,Базовый,abc");
            IllegalArgumentException error = expectThrows(IllegalArgumentException.class,
                    () -> new TrainingCenter().loadFromDirectory(tempNumber),
                    "нечисловое значение должно отклоняться");
            checkTrue(error.getMessage().contains("scenarios.csv"), "в ошибке должно быть имя файла");
            checkTrue(error.getMessage().contains("строка 2"), "в ошибке должен быть номер строки");
            checkTrue(error.getMessage().contains("passing_score"), "в ошибке должно быть имя поля");
            checkTrue(error.getMessage().contains("должно быть числом"), "в ошибке должен быть понятный текст");
        } finally {
            deleteDirectory(tempNumber);
        }
    }

    private static void testRecommendationByRule() {
        Criterion fuel = new Criterion("FUEL", "Расход топлива", "time_limit", "л", 0.0);
        Scenario scenario = new Scenario("SC-FUEL", "Расход топлива", "Экскаватор", "Базовый", 60.0);
        scenario.addStep(new ScenarioStep("SC-FUEL", 1, "MOVE_TO_START", "Занять позицию"));
        scenario.addCriterion(new ScenarioCriterion(scenario, fuel, 1.0, 10.0, 1));
        Instructor instructor = new Instructor("I-1", "Инструктор", "Инструктор");
        Trainee trainee = new Trainee("T-1", "Обучающийся", "ИКБО-31-24", "Начальный");
        Session session = new Session("S-1", instructor, trainee, scenario,
                "2026-01-01T10:00:00", "completed");
        Attempt attempt = new Attempt("A-1", session, 1,
                "2026-01-01T10:00:00", "2026-01-01T10:00:20", "completed", null);
        attempt.registerAction(new ActionEvent(1, "MOVE_TO_START", 0.0, false, false, null));
        attempt.evaluate(scenario, List.of());
        checkDouble(50.0, attempt.getTotalScore(), "балл по критерию с правилом time_limit");
        checkTrue(!attempt.isPassed(), "попытка с превышением времени не должна быть зачтена");
        checkEquals(1, attempt.getRecommendations().size(), "должна быть одна рекомендация");
        String text = attempt.getRecommendations().get(0).getText();
        checkEquals("Сократите время выполнения упражнения: 20.0 с при допустимых 10.0 с.", text,
                "рекомендация должна выбираться по правилу time_limit, а не по коду критерия");
    }

    private static void testUnknownRule() {
        Criterion unknown = new Criterion("X", "Неизвестный критерий", "unknown_rule", "ед", 0.0);
        Scenario scenario = new Scenario("SC-X", "Тест", "Экскаватор", "Базовый", 80.0);
        scenario.addStep(new ScenarioStep("SC-X", 1, "MOVE_TO_START", "Занять позицию"));
        scenario.addCriterion(new ScenarioCriterion(scenario, unknown, 1.0, 0.0, 1));
        Instructor instructor = new Instructor("I-1", "Инструктор", "Инструктор");
        Trainee trainee = new Trainee("T-1", "Обучающийся", "ИКБО-31-24", "Начальный");
        Session session = new Session("S-1", instructor, trainee, scenario,
                "2026-01-01T10:00:00", "completed");
        Attempt attempt = new Attempt("A-1", session, 1,
                "2026-01-01T10:00:00", "2026-01-01T10:00:10", "completed", null);
        attempt.registerAction(new ActionEvent(1, "MOVE_TO_START", 0.0, false, false, null));
        IllegalArgumentException error = expectThrows(IllegalArgumentException.class,
                () -> attempt.evaluate(scenario, List.of()),
                "неизвестный тип правила должен отклоняться");
        checkTrue(error.getMessage().contains("Неподдерживаемый тип правила критерия"),
                "сообщение должно указывать на неизвестный тип правила");
    }

    private static void testEquipmentAndEventChecks() {
        Scenario scenario = new Scenario("SC-E", "Тест", "Экскаватор", "Базовый", 80.0);
        Instructor instructor = new Instructor("I-1", "Инструктор", "Инструктор");
        Trainee trainee = new Trainee("T-1", "Обучающийся", "ИКБО-31-24", "Начальный");
        Session session = new Session("S-1", instructor, trainee, scenario,
                "2026-01-01T10:00:00", "completed");
        List<String> noChecks = session.checkEquipment();
        checkEquals(1, noChecks.size(), "без проверок оборудования должна быть одна проблема");
        checkTrue(noChecks.get(0).contains("Проверки оборудования отсутствуют"),
                "должно сообщаться об отсутствии проверок");

        Equipment broken = new Equipment("EQ-1", "VR-шлем", "VR-шлем", "SN-1", "неисправно");
        session.addEquipmentCheck(new EquipmentCheck("CH-1", session, broken,
                "2026-01-01T09:50:00", "passed", ""));
        List<String> brokenIssues = session.checkEquipment();
        checkTrue(brokenIssues.stream().anyMatch(text -> text.contains("неисправно")),
                "неисправное оборудование должно попадать в список проблем");

        expectThrows(IllegalArgumentException.class,
                () -> new ActionEvent(1, " ", 0.0, false, false, null),
                "пустой код действия должен отклоняться");
        expectThrows(IllegalArgumentException.class,
                () -> new ActionEvent(1, "MOVE", -1.0, false, false, null),
                "отрицательное время события должно отклоняться");
        expectThrows(IllegalArgumentException.class,
                () -> new ActionEvent(1, "MOVE", 0.0, false, false, -0.1),
                "отрицательная ошибка позиционирования должна отклоняться");
    }

    private static Path copyData(Path source) throws IOException {
        Path temp = Files.createTempDirectory("trainer-test-");
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(source, "*.csv")) {
            for (Path file : stream) {
                Files.copy(file, temp.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return temp;
    }

    private static void replaceLine(Path file, String prefix, String replacement) throws IOException {
        List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith(prefix)) {
                lines.set(i, replacement);
                break;
            }
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    private static void appendLine(Path file, String line) throws IOException {
        List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
        lines.add(line);
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    private static void deleteDirectory(Path directory) {
        try (Stream<Path> walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // временный каталог очищается по возможности
                }
            });
        } catch (IOException ignored) {
            // временный каталог очищается по возможности
        }
    }
}
