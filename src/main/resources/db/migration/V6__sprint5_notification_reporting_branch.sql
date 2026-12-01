-- =====================================================================
-- Sprint 5 — Notification outbox, reporting, multi-branch readiness
-- MySQL 8 / H2 MODE=MySQL. Không dùng JSON/ENGINE để chạy được trên cả hai.
-- =====================================================================

-- ---------------------------------------------------------------------
-- S5-01: template + outbox
-- ---------------------------------------------------------------------
CREATE TABLE notification_template (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(64)  NOT NULL,
    locale      VARCHAR(8)   NOT NULL,
    channel     VARCHAR(16)  NOT NULL,
    version     INT          NOT NULL DEFAULT 1,
    subject     VARCHAR(255),
    body        TEXT         NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_notification_template UNIQUE (code, locale, version)
);

CREATE INDEX idx_notification_template_code ON notification_template (code, locale, active);

CREATE TABLE notification_outbox (
    id              CHAR(36)      NOT NULL,
    branch_id       BIGINT        NULL,
    channel         VARCHAR(16)   NOT NULL,
    template_code   VARCHAR(64)   NOT NULL,
    locale          VARCHAR(8)    NOT NULL,
    recipient       VARCHAR(255)  NOT NULL,
    recipient_name  VARCHAR(255),
    subject         VARCHAR(255),
    body            TEXT          NOT NULL,
    event_type      VARCHAR(64)   NOT NULL,
    reference_key   VARCHAR(128)  NOT NULL,
    status          VARCHAR(16)   NOT NULL,
    attempts        INT           NOT NULL DEFAULT 0,
    max_attempts    INT           NOT NULL DEFAULT 5,
    next_attempt_at DATETIME(6)   NOT NULL,
    last_error      VARCHAR(1000),
    scheduled_at    DATETIME(6)   NOT NULL,
    sent_at         DATETIME(6),
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_notification_outbox_reference UNIQUE (reference_key),
    CONSTRAINT fk_notification_outbox_branch FOREIGN KEY (branch_id)
        REFERENCES branch (id) ON DELETE SET NULL
);

CREATE INDEX idx_notification_outbox_due ON notification_outbox (status, next_attempt_at);
CREATE INDEX idx_notification_outbox_branch ON notification_outbox (branch_id, created_at);

-- ---------------------------------------------------------------------
-- S5-05: booking.branch_id xuyên suốt + backfill từ staff hiện có
-- ---------------------------------------------------------------------
ALTER TABLE booking ADD COLUMN branch_id BIGINT NULL;
ALTER TABLE booking ADD CONSTRAINT fk_booking_branch FOREIGN KEY (branch_id)
    REFERENCES branch (id) ON DELETE SET NULL;
CREATE INDEX idx_booking_branch_start ON booking (branch_id, start_at);

UPDATE booking
SET branch_id = (SELECT s.branch_id FROM staff s WHERE s.id = booking.staff_id)
WHERE branch_id IS NULL AND staff_id IS NOT NULL;
