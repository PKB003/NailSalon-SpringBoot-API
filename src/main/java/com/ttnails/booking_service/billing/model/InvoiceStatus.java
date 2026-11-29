package com.ttnails.booking_service.billing.model;

/**
 * Trạng thái hoá đơn.
 *
 * <p>{@link #STORNO} dùng cho cả hoá đơn gốc đã bị storniert và chứng từ storno
 * (phân biệt bằng {@code stornoOfInvoiceId}). Không xoá hoá đơn — GoBD.</p>
 */
public enum InvoiceStatus {
    ISSUED,
    PARTIALLY_REFUNDED,
    REFUNDED,
    STORNO
}
