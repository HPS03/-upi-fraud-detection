-- =============================================================================
-- V1: core schema for the UPI fraud detection system.
--
-- Design notes (interview talking points):
--  * Flyway owns the schema. Hibernate runs with ddl-auto=validate, so the
--    entity model can never silently drift from what is in production.
--  * Every transaction is stored once, together with its score. Only
--    transactions whose score crosses the alert threshold get an `alerts` row.
--    The triage tables stay small and fast while `transactions` grows.
--  * Enum-like columns are VARCHAR + CHECK rather than native PG enums.
--    Adding a value to a PG enum needs ALTER TYPE and is awkward to roll back;
--    changing a CHECK constraint is an ordinary migration.
--  * Timestamps are TIMESTAMPTZ (stored as UTC). There are two clocks per
--    transaction: `txn_timestamp` (event time, set by the payer's device /
--    simulator) and `created_at` (processing time, set by the detector).
--    Their difference is our ingestion latency.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- users: analysts who log in to the dashboard.
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id             BIGSERIAL    PRIMARY KEY,
    username       VARCHAR(50)  NOT NULL UNIQUE,
    password_hash  VARCHAR(100) NOT NULL,          -- BCrypt, never plain text
    full_name      VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL CHECK (role IN ('ANALYST', 'ADMIN')),
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMPTZ
);

-- -----------------------------------------------------------------------------
-- transactions: every scored UPI transaction (the system of record).
-- -----------------------------------------------------------------------------
CREATE TABLE transactions (
    id                 BIGSERIAL     PRIMARY KEY,
    -- Business id from the producer. UNIQUE makes the Kafka consumer idempotent:
    -- Kafka is at-least-once, so a redelivered message hits ON CONFLICT and is
    -- skipped instead of being double-counted.
    txn_id             VARCHAR(64)   NOT NULL UNIQUE,
    payer_vpa          VARCHAR(100)  NOT NULL,
    payee_vpa          VARCHAR(100)  NOT NULL,
    -- NUMERIC, never FLOAT/DOUBLE, for money: binary floating point cannot
    -- represent 0.10 exactly and rounding errors accumulate in aggregates.
    amount             NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    txn_type           VARCHAR(10)   NOT NULL CHECK (txn_type IN ('PAY', 'COLLECT')),
    merchant_category  VARCHAR(50),
    bank_code          VARCHAR(20),
    device_id          VARCHAR(64),
    ip_address         VARCHAR(45),                -- 45 chars fits IPv6
    latitude           DOUBLE PRECISION,
    longitude          DOUBLE PRECISION,
    city               VARCHAR(80),
    txn_timestamp      TIMESTAMPTZ   NOT NULL,     -- event time

    -- Detection output
    risk_score         SMALLINT      NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    risk_level         VARCHAR(10)   NOT NULL CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    ml_score           NUMERIC(5,4)  CHECK (ml_score BETWEEN 0 AND 1),   -- NULL when ML was unavailable
    ml_available       BOOLEAN       NOT NULL DEFAULT FALSE,             -- FALSE => scored on rules only (circuit open / timeout)
    triggered_rules    TEXT[]        NOT NULL DEFAULT '{}',              -- rule codes, e.g. {VELOCITY,MULE_FAN_IN}
    processing_ms      INTEGER,                                          -- time spent inside the detector

    -- Ground truth from the simulator. Used ONLY by the evaluation endpoint to
    -- compute precision/recall. Detection code must never read it.
    -- NULL = normal traffic, otherwise the injected scenario name.
    simulated_label    VARCHAR(40),

    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now()  -- processing time
);

-- Payer history ("recent timeline" in the detail panel): equality on payer,
-- newest first. The composite index also serves plain payer_vpa lookups,
-- so a separate single-column payer index would be redundant.
CREATE INDEX idx_txn_payer_ts   ON transactions (payer_vpa, txn_timestamp DESC);
-- Mule network view: every payer that paid a given payee, newest first.
CREATE INDEX idx_txn_payee_ts   ON transactions (payee_vpa, txn_timestamp DESC);
-- Overview stats and time-range filters (txns/sec, risk distribution).
CREATE INDEX idx_txn_created_at ON transactions (created_at DESC);
CREATE INDEX idx_txn_risk_level ON transactions (risk_level);
-- "Top triggered rules" and per-rule evaluation: GIN supports the array
-- operators (@> ARRAY['VELOCITY']), which a B-tree cannot index.
CREATE INDEX idx_txn_triggered_rules ON transactions USING GIN (triggered_rules);

