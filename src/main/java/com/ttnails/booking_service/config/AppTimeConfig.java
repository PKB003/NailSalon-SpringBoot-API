package com.ttnails.booking_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Đồng hồ dùng chung cho các job (S5-02). Test có thể override bằng {@code @TestConfiguration}
 * để chạy reminder với thời điểm cố định.
 */
@Configuration
public class AppTimeConfig {

    @Bean
    public Clock appClock() {
        return Clock.systemDefaultZone();
    }
}
