# Flyway V4 (Sprint 3) — Billing, tax, cash & TSE

> **PostgreSQL 16:** migration chạy trên PostgreSQL. Lệnh MySQL trong tài liệu này chỉ
> còn giá trị lịch sử; dùng `pg_dump`/`psql` và cú pháp `DROP INDEX <name>;` thay cho
> `DROP INDEX ... ON`.

## Trạng thái

- Migration: `src/main/resources/db/migration/V4__sprint3_billing_tax_tse.sql`
- Bảng mới:
  - `tax_config` — cấu hình thuế theo thời gian (§19 / 19%), snapshot vào hoá đơn
  - `deposit_policy` — bật/tắt + % cọc (D4)
  - `invoice_sequence` — bộ đếm số hoá đơn theo `(branch_id, year, prefix)`, row lock
  - `invoice` — hoá đơn + Storno (số âm) + snapshot người bán/thuế/TSE
  - `invoice_line` — dòng dịch vụ/tip/discount, snapshot thuế + commission
  - `payment` — thanh toán (split), gắn `cash_session`
  - `refund` — hoàn tiền theo payment
  - `tip_allocation` — chia tip 80/20 (D15), VAT 0%
  - `tip_payout` — chi trả tip theo kỳ
  - `cash_session` — ca quỹ
  - `cash_movement` — bút toán quỹ (payment/deposit/refund/nộp/rút)
  - `z_report` — Z-report bất biến khi đóng ca
  - `deposit` — cọc booking
  - `tse_transaction` — giao dịch TSE, append-only + retry
- Cột mới trên `services`: `tax_rate`, `tax_code`, `revenue_account`, `cost_center`.
- Index chính: `uk_invoice_sequence`, `uk_invoice_number`, `uk_z_report_number`,
  `uk_tse_tx_id`, `idx_invoice_branch_date`, `idx_invoice_booking`, `idx_payment_invoice`,
  `idx_payment_paid_at`, `idx_tip_allocation_staff_status`,
  `idx_cash_session_branch_status`, `idx_cash_movement_session`, `idx_deposit_booking`,
  `idx_tse_status_retry`, `idx_tse_invoice`, `idx_tse_created`.

> V4 là migration **expand**: chỉ thêm bảng/cột/index. Code Sprint 2 vẫn đọc/ghi được
> các bảng cũ trong thời gian deploy. Không có backfill dữ liệu nghiệp vụ.

## Migrate

```bash
# MySQL đang chạy (docker compose up mysql)
./mvnw -B flyway:migrate \
  -Dflyway.url="jdbc:mysql://localhost:3306/ttnails?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC" \
  -Dflyway.user=root \
  -Dflyway.password=root
```

Hoặc `docker compose up --build`: Flyway tự chạy V1 → V4 trước khi Hibernate khởi động
(`ddl-auto=none`).

## Kiểm tra sau migrate

```sql
SELECT version, description, success, installed_on
FROM flyway_schema_history ORDER BY installed_rank;

SHOW TABLES LIKE 'invoice';
SHOW TABLES LIKE 'payment';
SHOW TABLES LIKE 'cash_session';
SHOW TABLES LIKE 'tse_transaction';

SELECT COUNT(*) FROM tax_config WHERE active = TRUE;        -- phải >= 1 sau lần start đầu
SELECT * FROM deposit_policy;
SELECT * FROM invoice_sequence ORDER BY branch_id, sequence_year, prefix;
```

Kiểm tra bằng API (sau khi app start):

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"emailOrPhone":"admin@gmail.com","password":"<ADMIN_PASSWORD>"}' \
  | jq -r .data.token)

curl -s http://localhost:8080/tax-config -H "Authorization: Bearer $TOKEN" | jq
curl -s http://localhost:8080/deposits/policy -H "Authorization: Bearer $TOKEN" | jq
curl -s http://localhost:8080/tse/status -H "Authorization: Bearer $TOKEN" | jq
```

## Seed

`ApplicationInitConfig` seed idempotent khi bảng trống:

- `tax_config`: §19 `SMALL_BUSINESS` / 0% (theo `app.billing.tax-*`).
- `deposit_policy`: disabled, 20% (theo `app.billing.deposit-*`).

Đổi mức thuế sau này **qua API/DB**, không sửa migration:

```bash
curl -X PUT http://localhost:8080/tax-config \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"taxMode":"STANDARD_19"}'
```

## Backfill dữ liệu cũ

Không bắt buộc. Booking cũ không có hoá đơn sẽ không xuất hiện trong báo cáo VAT
(theo `invoice.issued_at`). Nếu cần nhập doanh thu lịch sử, tạo hoá đơn qua
`POST /invoices/checkout` trên dữ liệu đã đối soát — **không** INSERT tay vào `invoice`
vì sẽ lệch bộ đếm `invoice_sequence`.

Nếu DB đã có giao dịch trước khi bật TSE, các giao dịch đó không có `tse_transaction`;
điều này được ghi nhận trong `docs/tse/tse-design.md` (không ký hồi tố).

## Rollback V4

> Chỉ dùng khi rollback khẩn cấp trên môi trường **chưa có dữ liệu giao dịch**.
> Production: restore backup (`mysqldump`) hoặc expand/contract — **không drop bảng**
> đang có dữ liệu kế toán/TSE (nghĩa vụ lưu trữ GoBD/KassenSichV).

```sql
-- Con trước, cha sau (FK: refund → payment → invoice; cash_movement → cash_session)
DROP TABLE IF EXISTS refund;
DROP TABLE IF EXISTS tip_payout;
DROP TABLE IF EXISTS tip_allocation;
DROP TABLE IF EXISTS cash_movement;
DROP TABLE IF EXISTS z_report;
DROP TABLE IF EXISTS payment;
DROP TABLE IF EXISTS invoice_line;
DROP TABLE IF EXISTS invoice;
DROP TABLE IF EXISTS cash_session;
DROP TABLE IF EXISTS deposit;
DROP TABLE IF EXISTS tse_transaction;
DROP TABLE IF EXISTS invoice_sequence;
DROP TABLE IF EXISTS deposit_policy;
DROP TABLE IF EXISTS tax_config;

ALTER TABLE services DROP COLUMN cost_center;
ALTER TABLE services DROP COLUMN revenue_account;
ALTER TABLE services DROP COLUMN tax_code;
ALTER TABLE services DROP COLUMN tax_rate;

DELETE FROM flyway_schema_history WHERE version = '4';
```

Sau rollback phải chạy lại code Sprint 2 (không còn entity/endpoint billing/TSE giao dịch).

## Lưu ý

- Không sửa file migration đã chạy (checksum fail). Mọi thay đổi schema phải là `V5+`.
- `invoice` và `tse_transaction` là **append-only** về mặt nghiệp vụ: không xoá hoá đơn
  hay giao dịch đã ký; huỷ bằng Storno.
- `z_report` bất biến — đóng ca xong không sửa số liệu; sai sót xử lý bằng bút toán mới.
- `invoice_number` unique toàn cục; `invoice_sequence` unique theo `(branch, year, prefix)`.
- Tiền dùng `DECIMAL(10,2)`, UUID `CHAR(36)`; thời gian lưu giờ địa phương branch
  (Europe/Berlin) tới Sprint 5.
