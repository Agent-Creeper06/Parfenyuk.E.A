package trainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Сервисный класс предметной области: загружает данные из CSV,
 * хранит коллекции сущностей и координирует оценивание попыток.
 */
public class TrainingCenter {
    private static final double WEIGHT_SUM_TOLERANCE = 1e-6;

    private final Map<String, Instructor> instructors = new LinkedHashMap<>();
    private final Map<String, Trainee> trainees = new LinkedHashMap<>();
    private final Map<String, Scenario> scenarios = new LinkedHashMap<>();
    private final Map<String, Criterion> criteria = new LinkedHashMap<>();
    private final Map<String, Equipment> equipment = new LinkedHashMap<>();
    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Map<String, Attempt> attempts = new LinkedHashMap<>();

    /** Строка CSV вместе с номером строки в файле (для сообщений об ошибках). */
    private record CsvRow(int lineNo, String[] values) {
    }

    /** Неизменяемое представление справочника инструкторов. */
    public Map<String, Instructor> getInstructors() {
        return Collections.unmodifiableMap(instructors);
    }

    /** Неизменяемое представление справочника обучающихся. */
    public Map<String, Trainee> getTrainees() {
        return Collections.unmodifiableMap(trainees);
    }

    /** Неизменяемое представление справочника сценариев. */
    public Map<String, Scenario> getScenarios() {
        return Collections.unmodifiableMap(scenarios);
    }

    /** Неизменяемое представление справочника критериев. */
    public Map<String, Criterion> getCriteria() {
        return Collections.unmodifiableMap(criteria);
    }

    /** Неизменяемое представление справочника оборудования. */
    public Map<String, Equipment> getEquipment() {
        return Collections.unmodifiableMap(equipment);
    }

    /** Неизменяемое представление журнала занятий. */
    public Map<String, Session> getSessions() {
        return Collections.unmodifiableMap(sessions);
    }

