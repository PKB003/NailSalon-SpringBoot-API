# Biên bản bàn giao Backend → Frontend — Sprint 5

- **Ngày bàn giao:** 2026-12-01
- **Phạm vi:** S5-01 → S5-05 (S5-06/S5-07 chạy ngoài repo backend)
- **Trạng thái backend:** hoàn thiện, `.\mvnw verify` BUILD SUCCESS (4 test concurrency skip vì máy không có Docker)
- **Tài liệu liên quan:** [`docs/sprint5/README.md`](README.md), [`API-ENDPOINTS.md`](../../API-ENDPOINTS.md) mục 11, [`openapi.yaml`](../../openapi.yaml), [`docs/db/rollback-V6.md`](../db/rollback-V6.md)

---

## 1. Tóm tắt phạm vi

| Hạng mục | Backend | Frontend cần làm |
|---|---|---|
| S5-01 Notification outbox + worker + retry | Xong | Màn hình admin xem outbox / resend |
| S5-02 Email/SMS + reminder 24h/2h | Xong: adapter `LOG` mặc định, bật `SMTP`/`TWILIO` bằng env | Không bắt buộc (backend tự gửi) |
| S5-03 Reporting + CSV | Xong | Trang báo cáo + nút export CSV |
| S5-04 Dashboard filter + widget thuế | Xong | Ghép filter kỳ/chi nhánh + widget thuế |
| S5-05 Multi-branch readiness | Xong schema/API | Chọn chi nhánh ở trang đặt lịch, truyền `branchId` |
| S5-06 k6 | Script trong `perf/k6/` | Không thuộc frontend |
| S5-07 UAT/pentest | Một phần, ngoài repo | Phối hợp UAT |

### 1.1. Vì sao thuế / Zalo / SMS / TSE không phá luồng chính

- **Notification là side-effect, không phải điều kiện thành công.** Outbox được ghi trong cùng
  transaction nghiệp vụ, nhưng mọi lỗi enqueue/render đều bị `NotificationService` nuốt. Đã có
  regression test `missingTemplateDoesNotBreakBookingCreation`: xoá toàn bộ template rồi
  `POST /bookings` vẫn trả `code=201` (trước khi gia cố, lỗi này gây `UnexpectedRollbackException`
  → HTTP 500).
- **Worker gửi ngoài request path.** Gửi lỗi chỉ chuyển message sang `RETRY`/`DEAD`; không rollback
  booking/hoá đơn.
- **Thuế là snapshot.** Đổi `tax_config` hay `PUT /tax-config` không sửa hoá đơn đã phát hành;
  báo cáo đọc snapshot nên kỳ cũ giữ nguyên.
- **TSE mặc định tắt** (`FISKALY_ENABLED=false`). Hoá đơn vẫn phát hành bình thường; chỉ phần ký
  TSE để trống/chờ cấu hình.
- **Zalo chưa có trong code** (Phase 3). SMS mặc định chỉ ghi log, không gọi dịch vụ ngoài.

---

## 2. Quy ước API chung

- **Base URL dev:** `http://localhost:8080`
- **Envelope thành công:** HTTP `200` + `{ code, message, data, timestamp, traceId }`.
  - `result` là alias cũ của `data`; frontend mới dùng `data`.
  - `POST /bookings` trả HTTP `200` nhưng `$.code = 201` (giữ contract cũ).
- **Lỗi:** HTTP status thật (`400/401/403/404/409/422/500`) + envelope
  `{ code, errorCode, message, details[], traceId, timestamp }`.
  - Hiển thị lỗi theo `errorCode` (backend trả message tiếng Anh); frontend map sang tiếng Đức.
- **Auth:** `Authorization: Bearer <accessToken>`; lấy token qua `POST /auth/login`.
  Token hết hạn/đã logout/thu hồi → `401` + `errorCode=AUTHENTICATION_REQUIRED` (có envelope);
  client xoá session và đưa người dùng về `/auth`.
- **Ngày:** `YYYY-MM-DD`; **giờ:** `HH:mm`; **tiền:** số thập phân EUR; **tỷ lệ:** 0–100 (không phải 0–1).
- **Phân trang:** `page` bắt đầu từ `0`, `size` 1–100; response dạng
  `{ content, page, size, totalElements, totalPages, first, last }`.
