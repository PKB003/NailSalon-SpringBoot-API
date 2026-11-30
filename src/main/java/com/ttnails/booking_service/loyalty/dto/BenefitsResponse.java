package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Quyền lợi theo hạng hiện tại + số lượt còn lại (S4-05). */
@Data
@Builder
public class BenefitsResponse {
    private String tier;
    private int birthdayBonusPoints;
    private boolean birthdayAvailable;
    private boolean priorityBooking;
    private int lateReschedulesPerMonth;
    private int lateReschedulesRemaining;
    private int freeAddonsPerQuarter;
    private int freeAddonsRemaining;
    private BigDecimal maxRedeemPercent;
    private BigDecimal pointMultiplier;
    private String nextTier;
    private BigDecimal spendToNextTier;
}
