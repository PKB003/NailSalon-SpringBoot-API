package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Một bút toán Kassenbuch. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CashMovementResponse {

    private String id;
    private String type;
    private BigDecimal amount;
    private String description;
    private String referenceType;
    private String referenceId;
    private String createdBy;
    private String createdAt;
}
