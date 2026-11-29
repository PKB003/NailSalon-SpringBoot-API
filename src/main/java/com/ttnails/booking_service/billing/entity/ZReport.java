package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** Z-report chốt ca — bất biến sau khi tạo. */
@Entity
@Table(name = "z_report")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ZReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "cash_session_id", nullable = false)
    private UUID cashSessionId;

    @Column(name = "report_number", nullable = false, unique = true, length = 32)
    private String reportNumber;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "invoice_count", nullable = false)
    private int invoiceCount;

    @Column(name = "net_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal netTotal;

    @Column(name = "vat_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "gross_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal grossTotal;

    @Column(name = "tip_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal tipTotal;

    @Column(name = "cash_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal cashTotal;

    @Column(name = "card_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal cardTotal;

    @Column(name = "bank_transfer_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal bankTransferTotal;

    @Column(name = "refund_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal refundTotal;

    @Column(name = "cash_expected", nullable = false, precision = 10, scale = 2)
    private BigDecimal cashExpected;

    @Column(name = "cash_counted", nullable = false, precision = 10, scale = 2)
    private BigDecimal cashCounted;

    @Column(name = "cash_difference", nullable = false, precision = 10, scale = 2)
    private BigDecimal cashDifference;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
