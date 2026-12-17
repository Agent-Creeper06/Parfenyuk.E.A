# Объектно-ориентированная реализация на Java (КТ3–КТ4)

## Требования

- **JDK 21** (проверено на OpenJDK 21.0.13.1 LTS, Temurin).
- **СУБД H2 Database 2.3.232** (режим embedded, файловая база) — JDBC-драйвер `lib/h2-2.3.232.jar`.
- Инструмент сборки: **`javac`** (без Maven/Gradle). Внешняя зависимость только одна — JDBC-драйвер H2; для компиляции исходников он не требуется, нужен при запуске и тестах КТ4.
- Кодировка исходных файлов — UTF-8.

## Состав каталога

```text
src/java/
├── README.md
├── expected_output.txt          — ожидаемый вывод CSV-режима КТ3 (UTF-8 без BOM, совпадает с КТ2)
├── lib/
│   └── h2-2.3.232.jar           — JDBC-драйвер H2 Database 2.3.232 (сторонняя библиотека)
├── data/                        — CSV-данные КТ2/КТ3; сюда же при запуске создаётся файл БД H2 (*.mv.db)
└── trainer/                     — пакет с исходным кодом
    ├── Person.java              — абстрактный участник процесса
    ├── Trainee.java             — обучающийся (наследует Person)
    ├── Instructor.java          — инструктор (наследует Person)
    ├── Scenario.java            — сценарий упражнения
    ├── ScenarioStep.java        — шаг сценария
    ├── ScenarioCriterion.java   — критерий сценария (вес, порог)
    ├── Criterion.java           — критерий оценки
    ├── EvaluationRule.java      — интерфейс правила оценивания
    ├── ThresholdRule.java       — реализация EvaluationRule (sequence, safety_events)
    ├── RatioRule.java           — реализация EvaluationRule (time_limit, accuracy)
    ├── Equipment.java           — единица VR-оборудования
    ├── EquipmentCheck.java      — проверка оборудования
    ├── Session.java             — учебное занятие
    ├── Attempt.java             — попытка, оценка, отчёт, восстановление сохранённой оценки
    ├── ActionEvent.java         — событие (действие) попытки
    ├── AttemptCriterionResult.java — результат по критерию
    ├── Recommendation.java      — рекомендация
    ├── TrainingCenter.java      — CSV-режим КТ3 (загрузка CSV, оценивание, точка входа)
    ├── TrainerTest.java         — 10 тестов CSV-режима КТ3 (main, без библиотек)
    ├── Database.java            — подключение к H2, выполнение SQL-скриптов
    ├── JdbcTrainerRepository.java — слой доступа к данным: параметризованные запросы и транзакции
    ├── TrainingDbApp.java       — консольный интерфейс КТ4 (точка входа main)
    └── TrainerDbTest.java       — 12 интеграционных тестов КТ4 с реальной файловой БД H2
```

SQL-скрипты КТ4 находятся в корне проекта в каталоге `db/`: `schema.sql`, `seed.sql`, `queries.sql`. Диаграмма физической модели — `models/er_physical.drawio` и `models/er_physical.png`, протокол тестирования — `tests/test_cases.md`.

## КТ4: работа с базой данных H2

### Сборка

Из каталога `src/java`:

```powershell
javac -encoding UTF-8 -d out (Get-ChildItem trainer\*.java | ForEach-Object { $_.FullName })
```

В bash/Linux список файлов раскрывается оболочкой: `javac -encoding UTF-8 -d out trainer/*.java`.

Скомпилированные файлы (`out/`, `*.class`) в репозиторий и архив не добавляются — они исключены в `.gitignore`. Файлы БД (`*.mv.db`, `*.trace.db`, `*.lock.db`) также не коммитятся.

### Создание БД, загрузка данных и подключение

Параметры подключения задаются аргументами командной строки или переменными окружения; реальные пароли в коде и репозитории не хранятся:

| Параметр | Переменная окружения | По умолчанию | Назначение |
|---|---|---|---|
| `--db <путь>` | `TRAINER_DB` | `data/trainer` | путь к файловой БД H2 (без расширения `.mv.db`); можно передать полный `jdbc:h2:file:...` |
| `--user <имя>` | `TRAINER_DB_USER` | `sa` | пользователь БД (локальная учебная БД H2) |
| `--password <пароль>` | `TRAINER_DB_PASSWORD` | пустой | пароль БД; для учебной embedded-БД не требуется, для другого режима задавайте через переменную окружения |
| `--sql-dir <каталог>` | — | ищется `db`, `../../db`, `../db` | каталог с `schema.sql` и `seed.sql` |

