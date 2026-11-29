# Sprint 3 — POS, Payment, Invoice & Tax

> Bắt đầu **2026-11-20**, backend hoàn thiện **2026-11-29**. Nhánh `master`.
> Mục tiêu theo Plan.md §6: POS + payment/split, hoá đơn §14 UStG, tax engine, tip,
> Z-report/Kassenbuch, DATEV/VAT, **TSE/fiskaly**, DSFinV-K.

## Trạng thái tổng quan

| Task | Nội dung | Trạng thái |
|---|---|---|
| S3-01 | Entity payment/split/refund/invoice/tax/tip + migration V4 | ✅ xong |
| S3-02 | API checkout (dịch vụ thực tế, add-on, discount, tip, split) | ✅ xong |
| S3-03 | Deposit config + `PaymentGateway` (manual; Stripe sau) | ✅ xong (manual) |
| S3-04 | Tax engine §19 / VAT 19% + snapshot | ✅ xong |
| S3-05 | Invoice numbering (row lock) + PDF §14 + Storno | ✅ xong |
| S3-06 | Tip 80/20 + payout + commission | ✅ xong |
| S3-07 | Z-report + Kassenbuch + đối soát quỹ | ✅ xong |
| S3-08 | DATEV/CSV + báo cáo VAT tháng | ✅ xong (DATEV **DRAFT**) |
| S3-09 | Tích hợp fiskaly SIGN DE | 🟨 client thật + test fake server xong, **chờ key** |
| S3-10 | POS UI + in receipt QR | ⬜ frontend ngoài repo backend |
| S3-11 | DSFinV-K export + thông báo Finanzamt | 🟨 ZIP DRAFT xong, chờ mẫu Steuerberater |
| S3-12 | Test idempotency/split/refund/concurrency/TSE | ✅ 143 test pass toàn bộ |

## Đã làm

### Schema — `V4__sprint3_billing_tax_tse.sql`

Bảng mới: `tax_config`, `deposit_policy`, `invoice_sequence`, `invoice`, `invoice_line`,
`payment`, `refund`, `tip_allocation`, `tip_payout`, `cash_session`, `cash_movement`,
`z_report`, `deposit`, `tse_transaction`.
Cột mới trên `services`: `tax_rate`, `tax_code`, `revenue_account`, `cost_center`.

Chi tiết migrate/rollback: [`docs/db/rollback-V4.md`](../db/rollback-V4.md).

### Billing core

- `billing/service/InvoiceService` — checkout idempotent, split payment, refund, Storno.
  - Mọi checkout có payment tự mở ca quỹ (`CashSessionService.attachSession`).
  - Tổng payment phải khớp `amountDue` (tip + gross), nếu lệch → `PAYMENT_SPLIT_MISMATCH`.
  - Storno tạo hoá đơn âm mới (`STORNO`, `stornoOfInvoiceId`) và hoàn phần payment còn lại.
- `billing/service/TaxService` — một mức thuế hiệu lực cho mỗi hoá đơn, snapshot vào invoice/line.
  §19 = 0%, `STANDARD_19` = 19%; đổi qua `PUT /tax-config` không cần deploy.
- `billing/service/InvoiceNumberService` — `RE-YYYY-NNNNNN` bằng row lock
  (`SELECT ... FOR UPDATE`), test 20 thread không trùng/không trống.
- `billing/service/TipService` — tip không VAT, không loyalty, chia 80% thợ / 20% house (D15);
  payout theo kỳ.
- `billing/service/CashSessionService` — mở/đóng ca, bút toán quỹ, Z-report bất biến.
- `billing/service/ReportService` — VAT tháng, commission theo thợ, dữ liệu cho exporter.
- `billing/export/DatevExporter` — CSV CP1252 cho DATEV (**DRAFT**, chờ xác nhận).
- `billing/export/DsfinvkExporter` — ZIP UTF-8 gồm transactions/lines/tse/master (**DRAFT**).
- `billing/pdf/PdfInvoiceRenderer` — PDF 1.4 không thư viện ngoài, Helvetica/WinAnsi,
  đủ Pflichtangaben §14 UStG, ghi chú §19, QR payload TSE.
- `billing/gateway` — `PaymentGateway` + `ManualPaymentGateway` (MVP thu cọc thủ công).

### TSE/fiskaly

- `tse/client/FiskalyTseClient` — REST client thật:
  - access token cache + refresh khi 401;
  - retry timeout/5xx/429 với backoff, luôn dùng **cùng `tx_id`**;
  - 409 → `GET /tx/{tx_id}` thay vì tạo mới;
  - dùng `JdkClientHttpRequestFactory` (hỗ trợ PATCH).
- `tse/service/TseSigningService` — tạo row `tse_transaction` trước khi gọi mạng;
  lỗi retryable → `PENDING`, lỗi payload → `FAILED`; tip bucket VAT 0% để receipt khớp payment.
