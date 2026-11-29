package com.ttnails.booking_service.billing.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Bộ đếm số tuần tự theo (branch, year, prefix). Luôn được đọc bằng
 * {@code SELECT ... FOR UPDATE} để 20 thread không cấp trùng số (S3-05).
 */
@Entity
@Table(name = "invoice_sequence",
        uniqueConstraints = @UniqueConstraint(name = "uk_invoice_sequence",
                columnNames = {"branch_id", "sequence_year", "prefix"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceSequence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "sequence_year", nullable = false)
    private int sequenceYear;

    @Column(nullable = false, length = 16)
    private String prefix;

    @Column(name = "next_number", nullable = false)
    private long nextNumber;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
