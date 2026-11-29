package com.ttnails.booking_service.tse.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Giao dịch TSE append-only (GoBD, KassenSichV) — xem docs/tse/tse-design.md §4.
 *
 * <p>Không xoá bản ghi. Chỉ cập nhật trạng thái/signature/retry. {@code txId} là
 * idempotency key phía fiskaly và không bao giờ đổi khi retry cùng giao dịch.</p>
 */
@Entity
@Table(name = "tse_transaction")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TseTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "storno_of_invoice_id")
    private UUID stornoOfInvoiceId;

    @Column(name = "tx_id", nullable = false, unique = true)
    private UUID txId;

    @Column(name = "tx_number", length = 64)
    private String txNumber;

    @Column(name = "tss_id", length = 64)
    private String tssId;

    @Column(name = "client_id", length = 64)
    private String clientId;

    @Column(name = "serial_number", length = 64)
    private String serialNumber;

    /** RECEIPT | CANCELLATION */
    @Column(name = "receipt_type", nullable = false, length = 32)
    private String receiptType;

    /** Snapshot ngắn gọn gửi TSE — không chứa PII khách. */
    @Column(name = "receipt_json", columnDefinition = "LONGTEXT")
    private String receiptJson;

    @Column(name = "signature_algorithm", length = 64)
    private String signatureAlgorithm;

    @Column(name = "signature_value", length = 2048)
    private String signatureValue;

    @Column(name = "signature_counter")
    private Long signatureCounter;

    @Column(name = "qr_payload", columnDefinition = "TEXT")
    private String qrPayload;

    /** PENDING | SIGNED | FAILED | SKIPPED */
    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", length = 512)
    private String errorMessage;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
