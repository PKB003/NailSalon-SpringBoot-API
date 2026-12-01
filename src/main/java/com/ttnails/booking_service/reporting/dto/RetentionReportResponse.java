package com.ttnails.booking_service.reporting.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Khách mới vs khách quay lại trong kỳ (S5-03). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RetentionReportResponse {

    private String from;
    private String to;
    private Long branchId;

    private long newCustomers;
    private long returningCustomers;
    private long totalCustomers;
    private double retentionRate;
    private double repeatRate;
}
