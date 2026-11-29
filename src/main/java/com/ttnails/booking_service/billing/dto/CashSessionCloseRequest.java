package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Đóng ca + đếm quỹ → Z-report. */
@Data
public class CashSessionCloseRequest {

    @NotNull
    @DecimalMin(value = "0.00", message = "Gezählter Betrag darf nicht negativ sein")
    private BigDecimal countedCash;

    private String note;
}