- **`branchId` là tuỳ chọn:** bỏ trống = chi nhánh mặc định/chi nhánh của thợ. Client cũ không
  truyền vẫn chạy như trước.
- **Timezone:** mọi nhãn giờ trên lịch phải hiển thị theo `branch.timezone` (IANA), không dùng
  timezone trình duyệt.

---

## 3. Endpoint chi tiết

### 3.1. Chi nhánh — `/branches`

| Method | Path | Quyền | Mục đích |
|---|---|---|---|
| GET | `/branches?includeInactive=false` | Public | Danh sách chi nhánh để chọn |
| GET | `/branches/default` | Public | Chi nhánh active đầu tiên |
| GET | `/branches/{id}` | Public | Chi tiết chi nhánh |
| POST | `/branches` | ADMIN | Tạo chi nhánh |
| PUT | `/branches/{id}` | ADMIN | Cập nhật chi nhánh |

`BranchResponse`:

```json
{
  "id": 1,
  "name": "TT Nails Berlin",
  "timezone": "Europe/Berlin",
  "openTime": "09:00",
  "closeTime": "18:00",
  "slotStepMinutes": 30,
  "bufferMinutes": 10,
  "phone": "+49 30 123456",
  "address": "Musterstraße 1, 10115 Berlin",
  "active": true
}
```

`POST/PUT /branches` body: `name`, `timezone` (IANA), `openTime`, `closeTime` bắt buộc;
`slotStepMinutes` 5–120, `bufferMinutes` 0–120, `phone`, `address`, `active` tuỳ chọn.

> MVP seed sẵn 1 chi nhánh. UI có thể ẩn bộ chọn nếu chỉ có 1 chi nhánh active.

### 3.2. Đặt lịch & availability theo chi nhánh

- `POST /bookings` nhận thêm `branchId` (tuỳ chọn) trong body.
  - Có `branchId` + `staffId`: phải khớp chi nhánh của thợ.
  - Chỉ có `branchId`: hệ thống chọn thợ thuộc chi nhánh đó.
  - Không có: giữ nguyên hành vi cũ (chi nhánh mặc định/theo thợ).
- `GET /availability?date=YYYY-MM-DD&serviceId=...&branchId=...`
  - `branchId` tuỳ chọn; response có `data.timezone` và `data.staff[]`.
  - Khi đổi chi nhánh, frontend phải gọi lại availability (không cache chéo chi nhánh).
  - **Staff picker:** `GET /staff` không public (ADMIN/MANAGER/RECEPTIONIST). Phía khách dùng
    `data.staff[]` của `/availability` (có `staffId`/`staffName`) để hiển thị chọn thợ.
- **Slot đã huỷ được giải phóng:** booking `storniert`/`abgeschlossen`/`nicht erschienen`/
  `abgelaufen` không còn chiếm unique slot; `POST /bookings` đúng giờ đó thành công ngay.
  Nếu đua request, backend trả `409 SLOT_TAKEN` (không còn `DATA_INTEGRITY_VIOLATION`),
  frontend chỉ cần reload availability như xử lý cũ.

### 3.3. Báo cáo — `/reports/*` (ADMIN/MANAGER)

Tất cả nhận `from`, `to` (`YYYY-MM-DD`) và `branchId` tuỳ chọn.

| Endpoint | Tham số thêm | Nội dung |
|---|---|---|
| `GET /reports/revenue` | `groupBy=day\|staff\|service` | Doanh thu net/VAT/gross/tip/discount/commission + rows |
| `GET /reports/occupancy` | — | Phút có lịch / phút mở cửa × số thợ active |
| `GET /reports/no-show` | — | Tổng booking, completed/cancelled/no-show, tỷ lệ |
| `GET /reports/retention` | — | Khách mới/quay lại, retention & repeat rate |
| `GET /reports/export` | `type=revenue\|occupancy\|no-show\|retention`, `groupBy` | File CSV |

Ví dụ `GET /reports/revenue?from=2026-12-01&to=2026-12-31&groupBy=staff`:

