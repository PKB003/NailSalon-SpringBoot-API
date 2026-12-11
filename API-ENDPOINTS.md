# 📡 API Endpoints — Hướng dẫn cho Frontend

> **Backend đã hoàn thiện đầy đủ các endpoint trong API Contract.** Tài liệu này mô tả
> shape JSON **thực tế** mà backend trả về, kèm ví dụ request/response.

## Cấu hình chung

- **Base URL:** đặt `VITE_API_URL=http://localhost:8080` (backend chạy port 8080, KHÔNG có prefix `/api`).
  Nếu frontend tự nối thêm đường dẫn kiểu `${VITE_API_URL}/auth/login` thì dùng giá trị trên.
- **CORS:** mặc định mở cho `http://localhost:3000`, `http://localhost:5173` và `127.0.0.1`
  tương ứng; production đổi qua `APP_CORS_ALLOWED_ORIGINS` (phân tách bằng dấu phẩy).
  Hỗ trợ wildcard preview Vercel, ví dụ `https://*.vercel.app`; expose header
  `Content-Disposition` cho tải CSV.
- **Production:** backend deploy Render, frontend Vercel — xem
  [`docs/deploy/render.md`](docs/deploy/render.md). Base URL production là domain Render
  (`https://<service>.onrender.com`), vẫn không có prefix `/api`.
- **Auth:** gửi header `Authorization: Bearer <token>` cho mọi endpoint (trừ đăng nhập/đăng ký,
  GET `/services`, GET `/availability`, GET `/bookings/availability`, POST `/bookings`,
  POST `/bookings/lookup`, POST `/bookings/lookup/verify`, POST `/waitlist`,
  DELETE `/waitlist/:id?phone=...`, GET `/reviews`, GET `/reviews/{id}`,
  GET `/reviews/staff/{staffId}` — các endpoint này public).
- **401** (token thiếu/hết hạn/logout) → frontend tự xóa token, về `/auth`.
- **403** (đã đăng nhập nhưng không đủ quyền — ví dụ gọi endpoint admin bằng token client).
- **Vai trò (S1):** `USER` (khách), `NAIL_TECH` (thợ — chỉ lịch của mình),
  `RECEPTIONIST` (lễ tân — đọc lịch, đổi trạng thái), `MANAGER` (quản lý thợ/ca),
  `ADMIN` (toàn quyền). Đây là **scope JWT nội bộ**; `UserDTO.role` trả về frontend
  chỉ gồm `client` hoặc `admin`. `POST /users` giờ chỉ ADMIN (trước đây public).

### Envelope response

Mọi response **thành công** có dạng:

```json
{
  "code": 200,
  "message": "Success",
  "timestamp": "2026-11-16T10:30:00",
  "traceId": "8f14e45f-...",
  "data": { ... }
}
```

- `timestamp` (mới) và `timeStamp` (cũ) cùng tồn tại 1 sprint.
- `data` là payload; backend vẫn serialize thêm `result` (alias cũ) để không phá Postman/test cũ.
- `traceId` trùng với header `X-Request-Id` — dùng khi gửi log cho backend.

Mọi response **lỗi** có dạng:

```json
{
  "code": 409,
  "errorCode": "SLOT_FULL",
  "message": "This time slot is full. Please choose another time.",
  "details": [
    { "field": "date", "message": "Date must have format yyyy-MM-dd" }
  ],
  "traceId": "8f14e45f-...",
  "timestamp": "2026-11-16T10:30:00"
}
```

- HTTP status khớp `code`: 400/401/403/404/405/409/415/500.
- `errorCode` là mã ổn định để frontend map i18n (ví dụ `VALIDATION_FAILED`, `INVALID_DATE`,
  `SLOT_FULL`, `CANCEL_TOO_LATE`, `ACCESS_DENIED`).
- `details` chỉ có với lỗi validation.

### Phân trang (từ Sprint 0)

`GET /users?page=0&size=20&sortBy=name&direction=asc` trả:

```json
{ "content": [ ... ], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3,
  "first": true, "last": false }
```

`size` tối đa 100; `sortBy` chỉ nhận `name|email|phone|dob`.

### Tài liệu API

- Swagger UI: `GET /swagger-ui.html`
- OpenAPI JSON: `GET /v3/api-docs`
- Contract đóng băng v1: [`openapi.yaml`](openapi.yaml) (dùng để generate TS client).

### Tài khoản admin mặc định (seed tự động)

`emailOrPhone: admin@gmail.com` — mật khẩu lấy từ biến môi trường `ADMIN_PASSWORD`.
Nếu bỏ trống, backend sinh mật khẩu ngẫu nhiên và in **một lần** trong log khởi động
(tìm dòng `ADMIN_PASSWORD is not set`). Test dùng `12345678`.

---

## 1. Authentication

### POST `/auth/login` (public)
```json
// Request — 3 cách đều được
{ "emailOrPhone": "anna.m@email.de", "password": "..." }   // ← frontend đang dùng
{ "email": "anna.m@email.de", "password": "..." }
{ "phone": "017612345678", "password": "..." }
```
```json
// Response → data
{
  "token": "eyJhbGciOi...",
  "user": {
    "id": "3f2c...-uuid",
    "name": "Anna Müller",
    "email": "anna.m@email.de",
    "phone": "017612345678",
    "role": "client",              // client | admin (scope JWT nội bộ vẫn là USER/NAIL_TECH/...)
    "birthday": "1990-03-15"       // optional, null nếu không có
  }
}
```
> SĐT có/không khoảng trắng đều khớp (`"0176 12345678"` ≡ `"017612345678"`).

### POST `/auth/register` (public)
Request: `{ "name", "email", "phone", "password", "birthday": "1990-03-15"? }`
Response: giống login — `{ token, user }` với `user.role = "client"`.
Lỗi trùng email/phone: `409 { message: "Email already exists" | "Phone already exists" }`.

### GET `/auth/me`
Response → `data` = object `user` như trên.

### PUT `/auth/me`
Request: `{ "name"?, "email"?, "phone"?, "birthday"? }` (chỉ gửi field muốn đổi).
Response → `data` = `user` đã cập nhật.

### PUT `/auth/password`
Request: `{ "currentPassword", "newPassword" }`
Response → `data` = `{ "success": true }`. Sai mật khẩu hiện tại: `400 { message: "Current password is incorrect" }`.

## 2. Services

| Method | Endpoint | Quyền | Ghi chú |
|---|---|---|---|
| GET | `/services` | public | Danh sách dịch vụ |
| POST | `/services` | admin | Tạo mới |
| PUT | `/services/:id` | admin | Cập nhật |
| DELETE | `/services/:id` | admin | Xóa |

Shape (GET → `data` là mảng; POST/PUT → `data` là object):
```json
{
  "id": 1,
  "name": "Maniküre",
  "description": "Klassische Nagelpflege mit Lack in Wunschfarbe",
  "duration": 45,          // phút
  "price": 28.0,           // EUR
  "kategorie": "Nagelpflege",
  "beliebtheit": "hoch"
}
```
Body POST/PUT: `{ "name"*, "description", "duration"* (>=5), "price"* , "kategorie", "beliebtheit" }`.
Backend đã **seed sẵn 6 dịch vụ mẫu** khi DB trống.

---

## 3. Availability (Sprint 1)

### GET `/availability?date=YYYY-MM-DD&serviceIds=1,2&staffId=3` (public)

Engine availability v2: chỉ trả slot mà thợ **có ca**, **có đủ kỹ năng**, **không nghỉ phép**
và **không trùng booking** chưa terminal. Hỗ trợ đặt 1–3 dịch vụ liên tiếp bởi cùng 1 thợ.

