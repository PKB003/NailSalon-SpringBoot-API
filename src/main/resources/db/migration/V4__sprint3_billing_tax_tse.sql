-- =====================================================================
-- V4 — Sprint 3: POS, Payment, Invoice & Tax
--
-- Thêm:
--   * tax_config                 — §19 UStG / 19% VAT, switchable không cần deploy (D16)
--   * deposit_policy             — bật/tắt cọc + % (D4, S3-03)
--   * invoice_sequence           — cấp số tuần tự an toàn bằng row lock (S3-05)
--   * invoice / invoice_line     — hoá đơn §14 UStG + snapshot thuế/giá (S3-01/04/05)
--   * payment / refund           — split payment + hoàn tiền (S3-01/02)
--   * tip_allocation / tip_payout— tip 80/20 + payout (S3-06, D15)
--   * cash_session / cash_movement / z_report — Kassenbuch + Z-report (S3-07)
--   * deposit                    — cọc thủ công, gateway sẵn cho Stripe (S3-03)
--   * tse_transaction            — bằng chứng TSE append-only (S3-09)
--   * services.tax_*             — cấu hình thuế/kế toán theo dịch vụ
--
-- Quy ước: MySQL 8 + H2 MODE=MySQL. Tiền DECIMAL(10,2), UUID CHAR(36),
-- thời gian DATETIME(6). Không dùng JSON/ENGINE để H2 chạy được.
-- Migration dạng expand: chỉ thêm bảng/cột nullable, không drop dữ liệu cũ.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Thuế: cấu hình hiện hành + lịch sử (snapshot trên invoice)
-- ---------------------------------------------------------------------
CREATE TABLE tax_config (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    tax_mode         VARCHAR(32)  NOT NULL,           -- SMALL_BUSINESS | STANDARD_19
    tax_rate         DECIMAL(5,2) NOT NULL,           -- 0.00 | 19.00
    tax_code         VARCHAR(16)  NOT NULL,           -- §19 = 0, standard = 19
    revenue_account  VARCHAR(16)  NOT NULL,           -- DATEV Erlöskonto
    active           BOOLEAN      NOT NULL DEFAULT TRUE,
    valid_from       DATETIME(6)  NOT NULL,
    created_at       DATETIME(6)  NOT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX idx_tax_config_active ON tax_config (active, valid_from);

-- ---------------------------------------------------------------------
-- 2. Cọc: chính sách bật/tắt không cần deploy
-- ---------------------------------------------------------------------
CREATE TABLE deposit_policy (
    id          BIGINT       NOT NULL,
    enabled     BOOLEAN      NOT NULL,
    percent     DECIMAL(5,2) NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id)
);

-- ---------------------------------------------------------------------
-- 3. Cấp số tuần tự: invoice + Z-report, khóa row khi cấp
-- ---------------------------------------------------------------------
CREATE TABLE invoice_sequence (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    branch_id      BIGINT      NOT NULL,
    sequence_year  INT         NOT NULL,
    prefix         VARCHAR(16) NOT NULL,
    next_number    BIGINT      NOT NULL,
    updated_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_invoice_sequence UNIQUE (branch_id, sequence_year, prefix)
);

