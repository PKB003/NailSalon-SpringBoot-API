# NailSalon Booking API (Spring Boot)

Backend cho tiệm nail tại Đức: đặt lịch, quản trị khách hàng, dịch vụ, thống kê.
Định hướng sắp tới: POS + hoá đơn §14 UStG, DATEV, TSE fiskaly (xem [Plan.md](Plan.md)).

## Stack

Java 17 · Spring Boot 3.2 · Spring Security (JWT) · Spring Data JPA · PostgreSQL 16
(Supabase) · Flyway · springdoc OpenAPI · Testcontainers · JaCoCo · Docker multi-stage.

## Chạy nhanh với Docker

```bash
cp .env.example .env          # điền POSTGRES_PASSWORD + JWT_SECRET_KEY + ADMIN_PASSWORD
docker compose up --build
```

- App: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health (Docker healthcheck dùng endpoint này)
- PostgreSQL 16 có healthcheck; app chỉ start khi PostgreSQL healthy.
- Flyway tự chạy `V1__init.sql` + `V2__sprint1_staff_availability.sql` +
  `V3__sprint2_booking_v2.sql` + `V4__sprint3_billing_tax_tse.sql` +
  `V5__sprint4_loyalty_voucher_review.sql` +
  `V6__sprint5_notification_reporting_branch.sql` +
  `V7__release_cancelled_slot_unique_key.sql` trước khi Hibernate
  khởi động (`ddl-auto=none`).
- Lần chạy đầu seed: admin, 6 dịch vụ mẫu, 1 chi nhánh `Europe/Berlin`, 3 thợ
  (Minh/Linh/Hoa) + kỹ năng + ca 09:00–18:00 Mon–Sat trong 14 ngày, `tax_config` (§19),
  `deposit_policy` (tắt, 20%) và `loyalty_program_config` (D18).

> **Đổi `POSTGRES_PASSWORD` sau lần chạy đầu?** PostgreSQL chỉ dùng biến này khi khởi tạo
> volume. Nếu đổi, phải `docker compose down -v` (xoá dữ liệu dev) rồi `up` lại, nếu không
> app sẽ báo `password authentication failed`.
>
> Không muốn tạo `.env`? Truyền biến inline, nhưng phải đủ **cả** `POSTGRES_PASSWORD`
> và `SPRING_DATASOURCE_PASSWORD` (nếu thiếu, Compose dùng mặc định `postgres` và sẽ
> recreate container với sai mật khẩu).

## Chạy local (không Docker)

```bash
# Yêu cầu: JDK 17+, PostgreSQL 16
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/ttnails"
export SPRING_DATASOURCE_USERNAME=postgres
export SPRING_DATASOURCE_PASSWORD=postgres
export JWT_SECRET_KEY="$(openssl rand -base64 64 | tr -d '\n')"
export ADMIN_PASSWORD="change-me"
./mvnw spring-boot:run
```

Trên Windows PowerShell dùng `$env:JWT_SECRET_KEY="..."` thay cho `export`.

## Deploy (Render + Vercel)

Backend deploy lên **Render** (Docker), frontend lên **Vercel**.

- Hướng dẫn đầy đủ: [`docs/deploy/render.md`](docs/deploy/render.md)
- Blueprint: [`render.yaml`](render.yaml) — web service Docker, health check `/actuator/health`
- Bắt buộc trên Render: `JWT_SECRET_KEY` (≥ 64 byte, fail-fast), `SPRING_DATASOURCE_*`
  (Supabase PostgreSQL, **Session pooler** + `sslmode=require`), `ADMIN_PASSWORD`,
  `APP_CORS_ALLOWED_ORIGINS`.
- CORS hỗ trợ wildcard preview Vercel:
  `APP_CORS_ALLOWED_ORIGINS=https://<domain>.vercel.app,https://*.vercel.app`
- Render tự inject `PORT`; `application.properties` đọc `${PORT:${SERVER_PORT:8080}}`.
- Không commit secret. Không dùng secret dev cho production.