```json
// Request
GET /availability?date=2026-11-20&serviceIds=2,1
// staffId optional — bỏ trống = mọi thợ đủ điều kiện
```
```json
// Response → data
{
  "date": "2026-11-20",
  "timezone": "Europe/Berlin",
  "slotStepMinutes": 30,
  "totalDurationMinutes": 105,       // Σ duration (60 + 45), KHÔNG gồm buffer
  "staff": [
    { "staffId": 1, "name": "Minh",
      "slots": [ { "start": "09:00", "end": "10:45" }, { "start": "09:30", "end": "11:15" } ] },
    { "staffId": 2, "name": "Linh", "slots": [] }
  ],
  "anyAvailable": ["09:00", "09:30", "10:00"]   // union giờ bắt đầu, đã sắp xếp
}
```

- `end = start + Σduration`. Buffer 10' **chỉ cộng ở cuối toàn bộ appointment**
  (`bufferEnd = start + Σ(duration + buffer)`), nên slot kế tiếp phải bắt đầu sau `bufferEnd`.
- `serviceIds` nhận `serviceIds=1,2` hoặc `serviceIds=1&serviceIds=2`; tối đa 3
  (quá 3 → `400 TOO_MANY_SERVICES`). `serviceId` đơn lẻ vẫn được chấp nhận.
- Lỗi: `400 INVALID_DATE` (sai định dạng), `400 INVALID_REQUEST` (thiếu dịch vụ),
  `404` (service/staff không tồn tại).
- **Đây là endpoint frontend nên dùng** (p95 < 300ms trên dữ liệu seed).

### GET `/bookings/availability?date=YYYY-MM-DD` (legacy — deprecated)
```json
// Response → data
{ "slots": ["09:00", "09:30", "10:00", ...] }   // union giờ bắt đầu của mọi thợ
```
Giữ 1 sprint để tương thích; dùng `GET /availability` thay thế.

---

## 4. Bookings

### POST `/bookings` (public — có token sẽ tự gắn user, không token vẫn đặt được)

S1: gửi `serviceIds` (1–3, ưu tiên) hoặc `serviceId` (legacy), và có thể chọn `staffId`.

```json
// Request — 2 dịch vụ liên tiếp với thợ cụ thể
{ "serviceIds": [2, 1], "staffId": 1, "branchId": 1,
  "date": "2026-11-20", "time": "09:00",
  "name": "Anna Müller", "phone": "0176 12345678",
  "email": "anna.m@email.de", "note": "Wünsche zum Design" }
```
```json
// Response → data
{
  "id": 101,
  "serviceId": 2,                     // dịch vụ đầu tiên
  "service": "Pediküre + Maniküre",
  "dienstleistung": "Pediküre + Maniküre",
  "date": "20.11.2026",               // dd.MM.yyyy
  "datum": "20.11.2026",
  "time": "09:00",                    // HH:mm
  "uhrzeit": "09:00",
  "endDate": "20.11.2026",            // start + Σduration (không gồm buffer)
  "endTime": "10:45",
  "endUhrzeit": "10:45",
  "name": "Anna Müller",
  "kunde": "Anna Müller",
  "phone": "0176 12345678",
  "email": "anna.m@email.de",
  "note": "Wünsche zum Design",
  "employee": "Minh",                 // tên thợ
  "mitarbeiter": "Minh",
  "staffId": 1,
  "staffName": "Minh",
  "status": "bestätigt",              // S2: booking mới KHÔNG còn "in Bearbeitung"
  "confirmationCode": "TT-7K3M9Q",    // S2: mã tra cứu cho guest
  "versionNo": 0,                     // S2: tăng mỗi lần reschedule
  "cancellation": null,               // S2: chỉ có sau khi huỷ
  "price": "63 €",                    // snapshot tại thời điểm đặt
  "priceSnapshot": 63.00,
  "currency": "EUR",
  "totalDurationMinutes": 105,
  "items": [
    { "serviceId": 2, "name": "Pediküre", "startTime": "09:00", "endTime": "10:00",
      "duration": 60, "price": 35.0, "currency": "EUR", "staffId": 1, "staffName": "Minh" },
    { "serviceId": 1, "name": "Maniküre", "startTime": "10:00", "endTime": "10:45",
      "duration": 45, "price": 28.0, "currency": "EUR", "staffId": 1, "staffName": "Minh" }
  ]
}
```

- Các dịch vụ chạy **liên tiếp không gap**; buffer dồn ở cuối (`items` không có buffer).
- `staffId` null → tự chọn thợ **ít phút bận nhất trong ngày** (tie-break `id` ASC).
- Đặt cùng slot cho cùng thợ một cách đồng thời: chỉ **1 request thành công**;
  request còn lại nhận `409 SLOT_TAKEN` (khóa staff row + kiểm tra overlap trong transaction).
- Booking terminal (`storniert`, `abgeschlossen`, `nicht erschienen`, `abgelaufen`)
  **không** chiếm unique slot; huỷ xong có thể đặt lại đúng giờ đó ngay.
- Không thợ nào đủ điều kiện (thiếu skill/không có ca/ngày nghỉ) → `409 NO_STAFF_AVAILABLE`.
- Ngoài giờ mở cửa hoặc phút lệch bước 30' → `400 OUTSIDE_OPENING_HOURS` / `400 INVALID_SLOT`.
- Quá 3 dịch vụ → `400 TOO_MANY_SERVICES`; service/thợ không tồn tại → `404`.
- **S2-07 Idempotency:** gửi header `Idempotency-Key: <uuid>`. Retry cùng key + cùng body
  trả lại **đúng booking cũ** (không tạo mới); cùng key nhưng body khác →
  `409 IDEMPOTENCY_KEY_REUSED`; key đang xử lý → `409 IDEMPOTENCY_IN_PROGRESS` (retry sau).
- **S2-05 no-show:** khách có ≥ 3 lần `nicht erschienen` trong 180 ngày →
  `409 NO_SHOW_BLOCKED`. Staff có thể gửi thêm `"overrideNoShow": true` để bỏ qua (audit).

### Booking shape chung
Backend trả **song song field tiếng Anh (client view) và tiếng Đức (admin view)** trong cùng
1 object nên cả 2 view dùng chung shape:
- `id`, `serviceId`, `phone`, `email`, `note`
- client view: `service`, `date`, `time`, `endDate`, `endTime`, `name`, `employee`, `status`, `price` (`"63 €"`)
- admin view: `dienstleistung`, `datum`, `uhrzeit`, `endUhrzeit`, `kunde`, `mitarbeiter` (giá trị trùng field tiếng Anh)
- S1: `staffId`, `staffName`, `priceSnapshot` (EUR), `currency`, `totalDurationMinutes`, `items[]`
- S2: `confirmationCode`, `versionNo`, `cancellation { late, feeAmount, refundAmount, reason, requestedByRole, cancelledAt }`
- `status`: `zahlung ausstehend` | `bestätigt` | `eingecheckt` | `in Bearbeitung` |
  `abgeschlossen` | `storniert` | `nicht erschienen` | `abgelaufen`.
  Booking mới luôn `bestätigt` (D4 — MVP không cọc).
  **Terminal (bất biến):** `abgeschlossen`, `storniert`, `nicht erschienen`, `abgelaufen`.

