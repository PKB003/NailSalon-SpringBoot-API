package com.ttnails.booking_service.loyalty.service;

import com.ttnails.booking_service.loyalty.entity.LoyaltyTransaction;
import com.ttnails.booking_service.loyalty.repository.LoyaltyTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Job trừ điểm hết hạn theo FIFO (S4-01, expiry 12 tháng).
 *
 * <p>Mỗi bút toán EARN có {@code remainingPoints} và {@code expiresAt}. Khi hết hạn,
 * phần còn lại được ghi bút toán EXPIRE âm và đánh dấu {@code expired=true} — ledger
 * vẫn append-only và balance = tổng ledger.</p>
 */
@Service
@RequiredArgsConstructor
public class LoyaltyExpiryService {

    private final LoyaltyTransactionRepository transactionRepository;
    private final LoyaltyLedgerService ledgerService;

    /** Job hàng ngày 03:20. */
    @Scheduled(cron = "0 20 3 * * *")
    @Transactional
    public void expireScheduled() {
        expireDue("system");
    }

    /** Chạy tay cho admin/test; trả về số bút toán EARN bị đánh dấu hết hạn. */
    @Transactional
    public int expireDue(String actor) {
        List<LoyaltyTransaction> due = transactionRepository.findExpiredEarn(LocalDateTime.now());
        for (LoyaltyTransaction earn : due) {
            ledgerService.expire(earn, actor);
        }
        return due.size();
    }
}
