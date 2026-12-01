package com.ttnails.booking_service.notification.sender;

import com.ttnails.booking_service.notification.config.NotificationProperties;
import com.ttnails.booking_service.notification.model.NotificationChannel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Adapter SMS thật qua Twilio REST API (S5-02). Chỉ được tạo khi
 * {@code app.notification.sms-provider=TWILIO}; mặc định vẫn là
 * {@link LoggingSmsSender}.
 *
 * <p>Không thêm SDK: dùng {@link RestClient} có sẵn của Spring. Toàn bộ credential
 * lấy từ env ({@code NOTIFICATION_TWILIO_*}). Lỗi HTTP được ném ra để outbox retry.</p>
 */
@Component
@ConditionalOnProperty(name = "app.notification.sms-provider", havingValue = "TWILIO")
public class TwilioSmsSender implements NotificationSender {

    private final NotificationProperties properties;
    private final RestClient client;

    public TwilioSmsSender(NotificationProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        this.client = builder.baseUrl(properties.getTwilioBaseUrl()).build();
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public void send(NotificationMessage message) {
        String accountSid = require(properties.getTwilioAccountSid(), "NOTIFICATION_TWILIO_ACCOUNT_SID");
        String authToken = require(properties.getTwilioAuthToken(), "NOTIFICATION_TWILIO_AUTH_TOKEN");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", message.recipient());
        form.add("From", properties.getFromSms());
        form.add("Body", message.body() != null ? message.body() : "");
        try {
            client.post()
                    .uri("/2010-04-01/Accounts/{sid}/Messages.json", accountSid)
                    .headers(headers -> headers.setBasicAuth(accountSid, authToken))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            throw new IllegalStateException("Twilio SMS failed: " + ex.getMessage(), ex);
        }
    }

    private static String require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required when NOTIFICATION_SMS_PROVIDER=TWILIO");
        }
        return value;
    }
}
