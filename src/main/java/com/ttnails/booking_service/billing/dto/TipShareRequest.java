package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Phân bổ tip thủ công cho một thợ. */
@Data
public class TipShareRequest {

    @NotNull
    private Long staffId;

    @NotNull
    @DecimalMin(value = "0.01", message = "Trinkgeldanteil muss größer als 0 sein")
    private BigDecimal amount;
}
