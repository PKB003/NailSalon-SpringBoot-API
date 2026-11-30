package com.ttnails.booking_service.loyalty.entity;

import com.ttnails.booking_service.loyalty.model.LoyaltyTier;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Cấu hình chương trình loyalty có hiệu lực theo ngày (S4-01, D7/D12/D18).
 *
 * <p>Mọi rule đều nằm trong DB: chủ tiệm đổi bằng bản ghi mới, không cần deploy và
 * không sửa lịch sử. Bản ghi {@code active=true} có {@code valid_from} mới nhất là
 * cấu hình hiện hành.</p>
 */
@Entity
@Table(name = "loyalty_program_config")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyProgramConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** EUR chi tiêu để được 1 điểm (mặc định 10.00). */
    @Column(name = "earn_rate", nullable = false, precision = 10, scale = 2)
    private BigDecimal earnRate;

    /** Giá trị 1 điểm tính bằng EUR (mặc định 0.0500). */
    @Column(name = "point_value", nullable = false, precision = 10, scale = 4)
    private BigDecimal pointValue;

    @Column(name = "min_redeem_points", nullable = false)
    private int minRedeemPoints;

    @Column(name = "expiry_months", nullable = false)
    private int expiryMonths;

    @Column(name = "welcome_bonus_points", nullable = false)
    private int welcomeBonusPoints;

    @Column(name = "referral_bonus_points", nullable = false)
    private int referralBonusPoints;

    @Column(name = "happy_hour_multiplier", nullable = false, precision = 5, scale = 2)
    private BigDecimal happyHourMultiplier;

    /** Danh sách weekday viết hoa, phân tách dấu phẩy. */
    @Column(name = "happy_hour_days", nullable = false, length = 64)
    private String happyHourDays;

    @Column(name = "silver_min_spend", nullable = false, precision = 10, scale = 2)
    private BigDecimal silverMinSpend;

    @Column(name = "gold_min_spend", nullable = false, precision = 10, scale = 2)
    private BigDecimal goldMinSpend;

    @Column(name = "platinum_min_spend", nullable = false, precision = 10, scale = 2)
    private BigDecimal platinumMinSpend;

    @Column(name = "silver_multiplier", nullable = false, precision = 5, scale = 2)
    private BigDecimal silverMultiplier;

    @Column(name = "gold_multiplier", nullable = false, precision = 5, scale = 2)
    private BigDecimal goldMultiplier;

    @Column(name = "platinum_multiplier", nullable = false, precision = 5, scale = 2)
    private BigDecimal platinumMultiplier;

    @Column(name = "silver_max_redeem_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal silverMaxRedeemPercent;

    @Column(name = "gold_max_redeem_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal goldMaxRedeemPercent;

    @Column(name = "platinum_max_redeem_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal platinumMaxRedeemPercent;

    @Column(name = "silver_birthday_bonus", nullable = false)
    private int silverBirthdayBonus;

    @Column(name = "gold_birthday_bonus", nullable = false)
    private int goldBirthdayBonus;

    @Column(name = "platinum_birthday_bonus", nullable = false)
    private int platinumBirthdayBonus;

    @Column(name = "gold_priority_booking", nullable = false)
    private boolean goldPriorityBooking;

    @Column(name = "platinum_priority_booking", nullable = false)
    private boolean platinumPriorityBooking;

    @Column(name = "gold_late_reschedules_per_month", nullable = false)
    private int goldLateReschedulesPerMonth;

    @Column(name = "platinum_late_reschedules_per_month", nullable = false)
    private int platinumLateReschedulesPerMonth;

    @Column(name = "platinum_free_addons_per_quarter", nullable = false)
    private int platinumFreeAddonsPerQuarter;

    @Column(name = "soft_landing_months", nullable = false)
    private int softLandingMonths;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public BigDecimal multiplierFor(LoyaltyTier tier) {
        return switch (tier) {
            case GOLD -> goldMultiplier;
            case PLATINUM -> platinumMultiplier;
            default -> silverMultiplier;
        };
    }

    public BigDecimal maxRedeemPercentFor(LoyaltyTier tier) {
        return switch (tier) {
            case GOLD -> goldMaxRedeemPercent;
            case PLATINUM -> platinumMaxRedeemPercent;
            default -> silverMaxRedeemPercent;
        };
    }

    public int birthdayBonusFor(LoyaltyTier tier) {
        return switch (tier) {
            case GOLD -> goldBirthdayBonus;
            case PLATINUM -> platinumBirthdayBonus;
            default -> silverBirthdayBonus;
        };
    }

    public int lateReschedulesPerMonthFor(LoyaltyTier tier) {
        return switch (tier) {
            case GOLD -> goldLateReschedulesPerMonth;
            case PLATINUM -> platinumLateReschedulesPerMonth;
            default -> 0;
        };
    }

    public int freeAddonsPerQuarterFor(LoyaltyTier tier) {
        return tier == LoyaltyTier.PLATINUM ? platinumFreeAddonsPerQuarter : 0;
    }

    public boolean priorityBookingFor(LoyaltyTier tier) {
        return switch (tier) {
            case GOLD -> goldPriorityBooking;
            case PLATINUM -> platinumPriorityBooking;
            default -> false;
        };
    }

    public LoyaltyTier tierFor(BigDecimal spend) {
        BigDecimal value = spend != null ? spend : BigDecimal.ZERO;
        if (value.compareTo(platinumMinSpend) >= 0) return LoyaltyTier.PLATINUM;
        if (value.compareTo(goldMinSpend) >= 0) return LoyaltyTier.GOLD;
        return LoyaltyTier.SILVER;
    }
}
