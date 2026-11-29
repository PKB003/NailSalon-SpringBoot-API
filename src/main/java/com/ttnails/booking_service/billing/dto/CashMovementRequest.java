package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Bút toán quỹ thủ công (nộp/rút tiền mặt). */
@Data
public class CashMovementRequest {

    /** DEPOSIT | WITHDRAWAL */
    @NotBlank
    private String type;

    @NotNull
    @DecimalMin(value = "0.01", message = "Betrag muss größer als 0 sein")
    private BigDecimal amount;

    private String description;
}
