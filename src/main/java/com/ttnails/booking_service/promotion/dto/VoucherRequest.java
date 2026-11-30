package com.ttnails.booking_service.promotion.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Tạo/cập nhật voucher (ADMIN/MANAGER). */
@Data
public class VoucherRequest {
    @NotBlank
    private String code;

    private String description;

    /** PERCENT | FIXED */
    @NotBlank
    private String type;

    @NotNull
    @DecimalMin(value = "0.01")
    private BigDecimal value;

    @DecimalMin(value = "0.00")
    private BigDecimal minSpend = BigDecimal.ZERO;

    private Integer maxUses;
    private Integer perCustomerLimit;

    @NotNull
    private LocalDateTime startAt;

    @NotNull
    private LocalDateTime endAt;

    private boolean stackingAllowed;
    private Boolean active = Boolean.TRUE;
}
