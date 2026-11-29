package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.CashSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CashSessionRepository extends JpaRepository<CashSession, UUID>,
        JpaSpecificationExecutor<CashSession> {

    Optional<CashSession> findFirstByBranchIdAndStatusOrderByOpenedAtDesc(Long branchId, String status);

    Optional<CashSession> findFirstByStatusOrderByOpenedAtDesc(String status);

    List<CashSession> findByOpenedAtBetweenOrderByOpenedAtAsc(LocalDateTime from, LocalDateTime to);

    @Override
    Page<CashSession> findAll(Specification<CashSession> spec, Pageable pageable);
}
