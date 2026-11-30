package com.ttnails.booking_service.loyalty.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Bút toán điểm append-only (S4-01). Không sửa/xoá; sai sót ghi bút toán đối ứng.
 * {@code referenceKey} unique là chốt idempotency (booking, scan, refund, event).
 */
@Entity
@Table(name = "loyalty_transaction")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "transaction_type", nullable = false, length = 32)
    private String transactionType;

    /** Có dấu: dương = cộng, âm = trừ. */
    @Column(nullable = false)
    private int points;

    @Column(name = "balance_after", nullable = false)
    private int balanceAfter;

    /** Số điểm còn lại của bút toán EARN, dùng cho expiry FIFO. */
    @Column(name = "remaining_points", nullable = false)
    private int remainingPoints;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private boolean expired;

    @Column(name = "reference_key", nullable = false, unique = true, length = 191)
    private String referenceKey;

    @Column(length = 255)
    private String description;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
