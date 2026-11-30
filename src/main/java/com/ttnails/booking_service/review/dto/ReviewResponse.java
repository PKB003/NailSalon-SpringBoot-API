package com.ttnails.booking_service.review.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/** Review trả về cho khách/admin. */
@Data
@Builder
public class ReviewResponse {
    private String id;
    private Long bookingId;
    private String customerId;
    private Long staffId;
    private String staffName;
    private int rating;
    private String content;
    private String status;
    private String reply;
    private LocalDateTime repliedAt;
    private String moderationNote;
    private String moderatedBy;
    private LocalDateTime moderatedAt;
    private LocalDateTime createdAt;
}
