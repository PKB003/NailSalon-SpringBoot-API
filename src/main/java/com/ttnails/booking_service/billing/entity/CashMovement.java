package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Một bút toán quỹ (Kassenbuch). Append-only. */
@Entity
@Table(name = "cash_movement")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CashMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "cash_session_id", nullable = false)
    private UUID cashSessionId;

    /** OPENING | SALE | REFUND | TIP_PAYOUT | DEPOSIT | WITHDRAWAL */
    @Column(name = "movement_type", nullable = false, length = 24)
    private String movementType;

    /** Có dấu: dương = nhập quỹ, âm = xuất quỹ. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(length = 500)
    private String description;

    @Column(name = "reference_type", length = 32)
    private String referenceType;

    @Column(name = "reference_id", length = 64)
    private String referenceId;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
