package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.billing.dto.TipAllocationResponse;
import com.ttnails.booking_service.billing.dto.TipPayoutRequest;
import com.ttnails.booking_service.billing.dto.TipPayoutResponse;
import com.ttnails.booking_service.billing.dto.TipShareRequest;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.entity.TipAllocation;
import com.ttnails.booking_service.billing.entity.TipPayout;
import com.ttnails.booking_service.billing.model.CashMovementType;
import com.ttnails.booking_service.billing.model.TipKind;
import com.ttnails.booking_service.billing.model.TipStatus;
import com.ttnails.booking_service.billing.repository.TipAllocationRepository;
import com.ttnails.booking_service.billing.repository.TipPayoutRepository;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Tip 80/20 + payout + dữ liệu commission (S3-06, D15).
 *
 * <p>Tip không chịu VAT, không tính loyalty. Mặc định 80% chia cho thợ theo tỷ trọng
 * doanh thu dòng dịch vụ, 20% house. Có thể phân bổ thủ công qua
 * {@code tipDistribution} (tổng phải khớp tip).</p>
 */
@Service
@RequiredArgsConstructor
public class TipService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final TipAllocationRepository allocationRepository;
    private final TipPayoutRepository payoutRepository;
    private final StaffRepository staffRepository;
    private final CashSessionService cashSessionService;
    private final BillingProperties properties;

    /**
     * Tạo allocation cho một hoá đơn. Gọi bên trong transaction checkout.
     *
     * @param lines dòng SERVICE/ADDON đã lưu (dùng để chia theo doanh thu/thợ)
     */
    @Transactional
    public List<TipAllocation> allocate(Invoice invoice, BigDecimal tipTotal,
                                        List<TipShareRequest> distribution,
                                        List<InvoiceLine> lines, String actor) {
        BigDecimal tip = TaxService.money(tipTotal);
        if (tip.signum() <= 0) {
            return List.of();
        }
        List<TipAllocation> allocations;
        if (distribution != null && !distribution.isEmpty()) {
            allocations = allocateExplicit(invoice, tip, distribution);
        } else {
            allocations = allocateDefault(invoice, tip, lines);
        }
        return allocationRepository.saveAll(allocations);
    }

    private List<TipAllocation> allocateExplicit(Invoice invoice, BigDecimal tip,
                                                 List<TipShareRequest> distribution) {
        BigDecimal sum = distribution.stream()
                .map(TipShareRequest::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (TaxService.money(sum).compareTo(tip) != 0) {
            throw new AppException(ErrorCode.TIP_DISTRIBUTION_MISMATCH);
        }
        List<TipAllocation> allocations = new ArrayList<>();
        for (TipShareRequest share : distribution) {
            Staff staff = loadStaff(share.getStaffId());
            BigDecimal amount = TaxService.money(share.getAmount());
            allocations.add(TipAllocation.builder()
                    .invoiceId(invoice.getId())
                    .staffId(staff.getId())
                    .staffName(staff.getDisplayName())
                    .kind(TipKind.STAFF.name())
                    .amount(amount)
                    .sharePercent(percent(amount, tip))
                    .status(TipStatus.PENDING.name())
                    .createdAt(LocalDateTime.now())
                    .build());
        }
        return allocations;
    }

    private List<TipAllocation> allocateDefault(Invoice invoice, BigDecimal tip,
                                                List<InvoiceLine> lines) {
        // Tổng doanh thu theo thợ (sau discount) làm tỷ trọng chia 80%.
        Map<Long, BigDecimal> weights = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        for (InvoiceLine line : lines) {
            if (line.getStaffId() == null || TipKind.HOUSE.name().equals(line.getLineType())) {
                continue;
            }
            weights.merge(line.getStaffId(),
                    line.getGrossAmount() != null ? line.getGrossAmount() : BigDecimal.ZERO,
                    BigDecimal::add);
            if (line.getStaffName() != null) {
                names.putIfAbsent(line.getStaffId(), line.getStaffName());
            }
        }

        List<TipAllocation> allocations = new ArrayList<>();
        if (weights.isEmpty()) {
            allocations.add(houseAllocation(invoice, tip, tip));
            return allocations;
        }

        BigDecimal staffShare = properties.getTipStaffShare() != null
                ? properties.getTipStaffShare() : new BigDecimal("0.80");
        BigDecimal staffTip = TaxService.money(tip.multiply(staffShare));
        BigDecimal houseTip = TaxService.money(tip.subtract(staffTip));

        BigDecimal weightTotal = weights.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (weightTotal.signum() <= 0) {
            allocations.add(houseAllocation(invoice, tip, tip));
            return allocations;
        }

        BigDecimal allocated = BigDecimal.ZERO;
        List<Map.Entry<Long, BigDecimal>> entries = new ArrayList<>(weights.entrySet());
        for (int i = 0; i < entries.size(); i++) {
            Map.Entry<Long, BigDecimal> entry = entries.get(i);
            BigDecimal amount = i == entries.size() - 1
                    ? TaxService.money(staffTip.subtract(allocated))
                    : TaxService.money(staffTip.multiply(entry.getValue())
                            .divide(weightTotal, 2, RoundingMode.HALF_UP));
            allocated = allocated.add(amount);
            if (amount.signum() <= 0) continue;
            allocations.add(TipAllocation.builder()
                    .invoiceId(invoice.getId())
                    .staffId(entry.getKey())
                    .staffName(names.get(entry.getKey()))
                    .kind(TipKind.STAFF.name())
                    .amount(amount)
                    .sharePercent(percent(amount, tip))
                    .status(TipStatus.PENDING.name())
                    .createdAt(LocalDateTime.now())
                    .build());
        }
        if (houseTip.signum() > 0) {
            allocations.add(houseAllocation(invoice, houseTip, tip));
        }
        return allocations;
    }

    private TipAllocation houseAllocation(Invoice invoice, BigDecimal amount, BigDecimal tip) {
        return TipAllocation.builder()
                .invoiceId(invoice.getId())
                .staffId(null)
                .staffName("Haus")
                .kind(TipKind.HOUSE.name())
                .amount(TaxService.money(amount))
                .sharePercent(percent(amount, tip))
                .status(TipStatus.PENDING.name())
                .createdAt(LocalDateTime.now())
                .build();
    }

    // ==================== Payout ====================

    @Transactional
    public TipPayoutResponse payout(TipPayoutRequest request, String actor) {
        if (request.getPeriodFrom().isAfter(request.getPeriodTo())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        Staff staff = loadStaff(request.getStaffId());
        List<TipAllocation> pending = allocationRepository.findPendingForStaffInPeriod(
                staff.getId(), request.getPeriodFrom(), request.getPeriodTo());
        if (pending.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        BigDecimal total = TaxService.money(pending.stream()
                .map(TipAllocation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        LocalDateTime now = LocalDateTime.now();
        TipPayout payout = payoutRepository.save(TipPayout.builder()
                .staffId(staff.getId())
                .staffName(staff.getDisplayName())
                .periodFrom(request.getPeriodFrom())
                .periodTo(request.getPeriodTo())
                .totalAmount(total)
                .status(TipStatus.PAID.name())
                .paidAt(now)
                .createdBy(actor)
                .createdAt(now)
                .build());

        pending.forEach(a -> {
            a.setStatus(TipStatus.PAID.name());
            a.setTipPayoutId(payout.getId());
        });
        allocationRepository.saveAll(pending);

        // Tip payout bằng tiền mặt làm giảm quỹ nếu có ca mở.
        try {
            var session = cashSessionService.current(
                    staff.getBranch() != null ? staff.getBranch().getId() : null);
            if (session != null) {
                cashSessionService.recordMovement(
                        UUID.fromString(session.getId()), CashMovementType.TIP_PAYOUT,
                        total.negate(),
                        "Trinkgeldauszahlung " + staff.getDisplayName(),
                        "TIP_PAYOUT", payout.getId().toString(), actor);
            }
        } catch (RuntimeException ignored) {
            // Không chặn payout nếu chưa có ca quỹ.
        }

        return toResponse(payout, pending.size());
    }

    @Transactional(readOnly = true)
    public PageResponse<TipPayoutResponse> payouts(int page, int size) {
        var result = payoutRepository.findAllByOrderByPaidAtDesc(
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageResponse.from(result.map(p -> toResponse(p, 0)));
    }

    @Transactional(readOnly = true)
    public List<TipAllocationResponse> allocationsOfInvoice(UUID invoiceId) {
        return allocationRepository.findByInvoiceIdOrderByCreatedAtAsc(invoiceId).stream()
                .map(TipService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TipAllocationResponse> allocationsInPeriod(java.time.LocalDate from,
                                                           java.time.LocalDate to) {
        return allocationRepository.findAllInPeriod(from, to).stream()
                .map(TipService::toResponse)
                .toList();
    }

    // ==================== Mapper ====================

    public static TipAllocationResponse toResponse(TipAllocation allocation) {
        return TipAllocationResponse.builder()
                .id(allocation.getId().toString())
                .invoiceId(allocation.getInvoiceId().toString())
                .staffId(allocation.getStaffId())
                .staffName(allocation.getStaffName())
                .kind(allocation.getKind())
                .amount(allocation.getAmount())
                .sharePercent(allocation.getSharePercent())
                .status(allocation.getStatus())
                .tipPayoutId(allocation.getTipPayoutId() != null
                        ? allocation.getTipPayoutId().toString() : null)
                .build();
    }

    private TipPayoutResponse toResponse(TipPayout payout, int allocationCount) {
        return TipPayoutResponse.builder()
                .id(payout.getId().toString())
                .staffId(payout.getStaffId())
                .staffName(payout.getStaffName())
                .periodFrom(payout.getPeriodFrom().toString())
                .periodTo(payout.getPeriodTo().toString())
                .totalAmount(payout.getTotalAmount())
                .allocationCount(allocationCount)
                .status(payout.getStatus())
                .paidAt(payout.getPaidAt() != null ? payout.getPaidAt().format(DATE_TIME) : null)
                .build();
    }

    private Staff loadStaff(Long staffId) {
        return staffRepository.findById(staffId)
                .orElseThrow(() -> new NotFoundException("Staff not found: " + staffId));
    }

    private static BigDecimal percent(BigDecimal amount, BigDecimal total) {
        if (total == null || total.signum() <= 0) return BigDecimal.ZERO;
        return amount.multiply(new BigDecimal("100"))
                .divide(total, 2, RoundingMode.HALF_UP);
    }

    /** Tổng tip đã chia theo thợ trong kỳ — dùng cho báo cáo commission. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> tipTotalsByStaff(java.time.LocalDate from, java.time.LocalDate to) {
        return allocationRepository.findAllInPeriod(from, to).stream()
                .filter(a -> a.getStaffId() != null)
                .collect(Collectors.groupingBy(TipAllocation::getStaffId,
                        Collectors.reducing(BigDecimal.ZERO, TipAllocation::getAmount, BigDecimal::add)));
    }
}
