package com.ttnails.booking_service.notification.model;

/** Mã sự kiện thông báo (S5-01/02), dùng làm {@code event_type} trong outbox. */
public final class NotificationEvent {

    public static final String BOOKING_CREATED = "BOOKING_CREATED";
    public static final String BOOKING_CONFIRMED = "BOOKING_CONFIRMED";
    public static final String BOOKING_CANCELLED = "BOOKING_CANCELLED";
    public static final String BOOKING_RESCHEDULED = "BOOKING_RESCHEDULED";
    public static final String REMINDER_24H = "REMINDER_24H";
    public static final String REMINDER_2H = "REMINDER_2H";
    public static final String POINTS_EARNED = "POINTS_EARNED";
    public static final String REVIEW_REQUEST = "REVIEW_REQUEST";

    private NotificationEvent() {
    }
}
