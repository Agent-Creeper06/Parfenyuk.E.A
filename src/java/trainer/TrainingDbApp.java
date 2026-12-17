package trainer;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Консольный интерфейс объектно-ориентированной версии КТ4 с хранением данных в СУБД H2.
 * Пользовательский ввод отделён от бизнес-логики (классы предметной области) и слоя
 * доступа к данным (JdbcTrainerRepository).
 */
public class TrainingDbApp {
    private static final String DEFAULT_DB = "data/trainer";

    @FunctionalInterface
    private interface CommandBody {
        int run(List<String> args) throws Exception;
    }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        PrintStream err = new PrintStream(
                new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8);
        int exitCode = run(args, out, err);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        List<String> positional = new ArrayList<>();
        String dbPath = envOrDefault("TRAINER_DB", DEFAULT_DB);
        String sqlDirArg = null;
        String user = envOrDefault("TRAINER_DB_USER", "sa");
        String password = envOrDefault("TRAINER_DB_PASSWORD", "");
        try {
            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--db" -> dbPath = requireOptionValue(args, ++i, "--db");
                    case "--sql-dir" -> sqlDirArg = requireOptionValue(args, ++i, "--sql-dir");
                    case "--user" -> user = requireOptionValue(args, ++i, "--user");
                    case "--password" -> password = requireOptionValue(args, ++i, "--password");
                    default -> positional.add(arg);
                }
            }
            final String sqlDirOption = sqlDirArg;
            Database database = new Database(dbPath, user, password);
            JdbcTrainerRepository repository = new JdbcTrainerRepository(database);
            if (positional.isEmpty() || "help".equals(positional.get(0)) || "--help".equals(positional.get(0))) {
                printUsage(out);
                return 0;
            }
            String command = positional.get(0);
            List<String> commandArgs = positional.subList(1, positional.size());
            CommandBody body = switch (command) {
                case "init" -> rest -> {
                    requireArgs(rest, 0, "init");
                    database.runScript(findSqlDir(sqlDirOption).resolve("schema.sql"));
                    out.println("База данных инициализирована по schema.sql: " + database.getDisplayPath());
                    return 0;
                };
                case "seed" -> rest -> {
                    requireArgs(rest, 0, "seed");
                    database.runScript(findSqlDir(sqlDirOption).resolve("seed.sql"));
                    out.println("Демонстрационные данные загружены по seed.sql.");
                    return 0;
                };
                case "reset" -> rest -> {
                    requireArgs(rest, 0, "reset");
                    Path sqlDir = findSqlDir(sqlDirOption);
                    database.dropAllObjects();
                    database.runScript(sqlDir.resolve("schema.sql"));
                    database.runScript(sqlDir.resolve("seed.sql"));
                    out.println("База данных пересоздана и заполнена демонстрационными данными: "
                            + database.getDisplayPath());
                    return 0;
                };
                case "check-equipment" -> rest -> {
                    requireArgs(rest, 1, "check-equipment <sessionId>");
                    Session session = repository.loadSession(rest.get(0));
                    List<String> issues = session.checkEquipment();
                    out.println("Проверка оборудования занятия " + session.getId() + ":");
                    if (issues.isEmpty()) {
                        out.println("Проблем не выявлено: оборудование готово.");
                    } else {
                        for (String issue : issues) {
                            out.println("  - " + issue);
                        }
                    }
                    return 0;
                };
                case "scenario" -> rest -> {
                    requireArgs(rest, 1, "scenario <scenarioId>");
                    printScenario(repository.loadScenario(rest.get(0)), out);
                    return 0;
                };
                case "register-event" -> rest -> {
                    requireArgs(rest, 4, "register-event <attemptId> <eventNo> <timeSec> <actionCode> "
                            + "[collision] [zoneViolation] [targetErrorM]");
                    String attemptId = rest.get(0);
                    int eventNo = parseInteger(rest.get(1), "eventNo");
                    double time = parseDouble(rest.get(2), "timeSec");
                    String actionCode = rest.get(3);
                    boolean collision = rest.size() > 4 && parseBoolean(rest.get(4));
                    boolean zoneViolation = rest.size() > 5 && parseBoolean(rest.get(5));
                    Double targetError = rest.size() > 6 && !rest.get(6).isBlank()
                            && !"null".equalsIgnoreCase(rest.get(6))
                            ? parseDouble(rest.get(6), "targetErrorM") : null;
                    ActionEvent event = new ActionEvent(eventNo, actionCode, time,
                            collision, zoneViolation, targetError);
                    String actionId = repository.addActionEvent(attemptId, event);
                    out.println("Событие " + actionId + " добавлено в попытку " + attemptId
                            + ". Оценка попытки сброшена, требуется повторное оценивание.");
                    return 0;
                };
                case "evaluate" -> rest -> {
                    requireArgs(rest, 1, "evaluate <attemptId>");
                    out.println(evaluateAndSave(repository, rest.get(0)));
                    return 0;
                };
                case "evaluate-all" -> rest -> {
                    requireArgs(rest, 0, "evaluate-all");
                    List<String> attemptIds = repository.listAttemptIds();
                    if (attemptIds.isEmpty()) {
                        out.println("Попытки отсутствуют.");
                        return 0;
                    }
                    List<String> reports = new ArrayList<>();
                    for (String attemptId : attemptIds) {
                        reports.add(evaluateAndSave(repository, attemptId));
                    }
                    out.println(String.join("\n\n", reports));
                    return 0;
                };
                case "report" -> rest -> {
                    requireArgs(rest, 1, "report <attemptId>");
                    Attempt attempt = repository.loadAttemptForReport(rest.get(0));
                    Scenario scenario = attempt.getSession().getScenario();
                    out.println(attempt.buildReport(scenario, attempt.getEquipmentIssues()));
                    return 0;
                };
                default -> throw new IllegalArgumentException("Неизвестная команда: " + command
                        + ". Используйте help для списка команд.");
            };
            return body.run(commandArgs);
        } catch (Exception error) {
            err.println("Ошибка: " + error.getMessage());
            return 1;
        }
    }

    private static String evaluateAndSave(JdbcTrainerRepository repository, String attemptId) throws SQLException {
        Attempt attempt = repository.loadAttemptForEvaluation(attemptId);
        Scenario scenario = attempt.getSession().getScenario();
        List<String> issues = attempt.getSession().checkEquipment();
        attempt.evaluate(scenario, issues);
        repository.saveEvaluation(attemptId, attempt);
        return attempt.buildReport(scenario, issues);
    }

    private static void printScenario(Scenario scenario, PrintStream out) {
        out.println("Сценарий " + scenario.getId() + " — " + scenario.getTitle());
        out.println("Тип машины: " + scenario.getMachineType()
                + "; уровень сложности: " + scenario.getDifficultyLevel()
                + "; проходной балл: " + format1(scenario.getPassingScore()));
        out.println("Шаги (" + scenario.getSteps().size() + "):");
        for (ScenarioStep step : scenario.getSteps()) {
            out.println("  " + step.getStepNo() + ". " + step.getActionCode() + " — " + step.getTitle());
        }
        out.println("Критерии (" + scenario.getCriteria().size() + "):");
        for (ScenarioCriterion item : scenario.getCriteria()) {
            Criterion criterion = item.getCriterion();
            out.println("  " + criterion.getCode() + " — " + criterion.getName()
                    + " (правило " + criterion.getRuleType() + "), вес "
                    + format2(item.getWeight()) + ", порог " + format2(item.getThresholdValue())
                    + " " + criterion.getUnit());
        }
    }

    private static Path findSqlDir(String explicit) {
        if (explicit != null) {
            Path dir = Paths.get(explicit);
            if (!Files.isRegularFile(dir.resolve("schema.sql"))) {
                throw new IllegalArgumentException("В каталоге " + dir + " не найден schema.sql");
            }
            return dir;
        }
        for (Path candidate : List.of(Paths.get("db"), Paths.get("../../db"), Paths.get("../db"))) {
            if (Files.isRegularFile(candidate.resolve("schema.sql"))) {
                return candidate;
            }
        }
        throw new IllegalArgumentException("Каталог db с файлами schema.sql/seed.sql не найден; "
                + "запустите команду из каталога src/java или укажите --sql-dir <путь>");
    }

    private static String requireOptionValue(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Не указано значение параметра " + option);
        }
        return args[index];
    }

    private static void requireArgs(List<String> args, int minimum, String usage) {
        if (args.size() < minimum) {
            throw new IllegalArgumentException("Недостаточно аргументов. Использование: " + usage);
        }
    }

    private static int parseInteger(String value, String name) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Параметр " + name + " должен быть целым числом: " + value);
        }
    }

    private static double parseDouble(String value, String name) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Параметр " + name + " должен быть числом: " + value);
        }
    }

    private static boolean parseBoolean(String value) {
        String text = value.trim().toLowerCase(Locale.ROOT);
        if (text.equals("true") || text.equals("1") || text.equals("yes") || text.equals("да")) {
            return true;
        }
        if (text.equals("false") || text.equals("0") || text.equals("no") || text.equals("нет")) {
            return false;
        }
        throw new IllegalArgumentException("Логический параметр должен быть true/false: " + value);
    }

    private static String format1(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String format2(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String envOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private static void printUsage(PrintStream out) {
        out.println("Программа оценивания попыток VR-тренажёра (КТ4, Java 21 + H2 через JDBC).");
        out.println("Использование: java -cp \"out;lib/h2-2.3.232.jar\" trainer.TrainingDbApp [параметры] <команда> [аргументы]");
        out.println("Параметры:");
        out.println("  --db <путь>       файл БД H2 (по умолчанию data/trainer; также переменная TRAINER_DB)");
        out.println("  --sql-dir <путь>  каталог с schema.sql и seed.sql (по умолчанию ищется db или ../../db)");
        out.println("  --user <имя>      пользователь БД (по умолчанию sa; также TRAINER_DB_USER)");
        out.println("  --password <пароль> пароль БД (по умолчанию пустой; также TRAINER_DB_PASSWORD)");
        out.println("Команды:");
        out.println("  help                                      эта справка");
        out.println("  init                                      создать таблицы по schema.sql");
        out.println("  seed                                      загрузить демонстрационные данные по seed.sql");
        out.println("  reset                                     удалить схему, создать заново и загрузить seed.sql");
        out.println("  check-equipment <sessionId>               операция 1: проверить оборудование занятия");
        out.println("  scenario <scenarioId>                     операция 2: загрузить сценарий, шаги и критерии");
        out.println("  register-event <attemptId> <eventNo> <timeSec> <actionCode> [collision] [zoneViolation] [targetErrorM]");
        out.println("                                            операция 3: добавить событие попытки в БД");
        out.println("  evaluate <attemptId>                      операция 4: оценить попытку и сохранить результаты");
        out.println("  evaluate-all                              оценить все попытки");
        out.println("  report <attemptId>                        операция 5: отчёт по сохранённым в БД результатам");
    }
}
