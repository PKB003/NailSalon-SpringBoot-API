package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.TipAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface TipAllocationRepository extends JpaRepository<TipAllocation, UUID> {

    List<TipAllocation> findByInvoiceIdOrderByCreatedAtAsc(UUID invoiceId);

    List<TipAllocation> findByInvoiceIdInOrderByCreatedAtAsc(List<UUID> invoiceIds);

    List<TipAllocation> findByStatusAndStaffId(String status, Long staffId);

    @Query("""
            SELECT t FROM TipAllocation t, Invoice i
            WHERE t.invoiceId = i.id
              AND t.staffId = :staffId
              AND t.status = 'PENDING'
              AND i.serviceDate BETWEEN :from AND :to
            ORDER BY i.serviceDate ASC, t.createdAt ASC
            """)
    List<TipAllocation> findPendingForStaffInPeriod(@Param("staffId") Long staffId,
                                                    @Param("from") LocalDate from,
                                                    @Param("to") LocalDate to);

    @Query("""
            SELECT t FROM TipAllocation t, Invoice i
            WHERE t.invoiceId = i.id
              AND i.serviceDate BETWEEN :from AND :to
            ORDER BY i.serviceDate ASC, t.createdAt ASC
            """)
    List<TipAllocation> findAllInPeriod(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
