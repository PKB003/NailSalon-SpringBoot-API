package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.*;
import com.ttnails.booking_service.billing.service.DepositService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Cọc booking (S3-03, D4) — MVP ghi nhận thủ công. */
@RestController
@RequestMapping("/deposits")
@RequiredArgsConstructor
public class DepositController {

    private final DepositService depositService;

    @GetMapping("/policy")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<DepositPolicyResponse> policy() {
        return ApiResponse.success(200, "Success", depositService.policy());
    }

    @PutMapping("/policy")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DepositPolicyResponse> updatePolicy(
            @Valid @RequestBody DepositPolicyRequest request) {
        return ApiResponse.success(200, "Anzahlungsrichtlinie aktualisiert",
                depositService.updatePolicy(request));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<DepositResponse> create(@Valid @RequestBody DepositRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(201, "Anzahlung erfasst",
                depositService.create(request, actor(jwt)));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<PageResponse<DepositResponse>> list(
            @RequestParam(required = false) Long bookingId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", depositService.list(bookingId, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<DepositResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", depositService.get(id));
    }

    @GetMapping("/booking/{bookingId}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<List<DepositResponse>> byBooking(@PathVariable Long bookingId) {
        return ApiResponse.success(200, "Success", depositService.byBooking(bookingId));
    }

    @PostMapping("/{id}/refund")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<DepositResponse> refund(@PathVariable UUID id,
                                               @Valid @RequestBody DepositRefundRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Anzahlung erstattet",
                depositService.refund(id, request, actor(jwt)));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<DepositResponse> cancel(@PathVariable UUID id,
                                               @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Anzahlung storniert",
                depositService.cancel(id, actor(jwt)));
    }

    private static String actor(Jwt jwt) {
        return jwt != null && jwt.getSubject() != null ? jwt.getSubject() : "system";
    }
}