## Test & coverage

```bash
./mvnw verify
```

- `AvailabilityEngineTest` — 42 unit test cho engine slot/buffer/ca/nghỉ phép/skill/timezone/cutoff.
- `AvailabilityApiTest` (10) + `StaffApiTest` (10) — API availability và CRUD thợ/ca/nghỉ phép.
- `BookingFlowTest` (7) — đặt 2 dịch vụ liên tiếp 60'+45' với 1 thợ, snapshot giá, chặn trùng giờ.
- `RbacMatrixTest` (7) — ma trận phân quyền S1 (thợ chỉ thấy lịch mình, lễ tân/quản lý).
- `ApiContractSmokeTest` / `ErrorContractTest` — contract cũ + envelope lỗi + `/v3/api-docs`.
- `AuthTokenRevocationTest` (3) — token đã logout / token hỏng / thiếu token → `401` +
  envelope `AUTHENTICATION_REQUIRED` (không còn 500 do `AuthenticationServiceException`).
- `FlywayMigrationTest` — chạy migration V1→V7 trên DB trống (H2 MODE=PostgreSQL).
- `BookingConcurrencyTest` — Testcontainers PostgreSQL, 20 thread: cùng thợ + cùng slot →
  đúng **1** thành công, còn lại `409 SLOT_TAKEN`; không có Docker → tự skip.
- **Sprint 2:**
  - `Sprint2BookingPolicyTest` (10) — state machine/history, cancel free/late (WARN),
    reschedule cutoff + version, no-show override/idempotent, chặn no-show + admin override.
  - `GuestLookupTest` (6) — OTP 2 bước, sai code/SĐT không lộ dữ liệu, rate limit 429,
    giới hạn số lần nhập, OTP dùng 1 lần.
  - `IdempotencyTest` (3) — replay cùng key, cùng key khác payload → 409, không key → 2 booking.
  - `WaitlistTest` (3) — chống spam trùng, huỷ booking → NOTIFIED + notify, public/staff auth.
  - `Sprint2AdminApiTest` (3) — audit log + RBAC, phân trang/filter/sort booking & customer.
- **Sprint 3:**
  - `TseStatusTest` (6) — TSE mặc định tắt/no-op, `GET /tse/status` RBAC + không lộ secret,
    mask id, `hasCredentials=false`.
  - `FiskalyTseClientTest` (4) — fake HTTP server: auth + cache token, PUT/PATCH đúng path,
    parse signature/QR, retry 5xx cùng `tx_id`, 409 → GET, auth fail không retry.
  - `Sprint3BillingTest` (14) — checkout/split/idempotency, tip 80/20, refund, Storno,
    Z-report, VAT/commission, DATEV, DSFinV-K, PDF §14, deposit, tax engine,
    chuyển §19 ↔ 19%, cấp số hoá đơn 20 thread.
  - `FlywayMigrationTest` — chạy V1→V4 trên DB trống (H2 MODE=PostgreSQL).
- **Sprint 4:**
  - `Sprint4LoyaltyTest` (12) — welcome idempotent + `balance = SUM(ledger)`, earn trên
    net service, QR scan 2 lần chỉ cộng 1 lần, redeem vượt cap → 400, refund hoàn điểm
    theo tỷ lệ, tier rolling 12 tháng + `tier_history`, benefit đổi lịch muộn giới hạn/tháng,
    voucher % + redemption, voucher hết hạn → 409, review chỉ booking `COMPLETED` +
    1 review/booking + moderation, referral self → 400 + thưởng 2 phía, expiry FIFO.
