package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Báo cáo VAT tháng (S3-08), tách theo tax rate. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VatReportResponse {

    private int year;
    private int month;
    private String from;
    private String to;

    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grossTotal;
    private int invoiceCount;

    private List<Row> rows;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private BigDecimal taxRate;
        private BigDecimal net;
        private BigDecimal vat;
        private BigDecimal gross;
        private int invoiceCount;
    }
}
