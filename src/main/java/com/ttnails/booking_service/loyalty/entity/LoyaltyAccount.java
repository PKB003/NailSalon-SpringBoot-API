package com.ttnails.booking_service.loyalty.entity;

import com.ttnails.booking_service.loyalty.model.LoyaltyTier;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ví điểm của khách (S4-01). {@code pointsBalance} là cache của tổng ledger;
 * mọi thay đổi phải đi qua {@code LoyaltyLedgerService} để bảo đảm
 * {@code balance = SUM(loyalty_transaction.points)}.
 */
@Entity
@Table(name = "loyalty_account")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "customer_id", nullable = false, unique = true)
    private UUID customerId;

    @Column(name = "points_balance", nullable = false)
    private int pointsBalance;

    @Column(name = "lifetime_points", nullable = false)
    private int lifetimePoints;

    @Column(nullable = false, length = 16)
    private String tier;

    @Column(name = "tier_since", nullable = false)
    private LocalDateTime tierSince;

    /** Còn trong giai đoạn soft-landing thì chưa bị hạ hạng. */
    @Column(name = "soft_landing_until")
    private LocalDateTime softLandingUntil;

    @Column(name = "rolling_spend", nullable = false, precision = 10, scale = 2)
    private BigDecimal rollingSpend;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public LoyaltyTier tierEnum() {
        return LoyaltyTier.parse(tier);
    }
}
