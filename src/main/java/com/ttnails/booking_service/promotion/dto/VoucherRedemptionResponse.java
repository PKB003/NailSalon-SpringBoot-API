package com.ttnails.booking_service.promotion.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Một lượt dùng voucher. */
@Data
@Builder
public class VoucherRedemptionResponse {
    private String id;
    private String voucherId;
    private String customerId;
    private Long bookingId;
    private String invoiceId;
    private BigDecimal amount;
    private LocalDateTime createdAt;
}
