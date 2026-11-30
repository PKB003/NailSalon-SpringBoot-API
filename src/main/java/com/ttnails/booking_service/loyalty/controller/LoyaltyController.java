package com.ttnails.booking_service.loyalty.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.loyalty.dto.*;
import com.ttnails.booking_service.loyalty.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Loyalty (S4-01 → S4-05): ví điểm, ledger, hạng, quyền lợi, QR tích điểm.
 *
 * <p>{@code /loyalty/me/**} thao tác trên tài khoản của chính người đăng nhập;
 * các endpoint còn lại yêu cầu quyền nhân viên/admin tương ứng.</p>
 */
@RestController
@RequestMapping("/loyalty")
@RequiredArgsConstructor
public class LoyaltyController {

    private final LoyaltyAccountService accountService;
    private final LoyaltyLedgerService ledgerService;
    private final BenefitService benefitService;
    private final LoyaltyConfigService configService;
    private final LoyaltyTierService tierService;
    private final LoyaltyQrService qrService;
    private final LoyaltyCheckoutService checkoutService;
    private final LoyaltyExpiryService expiryService;

    // ==================== Khách ====================

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<LoyaltyAccountResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success", accountService.account(userId(jwt)));
    }

    @GetMapping("/me/transactions")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<LoyaltyTransactionResponse>> transactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        UUID customerId = userId(jwt);
        return ApiResponse.success(200, "Success",
                ledgerService.history(accountService.getOrCreate(customerId).getId(), page, size));
    }

    @GetMapping("/me/benefits")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<BenefitsResponse> benefits(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success",
                benefitService.entitlements(accountService.getOrCreate(userId(jwt))));
    }

    @PostMapping("/me/birthday")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Integer> claimBirthday(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Geburtstagsbonus gutgeschrieben",
                benefitService.claimBirthday(userId(jwt)));
    }

    /** Cấp QR tích điểm dùng 1 lần, TTL 5 phút. */
    @GetMapping("/me/qr")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<QrTokenResponse> qr(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success", qrService.issue(userId(jwt)));
    }

    // ==================== Lễ tân / quản lý ====================

    @PostMapping("/scan")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<QrScanResponse> scan(@Valid @RequestBody QrScanRequest request,
                                            @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Punkte verbucht",
                qrService.scan(request.getQrToken(), request.getBookingId(), actor(jwt)));
    }

    @GetMapping("/customers/{customerId}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<LoyaltyAccountResponse> accountByCustomer(@PathVariable UUID customerId) {
        return ApiResponse.success(200, "Success", accountService.account(customerId));
    }

    @PostMapping("/customers/{customerId}/redeem-preview")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<RedeemPreviewResponse> preview(@PathVariable UUID customerId,
                                                      @Valid @RequestBody RedeemPreviewRequest request) {
        return ApiResponse.success(200, "Success", checkoutService.preview(customerId,
                request.getBillAmount(), request.getPoints(), request.getVoucherCode()));
    }

    @PostMapping("/customers/{customerId}/benefits/free-addon")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<Integer> freeAddon(@PathVariable UUID customerId,
                                          @RequestParam(required = false) String reference) {
        return ApiResponse.success(200, "Vorteil eingelöst",
                benefitService.consumeFreeAddon(customerId, reference));
    }

    // ==================== Admin ====================

    @GetMapping("/accounts")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PageResponse<LoyaltyAccountResponse>> accounts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", accountService.list(page, size));
    }

    @GetMapping("/liability")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PointLiabilityResponse> liability() {
        return ApiResponse.success(200, "Success", accountService.liability());
    }

    @GetMapping("/config")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<LoyaltyConfigResponse> config() {
        return ApiResponse.success(200, "Success", configService.currentResponse());
    }

    @GetMapping("/config/history")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<java.util.List<LoyaltyConfigResponse>> configHistory() {
        return ApiResponse.success(200, "Success", configService.history());
    }

    @PutMapping("/config")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<LoyaltyConfigResponse> updateConfig(
            @RequestBody LoyaltyConfigRequest request) {
        return ApiResponse.success(200, "Konfiguration gespeichert", configService.update(request));
    }

    @PostMapping("/admin/expire")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<Integer> expire(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success", expiryService.expireDue(actor(jwt)));
    }

    @PostMapping("/admin/tier-refresh")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Integer> tierRefresh() {
        return ApiResponse.success(200, "Success", tierService.refreshAll("MANUAL"));
    }

    @PostMapping("/admin/birthday-run")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Integer> birthdayRun() {
        return ApiResponse.success(200, "Success", benefitService.runBirthdayBonuses());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getClaimAsString("id"));
    }

    private static String actor(Jwt jwt) {
        return jwt != null && jwt.getSubject() != null ? jwt.getSubject() : "system";
    }
}
