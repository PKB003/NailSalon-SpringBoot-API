package com.ttnails.booking_service.review.repository;

import com.ttnails.booking_service.review.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, UUID>, JpaSpecificationExecutor<Review> {

    Optional<Review> findByBookingId(Long bookingId);

    boolean existsByBookingId(Long bookingId);

    Page<Review> findByStaffIdAndStatusOrderByCreatedAtDesc(Long staffId, String status, Pageable pageable);

    long countByStaffIdAndStatus(Long staffId, String status);

    @Query("SELECT COALESCE(AVG(r.rating), 0) FROM Review r WHERE r.staffId = :staffId AND r.status = :status")
    double averageRating(@Param("staffId") Long staffId, @Param("status") String status);
}
