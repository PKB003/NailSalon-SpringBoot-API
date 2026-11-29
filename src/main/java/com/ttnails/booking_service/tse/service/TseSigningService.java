package com.ttnails.booking_service.tse.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.entity.Payment;
import com.ttnails.booking_service.billing.model.PaymentMethod;
import com.ttnails.booking_service.tse.client.TseClient;
import com.ttnails.booking_service.tse.client.TseClientException;
import com.ttnails.booking_service.tse.client.TsePaymentType;
import com.ttnails.booking_service.tse.client.TseReceipt;
import com.ttnails.booking_service.tse.client.TseReceiptType;
import com.ttnails.booking_service.tse.client.TseSignature;
import com.ttnails.booking_service.tse.client.TseTransactionStatus;
import com.ttnails.booking_service.tse.client.TseVatAmount;
import com.ttnails.booking_service.tse.config.TseProperties;
import com.ttnails.booking_service.tse.dto.TseTransactionResponse;
import com.ttnails.booking_service.tse.entity.TseTransaction;
import com.ttnails.booking_service.tse.repository.TseTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Điều phối ký TSE (S3-09 / S3-T10d).
 *
 * <p><b>Nguyên tắc:</b> TSE không được chặn thu tiền. Mọi lỗi mạng/timeout được nuốt
 * thành trạng thái {@code PENDING} và job đối soát retry với cùng {@code txId}.
 * Lỗi payload (4xx) → {@code FAILED} để admin xử lý có audit.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TseSigningService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final int RETRY_DELAY_MINUTES = 5;

    private final TseClient tseClient;
    private final TseTransactionRepository repository;
    private final TseProperties properties;
    private final ObjectMapper objectMapper;

    /** Ký hoá đơn checkout. Không bao giờ ném lỗi TSE ra ngoài. */
    @Transactional
    public TseSignature signInvoice(Invoice invoice, List<InvoiceLine> lines, List<Payment> payments) {
        TseReceipt receipt = buildReceipt(TseReceiptType.RECEIPT, invoice, lines, payments);
        return sign(invoice, null, receipt);
    }

    /** Ký chứng từ Storno — giao dịch mới, tham chiếu hoá đơn gốc. */
    @Transactional
    public TseSignature signStorno(Invoice stornoInvoice, Invoice original,
                                   List<InvoiceLine> stornoLines, List<Payment> originalPayments) {
        TseReceipt receipt = buildReceipt(TseReceiptType.CANCELLATION,
                stornoInvoice, stornoLines, originalPayments);
        return sign(stornoInvoice, original.getId(), receipt);
    }

    private TseSignature sign(Invoice invoice, UUID stornoOfInvoiceId, TseReceipt receipt) {
        UUID txId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();
        TseTransaction transaction = TseTransaction.builder()
                .branchId(invoice.getBranchId())
                .invoiceId(invoice.getId())
                .stornoOfInvoiceId(stornoOfInvoiceId)
                .txId(txId)
                .tssId(properties.getTssId())
                .clientId(properties.getClientId())
                .receiptType(receipt.receiptType().name())
                .receiptJson(serialize(receipt))
                .status(TseTransactionStatus.PENDING.name())
                .attemptCount(0)
                .startedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        repository.saveAndFlush(transaction);

        invoice.setTseTxId(txId);
        invoice.setTseStatus(TseTransactionStatus.PENDING.name());

        try {
            tseClient.start(txId, receipt);
            TseSignature signature = tseClient.finish(txId);
            apply(transaction, signature, invoice);
            return signature;
        } catch (RuntimeException ex) {
            TseTransactionStatus status = ex instanceof TseClientException tse && !tse.isRetryable()
                    ? TseTransactionStatus.FAILED : TseTransactionStatus.PENDING;
            String errorCode = ex instanceof TseClientException tse
                    ? tse.getErrorCode() : "TSE_PROVIDER_ERROR";
            applyFailure(transaction, status, errorCode, ex.getMessage());
            invoice.setTseStatus(status.name());
            log.warn("TSE sign failed invoice={} txId={} status={} error={}",
                    invoice.getInvoiceNumber(), txId, status, ex.getMessage());
            return status == TseTransactionStatus.FAILED
                    ? new TseSignature(txId, status, null, null, null, null, null, null,
                            null, errorCode, truncate(ex.getMessage()))
                    : TseSignature.pending(txId, errorCode, truncate(ex.getMessage()));
        }
    }

    /** Retry thủ công/đối soát với đúng {@code txId} đã lưu. */
    @Transactional
    public TseTransactionResponse retry(UUID txId) {
        TseTransaction transaction = repository.findByTxId(txId)
                .orElseThrow(() -> new IllegalArgumentException("TSE transaction not found: " + txId));
        if (TseTransactionStatus.SIGNED.name().equals(transaction.getStatus())
                || TseTransactionStatus.SKIPPED.name().equals(transaction.getStatus())) {
            return toResponse(transaction);
        }
        TseReceipt receipt = deserialize(transaction.getReceiptJson());
        if (receipt == null) {
            transaction.setStatus(TseTransactionStatus.FAILED.name());
            transaction.setErrorCode("TSE_INVALID_RECEIPT");
            transaction.setErrorMessage("receipt_json missing or invalid");
            transaction.setUpdatedAt(LocalDateTime.now());
            repository.save(transaction);
            return toResponse(transaction);
        }
        transaction.setAttemptCount(transaction.getAttemptCount() + 1);
        try {
            tseClient.start(transaction.getTxId(), receipt);
            TseSignature signature = tseClient.finish(transaction.getTxId());
            apply(transaction, signature, null);
        } catch (RuntimeException ex) {
            TseTransactionStatus status = ex instanceof TseClientException tse && !tse.isRetryable()
                    ? TseTransactionStatus.FAILED : TseTransactionStatus.PENDING;
            String errorCode = ex instanceof TseClientException tse
                    ? tse.getErrorCode() : "TSE_PROVIDER_ERROR";
            applyFailure(transaction, status, errorCode, ex.getMessage());
        }
        return toResponse(transaction);
    }

    @Transactional(readOnly = true)
    public List<TseTransactionResponse> findByInvoice(UUID invoiceId) {
        return repository.findByInvoiceIdOrderByCreatedAtDesc(invoiceId).stream()
                .map(TseSigningService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public TseTransactionResponse findByTxId(UUID txId) {
        return repository.findByTxId(txId).map(TseSigningService::toResponse)
                .orElseThrow(() -> new IllegalArgumentException("TSE transaction not found: " + txId));
    }

    /** Danh sách giao dịch cho admin, lọc theo trạng thái (PENDING để retry). */
    @Transactional(readOnly = true)
    public com.ttnails.booking_service.common.dto.PageResponse<TseTransactionResponse> list(
            String status, int page, int size) {
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(
                Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        var result = status != null && !status.isBlank()
                ? repository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase(), pageable)
                : repository.findAllByOrderByCreatedAtDesc(pageable);
        return com.ttnails.booking_service.common.dto.PageResponse.from(
                result.map(TseSigningService::toResponse));
    }

    // ==================== Receipt building ====================

    private static TseReceipt buildReceipt(TseReceiptType type, Invoice invoice,
                                           List<InvoiceLine> lines, List<Payment> payments) {
        Map<Integer, TseVatAmount> vatAmounts = new LinkedHashMap<>();
        BigDecimal tip = BigDecimal.ZERO;
        for (InvoiceLine line : lines) {
            if (line.getGrossAmount() == null) continue;
            if ("TIP".equals(line.getLineType())) {
                tip = tip.add(line.getGrossAmount());
                continue;
            }
            int rate = line.getTaxRate() != null
                    ? line.getTaxRate().setScale(0, RoundingMode.HALF_UP).intValue() : 0;
            TseVatAmount current = vatAmounts.getOrDefault(rate,
                    new TseVatAmount(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            vatAmounts.put(rate, new TseVatAmount(
                    current.gross().add(line.getGrossAmount()),
                    current.net().add(line.getNetAmount()),
                    current.vat().add(line.getVatAmount())));
        }
        // Tip không VAT: đưa vào nhóm 0% để tổng receipt khớp tổng payment.
        if (tip.signum() != 0) {
            TseVatAmount current = vatAmounts.getOrDefault(0,
                    new TseVatAmount(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            vatAmounts.put(0, new TseVatAmount(
                    current.gross().add(tip), current.net().add(tip), current.vat()));
        }

        Map<TsePaymentType, BigDecimal> paymentAmounts = new LinkedHashMap<>();
        BigDecimal nonCash = BigDecimal.ZERO;
        BigDecimal cash = BigDecimal.ZERO;
        for (Payment payment : payments) {
            if (PaymentMethod.CASH.name().equals(payment.getMethod())) {
                cash = cash.add(payment.getAmount());
            } else {
                nonCash = nonCash.add(payment.getAmount());
            }
        }
        if (cash.signum() != 0) paymentAmounts.put(TsePaymentType.CASH, cash);
        if (nonCash.signum() != 0) paymentAmounts.put(TsePaymentType.NON_CASH, nonCash);
        if (paymentAmounts.isEmpty()) {
            // Storno không có payment mới — dùng tổng âm của chứng từ.
            BigDecimal total = invoice.getGrossTotal() != null
                    ? invoice.getGrossTotal().add(invoice.getTipTotal() != null
                            ? invoice.getTipTotal() : BigDecimal.ZERO)
                    : BigDecimal.ZERO;
            paymentAmounts.put(TsePaymentType.NON_CASH, total);
        }
        return new TseReceipt(type, invoice.getCurrency() != null ? invoice.getCurrency() : "EUR",
                vatAmounts, paymentAmounts);
    }

    // ==================== State updates ====================

    private void apply(TseTransaction transaction, TseSignature signature, Invoice invoice) {
        LocalDateTime now = LocalDateTime.now();
        transaction.setStatus(signature.status().name());
        transaction.setTxNumber(signature.txNumber());
        transaction.setSerialNumber(signature.serialNumber());
        transaction.setSignatureAlgorithm(signature.signatureAlgorithm());
        transaction.setSignatureValue(signature.signatureValue());
        transaction.setSignatureCounter(signature.signatureCounter());
        transaction.setQrPayload(signature.qrPayload());
        transaction.setErrorCode(signature.errorCode());
        transaction.setErrorMessage(signature.errorMessage());
        transaction.setFinishedAt(signature.status() == TseTransactionStatus.SIGNED
                || signature.status() == TseTransactionStatus.SKIPPED ? now : null);
        transaction.setNextRetryAt(signature.status() == TseTransactionStatus.PENDING
                ? now.plusMinutes(RETRY_DELAY_MINUTES) : null);
        transaction.setUpdatedAt(now);
        repository.save(transaction);
        if (invoice != null) {
            invoice.setTseStatus(signature.status().name());
        }
    }

    private void applyFailure(TseTransaction transaction, TseTransactionStatus status,
                              String errorCode, String message) {
        LocalDateTime now = LocalDateTime.now();
        transaction.setStatus(status.name());
        transaction.setAttemptCount(transaction.getAttemptCount() + 1);
        transaction.setErrorCode(errorCode);
        transaction.setErrorMessage(truncate(message));
        transaction.setNextRetryAt(status == TseTransactionStatus.PENDING
                ? now.plusMinutes(RETRY_DELAY_MINUTES) : null);
        transaction.setUpdatedAt(now);
        repository.save(transaction);
    }

    // ==================== Serialization ====================

    private String serialize(TseReceipt receipt) {
        try {
            return objectMapper.writeValueAsString(receipt);
        } catch (Exception ex) {
            return null;
        }
    }

    private TseReceipt deserialize(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, TseReceipt.class);
        } catch (Exception ex) {
            return null;
        }
    }

    public static TseTransactionResponse toResponse(TseTransaction transaction) {
        return TseTransactionResponse.builder()
                .id(transaction.getId().toString())
                .txId(transaction.getTxId().toString())
                .invoiceId(transaction.getInvoiceId() != null
                        ? transaction.getInvoiceId().toString() : null)
                .receiptType(transaction.getReceiptType())
                .status(transaction.getStatus())
                .txNumber(transaction.getTxNumber())
                .serialNumber(transaction.getSerialNumber())
                .signatureAlgorithm(transaction.getSignatureAlgorithm())
                .signatureCounter(transaction.getSignatureCounter() != null
                        ? transaction.getSignatureCounter().toString() : null)
                .qrPayload(transaction.getQrPayload())
                .errorCode(transaction.getErrorCode())
                .errorMessage(transaction.getErrorMessage())
                .attemptCount(transaction.getAttemptCount())
                .startedAt(transaction.getStartedAt() != null
                        ? transaction.getStartedAt().format(DATE_TIME) : null)
                .finishedAt(transaction.getFinishedAt() != null
                        ? transaction.getFinishedAt().format(DATE_TIME) : null)
                .createdAt(transaction.getCreatedAt() != null
                        ? transaction.getCreatedAt().format(DATE_TIME) : null)
                .build();
    }

    private static String truncate(String value) {
        if (value == null) return null;
        return value.length() <= 500 ? value : value.substring(0, 500);
    }
}
