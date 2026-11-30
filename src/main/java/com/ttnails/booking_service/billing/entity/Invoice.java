package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Hoá đơn §14 UStG — snapshot toàn bộ dữ liệu pháp lý tại thời điểm phát hành.
 *
 * <p>Không sửa nội dung sau khi phát hành; Storno tạo chứng từ mới tham chiếu
 * {@link #stornoOfInvoiceId}. Tổng tiền:</p>
 * <pre>
 * grossTotal  = netTotal + vatTotal         (VAT base, không gồm tip)
 * amountDue   = grossTotal + tipTotal        (tip không VAT — D15)
 * paidTotal   = tổng payment - refund
 * </pre>
 */
@Entity
@Table(name = "invoice")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "invoice_number", nullable = false, unique = true, length = 32)
    private String invoiceNumber;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "customer_id")
    private UUID customerId;

    /** ISSUED | PARTIALLY_REFUNDED | REFUNDED | STORNO */
    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "tax_mode", nullable = false, length = 32)
    private String taxMode;

    @Column(name = "tax_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRate;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "net_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal netTotal;

    @Column(name = "vat_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "gross_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal grossTotal;

    @Column(name = "discount_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountTotal;

    @Column(name = "tip_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal tipTotal;

    @Column(name = "amount_due", nullable = false, precision = 10, scale = 2)
    private BigDecimal amountDue;

    @Column(name = "paid_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal paidTotal;

    @Column(name = "refunded_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal refundedTotal;

    @Column(name = "service_date", nullable = false)
    private LocalDate serviceDate;

    @Column(name = "issued_at", nullable = false)
    private LocalDateTime issuedAt;

    // --- seller snapshot (Pflichtangaben §14 UStG) ---
    @Column(name = "seller_name", nullable = false)
    private String sellerName;

    @Column(name = "seller_address", nullable = false, length = 500)
    private String sellerAddress;

    @Column(name = "seller_tax_number", length = 64)
    private String sellerTaxNumber;

    @Column(name = "seller_vat_id", length = 64)
    private String sellerVatId;

    // --- buyer snapshot ---
    @Column(name = "buyer_name")
    private String buyerName;

    @Column(name = "buyer_address", length = 500)
    private String buyerAddress;

    @Column(name = "buyer_email")
    private String buyerEmail;

    @Column(name = "storno_of_invoice_id")
    private UUID stornoOfInvoiceId;

    @Column(name = "storno_reason", length = 500)
    private String stornoReason;

    @Column(length = 1000)
    private String note;

    @Column(name = "tse_tx_id")
    private UUID tseTxId;

    @Column(name = "tse_status", length = 32)
    private String tseStatus;

    // --- Sprint 4: loyalty snapshot (S4-03) ---
    @Column(name = "loyalty_customer_id")
    private UUID loyaltyCustomerId;

    @Column(name = "voucher_code", length = 64)
    private String voucherCode;

    @Column(name = "voucher_discount", nullable = false, precision = 10, scale = 2)
    private BigDecimal voucherDiscount;

    @Column(name = "points_redeemed", nullable = false)
    private int pointsRedeemed;

    @Column(name = "points_discount", nullable = false, precision = 10, scale = 2)
    private BigDecimal pointsDiscount;

    @Column(name = "points_earned", nullable = false)
    private int pointsEarned;

    @Column(name = "points_reversed", nullable = false)
    private int pointsReversed;

    @Column(name = "redeem_restored", nullable = false)
    private int redeemRestored;

    @Column(name = "loyalty_tier", length = 16)
    private String loyaltyTier;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public boolean isStornoDocument() {
        return stornoOfInvoiceId != null;
    }

    public boolean isMutable() {
        return "ISSUED".equals(status) || "PARTIALLY_REFUNDED".equals(status);
    }
}
