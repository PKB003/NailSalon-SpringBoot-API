package com.ttnails.booking_service.promotion.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Voucher trả về cho admin/user. */
@Data
@Builder
public class VoucherResponse {
    private String id;
    private String code;
    private String description;
    private String type;
    private BigDecimal value;
    private BigDecimal minSpend;
    private Integer maxUses;
    private int usedCount;
    private Integer perCustomerLimit;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private boolean stackingAllowed;
    private boolean active;
    private boolean currentlyUsable;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
