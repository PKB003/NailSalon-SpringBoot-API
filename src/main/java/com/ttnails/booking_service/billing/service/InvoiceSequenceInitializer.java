package com.ttnails.booking_service.billing.service;

import com.ttnails.booking_service.billing.entity.InvoiceSequence;
import com.ttnails.booking_service.billing.repository.InvoiceSequenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Tạo row bộ đếm trong transaction riêng (REQUIRES_NEW) khi chưa tồn tại.
 *
 * <p>Tách bean để lời gọi thực sự đi qua proxy Spring; nếu unique constraint bị đua,
 * transaction của initializer rollback nhưng transaction hoá đơn bên ngoài vẫn sống
 * và sẽ khóa row vừa được thread khác tạo.</p>
 */
@Service
@RequiredArgsConstructor
public class InvoiceSequenceInitializer {

    private final InvoiceSequenceRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void createIfMissing(Long branchId, int year, String prefix) {
        if (repository.findByBranchIdAndSequenceYearAndPrefix(branchId, year, prefix).isPresent()) {
            return;
        }
        try {
            repository.saveAndFlush(InvoiceSequence.builder()
                    .branchId(branchId)
                    .sequenceYear(year)
                    .prefix(prefix)
                    .nextNumber(1)
                    .updatedAt(LocalDateTime.now())
                    .build());
        } catch (DataIntegrityViolationException ignored) {
            // Thread khác vừa tạo — row đã tồn tại là đủ.
        }
    }
}
