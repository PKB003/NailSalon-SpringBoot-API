package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.ZReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ZReportRepository extends JpaRepository<ZReport, UUID> {

    Optional<ZReport> findByCashSessionId(UUID cashSessionId);

    List<ZReport> findByBusinessDateOrderByCreatedAtAsc(LocalDate businessDate);
}
