package com.ttnails.booking_service.tse.repository;

import com.ttnails.booking_service.tse.entity.TseTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TseTransactionRepository extends JpaRepository<TseTransaction, UUID> {

    Optional<TseTransaction> findByTxId(UUID txId);

    Page<TseTransaction> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Page<TseTransaction> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<TseTransaction> findByInvoiceIdOrderByCreatedAtDesc(UUID invoiceId);

    List<TseTransaction> findByInvoiceIdInOrderByCreatedAtAsc(List<UUID> invoiceIds);

    @Query("""
            SELECT t FROM TseTransaction t
            WHERE t.status IN :statuses
              AND (t.nextRetryAt IS NULL OR t.nextRetryAt <= :now)
            ORDER BY t.createdAt ASC
            """)
    List<TseTransaction> findRetryable(@Param("statuses") Collection<String> statuses,
                                       @Param("now") LocalDateTime now,
                                       Pageable pageable);
}
