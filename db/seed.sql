-- Демонстрационные данные VR-тренажёра и тестовые случаи КТ4.
-- Загружать после schema.sql на пустой базе.

INSERT INTO instructor (id_instructor, full_name, qualification) VALUES
    ('I-01', 'Иванов И. И.', 'Инструктор производственного обучения');

INSERT INTO trainee (id_trainee, full_name, group_code, training_level) VALUES
    ('T-01', 'Парфенюк Е. А.', 'ИКБО-31-24', 'Начальный'),
    ('T-02', 'Смирнов А. А.', 'ИКБО-31-24', 'Базовый');

INSERT INTO criterion (criterion_code, name, rule_type, unit, penalty_per_unit) VALUES
    ('SEQ', 'Правильность последовательности действий', 'sequence', 'нарушений', 20),
    ('TIME', 'Время выполнения упражнения', 'time_limit', 'с', 0),
    ('SAFETY', 'Соблюдение ограничений безопасности', 'safety_events', 'инцидентов', 50),
    ('ACCURACY', 'Точность достижения целевой позиции ковша', 'accuracy', 'м', 0);

INSERT INTO scenario (id_scenario, title, machine_type, difficulty_level, passing_score) VALUES
    ('SC-001', 'Разработка грунта в котловане (базовое упражнение)', 'Гидравлический экскаватор', 'Базовый', 80.0);

INSERT INTO scenario_step (scenario_id, step_no, action_code, title) VALUES
    ('SC-001', 1, 'MOVE_TO_START', 'Занять исходную позицию'),
    ('SC-001', 2, 'BOOM_LOWER', 'Опустить стрелу'),
    ('SC-001', 3, 'STICK_EXTEND', 'Выдвинуть рукоять'),
    ('SC-001', 4, 'BUCKET_CLOSE', 'Закрыть ковш (набрать грунт)'),
    ('SC-001', 5, 'BOOM_RAISE', 'Поднять стрелу'),
    ('SC-001', 6, 'PLATFORM_ROTATE_RIGHT', 'Повернуть платформу вправо'),
    ('SC-001', 7, 'BUCKET_OPEN', 'Открыть ковш (выгрузить грунт)'),
    ('SC-001', 8, 'PLATFORM_ROTATE_LEFT', 'Повернуть платформу влево'),
    ('SC-001', 9, 'MOVE_BACKWARD', 'Отойти назад');

INSERT INTO scenario_criterion (scenario_id, criterion_code, weight, threshold_value, sort_order) VALUES
    ('SC-001', 'SEQ', 0.30, 0.0, 1),
    ('SC-001', 'TIME', 0.25, 120.0, 2),
    ('SC-001', 'SAFETY', 0.25, 0.0, 3),
    ('SC-001', 'ACCURACY', 0.20, 0.25, 4);

INSERT INTO equipment (id_equipment, name, equipment_type, serial_number, status) VALUES
    ('EQ-01', 'VR-шлем автономный', 'VR-шлем', 'HS-001', 'исправно'),
    ('EQ-02', 'Левый контроллер', 'Контроллер', 'CL-101', 'исправно'),
    ('EQ-03', 'Правый контроллер', 'Контроллер', 'CR-102', 'исправно'),
    ('EQ-04', 'Рабочая станция', 'Рабочая станция', 'WS-001', 'исправно');

-- Занятие S-2026-101: оборудование исправно, демонстрационные попытки.
INSERT INTO session (id_session, id_instructor, id_trainee, id_scenario, scheduled_at, status) VALUES
    ('S-2026-101', 'I-01', 'T-01', 'SC-001', TIMESTAMP '2026-11-01 10:00:00', 'completed');

INSERT INTO equipment_check (id_check, id_session, id_equipment, checked_at, result, comment) VALUES
    ('CH-001', 'S-2026-101', 'EQ-01', TIMESTAMP '2026-11-01 09:45:00', 'passed', NULL),
    ('CH-002', 'S-2026-101', 'EQ-02', TIMESTAMP '2026-11-01 09:46:00', 'passed', NULL),
    ('CH-003', 'S-2026-101', 'EQ-03', TIMESTAMP '2026-11-01 09:47:00', 'passed', NULL),
    ('CH-004', 'S-2026-101', 'EQ-04', TIMESTAMP '2026-11-01 09:48:00', 'passed', NULL);

