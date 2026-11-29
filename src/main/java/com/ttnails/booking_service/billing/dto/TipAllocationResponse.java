package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Phân bổ tip của một hoá đơn. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TipAllocationResponse {

    private String id;
    private String invoiceId;
    private Long staffId;
    private String staffName;
    /** STAFF | HOUSE */
    private String kind;
    private BigDecimal amount;
    private BigDecimal sharePercent;
    /** PENDING | PAID */
    private String status;
    private String tipPayoutId;
}
