package com.ttnails.booking_service.reporting.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Báo cáo doanh thu theo ngày / thợ / dịch vụ (S5-03). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RevenueReportResponse {

    private String from;
    private String to;
    private Long branchId;
    private String groupBy;

    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grossTotal;
    private BigDecimal tipTotal;
    private BigDecimal discountTotal;
    private BigDecimal commissionTotal;
    private long invoiceCount;

    private List<Row> rows;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String key;
        private String label;
        private BigDecimal net;
        private BigDecimal vat;
        private BigDecimal gross;
        private BigDecimal tip;
        private BigDecimal commission;
        private long invoiceCount;
    }
}
