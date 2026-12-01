package com.ttnails.booking_service.notification.dto;

import com.ttnails.booking_service.notification.entity.NotificationOutbox;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** Response admin cho outbox (S5-01). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationOutboxResponse {

    private String id;
    private Long branchId;
    private String channel;
    private String templateCode;
    private String locale;
    private String recipient;
    private String recipientName;
    private String subject;
    private String body;
    private String eventType;
    private String referenceKey;
    private String status;
    private int attempts;
    private int maxAttempts;
    private LocalDateTime nextAttemptAt;
    private String lastError;
    private LocalDateTime scheduledAt;
    private LocalDateTime sentAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static NotificationOutboxResponse from(NotificationOutbox outbox) {
        return NotificationOutboxResponse.builder()
                .id(outbox.getId() != null ? outbox.getId().toString() : null)
                .branchId(outbox.getBranchId())
                .channel(outbox.getChannel())
                .templateCode(outbox.getTemplateCode())
                .locale(outbox.getLocale())
                .recipient(outbox.getRecipient())
                .recipientName(outbox.getRecipientName())
                .subject(outbox.getSubject())
                .body(outbox.getBody())
                .eventType(outbox.getEventType())
                .referenceKey(outbox.getReferenceKey())
                .status(outbox.getStatus())
                .attempts(outbox.getAttempts())
                .maxAttempts(outbox.getMaxAttempts())
                .nextAttemptAt(outbox.getNextAttemptAt())
                .lastError(outbox.getLastError())
                .scheduledAt(outbox.getScheduledAt())
                .sentAt(outbox.getSentAt())
                .createdAt(outbox.getCreatedAt())
                .updatedAt(outbox.getUpdatedAt())
                .build();
    }
}
