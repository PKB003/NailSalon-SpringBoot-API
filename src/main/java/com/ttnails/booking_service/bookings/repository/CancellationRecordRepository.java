package com.ttnails.booking_service.bookings.repository;

import com.ttnails.booking_service.bookings.entity.CancellationRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface CancellationRecordRepository extends JpaRepository<CancellationRecord, Long> {

    List<CancellationRecord> findByBookingIdOrderByCreatedAtDesc(Long bookingId);

    @Query("""
            SELECT COUNT(c) FROM CancellationRecord c
            WHERE c.late = true
              AND c.booking.startAt >= :from AND c.booking.startAt < :to
            """)
    long countLateBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("""
            SELECT COUNT(c) FROM CancellationRecord c
            WHERE c.late = true
              AND c.booking.startAt >= :from AND c.booking.startAt < :to
              AND (c.booking.branch.id = :branchId
                   OR (c.booking.branch IS NULL AND c.booking.staff.branch.id = :branchId))
            """)
    long countLateBetweenForBranch(@Param("branchId") Long branchId,
                                   @Param("from") LocalDateTime from,
                                   @Param("to") LocalDateTime to);
}
