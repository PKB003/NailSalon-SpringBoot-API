package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.LoyaltyBenefitUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface LoyaltyBenefitUsageRepository extends JpaRepository<LoyaltyBenefitUsage, UUID> {

    long countByAccountIdAndBenefitTypeAndPeriodKey(UUID accountId, String benefitType, String periodKey);

    boolean existsByAccountIdAndBenefitTypeAndPeriodKey(UUID accountId, String benefitType, String periodKey);

    Optional<LoyaltyBenefitUsage> findByAccountIdAndBenefitTypeAndPeriodKey(UUID accountId,
                                                                          String benefitType,
                                                                          String periodKey);
}