- `tse/service/TseReconciliationService` — retry giao dịch `PENDING`.
- API: `GET /tse/status`, `GET /tse/transactions?status=PENDING`,
  `POST /tse/transactions/{txId}/retry`.
- `FiskalyTseClientTest` (4) chạy với `com.sun.net.httpserver.HttpServer`, không cần key:
  auth + cache, PUT/PATCH đúng path, parse signature/QR, retry 5xx, 409 → GET, auth fail không retry.

### API mới

| Nhóm | Endpoint |
|---|---|
| Hoá đơn | `POST /invoices/checkout`, `GET /invoices`, `GET /invoices/{id}`, `GET /invoices/booking/{bookingId}`, `POST /invoices/{id}/storno`, `GET /invoices/{id}/pdf` |
| Thanh toán | `GET /payments`, `POST /payments/{id}/refund` |
| Tip | `GET /tips`, `GET /tips/invoice/{invoiceId}`, `POST /tips/payouts`, `GET /tips/payouts` |
| Ca quỹ | `POST /cash-sessions/open`, `GET /cash-sessions/current`, `GET /cash-sessions`, `GET /cash-sessions/{id}`, `GET /cash-sessions/{id}/movements`, `POST /cash-sessions/{id}/movements`, `POST /cash-sessions/{id}/close` |
| Cọc | `GET/PUT /deposits/policy`, `POST /deposits`, `GET /deposits`, `GET /deposits/{id}`, `GET /deposits/booking/{bookingId}`, `POST /deposits/{id}/refund`, `POST /deposits/{id}/cancel` |
| Báo cáo | `GET /reports/vat`, `GET /reports/commission`, `GET /reports/z`, `GET /reports/datev`, `GET /reports/dsfinvk` |
| Thuế | `GET /tax-config`, `GET /tax-config/history`, `PUT /tax-config` |
| TSE | `GET /tse/status`, `GET /tse/transactions`, `POST /tse/transactions/{txId}/retry` |

Chi tiết request/response: [`API-ENDPOINTS.md`](../../API-ENDPOINTS.md).

## Cấu hình

```properties
# Hoá đơn / người bán
app.billing.seller-name=TT Nails
app.billing.seller-address=Musterstraße 1, 10115 Berlin
app.billing.seller-tax-number=
app.billing.seller-vat-id=
app.billing.invoice-prefix=RE
app.billing.small-business-note=Keine Umsatzsteuer gemäß §19 UStG

# Thuế mặc định (DB tax_config là nguồn sự thật sau khi seed)
app.billing.tax-mode=SMALL_BUSINESS
app.billing.tax-rate=0.00

# Tip (D15) + cọc (D4)
app.billing.tip-staff-share=0.80
app.billing.deposit-enabled=false
app.billing.deposit-percent=20.00

# DATEV (DRAFT)
app.billing.datev-*
```

TSE giữ nguyên `FISKALY_ENABLED=false` cho tới khi có sandbox key.

## Test

- `Sprint3BillingTest` (14) — checkout + split, idempotency, tip mismatch, tip 80/20,
  refund, Storno, Z-report, VAT/commission, DATEV, DSFinV-K, PDF, deposit, tax engine,
  chuyển §19 ↔ 19%, cấp số hoá đơn 20 thread.
- `FiskalyTseClientTest` (4) — fake HTTP server.
- `TseStatusTest` (6), `FlywayMigrationTest` (4, có assert V4).
- Toàn bộ: `./mvnw verify` → **143 test pass**, BUILD SUCCESS.

## Definition of Done

- [x] 100% payment gắn invoice; tổng payment = `amountDue`.
- [x] Số hoá đơn tuần tự, 20 thread không trùng/không trống.
- [x] §19 và VAT 19% đúng; tip không vào VAT base.
- [x] Z-report khớp tiền mặt; DATEV xuất được (DRAFT).
- [x] `TSE_PENDING/FAILED` được lưu và retry thủ công.
- [x] Không có secret trong repo/log/response.
- [ ] TSE sandbox: signature + QR thật (chờ key fiskaly).
- [ ] DSFinV-K validate bằng tool Steuerberater (chờ mẫu/version).
- [ ] POS UI + in receipt QR (frontend repo khác).

## Blocker còn lại

| Blocker | Ảnh hưởng | Cần ai |
|---|---|---|
| Chưa có fiskaly sandbox key | Không ký thật/chốt payload `standard_v1` | PO/DevOps |
| Chưa có xác nhận Steuerberater về TSE/Belegausgabe | Có thể đổi phạm vi receipt | PO |
| Chưa có mẫu DATEV + version DSFinV-K | DATEV/DSFinV-K chỉ là DRAFT | Steuerberater |
| POS UI ngoài repo backend | Chưa có màn hình checkout/in QR | Frontend |
