package com.ttnails.booking_service.loyalty.model;

import java.util.Locale;

/**
 * Hạng khách hàng — D18: Silver 0–299, Gold 300–799, Platinum ≥ 800 EUR
 * rolling 12 tháng. Thứ tự {@link #rank()} dùng cho soft-landing.
 */
public enum LoyaltyTier {
    SILVER(1),
    GOLD(2),
    PLATINUM(3);

    private final int rank;

    LoyaltyTier(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    public boolean isAtLeast(LoyaltyTier other) {
        return rank >= other.rank;
    }

    public static LoyaltyTier parse(String value) {
        if (value == null || value.isBlank()) return SILVER;
        return LoyaltyTier.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
