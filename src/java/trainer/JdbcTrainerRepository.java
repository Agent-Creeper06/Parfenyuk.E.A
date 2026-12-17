package trainer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Слой доступа к данным: чтение и запись предметных объектов в реляционную БД H2
 * через JDBC. Все запросы параметризованы; операции, меняющие несколько связанных
 * записей, выполняются в транзакции.
 */
public class JdbcTrainerRepository {
    private static final DateTimeFormatter ISO_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final Database database;

    public JdbcTrainerRepository(Database database) {
        this.database = database;
    }

    public Scenario loadScenario(String scenarioId) throws SQLException {
        try (Connection connection = database.open()) {
            return loadScenario(connection, scenarioId);
        }
    }

    public Session loadSession(String sessionId) throws SQLException {
        try (Connection connection = database.open()) {
            return loadSession(connection, sessionId);
        }
    }

    /** Загрузить попытку, занятие, сценарий и события для оценивания. */
    public Attempt loadAttemptForEvaluation(String attemptId) throws SQLException {
        try (Connection connection = database.open()) {
            return loadAttemptBase(connection, attemptId).attempt();
        }
    }

    /**
     * Загрузить попытку с ранее сохранёнными результатами оценивания для команды report.
     * Баллы и рекомендации читаются из таблиц attempt_criterion_result и recommendation.
     */
    public Attempt loadAttemptForReport(String attemptId) throws SQLException {
        try (Connection connection = database.open()) {
            AttemptBase base = loadAttemptBase(connection, attemptId);
            if (base.totalScore() == null || base.passed() == null) {
                throw new IllegalStateException("Попытка " + attemptId
                        + " ещё не оценена; выполните команду evaluate " + attemptId);
            }
            List<AttemptCriterionResult> results = loadStoredResults(connection, attemptId);
            if (results.isEmpty()) {
                throw new IllegalStateException("Результаты оценки попытки " + attemptId
                        + " не найдены; выполните команду evaluate " + attemptId + " повторно");
            }
            List<Recommendation> recommendations = loadStoredRecommendations(connection, attemptId);
            Attempt attempt = base.attempt();
            Scenario scenario = attempt.getSession().getScenario();
            List<String> issues = attempt.getSession().checkEquipment();
            attempt.restoreEvaluation(scenario, base.totalScore(), base.passed(),
                    results, recommendations, issues);
            return attempt;
        }
    }