-- Попытка 1: корректное выполнение (90 с по отметкам времени).
-- Попытка 2: нарушения последовательности и безопасности, 135 с.
-- Попытка 3: пустая попытка без событий (граничный случай).
-- Попытка 4: прерванная попытка с причиной (события корректные, но зачёта быть не должно).
INSERT INTO attempt (id_attempt, id_session, attempt_number, started_at, finished_at, status, interruption_reason, total_score, passed) VALUES
    ('A-2026-101-1', 'S-2026-101', 1, TIMESTAMP '2026-11-01 10:05:00', TIMESTAMP '2026-11-01 10:06:30', 'completed', NULL, NULL, NULL),
    ('A-2026-101-2', 'S-2026-101', 2, TIMESTAMP '2026-11-01 10:10:00', TIMESTAMP '2026-11-01 10:12:15', 'completed', NULL, NULL, NULL),
    ('A-2026-101-3', 'S-2026-101', 3, TIMESTAMP '2026-11-01 10:20:00', TIMESTAMP '2026-11-01 10:21:30', 'completed', NULL, NULL, NULL),
    ('A-2026-101-4', 'S-2026-101', 4, TIMESTAMP '2026-11-01 10:25:00', TIMESTAMP '2026-11-01 10:26:30', 'interrupted', 'сбой шлема', NULL, NULL);

INSERT INTO action_event (id_action, id_attempt, event_no, event_time_sec, action_code, collision, zone_violation, target_error_m) VALUES
    ('AE-101-01', 'A-2026-101-1', 1, 0.0, 'MOVE_TO_START', FALSE, FALSE, NULL),
    ('AE-101-02', 'A-2026-101-1', 2, 8.5, 'BOOM_LOWER', FALSE, FALSE, NULL),
    ('AE-101-03', 'A-2026-101-1', 3, 17.0, 'STICK_EXTEND', FALSE, FALSE, NULL),
    ('AE-101-04', 'A-2026-101-1', 4, 26.0, 'BUCKET_CLOSE', FALSE, FALSE, NULL),
    ('AE-101-05', 'A-2026-101-1', 5, 35.0, 'BOOM_RAISE', FALSE, FALSE, NULL),
    ('AE-101-06', 'A-2026-101-1', 6, 46.0, 'PLATFORM_ROTATE_RIGHT', FALSE, FALSE, NULL),
    ('AE-101-07', 'A-2026-101-1', 7, 58.0, 'BUCKET_OPEN', FALSE, FALSE, 0.18),
    ('AE-101-08', 'A-2026-101-1', 8, 72.0, 'PLATFORM_ROTATE_LEFT', FALSE, FALSE, NULL),
    ('AE-101-09', 'A-2026-101-1', 9, 85.0, 'MOVE_BACKWARD', FALSE, FALSE, 0.12),
    ('AE-102-01', 'A-2026-101-2', 1, 0.0, 'MOVE_TO_START', FALSE, FALSE, NULL),
    ('AE-102-02', 'A-2026-101-2', 2, 10.0, 'BOOM_LOWER', FALSE, FALSE, NULL),
    ('AE-102-03', 'A-2026-101-2', 3, 20.0, 'BUCKET_CLOSE', TRUE, FALSE, NULL),
    ('AE-102-04', 'A-2026-101-2', 4, 31.0, 'STICK_EXTEND', FALSE, TRUE, NULL),
    ('AE-102-05', 'A-2026-101-2', 5, 42.0, 'BOOM_RAISE', FALSE, FALSE, NULL),
    ('AE-102-06', 'A-2026-101-2', 6, 55.0, 'PLATFORM_ROTATE_RIGHT', FALSE, FALSE, NULL),
    ('AE-102-07', 'A-2026-101-2', 7, 70.0, 'BUCKET_OPEN', FALSE, FALSE, 0.55),
    ('AE-102-08', 'A-2026-101-2', 8, 95.0, 'PLATFORM_ROTATE_LEFT', FALSE, FALSE, NULL),
    ('AE-102-09', 'A-2026-101-2', 9, 130.0, 'MOVE_BACKWARD', FALSE, FALSE, 0.45),
    ('AE-104-01', 'A-2026-101-4', 1, 0.0, 'MOVE_TO_START', FALSE, FALSE, NULL),
    ('AE-104-02', 'A-2026-101-4', 2, 8.5, 'BOOM_LOWER', FALSE, FALSE, NULL),
    ('AE-104-03', 'A-2026-101-4', 3, 17.0, 'STICK_EXTEND', FALSE, FALSE, NULL),
    ('AE-104-04', 'A-2026-101-4', 4, 26.0, 'BUCKET_CLOSE', FALSE, FALSE, NULL),
    ('AE-104-05', 'A-2026-101-4', 5, 35.0, 'BOOM_RAISE', FALSE, FALSE, NULL),
    ('AE-104-06', 'A-2026-101-4', 6, 46.0, 'PLATFORM_ROTATE_RIGHT', FALSE, FALSE, NULL),
    ('AE-104-07', 'A-2026-101-4', 7, 58.0, 'BUCKET_OPEN', FALSE, FALSE, 0.18),
    ('AE-104-08', 'A-2026-101-4', 8, 72.0, 'PLATFORM_ROTATE_LEFT', FALSE, FALSE, NULL),
    ('AE-104-09', 'A-2026-101-4', 9, 85.0, 'MOVE_BACKWARD', FALSE, FALSE, 0.12);

