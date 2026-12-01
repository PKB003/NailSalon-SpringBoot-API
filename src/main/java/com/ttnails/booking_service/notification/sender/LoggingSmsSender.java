package com.ttnails.booking_service.notification.sender;

import com.ttnails.booking_service.notification.model.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Adapter SMS MVP (Twilio/Zalo thay sau). Không log nội dung đầy đủ ở INFO. */
@Component
public class LoggingSmsSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public void send(NotificationMessage message) {
        log.info("[SMS] to={} template={} ref={}", mask(message.recipient()),
                message.templateCode(), message.referenceKey());
        log.debug("[SMS] body={}", message.body());
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 4) return "***";
        return "***" + phone.substring(phone.length() - 4);
    }
}
