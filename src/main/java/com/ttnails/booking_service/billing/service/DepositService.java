package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.billing.dto.*;
import com.ttnails.booking_service.billing.entity.Deposit;
import com.ttnails.booking_service.billing.entity.DepositPolicy;
import com.ttnails.booking_service.billing.gateway.ManualPaymentGateway;
import com.ttnails.booking_service.billing.model.CashMovementType;
import com.ttnails.booking_service.billing.model.DepositStatus;
import com.ttnails.booking_service.billing.model.PaymentMethod;
import com.ttnails.booking_service.billing.repository.DepositPolicyRepository;
import com.ttnails.booking_service.billing.repository.DepositRepository;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.entity.BookingItem;
import com.ttnails.booking_service.bookings.repository.BookingItemRepository;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Cọc booking (S3-03, D4). MVP ghi nhận thủ công qua {@link ManualPaymentGateway};
 * chính sách bật/tắt + % nằm trong DB nên admin đổi không cần deploy.
 */
@Service
@RequiredArgsConstructor
public class DepositService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final DepositRepository depositRepository;
    private final DepositPolicyRepository policyRepository;
    private final BookingRepository bookingRepository;
    private final BookingItemRepository bookingItemRepository;
    private final CashSessionService cashSessionService;
    private final BillingProperties properties;
    private final ManualPaymentGateway manualGateway;

    // ==================== Policy ====================

    @Transactional
    public DepositPolicyResponse policy() {
        return toPolicyResponse(currentPolicy());
    }

    @Transactional
    public DepositPolicyResponse updatePolicy(DepositPolicyRequest request) {
        DepositPolicy policy = currentPolicy();
        policy.setEnabled(request.isEnabled());
        if (request.getPercent() != null) {
            policy.setPercent(TaxService.money(request.getPercent()));
        }
        policy.setUpdatedAt(LocalDateTime.now());
        policy = policyRepository.save(policy);
        return toPolicyResponse(policy);
    }

    @Transactional
    public DepositPolicy currentPolicy() {
        return policyRepository.findById(DepositPolicy.SINGLETON_ID)
                .orElseGet(() -> policyRepository.save(DepositPolicy.builder()
                        .id(DepositPolicy.SINGLETON_ID)
                        .enabled(properties.isDepositEnabled())
                        .percent(TaxService.money(properties.getDepositPercent()))
                        .updatedAt(LocalDateTime.now())
                        .build()));
    }

    // ==================== Deposit lifecycle ====================

    @Transactional
    public DepositResponse create(DepositRequest request, String actor) {
        Booking booking = bookingRepository.findById(request.getBookingId())
                .orElseThrow(() -> new NotFoundException("Booking not found: " + request.getBookingId()));
        if ("storniert".equalsIgnoreCase(booking.getStatus())
                || "abgelaufen".equalsIgnoreCase(booking.getStatus())) {
            throw new AppException(ErrorCode.BOOKING_NOT_PAYABLE);
        }

        BigDecimal amount;
        if (request.getAmount() != null) {
            amount = TaxService.money(request.getAmount());
        } else {
            DepositPolicy policy = currentPolicy();
            if (!policy.isEnabled()) {
                throw new AppException(ErrorCode.DEPOSIT_DISABLED);
            }
            amount = suggestedAmount(booking, policy.getPercent());
        }
        if (amount.signum() <= 0) {
            throw new AppException(ErrorCode.INVALID_AMOUNT);
        }

        PaymentMethod method = request.getMethod() != null
                ? parseMethod(request.getMethod()) : PaymentMethod.BANK_TRANSFER;
        LocalDateTime now = LocalDateTime.now();
        Deposit deposit = Deposit.builder()
                .bookingId(booking.getId())
                .amount(amount)
                .method(method.name())
                .status(DepositStatus.PAID.name())
                .gateway(manualGateway.name())
                .note(request.getNote())
                .paidAt(now)
                .createdBy(actor)
                .createdAt(now)
                .build();
        String gatewayReference = request.getReference() != null && !request.getReference().isBlank()
                ? request.getReference().trim() : manualGateway.charge(deposit);
        deposit.setGatewayReference(gatewayReference);
        deposit = depositRepository.save(deposit);

        if (method == PaymentMethod.CASH) {
            UUID sessionId = cashSessionService.attachSession(branchOf(booking), actor);
            cashSessionService.recordMovement(sessionId, CashMovementType.DEPOSIT, amount,
                    "Anzahlung Termin #" + booking.getId(), "DEPOSIT",
                    deposit.getId().toString(), actor);
        }
        return toResponse(deposit);
    }

    @Transactional
    public DepositResponse refund(UUID depositId, DepositRefundRequest request, String actor) {
        Deposit deposit = depositRepository.findById(depositId)
                .orElseThrow(() -> new NotFoundException("Deposit not found: " + depositId));
        if (!DepositStatus.PAID.name().equals(deposit.getStatus())) {
            throw new AppException(ErrorCode.DEPOSIT_NOT_REFUNDABLE);
        }
        String reason = request.getReason() != null ? request.getReason().trim() : "";
        if (reason.isEmpty()) {
            throw new AppException(ErrorCode.REASON_REQUIRED);
        }
        LocalDateTime now = LocalDateTime.now();
        manualGateway.refund(deposit, reason);
        deposit.setStatus(DepositStatus.REFUNDED.name());
        deposit.setRefundedAt(now);
        deposit.setRefundReason(trim(reason, 500));
        depositRepository.save(deposit);

        if (PaymentMethod.CASH.name().equals(deposit.getMethod())) {
            UUID sessionId = cashSessionService.findOpenId(null);
            if (sessionId != null) {
                cashSessionService.recordMovement(sessionId, CashMovementType.REFUND,
                        deposit.getAmount().negate(),
                        "Anzahlung erstattet #" + deposit.getBookingId(), "DEPOSIT",
                        deposit.getId().toString(), actor);
            }
        }
        return toResponse(deposit);
    }

    @Transactional
    public DepositResponse cancel(UUID depositId, String actor) {
        Deposit deposit = depositRepository.findById(depositId)
                .orElseThrow(() -> new NotFoundException("Deposit not found: " + depositId));
        if (DepositStatus.CANCELLED.name().equals(deposit.getStatus())
                || DepositStatus.REFUNDED.name().equals(deposit.getStatus())) {
            throw new AppException(ErrorCode.DEPOSIT_NOT_REFUNDABLE);
        }
        deposit.setStatus(DepositStatus.CANCELLED.name());
        depositRepository.save(deposit);
        return toResponse(deposit);
    }

    // ==================== Query ====================

    @Transactional(readOnly = true)
    public List<DepositResponse> byBooking(Long bookingId) {
        return depositRepository.findByBookingIdOrderByCreatedAtDesc(bookingId).stream()
                .map(DepositService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<DepositResponse> list(Long bookingId, int page, int size) {
        Page<Deposit> result = bookingId != null
                ? depositRepository.findByBookingIdOrderByCreatedAtDesc(bookingId,
                        PageRequest.of(Math.max(page, 0), clampSize(size)))
                : depositRepository.findAllByOrderByCreatedAtDesc(
                        PageRequest.of(Math.max(page, 0), clampSize(size)));
        return PageResponse.from(result.map(DepositService::toResponse));
    }

    @Transactional(readOnly = true)
    public DepositResponse get(UUID id) {
        return depositRepository.findById(id).map(DepositService::toResponse)
                .orElseThrow(() -> new NotFoundException("Deposit not found: " + id));
    }

    /** Số tiền cọc gợi ý cho một booking — dùng ở UI checkout/booking detail. */
    @Transactional(readOnly = true)
    public BigDecimal suggestedAmount(Booking booking, BigDecimal percent) {
        BigDecimal base = bookingValue(booking);
        if (base.signum() <= 0) {
            return new BigDecimal("0.00");
        }
        BigDecimal pct = percent != null ? percent : BigDecimal.ZERO;
        return TaxService.money(base.multiply(pct).divide(HUNDRED, 2, RoundingMode.HALF_UP));
    }

    /** Giá trị booking trước tip/thuế — dùng làm base tính %. */
    public BigDecimal bookingValue(Booking booking) {
        List<BookingItem> items = bookingItemRepository
                .findByBookingIdOrderByStartAtAsc(booking.getId());
        if (!items.isEmpty()) {
            return TaxService.money(items.stream()
                    .map(BookingItem::getPrice)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        if (booking.getPriceSnapshot() != null) {
            return TaxService.money(booking.getPriceSnapshot());
        }
        return new BigDecimal("0.00");
    }

    // ==================== Helpers ====================

    private Long branchOf(Booking booking) {
        return booking.getStaff() != null && booking.getStaff().getBranch() != null
                ? booking.getStaff().getBranch().getId() : null;
    }

    private static PaymentMethod parseMethod(String value) {
        try {
            return PaymentMethod.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.INVALID_PAYMENT_METHOD);
        }
    }

    private static DepositPolicyResponse toPolicyResponse(DepositPolicy policy) {
        return DepositPolicyResponse.builder()
                .enabled(policy.isEnabled())
                .percent(policy.getPercent())
                .updatedAt(policy.getUpdatedAt() != null ? policy.getUpdatedAt().format(DATE_TIME) : null)
                .build();
    }

    private static DepositResponse toResponse(Deposit deposit) {
        return DepositResponse.builder()
                .id(deposit.getId().toString())
                .bookingId(deposit.getBookingId())
                .amount(deposit.getAmount())
                .method(deposit.getMethod())
                .status(deposit.getStatus())
                .gateway(deposit.getGateway())
                .gatewayReference(deposit.getGatewayReference())
                .note(deposit.getNote())
                .paidAt(deposit.getPaidAt() != null ? deposit.getPaidAt().format(DATE_TIME) : null)
                .refundedAt(deposit.getRefundedAt() != null ? deposit.getRefundedAt().format(DATE_TIME) : null)
                .refundReason(deposit.getRefundReason())
                .createdAt(deposit.getCreatedAt() != null ? deposit.getCreatedAt().format(DATE_TIME) : null)
                .build();
    }

    private static String trim(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static int clampSize(int size) {
        if (size <= 0) return 20;
        return Math.min(size, 100);
    }
}
