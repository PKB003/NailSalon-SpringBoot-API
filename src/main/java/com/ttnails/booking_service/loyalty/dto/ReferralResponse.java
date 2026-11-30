package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/** Mã giới thiệu / trạng thái thưởng. */
@Data
@Builder
public class ReferralResponse {
    private String id;
    private String code;
    private String referrerCustomerId;
    private String referredCustomerId;
    private String status;
    private int rewardPoints;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    private LocalDateTime rewardedAt;
}
