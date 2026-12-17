-- Физическая модель данных VR-тренажёра оператора строительной техники.
-- СУБД: H2 Database 2.3.232 (режим embedded, файловая база).
-- Скрипт создаёт все 13 таблиц логической модели КТ2 с типами, ключами,
-- ограничениями целостности и индексами на пустой базе.

CREATE TABLE instructor (
    id_instructor VARCHAR(20) PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    qualification VARCHAR(200) NOT NULL
);

CREATE TABLE trainee (
    id_trainee VARCHAR(20) PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    group_code VARCHAR(30) NOT NULL,
    training_level VARCHAR(50) NOT NULL
);

CREATE TABLE scenario (
    id_scenario VARCHAR(20) PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    machine_type VARCHAR(100) NOT NULL,
    difficulty_level VARCHAR(50) NOT NULL,
    passing_score DOUBLE PRECISION NOT NULL
        CHECK (passing_score >= 0 AND passing_score <= 100)
);

CREATE TABLE criterion (
    criterion_code VARCHAR(20) PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    rule_type VARCHAR(30) NOT NULL
        CHECK (rule_type IN ('sequence', 'time_limit', 'safety_events', 'accuracy')),
    unit VARCHAR(20) NOT NULL,
    penalty_per_unit DOUBLE PRECISION NOT NULL
        CHECK (penalty_per_unit >= 0)
);

CREATE TABLE equipment (
    id_equipment VARCHAR(20) PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    equipment_type VARCHAR(100) NOT NULL,
    serial_number VARCHAR(50) NOT NULL UNIQUE,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE scenario_step (
    scenario_id VARCHAR(20) NOT NULL,
    step_no INTEGER NOT NULL CHECK (step_no > 0),
    action_code VARCHAR(64) NOT NULL CHECK (action_code <> ''),
    title VARCHAR(200) NOT NULL,
    PRIMARY KEY (scenario_id, step_no),
    FOREIGN KEY (scenario_id) REFERENCES scenario(id_scenario) ON DELETE CASCADE
);

CREATE TABLE scenario_criterion (
    scenario_id VARCHAR(20) NOT NULL,
    criterion_code VARCHAR(20) NOT NULL,
    weight DOUBLE PRECISION NOT NULL CHECK (weight > 0 AND weight <= 1),
    threshold_value DOUBLE PRECISION NOT NULL CHECK (threshold_value >= 0),
    sort_order INTEGER NOT NULL CHECK (sort_order > 0),
    PRIMARY KEY (scenario_id, criterion_code),
    FOREIGN KEY (scenario_id) REFERENCES scenario(id_scenario) ON DELETE CASCADE,
    FOREIGN KEY (criterion_code) REFERENCES criterion(criterion_code) ON DELETE RESTRICT,
    UNIQUE (scenario_id, sort_order)
);

-- Таблица session названа в честь сущности SESSION логической модели;
-- идентификатор id_session уникален, остальные участники связаны внешними ключами.
CREATE TABLE session (
    id_session VARCHAR(20) PRIMARY KEY,
    id_instructor VARCHAR(20) NOT NULL,
    id_trainee VARCHAR(20) NOT NULL,
    id_scenario VARCHAR(20) NOT NULL,
    scheduled_at TIMESTAMP NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('scheduled', 'completed', 'cancelled')),
    FOREIGN KEY (id_instructor) REFERENCES instructor(id_instructor) ON DELETE RESTRICT,
    FOREIGN KEY (id_trainee) REFERENCES trainee(id_trainee) ON DELETE RESTRICT,
    FOREIGN KEY (id_scenario) REFERENCES scenario(id_scenario) ON DELETE RESTRICT
);

CREATE TABLE equipment_check (
    id_check VARCHAR(20) PRIMARY KEY,
    id_session VARCHAR(20) NOT NULL,
    id_equipment VARCHAR(20) NOT NULL,
    checked_at TIMESTAMP NOT NULL,
    result VARCHAR(20) NOT NULL CHECK (result IN ('passed', 'failed')),
    comment VARCHAR(255),
    FOREIGN KEY (id_session) REFERENCES session(id_session) ON DELETE CASCADE,
    FOREIGN KEY (id_equipment) REFERENCES equipment(id_equipment) ON DELETE RESTRICT,
    UNIQUE (id_session, id_equipment)
);

