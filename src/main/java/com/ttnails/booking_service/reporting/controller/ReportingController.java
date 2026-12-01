package com.ttnails.booking_service.reporting.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.reporting.dto.NoShowReportResponse;
import com.ttnails.booking_service.reporting.dto.OccupancyReportResponse;
import com.ttnails.booking_service.reporting.dto.RetentionReportResponse;
import com.ttnails.booking_service.reporting.dto.RevenueReportResponse;
import com.ttnails.booking_service.reporting.service.ReportingCsvExporter;
import com.ttnails.booking_service.reporting.service.ReportingService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Báo cáo vận hành S5-03. Giữ nguyên các endpoint `/reports/vat|commission|...` của S3.
 */
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportingController {

    private final ReportingService reportingService;
    private final ReportingCsvExporter csvExporter;

    @GetMapping("/revenue")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<RevenueReportResponse> revenue(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            @RequestParam(defaultValue = "day") String groupBy) {
        return ApiResponse.success(200, "Success",
                reportingService.revenue(from, to, branchId, groupBy));
    }

    @GetMapping("/occupancy")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<OccupancyReportResponse> occupancy(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId) {
        return ApiResponse.success(200, "Success",
                reportingService.occupancy(from, to, branchId));
    }

    @GetMapping("/no-show")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<NoShowReportResponse> noShow(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId) {
        return ApiResponse.success(200, "Success",
                reportingService.noShow(from, to, branchId));
    }

    @GetMapping("/retention")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<RetentionReportResponse> retention(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId) {
        return ApiResponse.success(200, "Success",
                reportingService.retention(from, to, branchId));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ResponseEntity<byte[]> export(
            @RequestParam(defaultValue = "revenue") String type,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            @RequestParam(defaultValue = "day") String groupBy) {
        byte[] body = csvExporter.export(type, from, to, branchId, groupBy);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("report-" + type + "-" + from + "-" + to + ".csv")
                                .build().toString())
                .body(body);
    }
}
