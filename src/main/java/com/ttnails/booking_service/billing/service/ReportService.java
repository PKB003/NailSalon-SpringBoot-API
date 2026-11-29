package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.dto.CommissionReportResponse;
import com.ttnails.booking_service.billing.dto.VatReportResponse;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.repository.InvoiceLineRepository;
import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

/**
 * Báo cáo thuế/hoa hồng (S3-08, S3-06).
 *
 * <p>Tổng hợp theo {@code invoice.issued_at} vì đó là ngày ghi nhận doanh thu.
 * Chứng từ Storno có số âm nên tự triệt tiêu hoá đơn gốc. Tip không nằm trong
 * doanh thu chịu VAT (D15) và được báo riêng.</p>
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository lineRepository;
    private final TipService tipService;
    private final StaffRepository staffRepository;

    // ==================== VAT ====================

    @Transactional(readOnly = true)
    public VatReportResponse vatReport(int year, int month) {
        YearMonth period = resolvePeriod(year, month);
        LocalDateTime from = period.atDay(1).atStartOfDay();
        LocalDateTime to = period.atEndOfMonth().plusDays(1).atStartOfDay();
        List<Invoice> invoices = invoiceRepository.findByIssuedAtBetweenOrderByIssuedAtAsc(from, to);

        Map<BigDecimal, VatReportResponse.Row> rows = new TreeMap<>(Comparator.reverseOrder());
        for (Invoice invoice : invoices) {
            BigDecimal rate = invoice.getTaxRate() != null ? invoice.getTaxRate() : BigDecimal.ZERO;
            VatReportResponse.Row row = rows.getOrDefault(rate, VatReportResponse.Row.builder()
                    .taxRate(rate)
                    .net(BigDecimal.ZERO)
                    .vat(BigDecimal.ZERO)
                    .gross(BigDecimal.ZERO)
                    .invoiceCount(0)
                    .build());
            row.setNet(TaxService.money(row.getNet().add(nz(invoice.getNetTotal()))));
            row.setVat(TaxService.money(row.getVat().add(nz(invoice.getVatTotal()))));
            row.setGross(TaxService.money(row.getGross().add(nz(invoice.getGrossTotal()))));
            row.setInvoiceCount(row.getInvoiceCount() + 1);
            rows.put(rate, row);
        }

        BigDecimal net = rows.values().stream().map(VatReportResponse.Row::getNet)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal vat = rows.values().stream().map(VatReportResponse.Row::getVat)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal gross = rows.values().stream().map(VatReportResponse.Row::getGross)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return VatReportResponse.builder()
                .year(period.getYear())
                .month(period.getMonthValue())
                .from(period.atDay(1).toString())
                .to(period.atEndOfMonth().toString())
                .netTotal(TaxService.money(net))
                .vatTotal(TaxService.money(vat))
                .grossTotal(TaxService.money(gross))
                .invoiceCount(invoices.size())
                .rows(new ArrayList<>(rows.values()))
                .build();
    }

    // ==================== Commission ====================

    @Transactional(readOnly = true)
    public CommissionReportResponse commissionReport(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        if (from.isAfter(to)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<Invoice> invoices = invoiceRepository.findByIssuedAtBetweenOrderByIssuedAtAsc(start, end);
        Map<UUID, List<InvoiceLine>> linesByInvoice = new LinkedHashMap<>();
        if (!invoices.isEmpty()) {
            List<UUID> ids = invoices.stream().map(Invoice::getId).toList();
            Map<UUID, List<InvoiceLine>> grouped = lineRepository
                    .findByInvoiceIdInOrderByPositionAsc(ids).stream()
                    .filter(l -> l.getStaffId() != null && !"TIP".equals(l.getLineType()))
                    .collect(java.util.stream.Collectors.groupingBy(InvoiceLine::getInvoiceId,
                            LinkedHashMap::new, java.util.stream.Collectors.toList()));
            linesByInvoice.putAll(grouped);
        }

        Map<Long, CommissionReportResponse.Row> rows = new LinkedHashMap<>();
        for (List<InvoiceLine> lines : linesByInvoice.values()) {
            Set<UUID> invoiceSeen = new HashSet<>();
            for (InvoiceLine line : lines) {
                CommissionReportResponse.Row row = rows.computeIfAbsent(line.getStaffId(), id ->
                        CommissionReportResponse.Row.builder()
                                .staffId(id)
                                .staffName(resolveStaffName(id, line.getStaffName()))
                                .serviceNet(BigDecimal.ZERO)
                                .commissionRate(line.getStaffCommissionRate())
                                .commission(BigDecimal.ZERO)
                                .tip(BigDecimal.ZERO)
                                .invoiceCount(0)
                                .build());
                row.setServiceNet(TaxService.money(row.getServiceNet().add(nz(line.getNetAmount()))));
                row.setCommission(TaxService.money(row.getCommission().add(nz(line.getCommissionAmount()))));
                if (row.getCommissionRate() == null) {
                    row.setCommissionRate(line.getStaffCommissionRate());
                }
                if (invoiceSeen.add(line.getInvoiceId())) {
                    row.setInvoiceCount(row.getInvoiceCount() + 1);
                }
            }
        }

        Map<Long, BigDecimal> tips = tipService.tipTotalsByStaff(from, to);
        tips.forEach((staffId, amount) -> rows.computeIfAbsent(staffId, id ->
                        CommissionReportResponse.Row.builder()
                                .staffId(id)
                                .staffName(resolveStaffName(id, null))
                                .serviceNet(BigDecimal.ZERO)
                                .commission(BigDecimal.ZERO)
                                .tip(BigDecimal.ZERO)
                                .invoiceCount(0)
                                .build())
                .setTip(TaxService.money(amount)));

        BigDecimal serviceNet = rows.values().stream().map(CommissionReportResponse.Row::getServiceNet)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal commission = rows.values().stream().map(CommissionReportResponse.Row::getCommission)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tip = rows.values().stream().map(CommissionReportResponse.Row::getTip)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return CommissionReportResponse.builder()
                .from(from.toString())
                .to(to.toString())
                .serviceNetTotal(TaxService.money(serviceNet))
                .commissionTotal(TaxService.money(commission))
                .tipTotal(TaxService.money(tip))
                .rows(new ArrayList<>(rows.values()))
                .build();
    }

    // ==================== Raw data for exporters ====================

    @Transactional(readOnly = true)
    public List<Invoice> invoicesFor(int year, int month) {
        YearMonth period = resolvePeriod(year, month);
        return invoiceRepository.findByIssuedAtBetweenOrderByIssuedAtAsc(
                period.atDay(1).atStartOfDay(),
                period.atEndOfMonth().plusDays(1).atStartOfDay());
    }

    @Transactional(readOnly = true)
    public Map<UUID, List<InvoiceLine>> linesFor(List<Invoice> invoices) {
        if (invoices.isEmpty()) return Map.of();
        List<UUID> ids = invoices.stream().map(Invoice::getId).toList();
        return lineRepository.findByInvoiceIdInOrderByPositionAsc(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(InvoiceLine::getInvoiceId,
                        LinkedHashMap::new, java.util.stream.Collectors.toList()));
    }

    // ==================== Helpers ====================

    private static YearMonth resolvePeriod(int year, int month) {
        if (year <= 0) year = LocalDate.now().getYear();
        if (month <= 0) month = LocalDate.now().getMonthValue();
        if (month > 12) {
            throw new AppException(ErrorCode.INVALID_DATE);
        }
        return YearMonth.of(year, month);
    }

    private String resolveStaffName(Long staffId, String fallback) {
        if (fallback != null && !fallback.isBlank()) return fallback;
        return staffRepository.findById(staffId)
                .map(Staff::getDisplayName)
                .orElse("Mitarbeiter #" + staffId);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
