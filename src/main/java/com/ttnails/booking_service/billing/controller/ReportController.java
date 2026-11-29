package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.CommissionReportResponse;
import com.ttnails.booking_service.billing.dto.VatReportResponse;
import com.ttnails.booking_service.billing.dto.ZReportResponse;
import com.ttnails.booking_service.billing.export.DatevExporter;
import com.ttnails.booking_service.billing.export.DsfinvkExporter;
import com.ttnails.booking_service.billing.service.CashSessionService;
import com.ttnails.booking_service.billing.service.ReportService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Báo cáo thuế/kế toán (S3-08/11). DATEV + DSFinV-K mang tính DRAFT — xem docs.
 */
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final CashSessionService cashSessionService;
    private final DatevExporter datevExporter;
    private final DsfinvkExporter dsfinvkExporter;

    @GetMapping("/vat")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<VatReportResponse> vat(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        return ApiResponse.success(200, "Success",
                reportService.vatReport(valueOrZero(year), valueOrZero(month)));
    }

    @GetMapping("/commission")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<CommissionReportResponse> commission(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(200, "Success", reportService.commissionReport(from, to));
    }

    @GetMapping("/z")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<List<ZReportResponse>> zReports(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.success(200, "Success", cashSessionService.zReportsByDate(date));
    }

    /** DATEV-Buchungsstapel (DRAFT, CP1252). */
    @GetMapping("/datev")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<byte[]> datev(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        java.time.YearMonth period = resolvePeriod(year, month);
        byte[] csv = datevExporter.export(period.getYear(), period.getMonthValue());
        return download(csv, MediaType.parseMediaType("text/csv; charset=windows-1252"),
                "datev-" + period + ".csv");
    }

    /** DSFinV-K-Paket (DRAFT, ZIP/UTF-8). */
    @GetMapping("/dsfinvk")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<byte[]> dsfinvk(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        java.time.YearMonth period = resolvePeriod(year, month);
        byte[] zip = dsfinvkExporter.export(period.getYear(), period.getMonthValue());
        return download(zip, MediaType.parseMediaType("application/zip"),
                "dsfinvk-" + period + ".zip");
    }

    private static ResponseEntity<byte[]> download(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(body);
    }

    private static int valueOrZero(Integer value) {
        return value != null ? value : 0;
    }

    private static java.time.YearMonth resolvePeriod(Integer year, Integer month) {
        if (year == null || year <= 0) {
            return java.time.YearMonth.now();
        }
        int resolvedMonth = month == null || month <= 0 ? 1 : month;
        return java.time.YearMonth.of(year, resolvedMonth);
    }
}