- **Sprint 5:**
  - `Sprint5NotificationReportingTest` (18) — outbox ghi cùng transaction booking,
    idempotent theo `reference_key`, gửi thành công → `SENT`, retry backoff → `RETRY` → `DEAD`,
    resend reset trạng thái; template fallback locale; reminder 24h/2h chỉ enqueue 1 lần;
    **thiếu template không làm hỏng booking (regression cô lập transaction)**; revenue theo
    ngày/thợ/dịch vụ + filter chi nhánh; occupancy, no-show, retention; CSV UTF-8 BOM + dấu `;`;
    dashboard filter + widget thuế; API chi nhánh public + timezone riêng; danh sách outbox + resend.
  - `NotificationSenderTest` (2) — `SmtpEmailSender` gửi tới SMTP server loopback;
    `TwilioSmsSender` POST đúng form + Basic auth qua mock HTTP.
  - `FlywayMigrationTest` — chạy V1→V7 trên DB trống (H2 MODE=PostgreSQL), gồm regression
    slot của booking đã huỷ được giải phóng.
- JaCoCo gate: instruction coverage ≥ 25% (S1 thực tế ~73%, line ~77%, branch ~52%).
  Mục tiêu dài hạn theo Plan §7.3: line ≥ 70%, branch ≥ 60%.

## Cấu hình

Mọi cấu hình nhạy cảm đọc từ biến môi trường (xem [.env.example](.env.example)):

