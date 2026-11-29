package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.InvoiceSequence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface InvoiceSequenceRepository extends JpaRepository<InvoiceSequence, Long> {

    /**
     * Khóa row bộ đếm bằng {@code SELECT ... FOR UPDATE}. Transaction thứ hai phải chờ
     * transaction đầu commit → không cấp trùng số (S3-05).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM InvoiceSequence s
            WHERE s.branchId = :branchId
              AND s.sequenceYear = :year
              AND s.prefix = :prefix
            """)
    Optional<InvoiceSequence> findForUpdate(@Param("branchId") Long branchId,
                                            @Param("year") int year,
                                            @Param("prefix") String prefix);

    Optional<InvoiceSequence> findByBranchIdAndSequenceYearAndPrefix(Long branchId, int year, String prefix);
}