CREATE TABLE attempt (
    id_attempt VARCHAR(20) PRIMARY KEY,
    id_session VARCHAR(20) NOT NULL,
    attempt_number INTEGER NOT NULL CHECK (attempt_number > 0),
    started_at TIMESTAMP NOT NULL,
    finished_at TIMESTAMP,
    status VARCHAR(20) NOT NULL CHECK (status IN ('completed', 'interrupted')),
    interruption_reason VARCHAR(255),
    total_score DOUBLE PRECISION CHECK (total_score IS NULL OR (total_score >= 0 AND total_score <= 100)),
    passed BOOLEAN,
    CHECK (finished_at IS NULL OR finished_at >= started_at),
    CHECK (status <> 'interrupted' OR interruption_reason IS NOT NULL),
    UNIQUE (id_session, attempt_number),
    FOREIGN KEY (id_session) REFERENCES session(id_session) ON DELETE CASCADE
);

CREATE TABLE action_event (
    id_action VARCHAR(20) PRIMARY KEY,
    id_attempt VARCHAR(20) NOT NULL,
    event_no INTEGER NOT NULL CHECK (event_no > 0),
    event_time_sec DOUBLE PRECISION NOT NULL CHECK (event_time_sec >= 0),
    action_code VARCHAR(64) NOT NULL CHECK (action_code <> ''),
    collision BOOLEAN NOT NULL DEFAULT FALSE,
    zone_violation BOOLEAN NOT NULL DEFAULT FALSE,
    target_error_m DOUBLE PRECISION CHECK (target_error_m IS NULL OR target_error_m >= 0),
    UNIQUE (id_attempt, event_no),
    FOREIGN KEY (id_attempt) REFERENCES attempt(id_attempt) ON DELETE CASCADE
);

CREATE TABLE attempt_criterion_result (
    id_attempt VARCHAR(20) NOT NULL,
    criterion_code VARCHAR(20) NOT NULL,
    raw_value DOUBLE PRECISION NOT NULL CHECK (raw_value >= 0),
    score DOUBLE PRECISION NOT NULL CHECK (score >= 0 AND score <= 100),
    passed BOOLEAN NOT NULL,
    PRIMARY KEY (id_attempt, criterion_code),
    FOREIGN KEY (id_attempt) REFERENCES attempt(id_attempt) ON DELETE CASCADE,
    FOREIGN KEY (criterion_code) REFERENCES criterion(criterion_code) ON DELETE RESTRICT
);

-- Поле criterion_code в рекомендации — необязательный код критерия без внешнего ключа
-- (как в логической модели КТ2): рекомендация может относиться к попытке в целом.
CREATE TABLE recommendation (
    id_recommendation VARCHAR(30) PRIMARY KEY,
    id_attempt VARCHAR(20) NOT NULL,
    criterion_code VARCHAR(20),
    priority INTEGER NOT NULL CHECK (priority >= 0),
    text VARCHAR(1000) NOT NULL CHECK (text <> ''),
    FOREIGN KEY (id_attempt) REFERENCES attempt(id_attempt) ON DELETE CASCADE
);

-- Индексы по внешним ключам и частым условиям поиска.
CREATE INDEX idx_session_instructor ON session(id_instructor);
CREATE INDEX idx_session_trainee ON session(id_trainee);
CREATE INDEX idx_session_scenario ON session(id_scenario);
CREATE INDEX idx_equipment_check_session ON equipment_check(id_session);
CREATE INDEX idx_equipment_check_equipment ON equipment_check(id_equipment);
CREATE INDEX idx_scenario_criterion_criterion ON scenario_criterion(criterion_code);
CREATE INDEX idx_attempt_session ON attempt(id_session);
CREATE INDEX idx_action_event_attempt ON action_event(id_attempt);
CREATE INDEX idx_attempt_criterion_result_criterion ON attempt_criterion_result(criterion_code);
CREATE INDEX idx_recommendation_attempt ON recommendation(id_attempt);
