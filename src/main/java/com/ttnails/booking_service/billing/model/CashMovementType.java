package com.ttnails.booking_service.billing.model;

/**
 * Loại bút toán quỹ. {@code amount} lưu có dấu: dương = nhập quỹ, âm = xuất quỹ.
 */
public enum CashMovementType {
    OPENING,
    SALE,
    REFUND,
    TIP_PAYOUT,
    DEPOSIT,
    WITHDRAWAL
}
