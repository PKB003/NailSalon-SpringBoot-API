package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Một dòng thanh toán trả về client. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentResponse {

    private String id;
    private String method;
    private BigDecimal amount;
    private BigDecimal tipAmount;
    private String status;
    private String paidAt;
    private String reference;
    private String cashSessionId;
}
