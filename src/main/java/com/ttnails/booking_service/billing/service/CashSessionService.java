package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.dto.*;
import com.ttnails.booking_service.billing.entity.CashMovement;
import com.ttnails.booking_service.billing.entity.CashSession;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.Payment;
import com.ttnails.booking_service.billing.entity.Refund;
import com.ttnails.booking_service.billing.entity.ZReport;
import com.ttnails.booking_service.billing.model.CashMovementType;
import com.ttnails.booking_service.billing.model.CashSessionStatus;
import com.ttnails.booking_service.billing.model.PaymentMethod;
import com.ttnails.booking_service.billing.repository.*;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.staff.repository.BranchRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Ca quỹ / Kassenbuch / Z-report (S3-07).
 *
 * <p>Mọi payment (kể cả card/bank) được gắn {@code cashSessionId} khi có ca mở để
 * Z-report có thể đối chiếu; chỉ payment CASH mới sinh bút toán quỹ. Đóng ca tính
 * {@code expected = tổng bút toán quỹ} và so với tiền đếm thực tế.</p>
 */
@Service
@RequiredArgsConstructor
public class CashSessionService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final CashSessionRepository sessionRepository;
    private final CashMovementRepository movementRepository;
    private final ZReportRepository zReportRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceNumberService invoiceNumberService;
    private final BranchRepository branchRepository;

    // ==================== Mở / tra cứu ====================

    @Transactional
    public CashSessionResponse open(CashSessionOpenRequest request, String actor) {
        Long branchId = request.getBranchId() != null ? request.getBranchId() : defaultBranchId();
        sessionRepository.findFirstByBranchIdAndStatusOrderByOpenedAtDesc(branchId,
                        CashSessionStatus.OPEN.name())
                .ifPresent(existing -> {
                    throw new AppException(ErrorCode.CASH_SESSION_ALREADY_OPEN);
                });
        CashSession session = createSession(branchId,
                request.getOpeningFloat() != null ? request.getOpeningFloat() : BigDecimal.ZERO, actor);
        return toResponse(session, true, true);
    }

    /** Trả id ca đang mở; tự mở ca nếu chưa có (tiện cho POS lần đầu trong ngày). */
    @Transactional
    public UUID attachSession(Long branchId, String actor) {
        Long resolved = branchId != null ? branchId : defaultBranchId();
        Optional<CashSession> open = sessionRepository
                .findFirstByBranchIdAndStatusOrderByOpenedAtDesc(resolved, CashSessionStatus.OPEN.name());
        if (open.isPresent()) {
            return open.get().getId();
        }
        return createSession(resolved, BigDecimal.ZERO, actor).getId();
    }

    @Transactional(readOnly = true)
    public CashSessionResponse current(Long branchId) {
        Long resolved = branchId != null ? branchId : defaultBranchId();
        return sessionRepository.findFirstByBranchIdAndStatusOrderByOpenedAtDesc(
                        resolved, CashSessionStatus.OPEN.name())
                .map(s -> toResponse(s, true, false))
                .orElse(null);
    }

    /** Id ca đang mở (nếu có) — dùng để gắn payment/refund. */
    @Transactional(readOnly = true)
    public UUID findOpenId(Long branchId) {
        Long resolved = branchId != null ? branchId : defaultBranchId();
        return sessionRepository.findFirstByBranchIdAndStatusOrderByOpenedAtDesc(
                        resolved, CashSessionStatus.OPEN.name())
                .map(CashSession::getId)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public CashSessionResponse get(UUID id) {
        return toResponse(load(id), true, true);
    }

    @Transactional(readOnly = true)
    public PageResponse<CashSessionResponse> list(String status, LocalDate from, LocalDate to,
                                                  int page, int size) {
        Specification<CashSession> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null && !status.isBlank()) {
                predicates.add(cb.equal(root.get("status"), status.trim().toUpperCase(Locale.ROOT)));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("openedAt"), from.atStartOfDay()));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("openedAt"), to.plusDays(1).atStartOfDay()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<CashSession> result = sessionRepository.findAll(spec,
                PageRequest.of(Math.max(page, 0), clampSize(size),
                        Sort.by(Sort.Direction.DESC, "openedAt")));
        return PageResponse.from(result.map(s -> toResponse(s, false, false)));
    }

    // ==================== Bút toán / đóng ca ====================

    @Transactional
    public void recordMovement(UUID sessionId, CashMovementType type, BigDecimal amount,
                               String description, String referenceType, String referenceId,
                               String actor) {
        if (sessionId == null || amount == null || amount.signum() == 0) {
            return;
        }
        CashSession session = load(sessionId);
        if (!CashSessionStatus.OPEN.name().equals(session.getStatus())) {
            throw new AppException(ErrorCode.CASH_SESSION_NOT_OPEN);
        }
        movementRepository.save(CashMovement.builder()
                .cashSessionId(sessionId)
                .movementType(type.name())
                .amount(amount)
                .description(description)
                .referenceType(referenceType)
                .referenceId(referenceId)
                .createdBy(actor)
                .createdAt(LocalDateTime.now())
                .build());
    }

    @Transactional
    public CashSessionResponse close(UUID id, CashSessionCloseRequest request, String actor) {
        CashSession session = load(id);
        if (!CashSessionStatus.OPEN.name().equals(session.getStatus())) {
            throw new AppException(ErrorCode.CASH_SESSION_NOT_OPEN);
        }
        LocalDateTime closedAt = LocalDateTime.now();
        List<CashMovement> movements = movementRepository.findByCashSessionIdOrderByCreatedAtAsc(id);
        BigDecimal expected = movements.stream()
                .map(CashMovement::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        expected = TaxService.money(expected);
        BigDecimal counted = TaxService.money(request.getCountedCash());
        BigDecimal difference = TaxService.money(counted.subtract(expected));

        List<Payment> payments = paymentRepository.findByCashSessionIdOrderByPaidAtAsc(id);
        List<Refund> refunds = refundRepository.findByCashSessionIdOrderByRefundedAtAsc(id);
        List<Invoice> invoices = invoiceRepository
                .findByIssuedAtBetweenOrderByIssuedAtAsc(session.getOpenedAt(), closedAt)
                .stream()
                .filter(i -> Objects.equals(i.getBranchId(), session.getBranchId()))
                .toList();

        String reportNumber = invoiceNumberService.nextReportNumber(session.getBranchId());
        ZReport report = ZReport.builder()
                .cashSessionId(id)
                .reportNumber(reportNumber)
                .businessDate(closedAt.toLocalDate())
                .invoiceCount(invoices.size())
                .netTotal(sum(invoices, Invoice::getNetTotal))
                .vatTotal(sum(invoices, Invoice::getVatTotal))
                .grossTotal(sum(invoices, Invoice::getGrossTotal))
                .tipTotal(sum(invoices, Invoice::getTipTotal))
                .cashTotal(sumPayments(payments, PaymentMethod.CASH))
                .cardTotal(sumPayments(payments, PaymentMethod.CARD))
                .bankTransferTotal(sumPayments(payments, PaymentMethod.BANK_TRANSFER))
                .refundTotal(sum(refunds, Refund::getAmount))
                .cashExpected(expected)
                .cashCounted(counted)
                .cashDifference(difference)
                .createdBy(actor)
                .createdAt(closedAt)
                .build();
        zReportRepository.save(report);

        session.setStatus(CashSessionStatus.CLOSED.name());
        session.setClosedAt(closedAt);
        session.setExpectedCash(expected);
        session.setCountedCash(counted);
        session.setDifference(difference);
        session.setZReportNumber(reportNumber);
        session.setClosedBy(actor);
        sessionRepository.save(session);

        return toResponse(session, true, true);
    }

    /** Rút/ nộp tiền mặt thủ công (Kassenbuch). */
    @Transactional
    public CashSessionResponse addManualMovement(UUID sessionId, CashMovementType type,
                                                 BigDecimal amount, String description, String actor) {
        if (type != CashMovementType.DEPOSIT && type != CashMovementType.WITHDRAWAL) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        if (amount == null || amount.signum() <= 0) {
            throw new AppException(ErrorCode.INVALID_AMOUNT);
        }
        BigDecimal signed = type == CashMovementType.WITHDRAWAL ? amount.negate() : amount;
        recordMovement(sessionId, type, signed, description, "MANUAL", null, actor);
        return toResponse(load(sessionId), true, true);
    }

    @Transactional(readOnly = true)
    public List<ZReportResponse> zReportsByDate(LocalDate date) {
        return zReportRepository.findByBusinessDateOrderByCreatedAtAsc(date).stream()
                .map(CashSessionService::toZReport)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CashMovementResponse> movements(UUID sessionId) {
        return movementRepository.findByCashSessionIdOrderByCreatedAtAsc(sessionId).stream()
                .map(CashSessionService::toMovement)
                .toList();
    }

    // ==================== Helpers ====================

    private CashSession createSession(Long branchId, BigDecimal openingFloat, String actor) {
        LocalDateTime now = LocalDateTime.now();
        CashSession session = sessionRepository.save(CashSession.builder()
                .branchId(branchId)
                .status(CashSessionStatus.OPEN.name())
                .openedAt(now)
                .openingFloat(TaxService.money(openingFloat))
                .openedBy(actor)
                .createdAt(now)
                .build());
        if (openingFloat != null && openingFloat.signum() > 0) {
            movementRepository.save(CashMovement.builder()
                    .cashSessionId(session.getId())
                    .movementType(CashMovementType.OPENING.name())
                    .amount(TaxService.money(openingFloat))
                    .description("Wechselgeld zu Kassenbeginn")
                    .createdBy(actor)
                    .createdAt(now)
                    .build());
        }
        return session;
    }

    private CashSession load(UUID id) {
        return sessionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Cash session not found: " + id));
    }

    private Long defaultBranchId() {
        return branchRepository.findFirstByActiveTrueOrderByIdAsc()
                .map(b -> b.getId())
                .orElseThrow(() -> new NotFoundException("No active branch"));
    }

    private CashSessionResponse toResponse(CashSession session, boolean includeMovements,
                                           boolean includeZReport) {
        List<CashMovementResponse> movements = includeMovements
                ? movementRepository.findByCashSessionIdOrderByCreatedAtAsc(session.getId()).stream()
                        .map(CashSessionService::toMovement).toList()
                : null;
        ZReportResponse report = includeZReport
                ? zReportRepository.findByCashSessionId(session.getId())
                        .map(CashSessionService::toZReport).orElse(null)
                : null;
        return CashSessionResponse.builder()
                .id(session.getId().toString())
                .branchId(session.getBranchId())
                .status(session.getStatus())
                .openedAt(format(session.getOpenedAt()))
                .closedAt(format(session.getClosedAt()))
                .openingFloat(session.getOpeningFloat())
                .expectedCash(session.getExpectedCash())
                .countedCash(session.getCountedCash())
                .difference(session.getDifference())
                .zReportNumber(session.getZReportNumber())
                .openedBy(session.getOpenedBy())
                .closedBy(session.getClosedBy())
                .movements(movements)
                .zReport(report)
                .build();
    }

    private static CashMovementResponse toMovement(CashMovement movement) {
        return CashMovementResponse.builder()
                .id(movement.getId().toString())
                .type(movement.getMovementType())
                .amount(movement.getAmount())
                .description(movement.getDescription())
                .referenceType(movement.getReferenceType())
                .referenceId(movement.getReferenceId())
                .createdBy(movement.getCreatedBy())
                .createdAt(format(movement.getCreatedAt()))
                .build();
    }

    public static ZReportResponse toZReport(ZReport report) {
        return ZReportResponse.builder()
                .id(report.getId().toString())
                .cashSessionId(report.getCashSessionId().toString())
                .reportNumber(report.getReportNumber())
                .businessDate(report.getBusinessDate().toString())
                .invoiceCount(report.getInvoiceCount())
                .netTotal(report.getNetTotal())
                .vatTotal(report.getVatTotal())
                .grossTotal(report.getGrossTotal())
                .tipTotal(report.getTipTotal())
                .cashTotal(report.getCashTotal())
                .cardTotal(report.getCardTotal())
                .bankTransferTotal(report.getBankTransferTotal())
                .refundTotal(report.getRefundTotal())
                .cashExpected(report.getCashExpected())
                .cashCounted(report.getCashCounted())
                .cashDifference(report.getCashDifference())
                .createdBy(report.getCreatedBy())
                .createdAt(format(report.getCreatedAt()))
                .build();
    }

    private static BigDecimal sumPayments(List<Payment> payments, PaymentMethod method) {
        return TaxService.money(payments.stream()
                .filter(p -> method.name().equals(p.getMethod()))
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static <T> BigDecimal sum(List<T> values, java.util.function.Function<T, BigDecimal> getter) {
        return TaxService.money(values.stream()
                .map(getter)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static String format(LocalDateTime value) {
        return value != null ? value.format(DATE_TIME) : null;
    }

    private static int clampSize(int size) {
        if (size <= 0) return 20;
        return Math.min(size, 100);
    }

    /** Tổng hợp số liệu quỹ cho báo cáo nhanh. */
    public record CashTotals(BigDecimal expected, BigDecimal counted, BigDecimal difference) {
    }

    public CashTotals totals(UUID sessionId) {
        CashSession session = load(sessionId);
        return new CashTotals(session.getExpectedCash(), session.getCountedCash(), session.getDifference());
    }

    /** Danh sách invoiceId của các payment thuộc ca — dùng cho báo cáo. */
    public Set<UUID> invoiceIds(UUID sessionId) {
        return paymentRepository.findByCashSessionIdOrderByPaidAtAsc(sessionId).stream()
                .map(Payment::getInvoiceId)
                .collect(Collectors.toSet());
    }
}
