package com.ttnails.booking_service.loyalty.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Đánh dấu quyền lợi hạng đã dùng trong kỳ (S4-05). Unique
 * {@code (account_id, benefit_type, period_key)} chống dùng 2 lần.
 */
@Entity
@Table(name = "loyalty_benefit_usage")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyBenefitUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "benefit_type", nullable = false, length = 32)
    private String benefitType;

    @Column(name = "period_key", nullable = false, length = 32)
    private String periodKey;

    @Column(length = 191)
    private String reference;

    @Column(name = "used_at", nullable = false)
    private LocalDateTime usedAt;
}