| Method | Endpoint | Quyền | Response |
|---|---|---|---|
| GET | `/bookings/my` | token khách | `booking[]` của khách, mới nhất trước |
| GET | `/bookings` | ADMIN/MANAGER/RECEPTIONIST | `booking[]` (không `page`) hoặc `PageResponse` (có `page`) — xem S2-09 |
| GET | `/bookings/:id/history` | chủ booking hoặc staff | `[{ id, fromStatus, toStatus, actorId, actorLabel, actorRole, reason, createdAt }]` |
| PATCH | `/bookings/:id/cancel` | chủ booking hoặc ADMIN/MANAGER/RECEPTIONIST | booking (`status = "storniert"`) + `cancellation` |
| PATCH | `/bookings/:id/reschedule` | chủ booking hoặc ADMIN/MANAGER/RECEPTIONIST | booking mới + `versionNo` |
| PATCH | `/bookings/:id/status` | ADMIN/MANAGER/RECEPTIONIST | booking — body `{ "status": "...", "employee"?: "...", "reason"?: "..." }` |
| PATCH | `/bookings/:id/no-show` | ADMIN/MANAGER/RECEPTIONIST | booking (`status = "nicht erschienen"`) |
| POST | `/bookings/lookup` | public | tạo OTP tra cứu (S2-08) |
| POST | `/bookings/lookup/verify` | public | booking sau khi xác thực OTP (S2-08) |

#### Huỷ lịch — chính sách 24h (D4)

- Khách huỷ khi còn **≥ 24h**: miễn phí, `cancellation.late = false`.
- Khách huỷ **trong 24h**: mặc định `WARN` → vẫn huỷ được, `cancellation.late = true`,
  `feeAmount = 0` (MVP chưa thu phí). Admin có thể bật `FEE`/`BLOCK` qua
  `cancellation_policy` (DB) hoặc `LATE_CANCEL_ACTION`.
- Huỷ trễ bị chặn (`BLOCK`) → `409 LATE_CANCEL_BLOCKED`.
- Lịch đã qua giờ và khách tự huỷ → `400 APPOINTMENT_PASSED`.
- Huỷ lần 2 → `409 BOOKING_ALREADY_CANCELLED`; lịch terminal khác → `409 BOOKING_TERMINAL`.
- Tham số `?reason=` (optional) được ghi vào `booking_status_history` + audit log.
- Admin/staff huỷ hộ luôn bỏ qua cutoff; phí late chỉ tính cho khách.

#### Đổi lịch — reschedule (S2-02)

```json
// PATCH /bookings/101/reschedule
{ "date": "2026-11-25", "time": "14:00",
  "serviceIds": [2, 1],        // optional — bỏ trống giữ nguyên
  "staffId": 1,                 // optional — bỏ trống giữ thợ cũ
  "reason": "Kulanz",           // bắt buộc khi staff override cutoff
  "note": "..." }               // optional
```

- Khách chỉ đổi được khi còn ≥ 24h; trong 24h → `400 RESCHEDULE_TOO_LATE`.
- Staff được override nhưng **bắt buộc** `reason`, thiếu → `400 REASON_REQUIRED`.
- Mỗi lần đổi lưu snapshot lịch cũ vào `booking_version`; response trả `versionNo` (1, 2, …).
- Lịch terminal → `409 BOOKING_TERMINAL`.

#### No-show (S2-05)

```json
// PATCH /bookings/101/no-show
{ "reason": "Telefonisch bestätigt", "override": true }
```

- Mặc định chỉ đánh dấu được **sau** giờ hẹn; trước giờ → `409 NO_SHOW_TOO_EARLY`.
- Staff override trước giờ phải gửi `override: true` + `reason`, thiếu → `400 REASON_REQUIRED`.
- Đánh dấu lại cùng trạng thái là idempotent (200, không tạo history trùng).
- Khách vượt ngưỡng no-show bị chặn đặt lịch mới (xem POST `/bookings`).

#### Đổi trạng thái (S2-01)

- Ma trận: `bestätigt` → `eingecheckt` / `in Bearbeitung` / `abgeschlossen` / `storniert` /
  `nicht erschienen`; `eingecheckt` → `in Bearbeitung` / `storniert` / `nicht erschienen`;
  `in Bearbeitung` → `bestätigt` / `abgeschlossen` / `storniert`.
- Check-in quá sớm (ngoài `CHECK_IN_WINDOW_HOURS`) → `409 CHECK_IN_TOO_EARLY`.
- Đóng lịch chưa tới giờ → `409 COMPLETION_TOO_EARLY`.
- Transition cấm hoặc lịch terminal → `409 INVALID_STATUS_TRANSITION` / `409 BOOKING_TERMINAL`.
- Mọi thay đổi ghi `booking_status_history` (from/to, actor, role, reason, thời điểm).

#### Tra cứu booking của guest (S2-08)

```json
// Bước 1 — POST /bookings/lookup
{ "confirmationCode": "TT-7K3M9Q", "phone": "0176 12345678" }
// → data: { challengeId, expiresAt, attemptsRemaining, otp?, message }
//   otp chỉ có khi GUEST_LOOKUP_EXPOSE_OTP=true (dev/test)

// Bước 2 — POST /bookings/lookup/verify
{ "challengeId": "uuid", "otp": "123456" }
// → data: { booking: {...}, otherBookings: [] }
```

- Sai confirmation code **hoặc** SĐT → cùng lỗi `400 INVALID_CONFIRMATION_CODE`
  (không tiết lộ booking/người khác có tồn tại hay không).
- Sai OTP → `400 INVALID_OTP`; sai quá 5 lần → `409 OTP_TOO_MANY_ATTEMPTS`; quá hạn → `400 OTP_EXPIRED`.
- Quá 5 request / 15 phút / SĐT → `429 TOO_MANY_REQUESTS`.
- OTP lưu dạng SHA-256 salted theo `challengeId`, **dùng 1 lần**.

## 4b. Waitlist (S2-04)

| Method | Endpoint | Quyền | Ghi chú |
|---|---|---|---|
| POST | `/waitlist` | public | `{ serviceId, desiredDate, desiredStartTime?, name, phone, email?, note? }` |
| GET | `/waitlist?date=&serviceId=&status=&page=&size=` | ADMIN/MANAGER/RECEPTIONIST | `PageResponse` |
| DELETE | `/waitlist/:id?phone=...` | public (đúng SĐT) hoặc staff | Huỷ entry, status `CANCELLED` |

```json
// Response → data
{ "id": 9, "serviceId": 2, "serviceName": "Pediküre",
  "desiredDate": "2026-11-25", "desiredStartTime": null,
  "name": "Anna Müller", "phone": "0176 12345678", "email": "anna@test.de",
  "status": "ACTIVE", "notifiedAt": null, "createdAt": "2026-11-19T10:00:00" }
```

- `status`: `ACTIVE` | `NOTIFIED` | `CANCELLED` | `EXPIRED`.
- Mỗi `SĐT + dịch vụ + ngày` chỉ có **1 entry ACTIVE**; trùng → `409 WAITLIST_DUPLICATE`.
- Khi booking cùng ngày/dịch vụ bị huỷ hoặc đổi lịch và slot thực sự còn trống,
  các entry ACTIVE được chuyển `NOTIFIED` + gửi thông báo (adapter log ở dev).
- `activeKey` được set `NULL` sau khi notify/huỷ → khách có thể đăng ký lại.

## 4c. Audit log (S2-06)

### GET `/audit` (ADMIN)

Query: `entityType`, `entityId`, `action`, `actorId`, `from`, `to` (ISO date-time),
`page` (mặc định 0), `size` (mặc định 20). Trả `PageResponse`.

```json
// data.content[0]
{ "id": 42, "actorId": "uuid", "actorEmail": "admin@gmail.com", "actorRole": "ADMIN",
  "action": "BOOKING_CANCEL", "entityType": "BOOKING", "entityId": "101",
  "beforeJson": "{...}", "afterJson": "{...}", "reason": "Kundenwunsch",
  "ip": "127.0.0.1", "traceId": "8f14e45f-...", "createdAt": "2026-11-19T10:15:30" }
```

