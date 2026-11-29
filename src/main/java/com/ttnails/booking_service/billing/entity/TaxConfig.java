package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Cấu hình thuế có hiệu lực theo thời gian (D16). Mỗi lần đổi chỉ deactivate bản cũ
 * và thêm bản mới — hoá đơn cũ giữ snapshot riêng nên không bị tính lại.
 */
@Entity
@Table(name = "tax_config")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** SMALL_BUSINESS | STANDARD_19 */
    @Column(name = "tax_mode", nullable = false, length = 32)
    private String taxMode;

    @Column(name = "tax_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRate;

    @Column(name = "tax_code", nullable = false, length = 16)
    private String taxCode;

    @Column(name = "revenue_account", nullable = false, length = 16)
    private String revenueAccount;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
