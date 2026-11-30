package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.loyalty.dto.ReferralResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.Referral;
import com.ttnails.booking_service.loyalty.model.LoyaltyTransactionType;
import com.ttnails.booking_service.loyalty.model.ReferralStatus;
import com.ttnails.booking_service.loyalty.repository.ReferralRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Referral (S4-08): mỗi khách có 1 mã đang chờ, chống self-referral, thưởng 2 phía
 * sau dịch vụ đầu tiên của người được giới thiệu. Idempotent theo {@code referralId}.
 */
@Service
@RequiredArgsConstructor
public class ReferralService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ReferralRepository referralRepository;
    private final LoyaltyAccountService accountService;
    private final LoyaltyLedgerService ledgerService;
    private final LoyaltyConfigService configService;

    /** Mã giới thiệu hiện có (hoặc tạo mới) của khách. */
    @Transactional
    public ReferralResponse myCode(UUID customerId) {
        Referral referral = referralRepository
                .findFirstByReferrerCustomerIdAndStatus(customerId, ReferralStatus.PENDING.name())
                .orElseGet(() -> createReferral(customerId));
        return toResponse(referral);
    }

    @Transactional
    public List<ReferralResponse> myReferrals(UUID customerId) {
        return referralRepository.findByReferrerCustomerIdOrderByCreatedAtDesc(customerId).stream()
                .map(ReferralService::toResponse)
                .toList();
    }

    /** Nhập mã của người khác; mỗi khách chỉ được giới thiệu 1 lần. */
    @Transactional
    public ReferralResponse redeem(UUID customerId, String code) {
        if (code == null || code.isBlank()) {
            throw new AppException(ErrorCode.REFERRAL_NOT_FOUND);
        }
        Referral referral = referralRepository.findByCode(normalize(code))
                .orElseThrow(() -> new AppException(ErrorCode.REFERRAL_NOT_FOUND));
        if (referral.getReferrerCustomerId().equals(customerId)) {
            throw new AppException(ErrorCode.REFERRAL_SELF);
        }
        if (referral.getReferredCustomerId() != null) {
            throw new AppException(ErrorCode.REFERRAL_CODE_ALREADY_BOUND);
        }
        if (referralRepository.existsByReferredCustomerId(customerId)) {
            throw new AppException(ErrorCode.REFERRAL_ALREADY_REDEEMED);
        }
        referral.setReferredCustomerId(customerId);
        referral.setStatus(ReferralStatus.COMPLETED.name());
        referral.setCompletedAt(LocalDateTime.now());
        return toResponse(referralRepository.save(referral));
    }

    /**
     * Thưởng cho cả 2 phía khi người được giới thiệu hoàn thành dịch vụ đầu tiên.
     * Gọi từ checkout; idempotent nhờ reference key.
     */
    @Transactional
    public boolean rewardIfEligible(UUID referredCustomerId, Long bookingId) {
        if (referredCustomerId == null) return false;
        List<Referral> completed = referralRepository
                .findCompletedForReferredForUpdate(referredCustomerId);
        if (completed.isEmpty()) return false;
        Referral referral = completed.get(0);
        if (ReferralStatus.REWARDED.name().equals(referral.getStatus())) {
            return false;
        }
        int points = referral.getRewardPoints() > 0
                ? referral.getRewardPoints() : configService.current().getReferralBonusPoints();
        LoyaltyAccount referrer = accountService.getOrCreate(referral.getReferrerCustomerId());
        LoyaltyAccount referred = accountService.getOrCreate(referredCustomerId);
        ledgerService.append(referrer.getId(), LoyaltyTransactionType.REFERRAL, points,
                "REFERRAL:" + referral.getId() + ":REFERRER", bookingId, null,
                "Empfehlungsbonus", null, "system");
        ledgerService.append(referred.getId(), LoyaltyTransactionType.REFERRAL, points,
                "REFERRAL:" + referral.getId() + ":REFERRED", bookingId, null,
                "Empfehlungsbonus", null, "system");
        referral.setStatus(ReferralStatus.REWARDED.name());
        referral.setRewardedAt(LocalDateTime.now());
        referralRepository.save(referral);
        return true;
    }

    @Transactional(readOnly = true)
    public PageResponse<ReferralResponse> list(int page, int size) {
        var result = referralRepository.findAll(PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(result.map(ReferralService::toResponse));
    }

    @Transactional(readOnly = true)
    public ReferralResponse get(UUID id) {
        return referralRepository.findById(id).map(ReferralService::toResponse)
                .orElseThrow(() -> new NotFoundException("Referral not found: " + id));
    }

    private Referral createReferral(UUID customerId) {
        int bonus = configService.current().getReferralBonusPoints();
        return referralRepository.save(Referral.builder()
                .code(generateCode())
                .referrerCustomerId(customerId)
                .status(ReferralStatus.PENDING.name())
                .rewardPoints(bonus)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private String generateCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder builder = new StringBuilder("REF-");
            for (int i = 0; i < 6; i++) {
                builder.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            String candidate = builder.toString();
            if (referralRepository.findByCode(candidate).isEmpty()) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not allocate a unique referral code");
    }

    private static String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    public static ReferralResponse toResponse(Referral referral) {
        return ReferralResponse.builder()
                .id(referral.getId().toString())
                .code(referral.getCode())
                .referrerCustomerId(referral.getReferrerCustomerId().toString())
                .referredCustomerId(referral.getReferredCustomerId() != null
                        ? referral.getReferredCustomerId().toString() : null)
                .status(referral.getStatus())
                .rewardPoints(referral.getRewardPoints())
                .createdAt(referral.getCreatedAt())
                .completedAt(referral.getCompletedAt())
                .rewardedAt(referral.getRewardedAt())
                .build();
    }
}
