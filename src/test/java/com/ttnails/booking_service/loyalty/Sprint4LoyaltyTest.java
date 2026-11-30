package com.ttnails.booking_service.loyalty;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ttnails.booking_service.billing.entity.Invoice;
import com.ttnails.booking_service.billing.entity.TaxConfig;
import com.ttnails.booking_service.billing.model.InvoiceStatus;
import com.ttnails.booking_service.billing.model.TaxMode;
import com.ttnails.booking_service.billing.repository.InvoiceRepository;
import com.ttnails.booking_service.billing.repository.TaxConfigRepository;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.bookings.repository.BookingRepository;
import com.ttnails.booking_service.common.constant.BookingStatus;
import com.ttnails.booking_service.common.enums.Role;
import com.ttnails.booking_service.loyalty.entity.LoyaltyAccount;
import com.ttnails.booking_service.loyalty.entity.LoyaltyTransaction;
import com.ttnails.booking_service.loyalty.model.LoyaltyTier;
import com.ttnails.booking_service.loyalty.model.LoyaltyTransactionType;
import com.ttnails.booking_service.loyalty.repository.LoyaltyAccountRepository;
import com.ttnails.booking_service.loyalty.repository.LoyaltyTransactionRepository;
import com.ttnails.booking_service.loyalty.service.*;
import com.ttnails.booking_service.promotion.entity.Voucher;
import com.ttnails.booking_service.promotion.repository.VoucherRepository;
import com.ttnails.booking_service.services.entity.Service;
import com.ttnails.booking_service.services.repository.ServiceRepository;
import com.ttnails.booking_service.staff.entity.Staff;
import com.ttnails.booking_service.staff.repository.StaffRepository;
import com.ttnails.booking_service.support.TestSupport;
import com.ttnails.booking_service.users.entity.User;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sprint 4 — loyalty ledger, QR idempotent, redeem cap + refund, tier engine,
 * voucher expiry, review moderation, referral, benefits và expiry FIFO.
 *
 * <p>Mỗi test dùng user/booking riêng để không phụ thuộc thứ tự chạy; response đọc
 * bằng {@code getContentAsByteArray()}.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class Sprint4LoyaltyTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ServiceRepository serviceRepository;
    @Autowired StaffRepository staffRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired TaxConfigRepository taxConfigRepository;
    @Autowired VoucherRepository voucherRepository;
    @Autowired LoyaltyAccountRepository accountRepository;
    @Autowired LoyaltyTransactionRepository transactionRepository;
    @Autowired LoyaltyLedgerService ledgerService;
    @Autowired LoyaltyAccountService accountService;
    @Autowired LoyaltyTierService tierService;
    @Autowired BenefitService benefitService;
    @Autowired LoyaltyExpiryService expiryService;

    String adminToken;
    Service service;
    Staff staff;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = TestSupport.adminToken(mockMvc, mapper);
        service = serviceRepository.findByName("Maniküre").orElseThrow();
        staff = staffRepository.findByActiveTrueOrderByIdAsc().get(0);
        restoreSmallBusiness();
    }

    // ==================== S4-01 ledger + welcome ====================

    @Test
    void welcomeBonusIsGrantedOnceAndBalanceEqualsLedger() throws Exception {
        User customer = newCustomer("welcome");
        String token = login(customer);

        mockMvc.perform(get("/loyalty/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance").value(20))
                .andExpect(jsonPath("$.data.tier").value("SILVER"));

        // Gọi lại không cộng thêm welcome.
        mockMvc.perform(get("/loyalty/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance").value(20));

        LoyaltyAccount account = accountRepository.findByCustomerId(customer.getId()).orElseThrow();
        assertThat(account.getPointsBalance())
                .isEqualTo((int) ledgerService.ledgerBalance(account.getId()));
    }

    @Test
    void checkoutEarnsPointsOnNetServiceAndIsIdempotent() throws Exception {
        User customer = newCustomer("earn");
        Booking booking = newBooking(customer, new BigDecimal("100.00"));

        JsonNode invoice = checkout(booking.getId(), null, null, null,
                "[{\"method\":\"CARD\",\"amount\":100.00}]");
        assertThat(invoice.get("pointsEarned").asInt()).isEqualTo(10);
        assertThat(invoice.get("pointsRedeemed").asInt()).isZero();
        assertThat(invoice.get("loyaltyTier").asText()).isEqualTo("SILVER");

        LoyaltyAccount account = accountRepository.findByCustomerId(customer.getId()).orElseThrow();
        // 20 welcome + 10 earn.
        assertThat(account.getPointsBalance()).isEqualTo(30);
        assertThat(transactionRepository.existsByReferenceKey(
                "BOOKING:" + booking.getId() + ":EARN")).isTrue();
    }

    // ==================== S4-02 QR ====================

    @Test
    void qrScanTwiceOnlyCreditsOnce() throws Exception {
        User customer = newCustomer("qr");
        String token = login(customer);
        Booking booking = newBooking(customer, new BigDecimal("100.00"));
        checkout(booking.getId(), null, null, null,
                "[{\"method\":\"CARD\",\"amount\":100.00}]");

        JsonNode qr = body(mockMvc.perform(get("/loyalty/me/qr")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn()).get("data");
        String qrToken = qr.get("token").asText();

        JsonNode first = body(mockMvc.perform(post("/loyalty/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + qrToken + "\",\"bookingId\":" + booking.getId() + "}"))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(first.get("alreadyApplied").asBoolean()).isTrue();
        int balanceAfterFirst = first.get("balance").asInt();

        JsonNode second = body(mockMvc.perform(post("/loyalty/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + qrToken + "\",\"bookingId\":" + booking.getId() + "}"))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(second.get("balance").asInt()).isEqualTo(balanceAfterFirst);

        LoyaltyAccount account = accountRepository.findByCustomerId(customer.getId()).orElseThrow();
        assertThat(account.getPointsBalance()).isEqualTo(balanceAfterFirst);
        assertThat(transactionRepository.findByAccountIdOrderByCreatedAtAsc(account.getId()).stream()
                .filter(tx -> LoyaltyTransactionType.EARN.name().equals(tx.getTransactionType()))
                .count()).isEqualTo(1);
    }

    // ==================== S4-03 redeem + refund ====================

    @Test
    void redeemAboveTierCapIsRejected() throws Exception {
        User customer = newCustomer("cap");
        grantPoints(customer, 500);
        Booking booking = newBooking(customer, new BigDecimal("100.00"));

        // Silver cap 10% của 100 EUR = 10 EUR = 200 điểm; đổi 300 → vượt cap.
        mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(booking.getId(), null, 300, null,
                                "[{\"method\":\"CARD\",\"amount\":100.00}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("LOYALTY_REDEEM_EXCEEDS_CAP"));
    }

    @Test
    void redeemReducesBalanceAndRefundRestoresProportionally() throws Exception {
        User customer = newCustomer("refund");
        grantPoints(customer, 100);
        Booking booking = newBooking(customer, new BigDecimal("100.00"));

        JsonNode invoice = checkout(booking.getId(), null, 100, null,
                "[{\"method\":\"CARD\",\"amount\":95.00}]");
        assertThat(invoice.get("pointsRedeemed").asInt()).isEqualTo(100);
        assertThat(invoice.get("pointsDiscount").asDouble()).isEqualTo(5.00);

        LoyaltyAccount account = accountRepository.findByCustomerId(customer.getId()).orElseThrow();
        int afterCheckout = account.getPointsBalance();
        // 20 welcome + 100 grant - 100 redeem + 9 earn (95 EUR net) = 29
        assertThat(afterCheckout).isEqualTo(29);

        String paymentId = invoice.get("payments").get(0).get("id").asText();
        mockMvc.perform(post("/payments/" + paymentId + "/refund")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":47.50,\"reason\":\"Test\"}"))
                .andExpect(status().isOk());

        LoyaltyAccount reloaded = accountRepository.findByCustomerId(customer.getId()).orElseThrow();
        // Hoàn 50%: trả 50 điểm đã đổi, trừ 4-5 điểm đã cộng.
        assertThat(reloaded.getPointsBalance()).isGreaterThan(afterCheckout);
        assertThat(reloaded.getPointsBalance())
                .isEqualTo((int) ledgerService.ledgerBalance(reloaded.getId()));
    }

    // ==================== S4-04 tier engine ====================

    @Test
    void tierUpgradesFromRollingSpendAndWritesHistory() {
        User customer = newCustomer("tier");
        LoyaltyAccount account = accountService.getOrCreate(customer.getId());

        invoiceRepository.save(Invoice.builder()
                .invoiceNumber("RE-T-" + UUID.randomUUID().toString().substring(0, 8))
                .branchId(1L)
                .customerId(customer.getId())
                .status(InvoiceStatus.ISSUED.name())
                .taxMode(TaxMode.SMALL_BUSINESS.name())
                .taxRate(BigDecimal.ZERO)
                .currency("EUR")
                .netTotal(new BigDecimal("350.00"))
                .vatTotal(BigDecimal.ZERO)
                .grossTotal(new BigDecimal("350.00"))
                .discountTotal(BigDecimal.ZERO)
                .tipTotal(BigDecimal.ZERO)
                .amountDue(new BigDecimal("350.00"))
                .paidTotal(new BigDecimal("350.00"))
                .refundedTotal(BigDecimal.ZERO)
                .voucherDiscount(BigDecimal.ZERO)
                .pointsDiscount(BigDecimal.ZERO)
                .serviceDate(LocalDate.now())
                .issuedAt(LocalDateTime.now())
                .sellerName("TT Nails")
                .sellerAddress("Musterstraße 1")
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());

        LoyaltyTier tier = tierService.refresh(account, "TEST");
        assertThat(tier).isEqualTo(LoyaltyTier.GOLD);

        LoyaltyAccount reloaded = accountRepository.findByCustomerId(customer.getId()).orElseThrow();
        assertThat(reloaded.getTier()).isEqualTo("GOLD");
        assertThat(reloaded.getRollingSpend()).isEqualByComparingTo("350.00");
    }

    // ==================== S4-05 benefits ====================

    @Test
    void goldLateRescheduleBenefitIsLimitedPerMonth() {
        User customer = newCustomer("benefit");
        LoyaltyAccount account = accountService.getOrCreate(customer.getId());
        account.setTier(LoyaltyTier.GOLD.name());
        accountRepository.saveAndFlush(account);

        assertThat(benefitService.tryConsumeLateReschedule(customer.getId())).isTrue();
        assertThat(benefitService.tryConsumeLateReschedule(customer.getId())).isFalse();
    }

    // ==================== S4-06 voucher ====================

    @Test
    void voucherAppliesPercentDiscountAndRecordsRedemption() throws Exception {
        User customer = newCustomer("voucher");
        Booking booking = newBooking(customer, new BigDecimal("100.00"));
        Voucher voucher = newVoucher("PCT10", new BigDecimal("10.00"), LocalDateTime.now().minusDays(1),
                LocalDateTime.now().plusDays(1));

        JsonNode invoice = checkout(booking.getId(), voucher.getCode(), null, null,
                "[{\"method\":\"CARD\",\"amount\":90.00}]");
        assertThat(invoice.get("voucherCode").asText()).isEqualTo(voucher.getCode());
        assertThat(invoice.get("voucherDiscount").asDouble()).isEqualTo(10.00);
        assertThat(invoice.get("amountDue").asDouble()).isEqualTo(90.00);

        Voucher reloaded = voucherRepository.findById(voucher.getId()).orElseThrow();
        assertThat(reloaded.getUsedCount()).isEqualTo(1);
    }

    @Test
    void expiredVoucherFailsCheckoutWithConflict() throws Exception {
        User customer = newCustomer("vexpire");
        Booking booking = newBooking(customer, new BigDecimal("100.00"));
        Voucher voucher = newVoucher("OLD", new BigDecimal("10.00"),
                LocalDateTime.now().minusDays(5), LocalDateTime.now().minusDays(1));

        mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(booking.getId(), voucher.getCode(), null, null,
                                "[{\"method\":\"CARD\",\"amount\":90.00}]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("VOUCHER_EXPIRED"));
    }

    // ==================== S4-07 review ====================

    @Test
    void reviewRequiresCompletedBookingAndOnePerBooking() throws Exception {
        User customer = newCustomer("review");
        String token = login(customer);
        Booking pending = newBooking(customer, new BigDecimal("40.00"));

        mockMvc.perform(post("/reviews")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + pending.getId() + ",\"rating\":5,\"content\":\"Super\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("REVIEW_BOOKING_NOT_COMPLETED"));

        pending.setStatus(BookingStatus.COMPLETED);
        bookingRepository.saveAndFlush(pending);

        MvcResult created = mockMvc.perform(post("/reviews")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + pending.getId() + ",\"rating\":5,\"content\":\"Super\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        String reviewId = body(created).get("data").get("id").asText();

        mockMvc.perform(post("/reviews")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + pending.getId() + ",\"rating\":4,\"content\":\"Nochmal\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("REVIEW_ALREADY_EXISTS"));

        mockMvc.perform(post("/reviews/" + reviewId + "/moderate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"note\":\"OK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        mockMvc.perform(get("/reviews").param("staffId", String.valueOf(staff.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.id=='" + reviewId + "')]").exists());
    }

    // ==================== S4-08 referral ====================

    @Test
    void referralRejectsSelfAndRewardsBothSidesAfterFirstService() throws Exception {
        User referrer = newCustomer("ref-a");
        User referred = newCustomer("ref-b");
        String referrerToken = login(referrer);
        String referredToken = login(referred);

        JsonNode code = body(mockMvc.perform(get("/referrals/my-code")
                        .header("Authorization", "Bearer " + referrerToken))
                .andExpect(status().isOk()).andReturn()).get("data");
        String referralCode = code.get("code").asText();

        mockMvc.perform(post("/referrals/redeem")
                        .header("Authorization", "Bearer " + referrerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + referralCode + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REFERRAL_SELF"));

        mockMvc.perform(post("/referrals/redeem")
                        .header("Authorization", "Bearer " + referredToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + referralCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        Booking booking = newBooking(referred, new BigDecimal("50.00"));
        checkout(booking.getId(), null, null, null,
                "[{\"method\":\"CARD\",\"amount\":50.00}]");

        LoyaltyAccount referrerAccount =
                accountRepository.findByCustomerId(referrer.getId()).orElseThrow();
        LoyaltyAccount referredAccount =
                accountRepository.findByCustomerId(referred.getId()).orElseThrow();
        assertThat(referrerAccount.getPointsBalance()).isEqualTo(70); // 20 welcome + 50 referral
        assertThat(referredAccount.getPointsBalance()).isEqualTo(75); // 20 + 50 + 5 earn

        assertThat(transactionRepository.existsByReferenceKey(
                "REFERRAL:" + code.get("id").asText() + ":REFERRER")).isTrue();
    }

    // ==================== expiry FIFO ====================

    @Test
    void expiredEarnPointsAreDeductedByLedger() {
        User customer = newCustomer("expire");
        LoyaltyAccount account = accountService.getOrCreate(customer.getId());
        int before = account.getPointsBalance();

        LoyaltyTransaction expired = ledgerService.append(account.getId(),
                LoyaltyTransactionType.EARN, 30, "TEST:EXPIRE:" + UUID.randomUUID(),
                null, null, "Alt", LocalDateTime.now().minusDays(1), "test");
        int balanceWithPoints = accountService.require(customer.getId()).getPointsBalance();
        assertThat(balanceWithPoints).isEqualTo(before + 30);

        int processed = expiryService.expireDue("test");
        assertThat(processed).isGreaterThanOrEqualTo(1);

        LoyaltyAccount reloaded = accountService.require(customer.getId());
        assertThat(reloaded.getPointsBalance()).isEqualTo(before);
        assertThat(transactionRepository.findById(expired.getId()).orElseThrow().isExpired()).isTrue();
        assertThat(reloaded.getPointsBalance())
                .isEqualTo((int) ledgerService.ledgerBalance(reloaded.getId()));
    }

    // ==================== helpers ====================

    private User newCustomer(String tag) {
        return userRepository.save(User.builder()
                .name("S4 " + tag)
                .email("s4." + tag + "." + UUID.randomUUID() + "@test.de")
                .phone("0151" + Math.abs(UUID.randomUUID().hashCode() % 10_000_000))
                .password(passwordEncoder.encode(TestSupport.PASSWORD))
                .roles(new java.util.HashSet<>(java.util.Set.of(Role.USER.name())))
                .build());
    }

    private String login(User user) throws Exception {
        return TestSupport.login(mockMvc, mapper, user.getEmail(), TestSupport.PASSWORD);
    }

    private Booking newBooking(User customer, BigDecimal price) {
        LocalDateTime start = LocalDateTime.now().minusHours(2).withNano(0);
        Booking booking = new Booking();
        booking.setFirstName("S4");
        booking.setLastName("Kunde");
        booking.setEmail(customer.getEmail());
        booking.setPhone(customer.getPhone());
        booking.setService(service.getName());
        booking.setServiceId(service.getId());
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setUser(customer);
        booking.setStaff(staff);
        booking.setStartAt(start);
        booking.setEndAt(start.plusMinutes(45));
        booking.setBufferEndAt(start.plusMinutes(55));
        booking.setPreferredDateTime(start);
        booking.setPriceSnapshot(price);
        booking.setCurrency("EUR");
        return bookingRepository.saveAndFlush(booking);
    }

    private void grantPoints(User customer, int points) {
        LoyaltyAccount account = accountService.getOrCreate(customer.getId());
        ledgerService.append(account.getId(), LoyaltyTransactionType.ADJUST, points,
                "TEST:GRANT:" + UUID.randomUUID(), null, null, "Test", null, "test");
    }

    private Voucher newVoucher(String code, BigDecimal percent,
                               LocalDateTime startAt, LocalDateTime endAt) {
        return voucherRepository.saveAndFlush(Voucher.builder()
                .code(code + "-" + UUID.randomUUID().toString().substring(0, 6))
                .description("Test")
                .voucherType("PERCENT")
                .value(percent)
                .minSpend(BigDecimal.ZERO)
                .usedCount(0)
                .startAt(startAt)
                .endAt(endAt)
                .stackingAllowed(true)
                .active(true)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());
    }

    private JsonNode checkout(Long bookingId, String voucherCode, Integer redeemPoints,
                              String serviceDate, String paymentsJson) throws Exception {
        MvcResult result = mockMvc.perform(post("/invoices/checkout")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(bookingId, voucherCode, redeemPoints, serviceDate,
                                paymentsJson)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(201))
                .andReturn();
        return body(result).get("data");
    }

    private String checkoutBody(Long bookingId, String voucherCode, Integer redeemPoints,
                                String serviceDate, String paymentsJson) {
        StringBuilder body = new StringBuilder("{");
        body.append("\"bookingId\":").append(bookingId);
        body.append(",\"serviceDate\":\"")
                .append(serviceDate != null ? serviceDate : "2026-11-19")
                .append("\"");
        body.append(",\"items\":[{\"description\":\"Maniküre\",\"unitPriceGross\":")
                .append(itemsPrice(bookingId)).append(",\"quantity\":1}]");
        if (voucherCode != null) {
            body.append(",\"voucherCode\":\"").append(voucherCode).append("\"");
        }
        if (redeemPoints != null) {
            body.append(",\"redeemPoints\":").append(redeemPoints);
        }
        body.append(",\"payments\":").append(paymentsJson).append("}");
        return body.toString();
    }

    private String itemsPrice(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .map(b -> b.getPriceSnapshot().toPlainString()).orElse("0.00");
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