    /** Сохранить результаты оценивания попытки в транзакции. */
    public void saveEvaluation(String attemptId, Attempt attempt) throws SQLException {
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE attempt SET total_score = ?, passed = ? WHERE id_attempt = ?")) {
                    update.setDouble(1, attempt.getTotalScore());
                    update.setBoolean(2, attempt.isPassed());
                    update.setString(3, attemptId);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalArgumentException("Попытка не найдена: " + attemptId);
                    }
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM attempt_criterion_result WHERE id_attempt = ?")) {
                    delete.setString(1, attemptId);
                    delete.executeUpdate();
                }
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO attempt_criterion_result "
                                + "(id_attempt, criterion_code, raw_value, score, passed) VALUES (?, ?, ?, ?, ?)")) {
                    for (AttemptCriterionResult result : attempt.getCriterionResults()) {
                        insert.setString(1, attemptId);
                        insert.setString(2, result.getCriterionCode());
                        insert.setDouble(3, result.getRawValue());
                        insert.setDouble(4, result.getScore());
                        insert.setBoolean(5, result.isPassed());
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM recommendation WHERE id_attempt = ?")) {
                    delete.setString(1, attemptId);
                    delete.executeUpdate();
                }
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO recommendation "
                                + "(id_recommendation, id_attempt, criterion_code, priority, text) "
                                + "VALUES (?, ?, ?, ?, ?)")) {
                    int index = 1;
                    for (Recommendation recommendation : attempt.getRecommendations()) {
                        insert.setString(1, makeId("R-", attemptId, index, 30));
                        insert.setString(2, attemptId);
                        if (recommendation.getCriterionCode() == null) {
                            insert.setNull(3, Types.VARCHAR);
                        } else {
                            insert.setString(3, recommendation.getCriterionCode());
                        }
                        insert.setInt(4, recommendation.getPriority());
                        insert.setString(5, recommendation.getText());
                        insert.addBatch();
                        index++;
                    }
                    insert.executeBatch();
                }
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                try {
                    connection.rollback();
                } catch (SQLException ignored) {
                    // сохраняем исходную ошибку
                }
                throw error;
            }
        }
    }

    /**
     * Добавить событие попытки (операция 3) и в той же транзакции сбросить устаревшую
     * оценку попытки: total_score/passed и связанные результаты и рекомендации.
     */
    public String addActionEvent(String attemptId, ActionEvent event) throws SQLException {
        if (event == null) {
            throw new IllegalArgumentException("Событие не задано");
        }
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement check = connection.prepareStatement(
                        "SELECT 1 FROM attempt WHERE id_attempt = ?")) {
                    check.setString(1, attemptId);
                    try (ResultSet rs = check.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalArgumentException("Попытка не найдена: " + attemptId);
                        }
                    }
                }
                try (PreparedStatement check = connection.prepareStatement(
                        "SELECT 1 FROM action_event WHERE id_attempt = ? AND event_no = ?")) {
                    check.setString(1, attemptId);
                    check.setInt(2, event.getEventNo());
                    try (ResultSet rs = check.executeQuery()) {
                        if (rs.next()) {
                            throw new IllegalArgumentException("Событие с номером "
                                    + event.getEventNo() + " уже существует в попытке " + attemptId);
                        }
                    }
                }
                String actionId = makeId("AE-", attemptId, event.getEventNo(), 20);
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO action_event (id_action, id_attempt, event_no, event_time_sec, "
                                + "action_code, collision, zone_violation, target_error_m) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                    insert.setString(1, actionId);
                    insert.setString(2, attemptId);
                    insert.setInt(3, event.getEventNo());
                    insert.setDouble(4, event.getEventTimeSec());
                    insert.setString(5, event.getActionCode());
                    insert.setBoolean(6, event.isCollision());
                    insert.setBoolean(7, event.isZoneViolation());
                    if (event.getTargetErrorM() == null) {
                        insert.setNull(8, Types.DOUBLE);
                    } else {
                        insert.setDouble(8, event.getTargetErrorM());
                    }
                    insert.executeUpdate();
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM attempt_criterion_result WHERE id_attempt = ?")) {
                    delete.setString(1, attemptId);
                    delete.executeUpdate();
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM recommendation WHERE id_attempt = ?")) {
                    delete.setString(1, attemptId);
                    delete.executeUpdate();
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE attempt SET total_score = NULL, passed = NULL WHERE id_attempt = ?")) {
                    update.setString(1, attemptId);
                    update.executeUpdate();
                }
                connection.commit();
                return actionId;
            } catch (SQLException | RuntimeException error) {
                try {
                    connection.rollback();
                } catch (SQLException ignored) {
                    // сохраняем исходную ошибку
                }
                throw error;
            }
        }
    }

    public List<String> listAttemptIds() throws SQLException {
        List<String> ids = new ArrayList<>();
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id_attempt FROM attempt ORDER BY id_attempt");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getString(1));
            }
        }
        return ids;
    }

    private Scenario loadScenario(Connection connection, String scenarioId) throws SQLException {
        String title;
        String machineType;
        String difficultyLevel;
        double passingScore;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT title, machine_type, difficulty_level, passing_score "
                        + "FROM scenario WHERE id_scenario = ?")) {
            statement.setString(1, scenarioId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Сценарий не найден: " + scenarioId);
                }
                title = rs.getString("title");
                machineType = rs.getString("machine_type");
                difficultyLevel = rs.getString("difficulty_level");
                passingScore = rs.getDouble("passing_score");
            }
        }
        Scenario scenario = new Scenario(scenarioId, title, machineType, difficultyLevel, passingScore);
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT step_no, action_code, title FROM scenario_step "
                        + "WHERE scenario_id = ? ORDER BY step_no")) {
            statement.setString(1, scenarioId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    scenario.addStep(new ScenarioStep(scenarioId, rs.getInt("step_no"),
                            rs.getString("action_code"), rs.getString("title")));
                }
            }
        }
        double weightSum = 0.0;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT c.criterion_code, c.name, c.rule_type, c.unit, c.penalty_per_unit, "
                        + "sc.weight, sc.threshold_value, sc.sort_order "
                        + "FROM scenario_criterion sc "
                        + "JOIN criterion c ON c.criterion_code = sc.criterion_code "
                        + "WHERE sc.scenario_id = ? ORDER BY sc.sort_order")) {
            statement.setString(1, scenarioId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    Criterion criterion = new Criterion(
                            rs.getString("criterion_code"), rs.getString("name"),
                            rs.getString("rule_type"), rs.getString("unit"),
                            rs.getDouble("penalty_per_unit"));
                    double weight = rs.getDouble("weight");
                    weightSum += weight;
                    scenario.addCriterion(new ScenarioCriterion(
                            scenario, criterion, weight, rs.getDouble("threshold_value"),
                            rs.getInt("sort_order")));
                }
            }
        }
        if (scenario.getSteps().isEmpty()) {
            throw new IllegalArgumentException("В сценарии отсутствуют шаги: " + scenarioId);
        }
        if (scenario.getCriteria().isEmpty()) {
            throw new IllegalArgumentException("Для сценария не заданы критерии оценки: " + scenarioId);
        }
        if (Math.abs(weightSum - 1.0) > 1e-6) {
            throw new IllegalArgumentException("Сумма весов критериев сценария не равна 1.0: " + weightSum);
        }
        scenario.sortByOrder();
        return scenario;
    }

    private Session loadSession(Connection connection, String sessionId) throws SQLException {
        String instructorId;
        String traineeId;
        String scenarioId;
        String scheduledAt;
        String status;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id_instructor, id_trainee, id_scenario, scheduled_at, status "
                        + "FROM session WHERE id_session = ?")) {
            statement.setString(1, sessionId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Занятие не найдено: " + sessionId);
                }
                instructorId = rs.getString("id_instructor");
                traineeId = rs.getString("id_trainee");
                scenarioId = rs.getString("id_scenario");
                scheduledAt = toIso(rs.getTimestamp("scheduled_at"));
                status = rs.getString("status");
            }
        }
        Instructor instructor = loadInstructor(connection, instructorId);
        Trainee trainee = loadTrainee(connection, traineeId);
        Scenario scenario = loadScenario(connection, scenarioId);
        Session session = new Session(sessionId, instructor, trainee, scenario, scheduledAt, status);
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id_check, id_equipment, checked_at, result, comment "
                        + "FROM equipment_check WHERE id_session = ? ORDER BY id_check")) {
            statement.setString(1, sessionId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    Equipment equipment = loadEquipment(connection, rs.getString("id_equipment"));
                    session.addEquipmentCheck(new EquipmentCheck(
                            rs.getString("id_check"), session, equipment,
                            toIso(rs.getTimestamp("checked_at")),
                            rs.getString("result"), rs.getString("comment")));
                }
            }
        }
        return session;
    }

    private Instructor loadInstructor(Connection connection, String instructorId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT full_name, qualification FROM instructor WHERE id_instructor = ?")) {
            statement.setString(1, instructorId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Инструктор не найден: " + instructorId);
                }
                return new Instructor(instructorId, rs.getString("full_name"), rs.getString("qualification"));
            }
        }
    }

    private Trainee loadTrainee(Connection connection, String traineeId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT full_name, group_code, training_level FROM trainee WHERE id_trainee = ?")) {
            statement.setString(1, traineeId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Обучающийся не найден: " + traineeId);
                }
                return new Trainee(traineeId, rs.getString("full_name"),
                        rs.getString("group_code"), rs.getString("training_level"));
            }
        }
    }

    private Equipment loadEquipment(Connection connection, String equipmentId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT name, equipment_type, serial_number, status FROM equipment WHERE id_equipment = ?")) {
            statement.setString(1, equipmentId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Оборудование не найдено: " + equipmentId);
                }
                return new Equipment(equipmentId, rs.getString("name"),
                        rs.getString("equipment_type"), rs.getString("serial_number"),
                        rs.getString("status"));
            }
        }
    }

    private AttemptBase loadAttemptBase(Connection connection, String attemptId) throws SQLException {
        String sessionId;
        int attemptNumber;
        String startedAt;
        String finishedAt;
        String status;
        String interruptionReason;
        Double totalScore;
        Boolean passed;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id_session, attempt_number, started_at, finished_at, status, "
                        + "interruption_reason, total_score, passed FROM attempt WHERE id_attempt = ?")) {
            statement.setString(1, attemptId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Попытка не найдена: " + attemptId);
                }
                sessionId = rs.getString("id_session");
                attemptNumber = rs.getInt("attempt_number");
                startedAt = toIso(rs.getTimestamp("started_at"));
                finishedAt = toIso(rs.getTimestamp("finished_at"));
                status = rs.getString("status");
                interruptionReason = rs.getString("interruption_reason");
                Object scoreValue = rs.getObject("total_score");
                totalScore = scoreValue == null ? null : ((Number) scoreValue).doubleValue();
                Object passedValue = rs.getObject("passed");
                passed = passedValue == null ? null : (Boolean) passedValue;
            }
        }
        Session session = loadSession(connection, sessionId);
        Attempt attempt = new Attempt(attemptId, session, attemptNumber, startedAt, finishedAt,
                status, interruptionReason);
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT event_no, event_time_sec, action_code, collision, zone_violation, target_error_m "
                        + "FROM action_event WHERE id_attempt = ? ORDER BY event_no")) {
            statement.setString(1, attemptId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    Object errorValue = rs.getObject("target_error_m");
                    Double targetError = errorValue == null ? null : ((Number) errorValue).doubleValue();
                    attempt.registerAction(new ActionEvent(
                            rs.getInt("event_no"), rs.getString("action_code"),
                            rs.getDouble("event_time_sec"), rs.getBoolean("collision"),
                            rs.getBoolean("zone_violation"), targetError));
                }
            }
        }
        return new AttemptBase(attempt, totalScore, passed);
    }

    private List<AttemptCriterionResult> loadStoredResults(Connection connection, String attemptId)
            throws SQLException {
        List<AttemptCriterionResult> results = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT r.criterion_code, c.name, c.unit, sc.weight, sc.threshold_value, "
                        + "r.raw_value, r.score, r.passed "
                        + "FROM attempt_criterion_result r "
                        + "JOIN attempt a ON a.id_attempt = r.id_attempt "
                        + "JOIN session s ON s.id_session = a.id_session "
                        + "JOIN criterion c ON c.criterion_code = r.criterion_code "
                        + "JOIN scenario_criterion sc ON sc.scenario_id = s.id_scenario "
                        + "AND sc.criterion_code = r.criterion_code "
                        + "WHERE r.id_attempt = ? ORDER BY sc.sort_order")) {
            statement.setString(1, attemptId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    results.add(new AttemptCriterionResult(
                            rs.getString("criterion_code"), rs.getString("name"), rs.getString("unit"),
                            rs.getDouble("weight"), rs.getDouble("threshold_value"),
                            rs.getDouble("raw_value"), rs.getDouble("score"), rs.getBoolean("passed")));
                }
            }
        }
        return results;
    }

    private List<Recommendation> loadStoredRecommendations(Connection connection, String attemptId)
            throws SQLException {
        List<Recommendation> recommendations = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT criterion_code, priority, text FROM recommendation "
                        + "WHERE id_attempt = ? ORDER BY priority, id_recommendation")) {
            statement.setString(1, attemptId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    recommendations.add(new Recommendation(
                            rs.getString("criterion_code"), rs.getInt("priority"), rs.getString("text")));
                }
            }
        }
        return recommendations;
    }

    private static String toIso(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime().format(ISO_FORMAT);
    }

    private static String makeId(String prefix, String attemptId, Object suffix, int maxLength) {
        String tail = "-" + suffix;
        String head = prefix + attemptId;
        if (head.length() + tail.length() > maxLength) {
            head = head.substring(0, maxLength - tail.length());
        }
        return head + tail;
    }

    private record AttemptBase(Attempt attempt, Double totalScore, Boolean passed) {
    }
}
