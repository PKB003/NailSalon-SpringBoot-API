package com.ttnails.booking_service.notification.sender;

import com.ttnails.booking_service.notification.model.NotificationChannel;

/** Nội dung đã render, sẵn sàng gửi qua {@link NotificationSender}. */
public record NotificationMessage(
        NotificationChannel channel,
        String recipient,
        String subject,
        String body,
        String templateCode,
        String eventType,
        String referenceKey) {
}
