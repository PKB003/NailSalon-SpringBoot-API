package com.ttnails.booking_service.promotion.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Kiểm tra voucher trước khi checkout (không tiêu lượt). */
@Data
public class VoucherValidateRequest {
    @NotBlank
    private String code;

    @NotNull
    @DecimalMin("0.00")
    private BigDecimal billAmount;

    /** Giảm giá thủ công đang có — dùng để kiểm tra stacking. */
    private BigDecimal manualDiscount = BigDecimal.ZERO;
}
