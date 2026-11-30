package com.ttnails.booking_service.billing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Request checkout POS (S3-02).
 *
 * <p>Không truyền {@code items} → lấy toàn bộ booking_item/dịch vụ của booking.
 * {@code payments} phải cộng đúng {@code amount_due} (gross sau discount + tip),
 * sai lệch → 400 {@code PAYMENT_SPLIT_MISMATCH}.</p>
 */
@Data
public class CheckoutRequest {

    @NotNull
    private Long bookingId;

    private String buyerName;
    private String buyerAddress;
    private String buyerEmail;

    /** Ngày cung cấp dịch vụ; mặc định ngày bắt đầu booking hoặc hôm nay. */
    private LocalDate serviceDate;

    @Valid
    private List<CheckoutItemRequest> items = new ArrayList<>();

    @DecimalMin(value = "0.00", message = "Rabatt darf nicht negativ sein")
    private BigDecimal discountAmount = BigDecimal.ZERO;

    private String discountReason;

    @DecimalMin(value = "0.00", message = "Trinkgeld darf nicht negativ sein")
    private BigDecimal tipAmount = BigDecimal.ZERO;

    /** Mã voucher áp cho hoá đơn (S4-06); rỗng = không dùng. */
    private String voucherCode;

    /** Số điểm khách muốn đổi (S4-03); null/0 = không đổi. */
    private Integer redeemPoints;

    /** Phân bổ tip thủ công; rỗng → mặc định 80% thợ / 20% house. */
    @Valid
    private List<TipShareRequest> tipDistribution = new ArrayList<>();

    @Valid
    private List<PaymentRequest> payments = new ArrayList<>();

    private String note;
}
