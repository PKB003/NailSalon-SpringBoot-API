package com.ttnails.booking_service.services.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "services")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Service {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    /** Thời lượng (phút) */
    @Builder.Default
    private Integer duration = 30;

    /** Giá (EUR) — S3 chuyển sang BigDecimal + snapshot đầy đủ hơn */
    @Builder.Default
    private Double price = 0.0;

    private String kategorie;

    private String beliebtheit;

    /** Buffer sau khi làm xong dịch vụ này (phút) — dùng cho AvailabilityEngine. */
    @Column(name = "buffer_minutes", nullable = false)
    @Builder.Default
    private Integer bufferMinutes = 10;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "EUR";

    /** Soft delete — không xoá cứng dịch vụ đã có booking (B-07, S2 sẽ siết thêm). */
    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    // ==================== Sprint 3: thuế / kế toán ====================

    /** Tỷ lệ VAT riêng của dịch vụ; null = dùng tax_config hiện hành. */
    @Column(name = "tax_rate", precision = 5, scale = 2)
    private BigDecimal taxRate;

    /** Mã thuế DATEV/DSFinV-K; null = dùng cấu hình chung. */
    @Column(name = "tax_code", length = 16)
    private String taxCode;

    @Column(name = "revenue_account", length = 16)
    private String revenueAccount;

    @Column(name = "cost_center", length = 32)
    private String costCenter;

    public int effectiveDuration() {
        return duration != null && duration > 0 ? duration : 30;
    }

    public int effectiveBuffer() {
        return bufferMinutes != null && bufferMinutes >= 0 ? bufferMinutes : 0;
    }
}
