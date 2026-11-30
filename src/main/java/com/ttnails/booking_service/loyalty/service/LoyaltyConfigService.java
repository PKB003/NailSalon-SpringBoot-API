package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.loyalty.dto.LoyaltyConfigRequest;
import com.ttnails.booking_service.loyalty.dto.LoyaltyConfigResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyProgramConfig;
import com.ttnails.booking_service.loyalty.repository.LoyaltyProgramConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Cấu hình loyalty có hiệu lực theo ngày (S4-01). Đổi rule = thêm bản ghi mới,
 * không sửa lịch sử và không cần deploy.
 */
@Service
@RequiredArgsConstructor
public class LoyaltyConfigService {

    private final LoyaltyProgramConfigRepository repository;

    @Transactional
    public LoyaltyProgramConfig current() {
        return repository.findFirstByActiveTrueOrderByValidFromDesc()
                .orElseGet(this::createDefaultIfMissing);
    }

    @Transactional
    public synchronized LoyaltyProgramConfig createDefaultIfMissing() {
        return repository.findFirstByActiveTrueOrderByValidFromDesc().orElseGet(() -> {
            LoyaltyProgramConfig config = defaults(LocalDateTime.now());
            return repository.save(config);
        });
    }

    @Transactional(readOnly = true)
    public LoyaltyConfigResponse currentResponse() {
        return toResponse(current());
    }

    @Transactional(readOnly = true)
    public List<LoyaltyConfigResponse> history() {
        return repository.findAllByOrderByValidFromDesc().stream()
                .map(LoyaltyConfigService::toResponse)
                .toList();
    }

    /**
     * Tạo cấu hình mới; bản ghi cũ bị tắt. Field null giữ giá trị đang dùng.
     */
    @Transactional
    public LoyaltyConfigResponse update(LoyaltyConfigRequest request) {
        LoyaltyProgramConfig previous = current();
        LoyaltyProgramConfig next = defaults(LocalDateTime.now());
        merge(previous, next, request);
        validate(next);
        previous.setActive(false);
        repository.save(previous);
        next.setActive(true);
        next.setValidFrom(LocalDateTime.now());
        next.setCreatedAt(LocalDateTime.now());
        return toResponse(repository.save(next));
    }

    public static LoyaltyProgramConfig defaults(LocalDateTime now) {
        return LoyaltyProgramConfig.builder()
                .earnRate(new BigDecimal("10.00"))
                .pointValue(new BigDecimal("0.0500"))
                .minRedeemPoints(10)
                .expiryMonths(12)
                .welcomeBonusPoints(20)
                .referralBonusPoints(50)
                .happyHourMultiplier(new BigDecimal("2.00"))
                .happyHourDays("TUESDAY,WEDNESDAY")
                .silverMinSpend(new BigDecimal("0.00"))
                .goldMinSpend(new BigDecimal("300.00"))
                .platinumMinSpend(new BigDecimal("800.00"))
                .silverMultiplier(new BigDecimal("1.00"))
                .goldMultiplier(new BigDecimal("1.25"))
                .platinumMultiplier(new BigDecimal("1.50"))
                .silverMaxRedeemPercent(new BigDecimal("10.00"))
                .goldMaxRedeemPercent(new BigDecimal("15.00"))
                .platinumMaxRedeemPercent(new BigDecimal("20.00"))
                .silverBirthdayBonus(20)
                .goldBirthdayBonus(50)
                .platinumBirthdayBonus(100)
                .goldPriorityBooking(true)
                .platinumPriorityBooking(true)
                .goldLateReschedulesPerMonth(1)
                .platinumLateReschedulesPerMonth(2)
                .platinumFreeAddonsPerQuarter(1)
                .softLandingMonths(1)
                .active(true)
                .validFrom(now)
                .createdAt(now)
                .build();
    }

