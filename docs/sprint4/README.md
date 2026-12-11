# Sprint 4 — Loyalty (Phương án 3), QR, Voucher, Review, Referral

> Bắt đầu **2026-11-29**, backend hoàn thiện **2026-12-01**. Nhánh `master`.
> Mục tiêu theo Plan.md §5.4 và S4-01 → S4-09: ví điểm + ledger, QR tích điểm,
> redeem theo hạng, tier engine rolling 12 tháng + soft-landing, quyền lợi hạng,
> voucher, review có moderation, referral + welcome + happy hour x2.

## Trạng thái tổng quan

| Task | Nội dung | Trạng thái |
|---|---|---|
| S4-01 | Loyalty account + ledger append-only + `loyalty_program_config` | Đã xong |
| S4-02 | QR token TTL 5', lưu SHA-256, scan idempotent | Đã xong |
| S4-03 | Redeem điểm khi checkout + cap theo hạng + hoàn điểm khi refund/Storno | Đã xong |
| S4-04 | Tier engine Silver/Gold/Platinum rolling 12 tháng + soft-landing + `tier_history` | Đã xong |
| S4-05 | Quyền lợi hạng: sinh nhật, ưu tiên đặt lịch, đổi lịch muộn, free add-on | Đã xong |
| S4-06 | Voucher CRUD/validate/usage limit/expiry/stacking | Đã xong |
| S4-07 | Review chỉ booking `COMPLETED`, 1 review/booking, moderation | Đã xong |
| S4-08 | Referral + welcome bonus + happy hour x2 | Đã xong |
| S4-09 | Frontend loyalty UI + UAT | Ngoài repo backend |

## Đã làm

### Schema — `V5__sprint4_loyalty_voucher_review.sql`

Bảng mới: `loyalty_program_config`, `loyalty_account`, `loyalty_transaction`,
`qr_token`, `tier_history`, `loyalty_benefit_usage`, `voucher`, `voucher_redemption`,
`review`, `referral`.

Cột mới trên `invoice`: `loyalty_customer_id`, `voucher_code`, `voucher_discount`,
`points_redeemed`, `points_discount`, `points_earned`, `points_reversed`,
`redeem_restored`, `loyalty_tier`.

Chi tiết migrate/rollback: [`docs/db/rollback-V5.md`](../db/rollback-V5.md).

### Loyalty core

- `loyalty/service/LoyaltyConfigService` — cấu hình versioned theo `valid_from`;
  đổi rule = thêm bản ghi mới, không cần deploy. Giá trị mặc định theo D18:
  - 10 EUR = 1 điểm, 1 điểm = 0,05 EUR, tối thiểu đổi 10 điểm, hết hạn 12 tháng.
  - Silver 0–299 (x1,0, cap 10%), Gold 300–799 (x1,25, cap 15%),
    Platinum ≥ 800 (x1,5, cap 20%) — rolling 12 tháng, soft-landing 1 tháng.
  - Welcome 20 điểm, referral 50 điểm mỗi phía, happy hour x2 Thứ Ba/Thứ Tư.
- `loyalty/service/LoyaltyLedgerService` — ledger append-only:
  - `reference_key` unique là chốt idempotency (checkout/scan/refund/event).
  - Khóa row `loyalty_account` (`SELECT ... FOR UPDATE`) khi ghi.
  - Điểm âm clamp ở 0; bút toán dương có `remaining_points` + `expires_at` cho FIFO.
  - `expire(...)` ghi bút toán `EXPIRE` và đánh dấu `expired=true`.
- `loyalty/service/LoyaltyAccountService` — tạo ví lần đầu + welcome 20 điểm;
  `isConsistent()` kiểm tra `balance = SUM(ledger)`; báo cáo point liability.
- `loyalty/service/LoyaltyTierService` — rolling spend = gross − tip − refunded
  (bỏ Storno); lên hạng ngay, xuống hạng sau soft-landing; ghi `tier_history`.
  Job tháng: ngày 1 lúc 03:05.
- `loyalty/service/BenefitService` — sinh nhật (idempotent theo năm), ưu tiên đặt lịch,
  đổi lịch muộn (Gold 1/tháng, Platinum 2/tháng), free add-on (Platinum 1/quý).
  `BookingService.rescheduleBooking` dùng `tryConsumeLateReschedule` để miễn phí
  đổi lịch muộn cho khách đủ hạng.
