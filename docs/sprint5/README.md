# Sprint 5 — Notification outbox, Reporting, Dashboard filter, Multi-branch readiness

> Bắt đầu **2026-12-01**, backend hoàn thiện **2026-12-01**. Nhánh `master`.
> Mục tiêu theo Plan.md §5.5 và S5-01 → S5-07: không mất thông báo khi service down,
> báo cáo vận hành/thuế, dashboard lọc kỳ + chi nhánh, và schema sẵn sàng multi-branch.

## Trạng thái tổng quan

| Task | Nội dung | Trạng thái |
|---|---|---|
| S5-01 | Outbox + worker + template versioned + retry exponential | Đã xong |
| S5-02 | Email/SMS adapter + reminder 24h/2h (test clock) | Đã xong (`LOG` mặc định; bật `SMTP`/`TWILIO` bằng env) |
| S5-03 | Reporting: doanh thu ngày/thợ/dịch vụ, occupancy, no-show, retention, VAT + CSV | Đã xong |
| S5-04 | Dashboard filter ngày/chi nhánh + widget thuế | Đã xong backend (frontend ngoài repo) |
| S5-05 | Multi-branch: `branch_id` xuyên suốt + timezone + API chi nhánh | Đã xong |
| S5-06 | k6: availability 100 RPS, checkout 30 RPS | Script trong `perf/k6/` (chạy trên staging) |
| S5-07 | UAT cuối + pentest nhẹ + go-live checklist | Một phần — UAT/pentest ngoài repo backend |

## Đã làm

### Schema — `V6__sprint5_notification_reporting_branch.sql`

Bảng mới:

- `notification_template` — template versioned theo `(code, locale, version)`, active flag.
- `notification_outbox` — outbox ghi cùng transaction nghiệp vụ; `reference_key` unique
  là chốt idempotency; `status`, `attempts`, `max_attempts`, `next_attempt_at`, `last_error`,
  `scheduled_at`, `sent_at`.

Cột mới:

- `booking.branch_id` (nullable) + FK `branch(id) ON DELETE SET NULL` + index
  `(branch_id, start_at)`; backfill từ `staff.branch_id` cho dữ liệu cũ.

Chi tiết migrate/rollback: [`docs/db/rollback-V6.md`](../db/rollback-V6.md).

### Fix — `V7__release_cancelled_slot_unique_key.sql`

- Bỏ `uk_booking_staff_start (staff_id, start_at)` vì unique này tính cả booking terminal,
  khiến slot của booking đã huỷ bị chiếm vĩnh viễn.
- Thay bằng unique chỉ trên booking còn chặn slot, dùng generated column
  `active_staff_id`/`active_start_at` (DB tự tính, không phụ thuộc code).
- Huỷ booking xong đặt lại đúng slot được ngay; nếu đua request, backend trả
  `409 SLOT_TAKEN` thay vì `DATA_INTEGRITY_VIOLATION`.
- Rollback: [`docs/db/rollback-V7.md`](../db/rollback-V7.md).

### Notification (S5-01/S5-02)

- `notification/entity/NotificationTemplate`, `NotificationOutbox`.
- `notification/service/NotificationTemplateService` — render `{{var}}`, fallback locale:
  locale chính xác → ngôn ngữ (`de-DE` → `de`) → mặc định `de` → bất kỳ bản active.
  Seed template `de` + `en` lần đầu (idempotent) qua `ApplicationInitConfig`.
- `notification/service/NotificationOutboxService` — enqueue idempotent theo `reference_key`;
  worker `processDue()` khóa row pessimistic, gửi batch nhỏ; retry **1, 2, 4, 8, 16 phút**
  (cap 60), hết `maxAttempts` (mặc định 5) → `DEAD`; `resend()` reset về `PENDING`.
- `notification/service/NotificationService` — facade sự kiện, **nuốt lỗi enqueue** để không
  phá transaction nghiệp vụ:
  - booking created / confirmed / cancelled / rescheduled
  - reminder 24h / 2h
  - points earned (sau checkout)
  - review request (khi booking completed hoặc sau checkout)
- **Cô lập transaction:** `NotificationOutboxService.enqueue()` và
  `NotificationTemplateService.render()` không đánh dấu `@Transactional`, nên exception
  thiếu template/lỗi render không đánh dấu rollback-only transaction booking/invoice.
  Regression test: `missingTemplateDoesNotBreakBookingCreation` (xoá toàn bộ template →
  `POST /bookings` vẫn trả `code=201`).