-- -----------------------------------------------------------------------------
-- alerts: transactions that crossed the alert threshold and need triage.
-- -----------------------------------------------------------------------------
CREATE TABLE alerts (
    id               BIGSERIAL     PRIMARY KEY,
    transaction_id   BIGINT        NOT NULL UNIQUE REFERENCES transactions (id),  -- at most one alert per txn
    -- Denormalised copies of hot filter columns. The alert list is the most
    -- read query in the system; storing these avoids a JOIN on every page.
    -- They are immutable facts about the txn, so they cannot go stale.
    txn_id           VARCHAR(64)   NOT NULL,
    payer_vpa        VARCHAR(100)  NOT NULL,
    payee_vpa        VARCHAR(100)  NOT NULL,
    amount           NUMERIC(14,2) NOT NULL,
    risk_score       SMALLINT      NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    risk_level       VARCHAR(10)   NOT NULL CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    -- ML explanation, e.g. [{"feature":"amount_zscore","value":6.2,"contribution":0.41}].
    -- JSONB because its shape belongs to the ML service and may change without
    -- needing a schema migration here.
    ml_top_features  JSONB,

    status           VARCHAR(20)   NOT NULL DEFAULT 'OPEN'
                     CHECK (status IN ('OPEN', 'FRAUD', 'SAFE', 'ESCALATED')),
    assigned_to      BIGINT        REFERENCES users (id),
    resolved_at      TIMESTAMPTZ,
    -- Optimistic locking (JPA @Version). If two analysts act on the same alert
    -- at once, the second update fails instead of silently overwriting.
    version          INTEGER       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX idx_alert_status_created ON alerts (status, created_at DESC);
CREATE INDEX idx_alert_risk_level     ON alerts (risk_level);
CREATE INDEX idx_alert_created_at     ON alerts (created_at DESC);
CREATE INDEX idx_alert_payer_vpa      ON alerts (payer_vpa);
CREATE INDEX idx_alert_payee_vpa      ON alerts (payee_vpa);
-- The analyst triage queue: open alerts, riskiest first. A partial index holds
-- only OPEN rows, so it stays tiny however many alerts have been resolved.
CREATE INDEX idx_alert_open_queue     ON alerts (risk_score DESC, created_at DESC) WHERE status = 'OPEN';

-- -----------------------------------------------------------------------------
-- alert_reasons: WHY an alert fired. One row per triggered rule.
-- -----------------------------------------------------------------------------
CREATE TABLE alert_reasons (
    id          BIGSERIAL    PRIMARY KEY,
    alert_id    BIGINT       NOT NULL REFERENCES alerts (id) ON DELETE CASCADE,
    rule_code   VARCHAR(40)  NOT NULL,
    -- The weight AT DETECTION TIME. Admins can change weights later; copying it
    -- here keeps old alerts explainable exactly as they were scored.
    weight      NUMERIC(5,2) NOT NULL,
    reason      TEXT         NOT NULL,     -- e.g. 'Velocity: 7 txns in 60s'
    details     JSONB                      -- machine-readable evidence, e.g. {"count":7,"windowSec":60}
);

CREATE INDEX idx_alert_reason_alert ON alert_reasons (alert_id);
CREATE INDEX idx_alert_reason_rule  ON alert_reasons (rule_code);

-- -----------------------------------------------------------------------------
-- analyst_actions: append-only audit trail of every triage decision.
-- Rows are never updated or deleted, so it is always possible to answer
-- "who changed this alert, when, and why".
-- -----------------------------------------------------------------------------
CREATE TABLE analyst_actions (
    id               BIGSERIAL    PRIMARY KEY,
    alert_id         BIGINT       NOT NULL REFERENCES alerts (id),
    user_id          BIGINT       NOT NULL REFERENCES users (id),
    action           VARCHAR(20)  NOT NULL CHECK (action IN ('MARK_FRAUD', 'MARK_SAFE', 'ESCALATE')),
    previous_status  VARCHAR(20)  NOT NULL,
    new_status       VARCHAR(20)  NOT NULL,
    note             TEXT,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_action_alert ON analyst_actions (alert_id, created_at DESC);
CREATE INDEX idx_action_user  ON analyst_actions (user_id, created_at DESC);

-- -----------------------------------------------------------------------------
-- rule_config: live rule weights and thresholds, editable by ADMIN.
-- application.yml provides the defaults (seeded in V2); this table is the
-- runtime source of truth, so tuning a rule needs no redeploy.
-- -----------------------------------------------------------------------------
CREATE TABLE rule_config (
    rule_code    VARCHAR(40)  PRIMARY KEY,
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    weight       NUMERIC(5,2) NOT NULL CHECK (weight >= 0 AND weight <= 100),
    -- Rule-specific parameters, e.g. {"maxTxns":5,"windowSeconds":60}.
    -- Each rule has differently shaped params, so JSONB beats one column per knob.
    params       JSONB        NOT NULL DEFAULT '{}'::jsonb,
    description  TEXT         NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT       REFERENCES users (id)
);
