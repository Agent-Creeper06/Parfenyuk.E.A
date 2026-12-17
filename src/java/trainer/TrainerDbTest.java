package trainer;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Интеграционные тесты КТ4 без сторонних библиотек: работают с реальной файловой БД H2
 * через JDBC. Запуск из каталога src/java:
 * java -cp "out;lib/h2-2.3.232.jar" trainer.TrainerDbTest
 */
public class TrainerDbTest {
    private static int total;
    private static int failed;
    private static String sqlDir;
    private static String dbPath;
    private static String lastOut;
    private static String lastErr;

    @FunctionalInterface
    private interface TestBody {
        void run() throws Exception;
    }

    public static void main(String[] args) {
        System.setOut(new PrintStream(
                new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8));
        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory("trainer-db-test-");
            Path dbFile = tempDir.resolve("trainer");
            dbPath = dbFile.toString();
            sqlDir = findSqlDir(args.length > 0 ? args[0] : null).toString();

            run("инициализация схемы и загрузка seed.sql", TrainerDbTest::testInitSeed);
            run("операция 1: check-equipment (норма и отказ)", TrainerDbTest::testCheckEquipment);
            run("операция 2: scenario (норма и неизвестный сценарий)", TrainerDbTest::testScenario);
            run("report до оценивания возвращает ошибку", TrainerDbTest::testReportBeforeEvaluate);
            run("операция 4: evaluate попытки 1 (100.0, зачтено, 90.0 с)", TrainerDbTest::testEvaluateAttempt1);
            run("операция 4: evaluate попытки 2 (32.2, TIME 88.9)", TrainerDbTest::testEvaluateAttempt2);
            run("граничный случай: пустая попытка 3", TrainerDbTest::testEmptyAttempt);
            run("статус interrupted: попытка 4 не засчитывается", TrainerDbTest::testInterruptedAttempt);
            run("проблемы оборудования: попытка A-2026-102-1 не допущена", TrainerDbTest::testEquipmentFailure);
            run("операция 3: register-event и сброс устаревшей оценки", TrainerDbTest::testRegisterEvent);
            run("негативные сценарии register-event и evaluate", TrainerDbTest::testNegativeCommands);
            run("интеграционный тест: evaluate-all и report после перезапуска", TrainerDbTest::testPersistenceAndEvaluateAll);
        } catch (Exception error) {
            failed++;
            System.out.println("FAIL  подготовка тестового окружения: " + error.getMessage());
        } finally {
            if (dbPath != null) {
                new Database(dbPath).shutdown();
            }
            if (tempDir != null) {
                deleteDirectory(tempDir);
            }
        }
        System.out.println();
        System.out.println("Всего: " + total + ", провалено: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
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

    private static void testInitSeed() throws Exception {
        int code = app("init");
        checkEquals(0, code, "код возврата init, stderr=" + lastErr);
        checkTrue(lastOut.contains("инициализирована"), "сообщение init");
        code = app("seed");
        checkEquals(0, code, "код возврата seed, stderr=" + lastErr);
        checkTrue(lastOut.contains("загружены"), "сообщение seed");

        JdbcTrainerRepository repository = repository();
        List<String> attempts = repository.listAttemptIds();
        checkEquals(List.of("A-2026-101-1", "A-2026-101-2", "A-2026-101-3",
                "A-2026-101-4", "A-2026-102-1"), attempts, "состав попыток из seed.sql");
        Scenario scenario = repository.loadScenario("SC-001");
        checkEquals(9, scenario.getSteps().size(), "число шагов сценария");
        checkEquals(4, scenario.getCriteria().size(), "число критериев сценария");
        checkEquals(true, scenario.getSteps().get(0).getStepNo() == 1, "шаги упорядочены по номеру");
        checkEquals("SEQ", scenario.getCriteria().get(0).getCriterion().getCode(), "критерии упорядочены");
    }

    private static void testCheckEquipment() throws Exception {
        int code = app("check-equipment", "S-2026-101");
        checkEquals(0, code, "код возврата check-equipment S-2026-101");
        checkTrue(lastOut.contains("Проблем не выявлено"), "исправное оборудование S-2026-101");
        code = app("check-equipment", "S-2026-102");
        checkEquals(0, code, "код возврата check-equipment S-2026-102");
        checkTrue(lastOut.contains("CH-005"), "проблемная проверка CH-005 в выводе");
        checkTrue(lastOut.contains("не пройдена: failed"), "текст проблемы проверки");
        code = app("check-equipment", "S-999");
        checkEquals(1, code, "код возврата для несуществующего занятия");
        checkTrue(lastErr.contains("Занятие не найдено"), "сообщение о неизвестном занятии");
    }

    private static void testScenario() throws Exception {
        int code = app("scenario", "SC-001");
        checkEquals(0, code, "код возврата scenario SC-001");
        checkTrue(lastOut.contains("Шаги (9)"), "число шагов в выводе");
        checkTrue(lastOut.contains("Критерии (4)"), "число критериев в выводе");
        checkTrue(lastOut.contains("MOVE_TO_START"), "шаг сценария в выводе");
        checkTrue(lastOut.contains("SEQ"), "критерий в выводе");
        code = app("scenario", "SC-999");
        checkEquals(1, code, "код возврата для несуществующего сценария");
        checkTrue(lastErr.contains("Сценарий не найден"), "сообщение о неизвестном сценарии");
    }

    private static void testReportBeforeEvaluate() throws Exception {
        int code = app("report", "A-2026-101-1");
        checkEquals(1, code, "report до evaluate должен завершаться ошибкой");
        checkTrue(lastErr.contains("ещё не оценена"), "сообщение о неоценённой попытке");
    }

    private static void testEvaluateAttempt1() throws Exception {
        int code = app("evaluate", "A-2026-101-1");
        checkEquals(0, code, "код возврата evaluate A-2026-101-1, stderr=" + lastErr);
        checkTrue(lastOut.contains("Длительность: 90.0 с"), "длительность попытки 1");
        checkTrue(lastOut.contains("Итоговый балл: 100.0 из 100.0 (порог 80.0) — зачтено"), "итог попытки 1");
        checkTrue(lastOut.contains("Нарушений последовательности: 0, пропущено шагов: 0"), "алгоритм 1 на попытке 1");

        Attempt stored = repository().loadAttemptForReport("A-2026-101-1");
        checkTrue(stored.isPassed(), "признак зачёта сохранён в БД");
        checkDouble(100.0, stored.getTotalScore(), "итоговый балл сохранён в БД");
        checkDouble(90.0, stored.getDurationSec(), "длительность восстановлена по отметкам времени");
        checkEquals(4, stored.getCriterionResults().size(), "число результатов по критериям в БД");
        checkEquals(1, stored.getRecommendations().size(), "число рекомендаций в БД");
        checkTrue(stored.getRecommendations().get(0).getText().contains("выполнено успешно"),
                "рекомендация сохранена в БД");
    }

    private static void testEvaluateAttempt2() throws Exception {
        int code = app("evaluate", "A-2026-101-2");
        checkEquals(0, code, "код возврата evaluate A-2026-101-2, stderr=" + lastErr);
        checkTrue(lastOut.contains("Длительность: 135.0 с"), "длительность попытки 2");
        checkTrue(lastOut.contains("Итоговый балл: 32.2 из 100.0 (порог 80.0) — не зачтено"), "итог попытки 2");
        checkTrue(lastOut.contains("TIME — Время выполнения упражнения: значение 135.00 с, балл 88.9"),
                "балл TIME попытки 2");
        checkTrue(lastOut.contains("Нарушений последовательности: 6, пропущено шагов: 6"), "алгоритм 1 на попытке 2");

        Attempt stored = repository().loadAttemptForReport("A-2026-101-2");
        checkTrue(!stored.isPassed(), "незачтённая попытка сохранена как не зачтённая");
        checkDouble(32.2, stored.getTotalScore(), "итоговый балл попытки 2 в БД");
        checkEquals(6, stored.getSequenceViolations(), "нарушения последовательности из алгоритма 1");
        checkEquals(6, stored.getMissedSteps(), "пропущенные шаги из алгоритма 1");
        checkEquals(4, stored.getCriterionResults().size(), "четыре результата по критериям");
        checkEquals(4, stored.getRecommendations().size(), "четыре рекомендации в БД");
        AttemptCriterionResult time = stored.getCriterionResults().stream()
                .filter(item -> "TIME".equals(item.getCriterionCode())).findFirst().orElseThrow();
        checkDouble(135.0, time.getRawValue(), "raw_value TIME");
        checkDouble(88.9, time.getScore(), "score TIME");
    }

    private static void testEmptyAttempt() throws Exception {
        int code = app("evaluate", "A-2026-101-3");
        checkEquals(0, code, "код возврата evaluate пустой попытки, stderr=" + lastErr);
        checkTrue(lastOut.contains("Длительность: 90.0 с"), "длительность пустой попытки по отметкам времени");
        checkTrue(lastOut.contains("Итоговый балл: 25.0 из 100.0 (порог 80.0) — не зачтено"), "итог пустой попытки");
        checkTrue(lastOut.contains("TIME — Время выполнения упражнения: значение 0.00 с, балл 0.0"),
                "TIME пустой попытки — 0 баллов");
        checkTrue(lastOut.contains("ACCURACY — Точность достижения целевой позиции ковша: значение 0.00 м, балл 0.0"),
                "ACCURACY пустой попытки — 0 баллов");
        checkTrue(lastOut.contains("Действия в попытке не зарегистрированы"), "пояснение в рекомендациях");
        Attempt stored = repository().loadAttemptForReport("A-2026-101-3");
        checkTrue(!stored.isPassed(), "пустая попытка не зачтена в БД");
        checkDouble(25.0, stored.getTotalScore(), "балл пустой попытки в БД");
    }

    private static void testInterruptedAttempt() throws Exception {
        int code = app("evaluate", "A-2026-101-4");
        checkEquals(0, code, "код возврата evaluate прерванной попытки, stderr=" + lastErr);
        checkTrue(lastOut.contains("Статус попытки: interrupted"), "статус interrupted в отчёте");
        checkTrue(lastOut.contains("Причина прерывания: сбой шлема"), "причина прерывания в отчёте");
        checkTrue(lastOut.contains("Итоговый балл: 100.0 из 100.0 (порог 80.0) — не зачтено"),
                "прерванная попытка не зачтена несмотря на 100 баллов");
        checkTrue(lastOut.contains("Попытка не завершена (статус: interrupted): сбой шлема"),
                "причина в рекомендациях");
        Attempt stored = repository().loadAttemptForReport("A-2026-101-4");
        checkTrue(!stored.isPassed(), "признак passed=false сохранён для interrupted");
        checkDouble(100.0, stored.getTotalScore(), "балл по критериям сохранён");
    }

    private static void testEquipmentFailure() throws Exception {
        int code = app("evaluate", "A-2026-102-1");
        checkEquals(0, code, "код возврата evaluate попытки с неисправным оборудованием, stderr=" + lastErr);
        checkTrue(lastOut.contains("Проверка оборудования: выявлены проблемы"), "проблемы оборудования в отчёте");
        checkTrue(lastOut.contains("CH-005"), "проблемная проверка CH-005 в отчёте");
        checkTrue(lastOut.contains("Статус попытки: не допущена"), "статус «не допущена» в отчёте");
        checkTrue(lastOut.contains("— не допущена"), "итоговая строка «не допущена»");
        checkTrue(lastOut.contains("Попытка не допущена: проверка оборудования не пройдена"),
                "рекомендация о недопуске");
        Attempt stored = repository().loadAttemptForReport("A-2026-102-1");
        checkTrue(stored.isNotAdmitted(), "признак недопуска восстановлен по проблемам оборудования");
        checkTrue(!stored.isPassed(), "попытка не допущена и не зачтена");
    }

    private static void testRegisterEvent() throws Exception {
        JdbcTrainerRepository repository = repository();
        checkEquals(0, repository.loadAttemptForEvaluation("A-2026-101-3").getActions().size(),
                "до register-event у попытки 3 нет событий");
        int code = app("register-event", "A-2026-101-3", "1", "0.0", "MOVE_TO_START", "true", "false", "0.12");
        checkEquals(0, code, "код возврата register-event, stderr=" + lastErr);
        checkTrue(lastOut.contains("добавлено в попытку A-2026-101-3"), "сообщение register-event");

        Attempt loaded = repository.loadAttemptForEvaluation("A-2026-101-3");
        checkEquals(1, loaded.getActions().size(), "событие сохранено в БД");
        ActionEvent event = loaded.getActions().get(0);
        checkEquals("MOVE_TO_START", event.getActionCode(), "код действия сохранён");
        checkEquals(true, event.isCollision(), "признак collision сохранён");
        checkDouble(0.12, event.getTargetErrorM(), "ошибка позиционирования сохранена");

        code = app("report", "A-2026-101-3");
        checkEquals(1, code, "после изменения событий старая оценка должна быть сброшена");
        checkTrue(lastErr.contains("ещё не оценена"), "сообщение о необходимости повторного оценивания");

        code = app("evaluate", "A-2026-101-3");
        checkEquals(0, code, "повторное оценивание после register-event, stderr=" + lastErr);
        checkTrue(lastOut.contains("Итоговый балл: 57.5 из 100.0 (порог 80.0) — не зачтено"),
                "новый балл после добавления события");
    }

    private static void testNegativeCommands() throws Exception {
        JdbcTrainerRepository repository = repository();
        int code = app("register-event", "A-2026-101-3", "1", "5.0", "BOOM_LOWER");
        checkEquals(1, code, "повторный event_no должен отклоняться");
        checkTrue(lastErr.contains("уже существует"), "сообщение о повторном номере события");
        checkEquals(1, repository.loadAttemptForEvaluation("A-2026-101-3").getActions().size(),
                "после ошибки число событий не изменилось");

        code = app("register-event", "A-2026-101-3", "2", "-1.0", "BOOM_LOWER");
        checkEquals(1, code, "отрицательное время события должно отклоняться");
        checkTrue(lastErr.contains("Отрицательное время события"), "сообщение о времени события");
        checkEquals(1, repository.loadAttemptForEvaluation("A-2026-101-3").getActions().size(),
                "после ошибки транзакция не добавила событие");

        code = app("register-event", "A-999", "1", "0.0", "MOVE_TO_START");
        checkEquals(1, code, "несуществующая попытка должна отклоняться");
        checkTrue(lastErr.contains("Попытка не найдена"), "сообщение о неизвестной попытке");

        code = app("evaluate", "A-999");
        checkEquals(1, code, "evaluate несуществующей попытки должен завершаться ошибкой");
        checkTrue(lastErr.contains("Попытка не найдена"), "сообщение evaluate о неизвестной попытке");
    }

    private static void testPersistenceAndEvaluateAll() throws Exception {
        int code = app("reset");
        checkEquals(0, code, "код возврата reset, stderr=" + lastErr);
        code = app("evaluate-all");
        checkEquals(0, code, "код возврата evaluate-all, stderr=" + lastErr);
        checkTrue(countOccurrences(lastOut, "=== Отчёт о попытке") == 5, "оценены все 5 попыток");
        checkTrue(lastOut.contains("Итоговый балл: 32.2"), "итог попытки 2 в evaluate-all");
        checkTrue(lastOut.contains("Итоговый балл: 25.0"), "итог пустой попытки в evaluate-all");
        checkTrue(lastOut.contains("— не допущена"), "недопуск попытки 102-1 в evaluate-all");

        code = app("report", "A-2026-101-2");
        checkEquals(0, code, "report в отдельном вызове после evaluate-all, stderr=" + lastErr);
        checkTrue(lastOut.contains("Длительность: 135.0 с"), "длительность из сохранённых данных");
        checkTrue(lastOut.contains("Итоговый балл: 32.2 из 100.0 (порог 80.0) — не зачтено"),
                "сохранённый итог попытки 2");
        checkTrue(lastOut.contains("TIME — Время выполнения упражнения: значение 135.00 с, балл 88.9"),
                "сохранённый результат TIME");

        Attempt stored = repository().loadAttemptForReport("A-2026-101-2");
        checkEquals(4, stored.getCriterionResults().size(), "результаты по критериям прочитаны из БД");
        checkEquals(4, stored.getRecommendations().size(), "рекомендации прочитаны из БД");
    }

    private static JdbcTrainerRepository repository() {
        return new JdbcTrainerRepository(new Database(dbPath));
    }

    private static int app(String... commandArgs) {
        List<String> args = new ArrayList<>();
        args.add("--db");
        args.add(dbPath);
        if (sqlDir != null) {
            args.add("--sql-dir");
            args.add(sqlDir);
        }
        for (String arg : commandArgs) {
            args.add(arg);
        }
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            int code = TrainingDbApp.run(args.toArray(new String[0]), out, err);
            lastOut = outBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
            lastErr = errBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
            return code;
        }
    }

    private static Path findSqlDir(String explicit) {
        if (explicit != null) {
            return Paths.get(explicit);
        }
        String property = System.getProperty("trainer.sqlDir");
        if (property != null && !property.isBlank()) {
            return Paths.get(property);
        }
        for (Path candidate : List.of(Paths.get("db"), Paths.get("../../db"), Paths.get("../db"))) {
            if (Files.isRegularFile(candidate.resolve("schema.sql"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("Не найден каталог db с schema.sql");
    }

    private static void deleteDirectory(Path directory) {
        try (Stream<Path> walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // временный каталог очищается по возможности
                }
            });
        } catch (Exception ignored) {
            // временный каталог очищается по возможности
        }
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int position = 0;
        while ((position = text.indexOf(needle, position)) >= 0) {
            count++;
            position += needle.length();
        }
        return count;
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
}
