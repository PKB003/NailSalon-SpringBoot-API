# Rollback V5 — Sprint 4 loyalty / voucher / review

> **PostgreSQL 16:** migration chạy trên PostgreSQL. Lệnh MySQL trong tài liệu này chỉ
> còn giá trị lịch sử; dùng `pg_dump`/`psql` và cú pháp `DROP INDEX <name>;`.

Migration: `src/main/resources/db/migration/V5__sprint4_loyalty_voucher_review.sql`

## Nguyên tắc

- Migration dạng **expand**: chỉ thêm bảng/cột nullable hoặc có default.
- Rollback = tạo migration mới `V6__rollback_v5.sql` (không sửa V5 đã chạy).
- Chỉ rollback khi chưa có dữ liệu loyalty/voucher/review cần giữ; nếu đã có dữ liệu,
  ưu tiên giữ bảng và tắt feature thay vì drop.

## Kiểm tra trước khi rollback

```sql
SELECT COUNT(*) FROM loyalty_account;
SELECT COUNT(*) FROM loyalty_transaction;
SELECT COUNT(*) FROM voucher;
SELECT COUNT(*) FROM voucher_redemption;
SELECT COUNT(*) FROM review;
SELECT COUNT(*) FROM referral;
```

## Script rollback (khi thực sự cần)

```sql
-- 1. Cột snapshot trên invoice
DROP INDEX idx_invoice_loyalty_customer ON invoice;
ALTER TABLE invoice DROP COLUMN loyalty_tier;
ALTER TABLE invoice DROP COLUMN redeem_restored;
ALTER TABLE invoice DROP COLUMN points_reversed;
ALTER TABLE invoice DROP COLUMN points_earned;
ALTER TABLE invoice DROP COLUMN points_discount;
ALTER TABLE invoice DROP COLUMN points_redeemed;
ALTER TABLE invoice DROP COLUMN voucher_discount;
ALTER TABLE invoice DROP COLUMN voucher_code;
ALTER TABLE invoice DROP COLUMN loyalty_customer_id;

-- 2. Referral / review / voucher
DROP TABLE IF EXISTS referral;
DROP TABLE IF EXISTS review;
DROP TABLE IF EXISTS voucher_redemption;
DROP TABLE IF EXISTS voucher;

-- 3. Loyalty
DROP TABLE IF EXISTS loyalty_benefit_usage;
DROP TABLE IF EXISTS tier_history;
DROP TABLE IF EXISTS qr_token;
DROP TABLE IF EXISTS loyalty_transaction;
DROP TABLE IF EXISTS loyalty_account;
DROP TABLE IF EXISTS loyalty_program_config;
```

Sau khi chạy, xoá dòng tương ứng trong `flyway_schema_history` (version `5`) nếu muốn
Flyway chạy lại V5, hoặc giữ nguyên và đánh dấu baseline.

## Lưu ý dữ liệu

- `loyalty_transaction` là ledger append-only; backup trước khi drop nếu cần đối soát.
- `voucher_redemption` tham chiếu `invoice`; drop bảng redemption trước voucher.
- `review.booking_id` unique — drop an toàn, không ảnh hưởng `booking`.
- Không drop `invoice`/`payment`/`refund` của Sprint 3.