- `notification/service/NotificationReminderService` — quét cửa sổ ±60' quanh mốc 24h và
  ±30' quanh mốc 2h; dedup bằng reference key nên job lặp không gửi trùng. Nhận `now`
  tường minh để test dùng test clock.
- `notification/service/NotificationWorker` — `@Scheduled` gửi outbox + quét reminder;
  tắt trong test bằng `app.notification.worker-enabled=false` / `reminder-enabled=false`.
- Adapter mặc định: `LoggingEmailSender`, `LoggingSmsSender` (mask recipient, log delivery status),
  **không gọi dịch vụ ngoài**.
- Adapter thật (S5-02), chọn bằng env, không sửa code:
  - `NOTIFICATION_EMAIL_PROVIDER=SMTP` → `SmtpEmailSender` (cấu hình `NOTIFICATION_SMTP_*`).
  - `NOTIFICATION_SMS_PROVIDER=TWILIO` → `TwilioSmsSender` (cấu hình `NOTIFICATION_TWILIO_*`,
    dùng `RestClient` có sẵn, không thêm SDK).
  - Lỗi gửi được ném ra để outbox retry/backoff; không ảnh hưởng transaction nghiệp vụ.
- Thêm provider mới = thêm bean `NotificationSender` cùng channel, không sửa worker.

Reference key:

```
BOOKING:<id>:CREATED|CONFIRMED|CANCELLED|REVIEW|REMINDER24|REMINDER2:<CHANNEL>
BOOKING:<id>:RESCHEDULED:<yyyyMMddHHmm>:<CHANNEL>
INVOICE:<uuid>:POINTS:<CHANNEL>
```

### Reporting (S5-03)

`reporting/service/ReportingService` đọc từ **snapshot hoá đơn/booking**, không tính lại giá live:

- `revenue` — net/VAT/gross/tip/discount/commission, group theo `day | staff | service`.
- `occupancy` — phút có lịch / phút mở cửa × số thợ active của chi nhánh.
- `no-show` — tổng booking, completed/cancelled/no-show, late cancellation, tỷ lệ.
- `retention` — khách mới vs quay lại trong kỳ, repeat rate.

`reporting/service/ReportingCsvExporter` xuất CSV dấu `;` + UTF-8 BOM (mở trực tiếp bằng Excel Đức).

### Dashboard (S5-04)

`GET /stats/dashboard` giữ nguyên field cũ (`todayBookings`, `monthlyRevenue`,
`totalCustomers`, `topService`, `bookingsTrend`, `revenueTrend`) và thêm:

- filter `from`, `to`, `branchId` (query param tuỳ chọn).
- doanh thu kỳ: `netRevenue`, `vatTotal`, `grossRevenue`, `tipTotal`, `discountTotal`,
  `commissionTotal`, `invoiceCount`.
- vận hành: `periodBookings`, `completedBookings`, `cancelledBookings`, `noShowBookings`,
  `occupancyPercent`, `noShowRate`, `cancellationRate`, `retentionRate`, `repeatRate`.
- widget thuế `tax`: `taxMode`, `taxRate`, `net`, `vat`, `gross`, `invoiceCount`, `note`.

### Multi-branch (S5-05)

- `Booking.branch` + `NewBookingRequest.branchId`; `BookingService` set branch theo thợ,
  truyền `branchId` khi tính availability/đổi lịch.
- `AvailabilityService` nhận `branchId` (null = chi nhánh active đầu tiên, tương thích cũ);
  mọi tính toán "hôm nay" theo timezone của chi nhánh.
- Query báo cáo hỗ trợ booking legacy chưa có `branch_id`:
  `(b.branch.id = :branchId OR (b.branch IS NULL AND b.staff.branch.id = :branchId))`.
- API chi nhánh: `GET /branches`, `GET /branches/default`, `GET /branches/{id}` (public),
  `POST /branches`, `PUT /branches/{id}` (ADMIN). Validate IANA timezone + giờ mở/đóng.

### API mới

| Nhóm | Endpoint |
|---|---|
| Branches | `GET /branches`, `GET /branches/default`, `GET /branches/{id}`, `POST /branches`, `PUT /branches/{id}` |
| Reporting | `GET /reports/revenue`, `/reports/occupancy`, `/reports/no-show`, `/reports/retention`, `/reports/export` |
| Notifications | `GET /notifications`, `GET /notifications/{id}`, `POST /notifications/{id}/resend`, `POST /notifications/process` |

