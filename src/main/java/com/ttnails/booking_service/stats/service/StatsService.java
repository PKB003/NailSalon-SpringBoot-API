package com.ttnails.booking_service.stats.service;

import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.reporting.dto.NoShowReportResponse;
import com.ttnails.booking_service.reporting.dto.OccupancyReportResponse;
import com.ttnails.booking_service.reporting.dto.RetentionReportResponse;
import com.ttnails.booking_service.reporting.dto.RevenueReportResponse;
import com.ttnails.booking_service.reporting.service.ReportingService;
import com.ttnails.booking_service.services.repository.ServiceRepository;
import com.ttnails.booking_service.staff.entity.Branch;
import com.ttnails.booking_service.staff.repository.BranchRepository;
import com.ttnails.booking_service.stats.dto.DashboardStats;
import com.ttnails.booking_service.users.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dashboard admin (S5-04). Giữ các field contract cũ và bổ sung:
 * lọc {@code from/to/branchId}, doanh thu net/VAT/gross, occupancy, no-show, retention
 * và widget thuế. Dữ liệu doanh thu lấy từ snapshot hoá đơn qua {@link ReportingService}.
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private static final Logger log = LoggerFactory.getLogger(StatsService.class);

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final ServiceRepository serviceRepository;
    private final BranchRepository branchRepository;
    private final ReportingService reportingService;
    private final BillingProperties billingProperties;

    /** Contract cũ: không tham số → kỳ hiện tại (đầu tháng đến hôm nay), tất cả chi nhánh. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public DashboardStats getDashboardStats() {
        LocalDate today = LocalDate.now();
        return getDashboardStats(today.withDayOfMonth(1), today, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public DashboardStats getDashboardStats(LocalDate from, LocalDate to, Long branchId) {
        LocalDate today = LocalDate.now();
        LocalDate periodFrom = from != null ? from : today.withDayOfMonth(1);
        LocalDate periodTo = to != null ? to : today;
        if (periodFrom.isAfter(periodTo)) {
            LocalDate swap = periodFrom;
            periodFrom = periodTo;
            periodTo = swap;
        }

        List<Booking> allBookings = bookingRepository.findAll();

        LocalDate yesterday = today.minusDays(1);
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate lastMonthStart = monthStart.minusMonths(1);

        // Giá dịch vụ: tra theo serviceId, fallback theo tên dịch vụ
        Map<Long, Double> priceById = new HashMap<>();
        Map<String, Double> priceByName = new HashMap<>();
        serviceRepository.findAll().forEach(s -> {
            if (s.getPrice() != null) {
                priceById.put(s.getId(), s.getPrice());
                priceByName.put(s.getName(), s.getPrice());
            }
        });

        double monthlyRevenue = 0;
        double lastMonthRevenue = 0;
        long todayBookings = 0;
        long yesterdayBookings = 0;
        Map<String, Long> serviceCount = new HashMap<>();

        for (Booking booking : allBookings) {
            if (BookingStatus.CANCELLED.equals(booking.getStatus())) continue;
            LocalDateTime dt = booking.getPreferredDateTime();
            if (dt == null) continue;

            LocalDate date = dt.toLocalDate();
            double price = resolvePrice(priceById, priceByName, booking);

            if (date.equals(today)) todayBookings++;
            if (date.equals(yesterday)) yesterdayBookings++;

            if (!date.isBefore(monthStart)) {
                monthlyRevenue += price;
                serviceCount.merge(booking.getService(), 1L, Long::sum);
            } else if (!date.isBefore(lastMonthStart)) {
                lastMonthRevenue += price;
            }
        }

        String topService = serviceCount.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(null);

        long bookingsDiff = todayBookings - yesterdayBookings;
        String bookingsTrend = (bookingsDiff >= 0 ? "+" : "") + bookingsDiff;

        // ===== S5-04: số liệu kỳ báo cáo =====
        List<Booking> periodBookings = branchId != null
                ? bookingRepository.findForBranchBetween(branchId,
                        periodFrom.atStartOfDay(), periodTo.plusDays(1).atStartOfDay())
                : bookingRepository.findByStartAtBetweenOrderByStartAtAsc(
                        periodFrom.atStartOfDay(), periodTo.plusDays(1).atStartOfDay());
        long completed = periodBookings.stream()
                .filter(b -> BookingStatus.COMPLETED.equals(b.getStatus())).count();
        long cancelled = periodBookings.stream()
                .filter(b -> BookingStatus.CANCELLED.equals(b.getStatus())).count();
        long noShow = periodBookings.stream()
                .filter(b -> BookingStatus.NO_SHOW.equals(b.getStatus())).count();

        RevenueReportResponse revenue = safeRevenue(periodFrom, periodTo, branchId);
        OccupancyReportResponse occupancy = safeOccupancy(periodFrom, periodTo, branchId);
        NoShowReportResponse noShowReport = safeNoShow(periodFrom, periodTo, branchId);
        RetentionReportResponse retention = safeRetention(periodFrom, periodTo, branchId);

        String branchName = branchId != null
                ? branchRepository.findById(branchId).map(Branch::getName).orElse(null)
                : branchRepository.findFirstByActiveTrueOrderByIdAsc().map(Branch::getName).orElse(null);

        DashboardStats.TaxWidget taxWidget = DashboardStats.TaxWidget.builder()
                .taxMode(revenue != null ? currentTaxMode() : billingProperties.getTaxMode())
                .taxRate(billingProperties.getTaxRate())
                .net(revenue != null ? revenue.getNetTotal() : BigDecimal.ZERO)
                .vat(revenue != null ? revenue.getVatTotal() : BigDecimal.ZERO)
                .gross(revenue != null ? revenue.getGrossTotal() : BigDecimal.ZERO)
                .invoiceCount(revenue != null ? revenue.getInvoiceCount() : 0)
                .note("SMALL_BUSINESS".equalsIgnoreCase(billingProperties.getTaxMode())
                        ? billingProperties.getSmallBusinessNote() : null)
                .build();

        return DashboardStats.builder()
                // contract cũ
                .todayBookings(todayBookings)
                .monthlyRevenue(monthlyRevenue)
                .totalCustomers(userRepository.count())
                .topService(topService)
                .bookingsTrend(bookingsTrend)
                .revenueTrend(formatTrend(monthlyRevenue, lastMonthRevenue))
                // S5-04
                .from(periodFrom.toString())
                .to(periodTo.toString())
                .branchId(branchId)
                .branchName(branchName)
                .periodBookings(periodBookings.size())
                .completedBookings(completed)
                .cancelledBookings(cancelled)
                .noShowBookings(noShow)
                .netRevenue(revenue != null ? revenue.getNetTotal() : BigDecimal.ZERO)
                .vatTotal(revenue != null ? revenue.getVatTotal() : BigDecimal.ZERO)
                .grossRevenue(revenue != null ? revenue.getGrossTotal() : BigDecimal.ZERO)
                .tipTotal(revenue != null ? revenue.getTipTotal() : BigDecimal.ZERO)
                .discountTotal(revenue != null ? revenue.getDiscountTotal() : BigDecimal.ZERO)
                .commissionTotal(revenue != null ? revenue.getCommissionTotal() : BigDecimal.ZERO)
                .invoiceCount(revenue != null ? revenue.getInvoiceCount() : 0)
                .occupancyPercent(occupancy != null ? occupancy.getOccupancyPercent() : 0.0)
                .noShowRate(noShowReport != null ? noShowReport.getNoShowRate() : 0.0)
                .cancellationRate(noShowReport != null ? noShowReport.getCancellationRate() : 0.0)
                .retentionRate(retention != null ? retention.getRetentionRate() : 0.0)
                .repeatRate(retention != null ? retention.getRepeatRate() : 0.0)
                .tax(taxWidget)
                .build();
    }

    private String currentTaxMode() {
        return billingProperties.getTaxMode();
    }

    private RevenueReportResponse safeRevenue(LocalDate from, LocalDate to, Long branchId) {
        try {
            return reportingService.revenue(from, to, branchId, "day");
        } catch (Exception ex) {
            log.warn("[STATS] revenue widget failed: {}", ex.getMessage());
            return null;
        }
    }

    private OccupancyReportResponse safeOccupancy(LocalDate from, LocalDate to, Long branchId) {
        try {
            return reportingService.occupancy(from, to, branchId);
        } catch (Exception ex) {
            log.warn("[STATS] occupancy widget failed: {}", ex.getMessage());
            return null;
        }
    }

    private NoShowReportResponse safeNoShow(LocalDate from, LocalDate to, Long branchId) {
        try {
            return reportingService.noShow(from, to, branchId);
        } catch (Exception ex) {
            log.warn("[STATS] no-show widget failed: {}", ex.getMessage());
            return null;
        }
    }

    private RetentionReportResponse safeRetention(LocalDate from, LocalDate to, Long branchId) {
        try {
            return reportingService.retention(from, to, branchId);
        } catch (Exception ex) {
            log.warn("[STATS] retention widget failed: {}", ex.getMessage());
            return null;
        }
    }

    private double resolvePrice(Map<Long, Double> priceById, Map<String, Double> priceByName, Booking booking) {
        if (booking.getServiceId() != null && priceById.containsKey(booking.getServiceId())) {
            return priceById.get(booking.getServiceId());
        }
        if (booking.getService() != null && priceByName.containsKey(booking.getService())) {
            return priceByName.get(booking.getService());
        }
        return 0;
    }

    /** Ví dụ: "+12,5%" (định dạng số thập phân kiểu Đức) */
    private String formatTrend(double current, double previous) {
        if (previous <= 0) {
            return current > 0 ? "+100%" : "+0%";
        }
        double pct = (current - previous) / previous * 100;
        return (pct >= 0 ? "+" : "") + String.format(Locale.GERMAN, "%.1f", pct) + "%";
    }
}
