package com.ttnails.booking_service.loyalty.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/** Lịch sử lên/xuống hạng và soft-landing (S4-04). Append-only. */
@Entity
@Table(name = "tier_history")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TierHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "from_tier", nullable = false, length = 16)
    private String fromTier;

    @Column(name = "to_tier", nullable = false, length = 16)
    private String toTier;

    @Column(nullable = false, length = 64)
    private String reason;

    @Column(name = "effective_from", nullable = false)
    private LocalDateTime effectiveFrom;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