`/reports/vat`, `/reports/commission`, `/reports/datev`, `/reports/dsfinvk` của Sprint 3 giữ nguyên.
Contract cũ vẫn chạy: `POST /bookings`, `BookingResponse`, envelope HTTP 200 + `$.code`.

## Cấu hình

Toàn bộ `app.notification.*` đã map ra biến môi trường (xem `.env.example` và bảng đầy đủ
trong [`handover-frontend.md`](handover-frontend.md) mục 6):

| Nhóm | Biến chính | Mặc định |
|---|---|---|
| Worker | `NOTIFICATION_WORKER_ENABLED`, `NOTIFICATION_WORKER_DELAY_MS` | `true`, `30000` |
| Reminder | `NOTIFICATION_REMINDER_ENABLED`, `NOTIFICATION_REMINDER_DELAY_MS` | `true`, `300000` |
| Retry | `NOTIFICATION_BATCH_SIZE`, `NOTIFICATION_MAX_ATTEMPTS`, `NOTIFICATION_INITIAL_BACKOFF_MINUTES`, `NOTIFICATION_MAX_BACKOFF_MINUTES` | `20`, `5`, `1`, `60` |
| Nội dung | `NOTIFICATION_DEFAULT_LOCALE`, `NOTIFICATION_FROM_EMAIL`, `NOTIFICATION_FROM_SMS` | `de`, `no-reply@ttnails.de`, `TTNails` |
| Email | `NOTIFICATION_EMAIL_PROVIDER` (`LOG`/`SMTP`) + `NOTIFICATION_SMTP_*` | `LOG` |
| SMS | `NOTIFICATION_SMS_PROVIDER` (`LOG`/`TWILIO`) + `NOTIFICATION_TWILIO_*` | `LOG` |

Tắt job nền khi test: `app.notification.worker-enabled=false`,
`app.notification.reminder-enabled=false` (đã đặt trong `src/test/resources/application.properties`).

## Kiểm thử

`Sprint5NotificationReportingTest` (18 test):

- outbox ghi cùng transaction booking, idempotent theo reference key, gửi thành công → `SENT`,
  retry có backoff → `RETRY` → `DEAD`, resend reset trạng thái.
- template fallback `en-GB` → `en`, `fr-FR` → `de`, `de-DE` → `de`.
- reminder 24h/2h enqueue đúng 1 lần/booking.
- revenue theo day/staff/service + filter chi nhánh; occupancy; no-show; retention.
- CSV BOM + dấu `;`; dashboard filter + widget thuế.
- API chi nhánh public + timezone riêng (`Asia/Ho_Chi_Minh`), availability trả đúng timezone.
- danh sách outbox admin + resend.
- regression: xoá toàn bộ template → `POST /bookings` vẫn `code=201` (không rollback-only).

`NotificationSenderTest` (2 test): `SmtpEmailSender` gửi tới SMTP server loopback;
`TwilioSmsSender` POST đúng form + Basic auth qua mock HTTP.

`FlywayMigrationTest` chạy V1–V7 trên DB trống (H2 MODE=PostgreSQL), gồm test V7:
booking terminal cùng slot được phép, 2 booking active cùng slot bị chặn, và huỷ booking
xong đặt lại đúng slot thành công.

`AuthTokenRevocationTest` (3 test): token đã logout / token hỏng / thiếu token → `401` +
envelope `AUTHENTICATION_REQUIRED` (không còn 500 do `AuthenticationServiceException`).

Toàn bộ: `.\mvnw verify` → **180 test, BUILD SUCCESS** (4 test concurrency skip khi không có Docker).

## Việc còn lại / phụ thuộc

- S5-02: adapter `SMTP`/`TWILIO` đã sẵn sàng, bật bằng env; cần credential thật và test gửi
  trên staging trước go-live. Zalo để Phase 3.
- S5-04: frontend ghép dashboard filter + widget thuế.
- S5-06: chạy k6 trên staging (script trong `perf/k6/`), ghi lại p95/error rate.
- S5-07: UAT cuối + pentest nhẹ + go-live checklist; Steuerberater xác nhận DATEV/DSFinV-K.
