package com.ttnails.booking_service.billing.gateway;

import com.ttnails.booking_service.billing.entity.Deposit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Ghi nhận cọc thủ công (tiền mặt/chuyển khoản đã nhận tại quầy).
 *
 * <p>Không gọi mạng. Dùng khi tiệm thu cọc trực tiếp; kế toán vẫn thấy đủ
 * {@code deposit} + bút toán quỹ nếu là tiền mặt.</p>
 */
@Component
@Slf4j
public class ManualPaymentGateway implements PaymentGateway {

    public static final String NAME = "MANUAL";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String charge(Deposit deposit) {
        log.info("Manual deposit recorded booking={} amount={} method={}",
                deposit.getBookingId(), deposit.getAmount(), deposit.getMethod());
        return null;
    }

    @Override
    public String refund(Deposit deposit, String reason) {
        log.info("Manual deposit refund booking={} amount={} reason={}",
                deposit.getBookingId(), deposit.getAmount(), reason);
        return null;
    }
}
