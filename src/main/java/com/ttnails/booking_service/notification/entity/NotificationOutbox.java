package com.ttnails.booking_service.notification.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Outbox thông báo (S5-01). Ghi cùng transaction với nghiệp vụ để không mất notification
 * khi service down; worker gửi async + retry exponential backoff.
 *
 * <p>{@code referenceKey} unique là chốt idempotency theo (kênh, sự kiện, đối tượng).</p>
 */
@Entity
@Table(name = "notification_outbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "branch_id")
    private Long branchId;

    /** EMAIL | SMS. */
    @Column(nullable = false, length = 16)
    private String channel;

    @Column(name = "template_code", nullable = false, length = 64)
    private String templateCode;

    @Column(nullable = false, length = 8)
    private String locale;

    @Column(nullable = false, length = 255)
    private String recipient;

    @Column(name = "recipient_name", length = 255)
    private String recipientName;

    @Column(length = 255)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "reference_key", nullable = false, unique = true, length = 128)
    private String referenceKey;

    /** PENDING | RETRY | SENT | DEAD. */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "scheduled_at", nullable = false)
    private LocalDateTime scheduledAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
