package com.ttnails.booking_service.billing.gateway;

import com.ttnails.booking_service.billing.entity.Deposit;

/**
 * Cổng thanh toán cọc (S3-03). MVP dùng {@link ManualPaymentGateway}; Stripe có thể
 * thêm implementation mới mà không đổi {@code DepositService}.
 */
public interface PaymentGateway {

    /** Tên lưu vào {@code deposit.gateway}. */
    String name();

    /**
     * Thu cọc. Trả về mã tham chiếu của cổng (null với ghi nhận thủ công).
     * Có thể ném {@link RuntimeException} nếu cổng từ chối.
     */
    String charge(Deposit deposit);

    /** Hoàn cọc. Trả về mã tham chiếu hoàn tiền (null với ghi nhận thủ công). */
    String refund(Deposit deposit, String reason);
}
