package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/** QR token trả về đúng 1 lần; DB chỉ lưu hash. */
@Data
@Builder
public class QrTokenResponse {
    private String token;
    private String customerId;
    private LocalDateTime expiresAt;
}
