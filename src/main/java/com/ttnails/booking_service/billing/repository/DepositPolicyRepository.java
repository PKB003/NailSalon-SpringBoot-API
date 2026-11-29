package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.DepositPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepositPolicyRepository extends JpaRepository<DepositPolicy, Long> {
}
