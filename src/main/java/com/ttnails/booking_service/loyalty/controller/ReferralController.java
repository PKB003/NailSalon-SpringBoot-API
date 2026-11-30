package com.ttnails.booking_service.loyalty.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.loyalty.dto.ReferralRedeemRequest;
import com.ttnails.booking_service.loyalty.dto.ReferralResponse;
import com.ttnails.booking_service.loyalty.service.ReferralService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Referral (S4-08): mã giới thiệu, nhập mã, thưởng 2 phía.
 */
@RestController
@RequestMapping("/referrals")
@RequiredArgsConstructor
public class ReferralController {

    private final ReferralService referralService;

    @GetMapping("/my-code")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<ReferralResponse> myCode(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success", referralService.myCode(userId(jwt)));
    }

    @GetMapping("/my")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<ReferralResponse>> my(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success", referralService.myReferrals(userId(jwt)));
    }

    @PostMapping("/redeem")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<ReferralResponse> redeem(@Valid @RequestBody ReferralRedeemRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Empfehlungscode gespeichert",
                referralService.redeem(userId(jwt), request.getCode()));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PageResponse<ReferralResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", referralService.list(page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<ReferralResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", referralService.get(id));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getClaimAsString("id"));
    }
}
