package com.ttnails.booking_service.notification.sender;

import com.ttnails.booking_service.notification.model.NotificationChannel;

/**
 * Adapter gửi thật (S5-02). MVP dùng implementation logging; thay bằng SMTP/Twilio/Zalo
 * chỉ cần thêm bean mới cùng {@link NotificationChannel}.
 */
public interface NotificationSender {

    NotificationChannel channel();

    void send(NotificationMessage message) throws Exception;
}
