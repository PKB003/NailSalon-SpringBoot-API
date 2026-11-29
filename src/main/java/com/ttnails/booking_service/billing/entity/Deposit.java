package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Cọc của booking (S3-03). MVP ghi nhận thủ công; {@code gateway} để sẵn
 * {@code MANUAL} hoặc {@code STRIPE} khi tích hợp sau.
 */
@Entity
@Table(name = "deposit")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Deposit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** CASH | CARD | BANK_TRANSFER */
    @Column(nullable = false, length = 16)
    private String method;

    /** PENDING | PAID | REFUNDED | CANCELLED */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false, length = 32)
    private String gateway;

    @Column(name = "gateway_reference", length = 255)
    private String gatewayReference;

    @Column(length = 500)
    private String note;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    @Column(name = "refund_reason", length = 500)
    private String refundReason;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