Из каталога `src/java` (по умолчанию `../../db` находится автоматически, параметр `--sql-dir ..\..\db` указан явно для наглядности):

```powershell
# Создать таблицы, ограничения и индексы по schema.sql, затем загрузить демонстрационные данные
java -cp "out;lib/h2-2.3.232.jar" trainer.TrainingDbApp --db data/trainer --sql-dir ..\..\db reset

# Либо по шагам: init (schema.sql), затем seed (seed.sql)
java -cp "out;lib/h2-2.3.232.jar" trainer.TrainingDbApp --db data/trainer --sql-dir ..\..\db init
java -cp "out;lib/h2-2.3.232.jar" trainer.TrainingDbApp --db data/trainer --sql-dir ..\..\db seed
```

Для bash/Linux разделитель classpath — двоеточие: `-cp "out:lib/h2-2.3.232.jar"`.

`reset` удаляет объекты текущей схемы, заново выполняет `db/schema.sql` и загружает `db/seed.sql` — это способ восстановить исходное состояние перед повторным прогоном тестов. База создаётся с нуля по `schema.sql`; `seed.sql` содержит демонстрационные попытки A-2026-101-1…4 и попытку A-2026-102-1 с проблемной проверкой оборудования.

### Команды программы

Общий синтаксис: `java -cp "out;lib/h2-2.3.232.jar" trainer.TrainingDbApp [параметры] <команда> [аргументы]`.

| Команда | Операция | Назначение и пример |
|---|---|---|
| `help` | — | справка по командам |
| `init` | — | создать таблицы по `schema.sql` на пустой БД |
| `seed` | — | загрузить демонстрационные данные по `seed.sql` |
| `reset` | — | пересоздать схему и загрузить `seed.sql` |
| `check-equipment <sessionId>` | 1 | проверить оборудование занятия: `check-equipment S-2026-101` → «Проблем не выявлено»; `check-equipment S-2026-102` → проблема CH-005 |
| `scenario <scenarioId>` | 2 | загрузить сценарий со шагами и критериями: `scenario SC-001` → 9 шагов, 4 критерия |
| `register-event <attemptId> <eventNo> <timeSec> <actionCode> [collision] [zoneViolation] [targetErrorM]` | 3 | добавить событие в БД и сбросить устаревшую оценку попытки: `register-event A-2026-101-3 1 0.0 MOVE_TO_START true false 0.12` |
| `evaluate <attemptId>` | 4 | загрузить попытку и события из БД, оценить, сохранить результаты и рекомендации в транзакции, вывести отчёт: `evaluate A-2026-101-2` |
| `evaluate-all` | 4 | оценить все попытки из БД и вывести отчёты |
| `report <attemptId>` | 5 | вывести отчёт по сохранённым в БД результатам без повторного расчёта; если попытка не оценена — сообщение об ошибке |

Пример сквозного запуска и ожидаемого результата:

```powershell
java -cp "out;lib/h2-2.3.232.jar" trainer.TrainingDbApp --db data/trainer --sql-dir ..\..\db evaluate A-2026-101-2
```

Фрагмент вывода:

```text
Длительность: 135.0 с
Нарушений последовательности: 6, пропущено шагов: 6
TIME — Время выполнения упражнения: значение 135.00 с, балл 88.9, порог пройден: нет
Итоговый балл: 32.2 из 100.0 (порог 80.0) — не зачтено
```

После этого в отдельном запуске `report A-2026-101-2` выводит те же значения, прочитанные из таблиц `attempt`, `attempt_criterion_result`, `recommendation`. Для попытки A-2026-101-4 со статусом `interrupted` балл по критериям равен 100.0, но вердикт — «не зачтено»; для A-2026-102-1 с проблемой оборудования — «не допущена».

### Архитектура КТ4 и сохранение алгоритмов

