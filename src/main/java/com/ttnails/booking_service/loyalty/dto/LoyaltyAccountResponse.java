package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Ví điểm + hạng + rule đang áp dụng. */
@Data
@Builder
public class LoyaltyAccountResponse {
    private String accountId;
    private String customerId;
    private int balance;
    private int lifetimePoints;
    private String tier;
    private LocalDateTime tierSince;
    private LocalDateTime softLandingUntil;
    private BigDecimal rollingSpend12m;
    private String nextTier;
    private BigDecimal spendToNextTier;
    private BigDecimal earnRate;
    private BigDecimal pointValue;
    private BigDecimal pointMultiplier;
    private BigDecimal maxRedeemPercent;
    private int minRedeemPoints;
    private int expiryMonths;
    private BenefitsResponse benefits;
}
