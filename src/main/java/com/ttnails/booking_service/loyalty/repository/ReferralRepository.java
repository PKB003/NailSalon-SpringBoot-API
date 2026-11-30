package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.Referral;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReferralRepository extends JpaRepository<Referral, UUID>, JpaSpecificationExecutor<Referral> {

    Optional<Referral> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Referral r WHERE r.referredCustomerId = :customerId AND r.status = 'COMPLETED'")
    List<Referral> findCompletedForReferredForUpdate(@Param("customerId") UUID customerId);

    List<Referral> findByReferrerCustomerIdOrderByCreatedAtDesc(UUID referrerCustomerId);

    Optional<Referral> findFirstByReferrerCustomerIdAndStatus(UUID referrerCustomerId, String status);

    boolean existsByReferredCustomerId(UUID referredCustomerId);
}
