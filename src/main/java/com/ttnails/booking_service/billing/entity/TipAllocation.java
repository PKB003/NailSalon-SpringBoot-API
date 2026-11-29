package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Phân bổ tip cho thợ hoặc house (mặc định 80/20 — D15).
 *
 * <p>Tip không chịu VAT và không tính loyalty. House share có {@code staffId = null}
 * và {@code kind = HOUSE}; không nằm trong payout của thợ.</p>
 */
@Entity
@Table(name = "tip_allocation")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TipAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "staff_id")
    private Long staffId;

    @Column(name = "staff_name")
    private String staffName;

    /** STAFF | HOUSE */
    @Column(nullable = false, length = 16)
    private String kind;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "share_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal sharePercent;

    /** PENDING | PAID */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "tip_payout_id")
    private UUID tipPayoutId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
