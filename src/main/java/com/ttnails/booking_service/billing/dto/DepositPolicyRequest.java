package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.Data;

import java.math.BigDecimal;

/** Bật/tắt cọc và đổi % không cần deploy (D4, S3-03). */
@Data
public class DepositPolicyRequest {

    private boolean enabled;

    @DecimalMin(value = "0.00", message = "Prozentsatz darf nicht negativ sein")
    @DecimalMax(value = "100.00", message = "Prozentsatz darf maximal 100 sein")
    private BigDecimal percent;
}