-- ---------------------------------------------------------------------
-- 4. Invoice header — snapshot toàn bộ dữ liệu pháp lý
-- ---------------------------------------------------------------------
CREATE TABLE invoice (
    id                    CHAR(36)      NOT NULL,
    invoice_number        VARCHAR(32)   NOT NULL,
    branch_id             BIGINT        NOT NULL,
    booking_id            BIGINT        NULL,
    customer_id           CHAR(36)      NULL,
    status                VARCHAR(32)   NOT NULL,     -- ISSUED | PARTIALLY_REFUNDED | REFUNDED | STORNO
    tax_mode              VARCHAR(32)   NOT NULL,
    tax_rate              DECIMAL(5,2)  NOT NULL,
    currency              VARCHAR(3)    NOT NULL,
    net_total             DECIMAL(10,2) NOT NULL,
    vat_total             DECIMAL(10,2) NOT NULL,
    gross_total           DECIMAL(10,2) NOT NULL,
    discount_total        DECIMAL(10,2) NOT NULL,
    tip_total             DECIMAL(10,2) NOT NULL,
    amount_due            DECIMAL(10,2) NOT NULL,
    paid_total            DECIMAL(10,2) NOT NULL,
    refunded_total        DECIMAL(10,2) NOT NULL,
    service_date          DATE          NOT NULL,
    issued_at             DATETIME(6)   NOT NULL,
    seller_name           VARCHAR(255)  NOT NULL,
    seller_address        VARCHAR(500)  NOT NULL,
    seller_tax_number     VARCHAR(64)   NULL,
    seller_vat_id         VARCHAR(64)   NULL,
    buyer_name            VARCHAR(255)  NULL,
    buyer_address         VARCHAR(500)  NULL,
    buyer_email           VARCHAR(255)  NULL,
    storno_of_invoice_id  CHAR(36)      NULL,
    storno_reason         VARCHAR(500)  NULL,
    note                  VARCHAR(1000) NULL,
    tse_tx_id             CHAR(36)      NULL,
    tse_status            VARCHAR(32)   NULL,
    created_by            VARCHAR(255)  NULL,
    created_at            DATETIME(6)   NOT NULL,
    updated_at            DATETIME(6)   NOT NULL,
    version               BIGINT        NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_invoice_number UNIQUE (invoice_number)
);
CREATE INDEX idx_invoice_branch_date ON invoice (branch_id, issued_at);
CREATE INDEX idx_invoice_booking ON invoice (booking_id);
CREATE INDEX idx_invoice_status ON invoice (status);

-- ---------------------------------------------------------------------
-- 5. Invoice lines — service/add-on/tip, snapshot net–VAT–gross
-- ---------------------------------------------------------------------
CREATE TABLE invoice_line (
    id                     CHAR(36)      NOT NULL,
    invoice_id             CHAR(36)      NOT NULL,
    position               INT           NOT NULL,
    line_type              VARCHAR(16)   NOT NULL,     -- SERVICE | ADDON | TIP
    description            VARCHAR(500)  NOT NULL,
    quantity               INT           NOT NULL,
    unit_price_gross       DECIMAL(10,2) NOT NULL,
    discount_share         DECIMAL(10,2) NOT NULL,
    net_amount             DECIMAL(10,2) NOT NULL,
    vat_amount             DECIMAL(10,2) NOT NULL,
    gross_amount           DECIMAL(10,2) NOT NULL,
    tax_rate               DECIMAL(5,2)  NOT NULL,
    tax_code               VARCHAR(16)   NOT NULL,
    revenue_account        VARCHAR(16)   NOT NULL,
    service_id             BIGINT        NULL,
    staff_id               BIGINT        NULL,
    staff_name             VARCHAR(255)  NULL,
    staff_commission_rate  DECIMAL(5,4)  NULL,
    commission_amount      DECIMAL(10,2) NULL,
    booking_item_id        BIGINT        NULL,
    created_at             DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_invoice_line_invoice FOREIGN KEY (invoice_id) REFERENCES invoice (id)
);
CREATE INDEX idx_invoice_line_invoice ON invoice_line (invoice_id, position);

-- ---------------------------------------------------------------------
-- 6. Payment + refund (split payment)
-- ---------------------------------------------------------------------
CREATE TABLE payment (
    id               CHAR(36)      NOT NULL,
    invoice_id       CHAR(36)      NOT NULL,
    booking_id       BIGINT        NULL,
    method           VARCHAR(16)   NOT NULL,           -- CASH | CARD | BANK_TRANSFER
    amount           DECIMAL(10,2) NOT NULL,
    tip_amount       DECIMAL(10,2) NOT NULL,
    status           VARCHAR(24)   NOT NULL,           -- COMPLETED | PARTIALLY_REFUNDED | REFUNDED
    paid_at          DATETIME(6)   NOT NULL,
    reference        VARCHAR(255)  NULL,
    cash_session_id  CHAR(36)      NULL,
    created_by       VARCHAR(255)  NULL,
    created_at       DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_payment_invoice FOREIGN KEY (invoice_id) REFERENCES invoice (id)
);
CREATE INDEX idx_payment_invoice ON payment (invoice_id);
CREATE INDEX idx_payment_paid_at ON payment (paid_at);

