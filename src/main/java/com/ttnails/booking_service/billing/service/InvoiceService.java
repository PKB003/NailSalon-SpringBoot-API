package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.audit.AuditService;
import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.billing.dto.*;
import com.ttnails.booking_service.billing.entity.*;
import com.ttnails.booking_service.billing.model.*;
import com.ttnails.booking_service.billing.repository.*;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.entity.BookingItem;
import com.ttnails.booking_service.bookings.entity.BookingStatusHistory;
import com.ttnails.booking_service.bookings.repository.BookingItemRepository;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.bookings.repository.BookingStatusHistoryRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.loyalty.service.LoyaltyCheckoutService;
import com.ttnails.booking_service.services.entity.Service;
import com.ttnails.booking_service.services.repository.ServiceRepository;
import com.ttnails.booking_service.staff.entity.Branch;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.BranchRepository;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import com.ttnails.booking_service.tse.client.TseSignature;
import com.ttnails.booking_service.tse.entity.TseTransaction;
import com.ttnails.booking_service.tse.repository.TseTransactionRepository;
import com.ttnails.booking_service.tse.service.TseSigningService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Checkout POS + hoá đơn + Storno + refund (S3-02/04/05).
 *
 * <p>Toàn bộ dữ liệu pháp lý (seller, buyer, thuế, giá, thợ, commission) được snapshot
 * vào hoá đơn/dòng hoá đơn. Không tính lại từ config hiện tại.</p>
 */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class InvoiceService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository lineRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final BookingRepository bookingRepository;
    private final BookingItemRepository bookingItemRepository;
    private final BookingStatusHistoryRepository historyRepository;
    private final ServiceRepository serviceRepository;
    private final StaffRepository staffRepository;
    private final BranchRepository branchRepository;
    private final TaxService taxService;
    private final InvoiceNumberService invoiceNumberService;
    private final TipService tipService;
    private final CashSessionService cashSessionService;
    private final TseSigningService tseSigningService;
    private final TseTransactionRepository tseTransactionRepository;
    private final BillingProperties properties;
    private final AuditService auditService;
    private final com.ttnails.booking_service.loyalty.service.LoyaltyCheckoutService loyaltyCheckoutService;
    private final com.ttnails.booking_service.notification.service.NotificationService notificationService;
    // ==================== Checkout ====================

    @Transactional
    public InvoiceResponse checkout(CheckoutRequest request, Jwt jwt) {
        Booking booking = bookingRepository.findById(request.getBookingId())
                .orElseThrow(() -> new NotFoundException("Booking not found: " + request.getBookingId()));
        assertPayable(booking);
        if (invoiceRepository.existsByBookingIdAndStornoOfInvoiceIdIsNull(booking.getId())) {
            throw new AppException(ErrorCode.INVOICE_ALREADY_EXISTS);
        }

        Long branchId = resolveBranchId(booking);
        String actor = actor(jwt);
        LocalDateTime now = LocalDateTime.now();
        TaxService.ResolvedTax tax = taxService.current();
        BigDecimal rate = tax.mode() == TaxMode.SMALL_BUSINESS
                ? new BigDecimal("0.00") : tax.rate();

        List<SeedLine> seeds = buildSeeds(request, booking);
        if (seeds.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        BigDecimal subtotal = seeds.stream()
                .map(SeedLine::grossBefore)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        subtotal = TaxService.money(subtotal);

        BigDecimal discount = TaxService.money(request.getDiscountAmount());
        if (discount.signum() < 0 || discount.compareTo(subtotal) > 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        BigDecimal tip = TaxService.money(request.getTipAmount());
        if (tip.signum() < 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        // S4-03: voucher trước, rồi điểm; cả hai cộng vào discount phân bổ theo dòng.
        LoyaltyCheckoutService.PrepareResult loyaltyPlan = loyaltyCheckoutService.prepare(
                booking, subtotal, discount, request.getVoucherCode(), request.getRedeemPoints());
        BigDecimal totalDiscount = TaxService.money(discount
                .add(loyaltyPlan.voucherDiscount())
                .add(loyaltyPlan.pointsDiscount()));
        if (totalDiscount.compareTo(subtotal) > 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        // Phân bổ discount theo tỷ trọng từng dòng, dòng cuối nhận phần dư làm tròn.
        BigDecimal allocated = BigDecimal.ZERO;
        List<InvoiceLine> lines = new ArrayList<>();
        int position = 1;
        for (int i = 0; i < seeds.size(); i++) {
            SeedLine seed = seeds.get(i);
            BigDecimal share = i == seeds.size() - 1
                    ? TaxService.money(totalDiscount.subtract(allocated))
                    : (subtotal.signum() > 0
                            ? TaxService.money(totalDiscount.multiply(seed.grossBefore())
                                    .divide(subtotal, 2, RoundingMode.HALF_UP))
                            : BigDecimal.ZERO);
            allocated = allocated.add(share);
            BigDecimal grossAfter = TaxService.money(seed.grossBefore().subtract(share));
            TaxService.Amounts amounts = TaxService.split(grossAfter, rate);
            lines.add(InvoiceLine.builder()
                    .position(position++)
                    .lineType(seed.lineType().name())
                    .description(trim(seed.description(), 500))
                    .quantity(seed.quantity())
                    .unitPriceGross(seed.unitPriceGross())
                    .discountShare(share)
                    .netAmount(amounts.net())
                    .vatAmount(amounts.vat())
                    .grossAmount(amounts.gross())
                    .taxRate(rate)
                    .taxCode(seed.taxCode() != null ? seed.taxCode() : tax.taxCode())
                    .revenueAccount(seed.revenueAccount() != null
                            ? seed.revenueAccount() : tax.revenueAccount())
                    .serviceId(seed.serviceId())
                    .staffId(seed.staffId())
                    .staffName(seed.staffName())
                    .staffCommissionRate(seed.commissionRate())
                    .commissionAmount(seed.commissionRate() != null
                            ? TaxService.money(amounts.net().multiply(seed.commissionRate()))
                            : null)
                    .bookingItemId(seed.bookingItemId())
                    .createdAt(now)
                    .build());
        }

        BigDecimal netTotal = sum(lines, InvoiceLine::getNetAmount);
        BigDecimal vatTotal = sum(lines, InvoiceLine::getVatAmount);
        BigDecimal grossTotal = TaxService.money(netTotal.add(vatTotal));
        BigDecimal amountDue = TaxService.money(grossTotal.add(tip));

        validatePayments(request.getPayments(), amountDue);
        LocalDate serviceDate = resolveServiceDate(request, booking);

        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumberService.nextInvoiceNumber(branchId))
                .branchId(branchId)
                .bookingId(booking.getId())
                .customerId(booking.getUser() != null ? booking.getUser().getId() : null)
                .status(InvoiceStatus.ISSUED.name())
                .taxMode(tax.mode().name())
                .taxRate(rate)
                .currency("EUR")
                .netTotal(netTotal)
                .vatTotal(vatTotal)
                .grossTotal(grossTotal)
                .discountTotal(totalDiscount)
                .tipTotal(tip)
                .amountDue(amountDue)
                .paidTotal(amountDue)
                .refundedTotal(new BigDecimal("0.00"))
                .voucherDiscount(new BigDecimal("0.00"))
                .pointsRedeemed(0)
                .pointsDiscount(new BigDecimal("0.00"))
                .pointsEarned(0)
                .pointsReversed(0)
                .redeemRestored(0)
                .serviceDate(serviceDate)
                .issuedAt(now)
                .sellerName(properties.getSellerName())
                .sellerAddress(properties.getSellerAddress())
                .sellerTaxNumber(properties.getSellerTaxNumber())
                .sellerVatId(properties.getSellerVatId())
                .buyerName(resolveBuyerName(request, booking))
                .buyerAddress(resolveBuyerAddress(request, booking))
                .buyerEmail(firstNonBlank(request.getBuyerEmail(), booking.getEmail()))
                .note(trim(request.getNote(), 1000))
                .createdBy(actor)
                .createdAt(now)
                .updatedAt(now)
                .build();
        invoice = invoiceRepository.saveAndFlush(invoice);

        for (InvoiceLine line : lines) {
            line.setInvoiceId(invoice.getId());
        }
        lines = lineRepository.saveAll(lines);

        // S4-03: ghi voucher redemption + cộng điểm + xét hạng (cùng transaction).
        loyaltyCheckoutService.apply(invoice, loyaltyPlan, lines, serviceDate, actor);
        // S5-01: thông báo điểm vừa cộng (idempotent theo invoice).
        notificationService.pointsEarned(invoice, booking);

        if (tip.signum() > 0) {
            InvoiceLine tipLine = InvoiceLine.builder()
                    .invoiceId(invoice.getId())
                    .position(lines.size() + 1)
                    .lineType(InvoiceLineType.TIP.name())
                    .description("Trinkgeld")
                    .quantity(1)
                    .unitPriceGross(tip)
                    .discountShare(new BigDecimal("0.00"))
                    .netAmount(tip)
                    .vatAmount(new BigDecimal("0.00"))
                    .grossAmount(tip)
                    .taxRate(new BigDecimal("0.00"))
                    .taxCode("TIP")
                    .revenueAccount("TIP")
                    .createdAt(now)
                    .build();
            lineRepository.save(tipLine);
            lines.add(tipLine);
        }

        UUID cashSessionId = cashSessionService.attachSession(branchId, actor);
        List<Payment> payments = savePayments(request.getPayments(), invoice, cashSessionId, tip, now, actor);

        tipService.allocate(invoice, tip, request.getTipDistribution(), lines, actor);
        markBookingCompleted(booking, jwt, now);
        // S5-01: mời đánh giá sau khi hoàn thành (idempotent theo booking).
        notificationService.reviewRequest(booking);
        audit("INVOICE_CHECKOUT", invoice.getId(), null, summary(invoice), null);

        TseSignature signature = tseSigningService.signInvoice(invoice, lines, payments);
        invoice.setTseTxId(signature.txId());
        invoice.setTseStatus(signature.status().name());
        invoiceRepository.save(invoice);

        return toResponse(invoice);
    }

    private List<Payment> savePayments(List<PaymentRequest> requests, Invoice invoice,
                                       UUID cashSessionId, BigDecimal tip, LocalDateTime now,
                                       String actor) {
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        BigDecimal amountDue = invoice.getAmountDue();
        List<Payment> payments = new ArrayList<>();
        BigDecimal allocatedTip = BigDecimal.ZERO;
        for (int i = 0; i < requests.size(); i++) {
            PaymentRequest request = requests.get(i);
            PaymentMethod method = parseMethod(request.getMethod());
            BigDecimal amount = TaxService.money(request.getAmount());
            BigDecimal tipPart = i == requests.size() - 1
                    ? TaxService.money(tip.subtract(allocatedTip))
                    : (amountDue.signum() > 0
                            ? TaxService.money(tip.multiply(amount).divide(amountDue, 2, RoundingMode.HALF_UP))
                            : BigDecimal.ZERO);
            allocatedTip = allocatedTip.add(tipPart);

            Payment payment = paymentRepository.save(Payment.builder()
                    .invoiceId(invoice.getId())
                    .bookingId(invoice.getBookingId())
                    .method(method.name())
                    .amount(amount)
                    .tipAmount(tipPart)
                    .status(PaymentStatus.COMPLETED.name())
                    .paidAt(now)
                    .reference(trim(request.getReference(), 255))
                    .cashSessionId(cashSessionId)
                    .createdBy(actor)
                    .createdAt(now)
                    .build());
            payments.add(payment);

            if (method == PaymentMethod.CASH) {
                cashSessionService.recordMovement(cashSessionId, CashMovementType.SALE, amount,
                        "Barzahlung " + invoice.getInvoiceNumber(), "INVOICE",
                        invoice.getId().toString(), actor);
            }
        }
        return payments;
    }

    private void validatePayments(List<PaymentRequest> payments, BigDecimal amountDue) {
        BigDecimal sum = BigDecimal.ZERO;
        if (payments != null) {
            for (PaymentRequest payment : payments) {
                if (payment.getAmount() == null || payment.getAmount().signum() <= 0) {
                    throw new AppException(ErrorCode.INVALID_AMOUNT);
                }
                sum = sum.add(payment.getAmount());
                parseMethod(payment.getMethod());
            }
        }
        if (TaxService.money(sum).compareTo(TaxService.money(amountDue)) != 0) {
            throw new AppException(ErrorCode.PAYMENT_SPLIT_MISMATCH);
        }
    }

    // ==================== Refund ====================

    @Transactional
    public InvoiceResponse refund(UUID paymentId, RefundRequest request, Jwt jwt) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new NotFoundException("Payment not found: " + paymentId));
        Invoice invoice = load(payment.getInvoiceId());
        if (!invoice.isMutable() || invoice.isStornoDocument()) {
            throw new AppException(ErrorCode.INVOICE_NOT_REFUNDABLE);
        }
        BigDecimal refunded = refundRepository.findByPaymentIdOrderByRefundedAtAsc(paymentId).stream()
                .map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refundable = TaxService.money(payment.getAmount().subtract(refunded));
        BigDecimal amount = TaxService.money(request.getAmount());
        if (amount.signum() <= 0 || amount.compareTo(refundable) > 0) {
            throw new AppException(ErrorCode.REFUND_EXCEEDS_PAYMENT);
        }

        String actor = actor(jwt);
        LocalDateTime now = LocalDateTime.now();
        UUID cashSessionId = PaymentMethod.CASH.name().equals(payment.getMethod())
                ? cashSessionService.findOpenId(invoice.getBranchId()) : null;

        Refund refund = refundRepository.save(Refund.builder()
                .paymentId(paymentId)
                .invoiceId(invoice.getId())
                .method(payment.getMethod())
                .amount(amount)
                .reason(trim(request.getReason(), 500))
                .refundedAt(now)
                .cashSessionId(cashSessionId)
                .createdBy(actor)
                .createdAt(now)
                .build());

        BigDecimal newRefunded = TaxService.money(refunded.add(amount));
        payment.setStatus(newRefunded.compareTo(payment.getAmount()) >= 0
                ? PaymentStatus.REFUNDED.name() : PaymentStatus.PARTIALLY_REFUNDED.name());
        paymentRepository.save(payment);

        invoice.setRefundedTotal(TaxService.money(invoice.getRefundedTotal().add(amount)));
        invoice.setPaidTotal(TaxService.money(invoice.getPaidTotal().subtract(amount)));
        invoice.setStatus(invoice.getRefundedTotal().compareTo(invoice.getAmountDue()) >= 0
                ? InvoiceStatus.REFUNDED.name() : InvoiceStatus.PARTIALLY_REFUNDED.name());
        invoice.setUpdatedAt(now);
        invoiceRepository.save(invoice);

        // S4-03: trừ điểm đã cộng + trả điểm đã đổi theo tỷ lệ hoàn tiền.
        loyaltyCheckoutService.reverse(invoice, refund.getId().toString(), false, actor);

        if (cashSessionId != null) {
            cashSessionService.recordMovement(cashSessionId, CashMovementType.REFUND, amount.negate(),
                    "Erstattung " + invoice.getInvoiceNumber(), "REFUND",
                    paymentId.toString(), actor);
        }
        audit("INVOICE_REFUND", invoice.getId(), null,
                Map.of("paymentId", paymentId.toString(), "amount", amount), request.getReason());
        return toResponse(invoice);
    }

    // ==================== Storno ====================

    @Transactional
    public InvoiceResponse storno(UUID invoiceId, String reason, Jwt jwt) {
        Invoice original = load(invoiceId);
        if (!original.isMutable() || original.isStornoDocument()) {
            throw new AppException(ErrorCode.INVOICE_NOT_STORNABLE);
        }
        if (reason == null || reason.isBlank()) {
            throw new AppException(ErrorCode.REASON_REQUIRED);
        }
        String actor = actor(jwt);
        LocalDateTime now = LocalDateTime.now();
        List<InvoiceLine> originalLines = lineRepository.findByInvoiceIdOrderByPositionAsc(original.getId());
        List<Payment> originalPayments = paymentRepository.findByInvoiceIdOrderByPaidAtAsc(original.getId());

        // Hoàn toàn bộ payment còn lại của hoá đơn gốc.
        BigDecimal refundedTotal = original.getRefundedTotal() != null
                ? original.getRefundedTotal() : BigDecimal.ZERO;
        UUID cashSessionId = cashSessionService.findOpenId(original.getBranchId());
        for (Payment payment : originalPayments) {
            if (PaymentStatus.REFUNDED.name().equals(payment.getStatus())) {
                continue;
            }
            BigDecimal already = refundRepository.findByPaymentIdOrderByRefundedAtAsc(payment.getId())
                    .stream().map(Refund::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal amount = TaxService.money(payment.getAmount().subtract(already));
            if (amount.signum() <= 0) continue;
            refundRepository.save(Refund.builder()
                    .paymentId(payment.getId())
                    .invoiceId(original.getId())
                    .method(payment.getMethod())
                    .amount(amount)
                    .reason("Storno: " + trim(reason, 480))
                    .refundedAt(now)
                    .cashSessionId(cashSessionId)
                    .createdBy(actor)
                    .createdAt(now)
                    .build());
            payment.setStatus(PaymentStatus.REFUNDED.name());
            paymentRepository.save(payment);
            refundedTotal = refundedTotal.add(amount);
            if (cashSessionId != null && PaymentMethod.CASH.name().equals(payment.getMethod())) {
                cashSessionService.recordMovement(cashSessionId, CashMovementType.REFUND,
                        amount.negate(), "Storno " + original.getInvoiceNumber(),
                        "INVOICE", original.getId().toString(), actor);
            }
        }

        original.setStatus(InvoiceStatus.STORNO.name());
        original.setStornoReason(trim(reason, 500));
        original.setRefundedTotal(TaxService.money(refundedTotal));
        original.setPaidTotal(new BigDecimal("0.00"));
        original.setUpdatedAt(now);
        invoiceRepository.save(original);

        Invoice storno = Invoice.builder()
                .invoiceNumber(invoiceNumberService.nextInvoiceNumber(original.getBranchId()))
                .branchId(original.getBranchId())
                .bookingId(original.getBookingId())
                .customerId(original.getCustomerId())
                .status(InvoiceStatus.STORNO.name())
                .taxMode(original.getTaxMode())
                .taxRate(original.getTaxRate())
                .currency(original.getCurrency())
                .netTotal(original.getNetTotal().negate())
                .vatTotal(original.getVatTotal().negate())
                .grossTotal(original.getGrossTotal().negate())
                .discountTotal(original.getDiscountTotal().negate())
                .tipTotal(original.getTipTotal().negate())
                .amountDue(original.getAmountDue().negate())
                .paidTotal(new BigDecimal("0.00"))
                .refundedTotal(new BigDecimal("0.00"))
                .serviceDate(original.getServiceDate())
                .issuedAt(now)
                .sellerName(original.getSellerName())
                .sellerAddress(original.getSellerAddress())
                .sellerTaxNumber(original.getSellerTaxNumber())
                .sellerVatId(original.getSellerVatId())
                .buyerName(original.getBuyerName())
                .buyerAddress(original.getBuyerAddress())
                .buyerEmail(original.getBuyerEmail())
                .stornoOfInvoiceId(original.getId())
                .stornoReason(trim(reason, 500))
                .note("Stornorechnung zu " + original.getInvoiceNumber())
                .loyaltyCustomerId(original.getLoyaltyCustomerId())
                .loyaltyTier(original.getLoyaltyTier())
                .voucherCode(original.getVoucherCode())
                .voucherDiscount(original.getVoucherDiscount().negate())
                .pointsRedeemed(-original.getPointsRedeemed())
                .pointsDiscount(original.getPointsDiscount().negate())
                .pointsEarned(-original.getPointsEarned())
                .pointsReversed(0)
                .redeemRestored(0)
                .createdBy(actor)
                .createdAt(now)
                .updatedAt(now)
                .build();
        storno = invoiceRepository.saveAndFlush(storno);

        List<InvoiceLine> stornoLines = new ArrayList<>();
        for (InvoiceLine line : originalLines) {
            stornoLines.add(InvoiceLine.builder()
                    .invoiceId(storno.getId())
                    .position(line.getPosition())
                    .lineType(line.getLineType())
                    .description(trim("Storno: " + line.getDescription(), 500))
                    .quantity(-line.getQuantity())
                    .unitPriceGross(line.getUnitPriceGross())
                    .discountShare(line.getDiscountShare().negate())
                    .netAmount(line.getNetAmount().negate())
                    .vatAmount(line.getVatAmount().negate())
                    .grossAmount(line.getGrossAmount().negate())
                    .taxRate(line.getTaxRate())
                    .taxCode(line.getTaxCode())
                    .revenueAccount(line.getRevenueAccount())
                    .serviceId(line.getServiceId())
                    .staffId(line.getStaffId())
                    .staffName(line.getStaffName())
                    .staffCommissionRate(line.getStaffCommissionRate())
                    .commissionAmount(line.getCommissionAmount() != null
                            ? line.getCommissionAmount().negate() : null)
                    .bookingItemId(line.getBookingItemId())
                    .createdAt(now)
                    .build());
        }
        stornoLines = lineRepository.saveAll(stornoLines);

        // S4-03: storno hoàn toàn bộ → trả điểm đã đổi, trừ toàn bộ điểm đã cộng.
        loyaltyCheckoutService.reverse(original, storno.getId().toString(), true, actor);

        TseSignature signature = tseSigningService.signStorno(storno, original, stornoLines, originalPayments);
        storno.setTseTxId(signature.txId());
        storno.setTseStatus(signature.status().name());
        invoiceRepository.save(storno);

        audit("INVOICE_STORNO", original.getId(), null,
                Map.of("stornoInvoiceId", storno.getId().toString(), "reason", reason), reason);
        return toResponse(storno);
    }

    // ==================== Query ====================

    @Transactional(readOnly = true)
    public InvoiceResponse get(UUID id) {
        return toResponse(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> payments(UUID invoiceId, UUID cashSessionId,
                                                  int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<Payment> result = invoiceId != null
                ? paymentRepository.findByInvoiceIdOrderByPaidAtDesc(invoiceId, pageable)
                : cashSessionId != null
                        ? paymentRepository.findByCashSessionIdOrderByPaidAtDesc(cashSessionId, pageable)
                        : paymentRepository.findAllByOrderByPaidAtDesc(pageable);
        return PageResponse.from(result.map(InvoiceService::toPayment));
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> byBooking(Long bookingId) {
        return invoiceRepository.findByBookingIdOrderByIssuedAtDesc(bookingId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(String status, Long bookingId, LocalDate from,
                                              LocalDate to, String invoiceNumber,
                                              int page, int size) {
        Specification<Invoice> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null && !status.isBlank()) {
                predicates.add(cb.equal(root.get("status"), status.trim().toUpperCase(Locale.ROOT)));
            }
            if (bookingId != null) {
                predicates.add(cb.equal(root.get("bookingId"), bookingId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("issuedAt"), from.atStartOfDay()));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("issuedAt"), to.plusDays(1).atStartOfDay()));
            }
            if (invoiceNumber != null && !invoiceNumber.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("invoiceNumber")),
                        "%" + invoiceNumber.trim().toLowerCase(Locale.ROOT) + "%"));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Invoice> result = invoiceRepository.findAll(spec,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                        Sort.by(Sort.Direction.DESC, "issuedAt")));
        return PageResponse.from(result.map(this::toResponse));
    }

    // ==================== Mapping ====================

    public InvoiceResponse toResponse(Invoice invoice) {
        List<InvoiceLine> lines = lineRepository.findByInvoiceIdOrderByPositionAsc(invoice.getId());
        List<Payment> payments = paymentRepository.findByInvoiceIdOrderByPaidAtAsc(invoice.getId());
        List<Refund> refunds = refundRepository.findByInvoiceIdOrderByRefundedAtAsc(invoice.getId());
        List<TipAllocationResponse> tips = tipService.allocationsOfInvoice(invoice.getId());
        TseTransaction tse = invoice.getTseTxId() != null
                ? tseTransactionRepository.findByTxId(invoice.getTseTxId()).orElse(null) : null;

        return InvoiceResponse.builder()
                .id(invoice.getId().toString())
                .invoiceNumber(invoice.getInvoiceNumber())
                .branchId(invoice.getBranchId())
                .bookingId(invoice.getBookingId())
                .customerId(invoice.getCustomerId() != null ? invoice.getCustomerId().toString() : null)
                .status(invoice.getStatus())
                .taxMode(invoice.getTaxMode())
                .taxRate(invoice.getTaxRate())
                .currency(invoice.getCurrency())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grossTotal(invoice.getGrossTotal())
                .discountTotal(invoice.getDiscountTotal())
                .tipTotal(invoice.getTipTotal())
                .amountDue(invoice.getAmountDue())
                .paidTotal(invoice.getPaidTotal())
                .refundedTotal(invoice.getRefundedTotal())
                .serviceDate(invoice.getServiceDate() != null ? invoice.getServiceDate().toString() : null)
                .issuedAt(format(invoice.getIssuedAt()))
                .sellerName(invoice.getSellerName())
                .sellerAddress(invoice.getSellerAddress())
                .sellerTaxNumber(invoice.getSellerTaxNumber())
                .sellerVatId(invoice.getSellerVatId())
                .buyerName(invoice.getBuyerName())
                .buyerAddress(invoice.getBuyerAddress())
                .buyerEmail(invoice.getBuyerEmail())
                .stornoOfInvoiceId(invoice.getStornoOfInvoiceId() != null
                        ? invoice.getStornoOfInvoiceId().toString() : null)
                .stornoReason(invoice.getStornoReason())
                .note(invoice.getNote())
                .smallBusinessNote(TaxMode.SMALL_BUSINESS.name().equals(invoice.getTaxMode())
                        ? properties.getSmallBusinessNote() : null)
                .tseTxId(invoice.getTseTxId() != null ? invoice.getTseTxId().toString() : null)
                .tseStatus(invoice.getTseStatus())
                .tseQrPayload(tse != null ? tse.getQrPayload() : null)
                .tseTxNumber(tse != null ? tse.getTxNumber() : null)
                .tseSerialNumber(tse != null ? tse.getSerialNumber() : null)
                .loyaltyCustomerId(invoice.getLoyaltyCustomerId() != null
                        ? invoice.getLoyaltyCustomerId().toString() : null)
                .loyaltyTier(invoice.getLoyaltyTier())
                .voucherCode(invoice.getVoucherCode())
                .voucherDiscount(invoice.getVoucherDiscount())
                .pointsRedeemed(invoice.getPointsRedeemed())
                .pointsDiscount(invoice.getPointsDiscount())
                .pointsEarned(invoice.getPointsEarned())
                .pointsReversed(invoice.getPointsReversed())
                .redeemRestored(invoice.getRedeemRestored())
                .lines(lines.stream().map(InvoiceService::toLine).toList())
                .payments(payments.stream().map(InvoiceService::toPayment).toList())
                .refunds(refunds.stream().map(InvoiceService::toRefund).toList())
                .tips(tips)
                .build();
    }

    private static InvoiceLineResponse toLine(InvoiceLine line) {
        return InvoiceLineResponse.builder()
                .id(line.getId().toString())
                .position(line.getPosition())
                .lineType(line.getLineType())
                .description(line.getDescription())
                .quantity(line.getQuantity())
                .unitPriceGross(line.getUnitPriceGross())
                .discountShare(line.getDiscountShare())
                .netAmount(line.getNetAmount())
                .vatAmount(line.getVatAmount())
                .grossAmount(line.getGrossAmount())
                .taxRate(line.getTaxRate())
                .taxCode(line.getTaxCode())
                .revenueAccount(line.getRevenueAccount())
                .serviceId(line.getServiceId())
                .staffId(line.getStaffId())
                .staffName(line.getStaffName())
                .staffCommissionRate(line.getStaffCommissionRate())
                .commissionAmount(line.getCommissionAmount())
                .build();
    }

    private static PaymentResponse toPayment(Payment payment) {
        return PaymentResponse.builder()
                .id(payment.getId().toString())
                .method(payment.getMethod())
                .amount(payment.getAmount())
                .tipAmount(payment.getTipAmount())
                .status(payment.getStatus())
                .paidAt(format(payment.getPaidAt()))
                .reference(payment.getReference())
                .cashSessionId(payment.getCashSessionId() != null
                        ? payment.getCashSessionId().toString() : null)
                .build();
    }

    private static RefundResponse toRefund(Refund refund) {
        return RefundResponse.builder()
                .id(refund.getId().toString())
                .paymentId(refund.getPaymentId().toString())
                .method(refund.getMethod())
                .amount(refund.getAmount())
                .reason(refund.getReason())
                .refundedAt(format(refund.getRefundedAt()))
                .build();
    }

    // ==================== Seed lines ====================

    private List<SeedLine> buildSeeds(CheckoutRequest request, Booking booking) {
        List<SeedLine> seeds = new ArrayList<>();
        if (request.getItems() != null && !request.getItems().isEmpty()) {
            for (CheckoutItemRequest item : request.getItems()) {
                int quantity = item.getQuantity() != null ? item.getQuantity() : 1;
                if (quantity <= 0) {
                    throw new AppException(ErrorCode.INVALID_REQUEST);
                }
                Service service = item.getServiceId() != null
                        ? serviceRepository.findById(item.getServiceId())
                                .orElseThrow(() -> new NotFoundException(
                                        "Service not found: " + item.getServiceId()))
                        : null;
                BigDecimal unit = item.getUnitPriceGross() != null
                        ? TaxService.money(item.getUnitPriceGross())
                        : service != null ? TaxService.money(BigDecimal.valueOf(service.getPrice())) : null;
                if (unit == null || unit.signum() < 0) {
                    throw new AppException(ErrorCode.INVALID_REQUEST);
                }
                String description = firstNonBlank(item.getDescription(),
                        service != null ? service.getName() : null);
                if (description == null) {
                    throw new AppException(ErrorCode.INVALID_REQUEST);
                }
                Long staffId = item.getStaffId() != null ? item.getStaffId()
                        : booking.getStaff() != null ? booking.getStaff().getId() : null;
                Staff staff = staffId != null ? staffRepository.findById(staffId).orElse(null) : null;
                seeds.add(new SeedLine(
                        service != null ? InvoiceLineType.SERVICE : InvoiceLineType.ADDON,
                        description,
                        quantity,
                        unit,
                        service != null ? service.getId() : null,
                        staff != null ? staff.getId() : null,
                        staff != null ? staff.getDisplayName() : null,
                        staff != null ? staff.getCommissionRate() : null,
                        item.getBookingItemId(),
                        service != null ? service.getTaxCode() : null,
                        service != null ? service.getRevenueAccount() : null));
            }
            return seeds;
        }

        List<BookingItem> bookingItems = bookingItemRepository
                .findByBookingIdOrderByStartAtAsc(booking.getId());
        if (!bookingItems.isEmpty()) {
            for (BookingItem item : bookingItems) {
                Staff staff = item.getStaff() != null ? item.getStaff() : booking.getStaff();
                seeds.add(new SeedLine(
                        InvoiceLineType.SERVICE,
                        item.getService().getName(),
                        1,
                        TaxService.money(item.getPrice()),
                        item.getService().getId(),
                        staff != null ? staff.getId() : null,
                        staff != null ? staff.getDisplayName() : null,
                        staff != null ? staff.getCommissionRate() : null,
                        item.getId(),
                        item.getService().getTaxCode(),
                        item.getService().getRevenueAccount()));
            }
            return seeds;
        }

        if (booking.getServiceId() != null) {
            Service service = serviceRepository.findById(booking.getServiceId()).orElse(null);
            if (service != null) {
                Staff staff = booking.getStaff();
                seeds.add(new SeedLine(
                        InvoiceLineType.SERVICE,
                        service.getName(),
                        1,
                        booking.getPriceSnapshot() != null
                                ? TaxService.money(booking.getPriceSnapshot())
                                : TaxService.money(BigDecimal.valueOf(service.getPrice())),
                        service.getId(),
                        staff != null ? staff.getId() : null,
                        staff != null ? staff.getDisplayName() : null,
                        staff != null ? staff.getCommissionRate() : null,
                        null,
                        service.getTaxCode(),
                        service.getRevenueAccount()));
            }
        }
        return seeds;
    }

    // ==================== Helpers ====================

    private void assertPayable(Booking booking) {
        String status = booking.getStatus() != null ? booking.getStatus() : BookingStatus.IN_SERVICE;
        if (BookingStatus.CANCELLED.equals(status)
                || BookingStatus.NO_SHOW.equals(status)
                || BookingStatus.EXPIRED.equals(status)) {
            throw new AppException(ErrorCode.BOOKING_NOT_PAYABLE);
        }
    }

    private Long resolveBranchId(Booking booking) {
        if (booking.getStaff() != null && booking.getStaff().getBranch() != null) {
            return booking.getStaff().getBranch().getId();
        }
        return branchRepository.findFirstByActiveTrueOrderByIdAsc()
                .map(Branch::getId)
                .orElseThrow(() -> new NotFoundException("No active branch"));
    }

    private LocalDate resolveServiceDate(CheckoutRequest request, Booking booking) {
        if (request.getServiceDate() != null) return request.getServiceDate();
        if (booking.getStartAt() != null) return booking.getStartAt().toLocalDate();
        if (booking.getPreferredDateTime() != null) return booking.getPreferredDateTime().toLocalDate();
        return LocalDate.now();
    }

    private String resolveBuyerName(CheckoutRequest request, Booking booking) {
        String explicit = firstNonBlank(request.getBuyerName());
        if (explicit != null) return trim(explicit, 255);
        String combined = ((booking.getFirstName() != null ? booking.getFirstName() : "")
                + " " + (booking.getLastName() != null ? booking.getLastName() : "")).trim();
        if (!combined.isBlank()) return trim(combined, 255);
        return booking.getUser() != null ? booking.getUser().getName() : null;
    }

    private String resolveBuyerAddress(CheckoutRequest request, Booking booking) {
        String explicit = firstNonBlank(request.getBuyerAddress());
        if (explicit != null) return trim(explicit, 500);
        return booking.getUser() != null ? trim(booking.getUser().getAddress(), 500) : null;
    }

    private void markBookingCompleted(Booking booking, Jwt jwt, LocalDateTime now) {
        String current = booking.getStatus() != null ? booking.getStatus() : BookingStatus.IN_SERVICE;
        if (BookingStatus.COMPLETED.equals(current)) {
            return;
        }
        booking.setStatus(BookingStatus.COMPLETED);
        bookingRepository.save(booking);
        historyRepository.save(BookingStatusHistory.builder()
                .booking(booking)
                .fromStatus(current)
                .toStatus(BookingStatus.COMPLETED)
                .actorId(jwt != null && jwt.getClaim("id") != null ? jwt.getClaimAsString("id") : null)
                .actorLabel(jwt != null && jwt.getSubject() != null ? jwt.getSubject() : "system")
                .actorRole(actorRole(jwt))
                .reason("POS-Abrechnung")
                .createdAt(now)
                .build());
    }

    private Invoice load(UUID id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Invoice not found: " + id));
    }

    private static PaymentMethod parseMethod(String value) {
        if (value == null || value.isBlank()) {
            throw new AppException(ErrorCode.INVALID_PAYMENT_METHOD);
        }
        try {
            return PaymentMethod.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.INVALID_PAYMENT_METHOD);
        }
    }

    private static String actor(Jwt jwt) {
        if (jwt == null) return "system";
        return jwt.getSubject() != null ? jwt.getSubject() : "system";
    }

    private static String actorRole(Jwt jwt) {
        String scope = jwt != null ? jwt.getClaimAsString("scope") : null;
        return scope != null && !scope.isBlank() ? scope.split(" ")[0] : "SYSTEM";
    }

    private void audit(String action, UUID entityId, Object before, Object after, String reason) {
        try {
            auditService.record(action, "INVOICE", entityId, before, after, reason);
        } catch (RuntimeException ignored) {
            // Audit không chặn nghiệp vụ.
        }
    }

    private static Map<String, Object> summary(Invoice invoice) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("invoiceNumber", invoice.getInvoiceNumber());
        map.put("bookingId", invoice.getBookingId());
        map.put("amountDue", invoice.getAmountDue());
        map.put("taxMode", invoice.getTaxMode());
        map.put("taxRate", invoice.getTaxRate());
        return map;
    }

    private static <T> BigDecimal sum(List<T> values, java.util.function.Function<T, BigDecimal> getter) {
        return TaxService.money(values.stream()
                .map(getter)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private static String trim(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static String format(LocalDateTime value) {
        return value != null ? value.format(DATE_TIME) : null;
    }

    private record SeedLine(InvoiceLineType lineType, String description, int quantity,
                            BigDecimal unitPriceGross, Long serviceId, Long staffId,
                            String staffName, BigDecimal commissionRate, Long bookingItemId,
                            String taxCode, String revenueAccount) {
        BigDecimal grossBefore() {
            return TaxService.money(unitPriceGross.multiply(BigDecimal.valueOf(quantity)));
        }
    }
}
