package com.ttnails.booking_service.loyalty.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Nhập mã giới thiệu của người khác (S4-08). */
@Data
public class ReferralRedeemRequest {
    @NotBlank
    private String code;
}
