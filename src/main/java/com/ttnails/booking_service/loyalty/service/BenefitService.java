package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.loyalty.dto.BenefitsResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.LoyaltyBenefitUsage;
import com.ttnails.booking_service.loyalty.entity.LoyaltyProgramConfig;
import com.ttnails.booking_service.loyalty.model.LoyaltyTier;
import com.ttnails.booking_service.loyalty.model.LoyaltyTransactionType;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import com.ttnails.booking_service.loyalty.repository.LoyaltyBenefitUsageRepository;
import com.ttnails.booking_service.loyalty.repository.LoyaltyTransactionRepository;
import com.ttnails.booking_service.users.entity.User;
import com.ttnails.booking_service.users.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Quyền lợi theo hạng (S4-05): sinh nhật, ưu tiên đặt lịch, đổi lịch muộn,
 * free add-on. Rule đọc từ {@code loyalty_program_config}; usage chống lặp theo kỳ.
 */
@Service
@RequiredArgsConstructor
public class BenefitService {

    public static final String BENEFIT_LATE_RESCHEDULE = "LATE_RESCHEDULE";
    public static final String BENEFIT_FREE_ADDON = "FREE_ADDON";

    private final LoyaltyAccountRepository accountRepository;
    private final LoyaltyBenefitUsageRepository usageRepository;
    private final LoyaltyTransactionRepository transactionRepository;
    private final LoyaltyLedgerService ledgerService;
    private final LoyaltyConfigService configService;
    private final LoyaltyTierService tierService;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public BenefitsResponse entitlements(LoyaltyAccount account) {
        LoyaltyProgramConfig config = configService.current();
        LoyaltyTier tier = account.tierEnum();
        LocalDate today = LocalDate.now();
        int birthdayBonus = config.birthdayBonusFor(tier);
        return BenefitsResponse.builder()
                .tier(tier.name())
                .birthdayBonusPoints(birthdayBonus)
                .birthdayAvailable(birthdayBonus > 0 && birthdayAvailable(account, today))
                .priorityBooking(config.priorityBookingFor(tier))
                .lateReschedulesPerMonth(config.lateReschedulesPerMonthFor(tier))
                .lateReschedulesRemaining(lateReschedulesRemaining(account, config, today))
                .freeAddonsPerQuarter(config.freeAddonsPerQuarterFor(tier))
                .freeAddonsRemaining(freeAddonsRemaining(account, config, today))
                .maxRedeemPercent(config.maxRedeemPercentFor(tier))
                .pointMultiplier(config.multiplierFor(tier))
                .nextTier(nextTierName(account, config))
                .spendToNextTier(tierService.spendToNextTier(account, config))
                .build();
    }

    /** Khách tự nhận thưởng sinh nhật (idempotent theo năm). */
    @Transactional
    public int claimBirthday(UUID customerId) {
        LoyaltyAccount account = accountRepository.findByCustomerIdForUpdate(customerId)
                .orElseThrow(() -> new AppException(ErrorCode.LOYALTY_ACCOUNT_NOT_FOUND));
        LoyaltyProgramConfig config = configService.current();
        LocalDate today = LocalDate.now();
        if (!birthdayAvailable(account, today)) {
            throw new AppException(ErrorCode.BIRTHDAY_NOT_ELIGIBLE);
        }
        int bonus = config.birthdayBonusFor(account.tierEnum());
        if (bonus <= 0) {
            throw new AppException(ErrorCode.BIRTHDAY_NOT_ELIGIBLE);
        }
        ledgerService.append(account.getId(), LoyaltyTransactionType.BIRTHDAY, bonus,
                "BIRTHDAY:" + customerId + ":" + today.getYear(), null, null,
                "Geburtstagsbonus " + today.getYear(), null, "system");
        return bonus;
    }

    /** Job/Admin: tặng sinh nhật cho tất cả khách đủ điều kiện trong tháng. */
    @Transactional
    public int runBirthdayBonuses() {
        LocalDate today = LocalDate.now();
        List<User> users = userRepository.findAll();
        int awarded = 0;
        for (User user : users) {
            if (user.getDob() == null || user.getDob().getMonthValue() != today.getMonthValue()) {
                continue;
            }
            var account = accountRepository.findByCustomerIdForUpdate(user.getId());
            if (account.isEmpty()) continue;
            if (!birthdayAvailable(account.get(), today)) continue;
            try {
                claimBirthday(user.getId());
                awarded++;
            } catch (AppException ignored) {
                // Không đủ điều kiện — bỏ qua.
            }
        }
        return awarded;
    }

