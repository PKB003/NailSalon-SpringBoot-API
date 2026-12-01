package com.ttnails.booking_service.notification.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.notification.dto.NotificationOutboxResponse;
import com.ttnails.booking_service.notification.service.NotificationOutboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** Quản trị outbox thông báo (S5-01): xem trạng thái, resend, chạy worker ngay. */
@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationOutboxService outboxService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PageResponse<NotificationOutboxResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", outboxService.list(status, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<NotificationOutboxResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", outboxService.get(id));
    }

    @PostMapping("/{id}/resend")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<NotificationOutboxResponse> resend(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", outboxService.resend(id));
    }

    @PostMapping("/process")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<Map<String, Integer>> process() {
        int sent = outboxService.processDue();
        return ApiResponse.success(200, "Success", Map.of("sent", sent));
    }
}
