package com.ttnails.booking_service.billing.pdf;

import com.ttnails.booking_service.billing.dto.InvoiceLineResponse;
import com.ttnails.booking_service.billing.dto.InvoiceResponse;
import com.ttnails.booking_service.billing.dto.PaymentResponse;
import com.ttnails.booking_service.billing.dto.TipAllocationResponse;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Render PDF hoá đơn theo §14 UStG (S3-12) — không dùng thư viện ngoài.
 *
 * <p>PDF 1.4, font Helvetica/WinAnsi nên hiển thị đúng tiếng Đức (ä/ö/ü/ß/§).
 * Nội dung gồm đầy đủ Pflichtangaben: tên/địa chỉ người bán, số thuế, số hoá đơn,
 * ngày, mô tả + số lượng, đơn giá, net/VAT/gross theo từng dòng, tổng, ghi chú §19,
 * thông tin thanh toán và dữ liệu TSE (tx number/serial/signature/QR payload).</p>
 */
@Component
public class PdfInvoiceRenderer {

    private static final Charset WIN_ANSI = Charset.forName("windows-1252");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private static final float PAGE_WIDTH = 595f;
    private static final float PAGE_HEIGHT = 842f;
    private static final float MARGIN = 45f;
    private static final float LINE_HEIGHT = 13f;
    private static final int MAX_CHARS = 95;

    public byte[] render(InvoiceResponse invoice) {
        List<String> lines = buildLines(invoice);
        List<List<String>> pages = paginate(lines);

        List<String> objects = new ArrayList<>();
        // 1 catalog, 2 pages, 3 font regular, 4 font bold, then page/content pairs
        int pageCount = pages.size();
        int firstPageObject = 5;
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) {
            if (i > 0) kids.append(' ');
            kids.append(firstPageObject + i * 2).append(" 0 R");
        }
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");
        objects.add("<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");

