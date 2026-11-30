package com.ttnails.booking_service.promotion.repository;

import com.ttnails.booking_service.promotion.entity.VoucherRedemption;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VoucherRedemptionRepository extends JpaRepository<VoucherRedemption, UUID> {

    boolean existsByVoucherIdAndBookingId(UUID voucherId, Long bookingId);

    long countByVoucherIdAndCustomerId(UUID voucherId, UUID customerId);

    Page<VoucherRedemption> findByVoucherIdOrderByCreatedAtDesc(UUID voucherId, Pageable pageable);
}
