CREATE TABLE users (
    id                BIGSERIAL PRIMARY KEY,
    email             VARCHAR(255) NOT NULL UNIQUE,
    password_hash     VARCHAR(100) NOT NULL,
    display_name      VARCHAR(100) NOT NULL,
    role              VARCHAR(10)  NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'ADMIN')),
    follow_up_days    INT          NOT NULL DEFAULT 7 CHECK (follow_up_days BETWEEN 0 AND 60),
    email_reminders   BOOLEAN      NOT NULL DEFAULT TRUE,
    -- secret for the read-only calendar feed URL (ICS), rotatable
    calendar_token    VARCHAR(64)  NOT NULL UNIQUE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE applications (
    id               BIGSERIAL PRIMARY KEY,
    owner_id         BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    company          VARCHAR(120)  NOT NULL,
    role_title       VARCHAR(160)  NOT NULL,
    location         VARCHAR(120),
    work_mode        VARCHAR(10)   CHECK (work_mode IN ('ONSITE', 'HYBRID', 'REMOTE')),
    salary_min       NUMERIC(12, 0),
    salary_max       NUMERIC(12, 0),
    salary_currency  VARCHAR(3),
    job_url          VARCHAR(2048),
    source           VARCHAR(20)   NOT NULL DEFAULT 'OTHER',
    status           VARCHAR(12)   NOT NULL CHECK (status IN ('SAVED', 'APPLIED', 'INTERVIEW', 'OFFER', 'REJECTED')),
    priority         INT           NOT NULL DEFAULT 2 CHECK (priority BETWEEN 1 AND 3),
    applied_on       DATE,
    contact_name     VARCHAR(120),
    contact_email    VARCHAR(255),
    notes            TEXT,
    board_position   DOUBLE PRECISION NOT NULL DEFAULT 0,
    status_changed_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT salary_range CHECK (salary_min IS NULL OR salary_max IS NULL OR salary_min <= salary_max)
);
CREATE INDEX ix_applications_owner_status ON applications (owner_id, status, board_position);

-- Append-only audit trail of every status change.
CREATE TABLE status_changes (
    id              BIGSERIAL PRIMARY KEY,
    application_id  BIGINT       NOT NULL REFERENCES applications (id) ON DELETE CASCADE,
    from_status     VARCHAR(12),
    to_status       VARCHAR(12)  NOT NULL,
    changed_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    note            VARCHAR(500)
);
CREATE INDEX ix_status_changes_app ON status_changes (application_id, changed_at);

CREATE TABLE interviews (
    id                BIGSERIAL PRIMARY KEY,
    application_id    BIGINT        NOT NULL REFERENCES applications (id) ON DELETE CASCADE,
    owner_id          BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    starts_at         TIMESTAMPTZ   NOT NULL,
    duration_minutes  INT           NOT NULL DEFAULT 60 CHECK (duration_minutes BETWEEN 5 AND 600),
    kind              VARCHAR(16)   NOT NULL,
    location          VARCHAR(500),
    interviewer       VARCHAR(200),
    notes             TEXT,
    outcome           VARCHAR(10)   NOT NULL DEFAULT 'PENDING' CHECK (outcome IN ('PENDING', 'PASSED', 'FAILED', 'CANCELLED')),
    google_event_id   VARCHAR(200),
    calendar_sync_error VARCHAR(300),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_interviews_owner_start ON interviews (owner_id, starts_at);

CREATE TABLE reminders (
    id              BIGSERIAL PRIMARY KEY,
    application_id  BIGINT        NOT NULL REFERENCES applications (id) ON DELETE CASCADE,
    owner_id        BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    due_at          TIMESTAMPTZ   NOT NULL,
    message         VARCHAR(300)  NOT NULL,
    done            BOOLEAN       NOT NULL DEFAULT FALSE,
    automatic       BOOLEAN       NOT NULL DEFAULT FALSE,
    emailed_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_reminders_due ON reminders (due_at) WHERE NOT done AND emailed_at IS NULL;
CREATE INDEX ix_reminders_owner ON reminders (owner_id, done, due_at);

-- Google Calendar connection; tokens are AES-GCM encrypted at rest.
CREATE TABLE google_connections (
    user_id             BIGINT        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    google_email        VARCHAR(255),
    refresh_token_enc   TEXT          NOT NULL,
    access_token_enc    TEXT,
    access_expires_at   TIMESTAMPTZ,
    connected_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);

-- Short-lived OAuth "state" values with the PKCE verifier, kept server-side.
CREATE TABLE oauth_states (
    state          VARCHAR(64)  PRIMARY KEY,
    user_id        BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_verifier  VARCHAR(128) NOT NULL,
    expires_at     TIMESTAMPTZ  NOT NULL
);
