package com.ttnails.booking_service.notification.service;

import com.ttnails.booking_service.notification.config.NotificationProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Worker chạy nền: gửi outbox + quét reminder (S5-01/02). Tắt trong test bằng
 * {@code app.notification.worker-enabled=false} / {@code reminder-enabled=false}.
 */
@Component
@RequiredArgsConstructor
public class NotificationWorker {

    private static final Logger log = LoggerFactory.getLogger(NotificationWorker.class);

    private final NotificationOutboxService outboxService;
    private final NotificationReminderService reminderService;
    private final NotificationProperties properties;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${app.notification.worker-delay-ms:30000}")
    public void dispatchOutbox() {
        if (!properties.isWorkerEnabled()) {
            return;
        }
        try {
            int sent = outboxService.processDue();
            if (sent > 0) {
                log.info("[OUTBOX] sent {} notification(s)", sent);
            }
        } catch (Exception ex) {
            log.warn("[OUTBOX] worker failed: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${app.notification.reminder-delay-ms:300000}")
    public void enqueueReminders() {
        if (!properties.isReminderEnabled()) {
            return;
        }
        try {
            int created = reminderService.enqueueDueReminders(LocalDateTime.now(clock));
            if (created > 0) {
                log.info("[REMINDER] queued {} reminder(s)", created);
            }
        } catch (Exception ex) {
            log.warn("[REMINDER] job failed: {}", ex.getMessage());
        }
    }
}
