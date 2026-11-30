package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** Nợ điểm phải trả (point liability) cho kế toán (S4-01). */
@Data
@Builder
public class PointLiabilityResponse {
    private long totalPoints;
    private BigDecimal pointValue;
    private BigDecimal liabilityEur;
    private long accounts;
    private List<LoyaltyAccountResponse> topAccounts;
}
