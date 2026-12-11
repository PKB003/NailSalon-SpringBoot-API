# Rollback V7 — giải phóng slot của booking đã huỷ

Migration: `src/main/resources/db/migration/V7__release_cancelled_slot_unique_key.sql`

## Nguyên tắc

- V7 bỏ `uk_booking_staff_start (staff_id, start_at)` và thay bằng unique chỉ trên
  booking còn chặn slot (`active_staff_id`, `active_start_at` là generated column).
- Rollback = tạo migration mới (không sửa V7 đã chạy). Không xoá dữ liệu booking.
- Sau V7, một slot có thể có **nhiều booking terminal** (storniert/abgeschlossen/
  nicht erschienen/abgelaufen) cùng `staff_id` + `start_at`.

## Kiểm tra trước khi rollback

```sql
-- Phân bố trạng thái
SELECT status, COUNT(*) FROM booking GROUP BY status;

-- Slot có nhiều booking active (unique mới đã chặn nên thường rỗng)
SELECT staff_id, start_at, COUNT(*)
FROM booking
WHERE status IN ('zahlung ausstehend', 'bestätigt', 'eingecheckt', 'in Bearbeitung')
GROUP BY staff_id, start_at
HAVING COUNT(*) > 1;

-- Slot vừa có booking terminal vừa có booking active → unique cũ sẽ FAIL nếu rollback
SELECT staff_id, start_at, COUNT(*) AS total,
       SUM(CASE WHEN status IN ('storniert', 'abgeschlossen', 'nicht erschienen', 'abgelaufen')
                THEN 1 ELSE 0 END) AS terminal
FROM booking
WHERE staff_id IS NOT NULL AND start_at IS NOT NULL
GROUP BY staff_id, start_at
HAVING COUNT(*) > 1;
```

## Script rollback (khi thực sự cần)

```sql
-- PostgreSQL: index không thuộc ALTER TABLE
DROP INDEX uk_booking_active_staff_start;
ALTER TABLE booking DROP COLUMN active_start_at;
ALTER TABLE booking DROP COLUMN active_staff_id;
CREATE UNIQUE INDEX uk_booking_staff_start ON booking (staff_id, start_at);
```

> **Cảnh báo:** nếu truy vấn thứ ba trả về dòng nào, `CREATE UNIQUE INDEX` sẽ thất bại.
> Phải xử lý dữ liệu trước (ví dụ lưu `start_at` gốc sang cột khác rồi set `NULL` cho
> booking terminal, hoặc xoá bản ghi test) — không tự động làm vì ảnh hưởng báo cáo.

Sau khi chạy, xoá dòng version `7` trong `flyway_schema_history` nếu muốn Flyway chạy lại V7,
hoặc giữ nguyên và đánh dấu baseline.

## Lưu ý dữ liệu

- Rollback đưa hành vi cũ trở lại: booking đã huỷ lại chiếm slot → `POST /bookings`
  có thể trả `409 DATA_INTEGRITY_VIOLATION`. Chỉ rollback khi thật sự cần.
- Không drop `booking`, `booking_item`, `booking_status_history` hay dữ liệu sprint trước.
