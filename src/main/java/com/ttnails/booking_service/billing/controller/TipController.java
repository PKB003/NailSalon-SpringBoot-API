package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.TipAllocationResponse;
import com.ttnails.booking_service.billing.dto.TipPayoutRequest;
import com.ttnails.booking_service.billing.dto.TipPayoutResponse;
import com.ttnails.booking_service.billing.service.TipService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Trinkgeld 80/20 + payout (S3-06, D15). */
@RestController
@RequestMapping("/tips")
@RequiredArgsConstructor
public class TipController {

    private final TipService tipService;

    @GetMapping("/invoice/{invoiceId}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<List<TipAllocationResponse>> byInvoice(@PathVariable UUID invoiceId) {
        return ApiResponse.success(200, "Success", tipService.allocationsOfInvoice(invoiceId));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<List<TipAllocationResponse>> inPeriod(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(200, "Success", tipService.allocationsInPeriod(from, to));
    }

    @PostMapping("/payouts")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<TipPayoutResponse> payout(@Valid @RequestBody TipPayoutRequest request,
                                                 @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(201, "Trinkgeld ausgezahlt",
                tipService.payout(request, actor(jwt)));
    }

    @GetMapping("/payouts")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PageResponse<TipPayoutResponse>> payouts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", tipService.payouts(page, size));
    }

    private static String actor(Jwt jwt) {
        return jwt != null && jwt.getSubject() != null ? jwt.getSubject() : "system";
    }
}
