package com.ttnails.booking_service.review.dto;

import lombok.Builder;
import lombok.Data;

/** Booking có được review hay không + lý do. */
@Data
@Builder
public class ReviewEligibilityResponse {
    private Long bookingId;
    private boolean eligible;
    private String reason;
    private String existingReviewId;
}