- Append-only, ghi trong cùng transaction nghiệp vụ.
- Action hiện có: `BOOKING_CREATE`, `BOOKING_CANCEL`, `BOOKING_STATUS_UPDATE`,
  `BOOKING_NO_SHOW`, `BOOKING_RESCHEDULE` (+ các action `@Audited` khác).

## 4d. Phân trang & filter admin list (S2-09)

`GET /bookings` — không có `page` → **array** như S1; có `page` → `PageResponse`:

```
GET /bookings?page=0&size=20&status=bestätigt&staffId=1&serviceId=2
             &from=2026-11-19&to=2026-11-30&q=anna&sort=startAt,asc
```

- `status`: chuỗi trạng thái tiếng Đức (đúng như response).
- `from`/`to`: ngày `yyyy-MM-dd`, áp lên `start_at` (fallback `preferredDateTime`).
- `q`: tìm trong tên, SĐT, email.
- `sort`: whitelist `preferredDateTime|startAt|status|id` + `,asc|,desc` (mặc định `preferredDateTime,desc`).
- `size` tối đa 100.

`GET /customers?page=0&size=20` tương tự; phần tử có thêm `noShowCount`.

## 5. Staff & lịch làm việc (Sprint 1)

| Method | Endpoint | Quyền | Ghi chú |
|---|---|---|---|
| GET | `/staff?includeInactive=false` | ADMIN/MANAGER/RECEPTIONIST | Danh sách thợ + kỹ năng |
| POST | `/staff` | ADMIN/MANAGER | Tạo thợ |
| GET | `/staff/:id` | ADMIN/MANAGER/RECEPTIONIST | Chi tiết thợ |
| PUT | `/staff/:id` | ADMIN/MANAGER | Cập nhật; `skills != null` thay toàn bộ kỹ năng |
| DELETE | `/staff/:id` | ADMIN/MANAGER | Soft delete (`active = false`) |
| GET | `/staff/:id/skills` | như GET `/staff/:id` | Danh sách kỹ năng |
| PUT | `/staff/:id/skills` | ADMIN/MANAGER | Body: `[{ "serviceId": 1, "level": "ADVANCED" }]` |
| GET | `/staff/:id/shifts?from=&to=` | ADMIN/MANAGER/RECEPTIONIST hoặc chính thợ | Ca làm |
| POST | `/staff/:id/shifts` | ADMIN/MANAGER | `{ "workDate", "startTime", "endTime" }`; chồng lấn → `409 SHIFT_OVERLAP` |
| DELETE | `/staff/:id/shifts/:shiftId` | ADMIN/MANAGER | Xoá ca |
| GET | `/staff/:id/time-off` | ADMIN/MANAGER/RECEPTIONIST hoặc chính thợ | Nghỉ phép |
| POST | `/staff/:id/time-off` | ADMIN/MANAGER hoặc chính thợ | `{ "startAt", "endAt", "reason"? }` |
| DELETE | `/staff/:id/time-off/:timeOffId` | ADMIN/MANAGER | Huỷ (status `CANCELLED`) |
| GET | `/staff/:id/bookings` | ADMIN/MANAGER/RECEPTIONIST hoặc chính thợ | Lịch của thợ |
| GET | `/staff/me` | NAIL_TECH (mọi role đã đăng nhập có hồ sơ thợ) | Hồ sơ thợ của mình |
| GET | `/staff/me/bookings` | NAIL_TECH | **Chỉ** lịch của chính mình (S1-07) |
| GET | `/staff/me/shifts` | NAIL_TECH | Ca của mình |
| GET/POST | `/staff/me/time-off` | NAIL_TECH | Xem/tự đăng ký nghỉ |

`staff` shape:
```json
{
  "id": 1,
  "displayName": "Minh",
  "color": "#E91E63",
  "active": true,
  "commissionRate": 0.4,
  "branchId": 1,
  "userId": null,                       // UUID tài khoản đăng nhập (optional)
  "skills": [
    { "serviceId": 1, "serviceName": "Maniküre", "duration": 45, "price": 28.0, "level": "ADVANCED" }
  ]
}
```
`level`: `BASIC` | `ADVANCED` | `EXPERT`. `Shift`: `{ id, staffId, workDate, startTime, endTime }`.
`TimeOff`: `{ id, staffId, startAt, endAt, reason, status }` với `status` = `ACTIVE` | `CANCELLED`.

> Seed sẵn 3 thợ (Minh/Linh/Hoa) có kỹ năng mọi dịch vụ + ca 09:00–18:00 Mon–Sat trong 14 ngày.
> Chủ nhật nghỉ (D5) → `/availability` trả rỗng.

> `GET /staff` **không public**. Staff picker phía khách dùng `/availability` (mỗi slot trả
> `staffId`/`staffName`) thay vì gọi `/staff`; endpoint này chỉ dành cho ADMIN/MANAGER/RECEPTIONIST.

## 6. Customers (admin)

### GET `/customers`
```json
// Response → data (không page = array; có page = PageResponse)
[{
  "id": "3f2c...-uuid",
  "name": "Anna Müller",
  "telefon": "017612345678",
  "email": "anna.m@email.de",
  "letzterBesuch": "10.04.2026",   // null nếu chưa có booking
  "besuche": 8,
  "noShowCount": 1                 // S2-05: số lần "nicht erschienen"
}]
```

## 7. Stats (admin)

### GET `/stats/dashboard`
```json
// Response → data
{
  "todayBookings": 12,
  "monthlyRevenue": 4850.0,
  "totalCustomers": 342,
  "topService": "Shellac / Gellack",
  "bookingsTrend": "+2",
  "revenueTrend": "+12,5%"
}
```
Doanh thu = tổng giá dịch vụ các booking trong tháng hiện tại (bỏ qua `storniert`);
trend so sánh hôm nay/hôm qua và tháng này/tháng trước.