CREATE TABLE refund (
    id               CHAR(36)      NOT NULL,
    payment_id       CHAR(36)      NOT NULL,
    invoice_id       CHAR(36)      NOT NULL,
    method           VARCHAR(16)   NOT NULL,
    amount           DECIMAL(10,2) NOT NULL,
    reason           VARCHAR(500)  NOT NULL,
    refunded_at      DATETIME(6)   NOT NULL,
    cash_session_id  CHAR(36)      NULL,
    created_by       VARCHAR(255)  NULL,
    created_at       DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    CONSTRAINT fk_refund_invoice FOREIGN KEY (invoice_id) REFERENCES invoice (id)
);
CREATE INDEX idx_refund_invoice ON refund (invoice_id);

-- ---------------------------------------------------------------------
-- 7. Tip 80/20 + payout
-- ---------------------------------------------------------------------
CREATE TABLE tip_allocation (
    id             CHAR(36)      NOT NULL,
    invoice_id     CHAR(36)      NOT NULL,
    payment_id     CHAR(36)      NULL,
    staff_id       BIGINT        NULL,
    staff_name     VARCHAR(255)  NULL,
    kind           VARCHAR(16)   NOT NULL,             -- STAFF | HOUSE
    amount         DECIMAL(10,2) NOT NULL,
    share_percent  DECIMAL(5,2)  NOT NULL,
    status         VARCHAR(16)   NOT NULL,             -- PENDING | PAID
    tip_payout_id  CHAR(36)      NULL,
    created_at     DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_tip_allocation_invoice FOREIGN KEY (invoice_id) REFERENCES invoice (id)
);
CREATE INDEX idx_tip_allocation_staff_status ON tip_allocation (staff_id, status);

CREATE TABLE tip_payout (
    id            CHAR(36)      NOT NULL,
    staff_id      BIGINT        NOT NULL,
    staff_name    VARCHAR(255)  NULL,
    period_from   DATE          NOT NULL,
    period_to     DATE          NOT NULL,
    total_amount  DECIMAL(10,2) NOT NULL,
    status        VARCHAR(16)   NOT NULL,
    paid_at       DATETIME(6)   NOT NULL,
    created_by    VARCHAR(255)  NULL,
    created_at    DATETIME(6)   NOT NULL,
    PRIMARY KEY (id)
);

