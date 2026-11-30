package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.model.InvoiceLineType;
import com.ttnails.booking_service.billing.repository.InvoiceLineRepository;
import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.loyalty.dto.RedeemPreviewResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.LoyaltyProgramConfig;
import com.ttnails.booking_service.loyalty.entity.LoyaltyTransaction;
import com.ttnails.booking_service.loyalty.model.LoyaltyTransactionType;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import com.ttnails.booking_service.promotion.service.VoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Ghép loyalty vào checkout S3 (S4-03):
 *
 * <ol>
 *   <li>Voucher trước (nếu có) — cap theo % của hoá đơn.</li>
 *   <li>Điểm sau voucher — 1 điểm = {@code point_value}, cap theo hạng 10/15/20%.</li>
 *   <li>Tip không tính điểm, không chịu VAT (D15).</li>
 *   <li>Sau khi tạo hoá đơn: ghi ledger EARN (idempotent theo booking) + refresh tier.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class LoyaltyCheckoutService {

    private final LoyaltyConfigService configService;
    private final LoyaltyAccountService accountService;
    private final LoyaltyTierService tierService;
    private final LoyaltyLedgerService ledgerService;
    private final VoucherService voucherService;
    private final ReferralService referralService;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository invoiceLineRepository;
    private final LoyaltyAccountRepository accountRepository;

    /**
     * Tính voucher + điểm trước khi dựng hoá đơn. Chưa ghi ledger.
     * Ném 4xx/409 nếu voucher/điểm không hợp lệ.
     */
    @Transactional
    public PrepareResult prepare(Booking booking, BigDecimal subtotal, BigDecimal manualDiscount,
                                 String voucherCode, Integer redeemPoints) {
        UUID customerId = booking.getUser() != null ? booking.getUser().getId() : null;
        LoyaltyProgramConfig config = configService.current();
        BigDecimal bill = money(subtotal);
        BigDecimal manual = money(manualDiscount);

        UUID voucherId = null;
        String normalizedVoucher = null;
        BigDecimal voucherDiscount = BigDecimal.ZERO;
        if (voucherCode != null && !voucherCode.isBlank()) {
            VoucherService.AppliedVoucher applied = voucherService.prepare(
                    voucherCode, customerId, bill, manual);
            voucherId = applied.voucherId();
            normalizedVoucher = applied.code();
            voucherDiscount = applied.discount();
        }

        BigDecimal afterVoucher = money(bill.subtract(voucherDiscount).subtract(manual));
        if (afterVoucher.signum() < 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        int requested = redeemPoints != null ? redeemPoints : 0;
        int appliedPoints = 0;
        BigDecimal pointsDiscount = BigDecimal.ZERO;
        String tier = null;
        if (requested > 0) {
            if (customerId == null) {
                throw new AppException(ErrorCode.LOYALTY_CUSTOMER_REQUIRED);
            }
            LoyaltyAccount account = accountService.getOrCreate(customerId);
            tier = account.getTier();
            if (requested > account.getPointsBalance()) {
                throw new AppException(ErrorCode.LOYALTY_INSUFFICIENT_POINTS);
            }
            if (requested < config.getMinRedeemPoints()) {
                throw new AppException(ErrorCode.LOYALTY_REDEEM_BELOW_MIN);
            }
            BigDecimal maxDiscount = money(afterVoucher
                    .multiply(config.maxRedeemPercentFor(account.tierEnum()))
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
            int capPoints = config.getPointValue().signum() > 0
                    ? maxDiscount.divide(config.getPointValue(), 0, RoundingMode.DOWN).intValue()
                    : 0;
            int maxPoints = Math.min(account.getPointsBalance(), capPoints);
            if (requested > maxPoints) {
                throw new AppException(ErrorCode.LOYALTY_REDEEM_EXCEEDS_CAP);
            }
            appliedPoints = requested;
            pointsDiscount = money(config.getPointValue()
                    .multiply(BigDecimal.valueOf(appliedPoints)));
            if (pointsDiscount.compareTo(afterVoucher) > 0) {
                throw new AppException(ErrorCode.LOYALTY_REDEEM_EXCEEDS_CAP);
            }
        }

        return new PrepareResult(customerId, voucherId, normalizedVoucher, voucherDiscount,
                appliedPoints, pointsDiscount, tier);
    }

    /**
     * Sau khi invoice + lines + payments đã lưu: ghi voucher redemption, cộng điểm,
     * xét lại hạng. Trả về số điểm được cộng (0 nếu không đủ điều kiện).
     */
    @Transactional
    public int apply(Invoice invoice, PrepareResult plan, List<InvoiceLine> lines,
                     LocalDate serviceDate, String actor) {
        if (plan.voucherId() != null) {
            voucherService.recordRedemption(plan.voucherId(), plan.customerId(),
                    invoice.getBookingId(), invoice.getId(), plan.voucherDiscount());
        }
        if (plan.customerId() == null) {
            return 0;
        }
        LoyaltyAccount account = accountService.getOrCreate(plan.customerId());
        LoyaltyProgramConfig config = configService.current();

        // Đổi điểm trước, rồi cộng điểm trên net service sau giảm giá.
        if (plan.redeemPoints() > 0) {
            ledgerService.append(account.getId(), LoyaltyTransactionType.REDEEM,
                    -plan.redeemPoints(), "BOOKING:" + invoice.getBookingId() + ":REDEEM",
                    invoice.getBookingId(), invoice.getId(),
                    "Punkte eingelöst " + invoice.getInvoiceNumber(), null, actor);
        }

        int points = calculateEarn(config, account, lines, serviceDate);
        LoyaltyTransaction transaction = null;
        if (points > 0) {
            transaction = ledgerService.append(account.getId(), LoyaltyTransactionType.EARN, points,
                    "BOOKING:" + invoice.getBookingId() + ":EARN",
                    invoice.getBookingId(), invoice.getId(),
                    "Punkte für " + invoice.getInvoiceNumber(),
                    LocalDateTime.now().plusMonths(Math.max(config.getExpiryMonths(), 1)), actor);
        }
        tierService.refresh(account, "CHECKOUT");
        invoice.setLoyaltyCustomerId(plan.customerId());
        invoice.setLoyaltyTier(account.getTier());
        invoice.setVoucherCode(plan.voucherCode());
        invoice.setVoucherDiscount(plan.voucherDiscount());
        invoice.setPointsRedeemed(plan.redeemPoints());
        invoice.setPointsDiscount(plan.pointsDiscount());
        invoice.setPointsEarned(transaction != null ? Math.max(transaction.getPoints(), 0) : 0);
        invoiceRepository.save(invoice);

        // S4-08: nếu khách được giới thiệu → thưởng 2 phía ở dịch vụ đầu tiên.
        referralService.rewardIfEligible(plan.customerId(), invoice.getBookingId());
        return points;
    }

    /**
     * Cộng điểm cho booking đã có hoá đơn (dùng cho QR scan; idempotent với checkout).
     */
    @Transactional
    public EarnResult earnForBooking(Booking booking, String actor) {
        if (booking.getUser() == null) {
            throw new AppException(ErrorCode.LOYALTY_CUSTOMER_REQUIRED);
        }
        Invoice invoice = invoiceRepository.findByBookingIdOrderByIssuedAtDesc(booking.getId()).stream()
                .filter(i -> !i.isStornoDocument())
                .filter(i -> "ISSUED".equals(i.getStatus())
                        || "PARTIALLY_REFUNDED".equals(i.getStatus())
                        || "REFUNDED".equals(i.getStatus()))
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.LOYALTY_BOOKING_NOT_INVOICED));
        String reference = "BOOKING:" + booking.getId() + ":EARN";
        if (ledgerService.exists(reference)) {
            LoyaltyAccount account = accountService.getOrCreate(booking.getUser().getId());
            LoyaltyTransaction existing = ledgerService.findByReference(reference);
            return new EarnResult(existing.getPoints(), account.getPointsBalance(),
                    account.getTier(), true, existing.getCreatedAt());
        }
        LoyaltyAccount account = accountService.getOrCreate(booking.getUser().getId());
        LoyaltyProgramConfig config = configService.current();
        List<InvoiceLine> lines = invoiceLineRepository.findByInvoiceIdOrderByPositionAsc(invoice.getId());
        LocalDate serviceDate = invoice.getServiceDate() != null
                ? invoice.getServiceDate() : LocalDate.now();
        int points = calculateEarn(config, account, lines, serviceDate);
        LoyaltyTransaction transaction = ledgerService.append(account.getId(),
                LoyaltyTransactionType.EARN, points, reference, booking.getId(), invoice.getId(),
                "Punkte für " + invoice.getInvoiceNumber(),
                LocalDateTime.now().plusMonths(Math.max(config.getExpiryMonths(), 1)), actor);
        invoice.setPointsEarned(Math.max(transaction.getPoints(), 0));
        invoiceRepository.save(invoice);
        tierService.refresh(account, "QR_SCAN");
        account = accountService.require(booking.getUser().getId());
        return new EarnResult(transaction.getPoints(), account.getPointsBalance(),
                account.getTier(), false, transaction.getCreatedAt());
    }

    private boolean existsReference(String reference) {
        return ledgerService.exists(reference);
    }

    /** Hoàn điểm khi refund/storno: trừ điểm đã cộng + trả điểm đã đổi theo tỷ lệ. */
    @Transactional
    public void reverse(Invoice invoice, String eventKey, boolean full, String actor) {
        if (invoice.getLoyaltyCustomerId() == null) {
            return;
        }
        LoyaltyAccount account = accountService.require(invoice.getLoyaltyCustomerId());
        BigDecimal amountDue = invoice.getAmountDue() != null && invoice.getAmountDue().signum() > 0
                ? invoice.getAmountDue() : BigDecimal.ONE;
        BigDecimal refunded = invoice.getRefundedTotal() != null
                ? invoice.getRefundedTotal() : BigDecimal.ZERO;
        BigDecimal ratio = full ? BigDecimal.ONE
                : refunded.divide(amountDue, 6, RoundingMode.HALF_UP).min(BigDecimal.ONE);
        String suffix = eventKey != null && !eventKey.isBlank() ? eventKey : "EVENT";

        int targetEarnedReversal = BigDecimal.valueOf(invoice.getPointsEarned())
                .multiply(ratio).setScale(0, RoundingMode.HALF_UP).intValue();
        int earnedDelta = Math.max(0, targetEarnedReversal - invoice.getPointsReversed());
        if (earnedDelta > 0) {
            LoyaltyTransaction tx = ledgerService.append(account.getId(),
                    LoyaltyTransactionType.EARN_REVERSAL, -earnedDelta,
                    "INVOICE:" + invoice.getId() + ":EARN_REV:" + suffix,
                    invoice.getBookingId(), invoice.getId(),
                    "Punktekorrektur " + invoice.getInvoiceNumber(), null, actor);
            invoice.setPointsReversed(invoice.getPointsReversed() + Math.abs(tx.getPoints()));
        }

        int targetRestore = BigDecimal.valueOf(invoice.getPointsRedeemed())
                .multiply(ratio).setScale(0, RoundingMode.HALF_UP).intValue();
        int restoreDelta = Math.max(0, targetRestore - invoice.getRedeemRestored());
        if (restoreDelta > 0) {
            ledgerService.append(account.getId(), LoyaltyTransactionType.REDEEM_RESTORE,
                    restoreDelta, "INVOICE:" + invoice.getId() + ":REDEEM_RESTORE:" + suffix,
                    invoice.getBookingId(), invoice.getId(),
                    "Punkte zurück " + invoice.getInvoiceNumber(), null, actor);
            invoice.setRedeemRestored(invoice.getRedeemRestored() + restoreDelta);
        }
        invoiceRepository.save(invoice);
        tierService.refresh(account, "REFUND");
    }

    /** Xem trước đổi điểm; không ghi gì. */
    @Transactional
    public RedeemPreviewResponse preview(UUID customerId, BigDecimal billAmount, Integer points,
                                         String voucherCode) {
        LoyaltyProgramConfig config = configService.current();
        LoyaltyAccount account = accountService.getOrCreate(customerId);
        BigDecimal bill = money(billAmount);
        BigDecimal afterVoucher = bill;
        if (voucherCode != null && !voucherCode.isBlank()) {
            try {
                VoucherService.AppliedVoucher applied = voucherService.prepare(
                        voucherCode, customerId, bill, BigDecimal.ZERO);
                afterVoucher = money(bill.subtract(applied.discount()));
            } catch (AppException ignored) {
                afterVoucher = bill;
            }
        }
        BigDecimal maxDiscount = money(afterVoucher
                .multiply(config.maxRedeemPercentFor(account.tierEnum()))
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
        int capPoints = config.getPointValue().signum() > 0
                ? maxDiscount.divide(config.getPointValue(), 0, RoundingMode.DOWN).intValue() : 0;
        int redeemable = Math.min(account.getPointsBalance(), capPoints);
        int requested = points != null ? points : 0;
        int effective = Math.min(Math.max(requested, 0), redeemable);
        BigDecimal discount = money(config.getPointValue().multiply(BigDecimal.valueOf(effective)));
        return RedeemPreviewResponse.builder()
                .balance(account.getPointsBalance())
                .requestedPoints(requested)
                .redeemablePoints(redeemable)
                .pointValue(config.getPointValue())
                .discount(discount)
                .maxDiscount(maxDiscount)
                .billAfterVoucher(afterVoucher)
                .billAfterRedeem(money(afterVoucher.subtract(discount)))
                .tier(account.getTier())
                .maxRedeemPercent(config.maxRedeemPercentFor(account.tierEnum()))
                .build();
    }

    private int calculateEarn(LoyaltyProgramConfig config, LoyaltyAccount account,
                              List<InvoiceLine> lines, LocalDate serviceDate) {
        BigDecimal eligible = lines.stream()
                .filter(line -> InvoiceLineType.SERVICE.name().equals(line.getLineType())
                        || InvoiceLineType.ADDON.name().equals(line.getLineType()))
                .map(InvoiceLine::getNetAmount)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (eligible.signum() <= 0 || config.getEarnRate().signum() <= 0) {
            return 0;
        }
        int base = eligible.divide(config.getEarnRate(), 0, RoundingMode.FLOOR).intValue();
        BigDecimal multiplier = config.multiplierFor(account.tierEnum());
        if (isHappyHour(config, serviceDate)) {
            multiplier = multiplier.multiply(config.getHappyHourMultiplier());
        }
        return BigDecimal.valueOf(base).multiply(multiplier)
                .setScale(0, RoundingMode.FLOOR).intValue();
    }

    private boolean isHappyHour(LoyaltyProgramConfig config, LocalDate date) {
        if (date == null || config.getHappyHourDays() == null) return false;
        String day = date.getDayOfWeek().name().toUpperCase(Locale.ROOT);
        for (String value : config.getHappyHourDays().split(",")) {
            if (value.trim().toUpperCase(Locale.ROOT).equals(day)) {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal money(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** Kết quả chuẩn bị checkout. */
    public record PrepareResult(UUID customerId, UUID voucherId, String voucherCode,
                                BigDecimal voucherDiscount, int redeemPoints,
                                BigDecimal pointsDiscount, String tier) {
    }

    /** Kết quả cộng điểm (QR / checkout). */
    public record EarnResult(int pointsEarned, int balance, String tier,
                             boolean alreadyApplied, LocalDateTime appliedAt) {
    }
}
