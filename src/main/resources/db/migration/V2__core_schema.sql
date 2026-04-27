-- ── V2 Core Schema ────────────────────────────────────────────────────────────
-- Replaces the Phase-0 skeleton tables with the full ArshezAI data model.
-- All string-stored enums use VARCHAR(32). JSON columns use MySQL's JSON type.
-- DATETIME(6) gives microsecond precision. MEDIUMTEXT holds up to 16 MB.

-- ── Drop old Phase-0 tables (dependency order) ────────────────────────────────
DROP TABLE IF EXISTS outreach_emails;
DROP TABLE IF EXISTS interviews;
DROP TABLE IF EXISTS candidates;
DROP TABLE IF EXISTS jobs;

-- ── recruiters ────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS recruiters (
    id                      BIGINT          AUTO_INCREMENT PRIMARY KEY,
    email                   VARCHAR(200)    NOT NULL,
    name                    VARCHAR(200)    NOT NULL,
    password_hash           VARCHAR(200)    NOT NULL,
    google_refresh_token    VARCHAR(1000),
    created_at              DATETIME(6)     NOT NULL,

    CONSTRAINT uq_recruiter_email UNIQUE (email),
    INDEX idx_recruiter_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── job_requisitions ──────────────────────────────────────────────────────────
-- status: DRAFT | ACTIVE | CLOSED
CREATE TABLE IF NOT EXISTS job_requisitions (
    id              BIGINT          AUTO_INCREMENT PRIMARY KEY,
    recruiter_id    BIGINT          NOT NULL,
    title           VARCHAR(200)    NOT NULL,
    description     TEXT            NOT NULL,
    requirements_json JSON,
    status          VARCHAR(32)     NOT NULL DEFAULT 'DRAFT',
    created_at      DATETIME(6)     NOT NULL,
    updated_at      DATETIME(6)     NOT NULL,

    CONSTRAINT fk_jreq_recruiter
        FOREIGN KEY (recruiter_id) REFERENCES recruiters(id) ON DELETE CASCADE,
    INDEX idx_jreq_recruiter (recruiter_id),
    INDEX idx_jreq_status    (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── candidates ────────────────────────────────────────────────────────────────
-- status: SOURCED | APPROVED | CONTACTED | SCHEDULED | REJECTED | DECLINED
CREATE TABLE IF NOT EXISTS candidates (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    requisition_id      BIGINT          NOT NULL,
    name                VARCHAR(200)    NOT NULL,
    email               VARCHAR(200),
    phone               VARCHAR(50),
    profile_url         VARCHAR(500),
    source              VARCHAR(64),
    raw_profile_json    JSON,
    grade_score         INT,
    grade_reasoning     MEDIUMTEXT,
    status              VARCHAR(32)     NOT NULL DEFAULT 'SOURCED',
    created_at          DATETIME(6)     NOT NULL,
    updated_at          DATETIME(6)     NOT NULL,

    CONSTRAINT fk_candidate_requisition
        FOREIGN KEY (requisition_id) REFERENCES job_requisitions(id) ON DELETE CASCADE,
    INDEX idx_candidate_requisition (requisition_id),
    INDEX idx_candidate_status      (status),
    INDEX idx_candidate_email       (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── outreach ──────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS outreach (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    candidate_id        BIGINT          NOT NULL,
    scheduling_token    VARCHAR(36)     NOT NULL,
    token_expires_at    DATETIME(6)     NOT NULL,
    email_sent_at       DATETIME(6),
    opened_at           DATETIME(6),

    CONSTRAINT uq_outreach_token UNIQUE (scheduling_token),
    CONSTRAINT fk_outreach_candidate
        FOREIGN KEY (candidate_id) REFERENCES candidates(id) ON DELETE CASCADE,
    INDEX idx_outreach_candidate (candidate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── conversations ─────────────────────────────────────────────────────────────
-- outcome: SCHEDULED | DECLINED | ABANDONED | IN_PROGRESS
CREATE TABLE IF NOT EXISTS conversations (
    id              BIGINT          AUTO_INCREMENT PRIMARY KEY,
    candidate_id    BIGINT          NOT NULL,
    started_at      DATETIME(6)     NOT NULL,
    ended_at        DATETIME(6),
    outcome         VARCHAR(32)     NOT NULL DEFAULT 'IN_PROGRESS',

    CONSTRAINT fk_conv_candidate
        FOREIGN KEY (candidate_id) REFERENCES candidates(id) ON DELETE CASCADE,
    INDEX idx_conv_candidate (candidate_id),
    INDEX idx_conv_outcome   (outcome)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── conversation_turns ────────────────────────────────────────────────────────
-- role: USER | ASSISTANT | TOOL
CREATE TABLE IF NOT EXISTS conversation_turns (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    conversation_id     BIGINT          NOT NULL,
    role                VARCHAR(32)     NOT NULL,
    content             MEDIUMTEXT,
    tool_calls_json     JSON,
    turn_index          INT             NOT NULL,
    created_at          DATETIME(6)     NOT NULL,

    CONSTRAINT fk_turn_conversation
        FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE CASCADE,
    INDEX idx_turn_conversation         (conversation_id),
    INDEX idx_turn_conversation_index   (conversation_id, turn_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── interviews ────────────────────────────────────────────────────────────────
-- status: PENDING | CONFIRMED | CANCELLED
CREATE TABLE IF NOT EXISTS interviews (
    id                          BIGINT          AUTO_INCREMENT PRIMARY KEY,
    candidate_id                BIGINT          NOT NULL,
    slot_start                  DATETIME(6)     NOT NULL,
    slot_end                    DATETIME(6)     NOT NULL,
    google_calendar_event_id    VARCHAR(200),
    status                      VARCHAR(32)     NOT NULL DEFAULT 'PENDING',
    created_at                  DATETIME(6)     NOT NULL,

    CONSTRAINT fk_interview_candidate
        FOREIGN KEY (candidate_id) REFERENCES candidates(id) ON DELETE CASCADE,
    INDEX idx_interview_candidate   (candidate_id),
    INDEX idx_interview_status      (status),
    INDEX idx_interview_slot        (slot_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── audit_log ─────────────────────────────────────────────────────────────────
-- entity_id is VARCHAR so it works for both BIGINT and UUID primary keys
CREATE TABLE IF NOT EXISTS audit_log (
    id              BIGINT          AUTO_INCREMENT PRIMARY KEY,
    entity_type     VARCHAR(100)    NOT NULL,
    entity_id       VARCHAR(100)    NOT NULL,
    action          VARCHAR(100)    NOT NULL,
    actor           VARCHAR(200),
    details_json    JSON,
    created_at      DATETIME(6)     NOT NULL,

    INDEX idx_audit_entity     (entity_type, entity_id),
    INDEX idx_audit_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