    /**
     * Tiêu 1 lượt đổi lịch muộn (S4-05). Trả {@code true} nếu được dùng.
     * Gọi từ {@code BookingService} khi khách đổi trong vòng 24h.
     */
    @Transactional
    public boolean tryConsumeLateReschedule(UUID customerId) {
        if (customerId == null) return false;
        LocalDate today = LocalDate.now();
        var accountOpt = accountRepository.findByCustomerIdForUpdate(customerId);
        if (accountOpt.isEmpty()) return false;
        LoyaltyAccount account = accountOpt.get();
        LoyaltyProgramConfig config = configService.current();
        int allowed = config.lateReschedulesPerMonthFor(account.tierEnum());
        if (allowed <= 0) return false;
        String period = today.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        long used = usageRepository.countByAccountIdAndBenefitTypeAndPeriodKey(
                account.getId(), BENEFIT_LATE_RESCHEDULE, period);
        if (used >= allowed) return false;
        usageRepository.save(LoyaltyBenefitUsage.builder()
                .accountId(account.getId())
                .benefitType(BENEFIT_LATE_RESCHEDULE)
                .periodKey(period)
                .reference("late-reschedule-" + today)
                .usedAt(LocalDateTime.now())
                .build());
        return true;
    }

    /** Tiêu 1 free add-on/quý (Platinum). */
    @Transactional
    public int consumeFreeAddon(UUID customerId, String reference) {
        LoyaltyAccount account = accountRepository.findByCustomerIdForUpdate(customerId)
                .orElseThrow(() -> new AppException(ErrorCode.LOYALTY_ACCOUNT_NOT_FOUND));
        LoyaltyProgramConfig config = configService.current();
        int allowed = config.freeAddonsPerQuarterFor(account.tierEnum());
        if (allowed <= 0) {
            throw new AppException(ErrorCode.BENEFIT_NOT_AVAILABLE);
        }
        String period = quarterKey(LocalDate.now());
        long used = usageRepository.countByAccountIdAndBenefitTypeAndPeriodKey(
                account.getId(), BENEFIT_FREE_ADDON, period);
        if (used >= allowed) {
            throw new AppException(ErrorCode.BENEFIT_NOT_AVAILABLE);
        }
        usageRepository.save(LoyaltyBenefitUsage.builder()
                .accountId(account.getId())
                .benefitType(BENEFIT_FREE_ADDON)
                .periodKey(period)
                .reference(reference)
                .usedAt(LocalDateTime.now())
                .build());
        return allowed - (int) used - 1;
    }

    @Transactional(readOnly = true)
    public boolean priorityBooking(UUID customerId) {
        if (customerId == null) return false;
        return accountRepository.findByCustomerId(customerId)
                .map(account -> configService.current().priorityBookingFor(account.tierEnum()))
                .orElse(false);
    }

    private boolean birthdayAvailable(LoyaltyAccount account, LocalDate today) {
        User user = userRepository.findById(account.getCustomerId()).orElse(null);
        if (user == null || user.getDob() == null
                || user.getDob().getMonthValue() != today.getMonthValue()) {
            return false;
        }
        return !transactionRepository.existsByReferenceKey(
                "BIRTHDAY:" + account.getCustomerId() + ":" + today.getYear());
    }

    private int lateReschedulesRemaining(LoyaltyAccount account, LoyaltyProgramConfig config, LocalDate today) {
        int allowed = config.lateReschedulesPerMonthFor(account.tierEnum());
        if (allowed <= 0) return 0;
        String period = today.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        long used = usageRepository.countByAccountIdAndBenefitTypeAndPeriodKey(
                account.getId(), BENEFIT_LATE_RESCHEDULE, period);
        return Math.max(0, allowed - (int) used);
    }

    private int freeAddonsRemaining(LoyaltyAccount account, LoyaltyProgramConfig config, LocalDate today) {
        int allowed = config.freeAddonsPerQuarterFor(account.tierEnum());
        if (allowed <= 0) return 0;
        long used = usageRepository.countByAccountIdAndBenefitTypeAndPeriodKey(
                account.getId(), BENEFIT_FREE_ADDON, quarterKey(today));
        return Math.max(0, allowed - (int) used);
    }

    private String nextTierName(LoyaltyAccount account, LoyaltyProgramConfig config) {
        LoyaltyTier tier = account.tierEnum();
        if (tier == LoyaltyTier.SILVER) return LoyaltyTier.GOLD.name();
        if (tier == LoyaltyTier.GOLD) return LoyaltyTier.PLATINUM.name();
        return null;
    }

    public static String quarterKey(LocalDate date) {
        int quarter = (date.getMonthValue() - 1) / 3 + 1;
        return date.getYear() + "-Q" + quarter;
    }
}
