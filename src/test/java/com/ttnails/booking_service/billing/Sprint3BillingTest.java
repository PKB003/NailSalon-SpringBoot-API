package com.ttnails.booking_service.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ttnails.booking_service.billing.dto.InvoiceResponse;
import com.ttnails.booking_service.billing.entity.TaxConfig;
import com.ttnails.booking_service.billing.model.TaxMode;
import com.ttnails.booking_service.billing.repository.DepositRepository;
import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.billing.repository.TaxConfigRepository;
import com.ttnails.booking_service.billing.service.InvoiceNumberService;
import com.ttnails.booking_service.billing.service.TaxService;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.common.enums.Role;
import com.ttnails.booking_service.services.entity.Service;
import com.ttnails.booking_service.services.repository.ServiceRepository;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import com.ttnails.booking_service.support.TestSupport;
import com.ttnails.booking_service.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sprint 3 — POS checkout, split payment, idempotency, hoá đơn, Storno, tip,
 * Z-report, báo cáo VAT/commission, DATEV/DSFinV-K, deposit và PDF.
 *
 * <p>Mỗi test tạo booking trực tiếp qua repository (không phụ thuộc slot) để dữ liệu
 * kế toán xác định; mọi response đọc bằng {@code getContentAsByteArray()}.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class Sprint3BillingTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper mapper;
    @Autowired ServiceRepository serviceRepository;
    @Autowired StaffRepository staffRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired DepositRepository depositRepository;
    @Autowired TaxConfigRepository taxConfigRepository;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired InvoiceNumberService invoiceNumberService;
    @Autowired com.ttnails.booking_service.billing.service.InvoiceSequenceInitializer sequenceInitializer;
    @Autowired PlatformTransactionManager transactionManager;

    String adminToken;
    Service service;
    Staff staff;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = TestSupport.adminToken(mockMvc, mapper);
        TestSupport.userTokenWithRole(mockMvc, mapper, userRepository, passwordEncoder,
                "s3.reception@test.de", Role.RECEPTIONIST);
        service = serviceRepository.findByName("Maniküre").orElseThrow();
        staff = staffRepository.findByActiveTrueOrderByIdAsc().get(0);
        restoreSmallBusiness();
    }

    // ==================== Checkout + split ====================

    @Test
    void checkoutSplitsPaymentAndIssuesInvoice() throws Exception {
        Booking booking = newBooking(new BigDecimal("55.00"));

        MvcResult result = mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(booking.getId(), new BigDecimal("5.00"),
                                "[{\"method\":\"CASH\",\"amount\":30.00},"
                                        + "{\"method\":\"CARD\",\"amount\":30.00}]")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.status").value("ISSUED"))
                .andExpect(jsonPath("$.data.amountDue").value(60.00))
                .andExpect(jsonPath("$.data.payments.length()").value(2))
                .andExpect(jsonPath("$.data.lines.length()").value(2))
                .andReturn();

        JsonNode data = body(result).get("data");
        String number = data.get("invoiceNumber").asText();
        assertThat(number).startsWith("RE-").contains(String.valueOf(LocalDate.now().getYear()));

        Booking reloaded = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(invoiceRepository.findByBookingIdOrderByIssuedAtDesc(booking.getId())).hasSize(1);
    }

    @Test
    void checkoutRejectsPaymentSplitMismatch() throws Exception {
        Booking booking = newBooking(new BigDecimal("55.00"));

        mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(booking.getId(), BigDecimal.ZERO,
                                "[{\"method\":\"CASH\",\"amount\":50.00}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_SPLIT_MISMATCH"));
    }

    @Test
    void checkoutIsIdempotentWithSameKey() throws Exception {
        Booking booking = newBooking(new BigDecimal("30.00"));
        String key = UUID.randomUUID().toString();
        String body = checkoutBody(booking.getId(), BigDecimal.ZERO,
                "[{\"method\":\"CARD\",\"amount\":30.00}]");

        String first = invoiceId(post("/invoices/checkout")
                .header("Authorization", "Bearer " + adminToken)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
        String second = invoiceId(post("/invoices/checkout")
                .header("Authorization", "Bearer " + adminToken)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));

        assertThat(second).isEqualTo(first);
        assertThat(invoiceRepository.findByBookingIdOrderByIssuedAtDesc(booking.getId())).hasSize(1);
    }

    @Test
    void checkoutRejectsTipDistributionMismatch() throws Exception {
        Booking booking = newBooking(new BigDecimal("30.00"));
        String json = "{\"bookingId\":" + booking.getId() + ",\"tipAmount\":10.00,"
                + "\"tipDistribution\":[{\"staffId\":" + staff.getId() + ",\"amount\":5.00}],"
                + "\"payments\":[{\"method\":\"CASH\",\"amount\":40.00}]}";

        mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("TIP_DISTRIBUTION_MISMATCH"));
    }

    // ==================== Tip + refund + storno ====================

    @Test
    void tipIsSplitEightyTwentyAndExcludedFromVat() throws Exception {
        Booking booking = newBooking(new BigDecimal("50.00"));
        JsonNode invoice = checkoutAndGet(booking.getId(), new BigDecimal("10.00"),
                "[{\"method\":\"CASH\",\"amount\":60.00}]");

        JsonNode tips = invoice.get("tips");
        assertThat(tips.size()).isEqualTo(2);
        BigDecimal staffTip = BigDecimal.ZERO;
        BigDecimal houseTip = BigDecimal.ZERO;
        for (JsonNode tip : tips) {
            if ("HOUSE".equals(tip.get("kind").asText())) {
                houseTip = tip.get("amount").decimalValue();
            } else {
                staffTip = staffTip.add(tip.get("amount").decimalValue());
            }
        }
        assertThat(staffTip).isEqualByComparingTo("8.00");
        assertThat(houseTip).isEqualByComparingTo("2.00");
        assertThat(invoice.get("vatTotal").decimalValue()).isEqualByComparingTo("0.00");
    }

    @Test
    void refundUpdatesPaymentAndInvoiceStatus() throws Exception {
        Booking booking = newBooking(new BigDecimal("55.00"));
        JsonNode invoice = checkoutAndGet(booking.getId(), BigDecimal.ZERO,
                "[{\"method\":\"CASH\",\"amount\":30.00},{\"method\":\"CARD\",\"amount\":25.00}]");
        String paymentId = invoice.get("payments").get(0).get("id").asText();

        mockMvc.perform(post("/payments/" + paymentId + "/refund")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10.00,\"reason\":\"Kulanz\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.data.refundedTotal").value(10.00));
    }

    @Test
    void stornoCreatesNegativeDocumentAndRefundsOriginal() throws Exception {
        Booking booking = newBooking(new BigDecimal("40.00"));
        JsonNode invoice = checkoutAndGet(booking.getId(), BigDecimal.ZERO,
                "[{\"method\":\"CASH\",\"amount\":40.00}]");
        String invoiceId = invoice.get("id").asText();

        MvcResult result = mockMvc.perform(post("/invoices/" + invoiceId + "/storno")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Falsche Rechnung\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("STORNO"))
                .andExpect(jsonPath("$.data.stornoOfInvoiceId").value(invoiceId))
                .andExpect(jsonPath("$.data.grossTotal").value(-40.00))
                .andReturn();
        JsonNode storno = body(result).get("data");
        assertThat(storno.get("invoiceNumber").asText())
                .isNotEqualTo(invoice.get("invoiceNumber").asText());

        mockMvc.perform(get("/invoices/" + invoiceId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("STORNO"));
    }

    // ==================== Cash session / Z-report ====================

    @Test
    void closingCashSessionCreatesZReport() throws Exception {
        Booking booking = newBooking(new BigDecimal("20.00"));
        checkoutAndGet(booking.getId(), BigDecimal.ZERO,
                "[{\"method\":\"CASH\",\"amount\":20.00}]");

        MvcResult current = mockMvc.perform(get("/cash-sessions/current")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode session = body(current).get("data");
        assertThat(session).isNotNull();
        String sessionId = session.get("id").asText();

        mockMvc.perform(post("/cash-sessions/" + sessionId + "/close")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"countedCash\":0.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"))
                .andExpect(jsonPath("$.data.zReportNumber").isNotEmpty())
                .andExpect(jsonPath("$.data.zReport.reportNumber").isNotEmpty())
                .andExpect(jsonPath("$.data.zReport.invoiceCount").isNumber());
    }

    // ==================== Reports / exports / PDF ====================

    @Test
    void vatCommissionDatevDsfinvkAndPdfAreProduced() throws Exception {
        Booking booking = newBooking(new BigDecimal("80.00"));
        JsonNode invoice = checkoutAndGet(booking.getId(), new BigDecimal("5.00"),
                "[{\"method\":\"CASH\",\"amount\":85.00}]");
        String invoiceId = invoice.get("id").asText();
        int year = LocalDate.now().getYear();
        int month = LocalDate.now().getMonthValue();

        mockMvc.perform(get("/reports/vat").param("year", String.valueOf(year))
                        .param("month", String.valueOf(month))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.invoiceCount").isNumber());

        mockMvc.perform(get("/reports/commission")
                        .param("from", LocalDate.now().withDayOfMonth(1).toString())
                        .param("to", LocalDate.now().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows").isArray());

        MvcResult datev = mockMvc.perform(get("/reports/datev")
                        .param("year", String.valueOf(year))
                        .param("month", String.valueOf(month))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String csv = new String(datev.getResponse().getContentAsByteArray(),
                java.nio.charset.Charset.forName("windows-1252"));
        assertThat(csv).startsWith("\"EXTF\"").contains("DRAFT");

        MvcResult zip = mockMvc.perform(get("/reports/dsfinvk")
                        .param("year", String.valueOf(year))
                        .param("month", String.valueOf(month))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        byte[] zipBytes = zip.getResponse().getContentAsByteArray();
        assertThat(zipBytes).hasSizeGreaterThan(4);
        assertThat(zipBytes[0]).isEqualTo((byte) 'P');
        assertThat(zipBytes[1]).isEqualTo((byte) 'K');
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(zipBytes))) {
            List<String> entries = new ArrayList<>();
            java.util.zip.ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.add(entry.getName());
            }
            assertThat(entries).contains("transactions.csv", "lines.csv", "tse.csv", "index.csv");
        }

        MvcResult pdf = mockMvc.perform(get("/invoices/" + invoiceId + "/pdf")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        byte[] pdfBytes = pdf.getResponse().getContentAsByteArray();
        assertThat(new String(pdfBytes, 0, 5, java.nio.charset.StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");
        assertThat(pdfBytes.length).isGreaterThan(1000);
    }

    // ==================== Deposit ====================

    @Test
    void depositCanBeRecordedAndRefunded() throws Exception {
        Booking booking = newBooking(new BigDecimal("60.00"));

        MvcResult created = mockMvc.perform(post("/deposits")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + booking.getId()
                                + ",\"amount\":15.00,\"method\":\"CASH\",\"note\":\"Telefonisch\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.amount").value(15.00))
                .andReturn();
        String depositId = body(created).get("data").get("id").asText();
        assertThat(depositRepository.findByBookingIdOrderByCreatedAtDesc(booking.getId())).hasSize(1);

        mockMvc.perform(post("/deposits/" + depositId + "/refund")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Termin abgesagt\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REFUNDED"));
    }

    @Test
    void depositPolicyEndpointWorks() throws Exception {
        mockMvc.perform(get("/deposits/policy")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.percent").isNumber());

        mockMvc.perform(get("/tax-config")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taxMode").isNotEmpty());
    }

    // ==================== Tax engine ====================

    @Test
    void taxEngineSplitsGrossAtNineteenPercent() {
        TaxService.Amounts amounts = TaxService.split(new BigDecimal("119.00"), new BigDecimal("19.00"));
        assertThat(amounts.net()).isEqualByComparingTo("100.00");
        assertThat(amounts.vat()).isEqualByComparingTo("19.00");
        assertThat(amounts.gross()).isEqualByComparingTo("119.00");
    }

    @Test
    void switchingTaxModeAffectsNewInvoicesOnly() throws Exception {
        TaxConfig original = taxConfigRepository.findFirstByActiveTrueOrderByValidFromDescIdDesc()
                .orElseThrow();
        try {
            mockMvc.perform(put("/tax-config")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"taxMode\":\"STANDARD_19\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.taxMode").value("STANDARD_19"))
                    .andExpect(jsonPath("$.data.taxRate").value(19.00));

            Booking booking = newBooking(new BigDecimal("119.00"));
            JsonNode invoice = checkoutAndGet(booking.getId(), BigDecimal.ZERO,
                    "[{\"method\":\"CARD\",\"amount\":119.00}]");
            assertThat(invoice.get("taxMode").asText()).isEqualTo("STANDARD_19");
            assertThat(invoice.get("netTotal").decimalValue()).isEqualByComparingTo("100.00");
            assertThat(invoice.get("vatTotal").decimalValue()).isEqualByComparingTo("19.00");
        } finally {
            List<TaxConfig> all = taxConfigRepository.findAll();
            all.forEach(config -> config.setActive(false));
            taxConfigRepository.saveAll(all);
            TaxConfig restored = TaxConfig.builder()
                    .taxMode(original.getTaxMode())
                    .taxRate(original.getTaxRate())
                    .taxCode(original.getTaxCode())
                    .revenueAccount(original.getRevenueAccount())
                    .active(true)
                    .validFrom(LocalDateTime.now())
                    .createdAt(LocalDateTime.now())
                    .build();
            taxConfigRepository.save(restored);
        }
    }

    // ==================== Invoice numbering ====================

    @Test
    void invoiceNumbersAreUniqueUnderConcurrentCheckout() throws Exception {
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<Future<String>> futures = new ArrayList<>();
        long branchId = 9001L;
        // Tạo sẵn row bộ đếm để test chỉ đo phần khóa+tăng tuần tự, không đo
        // đường tạo row (REQUIRES_NEW) vốn cần thêm connection và dễ nghẽn pool.
        sequenceInitializer.createIfMissing(branchId, LocalDate.now().getYear(), "RE");
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> template.execute(status ->
                        invoiceNumberService.nextInvoiceNumber(branchId))));
            }
            Set<String> numbers = new HashSet<>();
            for (Future<String> future : futures) {
                numbers.add(future.get(30, TimeUnit.SECONDS));
            }
            assertThat(numbers).hasSize(threads);
        } finally {
            pool.shutdownNow();
        }
    }

    // ==================== Helpers ====================

    private Booking newBooking(BigDecimal price) {
        LocalDateTime start = LocalDateTime.now().minusHours(2).withNano(0);
        Booking booking = new Booking();
        booking.setFirstName("S3");
        booking.setLastName("Kunde");
        booking.setEmail("s3.billing+" + UUID.randomUUID() + "@test.de");
        booking.setPhone("0176" + Math.abs(UUID.randomUUID().hashCode() % 10_000_000));
        booking.setService(service.getName());
        booking.setServiceId(service.getId());
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setStaff(staff);
        booking.setStartAt(start);
        booking.setEndAt(start.plusMinutes(45));
        booking.setBufferEndAt(start.plusMinutes(55));
        booking.setPreferredDateTime(start);
        booking.setPriceSnapshot(price);
        booking.setCurrency("EUR");
        return bookingRepository.saveAndFlush(booking);
    }

    private String checkoutBody(Long bookingId, BigDecimal tip, String paymentsJson) {
        return "{\"bookingId\":" + bookingId
                + ",\"tipAmount\":" + tip
                + ",\"payments\":" + paymentsJson + "}";
    }

    private JsonNode checkoutAndGet(Long bookingId, BigDecimal tip, String paymentsJson) throws Exception {
        MvcResult result = mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(bookingId, tip, paymentsJson)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andReturn();
        return body(result).get("data");
    }

    private String invoiceId(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder)
            throws Exception {
        MvcResult result = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andReturn();
        InvoiceResponse response = mapper.treeToValue(body(result).get("data"), InvoiceResponse.class);
        return response.getId();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private void restoreSmallBusiness() {
        if (taxConfigRepository.findFirstByActiveTrueOrderByValidFromDescIdDesc().isPresent()) {
            return;
        }
        taxConfigRepository.save(TaxConfig.builder()
                .taxMode(TaxMode.SMALL_BUSINESS.name())
                .taxRate(new BigDecimal("0.00"))
                .taxCode("0")
                .revenueAccount("8400")
                .active(true)
                .validFrom(LocalDateTime.now())
                .createdAt(LocalDateTime.now())
                .build());
    }
}
