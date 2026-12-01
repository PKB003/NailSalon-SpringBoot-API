package com.ttnails.booking_service.notification.service;

import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.notification.config.NotificationProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Nhắc hẹn 24h/2h (S5-02). Quét cửa sổ ±1h (24h) và ±30' (2h) quanh mốc, dedup bằng
 * {@code reference_key} nên job chạy lặp không gửi trùng. Nhận {@code now} tường minh
 * để test dùng test clock.
 */
@Service
@RequiredArgsConstructor
public class NotificationReminderService {

    private final BookingRepository bookingRepository;
    private final NotificationService notificationService;
    private final NotificationProperties properties;
    private final Clock clock;

    @Transactional
    public int enqueueDueReminders(LocalDateTime now) {
        if (now == null) {
            now = LocalDateTime.now(clock);
        }
        int created = 0;
        created += enqueueWindow(now, 24, 60, "24H");
        created += enqueueWindow(now, 2, 30, "2H");
        return created;
    }

    @Transactional
    public int enqueueDueReminders() {
        return enqueueDueReminders(LocalDateTime.now(clock));
    }

    private int enqueueWindow(LocalDateTime now, int hoursBefore, int windowMinutes, String kind) {
        LocalDateTime center = now.plusHours(hoursBefore);
        LocalDateTime from = center.minusMinutes(windowMinutes);
        LocalDateTime to = center.plusMinutes(windowMinutes);
        List<Booking> bookings = bookingRepository
                .findByStatusAndStartAtBetweenOrderByStartAtAsc(BookingStatus.CONFIRMED, from, to);
        int created = 0;
        for (Booking booking : bookings) {
            if (notificationService.reminder(booking, kind)) {
                created++;
            }
        }
        return created;
    }
}
