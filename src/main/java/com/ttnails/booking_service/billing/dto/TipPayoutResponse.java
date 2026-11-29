package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Kết quả chi trả tip. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TipPayoutResponse {

    private String id;
    private Long staffId;
    private String staffName;
    private String periodFrom;
    private String periodTo;
    private BigDecimal totalAmount;
    private int allocationCount;
    private String status;
    private String paidAt;
}
