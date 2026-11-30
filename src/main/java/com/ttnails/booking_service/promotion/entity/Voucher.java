package com.ttnails.booking_service.promotion.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Voucher (S4-06). Soft delete bằng {@code active=false}; không xoá cứng vì
 * còn {@link VoucherRedemption} tham chiếu.
 */
@Entity
@Table(name = "voucher")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Voucher {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String code;

    @Column(length = 500)
    private String description;

    /** PERCENT | FIXED */
    @Column(name = "voucher_type", nullable = false, length = 16)
    private String voucherType;

    @Column(name = "voucher_value", nullable = false, precision = 10, scale = 2)
    private BigDecimal value;

    @Column(name = "min_spend", nullable = false, precision = 10, scale = 2)
    private BigDecimal minSpend;

    @Column(name = "max_uses")
    private Integer maxUses;

    @Column(name = "used_count", nullable = false)
    private int usedCount;

    @Column(name = "per_customer_limit")
    private Integer perCustomerLimit;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Column(name = "stacking_allowed", nullable = false)
    private boolean stackingAllowed;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public boolean isCurrentlyUsable(LocalDateTime now) {
        return active && !now.isBefore(startAt) && !now.isAfter(endAt);
    }

    public boolean hasUsesLeft() {
        return maxUses == null || usedCount < maxUses;
    }
}
