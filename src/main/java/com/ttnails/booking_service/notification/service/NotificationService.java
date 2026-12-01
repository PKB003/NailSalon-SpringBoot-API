package com.ttnails.booking_service.notification.service;

import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.loyalty.service.LoyaltyAccountService;
import com.ttnails.booking_service.notification.config.NotificationProperties;
import com.ttnails.booking_service.notification.dto.NotificationRequest;
import com.ttnails.booking_service.notification.model.NotificationChannel;
import com.ttnails.booking_service.notification.model.NotificationEvent;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Facade nghiệp vụ → outbox (S5-01/02). Mọi lỗi enqueue đều bị nuốt để không làm hỏng
 * transaction đặt lịch/thanh toán; outbox chỉ là side-effect.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationOutboxService outboxService;
    private final NotificationProperties properties;
    private final LoyaltyAccountService loyaltyAccountService;

    public void bookingCreated(Booking booking) {
        enqueueBooking(NotificationEvent.BOOKING_CREATED, booking, "CREATED", variables(booking));
    }

    public void bookingConfirmed(Booking booking) {
        enqueueBooking(NotificationEvent.BOOKING_CONFIRMED, booking, "CONFIRMED", variables(booking));
    }

    public void bookingCancelled(Booking booking, String reason) {
        Map<String, String> vars = variables(booking);
        vars.put("reason", reason != null ? reason : "-");
        enqueueBooking(NotificationEvent.BOOKING_CANCELLED, booking, "CANCELLED", vars);
    }

    public void bookingRescheduled(Booking booking, LocalDateTime oldStart) {
        Map<String, String> vars = variables(booking);
        vars.put("oldDate", oldStart != null ? oldStart.format(DATE) : "-");
        vars.put("oldTime", oldStart != null ? oldStart.format(TIME) : "-");
        String suffix = "RESCHEDULED:" + (oldStart != null ? oldStart.format(DateTimeFormatter.ofPattern("yyyyMMddHHmm")) : "NA");
        enqueueBooking(NotificationEvent.BOOKING_RESCHEDULED, booking, suffix, vars);
    }

    public void pointsEarned(Invoice invoice, Booking booking) {
        if (invoice == null || invoice.getPointsEarned() <= 0) {
            return;
        }
        Map<String, String> vars = variables(booking);
        vars.put("points", String.valueOf(invoice.getPointsEarned()));
        vars.put("balance", balanceOf(invoice));
        String key = "INVOICE:" + invoice.getId() + ":POINTS";
        String recipient = firstNonBlank(invoice.getBuyerEmail(), booking != null ? booking.getEmail() : null);
        String name = invoice.getBuyerName() != null ? invoice.getBuyerName() : fullName(booking);
        tryEnqueue(NotificationChannel.EMAIL, NotificationEvent.POINTS_EARNED, key + ":EMAIL",
                NotificationEvent.POINTS_EARNED, invoice.getBranchId(), recipient, name, vars);
        tryEnqueue(NotificationChannel.SMS, NotificationEvent.POINTS_EARNED, key + ":SMS",
                NotificationEvent.POINTS_EARNED, invoice.getBranchId(),
                booking != null ? booking.getPhone() : null, name, vars);
    }

    public void reviewRequest(Booking booking) {
        Map<String, String> vars = variables(booking);
        vars.put("link", "/reviews");
        enqueueBooking(NotificationEvent.REVIEW_REQUEST, booking, "REVIEW", vars);
    }

    /** Trả true nếu có ít nhất một kênh được enqueue mới (dùng cho reminder idempotent). */
    public boolean reminder(Booking booking, String kind) {
        String event = "24H".equals(kind) ? NotificationEvent.REMINDER_24H : NotificationEvent.REMINDER_2H;
        String suffix = "24H".equals(kind) ? "REMINDER24" : "REMINDER2";
        return enqueueBooking(event, booking, suffix, variables(booking)) > 0;
    }

    private int enqueueBooking(String event, Booking booking, String suffix, Map<String, String> vars) {
        if (booking == null || booking.getId() == null) {
            return 0;
        }
        int created = 0;
        Long branchId = booking.getBranch() != null ? booking.getBranch().getId() : null;
        String name = fullName(booking);
        String baseKey = "BOOKING:" + booking.getId() + ":" + suffix;
        if (tryEnqueue(NotificationChannel.EMAIL, event, baseKey + ":EMAIL",
                event, branchId, booking.getEmail(), name, vars)) {
            created++;
        }
        if (tryEnqueue(NotificationChannel.SMS, event, baseKey + ":SMS",
                event, branchId, booking.getPhone(), name, vars)) {
            created++;
        }
        return created;
    }

    private boolean tryEnqueue(NotificationChannel channel, String event, String referenceKey,
                               String templateCode, Long branchId, String recipient,
                               String recipientName, Map<String, String> variables) {
        if (recipient == null || recipient.isBlank()) {
            return false;
        }
        try {
            if (outboxService.exists(referenceKey)) {
                return false;
            }
            outboxService.enqueue(NotificationRequest.of(branchId, channel, event, referenceKey,
                    templateCode, properties.getDefaultLocale(), recipient, recipientName, variables));
            return true;
        } catch (Exception ex) {
            log.warn("[NOTIFY] could not enqueue {} ref={}: {}", event, referenceKey, ex.getMessage());
            return false;
        }
    }

    private Map<String, String> variables(Booking booking) {
        Map<String, String> vars = new LinkedHashMap<>();
        if (booking == null) {
            return vars;
        }
        LocalDateTime start = booking.getStartAt() != null
                ? booking.getStartAt() : booking.getPreferredDateTime();
        vars.put("name", fullName(booking));
        vars.put("date", start != null ? start.format(DATE) : "-");
        vars.put("time", start != null ? start.format(TIME) : "-");
        vars.put("service", booking.getService() != null ? booking.getService() : "-");
        vars.put("staff", booking.getStaff() != null ? booking.getStaff().getDisplayName() : "-");
        vars.put("code", booking.getConfirmationCode() != null ? booking.getConfirmationCode() : "-");
        return vars;
    }

    private String balanceOf(Invoice invoice) {
        if (invoice.getCustomerId() == null) {
            return "-";
        }
        try {
            return String.valueOf(loyaltyAccountService.require(invoice.getCustomerId()).getPointsBalance());
        } catch (Exception ex) {
            return "-";
        }
    }

    private static String fullName(Booking booking) {
        if (booking == null) return "-";
        String combined = ((booking.getFirstName() != null ? booking.getFirstName() : "")
                + " " + (booking.getLastName() != null ? booking.getLastName() : "")).trim();
        return combined.isBlank() ? "-" : combined;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
