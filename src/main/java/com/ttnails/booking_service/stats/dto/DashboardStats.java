package com.ttnails.booking_service.stats.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Stats shape cho Admin Dashboard:
 * { todayBookings, monthlyRevenue, totalCustomers, topService, bookingsTrend, revenueTrend }
 *
 * <p>S5-04 bổ sung bộ lọc kỳ/chi nhánh và widget thuế. Các field cũ giữ nguyên để
 * frontend hiện tại không phải sửa.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardStats {
    // ===== Contract cũ (giữ nguyên) =====
    private long todayBookings;
    private double monthlyRevenue;
    private long totalCustomers;
    private String topService;
    private String bookingsTrend;
    private String revenueTrend;

    // ===== S5-04: kỳ báo cáo + filter chi nhánh =====
    private String from;
    private String to;
    private Long branchId;
    private String branchName;

    private long periodBookings;
    private long completedBookings;
    private long cancelledBookings;
    private long noShowBookings;

    private BigDecimal netRevenue;
    private BigDecimal vatTotal;
    private BigDecimal grossRevenue;
    private BigDecimal tipTotal;
    private BigDecimal discountTotal;
    private BigDecimal commissionTotal;
    private long invoiceCount;

    private double occupancyPercent;
    private double noShowRate;
    private double cancellationRate;
    private double retentionRate;
    private double repeatRate;

    /** Widget thuế cho dashboard (S5-04). */
    private TaxWidget tax;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TaxWidget {
        private String taxMode;
        private BigDecimal taxRate;
        private BigDecimal net;
        private BigDecimal vat;
        private BigDecimal gross;
        private long invoiceCount;
        private String note;
    }
}
