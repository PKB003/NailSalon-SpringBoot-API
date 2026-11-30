package com.ttnails.booking_service.review.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.review.dto.*;
import com.ttnails.booking_service.review.service.ReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Review (S4-07): khách tạo cho booking đã hoàn thành; admin duyệt/trả lời;
 * danh sách APPROVED hiển thị công khai.
 */
@RestController
@RequestMapping("/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<ReviewResponse> create(@Valid @RequestBody ReviewRequest request,
                                              @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(201, "Bewertung gespeichert",
                reviewService.create(userId(jwt), request));
    }

    @GetMapping("/booking/{bookingId}/eligibility")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<ReviewEligibilityResponse> eligibility(@PathVariable Long bookingId,
                                                              @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success",
                reviewService.eligibility(bookingId, userId(jwt)));
    }

    @GetMapping("/my")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<ReviewResponse>> my(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Success", reviewService.myReviews(userId(jwt)));
    }

    @GetMapping("/{id}")
    public ApiResponse<ReviewResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", reviewService.get(id));
    }

    /** Danh sách review công khai (mặc định APPROVED). */
    @GetMapping
    public ApiResponse<PageResponse<ReviewResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long staffId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", reviewService.approved(status, staffId, page, size));
    }

    @GetMapping("/staff/{staffId}")
    public ApiResponse<StaffReviewSummaryResponse> staffSummary(
            @PathVariable Long staffId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success", reviewService.staffSummary(staffId, page, size));
    }

    @PostMapping("/{id}/moderate")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<ReviewResponse> moderate(@PathVariable UUID id,
                                                @Valid @RequestBody ReviewModerateRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Bewertung moderiert",
                reviewService.moderate(id, request, actor(jwt)));
    }

    @PostMapping("/{id}/reply")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<ReviewResponse> reply(@PathVariable UUID id,
                                             @Valid @RequestBody ReviewReplyRequest request,
                                             @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Antwort gespeichert",
                reviewService.reply(id, request, actor(jwt)));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getClaimAsString("id"));
    }

    private static String actor(Jwt jwt) {
        return jwt != null && jwt.getSubject() != null ? jwt.getSubject() : "system";
    }
}
