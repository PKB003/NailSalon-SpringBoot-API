package com.ttnails.booking_service.review.service;

import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.review.dto.*;
import com.ttnails.booking_service.review.entity.Review;
import com.ttnails.booking_service.review.model.ReviewStatus;
import com.ttnails.booking_service.review.repository.ReviewRepository;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Review sau dịch vụ (S4-07): chỉ booking {@code COMPLETED}, 1 review/booking,
 * moderation PENDING → APPROVED/REJECTED. Chỉ review APPROVED mới hiển thị công khai.
 */
@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final BookingRepository bookingRepository;
    private final StaffRepository staffRepository;

    @Transactional
    public ReviewResponse create(UUID customerId, ReviewRequest request) {
        Booking booking = bookingRepository.findById(request.getBookingId())
                .orElseThrow(() -> new NotFoundException("Booking not found: " + request.getBookingId()));
        if (booking.getUser() == null || !booking.getUser().getId().equals(customerId)) {
            throw new AppException(ErrorCode.ACCESS_DENIED);
        }
        if (!BookingStatus.COMPLETED.equals(booking.getStatus())) {
            throw new AppException(ErrorCode.REVIEW_BOOKING_NOT_COMPLETED);
        }
        if (reviewRepository.existsByBookingId(booking.getId())) {
            throw new AppException(ErrorCode.REVIEW_ALREADY_EXISTS);
        }
        Review review = reviewRepository.save(Review.builder()
                .bookingId(booking.getId())
                .customerId(customerId)
                .staffId(booking.getStaff() != null ? booking.getStaff().getId() : null)
                .rating(request.getRating())
                .content(trim(request.getContent(), 2000))
                .status(ReviewStatus.PENDING.name())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());
        return toResponse(review);
    }

    @Transactional(readOnly = true)
    public ReviewEligibilityResponse eligibility(Long bookingId, UUID customerId) {
        Booking booking = bookingRepository.findById(bookingId).orElse(null);
        if (booking == null) {
            return ReviewEligibilityResponse.builder()
                    .bookingId(bookingId).eligible(false)
                    .reason("Booking nicht gefunden").build();
        }
        if (booking.getUser() == null || !booking.getUser().getId().equals(customerId)) {
            return ReviewEligibilityResponse.builder()
                    .bookingId(bookingId).eligible(false)
                    .reason(ErrorCode.ACCESS_DENIED.getMessage()).build();
        }
        var existing = reviewRepository.findByBookingId(bookingId).orElse(null);
        if (existing != null) {
            return ReviewEligibilityResponse.builder()
                    .bookingId(bookingId).eligible(false)
                    .reason(ErrorCode.REVIEW_ALREADY_EXISTS.getMessage())
                    .existingReviewId(existing.getId().toString()).build();
        }
        if (!BookingStatus.COMPLETED.equals(booking.getStatus())) {
            return ReviewEligibilityResponse.builder()
                    .bookingId(bookingId).eligible(false)
                    .reason(ErrorCode.REVIEW_BOOKING_NOT_COMPLETED.getMessage()).build();
        }
        return ReviewEligibilityResponse.builder()
                .bookingId(bookingId).eligible(true).build();
    }

    @Transactional(readOnly = true)
    public ReviewResponse get(UUID id) {
        return toResponse(load(id));
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> myReviews(UUID customerId) {
        return reviewRepository.findAll((root, query, cb) ->
                        cb.equal(root.get("customerId"), customerId),
                Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewResponse> approved(String status, Long staffId, int page, int size) {
        String resolved = status != null && !status.isBlank()
                ? status.trim().toUpperCase(java.util.Locale.ROOT) : ReviewStatus.APPROVED.name();
        Specification<Review> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), resolved));
            if (staffId != null) {
                predicates.add(cb.equal(root.get("staffId"), staffId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Review> result = reviewRepository.findAll(spec, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(result.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public StaffReviewSummaryResponse staffSummary(Long staffId, int page, int size) {
        Page<Review> result = reviewRepository.findByStaffIdAndStatusOrderByCreatedAtDesc(
                staffId, ReviewStatus.APPROVED.name(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        long count = reviewRepository.countByStaffIdAndStatus(staffId, ReviewStatus.APPROVED.name());
        double average = reviewRepository.averageRating(staffId, ReviewStatus.APPROVED.name());
        return StaffReviewSummaryResponse.builder()
                .staffId(staffId)
                .reviewCount(count)
                .averageRating(average)
                .reviews(result.getContent().stream().map(this::toResponse).toList())
                .build();
    }

    @Transactional
    public ReviewResponse moderate(UUID id, ReviewModerateRequest request, String actor) {
        Review review = load(id);
        ReviewStatus target;
        try {
            target = ReviewStatus.parse(request.getStatus());
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        if (target == ReviewStatus.PENDING) {
            throw new AppException(ErrorCode.REVIEW_NOT_MODERATABLE);
        }
        if (!ReviewStatus.PENDING.name().equals(review.getStatus())) {
            throw new AppException(ErrorCode.REVIEW_NOT_MODERATABLE);
        }
        review.setStatus(target.name());
        review.setModerationNote(trim(request.getNote(), 500));
        review.setModeratedBy(actor);
        review.setModeratedAt(LocalDateTime.now());
        review.setUpdatedAt(LocalDateTime.now());
        return toResponse(reviewRepository.save(review));
    }

    @Transactional
    public ReviewResponse reply(UUID id, ReviewReplyRequest request, String actor) {
        Review review = load(id);
        if (!ReviewStatus.APPROVED.name().equals(review.getStatus())) {
            throw new AppException(ErrorCode.REVIEW_NOT_MODERATABLE);
        }
        review.setReply(trim(request.getReply(), 1000));
        review.setRepliedAt(LocalDateTime.now());
        review.setUpdatedAt(LocalDateTime.now());
        return toResponse(reviewRepository.save(review));
    }

    private Review load(UUID id) {
        return reviewRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Review not found: " + id));
    }

    public ReviewResponse toResponse(Review review) {
        Staff staff = review.getStaffId() != null
                ? staffRepository.findById(review.getStaffId()).orElse(null) : null;
        return ReviewResponse.builder()
                .id(review.getId().toString())
                .bookingId(review.getBookingId())
                .customerId(review.getCustomerId().toString())
                .staffId(review.getStaffId())
                .staffName(staff != null ? staff.getDisplayName() : null)
                .rating(review.getRating())
                .content(review.getContent())
                .status(review.getStatus())
                .reply(review.getReply())
                .repliedAt(review.getRepliedAt())
                .moderationNote(review.getModerationNote())
                .moderatedBy(review.getModeratedBy())
                .moderatedAt(review.getModeratedAt())
                .createdAt(review.getCreatedAt())
                .build();
    }

    private static String trim(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
