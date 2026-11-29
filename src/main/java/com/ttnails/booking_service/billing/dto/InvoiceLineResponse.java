package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Một dòng hoá đơn trả về client. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceLineResponse {

    private String id;
    private int position;
    private String lineType;
    private String description;
    private int quantity;
    private BigDecimal unitPriceGross;
    private BigDecimal discountShare;
    private BigDecimal netAmount;
    private BigDecimal vatAmount;
    private BigDecimal grossAmount;
    private BigDecimal taxRate;
    private String taxCode;
    private String revenueAccount;

    private Long serviceId;
    private Long staffId;
    private String staffName;
    private BigDecimal staffCommissionRate;
    private BigDecimal commissionAmount;
}
