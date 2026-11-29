package com.ttnails.booking_service.billing.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Response cấu hình thuế hiện tại / lịch sử. */
public record TaxConfigResponse(
        Long id,
        String taxMode,
        BigDecimal taxRate,
        String taxCode,
        String revenueAccount,
        boolean active,
        LocalDateTime validFrom) {
}
