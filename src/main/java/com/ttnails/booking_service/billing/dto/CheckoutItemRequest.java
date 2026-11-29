package com.ttnails.booking_service.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.math.BigDecimal;

/**
 * Một dòng dịch vụ/add-on khi checkout. {@code serviceId} null = add-on nhập tay.
 * {@code unitPriceGross} null = lấy giá hiện tại của service (hoặc snapshot booking item).
 */
@Data
public class CheckoutItemRequest {

    private Long serviceId;

    private String description;

    @Min(value = 1, message = "Menge muss mindestens 1 sein")
    private Integer quantity = 1;

    @DecimalMin(value = "0.00", message = "Preis darf nicht negativ sein")
    private BigDecimal unitPriceGross;

    private Long staffId;

    private Long bookingItemId;
}
