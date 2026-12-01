package com.ttnails.booking_service.notification.service;

import com.ttnails.booking_service.notification.config.NotificationProperties;
import com.ttnails.booking_service.notification.entity.NotificationTemplate;
import com.ttnails.booking_service.notification.model.NotificationEvent;
import com.ttnails.booking_service.notification.repository.NotificationTemplateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Render template versioned + fallback locale (S5-01).
 *
 * <p>Thứ tự tìm: {@code code + locale} chính xác → ngôn ngữ gốc ({@code de-DE → de})
 * → locale mặc định → bất kỳ bản active nào của code.</p>
 */
@Service
@RequiredArgsConstructor
public class NotificationTemplateService {

    private final NotificationTemplateRepository templateRepository;
    private final NotificationProperties properties;

    public record RenderedTemplate(String subject, String body, String locale, String channel) {
    }

    /**
     * Không đánh dấu {@code @Transactional} để exception "thiếu template" không làm
     * rollback-only transaction nghiệp vụ gọi nó. Các truy vấn repository vẫn chạy
     * trong transaction hiện có (hoặc transaction read-only riêng của repository).
     */
    public RenderedTemplate render(String code, String locale, String channel,
                                   Map<String, String> variables) {
        String requested = normalize(locale);
        NotificationTemplate template = resolve(code, requested)
                .orElseThrow(() -> new IllegalStateException("Missing notification template " + code));
        return new RenderedTemplate(
                apply(template.getSubject(), variables),
                apply(template.getBody(), variables),
                template.getLocale(),
                channel);
    }

    private Optional<NotificationTemplate> resolve(String code, String locale) {
        Optional<NotificationTemplate> exact =
                templateRepository.findFirstByCodeAndLocaleAndActiveTrueOrderByVersionDesc(code, locale);
        if (exact.isPresent()) {
            return exact;
        }
        String language = language(locale);
        if (!language.equals(locale)) {
            Optional<NotificationTemplate> byLanguage =
                    templateRepository.findFirstByCodeAndLocaleAndActiveTrueOrderByVersionDesc(code, language);
            if (byLanguage.isPresent()) {
                return byLanguage;
            }
        }
        Optional<NotificationTemplate> fallback = templateRepository
                .findFirstByCodeAndLocaleAndActiveTrueOrderByVersionDesc(code, properties.getDefaultLocale());
        if (fallback.isPresent()) {
            return fallback;
        }
        return templateRepository.findByCodeOrderByLocaleAscVersionDesc(code).stream()
                .filter(NotificationTemplate::isActive)
                .findFirst();
    }

    private static String normalize(String locale) {
        if (locale == null || locale.isBlank()) {
            return "de";
        }
        return locale.trim().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String language(String locale) {
        int dash = locale.indexOf('-');
        return dash > 0 ? locale.substring(0, dash) : locale;
    }

    private static String apply(String template, Map<String, String> variables) {
        if (template == null) {
            return "";
        }
        String result = template;
        if (variables != null) {
            for (Map.Entry<String, String> entry : variables.entrySet()) {
                result = result.replace("{{" + entry.getKey() + "}}",
                        entry.getValue() != null ? entry.getValue() : "");
            }
        }
        return result;
    }

    /** Seed template mặc định de/en lần đầu; idempotent. */
    @Transactional
    public void seedDefaults() {
        if (templateRepository.count() > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<NotificationTemplate> templates = new java.util.ArrayList<>();
        defaults().forEach((code, bodies) -> bodies.forEach((locale, content) -> templates.add(
                NotificationTemplate.builder()
                        .code(code)
                        .locale(locale)
                        .channel("EMAIL")
                        .version(1)
                        .subject(content[0])
                        .body(content[1])
                        .active(true)
                        .createdAt(now)
                        .build())));
        templateRepository.saveAll(templates);
    }

    private static Map<String, Map<String, String[]>> defaults() {
        Map<String, Map<String, String[]>> map = new LinkedHashMap<>();
        map.put(NotificationEvent.BOOKING_CREATED, Map.of(
                "de", new String[]{"Ihr Termin bei TT Nails",
                        "Hallo {{name}}, Ihr Termin am {{date}} um {{time}} für {{service}} ist bestätigt. "
                                + "Bestätigungscode: {{code}}. Wir freuen uns auf Sie!"},
                "en", new String[]{"Your appointment at TT Nails",
                        "Hello {{name}}, your appointment on {{date}} at {{time}} for {{service}} is confirmed. "
                                + "Confirmation code: {{code}}. We look forward to seeing you!"}));
        map.put(NotificationEvent.BOOKING_CONFIRMED, Map.of(
                "de", new String[]{"Termin bestätigt",
                        "Hallo {{name}}, Ihr Termin am {{date}} um {{time}} wurde bestätigt."},
                "en", new String[]{"Appointment confirmed",
                        "Hello {{name}}, your appointment on {{date}} at {{time}} has been confirmed."}));
        map.put(NotificationEvent.BOOKING_CANCELLED, Map.of(
                "de", new String[]{"Termin storniert",
                        "Hallo {{name}}, Ihr Termin am {{date}} um {{time}} wurde storniert. Grund: {{reason}}."},
                "en", new String[]{"Appointment cancelled",
                        "Hello {{name}}, your appointment on {{date}} at {{time}} was cancelled. Reason: {{reason}}."}));
        map.put(NotificationEvent.BOOKING_RESCHEDULED, Map.of(
                "de", new String[]{"Termin verschoben",
                        "Hallo {{name}}, Ihr Termin wurde von {{oldDate}} {{oldTime}} auf {{date}} {{time}} verschoben."},
                "en", new String[]{"Appointment rescheduled",
                        "Hello {{name}}, your appointment was moved from {{oldDate}} {{oldTime}} to {{date}} {{time}}."}));
        map.put(NotificationEvent.REMINDER_24H, Map.of(
                "de", new String[]{"Erinnerung: Termin morgen",
                        "Hallo {{name}}, wir erinnern Sie an Ihren Termin am {{date}} um {{time}} für {{service}}."},
                "en", new String[]{"Reminder: appointment tomorrow",
                        "Hello {{name}}, this is a reminder for your appointment on {{date}} at {{time}} for {{service}}."}));
        map.put(NotificationEvent.REMINDER_2H, Map.of(
                "de", new String[]{"Erinnerung: Termin in 2 Stunden",
                        "Hallo {{name}}, Ihr Termin beginnt um {{time}}. Wir freuen uns auf Sie!"},
                "en", new String[]{"Reminder: appointment in 2 hours",
                        "Hello {{name}}, your appointment starts at {{time}}. See you soon!"}));
        map.put(NotificationEvent.POINTS_EARNED, Map.of(
                "de", new String[]{"Neue Bonuspunkte",
                        "Hallo {{name}}, Sie haben {{points}} Punkte gesammelt. Aktueller Stand: {{balance}} Punkte."},
                "en", new String[]{"New loyalty points",
                        "Hello {{name}}, you earned {{points}} points. Current balance: {{balance}} points."}));
        map.put(NotificationEvent.REVIEW_REQUEST, Map.of(
                "de", new String[]{"Wie war Ihr Termin?",
                        "Hallo {{name}}, wie war Ihr Termin am {{date}}? Bewerten Sie uns: {{link}}"},
                "en", new String[]{"How was your appointment?",
                        "Hello {{name}}, how was your appointment on {{date}}? Please rate us: {{link}}"}));
        return map;
    }
}
