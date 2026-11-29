package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Trạng thái chính sách cọc. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepositPolicyResponse {

    private boolean enabled;
    private BigDecimal percent;
    private String updatedAt;
}
