package com.ttnails.booking_service.notification.repository;

import com.ttnails.booking_service.notification.entity.NotificationOutbox;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, UUID> {

    Optional<NotificationOutbox> findByReferenceKey(String referenceKey);

    boolean existsByReferenceKey(String referenceKey);

    /**
     * Lấy các bản ghi đến hạn và khóa row (SKIP LOCKED không hỗ trợ đồng nhất H2/PostgreSQL
     * nên dùng pessimistic write; batch nhỏ + fixed delay là đủ cho MVP 1 worker).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o FROM NotificationOutbox o
            WHERE o.status IN :statuses
              AND o.nextAttemptAt <= :now
            ORDER BY o.nextAttemptAt ASC, o.createdAt ASC
            """)
    List<NotificationOutbox> findDueForUpdate(@Param("statuses") Collection<String> statuses,
                                              @Param("now") LocalDateTime now,
                                              Pageable pageable);

    Page<NotificationOutbox> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    Page<NotificationOutbox> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(String status);

    long countByBranchId(Long branchId);
}
