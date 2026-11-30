package com.ttnails.booking_service.promotion.service;

import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.promotion.dto.*;
import com.ttnails.booking_service.promotion.entity.Voucher;
import com.ttnails.booking_service.promotion.entity.VoucherRedemption;
import com.ttnails.booking_service.promotion.model.VoucherType;
import com.ttnails.booking_service.promotion.repository.VoucherRedemptionRepository;
import com.ttnails.booking_service.promotion.repository.VoucherRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Voucher (S4-06): CRUD, validate, usage limit, expiry, stacking.
 *
 * <p>Checkout gọi {@link #prepare} trong cùng transaction: row voucher bị khóa
 * {@code SELECT ... FOR UPDATE} để hai checkout song song không vượt usage limit.
 * Hết hạn giữa lúc validate và checkout → 409 {@code VOUCHER_EXPIRED}.</p>
 */
@Service
@RequiredArgsConstructor
public class VoucherService {

    private final VoucherRepository voucherRepository;
    private final VoucherRedemptionRepository redemptionRepository;

    // ==================== CRUD ====================

    @Transactional
    public VoucherResponse create(VoucherRequest request) {
        String code = normalizeCode(request.getCode());
        if (voucherRepository.existsByCodeIgnoreCase(code)) {
            throw new AppException(ErrorCode.DATA_INTEGRITY_VIOLATION);
        }
        Voucher voucher = Voucher.builder()
                .code(code)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .usedCount(0)
                .build();
        apply(voucher, request);
        return toResponse(voucherRepository.save(voucher));
    }

    @Transactional
    public VoucherResponse update(UUID id, VoucherRequest request) {
        Voucher voucher = load(id);
        String code = normalizeCode(request.getCode());
        if (!voucher.getCode().equalsIgnoreCase(code)
                && voucherRepository.existsByCodeIgnoreCase(code)) {
            throw new AppException(ErrorCode.DATA_INTEGRITY_VIOLATION);
        }
        voucher.setCode(code);
        apply(voucher, request);
        voucher.setUpdatedAt(LocalDateTime.now());
        return toResponse(voucherRepository.save(voucher));
    }

    @Transactional
    public VoucherResponse deactivate(UUID id) {
        Voucher voucher = load(id);
        voucher.setActive(false);
        voucher.setUpdatedAt(LocalDateTime.now());
        return toResponse(voucherRepository.save(voucher));
    }

    @Transactional(readOnly = true)
    public VoucherResponse get(UUID id) {
        return toResponse(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<VoucherResponse> list(Boolean active, String code, int page, int size) {
        Specification<Voucher> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (code != null && !code.isBlank()) {
                predicates.add(cb.like(cb.upper(root.get("code")),
                        "%" + code.trim().toUpperCase(Locale.ROOT) + "%"));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Voucher> result = voucherRepository.findAll(spec,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                        Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(result.map(VoucherService::toResponse));
    }

    @Transactional(readOnly = true)
    public PageResponse<VoucherRedemptionResponse> redemptions(UUID voucherId, int page, int size) {
        Page<VoucherRedemption> result = redemptionRepository.findByVoucherIdOrderByCreatedAtDesc(
                voucherId, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageResponse.from(result.map(VoucherService::toRedemption));
    }

    // ==================== Validate / checkout ====================

    /** Kiểm tra không tiêu lượt — dùng cho màn hình nhập voucher. */
    @Transactional(readOnly = true)
    public VoucherValidateResponse validate(String code, UUID customerId, BigDecimal billAmount,
                                            BigDecimal manualDiscount) {
        LocalDateTime now = LocalDateTime.now();
        BigDecimal bill = money(billAmount);
        BigDecimal manual = money(manualDiscount);
        Voucher voucher = voucherRepository.findByCodeIgnoreCase(normalizeCode(code)).orElse(null);
        if (voucher == null) {
            return VoucherValidateResponse.builder()
                    .code(code)
                    .applicable(false)
                    .discount(BigDecimal.ZERO)
                    .billAfterDiscount(bill)
                    .reason(ErrorCode.VOUCHER_NOT_FOUND.getMessage())
                    .build();
        }
        try {
            assertUsable(voucher, customerId, bill, manual, now);
            BigDecimal discount = discount(voucher, bill);
            return VoucherValidateResponse.builder()
                    .code(voucher.getCode())
                    .applicable(true)
                    .discount(discount)
                    .billAfterDiscount(money(bill.subtract(discount)))
                    .type(voucher.getVoucherType())
                    .value(voucher.getValue())
                    .build();
        } catch (AppException ex) {
            return VoucherValidateResponse.builder()
                    .code(voucher.getCode())
                    .applicable(false)
                    .discount(BigDecimal.ZERO)
                    .billAfterDiscount(bill)
                    .reason(ex.getMessage())
                    .type(voucher.getVoucherType())
                    .value(voucher.getValue())
                    .build();
        }
    }

    /**
     * Khóa voucher và tính discount cho checkout. Ném 4xx/409 nếu không dùng được.
     */
    @Transactional
    public AppliedVoucher prepare(String code, UUID customerId, BigDecimal billAmount,
                                  BigDecimal manualDiscount) {
        Voucher voucher = voucherRepository.findByCodeForUpdate(normalizeCode(code))
                .orElseThrow(() -> new AppException(ErrorCode.VOUCHER_NOT_FOUND));
        BigDecimal bill = money(billAmount);
        assertUsable(voucher, customerId, bill, money(manualDiscount), LocalDateTime.now());
        BigDecimal discount = discount(voucher, bill);
        return new AppliedVoucher(voucher.getId(), voucher.getCode(), discount);
    }

    /** Ghi nhận đã dùng sau khi hoá đơn được tạo; cùng transaction với checkout. */
    @Transactional
    public void recordRedemption(UUID voucherId, UUID customerId, Long bookingId,
                                 UUID invoiceId, BigDecimal amount) {
        Voucher voucher = voucherRepository.findById(voucherId)
                .orElseThrow(() -> new AppException(ErrorCode.VOUCHER_NOT_FOUND));
        if (redemptionRepository.existsByVoucherIdAndBookingId(voucherId, bookingId)) {
            throw new AppException(ErrorCode.VOUCHER_ALREADY_REDEEMED);
        }
        if (!voucher.hasUsesLeft()) {
            throw new AppException(ErrorCode.VOUCHER_USAGE_LIMIT_REACHED);
        }
        voucher.setUsedCount(voucher.getUsedCount() + 1);
        voucher.setUpdatedAt(LocalDateTime.now());
        voucherRepository.save(voucher);
        redemptionRepository.save(VoucherRedemption.builder()
                .voucherId(voucherId)
                .customerId(customerId)
                .bookingId(bookingId)
                .invoiceId(invoiceId)
                .amount(money(amount))
                .createdAt(LocalDateTime.now())
                .build());
    }

    private void assertUsable(Voucher voucher, UUID customerId, BigDecimal bill,
                              BigDecimal manualDiscount, LocalDateTime now) {
        if (!voucher.isActive()) {
            throw new AppException(ErrorCode.VOUCHER_INACTIVE);
        }
        if (now.isBefore(voucher.getStartAt())) {
            throw new AppException(ErrorCode.VOUCHER_NOT_STARTED);
        }
        if (now.isAfter(voucher.getEndAt())) {
            throw new AppException(ErrorCode.VOUCHER_EXPIRED);
        }
        if (!voucher.hasUsesLeft()) {
            throw new AppException(ErrorCode.VOUCHER_USAGE_LIMIT_REACHED);
        }
        if (customerId != null && voucher.getPerCustomerLimit() != null
                && redemptionRepository.countByVoucherIdAndCustomerId(voucher.getId(), customerId)
                >= voucher.getPerCustomerLimit()) {
            throw new AppException(ErrorCode.VOUCHER_CUSTOMER_LIMIT_REACHED);
        }
        if (bill.compareTo(voucher.getMinSpend()) < 0) {
            throw new AppException(ErrorCode.VOUCHER_MIN_SPEND_NOT_MET);
        }
        if (manualDiscount.signum() > 0 && !voucher.isStackingAllowed()) {
            throw new AppException(ErrorCode.VOUCHER_NOT_STACKABLE);
        }
    }

    private BigDecimal discount(Voucher voucher, BigDecimal bill) {
        BigDecimal discount;
        if (VoucherType.FIXED == VoucherType.parse(voucher.getVoucherType())) {
            discount = voucher.getValue();
        } else {
            discount = bill.multiply(voucher.getValue())
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        }
        return money(discount.min(bill).max(BigDecimal.ZERO));
    }

    // ==================== Helpers ====================

    private void apply(Voucher voucher, VoucherRequest request) {
        VoucherType type = VoucherType.parse(request.getType());
        if (type == VoucherType.PERCENT && request.getValue().compareTo(new BigDecimal("100")) > 0) {
            throw new AppException(ErrorCode.VOUCHER_VALUE_INVALID);
        }
        if (request.getEndAt().isBefore(request.getStartAt())
                || request.getEndAt().isEqual(request.getStartAt())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        voucher.setDescription(request.getDescription());
        voucher.setVoucherType(type.name());
        voucher.setValue(money(request.getValue()));
        voucher.setMinSpend(money(request.getMinSpend()));
        voucher.setMaxUses(request.getMaxUses());
        voucher.setPerCustomerLimit(request.getPerCustomerLimit());
        voucher.setStartAt(request.getStartAt());
        voucher.setEndAt(request.getEndAt());
        voucher.setStackingAllowed(request.isStackingAllowed());
        voucher.setActive(request.getActive() == null || request.getActive());
    }

    private Voucher load(UUID id) {
        return voucherRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Voucher not found: " + id));
    }

    private static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private static BigDecimal money(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    public static VoucherResponse toResponse(Voucher voucher) {
        return VoucherResponse.builder()
                .id(voucher.getId().toString())
                .code(voucher.getCode())
                .description(voucher.getDescription())
                .type(voucher.getVoucherType())
                .value(voucher.getValue())
                .minSpend(voucher.getMinSpend())
                .maxUses(voucher.getMaxUses())
                .usedCount(voucher.getUsedCount())
                .perCustomerLimit(voucher.getPerCustomerLimit())
                .startAt(voucher.getStartAt())
                .endAt(voucher.getEndAt())
                .stackingAllowed(voucher.isStackingAllowed())
                .active(voucher.isActive())
                .currentlyUsable(voucher.isCurrentlyUsable(LocalDateTime.now()))
                .createdAt(voucher.getCreatedAt())
                .updatedAt(voucher.getUpdatedAt())
                .build();
    }

    private static VoucherRedemptionResponse toRedemption(VoucherRedemption redemption) {
        return VoucherRedemptionResponse.builder()
                .id(redemption.getId().toString())
                .voucherId(redemption.getVoucherId().toString())
                .customerId(redemption.getCustomerId() != null
                        ? redemption.getCustomerId().toString() : null)
                .bookingId(redemption.getBookingId())
                .invoiceId(redemption.getInvoiceId().toString())
                .amount(redemption.getAmount())
                .createdAt(redemption.getCreatedAt())
                .build();
    }

    /** Kết quả prepare nội bộ cho checkout. */
    public record AppliedVoucher(UUID voucherId, String code, BigDecimal discount) {
    }
}
