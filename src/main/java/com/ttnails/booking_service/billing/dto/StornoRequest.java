package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Yêu cầu stornieren một hoá đơn — lý do bắt buộc (GoBD). */
@Data
public class StornoRequest {

    @NotBlank
    private String reason;
}
