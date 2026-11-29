package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.TipPayout;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TipPayoutRepository extends JpaRepository<TipPayout, UUID> {

    List<TipPayout> findByStaffIdOrderByPaidAtDesc(Long staffId);

    Page<TipPayout> findAllByOrderByPaidAtDesc(Pageable pageable);
}
