package com.ttnails.booking_service.billing.model;

/**
 * Chế độ thuế của tiệm (D16).
 *
 * <ul>
 *   <li>{@link #SMALL_BUSINESS} — §19 UStG: không thu VAT, hoá đơn ghi chú
 *       "Keine Umsatzsteuer gemäß §19 UStG".</li>
 *   <li>{@link #STANDARD_19} — VAT 19% (Regelsteuersatz).</li>
 * </ul>
 */
public enum TaxMode {
    SMALL_BUSINESS,
    STANDARD_19
}
