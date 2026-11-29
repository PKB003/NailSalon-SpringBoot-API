package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Chính sách cọc (D4, S3-03) — một dòng duy nhất (id = 1). Admin bật/tắt và đổi %
 * không cần deploy.
 */
@Entity
@Table(name = "deposit_policy")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DepositPolicy {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id;

    @Column(nullable = false)
    private boolean enabled;

    /** Phần trăm cọc mặc định trên giá trị booking (0–100). */
    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal percent;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
