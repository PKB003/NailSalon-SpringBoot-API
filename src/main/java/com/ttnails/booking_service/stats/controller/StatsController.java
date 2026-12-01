package com.ttnails.booking_service.stats.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.stats.dto.DashboardStats;
import com.ttnails.booking_service.stats.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Dashboard admin (S5-04). Giữ {@code GET /stats/dashboard} cũ; thêm filter
 * {@code from}, {@code to}, {@code branchId} dạng query param tuỳ chọn.
 */
@RestController
@RequestMapping("/stats")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    /** GET /stats/dashboard — số liệu cho Admin Dashboard (chỉ ADMIN). */
    @GetMapping("/dashboard")
    public ApiResponse<DashboardStats> getDashboardStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId) {
        return ApiResponse.success(200, "Success",
                statsService.getDashboardStats(from, to, branchId));
    }
}
