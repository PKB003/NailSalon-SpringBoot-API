package com.ttnails.booking_service.promotion.model;

import java.util.Locale;

/** Loại voucher: giảm theo % hoặc số tiền cố định. */
public enum VoucherType {
    PERCENT,
    FIXED;

    public static VoucherType parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Voucher type is required");
        }
        return VoucherType.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
