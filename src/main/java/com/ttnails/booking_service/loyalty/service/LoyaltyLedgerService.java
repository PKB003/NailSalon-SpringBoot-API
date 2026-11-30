package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.loyalty.dto.LoyaltyTransactionResponse;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.LoyaltyTransaction;
import com.ttnails.booking_service.loyalty.model.LoyaltyTransactionType;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import com.ttnails.booking_service.loyalty.repository.LoyaltyTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Ledger điểm append-only (S4-01). Mọi thay đổi số dư đi qua đây:
 *
 * <ul>
 *   <li>{@code referenceKey} unique là chốt idempotency (retry/scan 2 lần).</li>
 *   <li>Khóa row tài khoản bằng {@code SELECT ... FOR UPDATE} để cộng/trừ tuần tự.</li>
 *   <li>Điểm âm bị chặn ở 0 (không cho balance âm).</li>
 *   <li>Điểm dương có {@code remainingPoints} để job expiry FIFO trừ đúng.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class LoyaltyLedgerService {

    private final LoyaltyAccountRepository accountRepository;
    private final LoyaltyTransactionRepository transactionRepository;

    /**
     * Ghi một bút toán. Nếu {@code referenceKey} đã tồn tại trả lại bút toán cũ
     * (không cộng/trừ lần hai).
     */
    @Transactional
    public LoyaltyTransaction append(UUID accountId, LoyaltyTransactionType type, int points,
                                     String referenceKey, Long bookingId, UUID invoiceId,
                                     String description, LocalDateTime expiresAt, String actor) {
        var existing = transactionRepository.findByReferenceKey(referenceKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        LoyaltyAccount account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new IllegalStateException("Loyalty account not found: " + accountId));

        int requested = points;
        int applied = requested;
        if (applied < 0) {
            applied = -Math.min(account.getPointsBalance(), Math.abs(applied));
        }
        if (applied == 0 && requested < 0) {
            // Không còn điểm để trừ: vẫn ghi bút toán 0 để audit/idempotency.
            applied = 0;
        }

        int balanceAfter = account.getPointsBalance() + applied;
        account.setPointsBalance(balanceAfter);
        if (applied > 0) {
            account.setLifetimePoints(account.getLifetimePoints() + applied);
        }
        account.setUpdatedAt(LocalDateTime.now());
        accountRepository.save(account);

        int remaining = applied > 0 ? applied : 0;
        LocalDateTime expiry = applied > 0 && type == LoyaltyTransactionType.EARN ? expiresAt : null;
        LoyaltyTransaction transaction = transactionRepository.save(LoyaltyTransaction.builder()
                .accountId(accountId)
                .bookingId(bookingId)
                .invoiceId(invoiceId)
                .transactionType(type.name())
                .points(applied)
                .balanceAfter(balanceAfter)
                .remainingPoints(remaining)
                .expiresAt(expiry)
                .expired(false)
                .referenceKey(referenceKey)
                .description(description)
                .createdBy(actor)
                .createdAt(LocalDateTime.now())
                .build());

        if (applied < 0) {
            consumeFifo(accountId, -applied);
        }
        return transaction;
    }

    /** Trừ {@code remainingPoints} của các bút toán dương theo FIFO. */
    @Transactional
    public void consumeFifo(UUID accountId, int points) {
        int remaining = points;
        List<LoyaltyTransaction> earns = transactionRepository.findConsumableEarn(accountId);
        for (LoyaltyTransaction earn : earns) {
            if (remaining <= 0) break;
            int take = Math.min(earn.getRemainingPoints(), remaining);
            earn.setRemainingPoints(earn.getRemainingPoints() - take);
            remaining -= take;
            transactionRepository.save(earn);
        }
    }

    @Transactional(readOnly = true)
    public long ledgerBalance(UUID accountId) {
        return transactionRepository.sumPointsByAccountId(accountId);
    }

    /** Đã có bút toán với {@code referenceKey} chưa — chốt idempotency của scan/checkout. */
    @Transactional(readOnly = true)
    public boolean exists(String referenceKey) {
        return transactionRepository.existsByReferenceKey(referenceKey);
    }

    @Transactional(readOnly = true)
    public LoyaltyTransaction findByReference(String referenceKey) {
        return transactionRepository.findByReferenceKey(referenceKey)
                .orElseThrow(() -> new com.ttnails.booking_service.common.exception.NotFoundException(
                        "Loyalty transaction not found: " + referenceKey));
    }

    /**
     * Đánh dấu một bút toán EARN đã hết hạn và ghi bút toán EXPIRE tương ứng
     * (không đụng FIFO của các bút toán còn hạn khác). Idempotent theo
     * {@code EXPIRE:<txId>}.
     */
    @Transactional
    public void expire(LoyaltyTransaction earn, String actor) {
        if (earn.isExpired()) {
            return;
        }
        int points = Math.max(earn.getRemainingPoints(), 0);
        if (points > 0) {
            String reference = "EXPIRE:" + earn.getId();
            if (!transactionRepository.existsByReferenceKey(reference)) {
                LoyaltyAccount account = accountRepository.findByIdForUpdate(earn.getAccountId())
                        .orElseThrow(() -> new IllegalStateException(
                                "Loyalty account not found: " + earn.getAccountId()));
                int applied = -Math.min(account.getPointsBalance(), points);
                int balanceAfter = account.getPointsBalance() + applied;
                account.setPointsBalance(balanceAfter);
                account.setUpdatedAt(LocalDateTime.now());
                accountRepository.save(account);
                transactionRepository.save(LoyaltyTransaction.builder()
                        .accountId(earn.getAccountId())
                        .bookingId(earn.getBookingId())
                        .transactionType(LoyaltyTransactionType.EXPIRE.name())
                        .points(applied)
                        .balanceAfter(balanceAfter)
                        .remainingPoints(0)
                        .expired(false)
                        .referenceKey(reference)
                        .description("Punkte verfallen")
                        .createdBy(actor)
                        .createdAt(LocalDateTime.now())
                        .build());
            }
        }
        earn.setRemainingPoints(0);
        earn.setExpired(true);
        transactionRepository.save(earn);
    }

    @Transactional(readOnly = true)
    public PageResponse<LoyaltyTransactionResponse> history(UUID accountId, int page, int size) {
        var result = transactionRepository.findByAccountIdOrderByCreatedAtDesc(accountId,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageResponse.from(result.map(LoyaltyLedgerService::toResponse));
    }

    @Transactional(readOnly = true)
    public List<LoyaltyTransactionResponse> all(UUID accountId) {
        return transactionRepository.findByAccountIdOrderByCreatedAtAsc(accountId).stream()
                .map(LoyaltyLedgerService::toResponse)
                .toList();
    }

    public static LoyaltyTransactionResponse toResponse(LoyaltyTransaction transaction) {
        return LoyaltyTransactionResponse.builder()
                .id(transaction.getId().toString())
                .type(transaction.getTransactionType())
                .points(transaction.getPoints())
                .balanceAfter(transaction.getBalanceAfter())
                .bookingId(transaction.getBookingId())
                .invoiceId(transaction.getInvoiceId() != null
                        ? transaction.getInvoiceId().toString() : null)
                .description(transaction.getDescription())
                .expiresAt(transaction.getExpiresAt())
                .expired(transaction.isExpired())
                .createdAt(transaction.getCreatedAt())
                .build();
    }
}
