package com.ttnails.booking_service.billing.repository;

import com.ttnails.booking_service.billing.entity.Deposit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DepositRepository extends JpaRepository<Deposit, UUID> {

    List<Deposit> findByBookingIdOrderByCreatedAtDesc(Long bookingId);

    Page<Deposit> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<Deposit> findByBookingIdOrderByCreatedAtDesc(Long bookingId, Pageable pageable);
}
