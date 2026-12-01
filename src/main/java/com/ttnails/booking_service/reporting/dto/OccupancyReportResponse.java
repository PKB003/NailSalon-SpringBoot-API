package com.ttnails.booking_service.reporting.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Tỷ lệ lấp đầy theo ngày (S5-03): phút có lịch / phút mở cửa của thợ active. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OccupancyReportResponse {

    private String from;
    private String to;
    private Long branchId;

    private long availableMinutes;
    private long bookedMinutes;
    private double occupancyPercent;
    private long bookingCount;

    private List<Row> rows;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String date;
        private long availableMinutes;
        private long bookedMinutes;
        private double occupancyPercent;
        private long bookingCount;
    }
}
