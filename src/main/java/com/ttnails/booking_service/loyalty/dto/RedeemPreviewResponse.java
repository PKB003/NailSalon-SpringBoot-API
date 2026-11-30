package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/** Kết quả xem trước đổi điểm. */
@Data
@Builder
public class RedeemPreviewResponse {
    private int balance;
    private int requestedPoints;
    private int redeemablePoints;
    private BigDecimal pointValue;
    private BigDecimal discount;
    private BigDecimal maxDiscount;
    private BigDecimal billAfterVoucher;
    private BigDecimal billAfterRedeem;
    private String tier;
    private BigDecimal maxRedeemPercent;
}
