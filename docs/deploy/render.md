# Deploy backend lên Render

Hướng dẫn deploy `booking-service` (Spring Boot + MySQL 8) lên **Render** dạng Docker,
cấu hình CORS cho frontend đã deploy trên **Vercel**, rồi chạy smoke test.

- Blueprint: [`render.yaml`](../../render.yaml)
- Dockerfile: [`Dockerfile`](../../Dockerfile)
- Contract frontend: [`openapi.yaml`](../../openapi.yaml), [`API-ENDPOINTS.md`](../../API-ENDPOINTS.md)
- Biến môi trường mẫu: [`.env.example`](../../.env.example)

---

## 0. Yêu cầu trước khi deploy

| Thứ cần | Ghi chú |
|---|---|
| Repo trên GitHub/GitLab (private cũng được) | Render deploy từ nhánh `master` |
| MySQL 8 bên ngoài | Render **không** có managed MySQL → dùng Aiven / Railway / PlanetScale (MySQL-compatible) |
| Domain Vercel | Domain production, ví dụ `https://ttnails.vercel.app` |
| `JWT_SECRET_KEY` | ≥ **64 byte** (HS512). App fail-fast nếu thiếu/ngắn |
| `ADMIN_PASSWORD` | Mật khẩu admin seed lần đầu |

> Render free: web service **spin down sau ~15 phút** không có traffic; request đầu tiên
> sau đó mất 30–60s (cold start). DB phải là dịch vụ ngoài — DB free của Render cũng
> spin down và **không phải MySQL**.

---

## 1. Tạo MySQL 8 (ví dụ Aiven)

1. Tạo service **MySQL 8** ở region gần Đức (Aiven `google-europe-west3` / `aws-eu-central-1`).
2. Tạo database `ttnails` và user ứng dụng (không dùng user admin của Aiven).
3. Lấy connection string và thêm tham số cho MySQL Connector/J:

```
jdbc:mysql://HOST:PORT/ttnails?sslMode=REQUIRED&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8
```

- `sslMode=REQUIRED`: Aiven/Railway bắt buộc TLS.
- `allowPublicKeyRetrieval=true`: cần cho `caching_sha2_password` khi không có keystore.
- `serverTimezone=UTC`: khớp `spring.jpa.properties.hibernate.jdbc.time_zone=UTC`.
- Aiven có thể yêu cầu CA cert; nếu vậy thêm `&sslMode=VERIFY_CA` và mount CA, hoặc tạm
  dùng `REQUIRED` cho MVP.

Tạo user có quyền trên schema (Flyway cần `CREATE`, `ALTER`, `INDEX`, `DROP` — **không**
dùng user chỉ có `SELECT/INSERT/UPDATE/DELETE`):

```sql
CREATE DATABASE IF NOT EXISTS ttnails CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'ttnails_app'@'%' IDENTIFIED BY '<strong-password>';
GRANT ALL PRIVILEGES ON ttnails.* TO 'ttnails_app'@'%';
FLUSH PRIVILEGES;
```

Flyway sẽ tự chạy `V1` → `V7` ở lần boot đầu tiên (`spring.flyway.enabled=true`,
`ddl-auto=none`).

---

## 2. Sinh `JWT_SECRET_KEY`

```bash
openssl rand -base64 64 | tr -d '\n'
```

PowerShell:

```powershell
[Convert]::ToBase64String((1..64 | ForEach-Object { Get-Random -Maximum 256 }))
```

- Chuỗi base64 64 byte ≈ 88 ký tự → thoả `>= 64 bytes`.
- **Không** commit giá trị này, không dùng lại secret dev.
- Đổi secret = mọi token cũ mất hiệu lực (user phải login lại) — chấp nhận được khi rotate.

---

## 3. Deploy trên Render

### Cách A — Blueprint (khuyến nghị)

1. Push code lên GitHub (nhánh `master`).
2. Render Dashboard → **New → Blueprint** → chọn repo.
3. Render đọc `render.yaml`, tạo web service `ttnails-booking-api` (Docker, free, Frankfurt).
4. Render hỏi các biến `sync: false` → điền:

| Biến | Giá trị |
|---|---|
| `JWT_SECRET_KEY` | output bước 2 |
| `SPRING_DATASOURCE_URL` | JDBC URL bước 1 |
| `SPRING_DATASOURCE_USERNAME` | user DB |
| `SPRING_DATASOURCE_PASSWORD` | password DB |
| `ADMIN_PASSWORD` | mật khẩu admin mạnh |
| `APP_CORS_ALLOWED_ORIGINS` | `https://<domain-vercel>,https://*.vercel.app` |

5. **Apply** → Render build Docker image và deploy lần đầu (~5–8 phút).

### Cách B — Tạo web service thủ công

1. **New → Web Service** → chọn repo.
2. **Language: Docker**, Dockerfile path `./Dockerfile`, branch `master`.
3. Region **Frankfurt**, Instance **Free**.
4. Health check path: `/actuator/health`.
5. Thêm toàn bộ biến ở bảng trên (mục **Environment**) + các biến không bí mật:

