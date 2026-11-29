package com.ttnails.booking_service.tse.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Một giao dịch TSE trả về admin/manager. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TseTransactionResponse {

    private String id;
    private String txId;
    private String invoiceId;
    private String receiptType;
    private String status;
    private String txNumber;
    private String serialNumber;
    private String signatureAlgorithm;
    private String signatureCounter;
    private String qrPayload;
    private String errorCode;
    private String errorMessage;
    private int attemptCount;
    private String startedAt;
    private String finishedAt;
    private String createdAt;
}
