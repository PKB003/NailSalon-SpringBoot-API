package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.loyalty.dto.QrScanResponse;
import com.ttnails.booking_service.loyalty.dto.QrTokenResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.QrToken;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import com.ttnails.booking_service.loyalty.repository.QrTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * QR tích điểm (S4-02).
 *
 * <p>Token plain chỉ trả về đúng 1 lần; DB lưu SHA-256. TTL 5 phút, dùng 1 lần.
 * Scan lặp lại cùng booking là idempotent (trả {@code alreadyApplied=true}) vì
 * ledger chốt theo {@code reference_key = BOOKING:<id>:EARN}.</p>
 */
@Service
@RequiredArgsConstructor
public class LoyaltyQrService {

    private static final int TTL_MINUTES = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final QrTokenRepository qrTokenRepository;
    private final LoyaltyAccountRepository accountRepository;
    private final LoyaltyAccountService accountService;
    private final LoyaltyCheckoutService checkoutService;
    private final BookingRepository bookingRepository;

    /** Cấp QR mới cho khách đang đăng nhập (token cũ vẫn dùng được tới khi hết hạn). */
    @Transactional
    public QrTokenResponse issue(UUID customerId) {
        LoyaltyAccount account = accountService.getOrCreate(customerId);
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String plain = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        LocalDateTime now = LocalDateTime.now();
        QrToken token = qrTokenRepository.save(QrToken.builder()
                .accountId(account.getId())
                .tokenHash(sha256(plain))
                .expiresAt(now.plusMinutes(TTL_MINUTES))
                .createdAt(now)
                .build());
        return QrTokenResponse.builder()
                .token(plain)
                .customerId(customerId.toString())
                .expiresAt(token.getExpiresAt())
                .build();
    }

    /**
     * Lễ tân scan QR gắn với booking vừa hoàn thành. Scan 2 lần cùng bill chỉ cộng 1 lần.
     */
    @Transactional
    public QrScanResponse scan(String plainToken, Long bookingId, String actor) {
        if (plainToken == null || plainToken.isBlank()) {
            throw new AppException(ErrorCode.LOYALTY_QR_INVALID);
        }
        String hash = sha256(plainToken.trim());
        QrToken token = qrTokenRepository.findByTokenHashForUpdate(hash)
                .orElseThrow(() -> new AppException(ErrorCode.LOYALTY_QR_INVALID));
        LoyaltyAccount account = accountRepository.findById(token.getAccountId())
                .orElseThrow(() -> new AppException(ErrorCode.LOYALTY_QR_INVALID));
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new NotFoundException("Booking not found: " + bookingId));
        UUID bookingCustomer = booking.getUser() != null ? booking.getUser().getId() : null;
        if (bookingCustomer == null) {
            throw new AppException(ErrorCode.LOYALTY_CUSTOMER_REQUIRED);
        }
        if (!bookingCustomer.equals(account.getCustomerId())) {
            throw new AppException(ErrorCode.LOYALTY_BOOKING_CUSTOMER_MISMATCH);
        }

        if (token.getUsedAt() != null) {
            if (!bookingId.equals(token.getUsedBookingId())) {
                throw new AppException(ErrorCode.LOYALTY_QR_ALREADY_USED);
            }
            LoyaltyCheckoutService.EarnResult existing =
                    checkoutService.earnForBooking(booking, actor);
            return QrScanResponse.builder()
                    .bookingId(bookingId)
                    .customerId(account.getCustomerId().toString())
                    .pointsEarned(existing.pointsEarned())
                    .balance(existing.balance())
                    .tier(existing.tier())
                    .alreadyApplied(true)
                    .appliedAt(existing.appliedAt())
                    .build();
        }
        if (!token.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new AppException(ErrorCode.LOYALTY_QR_EXPIRED);
        }

        LoyaltyCheckoutService.EarnResult earned = checkoutService.earnForBooking(booking, actor);
        token.setUsedAt(LocalDateTime.now());
        token.setUsedBookingId(bookingId);
        qrTokenRepository.save(token);
        return QrScanResponse.builder()
                .bookingId(bookingId)
                .customerId(account.getCustomerId().toString())
                .pointsEarned(earned.pointsEarned())
                .balance(earned.balance())
                .tier(earned.tier())
                .alreadyApplied(earned.alreadyApplied())
                .appliedAt(earned.appliedAt())
                .build();
    }

    public static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
