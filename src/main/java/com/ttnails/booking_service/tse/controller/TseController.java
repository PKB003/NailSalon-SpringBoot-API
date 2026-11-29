package com.ttnails.booking_service.tse.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.tse.dto.TseStatusResponse;
import com.ttnails.booking_service.tse.dto.TseTransactionResponse;
import com.ttnails.booking_service.tse.service.TseSigningService;
import com.ttnails.booking_service.tse.service.TseStatusService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * API vận hành TSE (S3, Plan §8 API table).
 *
 * <p>Chỉ MANAGER/ADMIN xem được. Không expose secret; TSS/client id đã mask.
 * {@code /transactions} dùng cho đối soát: lọc {@code PENDING} để retry thủ công.</p>
 */
@RestController
@RequestMapping("/tse")
@RequiredArgsConstructor
public class TseController {

    private final TseStatusService tseStatusService;
    private final TseSigningService tseSigningService;

    /** GET /tse/status — TSE có bật không, provider nào, đã có credential chưa. */
    @GetMapping("/status")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<TseStatusResponse> status() {
        return ApiResponse.success(200, "Success", tseStatusService.getStatus());
    }

    /** GET /tse/transactions?status=PENDING — danh sách giao dịch để đối soát. */
    @GetMapping("/transactions")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<PageResponse<TseTransactionResponse>> transactions(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success",
                tseSigningService.list(status, page, size));
    }

    /** POST /tse/transactions/{txId}/retry — retry với đúng tx_id đã lưu. */
    @PostMapping("/transactions/{txId}/retry")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<TseTransactionResponse> retry(@PathVariable UUID txId) {
        return ApiResponse.success(200, "TSE-Transaktion erneut gesendet",
                tseSigningService.retry(txId));
    }
}
