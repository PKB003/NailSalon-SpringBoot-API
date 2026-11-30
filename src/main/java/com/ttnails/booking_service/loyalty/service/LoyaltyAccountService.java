package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.loyalty.dto.LoyaltyAccountResponse;
import com.ttnails.booking_service.loyalty.dto.PointLiabilityResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.LoyaltyProgramConfig;
import com.ttnails.booking_service.loyalty.model.LoyaltyTier;
import com.ttnails.booking_service.loyalty.model.LoyaltyTransactionType;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Ví điểm của khách (S4-01). Tạo tài khoản lần đầu và tặng welcome bonus 20 điểm
 * (D7/D12). Số dư luôn được kiểm tra chéo với ledger.
 */
@Service
@RequiredArgsConstructor
public class LoyaltyAccountService {

    private final LoyaltyAccountRepository accountRepository;
    private final LoyaltyLedgerService ledgerService;
    private final LoyaltyConfigService configService;
    private final LoyaltyTierService tierService;
    private final BenefitService benefitService;

    @Transactional
    public LoyaltyAccount getOrCreate(UUID customerId) {
        LoyaltyAccount existing = accountRepository.findByCustomerId(customerId).orElse(null);
        if (existing != null) {
            return existing;
        }
        LoyaltyProgramConfig config = configService.current();
        LocalDateTime now = LocalDateTime.now();
        LoyaltyAccount account = accountRepository.saveAndFlush(LoyaltyAccount.builder()
                .customerId(customerId)
                .pointsBalance(0)
                .lifetimePoints(0)
                .tier(LoyaltyTier.SILVER.name())
                .tierSince(now)
                .rollingSpend(BigDecimal.ZERO)
                .createdAt(now)
                .updatedAt(now)
                .build());
        if (config.getWelcomeBonusPoints() > 0) {
            ledgerService.append(account.getId(), LoyaltyTransactionType.WELCOME,
                    config.getWelcomeBonusPoints(), "WELCOME:" + customerId,
                    null, null, "Willkommensbonus", null, "system");
        }
        return accountRepository.findById(account.getId()).orElse(account);
    }

    @Transactional(readOnly = true)
    public LoyaltyAccount require(UUID customerId) {
        return accountRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new com.ttnails.booking_service.common.exception.AppException(
                        com.ttnails.booking_service.common.exception.ErrorCode.LOYALTY_ACCOUNT_NOT_FOUND));
    }

    @Transactional
    public LoyaltyAccountResponse account(UUID customerId) {
        return toResponse(getOrCreate(customerId));
    }

    @Transactional
    public LoyaltyAccountResponse accountByAccountId(UUID accountId) {
        LoyaltyAccount account = accountRepository.findById(accountId)
                .orElseThrow(() -> new com.ttnails.booking_service.common.exception.AppException(
                        com.ttnails.booking_service.common.exception.ErrorCode.LOYALTY_ACCOUNT_NOT_FOUND));
        return toResponse(account);
    }

    @Transactional(readOnly = true)
    public PageResponse<LoyaltyAccountResponse> list(int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "pointsBalance"));
        Page<LoyaltyAccount> result = accountRepository.findAll(pageable);
        return PageResponse.from(result.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public PointLiabilityResponse liability() {
        LoyaltyProgramConfig config = configService.current();
        long total = accountRepository.sumPointsBalance();
        long accounts = accountRepository.count();
        var top = accountRepository.findAll(PageRequest.of(0, 10,
                        Sort.by(Sort.Direction.DESC, "pointsBalance")))
                .map(this::toResponse).getContent();
        return PointLiabilityResponse.builder()
                .totalPoints(total)
                .pointValue(config.getPointValue())
                .liabilityEur(config.getPointValue().multiply(BigDecimal.valueOf(total)))
                .accounts(accounts)
                .topAccounts(top)
                .build();
    }

    /** Kiểm tra chéo balance = tổng ledger (dùng cho admin/audit). */
    @Transactional(readOnly = true)
    public boolean isConsistent(UUID accountId) {
        LoyaltyAccount account = accountRepository.findById(accountId).orElseThrow();
        return account.getPointsBalance() == ledgerService.ledgerBalance(accountId);
    }

    public LoyaltyAccountResponse toResponse(LoyaltyAccount account) {
        LoyaltyProgramConfig config = configService.current();
        var benefits = benefitService.entitlements(account);
        return LoyaltyAccountResponse.builder()
                .accountId(account.getId().toString())
                .customerId(account.getCustomerId().toString())
                .balance(account.getPointsBalance())
                .lifetimePoints(account.getLifetimePoints())
                .tier(account.getTier())
                .tierSince(account.getTierSince())
                .softLandingUntil(account.getSoftLandingUntil())
                .rollingSpend12m(account.getRollingSpend())
                .nextTier(benefits.getNextTier())
                .spendToNextTier(benefits.getSpendToNextTier())
                .earnRate(config.getEarnRate())
                .pointValue(config.getPointValue())
                .pointMultiplier(config.multiplierFor(account.tierEnum()))
                .maxRedeemPercent(config.maxRedeemPercentFor(account.tierEnum()))
                .minRedeemPoints(config.getMinRedeemPoints())
                .expiryMonths(config.getExpiryMonths())
                .benefits(benefits)
                .build();
    }
}