        for (int i = 0; i < pageCount; i++) {
            int pageObject = firstPageObject + i * 2;
            int contentObject = pageObject + 1;
            objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + (int) PAGE_WIDTH + " "
                    + (int) PAGE_HEIGHT + "] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> "
                    + "/Contents " + contentObject + " 0 R >>");
            String content = renderPage(pages.get(i), i + 1, pageCount);
            byte[] stream = content.getBytes(WIN_ANSI);
            objects.add("<< /Length " + stream.length + " >>\nstream\n" + content + "\nendstream");
        }
        return assemble(objects);
    }

    // ==================== Content ====================

    private List<String> buildLines(InvoiceResponse invoice) {
        List<String> out = new ArrayList<>();
        boolean stornoDoc = invoice.getStornoOfInvoiceId() != null;

        if (stornoDoc) {
            out.add("[B]STORNORECHNUNG");
        } else {
            out.add("[B]RECHNUNG");
        }
        out.add("[B]" + nvl(invoice.getInvoiceNumber()));
        out.add("");

        out.add("[B]" + nvl(invoice.getSellerName()));
        wrap(invoice.getSellerAddress()).forEach(out::add);
        if (notBlank(invoice.getSellerTaxNumber())) {
            out.add("Steuernummer: " + invoice.getSellerTaxNumber());
        }
        if (notBlank(invoice.getSellerVatId())) {
            out.add("USt-IdNr.: " + invoice.getSellerVatId());
        }
        out.add("");

        out.add("[B]Rechnungsempfänger");
        if (notBlank(invoice.getBuyerName())) out.add(invoice.getBuyerName());
        wrap(invoice.getBuyerAddress()).forEach(out::add);
        if (notBlank(invoice.getBuyerEmail())) out.add(invoice.getBuyerEmail());
        if (!notBlank(invoice.getBuyerName()) && !notBlank(invoice.getBuyerAddress())) {
            out.add("Laufkundschaft");
        }
        out.add("");

        out.add("Rechnungsnummer: " + nvl(invoice.getInvoiceNumber()));
        out.add("Rechnungsdatum: " + formatDateTime(invoice.getIssuedAt()));
        out.add("Leistungsdatum: " + formatDate(invoice.getServiceDate()));
        if (invoice.getBookingId() != null) {
            out.add("Termin: #" + invoice.getBookingId());
        }
        if (stornoDoc) {
            out.add("Storno zu Rechnung: " + nvl(invoice.getStornoOfInvoiceId()));
            if (notBlank(invoice.getStornoReason())) {
                out.add("Grund: " + invoice.getStornoReason());
            }
        }
        out.add("");

        out.add("[B]Positionen");
        out.add(pad("Pos", 4) + pad("Bezeichnung", 40) + pad("Menge", 6)
                + pad("Netto", 12) + pad("USt", 7) + pad("Brutto", 12));
        out.add("-".repeat(MAX_CHARS));
        for (InvoiceLineResponse line : safe(invoice.getLines())) {
            String description = nvl(line.getDescription());
            String qty = String.valueOf(line.getQuantity());
            String net = money(line.getNetAmount());
            String rate = rate(line.getTaxRate());
            String gross = money(line.getGrossAmount());
            out.add(pad(String.valueOf(line.getPosition()), 4)
                    + pad(truncate(description, 38), 40)
                    + pad(qty, 6) + pad(net, 12) + pad(rate, 7) + pad(gross, 12));
            if (line.getDiscountShare() != null && line.getDiscountShare().signum() > 0) {
                out.add("     Rabatt: -" + money(line.getDiscountShare()));
            }
        }
        out.add("");

        out.add("[B]Summen");
        out.add(row("Nettobetrag", invoice.getNetTotal()));
        if (invoice.getDiscountTotal() != null && invoice.getDiscountTotal().signum() > 0) {
            out.add(row("Rabatt", invoice.getDiscountTotal().negate()));
        }
        BigDecimal rate = invoice.getTaxRate();
        out.add(row("Umsatzsteuer " + rate(rate), invoice.getVatTotal()));
        out.add(row("Bruttobetrag", invoice.getGrossTotal()));
        if (invoice.getTipTotal() != null && invoice.getTipTotal().signum() > 0) {
            out.add(row("Trinkgeld (ohne USt)", invoice.getTipTotal()));
        }
        out.add("[B]" + row("Zu zahlen", invoice.getAmountDue()));
        if (invoice.getPaidTotal() != null && invoice.getPaidTotal().signum() > 0) {
            out.add(row("Bezahlt", invoice.getPaidTotal()));
        }
        if (invoice.getRefundedTotal() != null && invoice.getRefundedTotal().signum() > 0) {
            out.add(row("Erstattet", invoice.getRefundedTotal()));
        }
        out.add("");

        if (notBlank(invoice.getSmallBusinessNote())) {
            out.add(invoice.getSmallBusinessNote());
            out.add("");
        }

        if (!safe(invoice.getPayments()).isEmpty()) {
            out.add("[B]Zahlungsart");
            for (PaymentResponse payment : invoice.getPayments()) {
                out.add("- " + nvl(payment.getMethod()) + ": " + money(payment.getAmount())
                        + (notBlank(payment.getReference()) ? " (" + payment.getReference() + ")" : ""));
            }
            out.add("");
        }

        if (!safe(invoice.getTips()).isEmpty()) {
            out.add("[B]Trinkgeldverteilung");
            for (TipAllocationResponse tip : invoice.getTips()) {
                out.add("- " + nvl(tip.getStaffName()) + " (" + nvl(tip.getKind()) + "): "
                        + money(tip.getAmount()));
            }
            out.add("");
        }

        if (notBlank(invoice.getTseTxId())) {
            out.add("[B]TSE-Daten (KassenSichV)");
            out.add("Transaktion: " + invoice.getTseTxId());
            if (notBlank(invoice.getTseTxNumber())) out.add("TSE-Nummer: " + invoice.getTseTxNumber());
            if (notBlank(invoice.getTseSerialNumber())) out.add("Seriennr.: " + invoice.getTseSerialNumber());
            out.add("Status: " + nvl(invoice.getTseStatus()));
            if (notBlank(invoice.getTseQrPayload())) {
                out.add("QR-Inhalt:");
                wrap(invoice.getTseQrPayload()).forEach(out::add);
            }
            out.add("");
        }

        if (notBlank(invoice.getNote())) {
            out.add("[B]Hinweis");
            wrap(invoice.getNote()).forEach(out::add);
        }
        return out;
    }

    private List<List<String>> paginate(List<String> lines) {
        int linesPerPage = (int) ((PAGE_HEIGHT - 2 * MARGIN - 30) / LINE_HEIGHT);
        List<List<String>> pages = new ArrayList<>();
        for (int start = 0; start < lines.size(); start += linesPerPage) {
            pages.add(lines.subList(start, Math.min(start + linesPerPage, lines.size())));
        }
        if (pages.isEmpty()) pages.add(List.of());
        return pages;
    }

    private String renderPage(List<String> lines, int page, int total) {
        StringBuilder content = new StringBuilder();
        float y = PAGE_HEIGHT - MARGIN;
        for (String line : lines) {
            boolean bold = line.startsWith("[B]");
            String text = bold ? line.substring(3) : line;
            float size = bold ? 10.5f : 9.5f;
            content.append("BT /").append(bold ? "F2" : "F1").append(' ').append(size)
                    .append(" Tf ").append(fmt(MARGIN)).append(' ').append(fmt(y))
                    .append(" Td (").append(escape(text)).append(") Tj ET\n");
            y -= LINE_HEIGHT;
        }
        content.append("BT /F1 8 Tf ").append(fmt(MARGIN)).append(' ').append(fmt(MARGIN - 12))
                .append(" Td (Seite ").append(page).append(" von ").append(total)
                .append(" - TT Nails POS) Tj ET\n");
        return content.toString();
    }

    // ==================== PDF assembly ====================

    private byte[] assemble(List<String> objects) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write("%PDF-1.4\n".getBytes(WIN_ANSI));
            out.write(new byte[]{(byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});

            int[] offsets = new int[objects.size() + 1];
            for (int i = 0; i < objects.size(); i++) {
                offsets[i + 1] = out.size();
                out.write((i + 1 + " 0 obj\n").getBytes(WIN_ANSI));
                out.write(objects.get(i).getBytes(WIN_ANSI));
                out.write("\nendobj\n".getBytes(WIN_ANSI));
            }

            int xrefOffset = out.size();
            StringBuilder xref = new StringBuilder();
            xref.append("xref\n0 ").append(objects.size() + 1).append('\n');
            xref.append("0000000000 65535 f \n");
            for (int i = 1; i <= objects.size(); i++) {
                xref.append(String.format("%010d 00000 n \n", offsets[i]));
            }
            xref.append("trailer\n<< /Size ").append(objects.size() + 1)
                    .append(" /Root 1 0 R >>\nstartxref\n").append(xrefOffset)
                    .append("\n%%EOF\n");
            out.write(xref.toString().getBytes(WIN_ANSI));
            return out.toByteArray();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot render invoice PDF", ex);
        }
    }

    // ==================== Formatting ====================

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
                .replace("\r", "").replace("\n", " ");
    }

    private static String fmt(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private static String pad(String value, int width) {
        String v = value != null ? value : "";
        if (v.length() >= width) return v.substring(0, width);
        return v + " ".repeat(width - v.length());
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, Math.max(max - 1, 0)) + "…";
    }

    private List<String> wrap(String value) {
        List<String> result = new ArrayList<>();
        if (!notBlank(value)) return result;
        for (String paragraph : value.split("\\R")) {
            String remaining = paragraph;
            while (remaining.length() > MAX_CHARS) {
                int cut = remaining.lastIndexOf(' ', MAX_CHARS);
                if (cut <= 0) cut = MAX_CHARS;
                result.add(remaining.substring(0, cut));
                remaining = remaining.substring(cut).trim();
            }
            if (!remaining.isBlank()) result.add(remaining);
        }
        return result;
    }

    private static String row(String label, BigDecimal value) {
        return pad(label, 28) + pad(money(value), 16);
    }

    private static String money(BigDecimal value) {
        return value != null ? String.format(java.util.Locale.GERMANY, "%,.2f", value) + " EUR" : "0,00 EUR";
    }

    private static String rate(BigDecimal value) {
        return value != null ? String.format(java.util.Locale.GERMANY, "%.0f%%", value) : "0%";
    }

    private static String formatDateTime(String value) {
        if (!notBlank(value)) return "-";
        try {
            return LocalDateTime.parse(value).format(DATE_TIME);
        } catch (RuntimeException ex) {
            return value;
        }
    }

    private static String formatDate(String value) {
        if (!notBlank(value)) return "-";
        try {
            return java.time.LocalDate.parse(value).format(DATE);
        } catch (RuntimeException ex) {
            return value;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nvl(String value) {
        return value != null ? value : "";
    }

    private static <T> List<T> safe(List<T> value) {
        return value != null ? value : List.of();
    }
}
