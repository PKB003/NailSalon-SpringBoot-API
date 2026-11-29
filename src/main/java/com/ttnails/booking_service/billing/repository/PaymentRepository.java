package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findByInvoiceIdOrderByPaidAtAsc(UUID invoiceId);

    Page<Payment> findByInvoiceIdOrderByPaidAtDesc(UUID invoiceId, Pageable pageable);

    Page<Payment> findByCashSessionIdOrderByPaidAtDesc(UUID cashSessionId, Pageable pageable);

    Page<Payment> findAllByOrderByPaidAtDesc(Pageable pageable);

    List<Payment> findByCashSessionIdOrderByPaidAtAsc(UUID cashSessionId);

    List<Payment> findByPaidAtBetweenOrderByPaidAtAsc(LocalDateTime from, LocalDateTime to);
}