    private void merge(LoyaltyProgramConfig previous, LoyaltyProgramConfig next, LoyaltyConfigRequest request) {
        next.setEarnRate(or(request.getEarnRate(), previous.getEarnRate()));
        next.setPointValue(or(request.getPointValue(), previous.getPointValue()));
        next.setMinRedeemPoints(or(request.getMinRedeemPoints(), previous.getMinRedeemPoints()));
        next.setExpiryMonths(or(request.getExpiryMonths(), previous.getExpiryMonths()));
        next.setWelcomeBonusPoints(or(request.getWelcomeBonusPoints(), previous.getWelcomeBonusPoints()));
        next.setReferralBonusPoints(or(request.getReferralBonusPoints(), previous.getReferralBonusPoints()));
        next.setHappyHourMultiplier(or(request.getHappyHourMultiplier(), previous.getHappyHourMultiplier()));
        next.setHappyHourDays(request.getHappyHourDays() != null
                ? request.getHappyHourDays() : previous.getHappyHourDays());
        next.setSilverMinSpend(or(request.getSilverMinSpend(), previous.getSilverMinSpend()));
        next.setGoldMinSpend(or(request.getGoldMinSpend(), previous.getGoldMinSpend()));
        next.setPlatinumMinSpend(or(request.getPlatinumMinSpend(), previous.getPlatinumMinSpend()));
        next.setSilverMultiplier(or(request.getSilverMultiplier(), previous.getSilverMultiplier()));
        next.setGoldMultiplier(or(request.getGoldMultiplier(), previous.getGoldMultiplier()));
        next.setPlatinumMultiplier(or(request.getPlatinumMultiplier(), previous.getPlatinumMultiplier()));
        next.setSilverMaxRedeemPercent(or(request.getSilverMaxRedeemPercent(),
                previous.getSilverMaxRedeemPercent()));
        next.setGoldMaxRedeemPercent(or(request.getGoldMaxRedeemPercent(),
                previous.getGoldMaxRedeemPercent()));
        next.setPlatinumMaxRedeemPercent(or(request.getPlatinumMaxRedeemPercent(),
                previous.getPlatinumMaxRedeemPercent()));
        next.setSilverBirthdayBonus(or(request.getSilverBirthdayBonus(), previous.getSilverBirthdayBonus()));
        next.setGoldBirthdayBonus(or(request.getGoldBirthdayBonus(), previous.getGoldBirthdayBonus()));
        next.setPlatinumBirthdayBonus(or(request.getPlatinumBirthdayBonus(), previous.getPlatinumBirthdayBonus()));
        next.setGoldPriorityBooking(or(request.getGoldPriorityBooking(), previous.isGoldPriorityBooking()));
        next.setPlatinumPriorityBooking(or(request.getPlatinumPriorityBooking(),
                previous.isPlatinumPriorityBooking()));
        next.setGoldLateReschedulesPerMonth(or(request.getGoldLateReschedulesPerMonth(),
                previous.getGoldLateReschedulesPerMonth()));
        next.setPlatinumLateReschedulesPerMonth(or(request.getPlatinumLateReschedulesPerMonth(),
                previous.getPlatinumLateReschedulesPerMonth()));
        next.setPlatinumFreeAddonsPerQuarter(or(request.getPlatinumFreeAddonsPerQuarter(),
                previous.getPlatinumFreeAddonsPerQuarter()));
        next.setSoftLandingMonths(or(request.getSoftLandingMonths(), previous.getSoftLandingMonths()));
    }

    private void validate(LoyaltyProgramConfig config) {
        if (config.getEarnRate().signum() <= 0 || config.getPointValue().signum() <= 0) {
            throw new IllegalArgumentException("Earn rate and point value must be positive");
        }
        if (config.getSilverMinSpend().compareTo(config.getGoldMinSpend()) >= 0
                || config.getGoldMinSpend().compareTo(config.getPlatinumMinSpend()) >= 0) {
            throw new IllegalArgumentException("Tier thresholds must be ascending");
        }
    }

    private static <T> T or(T value, T fallback) {
        return value != null ? value : fallback;
    }

    public static LoyaltyConfigResponse toResponse(LoyaltyProgramConfig config) {
        return LoyaltyConfigResponse.builder()
                .id(config.getId())
                .earnRate(config.getEarnRate())
                .pointValue(config.getPointValue())
                .minRedeemPoints(config.getMinRedeemPoints())
                .expiryMonths(config.getExpiryMonths())
                .welcomeBonusPoints(config.getWelcomeBonusPoints())
                .referralBonusPoints(config.getReferralBonusPoints())
                .happyHourMultiplier(config.getHappyHourMultiplier())
                .happyHourDays(config.getHappyHourDays())
                .silverMinSpend(config.getSilverMinSpend())
                .goldMinSpend(config.getGoldMinSpend())
                .platinumMinSpend(config.getPlatinumMinSpend())
                .silverMultiplier(config.getSilverMultiplier())
                .goldMultiplier(config.getGoldMultiplier())
                .platinumMultiplier(config.getPlatinumMultiplier())
                .silverMaxRedeemPercent(config.getSilverMaxRedeemPercent())
                .goldMaxRedeemPercent(config.getGoldMaxRedeemPercent())
                .platinumMaxRedeemPercent(config.getPlatinumMaxRedeemPercent())
                .silverBirthdayBonus(config.getSilverBirthdayBonus())
                .goldBirthdayBonus(config.getGoldBirthdayBonus())
                .platinumBirthdayBonus(config.getPlatinumBirthdayBonus())
                .goldPriorityBooking(config.isGoldPriorityBooking())
                .platinumPriorityBooking(config.isPlatinumPriorityBooking())
                .goldLateReschedulesPerMonth(config.getGoldLateReschedulesPerMonth())
                .platinumLateReschedulesPerMonth(config.getPlatinumLateReschedulesPerMonth())
                .platinumFreeAddonsPerQuarter(config.getPlatinumFreeAddonsPerQuarter())
                .softLandingMonths(config.getSoftLandingMonths())
                .active(config.isActive())
                .validFrom(config.getValidFrom())
                .createdAt(config.getCreatedAt())
                .build();
    }
}
