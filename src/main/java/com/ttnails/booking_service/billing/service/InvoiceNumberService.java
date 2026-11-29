package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.billing.entity.InvoiceSequence;
import com.ttnails.booking_service.billing.repository.InvoiceSequenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * Cấp số tuần tự an toàn (S3-05): khóa row bộ đếm bằng {@code SELECT ... FOR UPDATE}
 * và tăng trong cùng transaction với hoá đơn. 20 thread → 20 số khác nhau, không trống.
 *
 * <p>Định dạng: {@code RE-2026-000001} (prefix cấu hình được). Z-report dùng prefix
 * {@code ZR}.</p>
 */
@Service
@RequiredArgsConstructor
public class InvoiceNumberService {

    private final InvoiceSequenceRepository repository;
    private final InvoiceSequenceInitializer initializer;
    private final BillingProperties properties;

    /** Phải gọi bên trong transaction tạo hoá đơn. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextInvoiceNumber(Long branchId) {
        return nextNumber(branchId, properties.getInvoicePrefix(), LocalDate.now().getYear());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String nextReportNumber(Long branchId) {
        return nextNumber(branchId, "ZR", LocalDate.now().getYear());
    }

    private String nextNumber(Long branchId, String rawPrefix, int year) {
        String prefix = rawPrefix != null && !rawPrefix.isBlank()
                ? rawPrefix.trim().toUpperCase(Locale.ROOT) : "RE";
        InvoiceSequence sequence = repository.findForUpdate(branchId, year, prefix).orElse(null);
        if (sequence == null) {
            initializer.createIfMissing(branchId, year, prefix);
            sequence = repository.findForUpdate(branchId, year, prefix)
                    .orElseThrow(() -> new IllegalStateException("Cannot create invoice sequence"));
        }
        long current = sequence.getNextNumber();
        sequence.setNextNumber(current + 1);
        sequence.setUpdatedAt(LocalDateTime.now());
        repository.saveAndFlush(sequence);
        return String.format("%s-%d-%06d", prefix, year, current);
    }
}
