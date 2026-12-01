# Rollback V6 — Sprint 5 notification / reporting / branch

Migration: `src/main/resources/db/migration/V6__sprint5_notification_reporting_branch.sql`

## Nguyên tắc

- Migration dùng **expand**: chỉ thêm bảng/cột nullable + index, không đổi cột cũ.
- Rollback = tạo migration mới `V7__rollback_v6.sql` (không sửa V6 đã chạy).
- `notification_outbox` có thể chứa thông báo chưa gửi; backup trước khi drop nếu cần đối soát.
- `booking.branch_id` là cột nullable, backfill từ `staff.branch_id`; rollback chỉ drop cột,
  không ảnh hưởng booking gốc.

## Kiểm tra trước khi rollback

```sql
SELECT COUNT(*) FROM notification_outbox;
SELECT COUNT(*) FROM notification_outbox WHERE status IN ('PENDING','RETRY');
SELECT COUNT(*) FROM notification_template;
SELECT COUNT(*) FROM booking WHERE branch_id IS NOT NULL;
```

## Script rollback (khi thực sự cần)

```sql
-- 1. Multi-branch
DROP INDEX idx_booking_branch_start ON booking;
ALTER TABLE booking DROP FOREIGN KEY fk_booking_branch;
ALTER TABLE booking DROP COLUMN branch_id;

-- 2. Notification
DROP INDEX idx_notification_outbox_branch ON notification_outbox;
DROP INDEX idx_notification_outbox_due ON notification_outbox;
DROP TABLE IF EXISTS notification_outbox;
DROP INDEX idx_notification_template_code ON notification_template;
DROP TABLE IF EXISTS notification_template;
```

Sau khi chạy, xóa dòng tương ứng trong `flyway_schema_history` (version `6`) nếu muốn
Flyway chạy lại V6, hoặc giữ nguyên và đánh dấu baseline.

## Lưu ý dữ liệu

- Backup `notification_outbox` trước khi drop: có thể còn message `PENDING/RETRY/DEAD`
  cần gửi lại hoặc điều tra.
- Không drop `branch`, `staff`, `invoice`, `booking` của các sprint trước.
- Nếu chỉ muốn tắt worker mà giữ schema: đặt `app.notification.worker-enabled=false`
  và `app.notification.reminder-enabled=false` thay vì rollback.
