package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Một dòng thanh toán của hoá đơn (split payment). */
@Entity
@Table(name = "payment")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "booking_id")
    private Long bookingId;

    /** CASH | CARD | BANK_TRANSFER */
    @Column(nullable = false, length = 16)
    private String method;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** Phần tip nằm trong {@link #amount} — dùng cho báo cáo, không VAT. */
    @Column(name = "tip_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal tipAmount;

    /** COMPLETED | PARTIALLY_REFUNDED | REFUNDED */
    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "paid_at", nullable = false)
    private LocalDateTime paidAt;

    @Column(length = 255)
    private String reference;

    @Column(name = "cash_session_id")
    private UUID cashSessionId;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
