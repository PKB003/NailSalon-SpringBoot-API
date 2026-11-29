package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.Invoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID>, JpaSpecificationExecutor<Invoice> {

    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);

    boolean existsByBookingIdAndStornoOfInvoiceIdIsNull(Long bookingId);

    List<Invoice> findByBookingIdOrderByIssuedAtDesc(Long bookingId);

    List<Invoice> findByIssuedAtBetweenOrderByIssuedAtAsc(LocalDateTime from, LocalDateTime to);

    List<Invoice> findByStatusInAndIssuedAtBetweenOrderByIssuedAtAsc(
            List<String> statuses, LocalDateTime from, LocalDateTime to);

    List<Invoice> findByServiceDateBetweenOrderByServiceDateAscIssuedAtAsc(
            java.time.LocalDate from, java.time.LocalDate to);

    @Override
    Page<Invoice> findAll(Specification<Invoice> spec, Pageable pageable);
}
