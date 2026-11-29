package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Z-report bất biến của một ca quỹ. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ZReportResponse {

    private String id;
    private String cashSessionId;
    private String reportNumber;
    private String businessDate;
    private int invoiceCount;

    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grossTotal;
    private BigDecimal tipTotal;

    private BigDecimal cashTotal;
    private BigDecimal cardTotal;
    private BigDecimal bankTransferTotal;
    private BigDecimal refundTotal;

    private BigDecimal cashExpected;
    private BigDecimal cashCounted;
    private BigDecimal cashDifference;

    private String createdBy;
    private String createdAt;
}
