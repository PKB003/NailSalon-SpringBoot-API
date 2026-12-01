package com.ttnails.booking_service.reporting.service;

import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.entity.TipAllocation;
import com.ttnails.booking_service.billing.repository.InvoiceLineRepository;
import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.billing.repository.TipAllocationRepository;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.bookings.repository.CancellationRecordRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.reporting.dto.NoShowReportResponse;
import com.ttnails.booking_service.reporting.dto.OccupancyReportResponse;
import com.ttnails.booking_service.reporting.dto.RetentionReportResponse;
import com.ttnails.booking_service.reporting.dto.RevenueReportResponse;
import com.ttnails.booking_service.staff.entity.Branch;
import com.ttnails.booking_service.staff.repository.BranchRepository;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Báo cáo vận hành (S5-03): doanh thu theo ngày/thợ/dịch vụ, occupancy, no-show,
 * retention. Tất cả đọc từ snapshot hoá đơn/booking, không tính lại giá live.
 */
@Service
@RequiredArgsConstructor
public class ReportingService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository lineRepository;
    private final TipAllocationRepository tipAllocationRepository;
    private final BookingRepository bookingRepository;
    private final CancellationRecordRepository cancellationRecordRepository;
    private final StaffRepository staffRepository;
    private final BranchRepository branchRepository;

    // ==================== Revenue ====================

    @Transactional(readOnly = true)
    public RevenueReportResponse revenue(LocalDate from, LocalDate to, Long branchId, String groupBy) {
        validate(from, to);
        String group = normalizeGroup(groupBy);
        List<Invoice> invoices = invoices(from, to, branchId);
        Map<UUID, List<InvoiceLine>> linesByInvoice = linesFor(invoices);
        Map<UUID, List<TipAllocation>> tipsByInvoice = tipsFor(invoices);

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal tip = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal commission = BigDecimal.ZERO;
        for (Invoice invoice : invoices) {
            net = net.add(nz(invoice.getNetTotal()));
            vat = vat.add(nz(invoice.getVatTotal()));
            gross = gross.add(nz(invoice.getGrossTotal()));
            tip = tip.add(nz(invoice.getTipTotal()));
            discount = discount.add(nz(invoice.getDiscountTotal()));
        }
        for (List<InvoiceLine> lines : linesByInvoice.values()) {
            for (InvoiceLine line : lines) {
                if (!"TIP".equals(line.getLineType())) {
                    commission = commission.add(nz(line.getCommissionAmount()));
                }
            }
        }

        Map<String, RevenueReportResponse.Row> rows = new LinkedHashMap<>();
        if ("staff".equals(group)) {
            Map<String, Set<UUID>> invoicesByKey = new HashMap<>();
            for (Invoice invoice : invoices) {
                for (InvoiceLine line : linesByInvoice.getOrDefault(invoice.getId(), List.of())) {
                    if ("TIP".equals(line.getLineType())) continue;
                    String key = line.getStaffId() != null ? line.getStaffId().toString() : "unknown";
                    RevenueReportResponse.Row row = rows.computeIfAbsent(key, k ->
                            RevenueReportResponse.Row.builder()
                                    .key(k)
                                    .label(line.getStaffName() != null ? line.getStaffName()
                                            : "Mitarbeiter #" + k)
                                    .net(BigDecimal.ZERO).vat(BigDecimal.ZERO)
                                    .gross(BigDecimal.ZERO).tip(BigDecimal.ZERO)
                                    .commission(BigDecimal.ZERO).invoiceCount(0)
                                    .build());
                    row.setNet(money(row.getNet().add(nz(line.getNetAmount()))));
                    row.setVat(money(row.getVat().add(nz(line.getVatAmount()))));
                    row.setGross(money(row.getGross().add(nz(line.getGrossAmount()))));
                    row.setCommission(money(row.getCommission().add(nz(line.getCommissionAmount()))));
                    invoicesByKey.computeIfAbsent(key, k -> new HashSet<>()).add(invoice.getId());
                }
            }
            for (Map.Entry<String, Set<UUID>> entry : invoicesByKey.entrySet()) {
                RevenueReportResponse.Row row = rows.get(entry.getKey());
                if (row != null) row.setInvoiceCount(entry.getValue().size());
            }
            for (List<TipAllocation> allocations : tipsByInvoice.values()) {
                for (TipAllocation allocation : allocations) {
                    if (!"STAFF".equals(allocation.getKind()) || allocation.getStaffId() == null) continue;
                    RevenueReportResponse.Row row = rows.get(allocation.getStaffId().toString());
                    if (row != null) {
                        row.setTip(money(row.getTip().add(nz(allocation.getAmount()))));
                    }
                }
            }
        } else if ("service".equals(group)) {
            Map<String, Set<UUID>> invoicesByKey = new HashMap<>();
            for (Invoice invoice : invoices) {
                for (InvoiceLine line : linesByInvoice.getOrDefault(invoice.getId(), List.of())) {
                    if ("TIP".equals(line.getLineType())) continue;
                    String key = line.getServiceId() != null
                            ? line.getServiceId().toString() : line.getDescription();
                    RevenueReportResponse.Row row = rows.computeIfAbsent(key, k ->
                            RevenueReportResponse.Row.builder()
                                    .key(k)
                                    .label(line.getDescription())
                                    .net(BigDecimal.ZERO).vat(BigDecimal.ZERO)
                                    .gross(BigDecimal.ZERO).tip(BigDecimal.ZERO)
                                    .commission(BigDecimal.ZERO).invoiceCount(0)
                                    .build());
                    row.setNet(money(row.getNet().add(nz(line.getNetAmount()))));
                    row.setVat(money(row.getVat().add(nz(line.getVatAmount()))));
                    row.setGross(money(row.getGross().add(nz(line.getGrossAmount()))));
                    invoicesByKey.computeIfAbsent(key, k -> new HashSet<>()).add(invoice.getId());
                }
            }
            for (Map.Entry<String, Set<UUID>> entry : invoicesByKey.entrySet()) {
                RevenueReportResponse.Row row = rows.get(entry.getKey());
                if (row != null) row.setInvoiceCount(entry.getValue().size());
            }
        } else {
            for (Invoice invoice : invoices) {
                String key = invoice.getIssuedAt().toLocalDate().toString();
                RevenueReportResponse.Row row = rows.computeIfAbsent(key, k ->
                        RevenueReportResponse.Row.builder()
                                .key(k).label(k)
                                .net(BigDecimal.ZERO).vat(BigDecimal.ZERO)
                                .gross(BigDecimal.ZERO).tip(BigDecimal.ZERO)
                                .commission(BigDecimal.ZERO).invoiceCount(0)
                                .build());
                row.setNet(money(row.getNet().add(nz(invoice.getNetTotal()))));
                row.setVat(money(row.getVat().add(nz(invoice.getVatTotal()))));
                row.setGross(money(row.getGross().add(nz(invoice.getGrossTotal()))));
                row.setTip(money(row.getTip().add(nz(invoice.getTipTotal()))));
                row.setInvoiceCount(row.getInvoiceCount() + 1);
            }
        }

        return RevenueReportResponse.builder()
                .from(from.toString())
                .to(to.toString())
                .branchId(branchId)
                .groupBy(group)
                .netTotal(money(net))
                .vatTotal(money(vat))
                .grossTotal(money(gross))
                .tipTotal(money(tip))
                .discountTotal(money(discount))
                .commissionTotal(money(commission))
                .invoiceCount(invoices.size())
                .rows(new ArrayList<>(rows.values()))
                .build();
    }

    // ==================== Occupancy ====================

    @Transactional(readOnly = true)
    public OccupancyReportResponse occupancy(LocalDate from, LocalDate to, Long branchId) {
        validate(from, to);
        Branch branch = resolveBranch(branchId);
        long staffCount = Math.max(0, staffRepository.countByBranchIdAndActiveTrue(branch.getId()));
        long businessMinutes = Math.max(0, Duration.between(branch.getOpenTime(), branch.getCloseTime()).toMinutes());
        long availablePerDay = staffCount * businessMinutes;

        List<Booking> bookings = bookings(from, to, branchId);
        Map<LocalDate, List<Booking>> byDay = new HashMap<>();
        for (Booking booking : bookings) {
            if (occupiesTime(booking)) {
                byDay.computeIfAbsent(booking.getStartAt().toLocalDate(), d -> new ArrayList<>())
                        .add(booking);
            }
        }

        List<OccupancyReportResponse.Row> rows = new ArrayList<>();
        long totalAvailable = 0;
        long totalBooked = 0;
        long totalBookings = 0;
        LocalDate cursor = from;
        while (!cursor.isAfter(to)) {
            List<Booking> dayBookings = byDay.getOrDefault(cursor, List.of());
            long booked = dayBookings.stream().mapToLong(ReportingService::durationMinutes).sum();
            long available = availablePerDay;
            rows.add(OccupancyReportResponse.Row.builder()
                    .date(cursor.toString())
                    .availableMinutes(available)
                    .bookedMinutes(booked)
                    .occupancyPercent(percent(booked, available))
                    .bookingCount(dayBookings.size())
                    .build());
            totalAvailable += available;
            totalBooked += booked;
            totalBookings += dayBookings.size();
            cursor = cursor.plusDays(1);
        }

        return OccupancyReportResponse.builder()
                .from(from.toString())
                .to(to.toString())
                .branchId(branchId)
                .availableMinutes(totalAvailable)
                .bookedMinutes(totalBooked)
                .occupancyPercent(percent(totalBooked, totalAvailable))
                .bookingCount(totalBookings)
                .rows(rows)
                .build();
    }

    // ==================== No-show ====================

    @Transactional(readOnly = true)
    public NoShowReportResponse noShow(LocalDate from, LocalDate to, Long branchId) {
        validate(from, to);
        List<Booking> bookings = bookings(from, to, branchId);
        long completed = 0;
        long cancelled = 0;
        long noShow = 0;
        Map<LocalDate, long[]> byDay = new HashMap<>();
        for (Booking booking : bookings) {
            LocalDate date = booking.getStartAt().toLocalDate();
            long[] counts = byDay.computeIfAbsent(date, d -> new long[4]);
            counts[0]++;
            if (BookingStatus.COMPLETED.equals(booking.getStatus())) {
                completed++;
                counts[1]++;
            } else if (BookingStatus.CANCELLED.equals(booking.getStatus())) {
                cancelled++;
                counts[2]++;
            } else if (BookingStatus.NO_SHOW.equals(booking.getStatus())) {
                noShow++;
                counts[3]++;
            }
        }

        LocalDateTime rangeStart = from.atStartOfDay();
        LocalDateTime rangeEnd = to.plusDays(1).atStartOfDay();
        long late = branchId != null
                ? cancellationRecordRepository.countLateBetweenForBranch(branchId, rangeStart, rangeEnd)
                : cancellationRecordRepository.countLateBetween(rangeStart, rangeEnd);

        List<NoShowReportResponse.Row> rows = new ArrayList<>();
        LocalDate cursor = from;
        while (!cursor.isAfter(to)) {
            long[] counts = byDay.getOrDefault(cursor, new long[4]);
            rows.add(NoShowReportResponse.Row.builder()
                    .date(cursor.toString())
                    .totalBookings(counts[0])
                    .completedCount(counts[1])
                    .cancelledCount(counts[2])
                    .noShowCount(counts[3])
                    .noShowRate(percent(counts[3], counts[0]))
                    .build());
            cursor = cursor.plusDays(1);
        }

        long total = bookings.size();
        return NoShowReportResponse.builder()
                .from(from.toString())
                .to(to.toString())
                .branchId(branchId)
                .totalBookings(total)
                .completedCount(completed)
                .cancelledCount(cancelled)
                .noShowCount(noShow)
                .lateCancellationCount(late)
                .noShowRate(percent(noShow, total))
                .cancellationRate(percent(cancelled, total))
                .rows(rows)
                .build();
    }

    // ==================== Retention ====================

    @Transactional(readOnly = true)
    public RetentionReportResponse retention(LocalDate from, LocalDate to, Long branchId) {
        validate(from, to);
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<Booking> history = branchId != null
                ? bookingRepository.findForBranchBefore(branchId, end)
                : bookingRepository.findByStartAtBeforeOrderByStartAtAsc(end);

        Map<String, LocalDate> firstVisit = new HashMap<>();
        Map<String, Long> visitsInPeriod = new HashMap<>();
        for (Booking booking : history) {
            if (!countsForRetention(booking)) continue;
            String key = customerKey(booking);
            if (key == null || booking.getStartAt() == null) continue;
            LocalDate date = booking.getStartAt().toLocalDate();
            firstVisit.merge(key, date, (a, b) -> a.isBefore(b) ? a : b);
            if (!date.isBefore(from) && !date.isAfter(to)) {
                visitsInPeriod.merge(key, 1L, Long::sum);
            }
        }

        long newCustomers = 0;
        long returning = 0;
        long repeat = 0;
        for (Map.Entry<String, Long> entry : visitsInPeriod.entrySet()) {
            LocalDate first = firstVisit.get(entry.getKey());
            if (first != null && !first.isBefore(from)) {
                newCustomers++;
            } else {
                returning++;
            }
            if (entry.getValue() > 1) {
                repeat++;
            }
        }
        long total = newCustomers + returning;
        return RetentionReportResponse.builder()
                .from(from.toString())
                .to(to.toString())
                .branchId(branchId)
                .newCustomers(newCustomers)
                .returningCustomers(returning)
                .totalCustomers(total)
                .retentionRate(percent(returning, total))
                .repeatRate(percent(repeat, total))
                .build();
    }

    // ==================== Helpers ====================

    private List<Invoice> invoices(LocalDate from, LocalDate to, Long branchId) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        return branchId != null
                ? invoiceRepository.findByBranchIdAndIssuedAtBetweenOrderByIssuedAtAsc(branchId, start, end)
                : invoiceRepository.findByIssuedAtBetweenOrderByIssuedAtAsc(start, end);
    }

    private Map<UUID, List<InvoiceLine>> linesFor(List<Invoice> invoices) {
        if (invoices.isEmpty()) return Map.of();
        List<UUID> ids = invoices.stream().map(Invoice::getId).toList();
        return lineRepository.findByInvoiceIdInOrderByPositionAsc(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(InvoiceLine::getInvoiceId,
                        LinkedHashMap::new, java.util.stream.Collectors.toList()));
    }

    private Map<UUID, List<TipAllocation>> tipsFor(List<Invoice> invoices) {
        if (invoices.isEmpty()) return Map.of();
        List<UUID> ids = invoices.stream().map(Invoice::getId).toList();
        return tipAllocationRepository.findByInvoiceIdInOrderByCreatedAtAsc(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(TipAllocation::getInvoiceId,
                        LinkedHashMap::new, java.util.stream.Collectors.toList()));
    }

    private List<Booking> bookings(LocalDate from, LocalDate to, Long branchId) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        return branchId != null
                ? bookingRepository.findForBranchBetween(branchId, start, end)
                : bookingRepository.findByStartAtBetweenOrderByStartAtAsc(start, end);
    }

    private Branch resolveBranch(Long branchId) {
        if (branchId != null) {
            return branchRepository.findById(branchId)
                    .orElseThrow(() -> new NotFoundException("Branch not found with id: " + branchId));
        }
        return branchRepository.findFirstByActiveTrueOrderByIdAsc()
                .orElseThrow(() -> new NotFoundException("No active branch configured"));
    }

    private static boolean occupiesTime(Booking booking) {
        return booking.getStartAt() != null
                && !BookingStatus.CANCELLED.equals(booking.getStatus())
                && !BookingStatus.NO_SHOW.equals(booking.getStatus())
                && !BookingStatus.EXPIRED.equals(booking.getStatus());
    }

    private static boolean countsForRetention(Booking booking) {
        return booking.getStatus() == null
                || (!BookingStatus.CANCELLED.equals(booking.getStatus())
                && !BookingStatus.NO_SHOW.equals(booking.getStatus())
                && !BookingStatus.EXPIRED.equals(booking.getStatus()));
    }

    private static long durationMinutes(Booking booking) {
        if (booking.getStartAt() == null) return 0;
        LocalDateTime end = booking.getEndAt() != null ? booking.getEndAt() : booking.getStartAt();
        return Math.max(0, Duration.between(booking.getStartAt(), end).toMinutes());
    }

    private static String customerKey(Booking booking) {
        if (booking.getUser() != null && booking.getUser().getId() != null) {
            return "U:" + booking.getUser().getId();
        }
        if (booking.getEmail() != null && !booking.getEmail().isBlank()) {
            return "E:" + booking.getEmail().trim().toLowerCase(Locale.ROOT);
        }
        if (booking.getPhone() != null && !booking.getPhone().isBlank()) {
            return "P:" + booking.getPhone().trim();
        }
        return null;
    }

    private static void validate(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private static String normalizeGroup(String groupBy) {
        if (groupBy == null || groupBy.isBlank()) return "day";
        String value = groupBy.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "staff", "service", "day" -> value;
            default -> "day";
        };
    }

    private static BigDecimal nz(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static double percent(long part, long total) {
        if (total <= 0) return 0.0;
        return BigDecimal.valueOf(part * 100.0 / total)
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
