package com.ttnails.booking_service.loyalty.model;

import java.util.Locale;

/** Trạng thái referral (S4-08). */
public enum ReferralStatus {
    PENDING,
    COMPLETED,
    REWARDED,
    CANCELLED;

    public static ReferralStatus parse(String value) {
        if (value == null || value.isBlank()) return PENDING;
        return ReferralStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
