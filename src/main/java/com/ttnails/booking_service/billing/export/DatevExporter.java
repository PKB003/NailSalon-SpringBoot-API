package com.ttnails.booking_service.billing.export;

import com.ttnails.booking_service.billing.config.BillingProperties;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.model.PaymentMethod;
import com.ttnails.booking_service.billing.repository.PaymentRepository;
import com.ttnails.booking_service.billing.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Xuất bút toán DATEV cho Steuerberater (S3-08) — <b>DRAFT</b>.
 *
 * <p>Định dạng: CSV phân cách {@code ;}, mã hoá CP1252, CRLF — theo thói quen
 * DATEV-Import. Header/format chưa được Steuerberater xác nhận; phải đối chiếu
 * trước khi gửi thật. Mỗi hoá đơn tạo 1 bút toán doanh thu; hoá đơn Storno có số âm.
 * Tip không hạch toán vào doanh thu (D15) nên được bỏ qua.</p>
 */
@Component
@RequiredArgsConstructor
public class DatevExporter {

    private static final Charset CP1252 = Charset.forName("windows-1252");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("ddMMyy");

    private final ReportService reportService;
    private final PaymentRepository paymentRepository;
    private final BillingProperties properties;

    /** Trả file CSV CP1252. */
    public byte[] export(int year, int month) {
        List<Invoice> invoices = reportService.invoicesFor(year, month);
        Map<UUID, List<InvoiceLine>> lines = reportService.linesFor(invoices);

        StringBuilder csv = new StringBuilder();
        line(csv, "\"EXTF\";700;21;\"Buchungsstapel\";3;"
                + "\"" + month + "/" + year + "\";"
                + "\"TT Nails\";"
                + "\"" + properties.getDatevConsultantNumber() + "\";"
                + "\"" + properties.getDatevClientNumber() + "\";"
                + "\"" + String.format("%02d", month) + "\";"
                + "\"EUR\";"
                + "\"DRAFT - nicht geprüft\";"
                + "\"" + String.format("%02d%02d", year, month) + "\";"
                + "\"1\";\"0\";\"0\";\"0\";"
                + "\"TT Nails\";"
                + "\"" + properties.getSellerAddress() + "\";"
                + "\"" + properties.getSellerTaxNumber() + "\"");

        line(csv, "\"Umsatz (ohne Soll/Haben-Kz)\";\"Soll/Haben-Kennzeichen\";"
                + "\"WKZ Umsatz\";\"Konto\";\"Gegenkonto (ohne BU-Schlüssel)\";"
                + "\"BU-Schlüssel\";\"Belegdatum\";\"Belegfeld 1\";\"Buchungstext\"");

        for (Invoice invoice : invoices) {
            if (invoice.getStornoOfInvoiceId() == null && "STORNO".equals(invoice.getStatus())
                    && invoice.getNetTotal() != null && invoice.getNetTotal().signum() > 0) {
                // Hoá đơn gốc đã bị storno: chứng từ storno (số âm) đã triệt tiêu.
                continue;
            }
            BigDecimal revenue = invoice.getNetTotal() != null ? invoice.getNetTotal() : BigDecimal.ZERO;
            if (revenue.signum() == 0) {
                continue;
            }
            boolean cash = isCash(invoice);
            String contra = cash ? properties.getDatevCashAccount() : properties.getDatevBankAccount();
            String debitCredit = revenue.signum() >= 0 ? "S" : "H";
            String account = revenue.signum() >= 0
                    ? properties.getDatevRevenueAccount() : contra;
            String contraAccount = revenue.signum() >= 0
                    ? contra : properties.getDatevRevenueAccount();
            String bu = invoice.getTaxRate() != null && invoice.getTaxRate().signum() > 0
                    ? "19" : "0";

            line(csv, "\"" + revenue.abs().toPlainString() + "\";"
                    + "\"" + debitCredit + "\";\"EUR\";"
                    + "\"" + account + "\";\"" + contraAccount + "\";"
                    + "\"" + bu + "\";"
                    + "\"" + invoice.getIssuedAt().format(DATE) + "\";"
                    + "\"" + invoice.getInvoiceNumber() + "\";"
                    + "\"Rechnung " + invoice.getInvoiceNumber() + " " + invoice.getServiceDate() + "\"");
        }
        return csv.toString().getBytes(CP1252);
    }

    private boolean isCash(Invoice invoice) {
        return paymentRepository.findByInvoiceIdOrderByPaidAtAsc(invoice.getId()).stream()
                .anyMatch(p -> PaymentMethod.CASH.name().equals(p.getMethod()));
    }

    private static void line(StringBuilder csv, String value) {
        csv.append(value).append("\r\n");
    }
}
