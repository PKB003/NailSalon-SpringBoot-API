package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.TaxConfigRequest;
import com.ttnails.booking_service.billing.dto.TaxConfigResponse;
import com.ttnails.booking_service.billing.model.TaxMode;
import com.ttnails.booking_service.billing.service.TaxService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Locale;

/**
 * Cấu hình thuế (S3-04, D16). §19 hiện tại; có thể chuyển sang VAT 19% không cần deploy.
 * Hoá đơn cũ giữ snapshot nên đổi cấu hình không làm sai lệch kỳ trước.
 */
@RestController
@RequestMapping("/tax-config")
@RequiredArgsConstructor
public class TaxConfigController {

    private final TaxService taxService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<TaxConfigResponse> current() {
        return ApiResponse.success(200, "Success", taxService.currentResponse());
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<List<TaxConfigResponse>> history() {
        return ApiResponse.success(200, "Success", taxService.history());
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TaxConfigResponse> update(@Valid @RequestBody TaxConfigRequest request) {
        TaxMode mode;
        try {
            mode = TaxMode.valueOf(request.getTaxMode().trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException ex) {
            throw new AppException(ErrorCode.INVALID_TAX_CONFIG);
        }
        return ApiResponse.success(200, "Steuerkonfiguration aktualisiert",
                taxService.update(mode, request.getTaxRate(),
                        request.getTaxCode(), request.getRevenueAccount()));
    }
}
