package com.ttnails.booking_service.notification.model;

/**
 * Trạng thái outbox.
 *
 * <pre>
 * PENDING --send ok--> SENT
 *    |                   ^
 *    +--fail--> RETRY ---+
 *                  |
 *                  +--max attempts--> DEAD
 * </pre>
 */
public enum NotificationStatus {
    PENDING,
    RETRY,
    SENT,
    DEAD
}
