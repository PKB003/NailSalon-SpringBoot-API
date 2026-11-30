-- =====================================================================
-- V5 — Sprint 4: Loyalty (Phương án 3), QR, Voucher, Review
--
-- Thêm:
--   * loyalty_program_config     — earn rate, point value, tier threshold, cap,
--                                  quyền lợi hạng; hiệu lực theo ngày (S4-01/04/05)
--   * loyalty_account            — ví điểm 1-1 với customer/user (S4-01)
--   * loyalty_transaction        — ledger append-only; balance = tổng ledger (S4-01)
--   * qr_token                   — QR dùng 1 lần, lưu hash, TTL 5' (S4-02)
--   * tier_history               — lịch sử lên/xuống hạng + soft landing (S4-04)
--   * loyalty_benefit_usage      — chống dùng lại quyền lợi theo kỳ (S4-05)
--   * voucher / voucher_redemption — CRUD, validate, usage limit, stacking (S4-06)
--   * review                     — chỉ booking completed, 1 review/booking (S4-07)
--   * referral                   — chống self-referral, thưởng 2 phía (S4-08)
--   * invoice.loyalty_*          — snapshot voucher/điểm trên hoá đơn (S4-03)
--
-- Quy ước: MySQL 8 + H2 MODE=MySQL. Tiền DECIMAL(10,2), điểm INT,
-- UUID CHAR(36), thời gian DATETIME(6). Không dùng JSON/ENGINE.
-- Migration dạng expand: chỉ thêm bảng/cột nullable hoặc có default.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Cấu hình chương trình loyalty (versioned theo valid_from)
-- ---------------------------------------------------------------------
CREATE TABLE loyalty_program_config (
    id                                  BIGINT        NOT NULL AUTO_INCREMENT,
    earn_rate                           DECIMAL(10,2) NOT NULL,   -- EUR chi tiêu / 1 điểm
    point_value                         DECIMAL(10,4) NOT NULL,   -- EUR / 1 điểm
    min_redeem_points                   INT           NOT NULL,
    expiry_months                       INT           NOT NULL,
    welcome_bonus_points                INT           NOT NULL,
    referral_bonus_points               INT           NOT NULL,
    happy_hour_multiplier               DECIMAL(5,2)  NOT NULL,
    happy_hour_days                     VARCHAR(64)   NOT NULL,   -- TUESDAY,WEDNESDAY
    silver_min_spend                    DECIMAL(10,2) NOT NULL,
    gold_min_spend                      DECIMAL(10,2) NOT NULL,
    platinum_min_spend                  DECIMAL(10,2) NOT NULL,
    silver_multiplier                   DECIMAL(5,2)  NOT NULL,
    gold_multiplier                     DECIMAL(5,2)  NOT NULL,
    platinum_multiplier                 DECIMAL(5,2)  NOT NULL,
    silver_max_redeem_percent           DECIMAL(5,2)  NOT NULL,
    gold_max_redeem_percent             DECIMAL(5,2)  NOT NULL,
    platinum_max_redeem_percent         DECIMAL(5,2)  NOT NULL,
    silver_birthday_bonus               INT           NOT NULL,
    gold_birthday_bonus                 INT           NOT NULL,
    platinum_birthday_bonus             INT           NOT NULL,
    gold_priority_booking               BOOLEAN       NOT NULL,
    platinum_priority_booking           BOOLEAN       NOT NULL,
    gold_late_reschedules_per_month     INT           NOT NULL,
    platinum_late_reschedules_per_month INT           NOT NULL,
    platinum_free_addons_per_quarter    INT           NOT NULL,
    soft_landing_months                 INT           NOT NULL,
    active                              BOOLEAN       NOT NULL DEFAULT TRUE,
    valid_from                          DATETIME(6)   NOT NULL,
    created_at                          DATETIME(6)   NOT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX idx_loyalty_config_active ON loyalty_program_config (active, valid_from);

-- ---------------------------------------------------------------------
-- 2. Ví điểm: 1 tài khoản / khách; balance luôn = tổng ledger
-- ---------------------------------------------------------------------
CREATE TABLE loyalty_account (
    id                  CHAR(36)      NOT NULL,
    customer_id         CHAR(36)      NOT NULL,
    points_balance      INT           NOT NULL DEFAULT 0,
    lifetime_points     INT           NOT NULL DEFAULT 0,
    tier                VARCHAR(16)   NOT NULL,
    tier_since          DATETIME(6)   NOT NULL,
    soft_landing_until  DATETIME(6)   NULL,
    rolling_spend       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_loyalty_account_customer UNIQUE (customer_id)
);
CREATE INDEX idx_loyalty_account_tier ON loyalty_account (tier);

CREATE TABLE loyalty_transaction (
    id               CHAR(36)     NOT NULL,
    account_id       CHAR(36)     NOT NULL,
    booking_id       BIGINT       NULL,
    invoice_id       CHAR(36)     NULL,
    transaction_type VARCHAR(32)  NOT NULL,   -- EARN | REDEEM | REFUND_REVERSAL | ...
    points           INT          NOT NULL,   -- có dấu: âm = trừ điểm
    balance_after    INT          NOT NULL,
    remaining_points INT          NOT NULL DEFAULT 0,
    expires_at       DATETIME(6)  NULL,
    expired          BOOLEAN      NOT NULL DEFAULT FALSE,
    reference_key    VARCHAR(191) NOT NULL,
    description      VARCHAR(255) NULL,
    created_by       VARCHAR(255) NULL,
    created_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_loyalty_tx_reference UNIQUE (reference_key)
);
CREATE INDEX idx_loyalty_tx_account_created ON loyalty_transaction (account_id, created_at);
CREATE INDEX idx_loyalty_tx_booking ON loyalty_transaction (booking_id);
CREATE INDEX idx_loyalty_tx_expiry ON loyalty_transaction (expires_at, expired);

-- ---------------------------------------------------------------------
-- 3. QR token (S4-02): plain token chỉ trả 1 lần, DB lưu SHA-256
-- ---------------------------------------------------------------------
CREATE TABLE qr_token (
    id               CHAR(36)    NOT NULL,
    account_id       CHAR(36)    NOT NULL,
    token_hash       VARCHAR(64) NOT NULL,
    expires_at       DATETIME(6) NOT NULL,
    used_at          DATETIME(6) NULL,
    used_booking_id  BIGINT      NULL,
    created_at       DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_qr_token_hash UNIQUE (token_hash)
);
CREATE INDEX idx_qr_token_account ON qr_token (account_id, expires_at);

-- ---------------------------------------------------------------------
-- 4. Lịch sử hạng + soft landing (S4-04)
-- ---------------------------------------------------------------------
CREATE TABLE tier_history (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    account_id     CHAR(36)    NOT NULL,
    from_tier      VARCHAR(16) NOT NULL,
    to_tier        VARCHAR(16) NOT NULL,
    reason         VARCHAR(64) NOT NULL,
    effective_from DATETIME(6) NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX idx_tier_history_account ON tier_history (account_id, created_at);

-- ---------------------------------------------------------------------
-- 5. Quyền lợi hạng dùng theo kỳ (S4-05)
-- ---------------------------------------------------------------------
CREATE TABLE loyalty_benefit_usage (
    id           CHAR(36)     NOT NULL,
    account_id   CHAR(36)     NOT NULL,
    benefit_type VARCHAR(32)  NOT NULL,   -- LATE_RESCHEDULE | FREE_ADDON
    period_key   VARCHAR(32)  NOT NULL,   -- 2026-11 | 2026-Q4
    reference    VARCHAR(191) NULL,
    used_at      DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_benefit_period UNIQUE (account_id, benefit_type, period_key)
);

-- ---------------------------------------------------------------------
-- 6. Voucher (S4-06)
-- ---------------------------------------------------------------------
CREATE TABLE voucher (
    id               CHAR(36)      NOT NULL,
    code             VARCHAR(64)   NOT NULL,
    description      VARCHAR(500)  NULL,
    voucher_type     VARCHAR(16)   NOT NULL,   -- PERCENT | FIXED
    voucher_value    DECIMAL(10,2) NOT NULL,
    min_spend        DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    max_uses         INT           NULL,
    used_count       INT           NOT NULL DEFAULT 0,
    per_customer_limit INT         NULL,
    start_at         DATETIME(6)   NOT NULL,
    end_at           DATETIME(6)   NOT NULL,
    stacking_allowed BOOLEAN       NOT NULL DEFAULT FALSE,
    active           BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at       DATETIME(6)   NOT NULL,
    updated_at       DATETIME(6)   NOT NULL,
    version          BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_voucher_code UNIQUE (code)
);
CREATE INDEX idx_voucher_active_window ON voucher (active, start_at, end_at);

CREATE TABLE voucher_redemption (
    id           CHAR(36)      NOT NULL,
    voucher_id   CHAR(36)      NOT NULL,
    customer_id  CHAR(36)      NULL,
    booking_id   BIGINT        NOT NULL,
    invoice_id   CHAR(36)      NOT NULL,
    amount       DECIMAL(10,2) NOT NULL,
    created_at   DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_voucher_booking UNIQUE (voucher_id, booking_id)
);
CREATE INDEX idx_voucher_redemption_customer ON voucher_redemption (voucher_id, customer_id);

-- ---------------------------------------------------------------------
-- 7. Review (S4-07): 1 review / booking
-- ---------------------------------------------------------------------
CREATE TABLE review (
    id              CHAR(36)      NOT NULL,
    booking_id      BIGINT        NOT NULL,
    customer_id     CHAR(36)      NOT NULL,
    staff_id        BIGINT        NULL,
    rating          INT           NOT NULL,
    content         VARCHAR(2000) NULL,
    status          VARCHAR(16)   NOT NULL,   -- PENDING | APPROVED | REJECTED
    reply           VARCHAR(1000) NULL,
    replied_at      DATETIME(6)   NULL,
    moderation_note VARCHAR(500)  NULL,
    moderated_by    VARCHAR(255)  NULL,
    moderated_at    DATETIME(6)   NULL,
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_review_booking UNIQUE (booking_id)
);
CREATE INDEX idx_review_status ON review (status, created_at);
CREATE INDEX idx_review_staff ON review (staff_id, status);

-- ---------------------------------------------------------------------
-- 8. Referral (S4-08)
-- ---------------------------------------------------------------------
CREATE TABLE referral (
    id                   CHAR(36)    NOT NULL,
    code                 VARCHAR(32) NOT NULL,
    referrer_customer_id CHAR(36)    NOT NULL,
    referred_customer_id CHAR(36)    NULL,
    status               VARCHAR(16) NOT NULL,   -- PENDING | COMPLETED | REWARDED | CANCELLED
    reward_points        INT         NOT NULL,
    created_at           DATETIME(6) NOT NULL,
    completed_at         DATETIME(6) NULL,
    rewarded_at          DATETIME(6) NULL,
    version              BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_referral_code UNIQUE (code)
);
CREATE INDEX idx_referral_referrer ON referral (referrer_customer_id, status);
CREATE INDEX idx_referral_referred ON referral (referred_customer_id, status);

-- ---------------------------------------------------------------------
-- 9. Snapshot loyalty trên hoá đơn (S4-03)
-- ---------------------------------------------------------------------
ALTER TABLE invoice ADD COLUMN loyalty_customer_id CHAR(36) NULL;
ALTER TABLE invoice ADD COLUMN voucher_code VARCHAR(64) NULL;
ALTER TABLE invoice ADD COLUMN voucher_discount DECIMAL(10,2) NOT NULL DEFAULT 0.00;
ALTER TABLE invoice ADD COLUMN points_redeemed INT NOT NULL DEFAULT 0;
ALTER TABLE invoice ADD COLUMN points_discount DECIMAL(10,2) NOT NULL DEFAULT 0.00;
ALTER TABLE invoice ADD COLUMN points_earned INT NOT NULL DEFAULT 0;
ALTER TABLE invoice ADD COLUMN points_reversed INT NOT NULL DEFAULT 0;
ALTER TABLE invoice ADD COLUMN redeem_restored INT NOT NULL DEFAULT 0;
ALTER TABLE invoice ADD COLUMN loyalty_tier VARCHAR(16) NULL;

CREATE INDEX idx_invoice_loyalty_customer ON invoice (loyalty_customer_id, issued_at);
