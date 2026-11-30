package com.ttnails.booking_service.loyalty.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** Lễ tân scan QR và gắn với booking vừa hoàn thành (S4-02). */
@Data
public class QrScanRequest {
    @NotBlank
    private String qrToken;

    @NotNull
    private Long bookingId;
}