```
SPRING_JPA_HIBERNATE_DDL_AUTO=none
SPRING_FLYWAY_ENABLED=true
HEALTH_SHOW_DETAILS=never
DB_POOL_SIZE=5
FISKALY_ENABLED=false
```

> **Không** set `PORT` — Render tự inject, `application.properties` đọc `${PORT}`.
> Nếu set tay `SERVER_PORT` cũng không sao: `${PORT:${SERVER_PORT:8080}}` ưu tiên `PORT`.

---

## 4. CORS cho Vercel

Backend dùng `setAllowedOriginPatterns` nên hỗ trợ wildcard (Vercel preview đổi domain
mỗi lần deploy):

```
APP_CORS_ALLOWED_ORIGINS=https://ttnails.vercel.app,https://*.vercel.app
```

- Phân tách bằng **dấu phẩy**, không khoảng trắng cũng được (backend trim).
- `https://*.vercel.app` khớp `https://ttnails-git-feat-abc.vercel.app` nhưng **không**
  khớp `https://evil-vercel.app` (pattern phải khớp toàn bộ host).
- Dùng `allowCredentials=true` → **không** được dùng `*` làm origin; pattern ở trên là hợp lệ.
- Response đã expose `Content-Disposition` để frontend tải CSV báo cáo.
- Preflight cache 3600s (`Access-Control-Max-Age`).
- Local dev mặc định đã có `http://localhost:3000`, `http://localhost:5173`,
  `http://127.0.0.1:3000/5173`.

Nếu frontend gọi API từ trình duyệt và thấy lỗi CORS:

1. Mở DevTools → Network → request bị chặn → xem header `Origin` thực tế.
2. So khớp tuyệt đối với danh sách (scheme + host + port; **không** có dấu `/` cuối).
3. Sửa env trên Render → **Save** → Render tự redeploy.

---

## 5. Smoke test sau deploy

Đặt `BASE=https://<service>.onrender.com`.

### 5.1 Health

```bash
curl -i "$BASE/actuator/health"
# HTTP/1.1 200
# {"status":"UP"}
```

Lần đầu sau cold start có thể chậm 30–60s; Render healthcheck có `start-period` 90s.

### 5.2 CORS preflight (giả lập trình duyệt)

```bash
curl -i -X OPTIONS "$BASE/bookings" \
  -H "Origin: https://ttnails.vercel.app" \
  -H "Access-Control-Request-Method: POST" \
  -H "Access-Control-Request-Headers: authorization,content-type"
```

Kỳ vọng:

```
HTTP/1.1 200
Access-Control-Allow-Origin: https://ttnails.vercel.app
Access-Control-Allow-Credentials: true
Access-Control-Allow-Methods: GET,POST,PUT,PATCH,DELETE,OPTIONS
Access-Control-Max-Age: 3600
```

Origin lạ phải trả **403** và **không** có `Access-Control-Allow-Origin`:

```bash
curl -i -X OPTIONS "$BASE/bookings" \
  -H "Origin: https://evil.example.com" \
  -H "Access-Control-Request-Method: POST"
```

### 5.3 Public API

```bash
curl -s "$BASE/services" | head -c 400
curl -s "$BASE/availability?date=2026-12-15&serviceId=1" | head -c 400
curl -s "$BASE/branches" | head -c 400
```

Envelope HTTP 200 + `{"code":200,...}`.

### 5.4 Login admin + booking

```bash
curl -s -X POST "$BASE/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"emailOrPhone":"admin@gmail.com","password":"<ADMIN_PASSWORD>"}'
```

- 200 → lấy `data.token`.
- 401 → sai mật khẩu, hoặc DB đã có admin từ trước với mật khẩu khác
  (`ADMIN_PASSWORD` chỉ dùng khi seed lần đầu; admin mặc định là `admin@gmail.com`).

Đặt thử 1 booking rồi huỷ, đặt lại **đúng slot đó** để xác nhận V7 hoạt động:

```bash
# 1) tạo
curl -s -X POST "$BASE/bookings" -H "Content-Type: application/json" \
  -d '{"serviceId":1,"staffId":1,"date":"2026-12-15","time":"09:00",
       "name":"Smoke Test","phone":"017612345678","email":"smoke@example.com"}'

# 2) huỷ (dùng token admin)
curl -s -X PATCH "$BASE/bookings/<id>/cancel" -H "Authorization: Bearer <token>"

# 3) đặt lại đúng 09:00 → phải 200, không còn 409 DATA_INTEGRITY_VIOLATION
```

### 5.5 Swagger / OpenAPI

```bash
curl -s "$BASE/v3/api-docs" | head -c 200
```

`/swagger-ui.html` mở được trên trình duyệt nếu `SPRINGDOC_ENABLED=true`.

---

## 6. Biến môi trường production

