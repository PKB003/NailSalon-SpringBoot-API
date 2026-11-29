package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Hoàn cọc. */
@Data
public class DepositRefundRequest {

    @NotBlank
    private String reason;
}
