package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Request hoàn tiền một payment. */
@Data
public class RefundRequest {

    @NotNull
    @DecimalMin(value = "0.01", message = "Erstattungsbetrag muss größer als 0 sein")
    private BigDecimal amount;

    @NotBlank
    private String reason;
}
