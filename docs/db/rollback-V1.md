# Flyway baseline V1 — migrate & rollback

## Trạng thái

- Migration: `src/main/resources/db/migration/V1__init.sql`
- Bảng: `app_user` (tên cũ `user` là từ khoá PostgreSQL), `user_roles`, `services`,
  `booking`, `invalid_token`
- `spring.jpa.hibernate.ddl-auto=none` (staging/prod). Schema do Flyway quản lý.
- `spring.flyway.baseline-on-migrate=false` (mặc định): schema PostgreSQL/Supabase phải
  trống ở lần deploy đầu. Không bật baseline cho DB mới.

## Migrate DB trống (local/staging)

```bash
# 1) Chạy PostgreSQL 16 (hoặc docker compose up postgres)
# 2) Trỏ SPRING_DATASOURCE_* tới DB đích rồi:
./mvnw -B flyway:migrate \
  -Dflyway.url="jdbc:postgresql://localhost:5432/ttnails" \
  -Dflyway.user=postgres \
  -Dflyway.password=postgres
```

Hoặc đơn giản chạy app: Flyway tự migrate trước khi Hibernate khởi động.

## Kiểm tra

```sql
SELECT version, description, success, installed_on FROM flyway_schema_history;
-- psql: \dt
```

## Baseline cho DB đang có dữ liệu (dev cũ)

> Chỉ áp dụng khi nâng cấp một DB **đã có schema**. Với Supabase mới, bỏ qua mục này.

1. Backup: `pg_dump -U postgres -d ttnails -Fc > backup.dump`.
2. Khởi động app một lần với `SPRING_FLYWAY_ENABLED=true` và
   `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true` (đánh dấu baseline, không chạy lại DDL).
3. Tắt baseline sau khi đã có `flyway_schema_history`.
4. Chạy `SPRING_JPA_HIBERNATE_DDL_AUTO=validate` **một lần** để xác nhận schema khớp entity.

## Rollback V1

> Chỉ dùng khi rollback khẩn cấp trên môi trường **chưa có dữ liệu giao dịch**.
> Production có dữ liệu thật: restore từ backup, không drop bảng.

```sql
-- Thứ tự đúng vì có FK
DROP TABLE IF EXISTS booking;
DROP TABLE IF EXISTS user_roles;
DROP TABLE IF EXISTS invalid_token;
DROP TABLE IF EXISTS services;
DROP TABLE IF EXISTS app_user;
DELETE FROM flyway_schema_history WHERE version = '1';
```

## Lưu ý cho V2+

- Không sửa file migration đã chạy (checksum sẽ fail). Tạo file mới.
- Mọi thay đổi phá vỡ tương thích: 2 bước (expand → migrate data → contract).
- `services.price` dùng `DOUBLE PRECISION` ở baseline; S3 chuyển tiền sang `DECIMAL(10,2)`.
- Mọi migration phải chạy được trên PostgreSQL 16 (và H2 `MODE=PostgreSQL` trong test).
