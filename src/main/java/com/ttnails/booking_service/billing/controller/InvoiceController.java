package com.ttnails.booking_service.billing.controller;

import com.ttnails.booking_service.billing.dto.CheckoutRequest;
import com.ttnails.booking_service.billing.dto.InvoiceResponse;
import com.ttnails.booking_service.billing.dto.StornoRequest;
import com.ttnails.booking_service.billing.pdf.PdfInvoiceRenderer;
import com.ttnails.booking_service.billing.service.InvoiceService;
import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.common.dto.PageResponse;
import com.ttnails.booking_service.idempotency.IdempotencyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Hoá đơn + checkout POS (S3-01/02/04/05/12).
 *
 * <p>Checkout idempotent qua header {@code Idempotency-Key}: retry với cùng key
 * trả lại hoá đơn cũ thay vì tạo trùng. PDF dùng renderer nội bộ, đủ §14 UStG.</p>
 */
@RestController
@RequestMapping("/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final IdempotencyService idempotencyService;
    private final PdfInvoiceRenderer pdfInvoiceRenderer;

    @PostMapping("/checkout")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<InvoiceResponse> checkout(
            @Valid @RequestBody CheckoutRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt) {
        InvoiceResponse response = idempotencyService.execute("invoice-checkout", idempotencyKey,
                request, InvoiceResponse.class, () -> invoiceService.checkout(request, jwt));
        return ApiResponse.success(201, "Rechnung erstellt", response);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<PageResponse<InvoiceResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long bookingId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String invoiceNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(200, "Success",
                invoiceService.list(status, bookingId, from, to, invoiceNumber, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<InvoiceResponse> get(@PathVariable UUID id) {
        return ApiResponse.success(200, "Success", invoiceService.get(id));
    }

    @GetMapping("/booking/{bookingId}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST')")
    public ApiResponse<List<InvoiceResponse>> byBooking(@PathVariable Long bookingId) {
        return ApiResponse.success(200, "Success", invoiceService.byBooking(bookingId));
    }

    @PostMapping("/{id}/storno")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ApiResponse<InvoiceResponse> storno(@PathVariable UUID id,
                                               @Valid @RequestBody StornoRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(200, "Stornorechnung erstellt",
                invoiceService.storno(id, request.getReason(), jwt));
    }

    /** PDF hoá đơn — trả file nhị phân, không bọc envelope. */
    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','RECEPTIONIST','USER')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        InvoiceResponse invoice = invoiceService.get(id);
        byte[] pdf = pdfInvoiceRenderer.render(invoice);
        String filename = "rechnung-" + invoice.getInvoiceNumber() + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(pdf);
    }
}