```json
{
  "code": 200,
  "message": "Success",
  "data": {
    "from": "2026-12-01",
    "to": "2026-12-31",
    "branchId": null,
    "groupBy": "staff",
    "netTotal": 1250.00,
    "vatTotal": 0.00,
    "grossTotal": 1250.00,
    "tipTotal": 80.00,
    "discountTotal": 20.00,
    "commissionTotal": 125.00,
    "invoiceCount": 14,
    "rows": [
      {
        "key": "3",
        "label": "Lena Nguyen",
        "net": 640.00,
        "vat": 0.00,
        "gross": 640.00,
        "tip": 40.00,
        "commission": 64.00,
        "invoiceCount": 7
      }
    ]
  }
}
```

**CSV export:**

- Response là file nhị phân, **không phải envelope JSON**:
  `Content-Type: text/csv; charset=UTF-8`, có UTF-8 BOM, phân cách `;` (mở trực tiếp bằng Excel Đức).
- `Content-Disposition: attachment; filename="report-<type>-<from>-<to>.csv"`.
- Frontend dùng `responseType: 'blob'`, tạo URL và download; không `JSON.parse`.
- Cột revenue: `group;label;net;vat;gross;tip;commission;invoiceCount` + dòng `TOTAL`.

### 3.4. Dashboard — `GET /stats/dashboard`

- Query tuỳ chọn: `from`, `to`, `branchId`.
- Bắt buộc Bearer token. UI chỉ nên hiển thị cho **ADMIN**.
- Giữ nguyên field cũ: `todayBookings`, `monthlyRevenue`, `totalCustomers`, `topService`,
  `bookingsTrend`, `revenueTrend` → không phải sửa code cũ.
- Field mới: `from`, `to`, `branchId`, `branchName`, `periodBookings`, `completedBookings`,
  `cancelledBookings`, `noShowBookings`, `netRevenue`, `vatTotal`, `grossRevenue`, `tipTotal`,
  `discountTotal`, `commissionTotal`, `invoiceCount`, `occupancyPercent`, `noShowRate`,
  `cancellationRate`, `retentionRate`, `repeatRate`, `tax`.

Widget thuế:

```json
"tax": {
  "taxMode": "SMALL_BUSINESS",
  "taxRate": 0.00,
  "net": 119.00,
  "vat": 0.00,
  "gross": 119.00,
  "invoiceCount": 3,
  "note": "Keine Umsatzsteuer gemäß §19 UStG"
}
```

> `taxMode`: `SMALL_BUSINESS` (§19, 0%) hoặc `VAT` (19% mặc định). `note` lấy từ cấu hình
> `BILLING_SMALL_BUSINESS_NOTE`.

### 3.5. Quản trị thông báo — `/notifications` (ADMIN/MANAGER)

| Method | Path | Mục đích |
|---|---|---|
| GET | `/notifications?status=PENDING\|RETRY\|SENT\|DEAD&page=0&size=20` | Danh sách outbox |
| GET | `/notifications/{id}` | Chi tiết (subject/body đã render) |
| POST | `/notifications/{id}/resend` | Reset về `PENDING`, `attempts=0` |
| POST | `/notifications/process` | Chạy worker gửi ngay, trả `{ "sent": n }` |

Trạng thái: `PENDING` → `SENT` | `RETRY` → `DEAD` (sau `maxAttempts`, mặc định 5).
`lastError` chỉ hiển thị cho admin; không đưa ra ngoài màn hình khách.

---

## 4. Checklist việc frontend

### Trang đặt lịch
- [ ] Gọi `GET /branches` và hiển thị bộ chọn chi nhánh (ẩn nếu chỉ có 1).
- [ ] Truyền `branchId` vào `GET /availability` và `POST /bookings`.
- [ ] Hiển thị giờ theo `branch.timezone`; đổi chi nhánh thì reset slot đã chọn.
- [ ] Giữ tương thích: nếu chưa chọn chi nhánh, không gửi `branchId`.

### Trang báo cáo
- [ ] Bộ lọc `from`, `to`, `branchId`; mặc định tháng hiện tại.
- [ ] 4 tab: doanh thu (kèm `groupBy`), lấp đầy, no-show, retention.
- [ ] Bảng doanh thu hiển thị `label`, `gross`, `vat`, `tip`, `commission`, `invoiceCount`.
- [ ] Nút “Export CSV” gọi `/reports/export` với `responseType: blob`.
- [ ] Format tiền `de-DE` + EUR; tỷ lệ 1 chữ số thập phân.

