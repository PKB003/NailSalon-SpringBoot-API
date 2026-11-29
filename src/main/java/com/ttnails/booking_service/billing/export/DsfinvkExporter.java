package com.ttnails.booking_service.billing.export;

import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.service.ReportService;
import com.ttnails.booking_service.tse.entity.TseTransaction;
import com.ttnails.booking_service.tse.repository.TseTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Xuất gói DSFinV-K (S3-11) — <b>DRAFT</b>.
 *
 * <p>Định dạng thật của DSFinV-K do BMF quy định theo phiên bản (hiện hành 2.3/2.4)
 * và phải đối chiếu với Steuerberater + fiskaly trước khi nộp. Gói dưới đây chứa
 * đủ dữ liệu cốt lõi (transactions/lines/tse/master) ở dạng CSV UTF-8 trong ZIP,
 * đánh dấu rõ là DRAFT, <b>không được dùng để nộp cơ quan thuế</b> khi chưa review.</p>
 */
@Component
@RequiredArgsConstructor
public class DsfinvkExporter {

    private final ReportService reportService;
    private final TseTransactionRepository tseTransactionRepository;

    public byte[] export(int year, int month) {
        List<Invoice> invoices = reportService.invoicesFor(year, month);
        Map<UUID, List<InvoiceLine>> lines = reportService.linesFor(invoices);
        Map<UUID, List<TseTransaction>> tseByInvoice = new LinkedHashMap<>();
        if (!invoices.isEmpty()) {
            tseTransactionRepository.findByInvoiceIdInOrderByCreatedAtAsc(
                            invoices.stream().map(Invoice::getId).toList())
                    .forEach(tx -> tseByInvoice.computeIfAbsent(tx.getInvoiceId(),
                            id -> new java.util.ArrayList<>()).add(tx));
        }

        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            put(zip, "README.txt", readme(year, month));
            put(zip, "index.csv", index(year, month, invoices));
            put(zip, "transactions.csv", transactions(invoices));
            put(zip, "lines.csv", lines(lines));
            put(zip, "tse.csv", tse(tseByInvoice));
            put(zip, "master.csv", master());
            zip.finish();
            return bytes.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot build DSFinV-K export", ex);
        }
    }

    private static String readme(int year, int month) {
        return """
                DSFinV-K EXPORT — DRAFT
                =======================
                Zeitraum: %02d/%d
                Erstellt: %s

                ACHTUNG: Dieses Paket ist ein interner Entwurf. Es entspricht noch nicht
                der finalen BMF-DSFinV-K-Spezifikation (Version und Spalten sind mit dem
                Steuerberater abzustimmen) und darf NICHT ungeprüft an die Finanzverwaltung
                übermittelt werden.

                Enthaltene Dateien:
                  index.csv        - Metadaten und Kontrollsummen
                  transactions.csv - Rechnungskopf (BON)
                  lines.csv        - Rechnungspositionen
                  tse.csv          - TSE-Transaktionen inkl. Signatur
                  master.csv       - Stammdaten (Kasse, Filiale)
                """.formatted(month, year, LocalDateTime.now());
    }

    private static String index(int year, int month, List<Invoice> invoices) {
        StringBuilder sb = new StringBuilder("name;value\n");
        row(sb, "format", "DSFinV-K-DRAFT");
        row(sb, "period", String.format("%02d/%d", month, year));
        row(sb, "generated_at", LocalDateTime.now().toString());
        row(sb, "invoice_count", String.valueOf(invoices.size()));
        row(sb, "note", "DRAFT - not for submission");
        return sb.toString();
    }

    private static String transactions(List<Invoice> invoices) {
        StringBuilder sb = new StringBuilder(
                "invoice_number;issued_at;service_date;status;tax_mode;tax_rate;"
                        + "net_total;vat_total;gross_total;tip_total;amount_due;paid_total;refunded_total;"
                        + "storno_of;tse_tx_id;buyer_name\n");
        for (Invoice invoice : invoices) {
            sb.append(csv(invoice.getInvoiceNumber())).append(';')
                    .append(csv(invoice.getIssuedAt() != null ? invoice.getIssuedAt().toString() : null)).append(';')
                    .append(csv(invoice.getServiceDate() != null ? invoice.getServiceDate().toString() : null)).append(';')
                    .append(csv(invoice.getStatus())).append(';')
                    .append(csv(invoice.getTaxMode())).append(';')
                    .append(invoice.getTaxRate()).append(';')
                    .append(invoice.getNetTotal()).append(';')
                    .append(invoice.getVatTotal()).append(';')
                    .append(invoice.getGrossTotal()).append(';')
                    .append(invoice.getTipTotal()).append(';')
                    .append(invoice.getAmountDue()).append(';')
                    .append(invoice.getPaidTotal()).append(';')
                    .append(invoice.getRefundedTotal()).append(';')
                    .append(csv(invoice.getStornoOfInvoiceId() != null
                            ? invoice.getStornoOfInvoiceId().toString() : null)).append(';')
                    .append(csv(invoice.getTseTxId() != null ? invoice.getTseTxId().toString() : null)).append(';')
                    .append(csv(invoice.getBuyerName())).append('\n');
        }
        return sb.toString();
    }

    private static String lines(Map<UUID, List<InvoiceLine>> lines) {
        StringBuilder sb = new StringBuilder(
                "invoice_id;position;line_type;description;quantity;tax_rate;tax_code;"
                        + "revenue_account;net;vat;gross;staff_id;staff_name;commission\n");
        lines.forEach((invoiceId, items) -> items.forEach(line -> sb
                .append(csv(invoiceId.toString())).append(';')
                .append(line.getPosition()).append(';')
                .append(csv(line.getLineType())).append(';')
                .append(csv(line.getDescription())).append(';')
                .append(line.getQuantity()).append(';')
                .append(line.getTaxRate()).append(';')
                .append(csv(line.getTaxCode())).append(';')
                .append(csv(line.getRevenueAccount())).append(';')
                .append(line.getNetAmount()).append(';')
                .append(line.getVatAmount()).append(';')
                .append(line.getGrossAmount()).append(';')
                .append(line.getStaffId() != null ? line.getStaffId() : "").append(';')
                .append(csv(line.getStaffName())).append(';')
                .append(line.getCommissionAmount() != null ? line.getCommissionAmount() : "")
                .append('\n')));
        return sb.toString();
    }

    private static String tse(Map<UUID, List<TseTransaction>> tseByInvoice) {
        StringBuilder sb = new StringBuilder(
                "invoice_id;tx_id;tx_number;serial_number;receipt_type;status;"
                        + "signature_algorithm;signature_counter;qr_payload;error_code\n");
        tseByInvoice.forEach((invoiceId, list) -> list.forEach(tx -> sb
                .append(csv(invoiceId.toString())).append(';')
                .append(csv(tx.getTxId().toString())).append(';')
                .append(csv(tx.getTxNumber())).append(';')
                .append(csv(tx.getSerialNumber())).append(';')
                .append(csv(tx.getReceiptType())).append(';')
                .append(csv(tx.getStatus())).append(';')
                .append(csv(tx.getSignatureAlgorithm())).append(';')
                .append(tx.getSignatureCounter() != null ? tx.getSignatureCounter() : "").append(';')
                .append(csv(tx.getQrPayload())).append(';')
                .append(csv(tx.getErrorCode())).append('\n')));
        return sb.toString();
    }

    private static String master() {
        return """
                kasse_id;branch;timezone;currency;format
                TT-Nails-01;TT Nails;Europe/Berlin;EUR;DSFinV-K-DRAFT
                """;
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zip.putNextEntry(entry);
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void row(StringBuilder sb, String key, String value) {
        sb.append(csv(key)).append(';').append(csv(value)).append('\n');
    }

    /** CSV field escaping — bọc ngoặc kép, nhân đôi ngoặc kép bên trong. */
    private static String csv(String value) {
        if (value == null) return "";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
