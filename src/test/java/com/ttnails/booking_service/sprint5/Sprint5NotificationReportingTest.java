package com.ttnails.booking_service.sprint5;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.InvoiceLine;
import com.ttnails.booking_service.billing.repository.InvoiceLineRepository;
import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.notification.dto.NotificationRequest;
import com.ttnails.booking_service.notification.entity.NotificationOutbox;
import com.ttnails.booking_service.notification.model.NotificationChannel;
import com.ttnails.booking_service.notification.model.NotificationEvent;
import com.ttnails.booking_service.notification.model.NotificationStatus;
import com.ttnails.booking_service.notification.repository.NotificationOutboxRepository;
import com.ttnails.booking_service.notification.repository.NotificationTemplateRepository;
import com.ttnails.booking_service.notification.sender.NotificationMessage;
import com.ttnails.booking_service.notification.sender.NotificationSender;
import com.ttnails.booking_service.notification.service.NotificationOutboxService;
import com.ttnails.booking_service.notification.service.NotificationReminderService;
import com.ttnails.booking_service.notification.service.NotificationTemplateService;
import com.ttnails.booking_service.reporting.dto.NoShowReportResponse;
import com.ttnails.booking_service.reporting.dto.OccupancyReportResponse;
import com.ttnails.booking_service.reporting.dto.RetentionReportResponse;
import com.ttnails.booking_service.reporting.dto.RevenueReportResponse;
import com.ttnails.booking_service.reporting.service.ReportingCsvExporter;
import com.ttnails.booking_service.reporting.service.ReportingService;
import com.ttnails.booking_service.services.entity.Service;
import com.ttnails.booking_service.services.repository.ServiceRepository;
import com.ttnails.booking_service.staff.entity.Branch;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.BranchRepository;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import com.ttnails.booking_service.support.TestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sprint 5 — notification outbox/worker/template/reminder, reporting, dashboard filter,
 * multi-branch readiness.
 *
 * <p>Worker nền tắt trong test (xem {@code src/test/resources/application.properties});
 * test gọi service trực tiếp với thời điểm tường minh. Dữ liệu reporting dùng chi nhánh
 * riêng cho mỗi test để không phụ thuộc thứ tự chạy.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class Sprint5NotificationReportingTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper mapper;

    @Autowired BranchRepository branchRepository;
    @Autowired StaffRepository staffRepository;
    @Autowired ServiceRepository serviceRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired InvoiceLineRepository invoiceLineRepository;

    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired NotificationTemplateRepository templateRepository;
    @Autowired NotificationOutboxService outboxService;
    @Autowired NotificationTemplateService templateService;
    @Autowired NotificationReminderService reminderService;

    @Autowired ReportingService reportingService;
    @Autowired ReportingCsvExporter csvExporter;

    String adminToken;
    Service service;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = TestSupport.adminToken(mockMvc, mapper);
        service = serviceRepository.findByName("Maniküre").orElseThrow();
    }

    // ==================== S5-01 outbox ====================

    @Test
    void bookingCreationWritesOutboxInSameTransaction() throws Exception {
        LocalDate date = TestSupport.workdayAfter(1);
        String body = "{\"name\":\"S5 Kunde\",\"phone\":\"0151" + Math.abs(UUID.randomUUID().hashCode() % 10_000_000)
                + "\",\"email\":\"s5.outbox." + UUID.randomUUID() + "@test.de\","
                + "\"serviceId\":" + service.getId() + ",\"date\":\"" + date + "\",\"time\":\"16:00\"}";

        MvcResult result = mockMvc.perform(post("/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andReturn();
        long bookingId = body(result).get("data").get("id").asLong();

        NotificationOutbox email = outboxRepository
                .findByReferenceKey("BOOKING:" + bookingId + ":CREATED:EMAIL")
                .orElseThrow();
        assertThat(email.getStatus()).isEqualTo(NotificationStatus.PENDING.name());
        assertThat(email.getChannel()).isEqualTo(NotificationChannel.EMAIL.name());
        assertThat(email.getLocale()).isEqualTo("de");
        assertThat(email.getBody()).contains("Hallo");
        assertThat(email.getAttempts()).isZero();

        // Kênh SMS cũng được enqueue (có phone).
        assertThat(outboxRepository.existsByReferenceKey(
                "BOOKING:" + bookingId + ":CREATED:SMS")).isTrue();
    }

    /**
     * Regression: template thiếu/không cấu hình chỉ được làm mất notification,
     * KHÔNG được kéo theo transaction booking (tránh UnexpectedRollbackException).
     */
    @Test
    void missingTemplateDoesNotBreakBookingCreation() throws Exception {
        templateRepository.deleteAll();
        templateRepository.flush();
        try {
            LocalDate date = TestSupport.workdayAfter(1);
            String body = "{\"name\":\"S5 NoTemplate\",\"phone\":\"0151"
                    + Math.abs(UUID.randomUUID().hashCode() % 10_000_000)
                    + "\",\"email\":\"s5.notemplate." + UUID.randomUUID() + "@test.de\","
                    + "\"serviceId\":" + service.getId() + ",\"date\":\"" + date + "\",\"time\":\"16:30\"}";

            MvcResult result = mockMvc.perform(post("/bookings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(201))
                    .andReturn();
            long bookingId = body(result).get("data").get("id").asLong();

            assertThat(bookingRepository.findById(bookingId)).isPresent();
            assertThat(outboxRepository.existsByReferenceKey(
                    "BOOKING:" + bookingId + ":CREATED:EMAIL")).isFalse();
        } finally {
            templateService.seedDefaults();
        }
    }

    @Test
    void templateRenderFallsBackToLanguageThenDefaultLocale() {
        NotificationTemplateService.RenderedTemplate enGb = templateService.render(
                NotificationEvent.BOOKING_CREATED, "en-GB", "EMAIL", Map.of("name", "Anna"));
        assertThat(enGb.locale()).isEqualTo("en");
        assertThat(enGb.body()).contains("Hello Anna");

        NotificationTemplateService.RenderedTemplate fr = templateService.render(
                NotificationEvent.BOOKING_CREATED, "fr-FR", "EMAIL", Map.of("name", "Anna"));
        assertThat(fr.locale()).isEqualTo("de");
        assertThat(fr.body()).contains("Hallo Anna");

        NotificationTemplateService.RenderedTemplate deDe = templateService.render(
                NotificationEvent.REMINDER_24H, "de-DE", "EMAIL", Map.of("name", "Lena"));
        assertThat(deDe.locale()).isEqualTo("de");
        assertThat(deDe.subject()).contains("Erinnerung");
    }

    @Test
    void outboxSuccessMarksSentAndKeepsRenderedContent() {
        NotificationOutbox outbox = enqueueUnique(NotificationEvent.BOOKING_CONFIRMED);
        RecordingSender sender = new RecordingSender();

        boolean sent = outboxService.attempt(outbox, sender, LocalDateTime.now());

        assertThat(sent).isTrue();
        NotificationOutbox stored = outboxRepository.findById(outbox.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.SENT.name());
        assertThat(stored.getSentAt()).isNotNull();
        assertThat(stored.getLastError()).isNull();
        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).referenceKey()).isEqualTo(outbox.getReferenceKey());
    }

    @Test
    void outboxRetriesWithBackoffThenGoesDead() {
        NotificationOutbox outbox = enqueueUnique(NotificationEvent.BOOKING_CONFIRMED);
        outbox.setMaxAttempts(2);
        outbox = outboxRepository.saveAndFlush(outbox);
        FailingSender failing = new FailingSender();
        LocalDateTime now = LocalDateTime.now();

        assertThat(outboxService.attempt(outbox, failing, now)).isFalse();
        NotificationOutbox afterFirst = outboxRepository.findById(outbox.getId()).orElseThrow();
        assertThat(afterFirst.getStatus()).isEqualTo(NotificationStatus.RETRY.name());
        assertThat(afterFirst.getAttempts()).isEqualTo(1);
        assertThat(afterFirst.getNextAttemptAt()).isAfter(now);
        assertThat(afterFirst.getLastError()).contains("smtp down");

        assertThat(outboxService.attempt(afterFirst, failing, now)).isFalse();
        NotificationOutbox afterSecond = outboxRepository.findById(outbox.getId()).orElseThrow();
        assertThat(afterSecond.getStatus()).isEqualTo(NotificationStatus.DEAD.name());
        assertThat(afterSecond.getAttempts()).isEqualTo(2);
    }

    @Test
    void outboxEnqueueIsIdempotentByReferenceKey() {
        NotificationOutbox first = enqueueUnique(NotificationEvent.BOOKING_CONFIRMED);
        NotificationRequest duplicate = NotificationRequest.of(
                first.getBranchId(), NotificationChannel.EMAIL, NotificationEvent.BOOKING_CONFIRMED,
                first.getReferenceKey(), NotificationEvent.BOOKING_CONFIRMED, "de",
                first.getRecipient(), "S5", Map.of("name", "S5"));

        NotificationOutbox second = outboxService.enqueue(duplicate);

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(outboxRepository.count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void resendResetsStatusAndAttempts() {
        NotificationOutbox outbox = enqueueUnique(NotificationEvent.BOOKING_CONFIRMED);
        outbox.setStatus(NotificationStatus.DEAD.name());
        outbox.setAttempts(5);
        outbox.setLastError("boom");
        outbox = outboxRepository.saveAndFlush(outbox);

        var response = outboxService.resend(outbox.getId());

        assertThat(response.getStatus()).isEqualTo(NotificationStatus.PENDING.name());
        assertThat(response.getAttempts()).isZero();
        assertThat(response.getLastError()).isNull();
    }

    // ==================== S5-02 reminders ====================

    @Test
    void reminder24hIsQueuedOncePerBooking() {
        Branch branch = newBranch("rem24");
        Staff staff = newStaff(branch, "Rem Tech");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Booking booking = newBooking(branch, staff, "rem24." + UUID.randomUUID() + "@test.de",
                now.plusHours(24), BookingStatus.CONFIRMED);

        int first = reminderService.enqueueDueReminders(now);
        int second = reminderService.enqueueDueReminders(now);

        assertThat(first).isGreaterThanOrEqualTo(1);
        assertThat(second).isZero();
        assertThat(outboxRepository.existsByReferenceKey(
                "BOOKING:" + booking.getId() + ":REMINDER24:EMAIL")).isTrue();
        assertThat(outboxRepository.existsByReferenceKey(
                "BOOKING:" + booking.getId() + ":REMINDER24:SMS")).isTrue();
    }

    @Test
    void reminder2hIsQueuedOncePerBooking() {
        Branch branch = newBranch("rem2");
        Staff staff = newStaff(branch, "Rem2 Tech");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Booking booking = newBooking(branch, staff, "rem2." + UUID.randomUUID() + "@test.de",
                now.plusHours(2), BookingStatus.CONFIRMED);

        reminderService.enqueueDueReminders(now);
        int second = reminderService.enqueueDueReminders(now);

        assertThat(second).isZero();
        assertThat(outboxRepository.existsByReferenceKey(
                "BOOKING:" + booking.getId() + ":REMINDER2:EMAIL")).isTrue();
    }

    // ==================== S5-03 reporting ====================

    @Test
    void revenueReportAggregatesByDayStaffAndService() {
        Branch branch = newBranch("rev");
        Staff staff = newStaff(branch, "Revenue Tech");
        LocalDate today = LocalDate.now();
        invoice(branch, today, new BigDecimal("100.00"), staff, service);

        RevenueReportResponse byDay = reportingService.revenue(today, today, branch.getId(), "day");
        assertThat(byDay.getInvoiceCount()).isEqualTo(1);
        assertThat(byDay.getGrossTotal()).isEqualByComparingTo("100.00");
        assertThat(byDay.getNetTotal()).isEqualByComparingTo("100.00");
        assertThat(byDay.getVatTotal()).isEqualByComparingTo("0.00");
        assertThat(byDay.getRows()).hasSize(1);
        assertThat(byDay.getRows().get(0).getKey()).isEqualTo(today.toString());

        RevenueReportResponse byStaff = reportingService.revenue(today, today, branch.getId(), "staff");
        assertThat(byStaff.getRows()).hasSize(1);
        assertThat(byStaff.getRows().get(0).getKey()).isEqualTo(staff.getId().toString());
        assertThat(byStaff.getRows().get(0).getGross()).isEqualByComparingTo("100.00");
        assertThat(byStaff.getCommissionTotal()).isEqualByComparingTo("10.00");

        RevenueReportResponse byService = reportingService.revenue(today, today, branch.getId(), "service");
        assertThat(byService.getRows()).hasSize(1);
        assertThat(byService.getRows().get(0).getKey()).isEqualTo(service.getId().toString());
        assertThat(byService.getRows().get(0).getInvoiceCount()).isEqualTo(1);
    }

    @Test
    void revenueReportFiltersByBranch() {
        LocalDate today = LocalDate.now();
        Branch branchA = newBranch("revA");
        Branch branchB = newBranch("revB");
        Staff staffA = newStaff(branchA, "A Tech");
        Staff staffB = newStaff(branchB, "B Tech");
        invoice(branchA, today, new BigDecimal("50.00"), staffA, service);
        invoice(branchB, today, new BigDecimal("70.00"), staffB, service);

        RevenueReportResponse reportA = reportingService.revenue(today, today, branchA.getId(), "day");
        RevenueReportResponse reportB = reportingService.revenue(today, today, branchB.getId(), "day");

        assertThat(reportA.getGrossTotal()).isEqualByComparingTo("50.00");
        assertThat(reportB.getGrossTotal()).isEqualByComparingTo("70.00");
        assertThat(reportA.getBranchId()).isEqualTo(branchA.getId());
    }

    @Test
    void occupancyReportUsesBranchBusinessHoursAndStaffCount() {
        Branch branch = newBranch("occ");
        Staff staff = newStaff(branch, "Occ Tech");
        LocalDate today = LocalDate.now();
        Booking booking = newBooking(branch, staff, "occ." + UUID.randomUUID() + "@test.de",
                today.atTime(10, 0), BookingStatus.CONFIRMED);
        booking.setEndAt(today.atTime(10, 45));
        bookingRepository.saveAndFlush(booking);

        OccupancyReportResponse report = reportingService.occupancy(today, today, branch.getId());

        assertThat(report.getAvailableMinutes()).isEqualTo(9 * 60);
        assertThat(report.getBookedMinutes()).isEqualTo(45);
        assertThat(report.getBookingCount()).isEqualTo(1);
        assertThat(report.getOccupancyPercent()).isGreaterThan(0.0);
        assertThat(report.getRows()).hasSize(1);
    }

    @Test
    void noShowReportCountsStatusesAndRates() {
        Branch branch = newBranch("noshow");
        Staff staff = newStaff(branch, "NoShow Tech");
        LocalDate today = LocalDate.now();
        newBooking(branch, staff, "ns1." + UUID.randomUUID() + "@test.de",
                today.atTime(9, 0), BookingStatus.COMPLETED);
        newBooking(branch, staff, "ns2." + UUID.randomUUID() + "@test.de",
                today.atTime(10, 0), BookingStatus.CANCELLED);
        newBooking(branch, staff, "ns3." + UUID.randomUUID() + "@test.de",
                today.atTime(11, 0), BookingStatus.NO_SHOW);
        newBooking(branch, staff, "ns4." + UUID.randomUUID() + "@test.de",
                today.atTime(12, 0), BookingStatus.CONFIRMED);

        NoShowReportResponse report = reportingService.noShow(today, today, branch.getId());

        assertThat(report.getTotalBookings()).isEqualTo(4);
        assertThat(report.getCompletedCount()).isEqualTo(1);
        assertThat(report.getCancelledCount()).isEqualTo(1);
        assertThat(report.getNoShowCount()).isEqualTo(1);
        assertThat(report.getNoShowRate()).isEqualTo(25.0);
        assertThat(report.getCancellationRate()).isEqualTo(25.0);
        assertThat(report.getLateCancellationCount()).isZero();
    }

    @Test
    void retentionReportSeparatesNewAndReturningCustomers() {
        Branch branch = newBranch("ret");
        Staff staff = newStaff(branch, "Retention Tech");
        LocalDate today = LocalDate.now();

        String newEmail = "new." + UUID.randomUUID() + "@test.de";
        String returningEmail = "ret." + UUID.randomUUID() + "@test.de";
        newBooking(branch, staff, newEmail, today.atTime(9, 0), BookingStatus.COMPLETED);
        newBooking(branch, staff, returningEmail, today.minusDays(30).atTime(9, 0),
                BookingStatus.COMPLETED);
        newBooking(branch, staff, returningEmail, today.atTime(10, 0), BookingStatus.COMPLETED);
        newBooking(branch, staff, returningEmail, today.atTime(11, 0), BookingStatus.COMPLETED);

        RetentionReportResponse report = reportingService.retention(today, today, branch.getId());

        assertThat(report.getNewCustomers()).isEqualTo(1);
        assertThat(report.getReturningCustomers()).isEqualTo(1);
        assertThat(report.getTotalCustomers()).isEqualTo(2);
        assertThat(report.getRetentionRate()).isEqualTo(50.0);
        assertThat(report.getRepeatRate()).isEqualTo(50.0);
    }

    @Test
    void csvExportUsesSemicolonAndUtf8Bom() throws Exception {
        Branch branch = newBranch("csv");
        Staff staff = newStaff(branch, "CSV Tech");
        LocalDate today = LocalDate.now();
        invoice(branch, today, new BigDecimal("42.50"), staff, service);

        MvcResult result = mockMvc.perform(get("/reports/export")
                        .param("type", "revenue")
                        .param("from", today.toString())
                        .param("to", today.toString())
                        .param("branchId", branch.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();

        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertThat(bytes[0] & 0xFF).isEqualTo(0xEF);
        assertThat(bytes[1] & 0xFF).isEqualTo(0xBB);
        assertThat(bytes[2] & 0xFF).isEqualTo(0xBF);
        String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        assertThat(text).contains("group;label;net;vat;gross;tip;commission;invoiceCount");
        assertThat(text).contains("42.50");
        assertThat(result.getResponse().getContentType()).contains("text/csv");
    }

    // ==================== S5-04 dashboard ====================

    @Test
    void dashboardSupportsPeriodAndBranchFilterWithTaxWidget() throws Exception {
        Branch branch = newBranch("dash");
        Staff staff = newStaff(branch, "Dash Tech");
        LocalDate today = LocalDate.now();
        invoice(branch, today, new BigDecimal("119.00"), staff, service);

        mockMvc.perform(get("/stats/dashboard")
                        .param("from", today.toString())
                        .param("to", today.toString())
                        .param("branchId", branch.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.from").value(today.toString()))
                .andExpect(jsonPath("$.data.to").value(today.toString()))
                .andExpect(jsonPath("$.data.branchId").value(branch.getId().intValue()))
                .andExpect(jsonPath("$.data.branchName").value(branch.getName()))
                .andExpect(jsonPath("$.data.grossRevenue").value(119.00))
                .andExpect(jsonPath("$.data.invoiceCount").value(1))
                .andExpect(jsonPath("$.data.tax.taxMode").value("SMALL_BUSINESS"))
                .andExpect(jsonPath("$.data.tax.gross").value(119.00))
                .andExpect(jsonPath("$.data.tax.invoiceCount").value(1))
                .andExpect(jsonPath("$.data.occupancyPercent").exists())
                .andExpect(jsonPath("$.data.retentionRate").exists());
    }

    // ==================== S5-05 multi-branch ====================

    @Test
    void branchApiIsPublicAndCreatesBranchWithOwnTimezone() throws Exception {
        String name = "S5 Branch " + UUID.randomUUID();
        String payload = "{\"name\":\"" + name + "\",\"timezone\":\"Asia/Ho_Chi_Minh\","
                + "\"openTime\":\"08:00\",\"closeTime\":\"20:00\","
                + "\"slotStepMinutes\":30,\"bufferMinutes\":5,\"active\":true}";

        MvcResult created = mockMvc.perform(post("/branches")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timezone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.data.openTime").value("08:00"))
                .andReturn();
        long branchId = body(created).get("data").get("id").asLong();

        // GET công khai, không token.
        mockMvc.perform(get("/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == " + branchId + ")].name").value(name));

        // Availability theo chi nhánh mới: chưa có thợ → lịch rỗng nhưng đúng timezone.
        mockMvc.perform(get("/availability")
                        .param("date", TestSupport.workdayAfter(1).toString())
                        .param("serviceId", service.getId().toString())
                        .param("branchId", String.valueOf(branchId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timezone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.data.staff").isEmpty());
    }

    @Test
    void notificationAdminListAndResend() throws Exception {
        NotificationOutbox outbox = enqueueUnique(NotificationEvent.BOOKING_CONFIRMED);

        MvcResult list = mockMvc.perform(get("/notifications")
                        .param("status", "PENDING")
                        .param("size", "100")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray())
                .andReturn();
        JsonNode content = body(list).get("data").get("content");
        boolean found = false;
        for (JsonNode item : content) {
            if (outbox.getReferenceKey().equals(item.get("referenceKey").asText())) {
                found = true;
            }
        }
        assertThat(found).isTrue();

        mockMvc.perform(post("/notifications/" + outbox.getId() + "/resend")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.attempts").value(0));
    }

    // ==================== helpers ====================

    private NotificationOutbox enqueueUnique(String event) {
        String ref = "S5:TEST:" + UUID.randomUUID() + ":EMAIL";
        return outboxService.enqueue(NotificationRequest.of(
                null, NotificationChannel.EMAIL, event, ref, event, "de",
                "s5." + UUID.randomUUID() + "@test.de", "S5 Kunde",
                Map.of("name", "S5 Kunde", "date", "01.12.2026", "time", "10:00",
                        "service", "Maniküre", "code", "ABC123")));
    }

    private Branch newBranch(String tag) {
        return branchRepository.saveAndFlush(Branch.builder()
                .name("S5 " + tag + " " + UUID.randomUUID().toString().substring(0, 8))
                .timezone("Europe/Berlin")
                .openTime(LocalTime.of(9, 0))
                .closeTime(LocalTime.of(18, 0))
                .slotStepMinutes(30)
                .bufferMinutes(10)
                .phone("+49 30 000000")
                .address("Teststraße 1, Berlin")
                .active(true)
                .build());
    }

    private Staff newStaff(Branch branch, String name) {
        return staffRepository.saveAndFlush(Staff.builder()
                .branch(branch)
                .displayName(name)
                .color("#123456")
                .commissionRate(new BigDecimal("0.1000"))
                .active(true)
                .build());
    }

    private Booking newBooking(Branch branch, Staff staff, String email,
                               LocalDateTime start, String status) {
        Booking booking = new Booking();
        booking.setFirstName("S5");
        booking.setLastName("Kunde");
        booking.setEmail(email);
        booking.setPhone("0151" + Math.abs(UUID.randomUUID().hashCode() % 10_000_000));
        booking.setService(service.getName());
        booking.setServiceId(service.getId());
        booking.setStatus(status);
        booking.setStaff(staff);
        booking.setBranch(branch);
        booking.setStartAt(start);
        booking.setEndAt(start.plusMinutes(45));
        booking.setBufferEndAt(start.plusMinutes(55));
        booking.setPreferredDateTime(start);
        booking.setPriceSnapshot(new BigDecimal("45.00"));
        booking.setCurrency("EUR");
        return bookingRepository.saveAndFlush(booking);
    }

    private Invoice invoice(Branch branch, LocalDate date, BigDecimal gross,
                            Staff staff, Service service) {
        LocalDateTime now = LocalDateTime.now();
        Invoice invoice = invoiceRepository.saveAndFlush(Invoice.builder()
                .invoiceNumber("S5-" + UUID.randomUUID().toString().substring(0, 12))
                .branchId(branch.getId())
                .status("ISSUED")
                .taxMode("SMALL_BUSINESS")
                .taxRate(new BigDecimal("0.00"))
                .currency("EUR")
                .netTotal(gross)
                .vatTotal(BigDecimal.ZERO)
                .grossTotal(gross)
                .discountTotal(BigDecimal.ZERO)
                .tipTotal(BigDecimal.ZERO)
                .amountDue(gross)
                .paidTotal(gross)
                .refundedTotal(BigDecimal.ZERO)
                .serviceDate(date)
                .issuedAt(date.atTime(12, 0))
                .sellerName("TT Nails")
                .sellerAddress("Musterstraße 1, 10115 Berlin")
                .voucherDiscount(BigDecimal.ZERO)
                .pointsDiscount(BigDecimal.ZERO)
                .createdAt(now)
                .updatedAt(now)
                .version(0L)
                .build());

        invoiceLineRepository.saveAndFlush(InvoiceLine.builder()
                .invoiceId(invoice.getId())
                .position(1)
                .lineType("SERVICE")
                .description(service.getName())
                .quantity(1)
                .unitPriceGross(gross)
                .discountShare(BigDecimal.ZERO)
                .netAmount(gross)
                .vatAmount(BigDecimal.ZERO)
                .grossAmount(gross)
                .taxRate(new BigDecimal("0.00"))
                .taxCode("0")
                .revenueAccount("8400")
                .serviceId(service.getId())
                .staffId(staff.getId())
                .staffName(staff.getDisplayName())
                .staffCommissionRate(new BigDecimal("0.1000"))
                .commissionAmount(gross.multiply(new BigDecimal("0.10")))
                .createdAt(now)
                .build());
        return invoice;
    }

    private JsonNode body(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private static final class RecordingSender implements NotificationSender {
        private final List<NotificationMessage> sent = new ArrayList<>();

        @Override
        public NotificationChannel channel() {
            return NotificationChannel.EMAIL;
        }

        @Override
        public void send(NotificationMessage message) {
            sent.add(message);
        }
    }

    private static final class FailingSender implements NotificationSender {
        @Override
        public NotificationChannel channel() {
            return NotificationChannel.EMAIL;
        }

        @Override
        public void send(NotificationMessage message) {
            throw new IllegalStateException("smtp down");
        }
    }
}
