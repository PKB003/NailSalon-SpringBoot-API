package com.ttnails.booking_service.notification.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Cấu hình notification (S5-01/02).
 *
 * <pre>
 * app:
 *   notification:
 *     worker-enabled: true
 *     worker-delay-ms: 30000
 *     reminder-enabled: true
 *     reminder-delay-ms: 300000
 *     batch-size: 20
 *     max-attempts: 5
 *     initial-backoff-minutes: 1
 *     default-locale: de
 *     from-email: no-reply@ttnails.de
 *     from-sms: TTNails
 * </pre>
 */
@Component
@ConfigurationProperties(prefix = "app.notification")
@Data
public class NotificationProperties {

    private boolean workerEnabled = true;
    private long workerDelayMs = 30_000L;

    private boolean reminderEnabled = true;
    private long reminderDelayMs = 300_000L;

    private int batchSize = 20;
    private int maxAttempts = 5;
    private long initialBackoffMinutes = 1;
    private long maxBackoffMinutes = 60;

    private String defaultLocale = "de";
    private String fromEmail = "no-reply@ttnails.de";
    private String fromSms = "TTNails";

    // ==================== S5-02 email provider ====================
    /** {@code LOG} (mặc định, chỉ log) hoặc {@code SMTP}. */
    private String emailProvider = "LOG";
    private String smtpHost = "";
    private int smtpPort = 587;
    private String smtpUsername = "";
    private String smtpPassword = "";
    private boolean smtpAuth = true;
    private boolean smtpStarttls = true;
    private boolean smtpSsl = false;
    private long smtpTimeoutMs = 10_000L;

    // ==================== S5-02 SMS provider ====================
    /** {@code LOG} (mặc định, chỉ log) hoặc {@code TWILIO}. */
    private String smsProvider = "LOG";
    private String twilioBaseUrl = "https://api.twilio.com";
    private String twilioAccountSid = "";
    private String twilioAuthToken = "";
}
