package com.ttnails.booking_service.review.dto;

import lombok.Builder;
import lombok.Data;

/** Tổng hợp đánh giá của 1 thợ (chỉ review APPROVED). */
@Data
@Builder
public class StaffReviewSummaryResponse {
    private Long staffId;
    private long reviewCount;
    private double averageRating;
    private java.util.List<ReviewResponse> reviews;
}
