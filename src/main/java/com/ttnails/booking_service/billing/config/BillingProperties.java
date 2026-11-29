package com.ttnails.booking_service.billing.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Cấu hình hoá đơn/thuế/kế toán (S3). Thay đổi thông tin pháp lý của tiệm không cần
 * sửa code — chỉ cần đổi biến môi trường. Snapshot được lưu vào từng hoá đơn nên
 * hoá đơn cũ không bị ảnh hưởng khi đổi cấu hình.
 *
 * <pre>
 * app:
 *   billing:
 *     seller-name: TT Nails
 *     seller-address: Musterstraße 1, 10115 Berlin
 *     seller-tax-number: 12/345/67890
 *     seller-vat-id: DE123456789
 *     invoice-prefix: RE
 *     small-business-note: Keine Umsatzsteuer gemäß §19 UStG
 *     tax-mode: SMALL_BUSINESS         # SMALL_BUSINESS | STANDARD_19
 *     tax-rate: 0.00
 *     tax-code: "0"
 *     revenue-account: "8400"
 *     tip-staff-share: 0.80
 *     deposit-enabled: false
 *     deposit-percent: 20
 * </pre>
 */
@Component
@ConfigurationProperties(prefix = "app.billing")
@Data
public class BillingProperties {

    // --- seller (Pflichtangaben §14 UStG) ---
    private String sellerName = "TT Nails";
    private String sellerAddress = "Musterstraße 1, 10115 Berlin";
    private String sellerTaxNumber = "";
    private String sellerVatId = "";
    private String sellerPhone = "";
    private String sellerEmail = "";

    // --- invoice ---
    private String invoicePrefix = "RE";
    private String smallBusinessNote = "Keine Umsatzsteuer gemäß §19 UStG";

    // --- tax defaults (DB tax_config ghi đè khi có) ---
    private String taxMode = "SMALL_BUSINESS";
    private BigDecimal taxRate = new BigDecimal("0.00");
    private String taxCode = "0";
    private String revenueAccount = "8400";

    // --- tip ---
    /** 80% cho thợ, 20% house (D15). */
    private BigDecimal tipStaffShare = new BigDecimal("0.80");

    // --- deposit (D4) ---
    private boolean depositEnabled = false;
    private BigDecimal depositPercent = new BigDecimal("20.00");

    // --- DATEV (draft — chờ Steuerberater xác nhận) ---
    private String datevDebtorAccount = "10000";
    private String datevRevenueAccount = "8400";
    private String datevCashAccount = "1600";
    private String datevBankAccount = "1200";
    private String datevConsultantNumber = "00000";
    private String datevClientNumber = "00000";
}
