package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.LoyaltyProgramConfig;
import com.ttnails.booking_service.loyalty.entity.TierHistory;
import com.ttnails.booking_service.loyalty.model.LoyaltyTier;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import com.ttnails.booking_service.loyalty.repository.TierHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Tier engine (S4-04): rolling 12 tháng trên doanh thu dịch vụ, soft-landing 1 tháng.
 *
 * <p>Lên hạng có hiệu lực ngay; xuống hạng chỉ sau khi hết cửa sổ soft-landing.
 * Mọi thay đổi ghi {@code tier_history}.</p>
 */
@Service
@RequiredArgsConstructor
public class LoyaltyTierService {

    private final LoyaltyAccountRepository accountRepository;
    private final InvoiceRepository invoiceRepository;
    private final TierHistoryRepository tierHistoryRepository;
    private final LoyaltyConfigService configService;

    @Transactional(readOnly = true)
    public BigDecimal rollingSpend(LoyaltyAccount account) {
        return invoiceRepository.sumServiceSpend(account.getCustomerId(),
                LocalDateTime.now().minusMonths(12));
    }

    /** Xét lại hạng của 1 tài khoản; trả về hạng sau khi xét. */
    @Transactional
    public LoyaltyTier refresh(LoyaltyAccount account, String reason) {
        LoyaltyProgramConfig config = configService.current();
        BigDecimal spend = rollingSpend(account);
        account.setRollingSpend(spend);
        LoyaltyTier current = account.tierEnum();
        LoyaltyTier target = config.tierFor(spend);
        LocalDateTime now = LocalDateTime.now();

        if (target.rank() > current.rank()) {
            applyTier(account, current, target, now, "UPGRADE: " + reason);
            account.setSoftLandingUntil(null);
        } else if (target.rank() < current.rank()) {
            if (account.getSoftLandingUntil() == null) {
                account.setSoftLandingUntil(now.plusMonths(Math.max(config.getSoftLandingMonths(), 1)));
                record(account, current, current, now, "SOFT_LANDING: " + reason);
            } else if (!now.isBefore(account.getSoftLandingUntil())) {
                applyTier(account, current, target, now, "DOWNGRADE: " + reason);
                account.setSoftLandingUntil(null);
            }
        } else if (account.getSoftLandingUntil() != null
                && !now.isBefore(account.getSoftLandingUntil())) {
            account.setSoftLandingUntil(null);
        }

        account.setUpdatedAt(now);
        accountRepository.save(account);
        return account.tierEnum();
    }

    /** Job xét lại hạng hàng tháng (ngày 1 lúc 03:05). */
    @Scheduled(cron = "0 5 3 1 * *")
    @Transactional
    public void refreshAllScheduled() {
        refreshAll("MONTHLY_JOB");
    }

    @Transactional
    public int refreshAll(String reason) {
        List<LoyaltyAccount> accounts = accountRepository.findAll();
        for (LoyaltyAccount account : accounts) {
            refresh(account, reason);
        }
        return accounts.size();
    }

    public LoyaltyTier nextTier(LoyaltyAccount account, LoyaltyProgramConfig config) {
        BigDecimal spend = account.getRollingSpend() != null ? account.getRollingSpend() : BigDecimal.ZERO;
        LoyaltyTier tier = account.tierEnum();
        if (tier == LoyaltyTier.SILVER && spend.compareTo(config.getGoldMinSpend()) < 0) {
            return LoyaltyTier.GOLD;
        }
        if (tier.isAtLeast(LoyaltyTier.SILVER) && tier != LoyaltyTier.PLATINUM) {
            return tier == LoyaltyTier.GOLD ? LoyaltyTier.PLATINUM : LoyaltyTier.GOLD;
        }
        return null;
    }

    public BigDecimal spendToNextTier(LoyaltyAccount account, LoyaltyProgramConfig config) {
        BigDecimal spend = account.getRollingSpend() != null ? account.getRollingSpend() : BigDecimal.ZERO;
        return switch (account.tierEnum()) {
            case SILVER -> config.getGoldMinSpend().subtract(spend).max(BigDecimal.ZERO);
            case GOLD -> config.getPlatinumMinSpend().subtract(spend).max(BigDecimal.ZERO);
            case PLATINUM -> BigDecimal.ZERO;
        };
    }

    private void applyTier(LoyaltyAccount account, LoyaltyTier from, LoyaltyTier to,
                           LocalDateTime now, String reason) {
        account.setTier(to.name());
        account.setTierSince(now);
        record(account, from, to, now, reason);
    }

    private void record(LoyaltyAccount account, LoyaltyTier from, LoyaltyTier to,
                        LocalDateTime now, String reason) {
        tierHistoryRepository.save(TierHistory.builder()
                .accountId(account.getId())
                .fromTier(from.name())
                .toTier(to.name())
                .reason(trim(reason, 64))
                .effectiveFrom(now)
                .createdAt(now)
                .build());
    }

    private static String trim(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
