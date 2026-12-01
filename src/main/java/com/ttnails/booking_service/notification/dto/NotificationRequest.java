package com.ttnails.booking_service.notification.dto;

import com.ttnails.booking_service.notification.model.NotificationChannel;

import java.time.LocalDateTime;
import java.util.Map;

/** Yêu cầu enqueue nội bộ (không expose ra API). */
public record NotificationRequest(
        Long branchId,
        NotificationChannel channel,
        String eventType,
        String referenceKey,
        String templateCode,
        String locale,
        String recipient,
        String recipientName,
        Map<String, String> variables,
        LocalDateTime scheduledAt) {

    public static NotificationRequest of(Long branchId, NotificationChannel channel, String eventType,
                                         String referenceKey, String templateCode, String locale,
                                         String recipient, String recipientName,
                                         Map<String, String> variables) {
        return new NotificationRequest(branchId, channel, eventType, referenceKey, templateCode,
                locale, recipient, recipientName, variables, null);
    }
}
