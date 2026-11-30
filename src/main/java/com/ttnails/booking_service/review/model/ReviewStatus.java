package com.ttnails.booking_service.review.model;

import java.util.Locale;

/** Trạng thái moderation của review (S4-07). */
public enum ReviewStatus {
    PENDING,
    APPROVED,
    REJECTED;

    public static ReviewStatus parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Review status is required");
        }
        return ReviewStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
