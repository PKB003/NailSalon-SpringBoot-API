package com.ttnails.booking_service.loyalty.model;

import java.util.Locale;

/**
 * Loại bút toán điểm (S4-01). {@code points} luôn có dấu: dương = cộng, âm = trừ.
 */
public enum LoyaltyTransactionType {
    /** Cộng điểm sau khi hoàn thành dịch vụ (idempotent theo booking). */
    EARN,
    /** Đổi điểm khi checkout. */
    REDEEM,
    /** Hoàn điểm đã đổi khi refund/storno. */
    REDEEM_RESTORE,
    /** Trừ lại điểm đã cộng khi refund/storno. */
    EARN_REVERSAL,
    /** Thưởng đăng ký mới. */
    WELCOME,
    /** Thưởng giới thiệu (cả 2 phía). */
    REFERRAL,
    /** Thưởng sinh nhật. */
    BIRTHDAY,
    /** Điểm hết hạn FIFO. */
    EXPIRE,
    /** Điều chỉnh thủ công bởi admin. */
    ADJUST;

    public static LoyaltyTransactionType parse(String value) {
        if (value == null || value.isBlank()) return ADJUST;
        return LoyaltyTransactionType.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
