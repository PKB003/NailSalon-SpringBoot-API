package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Cấu hình loyalty hiện hành / lịch sử (S4-01). */
@Data
@Builder
public class LoyaltyConfigResponse {
    private Long id;
    private BigDecimal earnRate;
    private BigDecimal pointValue;
    private int minRedeemPoints;
    private int expiryMonths;
    private int welcomeBonusPoints;
    private int referralBonusPoints;
    private BigDecimal happyHourMultiplier;
    private String happyHourDays;
    private BigDecimal silverMinSpend;
    private BigDecimal goldMinSpend;
    private BigDecimal platinumMinSpend;
    private BigDecimal silverMultiplier;
    private BigDecimal goldMultiplier;
    private BigDecimal platinumMultiplier;
    private BigDecimal silverMaxRedeemPercent;
    private BigDecimal goldMaxRedeemPercent;
    private BigDecimal platinumMaxRedeemPercent;
    private int silverBirthdayBonus;
    private int goldBirthdayBonus;
    private int platinumBirthdayBonus;
    private boolean goldPriorityBooking;
    private boolean platinumPriorityBooking;
    private int goldLateReschedulesPerMonth;
    private int platinumLateReschedulesPerMonth;
    private int platinumFreeAddonsPerQuarter;
    private int softLandingMonths;
    private boolean active;
    private LocalDateTime validFrom;
    private LocalDateTime createdAt;
}
