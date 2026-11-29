package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

/** Request chi trả tip cho thợ theo kỳ (S3-06). */
@Data
public class TipPayoutRequest {

    @NotNull
    private Long staffId;

    @NotNull
    private LocalDate periodFrom;

    @NotNull
    private LocalDate periodTo;

    private String note;
}
