package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.InvoiceResponse;
import com.ttnails.booking_service.billing.dto.PaymentResponse;
import com.ttnails.booking_service.billing.dto.RefundRequest;
import com.ttnails.booking_service.billing.service.InvoiceService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Thanh toán + hoàn tiền (S3-02). */
@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final InvoiceService invoiceService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<PageResponse<PaymentResponse>> list(
            @RequestParam(required = false) UUID invoiceId,
            @RequestParam(required = false) UUID cashSessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success",
                invoiceService.payments(invoiceId, cashSessionId, page, size));
    }

    @PostMapping("/{id}/refund")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<InvoiceResponse> refund(@PathVariable UUID id,
                                               @Valid @RequestBody RefundRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Erstattung gebucht",
                invoiceService.refund(id, request, jwt));
    }
}
