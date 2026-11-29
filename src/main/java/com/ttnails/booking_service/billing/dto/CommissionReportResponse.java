package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Báo cáo commission + tip theo thợ (S3-06). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommissionReportResponse {

    private String from;
    private String to;

    private BigDecimal serviceNetTotal;
    private BigDecimal commissionTotal;
    private BigDecimal tipTotal;

    private List<Row> rows;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private Long staffId;
        private String staffName;
        private BigDecimal serviceNet;
        private BigDecimal commissionRate;
        private BigDecimal commission;
        private BigDecimal tip;
        private int invoiceCount;
    }
}
