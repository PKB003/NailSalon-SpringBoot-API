package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.LoyaltyTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoyaltyTransactionRepository extends JpaRepository<LoyaltyTransaction, UUID> {

    Optional<LoyaltyTransaction> findByReferenceKey(String referenceKey);

    boolean existsByReferenceKey(String referenceKey);

    Page<LoyaltyTransaction> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    List<LoyaltyTransaction> findByAccountIdOrderByCreatedAtAsc(UUID accountId);

    @Query("SELECT COALESCE(SUM(t.points), 0) FROM LoyaltyTransaction t WHERE t.accountId = :accountId")
    long sumPointsByAccountId(@Param("accountId") UUID accountId);

    @Query("""
            SELECT t FROM LoyaltyTransaction t
            WHERE t.accountId = :accountId
              AND t.points > 0
              AND t.remainingPoints > 0
              AND t.expired = FALSE
            ORDER BY t.createdAt ASC
            """)
    List<LoyaltyTransaction> findConsumableEarn(@Param("accountId") UUID accountId);

    @Query("""
            SELECT t FROM LoyaltyTransaction t
            WHERE t.expiresAt IS NOT NULL
              AND t.expiresAt <= :now
              AND t.remainingPoints > 0
              AND t.expired = FALSE
            ORDER BY t.expiresAt ASC
            """)
    List<LoyaltyTransaction> findExpiredEarn(@Param("now") LocalDateTime now);
}
