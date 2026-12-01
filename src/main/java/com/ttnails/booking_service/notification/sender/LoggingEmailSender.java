package com.ttnails.booking_service.notification.sender;

import com.ttnails.booking_service.notification.model.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Adapter email mặc định (dev/MVP): ghi log, không gửi ra ngoài. Bật email thật
 * bằng {@code NOTIFICATION_EMAIL_PROVIDER=SMTP} (bean {@link SmtpEmailSender}).
 */
@Component
@ConditionalOnProperty(name = "app.notification.email-provider", havingValue = "LOG",
        matchIfMissing = true)
public class LoggingEmailSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public void send(NotificationMessage message) {
        log.info("[EMAIL] to={} template={} ref={}", mask(message.recipient()),
                message.templateCode(), message.referenceKey());
        log.debug("[EMAIL] subject={} body={}", message.subject(), message.body());
    }

    private String mask(String value) {
        if (value == null || value.isBlank()) return "***";
        int at = value.indexOf('@');
        if (at <= 1) return "***";
        return value.charAt(0) + "***" + value.substring(at);
    }
}
