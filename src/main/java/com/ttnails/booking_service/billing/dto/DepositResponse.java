package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Cọc của một booking. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepositResponse {

    private String id;
    private Long bookingId;
    private BigDecimal amount;
    private String method;
    private String status;
    private String gateway;
    private String gatewayReference;
    private String note;
    private String paidAt;
    private String refundedAt;
    private String refundReason;
    private String createdAt;
}
