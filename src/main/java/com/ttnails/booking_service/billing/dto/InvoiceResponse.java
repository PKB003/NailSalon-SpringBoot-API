package com.ttnails.booking_service.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Response đầy đủ của một hoá đơn (checkout, list, detail). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceResponse {

    private String id;
    private String invoiceNumber;
    private Long branchId;
    private Long bookingId;
    private String customerId;
    private String status;

    private String taxMode;
    private BigDecimal taxRate;
    private String currency;

    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grossTotal;
    private BigDecimal discountTotal;
    private BigDecimal tipTotal;
    private BigDecimal amountDue;
    private BigDecimal paidTotal;
    private BigDecimal refundedTotal;

    private String serviceDate;
    private String issuedAt;

    private String sellerName;
    private String sellerAddress;
    private String sellerTaxNumber;
    private String sellerVatId;
    private String buyerName;
    private String buyerAddress;
    private String buyerEmail;

    private String stornoOfInvoiceId;
    private String stornoReason;
    private String note;
    private String smallBusinessNote;

    private String tseTxId;
    private String tseStatus;
    private String tseQrPayload;
    private String tseTxNumber;
    private String tseSerialNumber;

    // --- Sprint 4 loyalty snapshot ---
    private String loyaltyCustomerId;
    private String loyaltyTier;
    private String voucherCode;
    private BigDecimal voucherDiscount;
    private Integer pointsRedeemed;
    private BigDecimal pointsDiscount;
    private Integer pointsEarned;
    private Integer pointsReversed;
    private Integer redeemRestored;

    private List<InvoiceLineResponse> lines;
    private List<PaymentResponse> payments;
    private List<RefundResponse> refunds;
    private List<TipAllocationResponse> tips;
}
