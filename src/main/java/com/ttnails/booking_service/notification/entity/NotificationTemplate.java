package com.ttnails.booking_service.notification.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Template thông báo có version (S5-01). Bản ghi mới = version tăng, bản cũ giữ nguyên
 * để audit; worker luôn lấy version active cao nhất theo {@code code + locale}.
 */
@Entity
@Table(name = "notification_template")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Mã sự kiện, ví dụ BOOKING_CREATED, REMINDER_24H. */
    @Column(nullable = false, length = 64)
    private String code;

    /** de, en, ... (fallback về ngôn ngữ gốc rồi locale mặc định). */
    @Column(nullable = false, length = 8)
    private String locale;

    /** EMAIL | SMS. */
    @Column(nullable = false, length = 16)
    private String channel;

    @Column(nullable = false)
    private int version;

    @Column(length = 255)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
