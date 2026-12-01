package com.ttnails.booking_service.reporting.service;

import com.ttnails.booking_service.reporting.dto.NoShowReportResponse;
import com.ttnails.booking_service.reporting.dto.OccupancyReportResponse;
import com.ttnails.booking_service.reporting.dto.RetentionReportResponse;
import com.ttnails.booking_service.reporting.dto.RevenueReportResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * Xuất CSV cho báo cáo vận hành (S5-03). Dùng dấu {@code ;} để mở trực tiếp bằng
 * Excel Đức; UTF-8 kèm BOM để giữ nguyên umlaut.
 */
@Service
@RequiredArgsConstructor
public class ReportingCsvExporter {

    private static final String NL = "\r\n";

    private final ReportingService reportingService;

    public byte[] export(String type, LocalDate from, LocalDate to, Long branchId, String groupBy) {
        String normalized = type == null ? "revenue" : type.trim().toLowerCase();
        String csv = switch (normalized) {
            case "occupancy" -> occupancyCsv(reportingService.occupancy(from, to, branchId));
            case "no-show", "noshow" -> noShowCsv(reportingService.noShow(from, to, branchId));
            case "retention" -> retentionCsv(reportingService.retention(from, to, branchId));
            default -> revenueCsv(reportingService.revenue(from, to, branchId, groupBy));
        };
        return ("\uFEFF" + csv).getBytes(StandardCharsets.UTF_8);
    }

    private static String revenueCsv(RevenueReportResponse report) {
        StringBuilder out = new StringBuilder();
        out.append("group;label;net;vat;gross;tip;commission;invoiceCount").append(NL);
        for (RevenueReportResponse.Row row : report.getRows()) {
            out.append(csv(report.getGroupBy())).append(';')
                    .append(csv(row.getLabel())).append(';')
                    .append(money(row.getNet())).append(';')
                    .append(money(row.getVat())).append(';')
                    .append(money(row.getGross())).append(';')
                    .append(money(row.getTip())).append(';')
                    .append(money(row.getCommission())).append(';')
                    .append(row.getInvoiceCount()).append(NL);
        }
        out.append("TOTAL;").append(csv(report.getFrom() + ".." + report.getTo())).append(';')
                .append(money(report.getNetTotal())).append(';')
                .append(money(report.getVatTotal())).append(';')
                .append(money(report.getGrossTotal())).append(';')
                .append(money(report.getTipTotal())).append(';')
                .append(money(report.getCommissionTotal())).append(';')
                .append(report.getInvoiceCount()).append(NL);
        return out.toString();
    }

    private static String occupancyCsv(OccupancyReportResponse report) {
        StringBuilder out = new StringBuilder();
        out.append("date;availableMinutes;bookedMinutes;occupancyPercent;bookings").append(NL);
        for (OccupancyReportResponse.Row row : report.getRows()) {
            out.append(row.getDate()).append(';')
                    .append(row.getAvailableMinutes()).append(';')
                    .append(row.getBookedMinutes()).append(';')
                    .append(row.getOccupancyPercent()).append(';')
                    .append(row.getBookingCount()).append(NL);
        }
        return out.toString();
    }

    private static String noShowCsv(NoShowReportResponse report) {
        StringBuilder out = new StringBuilder();
        out.append("date;totalBookings;completed;cancelled;noShow;noShowRate").append(NL);
        for (NoShowReportResponse.Row row : report.getRows()) {
            out.append(row.getDate()).append(';')
                    .append(row.getTotalBookings()).append(';')
                    .append(row.getCompletedCount()).append(';')
                    .append(row.getCancelledCount()).append(';')
                    .append(row.getNoShowCount()).append(';')
                    .append(row.getNoShowRate()).append(NL);
        }
        return out.toString();
    }

    private static String retentionCsv(RetentionReportResponse report) {
        return "metric;value" + NL
                + "newCustomers;" + report.getNewCustomers() + NL
                + "returningCustomers;" + report.getReturningCustomers() + NL
                + "totalCustomers;" + report.getTotalCustomers() + NL
                + "retentionRate;" + report.getRetentionRate() + NL
                + "repeatRate;" + report.getRepeatRate() + NL;
    }

    private static String money(BigDecimal value) {
        return value != null ? value.toPlainString() : "0.00";
    }

    private static String csv(String value) {
        if (value == null) return "";
        if (value.contains(";") || value.contains("\"") || value.contains("\n")) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}