    /** Неизменяемое представление журнала попыток. */
    public Map<String, Attempt> getAttempts() {
        return Collections.unmodifiableMap(attempts);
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
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), instructors.containsKey(row[0]), "instructor_id", row[0]);
            instructors.put(row[0], new Instructor(row[0], row[1], row[2]));
        }
    }

    private void loadTrainees(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), trainees.containsKey(row[0]), "trainee_id", row[0]);
            trainees.put(row[0], new Trainee(row[0], row[1], row[2], row[3]));
        }
    }

    private void loadCriteria(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), criteria.containsKey(row[0]), "criterion_code", row[0]);
            Criterion criterion = new Criterion(
                    row[0], row[1], row[2], row[3],
                    parseDoubleField(row[4], path, record.lineNo(), "penalty_per_unit")
            );
            criteria.put(criterion.getCode(), criterion);
        }
    }

    private void loadScenarios(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), scenarios.containsKey(row[0]), "scenario_id", row[0]);
            Scenario scenario = new Scenario(row[0], row[1], row[2], row[3],
                    parseDoubleField(row[4], path, record.lineNo(), "passing_score"));
            scenarios.put(scenario.getId(), scenario);
        }
    }

    private void loadScenarioSteps(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            Scenario scenario = scenarios.get(row[0]);
            if (scenario == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": сценарий не найден: " + row[0]);
            }
            int stepNo = parseIntField(row[1], path, record.lineNo(), "step_no");
            scenario.addStep(new ScenarioStep(row[0], stepNo, row[2], row[3]));
        }
    }

    private void loadScenarioCriteria(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            Scenario scenario = scenarios.get(row[0]);
            Criterion criterion = criteria.get(row[1]);
            if (scenario == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": сценарий не найден: " + row[0]);
            }
            if (criterion == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": критерий не найден: " + row[1]);
            }
            scenario.addCriterion(new ScenarioCriterion(
                    scenario, criterion,
                    parseDoubleField(row[2], path, record.lineNo(), "weight"),
                    parseDoubleField(row[3], path, record.lineNo(), "threshold_value"),
                    parseIntField(row[4], path, record.lineNo(), "sort_order")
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
            scenario.sortByOrder();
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
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), equipment.containsKey(row[0]), "equipment_id", row[0]);
            equipment.put(row[0], new Equipment(row[0], row[1], row[2], row[3], row[4]));
        }
    }

    private void loadSessions(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), sessions.containsKey(row[0]), "session_id", row[0]);
            Instructor instructor = instructors.get(row[1]);
            Trainee trainee = trainees.get(row[2]);
            Scenario scenario = scenarios.get(row[3]);
            if (instructor == null || trainee == null || scenario == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": не найдены связанные записи для занятия: " + row[0]);
            }
            Session session = new Session(row[0], instructor, trainee, scenario, row[4], row[5]);
            sessions.put(session.getId(), session);
        }
    }

    private void loadEquipmentChecks(Path path) throws IOException {
        Set<String> checkIds = new HashSet<>();
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), checkIds.contains(row[0]), "check_id", row[0]);
            Session session = sessions.get(row[1]);
            Equipment item = equipment.get(row[2]);
            if (session == null || item == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": не найдены связанные записи для проверки оборудования: " + row[0]);
            }
            EquipmentCheck check = new EquipmentCheck(row[0], session, item, row[3], row[4], row[5]);
            session.addEquipmentCheck(check);
            checkIds.add(row[0]);
        }
    }

    private void loadAttempts(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            checkDuplicate(path, record.lineNo(), attempts.containsKey(row[0]), "attempt_id", row[0]);
            Session session = sessions.get(row[1]);
            if (session == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": занятие не найдено: " + row[1]);
            }
            String interruptionReason = row[6].trim().isEmpty() ? null : row[6].trim();
            Attempt attempt = new Attempt(
                    row[0], session,
                    parseIntField(row[2], path, record.lineNo(), "attempt_number"),
                    row[3], row[4], row[5], interruptionReason
            );
            session.addAttempt(attempt);
            attempts.put(attempt.getId(), attempt);
        }
    }

    private void loadActionEvents(Path path) throws IOException {
        for (CsvRow record : readRows(path)) {
            String[] row = record.values();
            Attempt attempt = attempts.get(row[1]);
            if (attempt == null) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": попытка не найдена: " + row[1]);
            }
            int eventNo = parseIntField(row[2], path, record.lineNo(), "event_no");
            double time = parseDoubleField(row[3], path, record.lineNo(), "event_time_sec");
            String actionCode = row[4];
            boolean collision = parseBoolean(row[5]);
            boolean zoneViolation = parseBoolean(row[6]);
            Double targetError = parseOptionalDoubleField(row[7], path, record.lineNo(), "target_error_m");
            ActionEvent event;
            try {
                event = new ActionEvent(eventNo, actionCode, time, collision, zoneViolation, targetError);
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + record.lineNo()
                        + ": " + error.getMessage(), error);
            }
            attempt.registerAction(event);
        }
    }

    /** Оценить все загруженные попытки: сначала проверка оборудования, затем оценивание. */
    public void evaluateAll() {
        for (Attempt attempt : attempts.values()) {
            Session session = attempt.getSession();
            List<String> issues = session.checkEquipment();
            attempt.evaluate(session.getScenario(), issues);
        }
    }

    /** Сформировать текстовые отчёты по всем попыткам в порядке загрузки. */
    public List<String> buildReports() {
        List<String> reports = new ArrayList<>();
        for (Attempt attempt : attempts.values()) {
            Session session = attempt.getSession();
            Scenario scenario = loadScenario(session.getScenario().getId());
            reports.add(attempt.buildReport(scenario, attempt.getEquipmentIssues()));
        }
        return reports;
    }

    private static boolean parseBoolean(String value) {
        String text = value == null ? "" : value.trim().toLowerCase();
        return text.equals("true") || text.equals("1") || text.equals("yes") || text.equals("да");
    }

    private static int parseIntField(String value, Path path, int lineNo, String field) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(path.getFileName() + ", строка " + lineNo
                    + ": поле " + field + " должно быть целым числом, получено '" + value + "'", error);
        }
    }

    private static double parseDoubleField(String value, Path path, int lineNo, String field) {
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(path.getFileName() + ", строка " + lineNo
                    + ": поле " + field + " должно быть числом, получено '" + value + "'", error);
        }
    }

    private static Double parseOptionalDoubleField(String value, Path path, int lineNo, String field) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return parseDoubleField(value, path, lineNo, field);
    }

    private static void checkDuplicate(Path path, int lineNo, boolean exists, String idName, String id) {
        if (exists) {
            throw new IllegalArgumentException(path.getFileName() + ", строка " + lineNo
                    + ": повторяющийся идентификатор " + idName + " = " + id);
        }
    }

    private static List<CsvRow> readRows(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IOException("Не найден файл данных: " + path);
        }
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<CsvRow> rows = new ArrayList<>();
        int expectedFields = -1;
        boolean headerSeen = false;
        for (int i = 0; i < lines.size(); i++) {
            int lineNo = i + 1;
            String line = lines.get(i);
            if (i == 0 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            if (line.trim().isEmpty()) {
                continue;
            }
            String[] fields = parseCsvLine(line, path, lineNo);
            if (!headerSeen) {
                expectedFields = fields.length;
                headerSeen = true;
                continue;
            }
            if (fields.length != expectedFields) {
                throw new IllegalArgumentException(path.getFileName() + ", строка " + lineNo
                        + ": ожидалось " + expectedFields + " полей, получено " + fields.length);
            }
            rows.add(new CsvRow(lineNo, fields));
        }
        if (!headerSeen) {
            throw new IllegalArgumentException(path.getFileName() + ": отсутствует строка заголовка");
        }
        return rows;
    }

    /** Разбор строки CSV с поддержкой полей в кавычках и удвоенных кавычек. */
    private static String[] parseCsvLine(String line, Path path, int lineNo) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean fieldWasQuoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else if (ch == '"' && current.length() == 0 && !fieldWasQuoted) {
                inQuotes = true;
                fieldWasQuoted = true;
            } else if (ch == ',') {
                fields.add(current.toString());
                current.setLength(0);
                fieldWasQuoted = false;
            } else {
                current.append(ch);
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException(path.getFileName() + ", строка " + lineNo
                    + ": незакрытая кавычка");
        }
        fields.add(current.toString());
        return fields.toArray(new String[0]);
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
