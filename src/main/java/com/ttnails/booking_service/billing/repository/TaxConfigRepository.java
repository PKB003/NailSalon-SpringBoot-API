package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.TaxConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaxConfigRepository extends JpaRepository<TaxConfig, Long> {

    Optional<TaxConfig> findFirstByActiveTrueOrderByValidFromDescIdDesc();

    List<TaxConfig> findAllByOrderByValidFromDescIdDesc();

    List<TaxConfig> findByActiveTrue();
}
