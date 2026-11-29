package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import lombok.Data;

import java.math.BigDecimal;

/** Mở ca quỹ với tiền lẻ đầu ca. */
@Data
public class CashSessionOpenRequest {

    private Long branchId;

    @DecimalMin(value = "0.00", message = "Wechselgeld darf nicht negativ sein")
    private BigDecimal openingFloat = BigDecimal.ZERO;

    private String note;
}
