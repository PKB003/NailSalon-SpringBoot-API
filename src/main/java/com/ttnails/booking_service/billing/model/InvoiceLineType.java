package com.ttnails.booking_service.billing.model;

/** Loại dòng hoá đơn. */
public enum InvoiceLineType {
    /** Dịch vụ lấy từ booking/booking_item. */
    SERVICE,
    /** Add-on nhập tay hoặc dịch vụ phát sinh tại quầy. */
    ADDON,
    /** Trinkgeld — không chịu VAT (D15). */
    TIP
}
