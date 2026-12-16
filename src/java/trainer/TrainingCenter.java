package trainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Сервисный класс предметной области: загружает данные из CSV,
 * хранит коллекции сущностей и координирует оценивание попыток.
 */
public class TrainingCenter {
    private static final double WEIGHT_SUM_TOLERANCE = 1e-6;

    private final Map<String, Instructor> instructors = new HashMap<>();
    private final Map<String, Trainee> trainees = new HashMap<>();
    private final Map<String, Scenario> scenarios = new LinkedHashMap<>();
    private final Map<String, Criterion> criteria = new HashMap<>();
    private final Map<String, Equipment> equipment = new LinkedHashMap<>();
    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Map<String, Attempt> attempts = new LinkedHashMap<>();

    public Map<String, Instructor> getInstructors() {
        return instructors;
    }

    public Map<String, Trainee> getTrainees() {
        return trainees;
    }

    public Map<String, Scenario> getScenarios() {
        return scenarios;
    }

    public Map<String, Criterion> getCriteria() {
        return criteria;
    }

    public Map<String, Equipment> getEquipment() {
        return equipment;
    }

    public Map<String, Session> getSessions() {
        return sessions;
    }

    public Map<String, Attempt> getAttempts() {
        return attempts;
    }

    /** Операция 2. Загрузить (получить) сценарий упражнения по идентификатору. */
    public Scenario loadScenario(String scenarioId) {
        Scenario scenario = scenarios.get(scenarioId);
        if (scenario == null) {
            throw new IllegalArgumentException("Сценарий не найден: " + scenarioId);
        }
        return scenario;
    }

    /** Загрузить все таблицы логической модели из каталога CSV-файлов. */
    public void loadFromDirectory(Path dataDir) throws IOException {
        loadInstructors(dataDir.resolve("instructors.csv"));
        loadTrainees(dataDir.resolve("trainees.csv"));
        loadCriteria(dataDir.resolve("criteria.csv"));
        loadScenarios(dataDir.resolve("scenarios.csv"));
        loadScenarioSteps(dataDir.resolve("scenario_steps.csv"));
        loadScenarioCriteria(dataDir.resolve("scenario_criteria.csv"));
        validateScenarios();
        loadEquipment(dataDir.resolve("equipment.csv"));
        loadSessions(dataDir.resolve("sessions.csv"));
        loadEquipmentChecks(dataDir.resolve("equipment_checks.csv"));
        loadAttempts(dataDir.resolve("attempts.csv"));
        loadActionEvents(dataDir.resolve("action_events.csv"));
    }

