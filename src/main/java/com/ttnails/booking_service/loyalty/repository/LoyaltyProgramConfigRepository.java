package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.LoyaltyProgramConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LoyaltyProgramConfigRepository extends JpaRepository<LoyaltyProgramConfig, Long> {

    Optional<LoyaltyProgramConfig> findFirstByActiveTrueOrderByValidFromDesc();

    List<LoyaltyProgramConfig> findAllByOrderByValidFromDesc();
}
