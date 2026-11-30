package com.ttnails.booking_service.promotion.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Một lần dùng voucher cho một booking/hoá đơn (S4-06). */
@Entity
@Table(name = "voucher_redemption",
        uniqueConstraints = @UniqueConstraint(name = "uk_voucher_booking",
                columnNames = {"voucher_id", "booking_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoucherRedemption {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "voucher_id", nullable = false)
    private UUID voucherId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