### Dashboard
- [ ] Thêm filter kỳ + chi nhánh, gọi lại `/stats/dashboard`.
- [ ] Widget thuế hiển thị `taxMode`, `net`, `vat`, `gross`, `note`.
- [ ] Các card cũ vẫn dùng field cũ, không đổi contract.
- [ ] Ẩn/khóa màn hình với role không phải ADMIN.

### Quản trị thông báo
- [ ] Bảng outbox + filter trạng thái + phân trang.
- [ ] Xem chi tiết, nút resend, nút “chạy worker ngay”.
- [ ] Hiển thị `attempts/maxAttempts`, `nextAttemptAt`, `lastError` cho admin.

### Chung
- [ ] Map `errorCode` sang thông báo tiếng Đức; hiển thị `traceId` khi lỗi 5xx để hỗ trợ.
- [ ] Empty state cho báo cáo không có dữ liệu.
- [ ] Không gọi endpoint admin khi chưa đăng nhập; xử lý 401 → refresh/đăng nhập lại.

---

## 5. Acceptance criteria (Definition of Done)

1. Chọn chi nhánh ở trang đặt lịch → slot và giờ hiển thị đúng timezone chi nhánh; booking tạo ra
   có `branchId` tương ứng.
2. Bỏ trống `branchId` → luồng cũ vẫn hoạt động, không lỗi.
3. Báo cáo doanh thu khớp tổng hoá đơn trong kỳ; đổi `groupBy` đổi cách nhóm; lọc chi nhánh
   không lẫn số liệu chi nhánh khác.
4. File CSV tải về mở được bằng Excel (không lỗi font, cột phân cách đúng).
5. Dashboard hiển thị đúng số liệu kỳ đã lọc và widget thuế; field cũ không bị vỡ.
6. Màn hình thông báo lọc được theo trạng thái; resend đưa message về `PENDING`; chạy worker
   trả về số message đã gửi.
7. Không có lỗi console/network khi backend trả empty data.
8. Toàn bộ luồng trên chạy được với backend `.\mvnw verify` pass và seed dữ liệu mặc định.

---

## 6. Cấu hình & biến môi trường

### Notification (S5-01/02)

| Biến | Mặc định | Ghi chú |
|---|---|---|
| `NOTIFICATION_WORKER_ENABLED` | `true` | Tắt tạm khi bảo trì |
| `NOTIFICATION_WORKER_DELAY_MS` | `30000` | Chu kỳ gửi outbox |
| `NOTIFICATION_REMINDER_ENABLED` | `true` | Job nhắc hẹn 24h/2h |
| `NOTIFICATION_REMINDER_DELAY_MS` | `300000` | Chu kỳ quét reminder |
| `NOTIFICATION_BATCH_SIZE` | `20` | Số message mỗi lượt |
| `NOTIFICATION_MAX_ATTEMPTS` | `5` | Hết lượt → `DEAD` |
| `NOTIFICATION_INITIAL_BACKOFF_MINUTES` | `1` | Backoff 1/2/4/8/16 phút |
| `NOTIFICATION_MAX_BACKOFF_MINUTES` | `60` | Trần backoff |
| `NOTIFICATION_DEFAULT_LOCALE` | `de` | Fallback template |
| `NOTIFICATION_FROM_EMAIL` | `no-reply@ttnails.de` | From email |
| `NOTIFICATION_FROM_SMS` | `TTNails` | From SMS |
| `NOTIFICATION_EMAIL_PROVIDER` | `LOG` | `LOG` hoặc `SMTP` |
| `NOTIFICATION_SMTP_HOST` | — | Bắt buộc khi provider `SMTP` |
| `NOTIFICATION_SMTP_PORT` | `587` | 465 nếu SSL |
| `NOTIFICATION_SMTP_USERNAME` | — | Bắt buộc nếu `SMTP_AUTH=true` |
| `NOTIFICATION_SMTP_PASSWORD` | — | Không commit |
| `NOTIFICATION_SMTP_AUTH` | `true` | |
| `NOTIFICATION_SMTP_STARTTLS` | `true` | |
| `NOTIFICATION_SMTP_SSL` | `false` | |
| `NOTIFICATION_SMTP_TIMEOUT_MS` | `10000` | |
| `NOTIFICATION_SMS_PROVIDER` | `LOG` | `LOG` hoặc `TWILIO` |
| `NOTIFICATION_TWILIO_BASE_URL` | `https://api.twilio.com` | |
| `NOTIFICATION_TWILIO_ACCOUNT_SID` | — | Bắt buộc khi `TWILIO` |
| `NOTIFICATION_TWILIO_AUTH_TOKEN` | — | Không commit |

