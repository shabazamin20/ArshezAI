-- ArshezAI HR Agent — Initial Schema
-- Flyway runs this automatically on application startup.
-- To add new tables or columns in future: create V2__description.sql, V3__... etc.

CREATE TABLE IF NOT EXISTS jobs (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    title               VARCHAR(200) NOT NULL,
    department          VARCHAR(100),
    location            VARCHAR(100),
    salary_range        VARCHAR(50),
    description         TEXT NOT NULL,
    requirements        TEXT NOT NULL,
    preferred_skills    TEXT,
    internal_notes      TEXT,
    status              VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    shortlist_size      INT NOT NULL DEFAULT 5,
    created_at          DATETIME(6) NOT NULL,
    updated_at          DATETIME(6) NOT NULL,
    INDEX idx_jobs_status (status),
    INDEX idx_jobs_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS candidates (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_id              BIGINT NOT NULL,
    name                VARCHAR(200) NOT NULL,
    email               VARCHAR(200),
    linkedin_url        VARCHAR(500),
    profile_url         VARCHAR(500),
    profile_summary     TEXT,
    current_title       VARCHAR(200),
    current_company     VARCHAR(200),
    score               INT,
    score_breakdown     TEXT,
    status              VARCHAR(30) NOT NULL DEFAULT 'SOURCED',
    recruiter_notes     TEXT,
    sourced_at          DATETIME(6) NOT NULL,
    graded_at           DATETIME(6),
    outreach_sent_at    DATETIME(6),
    CONSTRAINT fk_candidates_job FOREIGN KEY (job_id) REFERENCES jobs(id) ON DELETE CASCADE,
    INDEX idx_candidates_job_id (job_id),
    INDEX idx_candidates_status (status),
    INDEX idx_candidates_score (score)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS interviews (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    candidate_id        BIGINT NOT NULL UNIQUE,
    scheduling_token    VARCHAR(36) NOT NULL UNIQUE,
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    scheduled_at        DATETIME(6),
    duration_minutes    INT NOT NULL DEFAULT 30,
    google_event_id     VARCHAR(100),
    meeting_link        VARCHAR(500),
    conversation_state  LONGTEXT,
    created_at          DATETIME(6) NOT NULL,
    completed_at        DATETIME(6),
    CONSTRAINT fk_interviews_candidate FOREIGN KEY (candidate_id) REFERENCES candidates(id) ON DELETE CASCADE,
    INDEX idx_interviews_token (scheduling_token),
    INDEX idx_interviews_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Flyway health-check table — proves migrations run end-to-end
CREATE TABLE IF NOT EXISTS app_info (
    key_name    VARCHAR(50) PRIMARY KEY,
    value       VARCHAR(200) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO app_info (key_name, value) VALUES ('version', '0.1.0')
    ON DUPLICATE KEY UPDATE value = VALUES(value);

CREATE TABLE IF NOT EXISTS outreach_emails (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    candidate_id    BIGINT NOT NULL,
    subject         VARCHAR(300) NOT NULL,
    body            TEXT NOT NULL,
    sent_at         DATETIME(6) NOT NULL,
    opened          TINYINT(1) NOT NULL DEFAULT 0,
    opened_at       DATETIME(6),
    CONSTRAINT fk_outreach_candidate FOREIGN KEY (candidate_id) REFERENCES candidates(id) ON DELETE CASCADE,
    INDEX idx_outreach_candidate_id (candidate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
