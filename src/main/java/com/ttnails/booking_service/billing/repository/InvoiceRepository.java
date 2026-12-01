package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.Invoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID>, JpaSpecificationExecutor<Invoice> {

    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);

    boolean existsByBookingIdAndStornoOfInvoiceIdIsNull(Long bookingId);

    List<Invoice> findByBookingIdOrderByIssuedAtDesc(Long bookingId);

    List<Invoice> findByIssuedAtBetweenOrderByIssuedAtAsc(LocalDateTime from, LocalDateTime to);

    List<Invoice> findByBranchIdAndIssuedAtBetweenOrderByIssuedAtAsc(
            Long branchId, LocalDateTime from, LocalDateTime to);

    List<Invoice> findByStatusInAndIssuedAtBetweenOrderByIssuedAtAsc(
            List<String> statuses, LocalDateTime from, LocalDateTime to);

    List<Invoice> findByServiceDateBetweenOrderByServiceDateAscIssuedAtAsc(
            java.time.LocalDate from, java.time.LocalDate to);

    /**
     * Doanh thu dịch vụ rolling 12 tháng cho tier engine (S4-04): gross trừ tip,
     * trừ phần đã refund; bỏ Storno.
     */
    @Query("""
            SELECT COALESCE(SUM(
                CASE WHEN (i.grossTotal - i.tipTotal - i.refundedTotal) > 0
                     THEN (i.grossTotal - i.tipTotal - i.refundedTotal)
                     ELSE 0 END), 0)
            FROM Invoice i
            WHERE i.customerId = :customerId
              AND i.status <> 'STORNO'
              AND i.issuedAt >= :from
            """)
    BigDecimal sumServiceSpend(@Param("customerId") UUID customerId, @Param("from") LocalDateTime from);

    @Override
    Page<Invoice> findAll(Specification<Invoice> spec, Pageable pageable);
}
