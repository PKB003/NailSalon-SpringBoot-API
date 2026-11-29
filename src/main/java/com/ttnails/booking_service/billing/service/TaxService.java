package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.billing.dto.TaxConfigResponse;
import com.ttnails.booking_service.billing.entity.TaxConfig;
import com.ttnails.booking_service.billing.model.TaxMode;
import com.ttnails.booking_service.billing.repository.TaxConfigRepository;
import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Tax engine (S3-04): tách gross → net + VAT, snapshot tỷ lệ thuế.
 *
 * <p>§19 UStG → rate 0, net = gross, VAT = 0. VAT 19% → net = gross / 1.19,
 * VAT = gross − net (làm tròn 2 chữ số HALF_UP). Toàn bộ tiền lưu DECIMAL(10,2).</p>
 */
@Service
@RequiredArgsConstructor
public class TaxService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final TaxConfigRepository repository;
    private final BillingProperties properties;

    /** Cấu hình có hiệu lực hiện tại; fallback về properties nếu DB chưa seed. */
    public ResolvedTax current() {
        return repository.findFirstByActiveTrueOrderByValidFromDescIdDesc()
                .map(c -> new ResolvedTax(
                        TaxMode.valueOf(c.getTaxMode()),
                        money(c.getTaxRate()),
                        c.getTaxCode(),
                        c.getRevenueAccount()))
                .orElseGet(() -> new ResolvedTax(
                        parseMode(properties.getTaxMode()),
                        money(properties.getTaxRate()),
                        properties.getTaxCode(),
                        properties.getRevenueAccount()));
    }

    public List<TaxConfigResponse> history() {
        return repository.findAllByOrderByValidFromDescIdDesc().stream()
                .map(TaxService::toResponse)
                .toList();
    }

    /** Cấu hình đang có hiệu lực để hiển thị cho admin (fallback properties). */
    public TaxConfigResponse currentResponse() {
        return repository.findFirstByActiveTrueOrderByValidFromDescIdDesc()
                .map(TaxService::toResponse)
                .orElseGet(() -> new TaxConfigResponse(
                        null,
                        parseMode(properties.getTaxMode()).name(),
                        money(properties.getTaxRate()),
                        properties.getTaxCode(),
                        properties.getRevenueAccount(),
                        true,
                        null));
    }

    /**
     * Đổi chế độ thuế không cần deploy (D16). Bản cũ bị deactivate, bản mới có hiệu lực
     * từ bây giờ; hoá đơn cũ giữ snapshot nên không bị ảnh hưởng.
     */
    @Transactional
    public TaxConfigResponse update(TaxMode mode, BigDecimal requestedRate,
                                    String taxCode, String revenueAccount) {
        if (mode == null) {
            throw new AppException(ErrorCode.INVALID_TAX_CONFIG);
        }
        BigDecimal rate;
        if (mode == TaxMode.SMALL_BUSINESS) {
            rate = ZERO;
        } else {
            rate = requestedRate != null ? money(requestedRate) : new BigDecimal("19.00");
            if (rate.signum() <= 0) {
                throw new AppException(ErrorCode.INVALID_TAX_CONFIG);
            }
        }
        String code = taxCode != null && !taxCode.isBlank() ? taxCode.trim() : defaultTaxCode(mode, rate);
        String account = revenueAccount != null && !revenueAccount.isBlank()
                ? revenueAccount.trim() : properties.getRevenueAccount();

        List<TaxConfig> active = repository.findByActiveTrue();
        active.forEach(c -> c.setActive(false));
        repository.saveAll(active);

        TaxConfig saved = repository.save(TaxConfig.builder()
                .taxMode(mode.name())
                .taxRate(rate)
                .taxCode(code)
                .revenueAccount(account)
                .active(true)
                .validFrom(LocalDateTime.now())
                .createdAt(LocalDateTime.now())
                .build());
        return toResponse(saved);
    }

    /** Tách một khoản gross thành net/VAT/gross theo rate phần trăm (0 hoặc 19...). */
    public static Amounts split(BigDecimal gross, BigDecimal ratePercent) {
        BigDecimal safeGross = money(gross != null ? gross : ZERO);
        if (ratePercent == null || ratePercent.signum() <= 0) {
            return new Amounts(safeGross, ZERO, safeGross);
        }
        BigDecimal divisor = BigDecimal.ONE.add(ratePercent.divide(HUNDRED, 6, RoundingMode.HALF_UP));
        BigDecimal net = safeGross.divide(divisor, 2, RoundingMode.HALF_UP);
        BigDecimal vat = safeGross.subtract(net);
        return new Amounts(net, vat, safeGross);
    }

    public static BigDecimal money(BigDecimal value) {
        return (value != null ? value : ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private static String defaultTaxCode(TaxMode mode, BigDecimal rate) {
        return mode == TaxMode.SMALL_BUSINESS ? "0" : rate.stripTrailingZeros().toPlainString();
    }

    private static TaxMode parseMode(String value) {
        try {
            return TaxMode.valueOf(value != null ? value.trim().toUpperCase() : "SMALL_BUSINESS");
        } catch (IllegalArgumentException ex) {
            return TaxMode.SMALL_BUSINESS;
        }
    }

    private static TaxConfigResponse toResponse(TaxConfig config) {
        return new TaxConfigResponse(
                config.getId(),
                config.getTaxMode(),
                money(config.getTaxRate()),
                config.getTaxCode(),
                config.getRevenueAccount(),
                config.isActive(),
                config.getValidFrom());
    }

    /** Snapshot cấu hình thuế dùng cho một hoá đơn. */
    public record ResolvedTax(TaxMode mode, BigDecimal rate, String taxCode, String revenueAccount) {
    }

    /** Kết quả tách tiền. */
    public record Amounts(BigDecimal net, BigDecimal vat, BigDecimal gross) {
    }
}
