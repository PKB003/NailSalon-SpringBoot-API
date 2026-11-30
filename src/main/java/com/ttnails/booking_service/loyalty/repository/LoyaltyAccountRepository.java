package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface LoyaltyAccountRepository extends JpaRepository<LoyaltyAccount, UUID> {

    Optional<LoyaltyAccount> findByCustomerId(UUID customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM LoyaltyAccount a WHERE a.customerId = :customerId")
    Optional<LoyaltyAccount> findByCustomerIdForUpdate(@Param("customerId") UUID customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM LoyaltyAccount a WHERE a.id = :id")
    Optional<LoyaltyAccount> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT COALESCE(SUM(a.pointsBalance), 0) FROM LoyaltyAccount a")
    long sumPointsBalance();

    @Query("SELECT COALESCE(SUM(a.pointsBalance), 0) * :pointValue FROM LoyaltyAccount a")
    BigDecimal pointLiability(@Param("pointValue") BigDecimal pointValue);
}
