package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Dòng hoá đơn — snapshot net/VAT/gross sau khi phân bổ discount.
 *
 * <p>{@code unitPriceGross} là giá gốc trước discount; {@code grossAmount} là giá
 * sau discount và là cơ sở tính VAT của dòng. Tip là dòng riêng, VAT = 0.</p>
 */
@Entity
@Table(name = "invoice_line")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    /** `position` là từ khoá PostgreSQL → cột `line_position`, JSON vẫn trả `position`. */
    @Column(name = "line_position", nullable = false)
    private int position;

    /** SERVICE | ADDON | TIP */
    @Column(name = "line_type", nullable = false, length = 16)
    private String lineType;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price_gross", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPriceGross;

    @Column(name = "discount_share", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountShare;

    @Column(name = "net_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "vat_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "gross_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "tax_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRate;

    @Column(name = "tax_code", nullable = false, length = 16)
    private String taxCode;

    @Column(name = "revenue_account", nullable = false, length = 16)
    private String revenueAccount;

    @Column(name = "service_id")
    private Long serviceId;

    @Column(name = "staff_id")
    private Long staffId;

    @Column(name = "staff_name")
    private String staffName;

    @Column(name = "staff_commission_rate", precision = 5, scale = 4)
    private BigDecimal staffCommissionRate;

    @Column(name = "commission_amount", precision = 10, scale = 2)
    private BigDecimal commissionAmount;

    @Column(name = "booking_item_id")
    private Long bookingItemId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
