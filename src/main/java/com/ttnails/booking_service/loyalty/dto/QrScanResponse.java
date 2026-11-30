package com.ttnails.booking_service.loyalty.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/** Kết quả scan QR — idempotent khi scan lại cùng booking. */
@Data
@Builder
public class QrScanResponse {
    private Long bookingId;
    private String customerId;
    private int pointsEarned;
    private int balance;
    private String tier;
    private boolean alreadyApplied;
    private LocalDateTime appliedAt;
}
