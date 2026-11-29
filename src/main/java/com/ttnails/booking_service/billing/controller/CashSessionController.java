package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.*;
import com.ttnails.booking_service.billing.model.CashMovementType;
import com.ttnails.booking_service.billing.service.CashSessionService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Kassenbuch + Z-report (S3-07). */
@RestController
@RequestMapping("/cash-sessions")
@RequiredArgsConstructor
public class CashSessionController {

    private final CashSessionService cashSessionService;

    @PostMapping("/open")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<CashSessionResponse> open(@Valid @RequestBody CashSessionOpenRequest request,
                                                 @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(201, "Kasse geöffnet",
                cashSessionService.open(request, actor(jwt)));
    }

    @GetMapping("/current")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<CashSessionResponse> current(@RequestParam(required = false) Long branchId) {
        return ApiResponse.success(200, "Success", cashSessionService.current(branchId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<CashSessionResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", cashSessionService.get(id));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<PageResponse<CashSessionResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success",
                cashSessionService.list(status, from, to, page, size));
    }

    @GetMapping("/{id}/movements")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<List<CashMovementResponse>> movements(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", cashSessionService.movements(id));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<CashSessionResponse> close(@PathVariable UUID id,
                                                  @Valid @RequestBody CashSessionCloseRequest request,
                                                  @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Kasse geschlossen, Z-Report erstellt",
                cashSessionService.close(id, request, actor(jwt)));
    }

    @PostMapping("/{id}/movements")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<CashSessionResponse> movement(@PathVariable UUID id,
                                                     @Valid @RequestBody CashMovementRequest request,
                                                     @AuthenticationPrincipal Jwt jwt) {
        CashMovementType type;
        try {
            type = CashMovementType.valueOf(request.getType().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        return ApiResponse.success(200, "Buchung erfasst",
                cashSessionService.addManualMovement(id, type, request.getAmount(),
                        request.getDescription(), actor(jwt)));
    }

    private static String actor(Jwt jwt) {
        return jwt != null && jwt.getSubject() != null ? jwt.getSubject() : "system";
    }
}
