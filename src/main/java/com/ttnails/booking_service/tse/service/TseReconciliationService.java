package com.ttnails.booking_service.tse.service;

import com.ttnails.booking_service.tse.client.TseTransactionStatus;
import com.ttnails.booking_service.tse.config.TseProperties;
import com.ttnails.booking_service.tse.entity.TseTransaction;
import com.ttnails.booking_service.tse.repository.TseTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Job đối soát TSE cuối ngày (S3-T10d): retry {@code PENDING} với cùng {@code txId}.
 * Chỉ chạy khi {@code fiskaly.enabled=true} nên môi trường chưa có key không bị ảnh hưởng.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TseReconciliationService {

    private final TseTransactionRepository repository;
    private final TseSigningService signingService;
    private final TseProperties properties;

    @Scheduled(fixedDelayString = "${fiskaly.reconciliation-interval-ms:600000}",
            initialDelayString = "${fiskaly.reconciliation-initial-delay-ms:60000}")
    public void reconcile() {
        if (!properties.isEnabled()) {
            return;
        }
        List<TseTransaction> candidates = repository.findRetryable(
                List.of(TseTransactionStatus.PENDING.name()),
                LocalDateTime.now(),
                PageRequest.of(0, 100));
        if (candidates.isEmpty()) {
            return;
        }
        int success = 0;
        for (TseTransaction transaction : candidates) {
            try {
                var response = signingService.retry(transaction.getTxId());
                if (TseTransactionStatus.SIGNED.name().equals(response.getStatus())) {
                    success++;
                }
            } catch (RuntimeException ex) {
                log.warn("TSE reconciliation failed txId={}: {}", transaction.getTxId(), ex.getMessage());
            }
        }
        log.info("TSE reconciliation: {} candidates, {} signed", candidates.size(), success);
    }
}
