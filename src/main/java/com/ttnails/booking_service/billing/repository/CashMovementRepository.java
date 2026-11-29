package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.CashMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CashMovementRepository extends JpaRepository<CashMovement, UUID> {

    List<CashMovement> findByCashSessionIdOrderByCreatedAtAsc(UUID cashSessionId);
}
