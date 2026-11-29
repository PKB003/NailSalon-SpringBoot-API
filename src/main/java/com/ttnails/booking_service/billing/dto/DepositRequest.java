package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/** Ghi nhận cọc thủ công. {@code amount} null → dùng % của policy. */
@Data
public class DepositRequest {

    @NotNull
    private Long bookingId;

    @DecimalMin(value = "0.01", message = "Anzahlung muss größer als 0 sein")
    private BigDecimal amount;

    /** CASH | CARD | BANK_TRANSFER — mặc định BANK_TRANSFER. */
    private String method;

    private String reference;
    private String note;
}
