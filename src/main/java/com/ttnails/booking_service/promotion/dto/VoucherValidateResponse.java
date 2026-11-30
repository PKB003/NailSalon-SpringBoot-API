package com.ttnails.booking_service.promotion.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/** Kết quả validate voucher. */
@Data
@Builder
public class VoucherValidateResponse {
    private String code;
    private boolean applicable;
    private BigDecimal discount;
    private BigDecimal billAfterDiscount;
    private String reason;
    private String type;
    private BigDecimal value;
}
