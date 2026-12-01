package com.ttnails.booking_service.notification.service;

import com.ttnails.booking_service.notification.config.NotificationProperties;
import com.ttnails.booking_service.notification.dto.NotificationOutboxResponse;
import com.ttnails.booking_service.notification.dto.NotificationRequest;
import com.ttnails.booking_service.notification.entity.NotificationOutbox;
import com.ttnails.booking_service.notification.model.NotificationChannel;
import com.ttnails.booking_service.notification.model.NotificationStatus;
import com.ttnails.booking_service.notification.repository.NotificationOutboxRepository;
import com.ttnails.booking_service.notification.sender.NotificationMessage;
import com.ttnails.booking_service.notification.sender.NotificationSender;
import com.ttnails.booking_service.common.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Outbox + worker core (S5-01).
 *
 * <p>Enqueue ghi cùng transaction nghiệp vụ; worker gửi async, retry exponential backoff
 * (1, 2, 4, 8, 16 phút; cap 60) và chuyển {@code DEAD} sau {@code maxAttempts}.</p>
 */
@Service
@RequiredArgsConstructor
public class NotificationOutboxService {

    private static final Logger log = LoggerFactory.getLogger(NotificationOutboxService.class);

    private final NotificationOutboxRepository outboxRepository;
    private final NotificationTemplateService templateService;
    private final NotificationDispatchService dispatchService;
    private final NotificationProperties properties;
    private final Clock clock;

    public boolean exists(String referenceKey) {
        return outboxRepository.existsByReferenceKey(referenceKey);
    }

    /**
     * Không đánh dấu {@code @Transactional} để lỗi render/template không đánh dấu
     * rollback-only transaction nghiệp vụ đang gọi (booking/invoice). Khi chạy trong
     * transaction nghiệp vụ, {@code save} vẫn tham gia transaction đó (cùng commit);
     * khi gọi độc lập, repository tự mở transaction riêng.
     */
    public NotificationOutbox enqueue(NotificationRequest request) {
        if (request.referenceKey() != null && !request.referenceKey().isBlank()) {
            NotificationOutbox existing = outboxRepository.findByReferenceKey(request.referenceKey())
                    .orElse(null);
            if (existing != null) {
                return existing;
            }
        }
        LocalDateTime now = LocalDateTime.now(clock);
        NotificationTemplateService.RenderedTemplate rendered = templateService.render(
                request.templateCode(), request.locale(), request.channel().name(), request.variables());
        LocalDateTime scheduledAt = request.scheduledAt() != null ? request.scheduledAt() : now;
        NotificationOutbox outbox = NotificationOutbox.builder()
                .branchId(request.branchId())
                .channel(request.channel().name())
                .templateCode(request.templateCode())
                .locale(rendered.locale())
                .recipient(request.recipient())
                .recipientName(request.recipientName())
                .subject(rendered.subject())
                .body(rendered.body())
                .eventType(request.eventType())
                .referenceKey(request.referenceKey())
                .status(NotificationStatus.PENDING.name())
                .attempts(0)
                .maxAttempts(properties.getMaxAttempts())
                .nextAttemptAt(scheduledAt)
                .scheduledAt(scheduledAt)
                .createdAt(now)
                .updatedAt(now)
                .build();
        return outboxRepository.save(outbox);
    }

    /** Worker gọi định kỳ; trả số message gửi thành công trong batch. */
    @Transactional
    public int processDue() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<NotificationOutbox> due = outboxRepository.findDueForUpdate(
                List.of(NotificationStatus.PENDING.name(), NotificationStatus.RETRY.name()),
                now, PageRequest.of(0, Math.max(1, properties.getBatchSize())));
        int sent = 0;
        for (NotificationOutbox outbox : due) {
            NotificationSender sender = dispatchService.senderFor(
                    NotificationChannel.valueOf(outbox.getChannel()));
            if (attempt(outbox, sender, now)) {
                sent++;
            }
        }
        return sent;
    }

    /**
     * Gửi 1 message và cập nhật trạng thái. Public để test inject sender lỗi mà không cần
     * thay bean toàn cục.
     */
    @Transactional
    public boolean attempt(NotificationOutbox outbox, NotificationSender sender, LocalDateTime now) {
        try {
            sender.send(new NotificationMessage(
                    NotificationChannel.valueOf(outbox.getChannel()),
                    outbox.getRecipient(),
                    outbox.getSubject(),
                    outbox.getBody(),
                    outbox.getTemplateCode(),
                    outbox.getEventType(),
                    outbox.getReferenceKey()));
            outbox.setStatus(NotificationStatus.SENT.name());
            outbox.setSentAt(now);
            outbox.setLastError(null);
            outbox.setUpdatedAt(now);
            outboxRepository.save(outbox);
            return true;
        } catch (Exception ex) {
            int attempts = outbox.getAttempts() + 1;
            outbox.setAttempts(attempts);
            outbox.setLastError(trim(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName()));
            outbox.setUpdatedAt(now);
            if (attempts >= outbox.getMaxAttempts()) {
                outbox.setStatus(NotificationStatus.DEAD.name());
                log.warn("[OUTBOX] dead after {} attempts ref={}", attempts, outbox.getReferenceKey());
            } else {
                outbox.setStatus(NotificationStatus.RETRY.name());
                outbox.setNextAttemptAt(now.plusMinutes(backoffMinutes(attempts)));
            }
            outboxRepository.save(outbox);
            return false;
        }
    }

    @Transactional
    public NotificationOutboxResponse resend(UUID id) {
        NotificationOutbox outbox = outboxRepository.findById(id)
                .orElseThrow(() -> new com.ttnails.booking_service.common.exception.NotFoundException(
                        "Notification not found: " + id));
        LocalDateTime now = LocalDateTime.now(clock);
        outbox.setStatus(NotificationStatus.PENDING.name());
        outbox.setAttempts(0);
        outbox.setNextAttemptAt(now);
        outbox.setLastError(null);
        outbox.setSentAt(null);
        outbox.setUpdatedAt(now);
        return NotificationOutboxResponse.from(outboxRepository.save(outbox));
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationOutboxResponse> list(String status, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(size, 1), 100));
        Page<NotificationOutbox> result = (status == null || status.isBlank())
                ? outboxRepository.findAllByOrderByCreatedAtDesc(pageable)
                : outboxRepository.findByStatusOrderByCreatedAtDesc(status.toUpperCase(), pageable);
        return PageResponse.from(result.map(NotificationOutboxResponse::from));
    }

    @Transactional(readOnly = true)
    public NotificationOutboxResponse get(UUID id) {
        return outboxRepository.findById(id)
                .map(NotificationOutboxResponse::from)
                .orElseThrow(() -> new com.ttnails.booking_service.common.exception.NotFoundException(
                        "Notification not found: " + id));
    }

    private long backoffMinutes(int attempts) {
        long base = Math.max(1, properties.getInitialBackoffMinutes());
        long multiplier = 1L << Math.min(attempts - 1, 10);
        return Math.min(base * multiplier, Math.max(base, properties.getMaxBackoffMinutes()));
    }

    private static String trim(String value) {
        if (value == null) return null;
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }
}
