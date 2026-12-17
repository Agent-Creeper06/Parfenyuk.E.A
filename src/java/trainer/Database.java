package trainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Подключение к реляционной СУБД H2 (embedded, файловая база) и выполнение SQL-скриптов.
 * Пароль по умолчанию пустой только для локальной учебной БД; для других режимов
 * параметры подключения задаются переменными окружения TRAINER_DB_USER / TRAINER_DB_PASSWORD.
 */
public class Database {
    private final String jdbcUrl;
    private final String user;
    private final String password;

    public Database(String dbPath) {
        this(dbPath, "sa", "");
    }

    public Database(String dbPath, String user, String password) {
        if (dbPath == null || dbPath.trim().isEmpty()) {
            throw new IllegalArgumentException("Не задан путь к базе данных");
        }
        String trimmed = dbPath.trim();
        if (trimmed.startsWith("jdbc:")) {
            this.jdbcUrl = trimmed;
        } else {
            String absolute = Paths.get(trimmed).toAbsolutePath().normalize().toString().replace('\\', '/');
            this.jdbcUrl = "jdbc:h2:file:" + absolute;
        }
        this.user = user == null || user.isEmpty() ? "sa" : user;
        this.password = password == null ? "" : password;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public String getDisplayPath() {
        return jdbcUrl.startsWith("jdbc:h2:file:") ? jdbcUrl.substring("jdbc:h2:file:".length()) : jdbcUrl;
    }

    public Connection open() throws SQLException {
        try {
            return DriverManager.getConnection(jdbcUrl, user, password);
        } catch (SQLException error) {
            String message = error.getMessage() == null ? "" : error.getMessage();
            if (message.contains("No suitable driver")) {
                throw new SQLException("Не найден JDBC-драйвер H2: добавьте lib/h2-2.3.232.jar в classpath "
                        + "(-cp \"out;lib/h2-2.3.232.jar\")", error);
            }
            throw error;
        }
    }

    /** Выполнить SQL-скрипт (schema.sql, seed.sql или другой скрипт из файла). */
    public void runScript(Path script) throws SQLException, IOException {
        if (!Files.isRegularFile(script)) {
            throw new IOException("Не найден SQL-скрипт: " + script);
        }
        String sql = Files.readString(script, StandardCharsets.UTF_8);
        List<String> statements = splitStatements(sql);
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            for (String single : statements) {
                if (!single.isBlank()) {
                    statement.execute(single);
                }
            }
        }
    }

    /** Удалить все объекты текущей схемы (используется командой reset перед schema.sql). */
    public void dropAllObjects() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("DROP ALL OBJECTS");
        }
    }

    /** Закрыть файловую базу (полезно перед удалением временного файла в тестах). */
    public void shutdown() {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        } catch (SQLException ignored) {
            // база уже закрыта или соединение недоступно
        }
    }

    /**
     * Разбить SQL-скрипт на отдельные операторы по ';' с учётом строковых литералов
     * и комментариев (строчных -- и блочных). Этого достаточно для скриптов проекта.
     */
    static List<String> splitStatements(String script) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        for (int i = 0; i < script.length(); i++) {
            char ch = script.charAt(i);
            char next = i + 1 < script.length() ? script.charAt(i + 1) : '\0';
            if (inLineComment) {
                if (ch == '\n') {
                    inLineComment = false;
                    current.append(ch);
                }
                continue;
            }
            if (inBlockComment) {
                if (ch == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                }
                continue;
            }
            if (inSingleQuote) {
                current.append(ch);
                if (ch == '\'') {
                    if (next == '\'') {
                        current.append(next);
                        i++;
                    } else {
                        inSingleQuote = false;
                    }
                }
                continue;
            }
            if (inDoubleQuote) {
                current.append(ch);
                if (ch == '"') {
                    if (next == '"') {
                        current.append(next);
                        i++;
                    } else {
                        inDoubleQuote = false;
                    }
                }
                continue;
            }
            if (ch == '-' && next == '-') {
                inLineComment = true;
                i++;
                continue;
            }
            if (ch == '/' && next == '*') {
                inBlockComment = true;
                i++;
                continue;
            }
            if (ch == '\'') {
                inSingleQuote = true;
                current.append(ch);
            } else if (ch == '"') {
                inDoubleQuote = true;
                current.append(ch);
            } else if (ch == ';') {
                String single = current.toString().trim();
                if (!single.isEmpty()) {
                    result.add(single);
                }
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        String tail = current.toString().trim();
        if (!tail.isEmpty()) {
            result.add(tail);
        }
        return result;
    }
}
