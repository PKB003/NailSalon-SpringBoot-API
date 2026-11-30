package com.ttnails.booking_service.loyalty.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Mã giới thiệu (S4-08). Mỗi khách có thể tạo 1 mã đang chờ; người được giới thiệu
 * chỉ nhận 1 lần. Thưởng 2 phía sau dịch vụ đầu tiên của người được giới thiệu.
 */
@Entity
@Table(name = "referral")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Referral {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(name = "referrer_customer_id", nullable = false)
    private UUID referrerCustomerId;

    @Column(name = "referred_customer_id")
    private UUID referredCustomerId;

    /** PENDING | COMPLETED | REWARDED | CANCELLED */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "reward_points", nullable = false)
    private int rewardPoints;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "rewarded_at")
    private LocalDateTime rewardedAt;

    @Version
    @Column(nullable = false)
    private Long version;
}
