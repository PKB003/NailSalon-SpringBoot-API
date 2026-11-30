package com.ttnails.booking_service.loyalty.repository;

import com.ttnails.booking_service.loyalty.entity.TierHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TierHistoryRepository extends JpaRepository<TierHistory, Long> {

    List<TierHistory> findByAccountIdOrderByCreatedAtDesc(UUID accountId);
}
