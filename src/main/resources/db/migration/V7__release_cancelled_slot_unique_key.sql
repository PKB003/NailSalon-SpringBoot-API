-- =====================================================================
-- V7 — Giải phóng slot của booking đã huỷ (fix 409 DATA_INTEGRITY_VIOLATION)
--
-- Vấn đề: uk_booking_staff_start UNIQUE (staff_id, start_at) áp cho MỌI
-- booking, kể cả booking terminal (storniert/abgeschlossen/nicht erschienen/
-- abgelaufen). Sau khi huỷ, availability trả lại slot nhưng INSERT booking mới
-- vẫn đụng unique key cũ → "Duplicate entry ... for key
-- 'booking.uk_booking_staff_start'" → 409 DATA_INTEGRITY_VIOLATION.
--
-- Cách sửa: chỉ unique trên booking còn chặn slot (BLOCKING). Dùng generated
-- column để DB tự tính, không phụ thuộc code ứng dụng:
--   * booking BLOCKING  → active_staff_id/active_start_at có giá trị → unique
--   * booking terminal  → NULL → nhiều booking terminal cùng slot vẫn hợp lệ
--
-- Chạy được trên MySQL 8 (unique index trên virtual generated column được hỗ
-- trợ) và H2 MODE=MySQL (dùng trong FlywayMigrationTest).
-- =====================================================================

-- 1. Bỏ unique key cũ (tính cả booking terminal).
ALTER TABLE booking DROP INDEX uk_booking_staff_start;

-- 2. Cột generated chỉ mang giá trị với trạng thái còn chặn slot.
--    Danh sách khớp BookingStatus.BLOCKING:
--    PENDING_PAYMENT, CONFIRMED, CHECKED_IN, IN_SERVICE.
ALTER TABLE booking
    ADD COLUMN active_staff_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN status IN ('zahlung ausstehend', 'bestätigt', 'eingecheckt', 'in Bearbeitung')
             THEN staff_id
             ELSE NULL
        END
    );

ALTER TABLE booking
    ADD COLUMN active_start_at DATETIME(6) GENERATED ALWAYS AS (
        CASE WHEN status IN ('zahlung ausstehend', 'bestätigt', 'eingecheckt', 'in Bearbeitung')
             THEN start_at
             ELSE NULL
        END
    );

-- 3. Unique chỉ trên booking còn hoạt động. NULL không tham gia unique nên
--    các booking đã huỷ/hoàn tất không còn chiếm slot.
CREATE UNIQUE INDEX uk_booking_active_staff_start
    ON booking (active_staff_id, active_start_at);