    private void loadInstructors(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            instructors.put(row[0], new Instructor(row[0], row[1], row[2]));
        }
    }

    private void loadTrainees(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            trainees.put(row[0], new Trainee(row[0], row[1], row[2], row[3]));
        }
    }

    private void loadCriteria(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Criterion criterion = new Criterion(
                    row[0], row[1], row[2], row[3],
                    row.length > 4 && !row[4].trim().isEmpty() ? Double.parseDouble(row[4]) : 0.0
            );
            criteria.put(criterion.getCode(), criterion);
        }
    }

    private void loadScenarios(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Scenario scenario = new Scenario(row[0], row[1], row[2], row[3], Double.parseDouble(row[4]));
            scenarios.put(scenario.getId(), scenario);
        }
    }

    private void loadScenarioSteps(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Scenario scenario = scenarios.get(row[0]);
            if (scenario == null) {
                throw new IllegalArgumentException("Сценарий не найден: " + row[0]);
            }
            scenario.addStep(new ScenarioStep(row[0], Integer.parseInt(row[1]), row[2], row[3]));
        }
    }

    private void loadScenarioCriteria(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Scenario scenario = scenarios.get(row[0]);
            Criterion criterion = criteria.get(row[1]);
            if (scenario == null) {
                throw new IllegalArgumentException("Сценарий не найден: " + row[0]);
            }
            if (criterion == null) {
                throw new IllegalArgumentException("Критерий не найден: " + row[1]);
            }
            scenario.addCriterion(new ScenarioCriterion(
                    scenario, criterion, Double.parseDouble(row[2]),
                    Double.parseDouble(row[3]), Integer.parseInt(row[4])
            ));
        }
    }

    private void validateScenarios() {
        for (Scenario scenario : scenarios.values()) {
            if (scenario.getSteps().isEmpty()) {
                throw new IllegalArgumentException("В сценарии отсутствуют шаги: " + scenario.getId());
            }
            if (scenario.getCriteria().isEmpty()) {
                throw new IllegalArgumentException("Для сценария не заданы критерии оценки: " + scenario.getId());
            }
            scenario.getSteps().sort(Comparator.comparingInt(ScenarioStep::getStepNo));
            scenario.getCriteria().sort(Comparator.comparingInt(ScenarioCriterion::getSortOrder));
            double weightSum = 0.0;
            for (ScenarioCriterion item : scenario.getCriteria()) {
                weightSum += item.getWeight();
            }
            if (Math.abs(weightSum - 1.0) > WEIGHT_SUM_TOLERANCE) {
                throw new IllegalArgumentException("Сумма весов критериев сценария не равна 1.0: " + weightSum);
            }
        }
    }

    private void loadEquipment(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            equipment.put(row[0], new Equipment(row[0], row[1], row[2], row[3], row[4]));
        }
    }

    private void loadSessions(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Instructor instructor = instructors.get(row[1]);
            Trainee trainee = trainees.get(row[2]);
            Scenario scenario = scenarios.get(row[3]);
            if (instructor == null || trainee == null || scenario == null) {
                throw new IllegalArgumentException("Не найдены связанные записи для занятия: " + row[0]);
            }
            Session session = new Session(row[0], instructor, trainee, scenario, row[4], row[5]);
            sessions.put(session.getId(), session);
        }
    }

    private void loadEquipmentChecks(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Session session = sessions.get(row[1]);
            Equipment item = equipment.get(row[2]);
            if (session == null || item == null) {
                throw new IllegalArgumentException("Не найдены связанные записи для проверки оборудования: " + row[0]);
            }
            EquipmentCheck check = new EquipmentCheck(row[0], session, item, row[3], row[4], row[5]);
            session.addEquipmentCheck(check);
        }
    }

    private void loadAttempts(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Session session = sessions.get(row[1]);
            if (session == null) {
                throw new IllegalArgumentException("Занятие не найдено: " + row[1]);
            }
            String interruptionReason = row.length > 6 && !row[6].trim().isEmpty() ? row[6].trim() : null;
            Attempt attempt = new Attempt(
                    row[0], session, Integer.parseInt(row[2]), row[3], row[4], row[5], interruptionReason
            );
            session.addAttempt(attempt);
            attempts.put(attempt.getId(), attempt);
        }
    }

    private void loadActionEvents(Path path) throws IOException {
        for (String[] row : readRows(path)) {
            Attempt attempt = attempts.get(row[1]);
            if (attempt == null) {
                throw new IllegalArgumentException("Попытка не найдена: " + row[1]);
            }
            int eventNo = Integer.parseInt(row[2]);
            double time = Double.parseDouble(row[3]);
            String actionCode = row[4];
            boolean collision = parseBoolean(row[5]);
            boolean zoneViolation = parseBoolean(row[6]);
            Double targetError = row.length > 7 && !row[7].trim().isEmpty()
                    ? Double.valueOf(row[7].trim()) : null;
            ActionEvent event = new ActionEvent(eventNo, actionCode, time, collision, zoneViolation, targetError);
            attempt.registerAction(event);
        }
    }

    /** Оценить все загруженные попытки. */
    public void evaluateAll() {
        for (Attempt attempt : attempts.values()) {
            attempt.evaluate(attempt.getSession().getScenario());
        }
    }

    /** Сформировать текстовые отчёты по всем попыткам в порядке загрузки. */
    public List<String> buildReports() {
        List<String> reports = new ArrayList<>();
        for (Attempt attempt : attempts.values()) {
            Session session = attempt.getSession();
            Scenario scenario = loadScenario(session.getScenario().getId());
            List<String> issues = session.checkEquipment();
            reports.add(attempt.buildReport(scenario, issues));
        }
        return reports;
    }

    private static boolean parseBoolean(String value) {
        String text = value == null ? "" : value.trim().toLowerCase();
        return text.equals("true") || text.equals("1") || text.equals("yes") || text.equals("да");
    }

    private static List<String[]> readRows(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IOException("Не найден файл данных: " + path);
        }
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (i == 0 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            if (line.trim().isEmpty()) {
                continue;
            }
            if (i == 0) {
                continue; // заголовок CSV
            }
            rows.add(line.split(",", -1));
        }
        return rows;
    }

    /** Точка входа командной строки объектно-ориентированной версии (КТ3). */
    public static void main(String[] args) {
        java.io.PrintStream out = new java.io.PrintStream(
                new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8);
        java.io.PrintStream err = new java.io.PrintStream(
                new java.io.FileOutputStream(java.io.FileDescriptor.err), true, StandardCharsets.UTF_8);
        String dataDir = args.length > 0 ? args[0] : "data";
        try {
            TrainingCenter center = new TrainingCenter();
            center.loadFromDirectory(java.nio.file.Paths.get(dataDir));
            center.evaluateAll();
            List<String> reports = center.buildReports();
            out.print(String.join("\n\n", reports));
            out.println();
        } catch (Exception error) {
            err.println("Ошибка: " + error.getMessage());
            System.exit(1);
        }
    }
}
