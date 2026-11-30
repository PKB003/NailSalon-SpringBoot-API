package com.ttnails.booking_service.loyalty.dto;

import lombok.Data;

import java.math.BigDecimal;

/** Tạo bản ghi cấu hình loyalty mới (ADMIN). Field null = giữ giá trị đang dùng. */
@Data
public class LoyaltyConfigRequest {
    private BigDecimal earnRate;
    private BigDecimal pointValue;
    private Integer minRedeemPoints;
    private Integer expiryMonths;
    private Integer welcomeBonusPoints;
    private Integer referralBonusPoints;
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
    private Integer silverBirthdayBonus;
    private Integer goldBirthdayBonus;
    private Integer platinumBirthdayBonus;
    private Boolean goldPriorityBooking;
    private Boolean platinumPriorityBooking;
    private Integer goldLateReschedulesPerMonth;
    private Integer platinumLateReschedulesPerMonth;
    private Integer platinumFreeAddonsPerQuarter;
    private Integer softLandingMonths;
}