-- ---------------------------------------------------------------------
-- 8. Kassenbuch / Z-report
-- ---------------------------------------------------------------------
CREATE TABLE cash_session (
    id                CHAR(36)      NOT NULL,
    branch_id         BIGINT        NOT NULL,
    status            VARCHAR(16)   NOT NULL,          -- OPEN | CLOSED
    opened_at         DATETIME(6)   NOT NULL,
    closed_at         DATETIME(6)   NULL,
    opening_float     DECIMAL(10,2) NOT NULL,
    expected_cash     DECIMAL(10,2) NULL,
    counted_cash      DECIMAL(10,2) NULL,
    difference        DECIMAL(10,2) NULL,
    z_report_number   VARCHAR(32)   NULL,
    opened_by         VARCHAR(255)  NULL,
    closed_by         VARCHAR(255)  NULL,
    created_at        DATETIME(6)   NOT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX idx_cash_session_branch_status ON cash_session (branch_id, status);

CREATE TABLE cash_movement (
    id               CHAR(36)      NOT NULL,
    cash_session_id  CHAR(36)      NOT NULL,
    movement_type    VARCHAR(24)   NOT NULL,
    amount           DECIMAL(10,2) NOT NULL,           -- signed: + Einnahme, - Ausgabe
    description      VARCHAR(500)  NULL,
    reference_type   VARCHAR(32)   NULL,
    reference_id     VARCHAR(64)   NULL,
    created_by       VARCHAR(255)  NULL,
    created_at       DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_cash_movement_session FOREIGN KEY (cash_session_id) REFERENCES cash_session (id)
);
CREATE INDEX idx_cash_movement_session ON cash_movement (cash_session_id, created_at);

CREATE TABLE z_report (
    id                   CHAR(36)      NOT NULL,
    cash_session_id      CHAR(36)      NOT NULL,
    report_number        VARCHAR(32)   NOT NULL,
    business_date        DATE          NOT NULL,
    invoice_count        INT           NOT NULL,
    net_total            DECIMAL(10,2) NOT NULL,
    vat_total            DECIMAL(10,2) NOT NULL,
    gross_total          DECIMAL(10,2) NOT NULL,
    tip_total            DECIMAL(10,2) NOT NULL,
    cash_total           DECIMAL(10,2) NOT NULL,
    card_total           DECIMAL(10,2) NOT NULL,
    bank_transfer_total  DECIMAL(10,2) NOT NULL,
    refund_total         DECIMAL(10,2) NOT NULL,
    cash_expected        DECIMAL(10,2) NOT NULL,
    cash_counted         DECIMAL(10,2) NOT NULL,
    cash_difference      DECIMAL(10,2) NOT NULL,
    created_by           VARCHAR(255)  NULL,
    created_at           DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_z_report_number UNIQUE (report_number)
);

-- ---------------------------------------------------------------------
-- 9. Cọc thủ công + chỗ sẵn cho Stripe
-- ---------------------------------------------------------------------
CREATE TABLE deposit (
    id                 CHAR(36)      NOT NULL,
    booking_id         BIGINT        NOT NULL,
    amount             DECIMAL(10,2) NOT NULL,
    method             VARCHAR(16)   NOT NULL,
    status             VARCHAR(16)   NOT NULL,         -- PENDING | PAID | REFUNDED | CANCELLED
    gateway            VARCHAR(32)   NOT NULL,         -- MANUAL | STRIPE
    gateway_reference  VARCHAR(255)  NULL,
    note               VARCHAR(500)  NULL,
    paid_at            DATETIME(6)   NULL,
    refunded_at        DATETIME(6)   NULL,
    refund_reason      VARCHAR(500)  NULL,
    created_by         VARCHAR(255)  NULL,
    created_at         DATETIME(6)   NOT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX idx_deposit_booking ON deposit (booking_id);

-- ---------------------------------------------------------------------
-- 10. TSE — append-only, không xoá (GoBD)
-- ---------------------------------------------------------------------
CREATE TABLE tse_transaction (
    id                    CHAR(36)      NOT NULL,
    branch_id             BIGINT        NULL,
    invoice_id            CHAR(36)      NULL,
    payment_id            CHAR(36)      NULL,
    storno_of_invoice_id  CHAR(36)      NULL,
    tx_id                 CHAR(36)      NOT NULL,
    tx_number             VARCHAR(64)   NULL,
    tss_id                VARCHAR(64)   NULL,
    client_id             VARCHAR(64)   NULL,
    serial_number         VARCHAR(64)   NULL,
    receipt_type          VARCHAR(32)   NOT NULL,      -- RECEIPT | CANCELLATION
    receipt_json          LONGTEXT      NULL,
    signature_algorithm   VARCHAR(64)   NULL,
    signature_value       VARCHAR(2048) NULL,
    signature_counter     BIGINT        NULL,
    qr_payload            TEXT          NULL,
    status                VARCHAR(16)   NOT NULL,      -- PENDING | SIGNED | FAILED | SKIPPED
    attempt_count         INT           NOT NULL DEFAULT 0,
    next_retry_at         DATETIME(6)   NULL,
    error_code            VARCHAR(64)   NULL,
    error_message         VARCHAR(512)  NULL,
    started_at            DATETIME(6)   NULL,
    finished_at           DATETIME(6)   NULL,
    created_at            DATETIME(6)   NOT NULL,
    updated_at            DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_tse_tx_id UNIQUE (tx_id)
);
CREATE INDEX idx_tse_status_retry ON tse_transaction (status, next_retry_at);
CREATE INDEX idx_tse_invoice ON tse_transaction (invoice_id);
CREATE INDEX idx_tse_created ON tse_transaction (created_at);

-- ---------------------------------------------------------------------
-- 11. Dịch vụ: cấu hình thuế/kế toán (nullable để tương thích dữ liệu cũ)
-- ---------------------------------------------------------------------
ALTER TABLE services ADD COLUMN tax_rate DECIMAL(5,2) NULL;
ALTER TABLE services ADD COLUMN tax_code VARCHAR(16) NULL;
ALTER TABLE services ADD COLUMN revenue_account VARCHAR(16) NULL;
ALTER TABLE services ADD COLUMN cost_center VARCHAR(32) NULL;