| Biến | Bắt buộc | Ghi chú |
|---|---|---|
| `SPRING_DATASOURCE_*` | ✅ | URL/user/password PostgreSQL (Supabase dùng Session pooler + `sslmode=require`) |
| `JWT_SECRET_KEY` | ✅ | ≥ 64 **byte** (HS512); app fail-fast nếu thiếu/ngắn. Production bắt buộc giá trị mới |
| `ADMIN_PASSWORD` | production | Bỏ trống → sinh ngẫu nhiên, in 1 lần trong log |
| `APP_CORS_ALLOWED_ORIGINS` | | Mặc định localhost:3000/5173 + 127.0.0.1; hỗ trợ wildcard `https://*.vercel.app` |
| `PORT` | Render | Render tự inject; local/docker-compose dùng `SERVER_PORT` |
| `SPRING_JPA_HIBERNATE_DDL_AUTO` | | Mặc định `none`; có thể bật `validate` sau deploy đầu |
| `FREE_CANCEL_HOURS` | | Mặc định `24` — cutoff huỷ/đổi lịch miễn phí (D4) |
| `LATE_CANCEL_ACTION` | | `WARN` (mặc định) \| `FEE` \| `BLOCK` — huỷ trong 24h |
| `LATE_CANCEL_FEE_PERCENT` | | Mặc định `0` — chỉ dùng khi action `FEE` và DB chưa có policy |
| `CHECK_IN_WINDOW_HOURS` | | Mặc định `24` — cửa sổ được check-in trước giờ hẹn |
| `NO_SHOW_MAX_COUNT` | | Mặc định `3` — vượt ngưỡng thì chặn đặt lịch mới |
| `NO_SHOW_WINDOW_DAYS` | | Mặc định `180` — cửa sổ đếm no-show |
| `NO_SHOW_ENFORCEMENT` | | `BLOCK` (mặc định) \| `WARN` |
| `IDEMPOTENCY_TTL_HOURS` | | Mặc định `24` — thời gian giữ `Idempotency-Key` |
| `GUEST_LOOKUP_OTP_TTL_MINUTES` | | Mặc định `10` |
| `GUEST_LOOKUP_MAX_ATTEMPTS` | | Mặc định `5` lần nhập OTP |
| `GUEST_LOOKUP_MAX_REQUESTS` | | Mặc định `5` request / `GUEST_LOOKUP_RATE_WINDOW_MINUTES` (15') |
| `GUEST_LOOKUP_EXPOSE_OTP` | dev/test | `true` để trả OTP trong response; **production phải `false`** |
| `FISKALY_ENABLED` | S3 | Mặc định `false`; chỉ bật sau khi S3-T10 xong |
| `FISKALY_ENVIRONMENT` | | `SANDBOX` (mặc định) \| `PRODUCTION` |
| `FISKALY_BASE_URL` / `FISKALY_TSS_ID` / `FISKALY_CLIENT_ID` | S3 | Sandbox/production; xem [docs/tse/fiskaly-setup.md](docs/tse/fiskaly-setup.md) |
| `FISKALY_API_KEY` / `FISKALY_API_SECRET` | S3 | Secret manager — **không commit** |
| `FISKALY_TIMEOUT_MS` / `FISKALY_RETRY_*` | | Timeout 3000ms, retry 3 lần, backoff 500ms |
| `BILLING_SELLER_NAME` / `_ADDRESS` / `_TAX_NUMBER` / `_VAT_ID` | S3 | Thông tin người bán trên hoá đơn (§14 UStG) |
| `BILLING_INVOICE_PREFIX` | | Mặc định `RE` — số hoá đơn `RE-YYYY-NNNNNN` |
| `BILLING_TAX_MODE` / `_TAX_RATE` | | `SMALL_BUSINESS` (§19, 0%) hoặc `STANDARD_19`; DB `tax_config` là nguồn sau seed |
| `BILLING_TIP_STAFF_SHARE` | | Mặc định `0.80` — phần tip của thợ (D15) |
| `BILLING_DEPOSIT_ENABLED` / `_PERCENT` | | Mặc định `false` / `20.00` (D4) |
| `DATEV_*` | S3 | Số tài khoản/đơn vị tư vấn; xuất DATEV đang là **DRAFT** |

`src/main/resources/application.properties` chỉ chứa **giá trị dev mặc định**;
secret thật override bằng env. Không commit `.env`.

## API contract

- [`openapi.yaml`](openapi.yaml) — contract v1 đóng băng (OpenAPI 3.1), dùng để generate TS client.
- [`API-ENDPOINTS.md`](API-ENDPOINTS.md) — hướng dẫn frontend + ví dụ JSON.
- `/v3/api-docs` — spec sinh tự động từ code (nguồn sự thật khi có thay đổi).

## Tài liệu vận hành

- [Biên bản chốt D1–D18 (2026-11-14)](docs/decisions/2026-11-14-decision-record.md)
- [Flyway migrate & rollback V1](docs/db/rollback-V1.md)
- [Flyway migrate & rollback V2 (Sprint 1)](docs/db/rollback-V2.md)
- [Flyway migrate & rollback V3 (Sprint 2)](docs/db/rollback-V3.md)
- [Flyway migrate & rollback V4 (Sprint 3)](docs/db/rollback-V4.md)
- [Flyway migrate & rollback V5 (Sprint 4)](docs/db/rollback-V5.md)
- [Flyway migrate & rollback V6 (Sprint 5)](docs/db/rollback-V6.md)
- [Flyway migrate & rollback V7 (giải phóng slot đã huỷ)](docs/db/rollback-V7.md)
- [Ghi chú Sprint 2 cho frontend (S2-10)](docs/sprint2-frontend-notes.md)
- [fiskaly SIGN DE — sandbox & tích hợp](docs/tse/fiskaly-setup.md)
- [Thiết kế TSE — fiskaly SIGN DE (S3)](docs/tse/tse-design.md)
- [Sprint 3 — trạng thái & thứ tự triển khai](docs/sprint3/README.md)
- [Sprint 4 — loyalty, QR, voucher, review, referral](docs/sprint4/README.md)
- [Sprint 5 — notification outbox, reporting, multi-branch](docs/sprint5/README.md)
- [k6 load test (S5-06)](perf/k6/README.md)
- [Plan.md](Plan.md) — phân tích, kiến trúc, roadmap, test strategy, runbook thuế/TSE.

## Sprint 1 — Staff & Availability Engine

Đã hoàn thành backend (2026-11-17):

- Schema V2: `branch`, `staff`, `staff_skill`, `staff_shift`, `time_off`, `booking_item`,
  cột thợ/khung giờ/snapshot giá trên `booking`; unique index `uk_booking_active_staff_start`
  (V7: chỉ áp cho booking còn chặn slot).
- `GET /availability?date=&serviceIds=&staffId=` (public, engine v2, p95 < 300ms với seed).
- CRUD thợ/kỹ năng/ca/nghỉ phép: `/staff/**` (RBAC mới `NAIL_TECH/RECEPTIONIST/MANAGER`).
- `POST /bookings` nhận `serviceIds` (tối đa 3) + `staffId`; booking lưu
  `staff_id/start_at/end_at/buffer_end_at`, `price_snapshot`, `currency` và `booking_item`.
- Chống double-booking: khóa staff row (id ASC) + locking read trong transaction
  `READ_COMMITTED`; 20 thread → 1 thành công / 19 `SLOT_TAKEN`.

Chi tiết endpoint + ví dụ JSON: [API-ENDPOINTS.md](API-ENDPOINTS.md).
Rollback migration: [docs/db/rollback-V2.md](docs/db/rollback-V2.md).

## Sprint 2 — Booking v2: policy, waitlist, no-show, audit

Đã hoàn thành backend (2026-11-19):

- Schema V3: `booking_status_history`, `booking_version`, `cancellation_policy`,
  `cancellation_record`, `waitlist`, `audit_log`, `idempotency_key`,
  `guest_lookup_challenge`; `booking.confirmation_code` (unique).
- **S2-01** state machine production + history bất biến. Booking mới ở `bestätigt`
  (trước S1 là `in Bearbeitung` → **breaking change** cho frontend S2-10);
  terminal = `abgeschlossen` / `storniert` / `nicht erschienen` / `abgelaufen`.
- **S2-02** `PATCH /bookings/:id/reschedule`: cutoff 24h cho khách, staff override kèm
  `reason`, mỗi lần đổi lưu `booking_version` + tăng `versionNo`.
- **S2-03** huỷ theo policy service/branch: `WARN` (mặc định, vẫn huỷ + ghi late),
  `FEE`, `BLOCK`; trả `cancellation { late, feeAmount, refundAmount, ... }`.
- **S2-04** waitlist công khai + chống spam bằng unique `active_key`; khi slot được
  giải phóng, entry ACTIVE đúng service/ngày được đánh dấu `NOTIFIED` + gửi thông báo.
- **S2-05** `PATCH /bookings/:id/no-show`; đếm no-show theo SĐT/user trong 180 ngày,
  vượt 3 lần → `409 NO_SHOW_BLOCKED`; staff override bằng `overrideNoShow` + audit.
- **S2-06** audit log append-only (ai làm gì, before/after JSON, traceId) + `GET /audit`
  chỉ ADMIN; `@Audited` AOP cho endpoint mới.
- **S2-07** `Idempotency-Key` cho `POST /bookings`: retry cùng key trả nguyên booking cũ,
  cùng key khác payload → `409 IDEMPOTENCY_KEY_REUSED`.
- **S2-08** `POST /bookings/lookup` → `POST /bookings/lookup/verify`: confirmation code +
  SĐT + OTP (SHA-256 salted, dùng 1 lần, rate limit, không lộ dữ liệu người khác).
- **S2-09** `GET /bookings` và `GET /customers`: không `page` → array cũ; có `page` →
  `PageResponse`; filter `status/staffId/serviceId/from/to/q`, sort whitelist.

Chi tiết endpoint + ví dụ JSON: [API-ENDPOINTS.md](API-ENDPOINTS.md).
Rollback migration: [docs/db/rollback-V3.md](docs/db/rollback-V3.md).

## Sprint 3 — POS, Payment, Invoice & Tax

Backend hoàn thiện **2026-11-29** (TSE thật chờ key fiskaly):

- **Schema V4:** `tax_config`, `deposit_policy`, `invoice_sequence`, `invoice`,
  `invoice_line`, `payment`, `refund`, `tip_allocation`, `tip_payout`, `cash_session`,
  `cash_movement`, `z_report`, `deposit`, `tse_transaction`; cột thuế trên `services`.
- **S3-01/02** `POST /invoices/checkout` — hoá đơn từ booking thực tế, discount, tip,
  split payment (`CASH`/`CARD`/`BANK_TRANSFER`), idempotent qua `Idempotency-Key`;
  tổng payment phải khớp `amountDue`.
- **S3-04** tax engine §19 / VAT 19% + snapshot; đổi qua `PUT /tax-config`
  (`SMALL_BUSINESS` ↔ `STANDARD_19`) không ảnh hưởng hoá đơn cũ.
- **S3-05** số hoá đơn `RE-YYYY-NNNNNN` bằng row lock (20 thread không trùng),
  PDF §14 UStG (`GET /invoices/{id}/pdf`), Storno tạo chứng từ âm + hoàn payment.
- **S3-06** tip 80/20, không VAT/không loyalty, payout + báo cáo commission.
- **S3-07** ca quỹ + Kassenbuch + Z-report bất biến khi đóng ca.
- **S3-08** báo cáo VAT tháng, commission; xuất DATEV CSV CP1252 (**DRAFT**).
- **S3-09/TSE** `FiskalyTseClient` REST thật (auth cache, retry cùng `tx_id`,
  409 → GET, PATCH qua JDK HttpClient), `TseSigningService` lưu `PENDING/FAILED`,
  API `GET /tse/status`, `GET /tse/transactions`, `POST /tse/transactions/{txId}/retry`.
  Mặc định `FISKALY_ENABLED=false` → giao dịch `SKIPPED`, checkout không phụ thuộc TSE.
- **S3-11** DSFinV-K ZIP (**DRAFT**, chờ version/format Steuerberater).
- **S3-03** cọc booking qua `PaymentGateway` + `ManualPaymentGateway` (Stripe sau).

Chi tiết endpoint + ví dụ JSON: [API-ENDPOINTS.md](API-ENDPOINTS.md).
Rollback migration: [docs/db/rollback-V4.md](docs/db/rollback-V4.md).
Thiết kế + runbook TSE: [docs/tse/tse-design.md](docs/tse/tse-design.md).
Trạng thái task Sprint 3: [docs/sprint3/README.md](docs/sprint3/README.md).

## Sprint 4 — Loyalty, QR, Voucher, Review & Referral

Backend hoàn thiện **2026-12-01**:

- **Schema V5:** `loyalty_program_config`, `loyalty_account`, `loyalty_transaction`,
  `qr_token`, `tier_history`, `loyalty_benefit_usage`, `voucher`, `voucher_redemption`,
  `review`, `referral`; cột snapshot loyalty trên `invoice`.
- **S4-01** ví điểm + ledger **append-only**; `reference_key` unique là chốt idempotency;
  `balance = SUM(ledger)`; welcome 20 điểm khi mở ví.
- **S4-02** QR tích điểm: token Base64Url 32 byte, DB lưu **SHA-256**, TTL 5 phút,
  dùng 1 lần; scan idempotent theo `bookingId` (`alreadyApplied=true` khi lặp).
- **S4-03** redeem điểm khi checkout: voucher → điểm → cọc; cap theo hạng
  (Silver 10% / Gold 15% / Platinum 20%); refund/Storno hoàn điểm theo tỷ lệ.
- **S4-04** tier engine rolling 12 tháng: Silver 0–299, Gold 300–799, Platinum ≥ 800
  (hệ số 1,0/1,25/1,5); lên hạng ngay, xuống hạng sau soft-landing 1 tháng.
- **S4-05** quyền lợi hạng: sinh nhật, ưu tiên đặt lịch, đổi lịch muộn miễn phí
  (Gold 1/tháng, Platinum 2/tháng), free add-on (Platinum 1/quý).
- **S4-06** voucher CRUD/validate/usage limit/expiry/stacking; 1 voucher/checkout,
  row lock khi prepare, hết hạn giữa checkout → `409 VOUCHER_EXPIRED`.
- **S4-07** review chỉ booking `COMPLETED`, 1 review/booking, moderation
  `PENDING → APPROVED | REJECTED`; chỉ `APPROVED` hiển thị công khai.
- **S4-08** referral `REF-XXXXXX`, chống self-referral, thưởng 50 điểm mỗi phía sau
  dịch vụ đầu tiên; happy hour x2 Thứ Ba/Thứ Tư.
- **S4-09** frontend loyalty UI + UAT — ngoài repo backend.

Cấu hình loyalty versioned qua `GET/PUT /loyalty/config` (không cần deploy). Điểm hết hạn
sau 12 tháng theo FIFO (job 03:20 hằng ngày + `POST /loyalty/admin/expire`).

Chi tiết endpoint + ví dụ JSON: [API-ENDPOINTS.md](API-ENDPOINTS.md).
Rollback migration: [docs/db/rollback-V5.md](docs/db/rollback-V5.md).
Trạng thái task Sprint 4: [docs/sprint4/README.md](docs/sprint4/README.md).

## Sprint 5 — Notification, Reporting & Multi-branch readiness

Backend hoàn thiện **2026-12-01**:

- **Schema V6:** `notification_template`, `notification_outbox`; thêm `booking.branch_id`
  (nullable) + FK/index + backfill từ `staff.branch_id`.
- **S5-01** outbox ghi **cùng transaction** nghiệp vụ; `reference_key` unique là chốt
  idempotency; worker gửi async, retry **1/2/4/8/16 phút** (cap 60), hết `maxAttempts`
  (mặc định 5) → `DEAD`; admin xem danh sách + resend.
- **S5-02** adapter email/SMS chọn bằng env: mặc định `LOG` (không gọi dịch vụ ngoài),
  bật `NOTIFICATION_EMAIL_PROVIDER=SMTP` / `NOTIFICATION_SMS_PROVIDER=TWILIO` là gửi thật;
  reminder **24h/2h** quét cửa sổ ±60'/±30', dedup theo reference key; test dùng thời điểm
  tường minh. Lỗi gửi chỉ retry/`DEAD`, không ảnh hưởng transaction nghiệp vụ.
- **S5-03** reporting đọc snapshot hoá đơn/booking: doanh thu theo ngày/thợ/dịch vụ
  (net/VAT/gross/tip/discount/commission), occupancy, no-show, retention; export CSV
  UTF-8 BOM + dấu `;` mở trực tiếp bằng Excel Đức.
- **S5-04** `GET /stats/dashboard` giữ field cũ, thêm filter `from`/`to`/`branchId`,
  doanh thu kỳ, occupancy/no-show/retention và widget thuế (`tax`).
- **S5-05** `branch_id` xuyên suốt booking/availability/reporting; API chi nhánh public
  (`GET /branches`) + ADMIN (`POST/PUT`); availability nhận `branchId`, tính theo timezone
  của chi nhánh; booking legacy `branch_id NULL` fallback qua `staff.branch_id`.
- **S5-06** script k6 cho availability 100 RPS và checkout 30 RPS trong `perf/k6/`.
- **S5-07** UAT cuối + pentest nhẹ + go-live checklist — một phần ngoài repo backend.

Contract cũ vẫn chạy: `POST /bookings`, `BookingResponse`, envelope HTTP 200 + `$.code`,
`/reports/vat|commission`, `/stats/dashboard` (field cũ giữ nguyên).

Chi tiết endpoint + ví dụ JSON: [API-ENDPOINTS.md](API-ENDPOINTS.md).
Rollback migration: [docs/db/rollback-V6.md](docs/db/rollback-V6.md).
Trạng thái task Sprint 5: [docs/sprint5/README.md](docs/sprint5/README.md).
Bàn giao frontend Sprint 5: [docs/sprint5/handover-frontend.md](docs/sprint5/handover-frontend.md).

## CI

`.github/workflows/ci.yml`: JDK 17 → `./mvnw verify` (test + coverage gate) →
upload báo cáo → dependency review trên PR → build & push image GHCR khi push `main`.