Từ Sprint 5, endpoint nhận thêm query param tuỳ chọn `from`, `to`, `branchId` và trả thêm
doanh thu kỳ (net/VAT/gross/tip/commission), occupancy, no-show, retention + widget `tax`.
Chi tiết: [mục 11](#11-notification-reporting--multi-branch-sprint-5).

## 8. TSE / fiskaly (Sprint 3)

### GET `/tse/status`
Yêu cầu `ADMIN` hoặc `MANAGER`. Chỉ trả trạng thái vận hành, **không** trả API key/secret.

```json
// Response → data (2026-11-20: chưa đăng ký key fiskaly)
{
  "enabled": false,               // FISKALY_ENABLED
  "provider": "fiskaly",
  "environment": "SANDBOX",       // SANDBOX | PRODUCTION
  "implementation": "NOOP",       // NOOP khi tắt; FISKALY khi đã triển khai
  "credentialsPresent": false,    // đủ API key/TSS/client chưa
  "tssId": "",                    // đã mask, ví dụ "tss_***ef"
  "clientId": "",
  "timeoutMs": 3000
}
```

- `enabled=false`: checkout vẫn chạy bình thường, bỏ bước ký TSE (trạng thái `SKIPPED`).
- Bật `FISKALY_ENABLED=true` khi `FiskalyTseClient` chưa triển khai → app **fail-fast**
  (cố ý, tránh tưởng đã ký TSE).
- Thiết kế đầy đủ: [docs/tse/tse-design.md](docs/tse/tse-design.md).

---

### GET `/tse/transactions?status=PENDING&page=0&size=20`
`ADMIN`/`MANAGER`. Danh sách giao dịch TSE để đối soát. `status` nhận
`PENDING | SIGNED | FAILED | SKIPPED`; bỏ trống → tất cả, mới nhất trước.

### POST `/tse/transactions/{txId}/retry`
`ADMIN`/`MANAGER`. Retry đúng `tx_id` đã lưu (không tạo giao dịch mới). Dùng cho giao dịch
`PENDING` sau khi mạng/fiskaly ổn định. Trả `data` là giao dịch sau retry.

---

## 9. Billing / POS / Reports (Sprint 3)

> Tiền là số (EUR), không còn chuỗi format. Mọi endpoint dưới đây yêu cầu đăng nhập;
> role ghi trong từng mục. PDF/CSV/ZIP trả **file nhị phân**, không bọc envelope.

### POST `/invoices/checkout` (ADMIN, MANAGER, RECEPTIONIST)
Tạo hoá đơn từ booking thực tế + ghi nhận payment (split được). Header
`Idempotency-Key` tuỳ chọn: retry cùng key trả đúng hoá đơn cũ.

```json
// Request
{
  "bookingId": 42,
  "discountAmount": 5.00,
  "tipAmount": 10.00,
  "tipDistribution": [ { "staffId": 3, "amount": 10.00 } ],
  "payments": [
    { "method": "CASH", "amount": 30.00 },
    { "method": "CARD", "amount": 30.00 }
  ],
  "note": "Kulanz"
}
```

```json
// Response → data
{
  "id": "0b0a...-uuid",
  "invoiceNumber": "RE-2026-000001",
  "bookingId": 42,
  "status": "ISSUED",                 // ISSUED | PARTIALLY_REFUNDED | REFUNDED | STORNO
  "taxMode": "SMALL_BUSINESS",        // SMALL_BUSINESS (§19) | STANDARD_19
  "taxRate": 0.00,
  "serviceDate": "2026-11-29",
  "issuedAt": "2026-11-29T18:30:00",
  "netTotal": 55.00,
  "vatTotal": 0.00,
  "grossTotal": 55.00,
  "tipTotal": 10.00,
  "amountDue": 65.00,
  "paidTotal": 60.00,
  "refundedTotal": 0.00,
  "lines": [ { "position": 1, "lineType": "SERVICE", "description": "Maniküre",
               "quantity": 1, "netAmount": 55.00, "vatAmount": 0.00,
               "grossAmount": 55.00, "taxRate": 0.00 } ],
  "payments": [ { "id": "uuid", "method": "CASH", "amount": 30.00, "status": "COMPLETED" } ],
  "tips": [ { "staffId": 3, "kind": "STAFF", "amount": 8.00 },
            { "staffId": null, "kind": "HOUSE", "amount": 2.00 } ],
  "tseStatus": "SKIPPED"
}
```

Lỗi nghiệp vụ thường gặp:

| errorCode | HTTP | Khi nào |
|---|---|---|
| `PAYMENT_SPLIT_MISMATCH` | 400 | tổng payment ≠ `amountDue` |
| `TIP_DISTRIBUTION_MISMATCH` | 400 | tổng `tipDistribution` ≠ `tipAmount` |
| `BOOKING_NOT_PAYABLE` | 409 | booking đã huỷ/hết hạn hoặc đã có hoá đơn |
| `INVALID_AMOUNT` | 400 | số tiền ≤ 0 / sai định dạng |

### GET `/invoices` (ADMIN, MANAGER, RECEPTIONIST)
Query: `status`, `bookingId`, `from`, `to` (`YYYY-MM-DD`), `invoiceNumber`, `page`, `size`.
Trả `PageResponse<Invoice>`.

### GET `/invoices/{id}` · GET `/invoices/booking/{bookingId}`
Chi tiết một hoá đơn / tất cả hoá đơn (kể cả Storno) của booking.

### POST `/invoices/{id}/storno` (ADMIN, MANAGER)
```json
{ "reason": "Falsche Rechnung" }
```
Tạo hoá đơn âm mới tham chiếu hoá đơn gốc, hoàn toàn bộ payment còn lại; hoá đơn gốc
chuyển `STORNO`. Không sửa/xoá chứng từ gốc (GoBD).

### GET `/invoices/{id}/pdf` (ADMIN, MANAGER, RECEPTIONIST, USER)
Trả `application/pdf` (`Content-Disposition: attachment`), đủ Pflichtangaben §14 UStG,
ghi chú §19 nếu áp dụng, thông tin TSE + QR payload khi có.

### GET `/payments` (ADMIN, MANAGER, RECEPTIONIST)
Query: `invoiceId`, `cashSessionId`, `page`, `size`. Trả `PageResponse<Payment>`.

### POST `/payments/{id}/refund` (ADMIN, MANAGER, RECEPTIONIST)
```json
{ "amount": 10.00, "reason": "Kulanz" }
```
Hoàn một phần/toàn bộ payment. Hoá đơn chuyển `PARTIALLY_REFUNDED` hoặc `REFUNDED`.

### Tip — `/tips` (S3-06, D15)
| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/tips/invoice/{invoiceId}` | ADMIN/MANAGER/RECEPTIONIST | phân bổ tip của hoá đơn |
| GET | `/tips?from=&to=` | ADMIN/MANAGER | phân bổ tip theo kỳ |
| POST | `/tips/payouts` | ADMIN/MANAGER | chi trả tip (`{staffId, amount, note}`) |
| GET | `/tips/payouts?page=&size=` | ADMIN/MANAGER | lịch sử chi trả |

Tip **không chịu VAT**, **không cộng loyalty**; chia 80% thợ / 20% house.

### Ca quỹ / Kassenbuch — `/cash-sessions` (S3-07)
| Method | Path | Role | Mô tả |
|---|---|---|---|
| POST | `/cash-sessions/open` | ADMIN/MANAGER/RECEPTIONIST | mở ca (`openingFloat`, `note?`) |
| GET | `/cash-sessions/current?branchId=` | ADMIN/MANAGER/RECEPTIONIST | ca đang mở |
| GET | `/cash-sessions?status=&from=&to=&page=&size=` | ADMIN/MANAGER/RECEPTIONIST | danh sách ca |
| GET | `/cash-sessions/{id}` | ADMIN/MANAGER/RECEPTIONIST | chi tiết + movements + Z-report |
| GET | `/cash-sessions/{id}/movements` | ADMIN/MANAGER/RECEPTIONIST | bút toán quỹ |
| POST | `/cash-sessions/{id}/movements` | ADMIN/MANAGER/RECEPTIONIST | nộp/rút tiền mặt |
| POST | `/cash-sessions/{id}/close` | ADMIN/MANAGER | đóng ca + tạo Z-report |

```json
// POST /cash-sessions/{id}/close
{ "countedCash": 125.50, "note": "Kassensturz" }
```
Response `data` có `status: "CLOSED"`, `zReportNumber`, `difference` và `zReport`
(`reportNumber`, `invoiceCount`, `netTotal`, `vatTotal`, `grossTotal`, `cashTotal`, ...).

### Cọc — `/deposits` (S3-03, D4)
| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/deposits/policy` | ADMIN/MANAGER | chính sách cọc hiện tại |
| PUT | `/deposits/policy` | ADMIN | `{enabled, percent}` |
| POST | `/deposits` | ADMIN/MANAGER/RECEPTIONIST | ghi nhận cọc (`bookingId`, `amount?`, `method?`) |
| GET | `/deposits?bookingId=&page=&size=` | ADMIN/MANAGER/RECEPTIONIST | danh sách |
| GET | `/deposits/{id}` · `/deposits/booking/{bookingId}` | ADMIN/MANAGER/RECEPTIONIST | chi tiết |
| POST | `/deposits/{id}/refund` | ADMIN/MANAGER | hoàn cọc (`reason` bắt buộc) |
| POST | `/deposits/{id}/cancel` | ADMIN/MANAGER | huỷ ghi nhận cọc |

MVP dùng `ManualPaymentGateway` (tiền mặt/chuyển khoản đã nhận); Stripe có thể thêm
implementation mới mà không đổi service.

### Báo cáo — `/reports` (S3-08/11)
| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/reports/vat?year=&month=` | ADMIN/MANAGER | tổng net/VAT/gross + tách theo mức thuế |
| GET | `/reports/commission?from=&to=` | ADMIN/MANAGER | doanh thu dịch vụ/hoa hồng/tip theo thợ |
| GET | `/reports/z?date=` | ADMIN/MANAGER | các Z-report trong ngày |
| GET | `/reports/datev?year=&month=` | ADMIN/MANAGER | CSV CP1252 (**DRAFT**) |
| GET | `/reports/dsfinvk?year=&month=` | ADMIN/MANAGER | ZIP UTF-8 (**DRAFT**) |

> `datev` và `dsfinvk` trả file; header `Content-Disposition` có tên file.
> **Chưa dùng để nộp cơ quan thuế** cho tới khi Steuerberater xác nhận format/version.

### Cấu hình thuế — `/tax-config` (S3-04, D16)
| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/tax-config` | ADMIN/MANAGER | cấu hình hiệu lực |
| GET | `/tax-config/history` | ADMIN/MANAGER | lịch sử |
| PUT | `/tax-config` | ADMIN | `{"taxMode":"STANDARD_19"}` hoặc `SMALL_BUSINESS` |

Đổi cấu hình chỉ ảnh hưởng hoá đơn mới; hoá đơn cũ giữ snapshot thuế.

## 10. Loyalty / QR / Voucher / Review / Referral (Sprint 4)

> Điểm là số nguyên; tiền là số (EUR). Mọi endpoint yêu cầu đăng nhập trừ khi ghi
> `public`. Response vẫn bọc envelope `{code, message, data}`; endpoint tạo mới trả
> HTTP `200` với `$.code = 201`. Lỗi trả `errorCode` + HTTP status tương ứng.

### Checkout có voucher / điểm

`POST /invoices/checkout` nhận thêm hai field tuỳ chọn (contract cũ không đổi):

```json
{
  "bookingId": 42,
  "serviceDate": "2026-11-19",
  "items": [ { "description": "Maniküre", "unitPriceGross": 100.00, "quantity": 1 } ],
  "voucherCode": "WELCOME10",
  "redeemPoints": 100,
  "payments": [ { "method": "CARD", "amount": 90.00 } ]
}
```

Thứ tự áp dụng: **voucher → điểm → cọc**; tip không chịu VAT và không cộng điểm;
điểm được cộng trên net service sau giảm giá (không gồm tip/VAT/voucher).

Response hoá đơn có thêm snapshot loyalty:

```json
{
  "loyaltyCustomerId": "uuid-khach",
  "loyaltyTier": "SILVER",
  "voucherCode": "WELCOME10",
  "voucherDiscount": 10.00,
  "pointsRedeemed": 100,
  "pointsDiscount": 5.00,
  "pointsEarned": 9,
  "pointsReversed": 0,
  "redeemRestored": 0
}
```

| errorCode | HTTP | Khi nào |
|---|---|---|
| `LOYALTY_REDEEM_EXCEEDS_CAP` | 400 | số điểm đổi vượt % cap của hạng / vượt số dư |
| `LOYALTY_MIN_REDEEM` | 400 | đổi dưới mức tối thiểu (10 điểm) |
| `VOUCHER_NOT_FOUND` | 404 | mã không tồn tại |
| `VOUCHER_EXPIRED` | 409 | voucher hết hạn (kể cả hết hạn giữa lúc checkout) |
| `VOUCHER_USAGE_LIMIT` | 409 | hết lượt dùng / vượt giới hạn mỗi khách |
| `VOUCHER_MIN_SPEND` | 400 | chưa đạt giá trị tối thiểu |
| `VOUCHER_NOT_STACKABLE` | 400 | voucher không cho cộng với giảm giá thủ công |

### Loyalty — khách hàng

| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/loyalty/me` | USER | ví điểm + hạng + quyền lợi |
| GET | `/loyalty/me/transactions?page=&size=` | USER | ledger điểm |
| GET | `/loyalty/me/benefits` | USER | quyền lợi hạng còn lại trong kỳ |
| POST | `/loyalty/me/birthday` | USER | nhận thưởng sinh nhật (idempotent theo năm) |
| GET | `/loyalty/me/qr` | USER | cấp QR tích điểm |

```json
// GET /loyalty/me → data
{
  "accountId": "uuid",
  "customerId": "uuid",
  "balance": 130,
  "lifetimePoints": 130,
  "tier": "GOLD",
  "rollingSpend12m": 420.00,
  "nextTier": "PLATINUM",
  "spendToNextTier": 380.00,
  "pointValue": 0.05,
  "maxRedeemPercent": 15.00,
  "expiryMonths": 12,
  "benefits": {
    "birthdayBonusPoints": 50,
    "birthdayAvailable": true,
    "lateReschedulesRemaining": 1,
    "freeAddonsRemaining": 0
  }
}
```

```json
// GET /loyalty/me/qr → data
{
  "token": "base64url-32-bytes",
  "customerId": "uuid",
  "expiresAt": "2026-12-01T18:35:00"
}
```

QR lưu **SHA-256** trong DB, TTL **5 phút**, dùng **1 lần**. Token chỉ hiển thị một lần.

### Loyalty — lễ tân / quản lý

| Method | Path | Role | Mô tả |
|---|---|---|---|
| POST | `/loyalty/scan` | ADMIN/MANAGER/RECEPTIONIST | scan QR gắn booking, cộng điểm |
| GET | `/loyalty/customers/{customerId}` | ADMIN/MANAGER/RECEPTIONIST | ví điểm của khách |
| POST | `/loyalty/customers/{customerId}/redeem-preview` | ADMIN/MANAGER/RECEPTIONIST | xem trước điểm đổi được (không trừ) |
| POST | `/loyalty/customers/{customerId}/benefits/free-addon` | ADMIN/MANAGER/RECEPTIONIST | tiêu 1 free add-on (Platinum) |
| GET | `/loyalty/accounts?page=&size=` | ADMIN/MANAGER | danh sách ví điểm |
| GET | `/loyalty/liability` | ADMIN/MANAGER | nợ điểm phải trả |
| GET | `/loyalty/config` | ADMIN/MANAGER | cấu hình hiện hành |
| GET | `/loyalty/config/history` | ADMIN | lịch sử cấu hình |
| PUT | `/loyalty/config` | ADMIN | tạo cấu hình mới (không cần deploy) |
| POST | `/loyalty/admin/expire` | ADMIN/MANAGER | chạy job hết hạn điểm |
| POST | `/loyalty/admin/tier-refresh` | ADMIN | xét lại hạng toàn bộ khách |
| POST | `/loyalty/admin/birthday-run` | ADMIN | tặng sinh nhật cho khách trong tháng |

```json
// POST /loyalty/scan
{ "qrToken": "base64url-32-bytes", "bookingId": 42 }
```

```json
// response → data
{
  "bookingId": 42,
  "customerId": "uuid",
  "pointsEarned": 10,
  "balance": 140,
  "tier": "GOLD",
  "alreadyApplied": false,
  "appliedAt": "2026-12-01T18:32:10"
}
```

Scan **idempotent theo `bookingId`**: scan lại cùng booking trả `alreadyApplied=true`
và không cộng thêm điểm. QR hết hạn / đã dùng / booking chưa có hoá đơn → `409`.

### Voucher — `/vouchers`

| Method | Path | Role | Mô tả |
|---|---|---|---|
| POST | `/vouchers` | ADMIN/MANAGER | tạo voucher (envelope `code=201`) |
| GET | `/vouchers?active=&code=&page=&size=` | ADMIN/MANAGER/RECEPTIONIST | danh sách |
| GET | `/vouchers/{id}` | ADMIN/MANAGER/RECEPTIONIST | chi tiết |
| PUT | `/vouchers/{id}` | ADMIN/MANAGER | cập nhật |
| DELETE | `/vouchers/{id}` | ADMIN/MANAGER | ngừng voucher (soft delete) |
| GET | `/vouchers/{id}/redemptions?page=&size=` | ADMIN/MANAGER | lịch sử dùng |
| POST | `/vouchers/validate` | ADMIN/MANAGER/RECEPTIONIST | kiểm tra, **không** tiêu lượt |

```json
// POST /vouchers
{
  "code": "WELCOME10",
  "description": "10% cho khách mới",
  "type": "PERCENT",
  "value": 10.00,
  "minSpend": 20.00,
  "maxUses": 100,
  "perCustomerLimit": 1,
  "startAt": "2026-12-01T00:00:00",
  "endAt": "2026-12-31T23:59:59",
  "stackingAllowed": false,
  "active": true
}
```

`type` = `PERCENT` | `FIXED`. `stackingAllowed=false` chặn giảm giá thủ công khi dùng
voucher. Mỗi checkout chỉ dùng **1 voucher**; unique `(voucher_id, booking_id)`.

### Review — `/reviews`

| Method | Path | Role | Mô tả |
|---|---|---|---|
| POST | `/reviews` | USER | tạo review cho booking `COMPLETED` (envelope `code=201`) |
| GET | `/reviews?status=&staffId=&page=&size=` | public | review, mặc định `APPROVED` |
| GET | `/reviews/{id}` | public | chi tiết review |
| GET | `/reviews/my` | USER | review của tôi |
| GET | `/reviews/booking/{bookingId}/eligibility` | USER | booking có được review không |
| GET | `/reviews/staff/{staffId}?page=&size=` | public | review APPROVED của thợ |
| POST | `/reviews/{id}/moderate` | ADMIN/MANAGER | duyệt / từ chối |
| POST | `/reviews/{id}/reply` | ADMIN/MANAGER | trả lời review đã duyệt |

```json
// POST /reviews
{ "bookingId": 42, "rating": 5, "content": "Super Service!" }
```

```json
// POST /reviews/{id}/moderate
{ "status": "APPROVED", "note": "OK" }
```

Chỉ booking `COMPLETED` của chính khách, **1 review/booking** (unique `booking_id`).
Moderation `PENDING → APPROVED | REJECTED`; chỉ `APPROVED` hiển thị công khai.
Lỗi: `REVIEW_BOOKING_NOT_COMPLETED` (409), `REVIEW_ALREADY_EXISTS` (409),
`REVIEW_NOT_PENDING` (409).

### Referral — `/referrals`

| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/referrals/my-code` | USER | mã giới thiệu của tôi (tạo nếu chưa có) |
| GET | `/referrals/my` | USER | các referral tôi đã tạo |
| POST | `/referrals/redeem` | USER | nhập mã của người khác |
| GET | `/referrals?page=&size=` | ADMIN/MANAGER | danh sách |
| GET | `/referrals/{id}` | ADMIN/MANAGER | chi tiết |

```json
// POST /referrals/redeem
{ "code": "REF-A1B2C3" }
```

Chống self-referral (`REFERRAL_SELF`, 400), 1 lần/khách, mã đã dùng → `409`.
Thưởng **50 điểm mỗi phía** sau dịch vụ đầu tiên của người được giới thiệu
(idempotent theo `referralId`). Welcome bonus **20 điểm** khi mở ví lần đầu.

## 11. Notification, Reporting & Multi-branch (Sprint 5)

### Chi nhánh — `/branches` (S5-05)

| Method | Path | Quyền | Mô tả |
|---|---|---|---|
| GET | `/branches?includeInactive=false` | public | danh sách chi nhánh |
| GET | `/branches/default` | public | chi nhánh active đầu tiên |
| GET | `/branches/{id}` | public | chi tiết |
| POST | `/branches` | ADMIN | tạo chi nhánh |
| PUT | `/branches/{id}` | ADMIN | cập nhật chi nhánh |

```json
// POST /branches
{
  "name": "TT Nails Berlin-Mitte",
  "timezone": "Europe/Berlin",
  "openTime": "09:00",
  "closeTime": "18:00",
  "slotStepMinutes": 30,
  "bufferMinutes": 10,
  "phone": "+49 30 1234567",
  "address": "Musterstraße 1, 10115 Berlin",
  "active": true
}
```

`GET /availability` nhận thêm `branchId` (tuỳ chọn). Không truyền = chi nhánh active đầu tiên
(giữ tương thích cũ). `POST /bookings` nhận thêm `branchId` (tuỳ chọn); booking legacy
`branch_id NULL` được báo cáo qua `staff.branch_id`.

### Báo cáo vận hành — `/reports/*` (S5-03)

Giữ nguyên `/reports/vat`, `/reports/commission`, `/reports/datev`, `/reports/dsfinvk` của S3.

| Method | Path | Quyền | Mô tả |
|---|---|---|---|
| GET | `/reports/revenue?from=&to=&branchId=&groupBy=day\|staff\|service` | ADMIN/MANAGER | doanh thu |
| GET | `/reports/occupancy?from=&to=&branchId=` | ADMIN/MANAGER | tỷ lệ lấp đầy |
| GET | `/reports/no-show?from=&to=&branchId=` | ADMIN/MANAGER | no-show/huỷ |
| GET | `/reports/retention?from=&to=&branchId=` | ADMIN/MANAGER | khách mới/quay lại |
| GET | `/reports/export?type=revenue\|occupancy\|no-show\|retention&from=&to=&branchId=&groupBy=` | ADMIN/MANAGER | CSV |

```json
// GET /reports/revenue?from=2026-12-01&to=2026-12-31&groupBy=staff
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
    "invoiceCount": 24,
    "rows": [
      { "key": "3", "label": "Minh", "net": 650.00, "vat": 0.00,
        "gross": 650.00, "tip": 40.00, "commission": 65.00, "invoiceCount": 12 }
    ]
  }
}
```

CSV dùng dấu `;` + UTF-8 BOM (mở trực tiếp bằng Excel Đức). Cột revenue:
`group;label;net;vat;gross;tip;commission;invoiceCount` + dòng `TOTAL`.

### Dashboard — `GET /stats/dashboard` (S5-04)

Query param tuỳ chọn: `from`, `to` (mặc định đầu tháng → hôm nay), `branchId`.

Field cũ giữ nguyên: `todayBookings`, `monthlyRevenue`, `totalCustomers`, `topService`,
`bookingsTrend`, `revenueTrend`. Field mới:

```json
{
  "from": "2026-12-01",
  "to": "2026-12-31",
  "branchId": 1,
  "branchName": "TT Nails",
  "periodBookings": 42,
  "completedBookings": 35,
  "cancelledBookings": 3,
  "noShowBookings": 1,
  "netRevenue": 1250.00,
  "vatTotal": 0.00,
  "grossRevenue": 1250.00,
  "tipTotal": 80.00,
  "discountTotal": 20.00,
  "commissionTotal": 125.00,
  "invoiceCount": 24,
  "occupancyPercent": 63.5,
  "noShowRate": 2.38,
  "cancellationRate": 7.14,
  "retentionRate": 41.2,
  "repeatRate": 28.6,
  "tax": {
    "taxMode": "SMALL_BUSINESS",
    "taxRate": 0.00,
    "net": 1250.00,
    "vat": 0.00,
    "gross": 1250.00,
    "invoiceCount": 24,
    "note": "Keine Umsatzsteuer gemäß §19 UStG"
  }
}
```

### Thông báo — `/notifications` (S5-01)

| Method | Path | Quyền | Mô tả |
|---|---|---|---|
| GET | `/notifications?status=PENDING\|RETRY\|SENT\|DEAD&page=&size=` | ADMIN/MANAGER | danh sách outbox |
| GET | `/notifications/{id}` | ADMIN/MANAGER | chi tiết |
| POST | `/notifications/{id}/resend` | ADMIN/MANAGER | reset về `PENDING`, attempts = 0 |
| POST | `/notifications/process` | ADMIN/MANAGER | chạy worker gửi ngay |

> Kênh gửi chọn bằng biến môi trường, không cần đổi API:
> `NOTIFICATION_EMAIL_PROVIDER=LOG|SMTP`, `NOTIFICATION_SMS_PROVIDER=LOG|TWILIO`.
> Mặc định `LOG` (không gọi dịch vụ ngoài). Chi tiết cấu hình:
> [`docs/sprint5/handover-frontend.md`](docs/sprint5/handover-frontend.md) mục 6.

```json
// GET /notifications?status=PENDING
{
  "code": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0",
        "branchId": 1,
        "channel": "EMAIL",
        "templateCode": "BOOKING_CREATED",
        "locale": "de",
        "recipient": "anna@test.de",
        "subject": "Ihr Termin bei TT Nails",
        "eventType": "BOOKING_CREATED",
        "referenceKey": "BOOKING:42:CREATED:EMAIL",
        "status": "PENDING",
        "attempts": 0,
        "maxAttempts": 5,
        "nextAttemptAt": "2026-12-01T10:00:00"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1,
    "first": true,
    "last": true
  }
}
```

Sự kiện: booking created/confirmed/cancelled/rescheduled, reminder 24h/2h, points earned,
review request. Retry exponential **1/2/4/8/16 phút** (cap 60), hết `maxAttempts` → `DEAD`.
Reference key idempotency:

```
BOOKING:<id>:CREATED|CONFIRMED|CANCELLED|REVIEW|REMINDER24|REMINDER2:<CHANNEL>
BOOKING:<id>:RESCHEDULED:<yyyyMMddHHmm>:<CHANNEL>
INVOICE:<uuid>:POINTS:<CHANNEL>
```

## Endpoint cũ

- `POST /auth/introspect|refresh|logout` — vẫn dùng được.
- `/users` CRUD (ADMIN) — vẫn dùng được; **GET `/users` đã đổi sang DTO + phân trang**
  (không còn trả entity/password/roles). S1: `POST /users` yêu cầu ADMIN (không còn public).
- `/booking/**` — **@Deprecated**, chỉ giữ 1 sprint để tương thích Postman.
  Frontend mới dùng `/bookings/**`. S1 đã đưa các endpoint này qua **cùng luồng**
  availability/locking nên booking legacy vẫn có `staff_id`, `start_at`, `end_at`,
  `buffer_end_at` và snapshot giá.
- `GET /bookings/availability` — **@Deprecated**, dùng `GET /availability`.

## Chạy thử

```bash
docker compose up --build     # Flyway V1..V7 tự migrate; PostgreSQL có healthcheck
# hoặc local: ./mvnw spring-boot:run (cần PostgreSQL + biến JWT_SECRET_KEY)
# login nhanh:
curl -X POST http://localhost:8080/auth/login -H "Content-Type: application/json" \
  -d '{"emailOrPhone":"admin@gmail.com","password":"<ADMIN_PASSWORD>"}'

# xem slot 2 dịch vụ liên tiếp (60' + 45'):
curl "http://localhost:8080/availability?date=2026-11-20&serviceIds=2,1"

# đặt lịch có Idempotency-Key:
curl -X POST http://localhost:8080/bookings -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"serviceId":2,"date":"2026-11-25","time":"09:00","name":"Anna Müller",
       "phone":"0176 12345678","email":"anna@test.de"}'
```

## Test tự động

- `AvailabilityEngineTest` — **42 unit test** cho engine (buffer, ca gãy, nghỉ phép, skill,
  timezone, cutoff, grid slot, multi-service, biên thời gian).
- `AvailabilityApiTest` — 10 test API `/availability` (public, filter thợ, nghỉ phép,
  booking đã có, Chủ nhật, lỗi tham số).
- `StaffApiTest` — 10 test CRUD thợ/kỹ năng/ca/nghỉ phép + chặn chồng lấn.
- `BookingFlowTest` — 7 test luồng đặt lịch S1 (2 dịch vụ liên tiếp 60'+45', snapshot giá,
  chặn trùng giờ, fail do thiếu skill, auto-assign).
- `RbacMatrixTest` — 7 test ma trận phân quyền (thợ chỉ thấy lịch mình,
  RECEPTIONIST chỉ đọc, MANAGER không quản trị user, anonymous rules).
- `BookingConcurrencyTest` — **Testcontainers PostgreSQL**: 20 thread cùng thợ + cùng slot →
  đúng 1 thành công / 19 `SLOT_TAKEN`; nhiều thợ → số thành công = số thợ; multi-service
  giữ đủ `buffer_end`.
- `ApiContractSmokeTest` / `ErrorContractTest` — contract cũ (register → booking → cancel → 401/403).
- `FlywayMigrationTest` — chạy V1+V2+V3 trên DB trống (H2 MODE=PostgreSQL), seed branch.
- **Sprint 2:**
  - `Sprint2BookingPolicyTest` (10) — status/history/terminal, cancel free/late, reschedule
    cutoff + version, check-in sớm, no-show override + chặn no-show.
  - `GuestLookupTest` (6) — OTP 2 bước, không lộ dữ liệu, rate limit, giới hạn lần nhập.
  - `IdempotencyTest` (3) — replay, conflict payload, không key.
  - `WaitlistTest` (3) — chống trùng, notify khi giải phóng slot, phân quyền.
  - `Sprint2AdminApiTest` (3) — audit log + RBAC, paging/filter/sort.
- **Sprint 3:**
  - `TseStatusTest` (6) — `GET /tse/status` RBAC, no-op khi tắt TSE, mask id, không lộ secret.
  - `FiskalyTseClientTest` (4) — fake HTTP server: auth/cache, PATCH, retry 5xx, 409 → GET.
  - `Sprint3BillingTest` (14) — checkout/split/idempotency, tip, refund, Storno, Z-report,
    VAT/commission, DATEV, DSFinV-K, PDF, deposit, tax engine, cấp số 20 thread.
  - `FlywayMigrationTest` — chạy V1→V4 trên DB trống (H2 MODE=PostgreSQL).
- **Sprint 4:** `Sprint4LoyaltyTest` (12) — ledger, QR, redeem/refund, tier, benefit,
  voucher, review, referral, expiry FIFO.
- **Sprint 5:** `Sprint5NotificationReportingTest` (17) — outbox/retry/DEAD/resend,
  template fallback, reminder 24h/2h, revenue/occupancy/no-show/retention, CSV BOM,
  dashboard filter + widget thuế, branch API + timezone, notification admin.
  `FlywayMigrationTest` chạy V1→V6 trên DB trống.

Chạy: `./mvnw verify` (H2 cho test thường; `BookingConcurrencyTest` cần Docker).
Trên Windows + Docker Desktop, nếu Testcontainers không tìm thấy daemon, thêm vào
`%USERPROFILE%\.testcontainers.properties`:

```properties
docker.client.strategy=org.testcontainers.dockerclient.EnvironmentAndSystemPropertyClientProviderStrategy
docker.host=npipe:////./pipe/dockerDesktopLinuxEngine
```

hoặc đặt biến môi trường `DOCKER_HOST=npipe:////./pipe/dockerDesktopLinuxEngine`.