- `loyalty/service/LoyaltyCheckoutService` — ghép vào checkout S3:
  1. Voucher trước (khóa row), 2. điểm sau voucher (cap theo hạng),
  3. tip không tính điểm/VAT, 4. cộng điểm trên net service sau giảm giá.
  Refund/Storno gọi `reverse(...)` để trừ điểm đã cộng và trả điểm đã đổi theo tỷ lệ.
- `loyalty/service/LoyaltyQrService` — cấp token Base64Url 32 byte, DB lưu SHA-256,
  TTL 5 phút, dùng 1 lần; scan lại cùng booking trả `alreadyApplied=true`.
- `loyalty/service/ReferralService` — mã `REF-XXXXXX`, chống self-referral,
  1 lần/khách, thưởng 2 phía sau dịch vụ đầu tiên (idempotent theo `referralId`).
- `loyalty/service/LoyaltyExpiryService` — job 03:20 hàng ngày + endpoint admin.

### Voucher / Review

- `promotion/service/VoucherService` — CRUD, soft delete, validate (không tiêu lượt),
  `prepare` khóa voucher khi checkout; hết hạn giữa chừng → 409 `VOUCHER_EXPIRED`;
  `stacking_allowed=false` chặn giảm giá thủ công; unique `(voucher_id, booking_id)`.
- `review/service/ReviewService` — chỉ booking `COMPLETED` của chính khách,
  1 review/booking (unique `booking_id`), moderation PENDING → APPROVED/REJECTED,
  admin trả lời; chỉ APPROVED hiển thị công khai.

### API mới

| Nhóm | Endpoint |
|---|---|
| Loyalty (khách) | `GET /loyalty/me`, `GET /loyalty/me/transactions`, `GET /loyalty/me/benefits`, `POST /loyalty/me/birthday`, `GET /loyalty/me/qr` |
| Loyalty (staff) | `POST /loyalty/scan`, `GET /loyalty/customers/{id}`, `POST /loyalty/customers/{id}/redeem-preview`, `POST /loyalty/customers/{id}/benefits/free-addon` |
| Loyalty (admin) | `GET /loyalty/accounts`, `GET /loyalty/liability`, `GET/PUT /loyalty/config`, `GET /loyalty/config/history`, `POST /loyalty/admin/{expire,tier-refresh,birthday-run}` |
| Voucher | `POST/GET /vouchers`, `GET/PUT/DELETE /vouchers/{id}`, `GET /vouchers/{id}/redemptions`, `POST /vouchers/validate` |
| Review | `POST /reviews`, `GET /reviews`, `GET /reviews/{id}`, `GET /reviews/my`, `GET /reviews/booking/{id}/eligibility`, `GET /reviews/staff/{id}`, `POST /reviews/{id}/moderate`, `POST /reviews/{id}/reply` |
| Referral | `GET /referrals/my-code`, `GET /referrals/my`, `POST /referrals/redeem`, `GET /referrals`, `GET /referrals/{id}` |

`POST /invoices/checkout` nhận thêm `voucherCode` và `redeemPoints`; response hoá đơn
có thêm `loyaltyCustomerId`, `loyaltyTier`, `voucherCode`, `voucherDiscount`,
`pointsRedeemed`, `pointsDiscount`, `pointsEarned`, `pointsReversed`, `redeemRestored`.
Contract cũ vẫn giữ nguyên (HTTP 200 + `$.code=201`, `BookingResponse` không đổi).

## Kiểm thử

`Sprint4LoyaltyTest` (12 test) — welcome idempotent + `balance = SUM(ledger)`,
earn trên net service, QR scan 2 lần chỉ cộng 1 lần, redeem vượt cap → 400,
refund hoàn điểm theo tỷ lệ, tier lên Gold + rolling spend, benefit đổi lịch muộn
giới hạn/tháng, voucher % + redemption, voucher hết hạn → 409, review chỉ booking
completed + 1 review/booking + moderation, referral self → 400 + thưởng 2 phía,
expiry FIFO trừ đúng ledger.

`FlywayMigrationTest` chạy thêm V5 trên DB trống (H2 MODE=PostgreSQL).

Toàn bộ: `.\mvnw verify` → **156 test, BUILD SUCCESS** (4 test concurrency skip khi
không có Docker).

## Việc còn lại / phụ thuộc

- S4-09 frontend (loyalty UI, QR hiển thị, màn hình lễ tân scan) — ngoài repo backend.
- Chưa có yêu cầu cấu hình email/SMS cho thông báo điểm; hiện trả qua API.