-- Занятие S-2026-102: проверка оборудования CH-005 не пройдена (тест недопуска).
-- События попытки корректны, но зачёт не должен выставляться из-за проблем оборудования.
INSERT INTO session (id_session, id_instructor, id_trainee, id_scenario, scheduled_at, status) VALUES
    ('S-2026-102', 'I-01', 'T-02', 'SC-001', TIMESTAMP '2026-11-02 10:00:00', 'scheduled');

INSERT INTO equipment_check (id_check, id_session, id_equipment, checked_at, result, comment) VALUES
    ('CH-005', 'S-2026-102', 'EQ-01', TIMESTAMP '2026-11-02 09:45:00', 'failed', 'шлем не отвечает'),
    ('CH-006', 'S-2026-102', 'EQ-02', TIMESTAMP '2026-11-02 09:46:00', 'passed', NULL);

INSERT INTO attempt (id_attempt, id_session, attempt_number, started_at, finished_at, status, interruption_reason, total_score, passed) VALUES
    ('A-2026-102-1', 'S-2026-102', 1, TIMESTAMP '2026-11-02 10:05:00', TIMESTAMP '2026-11-02 10:06:30', 'completed', NULL, NULL, NULL);

INSERT INTO action_event (id_action, id_attempt, event_no, event_time_sec, action_code, collision, zone_violation, target_error_m) VALUES
    ('AE-201-01', 'A-2026-102-1', 1, 0.0, 'MOVE_TO_START', FALSE, FALSE, NULL),
    ('AE-201-02', 'A-2026-102-1', 2, 8.5, 'BOOM_LOWER', FALSE, FALSE, NULL),
    ('AE-201-03', 'A-2026-102-1', 3, 17.0, 'STICK_EXTEND', FALSE, FALSE, NULL),
    ('AE-201-04', 'A-2026-102-1', 4, 26.0, 'BUCKET_CLOSE', FALSE, FALSE, NULL),
    ('AE-201-05', 'A-2026-102-1', 5, 35.0, 'BOOM_RAISE', FALSE, FALSE, NULL),
    ('AE-201-06', 'A-2026-102-1', 6, 46.0, 'PLATFORM_ROTATE_RIGHT', FALSE, FALSE, NULL),
    ('AE-201-07', 'A-2026-102-1', 7, 58.0, 'BUCKET_OPEN', FALSE, FALSE, 0.18),
    ('AE-201-08', 'A-2026-102-1', 8, 72.0, 'PLATFORM_ROTATE_LEFT', FALSE, FALSE, NULL),
    ('AE-201-09', 'A-2026-102-1', 9, 85.0, 'MOVE_BACKWARD', FALSE, FALSE, 0.12);
