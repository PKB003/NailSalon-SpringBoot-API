package com.ttnails.booking_service.billing.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Ca quỹ + Kassenbuch. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CashSessionResponse {

    private String id;
    private Long branchId;
    private String status;
    private String openedAt;
    private String closedAt;
    private BigDecimal openingFloat;
    private BigDecimal expectedCash;
    private BigDecimal countedCash;
    private BigDecimal difference;
    @JsonProperty("zReportNumber")
    private String zReportNumber;
    private String openedBy;
    private String closedBy;

    private List<CashMovementResponse> movements;
    @JsonProperty("zReport")
    private ZReportResponse zReport;
}
