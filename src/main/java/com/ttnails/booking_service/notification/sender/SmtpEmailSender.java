package com.ttnails.booking_service.notification.sender;

import com.ttnails.booking_service.notification.config.NotificationProperties;
import com.ttnails.booking_service.notification.model.NotificationChannel;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Properties;

/**
 * Adapter email thật qua SMTP (S5-02). Chỉ được tạo khi
 * {@code app.notification.email-provider=SMTP}; mặc định vẫn là
 * {@link LoggingEmailSender}.
 *
 * <p>Toàn bộ thông số lấy từ env ({@code NOTIFICATION_SMTP_*}). Lỗi SMTP được ném ra
 * để outbox retry/backoff; không ảnh hưởng transaction nghiệp vụ.</p>
 */
@Component
@ConditionalOnProperty(name = "app.notification.email-provider", havingValue = "SMTP")
public class SmtpEmailSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final NotificationProperties properties;

    public SmtpEmailSender(NotificationProperties properties) {
        this.properties = properties;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public void send(NotificationMessage message) {
        try {
            Session session = createSession();
            MimeMessage mime = new MimeMessage(session);
            mime.setFrom(new InternetAddress(properties.getFromEmail()));
            mime.setRecipients(Message.RecipientType.TO, InternetAddress.parse(message.recipient()));
            mime.setSubject(message.subject() != null ? message.subject() : "", "UTF-8");
            mime.setText(message.body() != null ? message.body() : "", "UTF-8");
            Transport.send(mime);
            log.debug("[SMTP] sent template={} ref={}", message.templateCode(), message.referenceKey());
        } catch (MessagingException ex) {
            throw new IllegalStateException("SMTP send failed: " + ex.getMessage(), ex);
        }
    }

    private Session createSession() {
        Properties mail = new Properties();
        mail.put("mail.smtp.host", require(properties.getSmtpHost(), "NOTIFICATION_SMTP_HOST"));
        mail.put("mail.smtp.port", String.valueOf(properties.getSmtpPort()));
        mail.put("mail.smtp.auth", String.valueOf(properties.isSmtpAuth()));
        mail.put("mail.smtp.starttls.enable", String.valueOf(properties.isSmtpStarttls()));
        mail.put("mail.smtp.ssl.enable", String.valueOf(properties.isSmtpSsl()));
        mail.put("mail.smtp.connectiontimeout", String.valueOf(properties.getSmtpTimeoutMs()));
        mail.put("mail.smtp.timeout", String.valueOf(properties.getSmtpTimeoutMs()));
        mail.put("mail.smtp.writetimeout", String.valueOf(properties.getSmtpTimeoutMs()));
        if (properties.isSmtpAuth()) {
            String username = require(properties.getSmtpUsername(), "NOTIFICATION_SMTP_USERNAME");
            String password = properties.getSmtpPassword() != null ? properties.getSmtpPassword() : "";
            return Session.getInstance(mail, new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(username, password);
                }
            });
        }
        return Session.getInstance(mail);
    }

    private static String require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required when NOTIFICATION_EMAIL_PROVIDER=SMTP");
        }
        return value;
    }
}
