package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Một dòng split payment. */
@Data
public class PaymentRequest {

    /** CASH | CARD | BANK_TRANSFER */
    @NotBlank
    private String method;

    @NotNull
    @DecimalMin(value = "0.01", message = "Zahlungsbetrag muss größer als 0 sein")
    private BigDecimal amount;

    private String reference;
}
