# k6 load test — Sprint 5 (S5-06)

Script đo hai luồng chính trên **staging** (không chạy trên production):

| Script | Mục tiêu | Threshold |
|---|---|---|
| `availability.js` | 100 RPS `GET /availability` | p95 < 300ms, error < 0.1% |
| `checkout.js` | 30 RPS `POST /invoices/checkout` (kèm tạo booking) | p95 < 500ms, error < 0.1% |

## Chuẩn bị

- k6 đã cài (`winget install k6.k6` hoặc tải từ k6.io).
- Staging có seed branch/staff/service + admin hợp lệ.
- DB staging nên là bản copy có thể xoá — `checkout.js` tạo booking + hoá đơn thật.
- Tắt worker notification nếu muốn đo thuần POS:
  `app.notification.worker-enabled=false`.

## Chạy

```bash
# Availability: 100 RPS trong 2 phút
k6 run -e BASE_URL=https://staging.example.de \
       -e SERVICE_IDS=1,2 -e RPS=100 -e DURATION=2m \
       perf/k6/availability.js

# Checkout: 30 RPS trong 2 phút
k6 run -e BASE_URL=https://staging.example.de \
       -e ADMIN_EMAIL=admin@gmail.com -e ADMIN_PASSWORD='<mật khẩu>' \
       -e SERVICE_ID=1 -e GROSS=35 -e RPS=30 -e DURATION=2m \
       perf/k6/checkout.js
```

## Đọc kết quả

- `availability_duration` / `checkout_duration`: p95 phải dưới ngưỡng.
- `availability_failures` / `checkout_failures`: tỷ lệ lỗi < 0.1%.
- `booking_failures` (checkout.js): tỷ lệ tạo booking bị 409 do hết slot; ngưỡng tạm 1%,
  nếu cao hơn thì giảm RPS hoặc tăng pool slot/ngày.
- Ghi lại p95/error rate vào biên bản S5-06 trước khi go-live.
