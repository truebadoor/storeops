-- =====================================================================
-- storeops core: доменная модель (system-design v0.3, раздел 4)
-- Мультитенантность: network_id в корнях; изоляция в MVP — сервисный слой
-- (ABAC-скоуп), RLS — отдельная миграция (фаза 2).
-- Все события — через outbox (ADR-6/7, EVENTS_MODE=outbox-poller).
-- =====================================================================

-- =========================== Справочники =============================

CREATE TABLE network (
    id          uuid PRIMARY KEY,
    code        varchar(32)  NOT NULL UNIQUE,
    name        varchar(255) NOT NULL,
    status      varchar(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE service_zone (
    id          uuid PRIMARY KEY,
    name        varchar(255) NOT NULL,
    description varchar(500),
    status      varchar(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE store (
    id              uuid PRIMARY KEY,
    network_id      uuid         NOT NULL REFERENCES network (id),
    service_zone_id uuid         REFERENCES service_zone (id),
    code            varchar(32)  NOT NULL,
    name            varchar(255) NOT NULL,
    address         varchar(500),
    latitude        numeric(9, 6),
    longitude       numeric(9, 6),
    timezone        varchar(64)  NOT NULL DEFAULT 'Europe/Moscow',
    status          varchar(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (network_id, code)
);
CREATE INDEX idx_store_network      ON store (network_id);
CREATE INDEX idx_store_service_zone ON store (service_zone_id);

CREATE TABLE equipment (
    id              uuid PRIMARY KEY,
    store_id        uuid         NOT NULL REFERENCES store (id),
    code            varchar(64)  NOT NULL,
    name            varchar(255) NOT NULL,
    kind            varchar(64)  NOT NULL CHECK (kind IN
        ('REFRIGERATION', 'HVAC', 'ELECTRICAL', 'SECURITY', 'OTHER')),
    model           varchar(128),
    serial_number   varchar(128),
    qr_code         varchar(128) UNIQUE,
    installed_at    date,
    warranty_until  date,
    status          varchar(24)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN
        ('ACTIVE', 'UNDER_REPAIR', 'DECOMMISSIONED', 'ARCHIVED')),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (store_id, code)
);
CREATE INDEX idx_equipment_store ON equipment (store_id);

-- В пилоте — справочник; телеметрия подключается в фазе 2 (roadmap).
CREATE TABLE sensor (
    id           uuid PRIMARY KEY,
    equipment_id uuid        NOT NULL REFERENCES equipment (id),
    store_id     uuid        NOT NULL REFERENCES store (id),
    code         varchar(64) NOT NULL,
    kind         varchar(64) NOT NULL,
    unit         varchar(16),
    min_value    numeric(12, 3),
    max_value    numeric(12, 3),
    status       varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (equipment_id, code)
);
CREATE INDEX idx_sensor_store ON sensor (store_id);

-- ======================== Договорной блок ===========================

CREATE TABLE contractor (
    id             uuid PRIMARY KEY,
    name           varchar(255) NOT NULL,
    inn            varchar(12)  UNIQUE,
    phone          varchar(32),
    email          varchar(255),
    contact_person varchar(255),
    status         varchar(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE sla_policy (
    id                 uuid PRIMARY KEY,
    code               varchar(32)  NOT NULL UNIQUE,
    name               varchar(255) NOT NULL,
    priority           varchar(16)  NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    reaction_minutes   int          NOT NULL CHECK (reaction_minutes > 0),
    arrival_minutes    int          NOT NULL CHECK (arrival_minutes > 0),
    resolution_minutes int          NOT NULL CHECK (resolution_minutes > 0),
    working_hours      jsonb,       -- null = круглосуточно (пилот)
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE contract (
    id            uuid PRIMARY KEY,
    contractor_id uuid        NOT NULL REFERENCES contractor (id),
    network_id    uuid        NOT NULL REFERENCES network (id),
    number        varchar(64) NOT NULL,
    valid_from    date        NOT NULL,
    valid_until   date        NOT NULL,
    status        varchar(16) NOT NULL DEFAULT 'DRAFT' CHECK (status IN
        ('DRAFT', 'ACTIVE', 'EXPIRED', 'TERMINATED')),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (network_id, number),
    CHECK (valid_until >= valid_from)
);
CREATE INDEX idx_contract_contractor ON contract (contractor_id);
CREATE INDEX idx_contract_network    ON contract (network_id);

CREATE TABLE contract_zone (
    contract_id     uuid NOT NULL REFERENCES contract (id),
    service_zone_id uuid NOT NULL REFERENCES service_zone (id),
    PRIMARY KEY (contract_id, service_zone_id)
);

-- ============================ Identity ==============================

CREATE TABLE app_user (
    id            uuid PRIMARY KEY,
    username      varchar(64)  NOT NULL UNIQUE,
    password_hash varchar(255) NOT NULL,
    full_name     varchar(255) NOT NULL,
    email         varchar(255) UNIQUE,
    phone         varchar(32),
    network_id    uuid         REFERENCES network (id),
    store_id      uuid         REFERENCES store (id),
    contractor_id uuid         REFERENCES contractor (id),
    is_active     boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE app_user_role (
    user_id uuid NOT NULL REFERENCES app_user (id),
    role    varchar(32) NOT NULL CHECK (role IN
        ('DISPATCHER', 'OPERATIONS_HEAD', 'NETWORK_MANAGER', 'STORE_DIRECTOR',
         'CONTRACTOR_MANAGER', 'TECHNICIAN', 'ADMIN')),
    PRIMARY KEY (user_id, role)
);

-- ============================ Операционный ==========================

CREATE TABLE incident (
    id            uuid PRIMARY KEY,
    network_id    uuid        NOT NULL REFERENCES network (id),
    store_id      uuid        NOT NULL REFERENCES store (id),
    equipment_id  uuid        REFERENCES equipment (id),
    sensor_id     uuid        REFERENCES sensor (id),
    source        varchar(16) NOT NULL DEFAULT 'MANUAL' CHECK (source IN
        ('MANUAL', 'TELEMETRY', 'PM')),
    category      varchar(64) NOT NULL,
    priority      varchar(16) NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    description   text        NOT NULL,
    status        varchar(24) NOT NULL DEFAULT 'REGISTERED' CHECK (status IN
        ('REGISTERED', 'IN_PROGRESS', 'RESOLVED', 'CANCELLED')),
    registered_by uuid        REFERENCES app_user (id),
    registered_at timestamptz NOT NULL DEFAULT now(),
    resolved_at   timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_incident_store    ON incident (store_id);
CREATE INDEX idx_incident_network  ON incident (network_id);
CREATE INDEX idx_incident_status   ON incident (status);

CREATE TABLE pm_plan (
    id                 uuid PRIMARY KEY,
    network_id         uuid         NOT NULL REFERENCES network (id),
    name               varchar(255) NOT NULL,
    kind               varchar(24)  NOT NULL CHECK (kind IN
        ('MONTHLY', 'QUARTERLY', 'SEMI_ANNUAL', 'ANNUAL', 'CUSTOM')),
    equipment_kind     varchar(64)  CHECK (equipment_kind IN
        ('REFRIGERATION', 'HVAC', 'ELECTRICAL', 'SECURITY', 'OTHER')),  -- nullable = любые виды
    description        text,
    duration_hours     int          NOT NULL DEFAULT 2,
    sla_policy_id      uuid         REFERENCES sla_policy (id),
    checklist_template jsonb,
    cron_expr          varchar(64),  -- фаза 2: автопланирование, в пилоте не используется
    is_active          boolean      NOT NULL DEFAULT true,
    next_due_at        timestamptz,
    created_by         uuid         REFERENCES app_user (id),
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_pm_plan_network ON pm_plan (network_id);

CREATE SEQUENCE wo_number_seq START 1;

CREATE TABLE work_order (
    id                  uuid PRIMARY KEY,
    number              varchar(24)  NOT NULL UNIQUE,
    network_id          uuid         NOT NULL REFERENCES network (id),
    store_id            uuid         NOT NULL REFERENCES store (id),
    equipment_id        uuid         REFERENCES equipment (id),
    origin              varchar(16)  NOT NULL CHECK (origin IN ('INCIDENT', 'PM')),
    incident_id         uuid         UNIQUE REFERENCES incident (id),
    pm_plan_id          uuid         REFERENCES pm_plan (id),
    title               varchar(255) NOT NULL,
    description         text,
    priority            varchar(16)  NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    sla_policy_id       uuid         REFERENCES sla_policy (id),
    status              varchar(24)  NOT NULL DEFAULT 'NEW' CHECK (status IN
        ('NEW', 'ASSIGNED', 'ACKNOWLEDGED', 'EN_ROUTE', 'IN_PROGRESS', 'SUBMITTED',
         'ACCEPTED', 'CLOSED', 'REOPENED', 'CANCELLED')),
    contractor_id       uuid         REFERENCES contractor (id),
    technician_id       uuid         REFERENCES app_user (id),
    planned_window_from timestamptz,
    planned_window_to   timestamptz,
    reaction_deadline   timestamptz,
    arrival_deadline    timestamptz,
    resolution_deadline timestamptz,
    reaction_breached   boolean      NOT NULL DEFAULT false,
    arrival_breached    boolean      NOT NULL DEFAULT false,
    resolution_breached boolean      NOT NULL DEFAULT false,
    cancel_reason       text,
    created_by          uuid         REFERENCES app_user (id),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    accepted_at         timestamptz,
    closed_at           timestamptz
);
CREATE INDEX idx_wo_network    ON work_order (network_id);
CREATE INDEX idx_wo_store      ON work_order (store_id);
CREATE INDEX idx_wo_contractor ON work_order (contractor_id);
CREATE INDEX idx_wo_technician ON work_order (technician_id);
CREATE INDEX idx_wo_status     ON work_order (status);
CREATE INDEX idx_wo_pm_plan    ON work_order (pm_plan_id);
CREATE INDEX idx_wo_created_at ON work_order (created_at);

CREATE TABLE wo_status_history (
    id            bigserial PRIMARY KEY,
    work_order_id uuid        NOT NULL REFERENCES work_order (id),
    from_status   varchar(24),
    to_status     varchar(24) NOT NULL,
    actor_user_id uuid        REFERENCES app_user (id),
    comment       text,
    occurred_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_wo_history_wo ON wo_status_history (work_order_id);

CREATE TABLE sla_timer (
    id              uuid PRIMARY KEY,
    work_order_id   uuid        NOT NULL REFERENCES work_order (id),
    kind            varchar(16) NOT NULL CHECK (kind IN ('REACTION', 'ARRIVAL', 'RESOLUTION')),
    due_at          timestamptz NOT NULL,
    status          varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN
        ('ACTIVE', 'MET', 'BREACHED', 'CANCELLED')),
    escalated_level int         NOT NULL DEFAULT 0,
    breached_at     timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (work_order_id, kind)
);
CREATE INDEX idx_sla_timer_active ON sla_timer (due_at) WHERE status = 'ACTIVE';
CREATE INDEX idx_sla_timer_wo     ON sla_timer (work_order_id);

-- ============================ Исполнение ============================

CREATE TABLE visit (
    id                  uuid PRIMARY KEY,
    work_order_id       uuid        NOT NULL REFERENCES work_order (id),
    technician_id       uuid        NOT NULL REFERENCES app_user (id),
    client_operation_id varchar(64) UNIQUE,  -- идемпотентность операций (ADR: очередь операций API v1)
    checkin_at          timestamptz NOT NULL,
    checkout_at         timestamptz,
    latitude            numeric(9, 6),
    longitude           numeric(9, 6),
    geofence_ok         boolean     NOT NULL DEFAULT false,
    distance_m          int,
    checklist_result    jsonb,
    status              varchar(16) NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN
        ('IN_PROGRESS', 'COMPLETED')),
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_visit_wo ON visit (work_order_id);

CREATE TABLE part_consumption (
    id            uuid PRIMARY KEY,
    work_order_id uuid         NOT NULL REFERENCES work_order (id),
    name          varchar(255) NOT NULL,
    part_code     varchar(64),
    quantity      numeric(10, 3) NOT NULL CHECK (quantity > 0),
    unit          varchar(16)  NOT NULL DEFAULT 'шт',
    unit_price    numeric(12, 2),
    comment       varchar(500),
    recorded_by   uuid         REFERENCES app_user (id),
    created_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_part_wo ON part_consumption (work_order_id);

CREATE TABLE acceptance (
    id            uuid PRIMARY KEY,
    work_order_id uuid        NOT NULL REFERENCES work_order (id),
    decision      varchar(16) NOT NULL CHECK (decision IN ('ACCEPTED', 'REJECTED')),
    decided_by    uuid        NOT NULL REFERENCES app_user (id),
    comment       varchar(1000),
    decided_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_acceptance_wo ON acceptance (work_order_id);

CREATE SEQUENCE act_number_seq START 1;

CREATE TABLE act (
    id            uuid PRIMARY KEY,
    work_order_id uuid         NOT NULL REFERENCES work_order (id),
    number        varchar(32)  NOT NULL UNIQUE,
    amount        numeric(12, 2) NOT NULL DEFAULT 0,
    currency      char(3)      NOT NULL DEFAULT 'RUB',
    status        varchar(16)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN
        ('DRAFT', 'CONFIRMED', 'CANCELLED')),
    payload       jsonb,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    confirmed_at  timestamptz,
    confirmed_by  uuid         REFERENCES app_user (id)
);
CREATE INDEX idx_act_wo ON act (work_order_id);

CREATE TABLE attachment (
    id            uuid PRIMARY KEY,
    work_order_id uuid        REFERENCES work_order (id),
    visit_id      uuid        REFERENCES visit (id),
    kind          varchar(24) NOT NULL CHECK (kind IN
        ('PHOTO_BEFORE', 'PHOTO_AFTER', 'DOCUMENT', 'CHECKLIST_PHOTO')),
    storage_key   varchar(255) NOT NULL,
    content_type  varchar(64)  NOT NULL,
    size_bytes    bigint       NOT NULL,
    original_name varchar(255),
    uploaded_by   uuid         REFERENCES app_user (id),
    uploaded_at   timestamptz  NOT NULL DEFAULT now(),
    CHECK (work_order_id IS NOT NULL OR visit_id IS NOT NULL)
);
CREATE INDEX idx_attachment_wo   ON attachment (work_order_id);
CREATE INDEX idx_attachment_visit ON attachment (visit_id);

-- =============================== Flow ===============================

-- Transactional outbox: точка замены на Kafka-публикатор (ADR-6/7, EVENTS_MODE).
CREATE TABLE outbox (
    id              uuid PRIMARY KEY,
    aggregate_type  varchar(64)  NOT NULL,
    aggregate_id    varchar(64)  NOT NULL,
    event_type      varchar(128) NOT NULL,
    payload         jsonb        NOT NULL,
    status          varchar(16)  NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'PROCESSED', 'FAILED')),
    attempts        int          NOT NULL DEFAULT 0,
    next_attempt_at timestamptz  NOT NULL DEFAULT now(),
    last_error      text,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    processed_at    timestamptz
);
CREATE INDEX idx_outbox_pending ON outbox (next_attempt_at) WHERE status = 'NEW';

CREATE TABLE notification (
    id           uuid PRIMARY KEY,
    recipient_id uuid        NOT NULL REFERENCES app_user (id),
    event_type   varchar(128) NOT NULL,
    title        varchar(255) NOT NULL,
    body         varchar(2000),
    entity_type  varchar(64),
    entity_id    varchar(64),
    channel      varchar(16)  NOT NULL DEFAULT 'IN_APP' CHECK (channel IN ('IN_APP', 'EMAIL', 'SMS')),
    read_at      timestamptz,
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_notification_recipient ON notification (recipient_id, read_at);

-- =============================== Аудит ==============================

CREATE TABLE audit_log (
    id             bigserial PRIMARY KEY,
    occurred_at    timestamptz  NOT NULL DEFAULT now(),
    actor_user_id  uuid,
    actor_username varchar(64),
    action         varchar(128) NOT NULL,
    entity_type    varchar(64)  NOT NULL,
    entity_id      varchar(64),
    network_id     uuid,
    payload        jsonb
);
CREATE INDEX idx_audit_occurred_at ON audit_log (occurred_at);
CREATE INDEX idx_audit_entity      ON audit_log (entity_type, entity_id);

-- append-only: UPDATE/DELETE запрещены на уровне БД (споры с подрядчиками, system-design раздел 4)
CREATE FUNCTION prevent_audit_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only: % запрещён', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER audit_log_append_only
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION prevent_audit_mutation();