Mặc định `LOG` nghĩa là **không gọi dịch vụ ngoài**, an toàn cho dev/staging.

### Thuế / TSE / DATEV

| Biến | Mặc định | Ghi chú |
|---|---|---|
| `BILLING_TAX_MODE` | `SMALL_BUSINESS` | §19 0%; đổi runtime qua `PUT /tax-config` |
| `BILLING_TAX_RATE` | `0.00` | 0.19 khi VAT 19% |
| `BILLING_SMALL_BUSINESS_NOTE` | `Keine Umsatzsteuer gemäß §19 UStG` | Hiển thị trên hoá đơn/dashboard |
| `FISKALY_ENABLED` | `false` | Chỉ bật khi đã có key sandbox/production |
| `FISKALY_API_KEY` / `FISKALY_API_SECRET` / `FISKALY_TSS_ID` / `FISKALY_CLIENT_ID` | — | Không commit |
| `JWT_SECRET_KEY` | dev default | **Bắt buộc override ở production** (≥ 64 ký tự) |

Xem đầy đủ trong [`.env.example`](../../.env.example).

---

## 7. Hạn chế đã biết / phụ thuộc

- **Zalo:** chưa triển khai (Phase 3). Không có endpoint/kênh Zalo trong Sprint 5.
- **TSE thật:** chưa có fiskaly sandbox key → chưa ký hoá đơn thật. `FISKALY_ENABLED=false`
  không chặn bán hàng; các field TSE để trống/chờ.
- **DATEV / DSFinV-K:** đang DRAFT, chờ Steuerberater xác nhận tài khoản và format.
- **Email/SMS thật:** code sẵn sàng (`SMTP`, `TWILIO`) nhưng cần credential và test gửi thật
  trên staging trước go-live.
- **Multi-branch:** schema + API sẵn sàng nhưng MVP seed 1 chi nhánh; chưa có màn hình quản lý
  nhân sự theo chi nhánh (frontend quyết định phạm vi).
- **S5-04 frontend / S4-09 UAT / S5-06 k6 staging / S5-07 pentest:** ngoài repo backend.
- **`GET /stats/dashboard`:** hiện yêu cầu đăng nhập (mọi role); UI phải tự giới hạn ADMIN.

---

## 8. Cách chạy & kiểm thử

```powershell
# Build + toàn bộ test (offline)
.\mvnw.cmd -o verify

# Chạy app dev
.\mvnw.cmd spring-boot:run

# Swagger UI
# http://localhost:8080/swagger-ui.html
```

- Admin seed: `admin@gmail.com`, mật khẩu lấy từ `ADMIN_PASSWORD`.
- Test Sprint 5: `Sprint5NotificationReportingTest` + `NotificationSenderTest`.
- Log verify: `target/verify.log`; báo cáo test: `target/surefire-reports/`.

---

## 9. Bàn giao

- Backend commit Sprint 5: `389acb7` + commit gia cố/bàn giao ngay sau đó.
- Trạng thái: working tree sạch sau commit; **chưa push** (chờ xác nhận của chủ repo).
- Thay đổi chính của lần gia cố:
  - Bỏ `@Transactional` khỏi `NotificationOutboxService.enqueue` và
    `NotificationTemplateService.render` để lỗi template không đánh dấu rollback-only
    transaction nghiệp vụ.
  - Thêm `SmtpEmailSender` (env `NOTIFICATION_EMAIL_PROVIDER=SMTP`) và `TwilioSmsSender`
    (env `NOTIFICATION_SMS_PROVIDER=TWILIO`); mặc định vẫn `LOG`.
  - Map toàn bộ `app.notification.*` ra biến môi trường, cập nhật `.env.example`.
  - Thêm test regression cô lập notification + test adapter gửi thật (SMTP loopback,
    Twilio mock HTTP).
