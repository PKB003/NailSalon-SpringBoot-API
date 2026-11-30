package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/** Một dòng ledger điểm. */
@Data
@Builder
public class LoyaltyTransactionResponse {
    private String id;
    private String type;
    private int points;
    private int balanceAfter;
    private Long bookingId;
    private String invoiceId;
    private String description;
    private LocalDateTime expiresAt;
    private boolean expired;
    private LocalDateTime createdAt;
}
