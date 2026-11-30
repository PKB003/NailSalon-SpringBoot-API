package com.ttnails.booking_service.loyalty.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Xem trước số điểm có thể đổi cho một hoá đơn (không trừ điểm). */
@Data
public class RedeemPreviewRequest {
    @NotNull
    @DecimalMin("0.00")
    private BigDecimal billAmount;

    private Integer points;

    /** Mã voucher đã áp trước điểm (để tính đúng cap). */
    private String voucherCode;
}
