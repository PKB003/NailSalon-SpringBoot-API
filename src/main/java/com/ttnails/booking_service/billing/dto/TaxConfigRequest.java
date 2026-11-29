package com.ttnails.booking_service.billing.dto;

import lombok.Data;

import java.math.BigDecimal;

/** Đổi chế độ thuế (D16) — ADMIN. */
@Data
public class TaxConfigRequest {

    /** SMALL_BUSINESS | STANDARD_19 */
    private String taxMode;

    /** Chỉ dùng cho STANDARD_19; null = 19. */
    private BigDecimal taxRate;

    private String taxCode;

    private String revenueAccount;
}