| Biến | Bắt buộc | Ghi chú |
|---|---|---|
| `JWT_SECRET_KEY` | ✅ | ≥ 64 byte, fail-fast nếu thiếu/ngắn |
| `SPRING_DATASOURCE_URL` | ✅ | MySQL 8, `sslMode=REQUIRED` |
| `SPRING_DATASOURCE_USERNAME` | ✅ | |
| `SPRING_DATASOURCE_PASSWORD` | ✅ | |
| `ADMIN_PASSWORD` | ✅ | Chỉ dùng lần seed đầu |
| `APP_CORS_ALLOWED_ORIGINS` | ✅ | Domain Vercel (+ `https://*.vercel.app`) |
| `SPRING_JPA_HIBERNATE_DDL_AUTO` | | `none` |
| `SPRING_FLYWAY_ENABLED` | | `true` |
| `DB_POOL_SIZE` | | `5` cho free tier (tránh vượt max connection của DB free) |
| `HEALTH_SHOW_DETAILS` | | `never` |
| `GUEST_LOOKUP_EXPOSE_OTP` | | **`false`** ở production |
| `FISKALY_ENABLED` | | `false` tới khi có credential TSE |
| `NOTIFICATION_EMAIL_PROVIDER` | | `LOG` mặc định; `SMTP` khi có credential |
| `NOTIFICATION_SMS_PROVIDER` | | `LOG` mặc định; `TWILIO` khi có credential |

Không cần set: `PORT` (Render inject), `SERVER_PORT` (local/docker-compose).

---

## 7. Vận hành

- **Xem log:** Render Dashboard → service → **Logs**. Log có `requestId` (`%X{requestId}`)
  ở mức log.
- **Redeploy:** push lên `master` (autoDeploy) hoặc **Manual Deploy → Deploy latest commit**.
- **Restart:** **Manual Deploy → Restart service** (không chạy lại Flyway nếu schema đủ version).
- **Đổi env:** Environment → sửa → Save → Render tự redeploy.
- **Rollback code:** chọn commit cũ → **Deploy** (Flyway không tự rollback schema, xem
  `docs/db/rollback-V*.md`).
- **Free tier:** service sleep sau ~15 phút → request đầu chậm; không dùng cho load test
  hay UAT nhiều người. Nâng Starter khi go-live.

---

## 8. Troubleshooting

| Triệu chứng | Nguyên nhân / cách xử lý |
|---|---|
| Deploy fail: `JWT_SECRET_KEY must be set` / `too short` | Chưa set hoặc < 64 byte. `openssl rand -base64 64 \| tr -d '\n'` |
| `Communications link failure` / timeout DB | Sai host/port, DB chưa cho phép IP Render, hoặc thiếu `sslMode=REQUIRED`. Aiven cần bật "Public access" hoặc IP allowlist |
| `Public Key Retrieval is not allowed` | Thêm `allowPublicKeyRetrieval=true` |
| `Access denied for user` | Sai user/password hoặc user thiếu quyền trên schema |
| Flyway `Validate failed` | Có migration đã sửa sau khi chạy. Không sửa file cũ; tạo migration mới hoặc `flyway repair` có kiểm soát |
| Deploy "no open ports detected" | App không bind `PORT`. Kiểm tra không set `SERVER_PORT` đè; log phải có `Tomcat started on port 10000` |
| Healthcheck fail dù app chạy | DB chưa sẵn sàng → `/actuator/health` DOWN. Kiểm tra datasource; tăng `start-period` nếu DB chậm |
| CORS: `No 'Access-Control-Allow-Origin'` | Origin không khớp env. Xem header `Origin` thật trong DevTools, cập nhật `APP_CORS_ALLOWED_ORIGINS` |
| CORS preflight 403 | Origin lạ hoặc dùng `*` cùng credentials. Dùng pattern cụ thể |
| Login 401 ngay sau deploy | DB đã có admin cũ → `ADMIN_PASSWORD` không ghi đè. Reset qua DB hoặc endpoint admin |
| 502 sau thời gian idle | Free tier đã sleep → cold start. Retry sau 30–60s |
| OutOfMemory trên free (512MB) | Giảm `DB_POOL_SIZE`, tắt `NOTIFICATION_*` nếu cần; `JAVA_OPTS` đã đặt `MaxRAMPercentage=75` |

---

## 9. Checklist go-live

- [ ] `JWT_SECRET_KEY` mới, ≥ 64 byte, không nằm trong repo
- [ ] MySQL 8 ngoài Render, backup tự động bật
- [ ] Flyway chạy đủ `V1`–`V7` (log `Successfully applied 7 migrations`)
- [ ] `ADMIN_PASSWORD` mạnh, đổi sau login đầu
- [ ] `APP_CORS_ALLOWED_ORIGINS` có domain Vercel production
- [ ] `GUEST_LOOKUP_EXPOSE_OTP=false`
- [ ] Smoke test 5.1–5.4 pass
- [ ] Frontend Vercel gọi được `/services`, `/availability`, đặt/huỷ booking
- [ ] `FISKALY_ENABLED=false` (chưa có TSE credential)