- **Пользовательский ввод:** `TrainingDbApp` разбирает аргументы командной строки, вызывает операции и печатает результаты; сообщения об ошибках выводятся в stderr, код возврата при ошибке — 1.
- **Бизнес-логика:** классы предметной области КТ3 (`Attempt`, `Scenario`, `Session`, `EvaluationRule`, `ThresholdRule`, `RatioRule` и др.). Алгоритм 1 (сортировка событий и проверка последовательности) сохраняет сложность `O(n log n)`, алгоритм 2 (цикл по критериям с проходом по событиям) — `O(n · m)`; длительность по-прежнему берётся из `started_at`/`finished_at`.
- **Работа с данными:** `Database` управляет подключением к H2 и выполнением SQL-скриптов; `JdbcTrainerRepository` — единственный класс, содержащий SQL. Все запросы параметризованы (`PreparedStatement`), операции `saveEvaluation()` и `addActionEvent()` выполняют несколько изменений атомарно в транзакции с откатом при ошибке.
- **Соответствие таблицам:** 13 таблиц `schema.sql` повторяют 13 сущностей логической модели КТ2: `instructor`, `trainee`, `scenario`, `scenario_step`, `criterion`, `scenario_criterion`, `session`, `equipment`, `equipment_check`, `attempt`, `action_event`, `attempt_criterion_result`, `recommendation`. Связи M:N разрешены через `scenario_criterion`, `equipment_check`, `attempt_criterion_result`. Ограничения `CHECK`, `UNIQUE`, внешние ключи с `ON DELETE CASCADE`/`RESTRICT` и индексы обоснованы в отчёте КТ4 (раздел 7.1).

### Тесты КТ4 и проверка результатов в БД

Автоматизированные интеграционные тесты (`TrainerDbTest`) создают временную файловую БД H2, прогоняют 12 сценариев (инициализация/seed, операции 1–4, отрицательные и граничные случаи, `evaluate-all`, чтение сохранённого отчёта, транзакционный откат) и удаляют временный файл:

```powershell
java -cp "out;lib/h2-2.3.232.jar" trainer.TrainerDbTest
```

Ожидаемый итог: `Всего: 12, провалено: 0`. Тесты CSV-режима КТ3: `java -cp out trainer.TrainerTest` — `Всего: 10, провалено: 0`.

Проверить содержимое БД вручную можно через H2 Shell (или H2 Console/DBeaver), выполняя запросы из `db/queries.sql`, например:

```powershell
java -cp "lib/h2-2.3.232.jar" org.h2.tools.Shell -url "jdbc:h2:file:data/trainer" -user sa -password "" -sql "SELECT id_attempt, total_score, passed FROM attempt ORDER BY id_attempt;"
```

Ожидаемо после `evaluate-all`: A-2026-101-1 — 100.0 / TRUE, A-2026-101-2 — 32.2 / FALSE, A-2026-101-3 — 25.0 / FALSE, A-2026-101-4 — 100.0 / FALSE, A-2026-102-1 — 100.0 / FALSE. Полный протокол ручных сценариев с фактическими результатами — в `tests/test_cases.md`.

## КТ3: CSV-режим (сохранён для совместимости)

Исходная объектно-ориентированная версия КТ3, читающая CSV из `data/`, сохранена без изменения интерфейса:

```powershell
javac -encoding UTF-8 -d out (Get-ChildItem trainer\*.java | ForEach-Object { $_.FullName })
java -cp out trainer.TrainingCenter data
java -cp out trainer.TrainerTest
```

Ожидаемый вывод совпадает с `expected_output.txt` (UTF-8 без BOM) и выводом Python-версии КТ2: попытка A-2026-101-1 — 90.0 с, 100.0 балла, зачтено; A-2026-101-2 — 135.0 с, TIME 88.9, итог 32.2, не зачтено. Тесты `TrainerTest` — 10 из 10.

Правила оценивания CSV-режима (действуют и в КТ4): пустая попытка не получает баллов по `TIME` и `ACCURACY`; засчитывается только статус `completed`; при проблемах `checkEquipment()` попытка не допускается; рекомендации выбираются реализацией `EvaluationRule.recommend()` по типу правила критерия; get-методы возвращают неизменяемые коллекции; CSV-парсер поддерживает кавычки, проверяет число полей, дубли идентификаторов и числа с указанием файла и строки.
