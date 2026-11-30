package com.ttnails.booking_service.promotion.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.promotion.dto.*;
import com.ttnails.booking_service.promotion.service.VoucherService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Voucher (S4-06): CRUD cho admin/manager, validate cho lễ tân.
 */
@RestController
@RequestMapping("/vouchers")
@RequiredArgsConstructor
public class VoucherController {

    private final VoucherService voucherService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<VoucherResponse> create(@Valid @RequestBody VoucherRequest request) {
        return ApiResponse.success(201, "Gutschein erstellt", voucherService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<VoucherResponse> update(@PathVariable UUID id,
                                               @Valid @RequestBody VoucherRequest request) {
        return ApiResponse.success(200, "Gutschein aktualisiert", voucherService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<VoucherResponse> deactivate(@PathVariable UUID id) {
        return ApiResponse.success(200, "Gutschein deaktiviert", voucherService.deactivate(id));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<VoucherResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", voucherService.get(id));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<PageResponse<VoucherResponse>> list(
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String code,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", voucherService.list(active, code, page, size));
    }

    @GetMapping("/{id}/redemptions")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PageResponse<VoucherRedemptionResponse>> redemptions(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", voucherService.redemptions(id, page, size));
    }

    /** Kiểm tra voucher cho một hoá đơn, không tiêu lượt dùng. */
    @PostMapping("/validate")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<VoucherValidateResponse> validate(@Valid @RequestBody VoucherValidateRequest request,
                                                         @AuthenticationPrincipal Jwt jwt) {
        UUID customerId = jwt != null && jwt.getClaim("id") != null
                ? UUID.fromString(jwt.getClaimAsString("id")) : null;
        return ApiResponse.success(200, "Success", voucherService.validate(request.getCode(),
                customerId, request.getBillAmount(), request.getManualDiscount()));
    }
}
