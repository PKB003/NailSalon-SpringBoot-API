package com.ttnails.booking_service.billing.model;

/** Phương thức thanh toán (split payment cho phép nhiều dòng trên 1 hoá đơn). */
public enum PaymentMethod {
    CASH,
    CARD,
    BANK_TRANSFER
}
