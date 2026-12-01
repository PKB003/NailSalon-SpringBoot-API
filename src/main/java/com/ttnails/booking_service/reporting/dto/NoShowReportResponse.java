package com.ttnails.booking_service.reporting.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Báo cáo no-show / huỷ (S5-03). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoShowReportResponse {

    private String from;
    private String to;
    private Long branchId;

    private long totalBookings;
    private long completedCount;
    private long cancelledCount;
    private long noShowCount;
    private long lateCancellationCount;
    private double noShowRate;
    private double cancellationRate;

    private List<Row> rows;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String date;
        private long totalBookings;
        private long completedCount;
        private long cancelledCount;
        private long noShowCount;
        private double noShowRate;
    }
}
