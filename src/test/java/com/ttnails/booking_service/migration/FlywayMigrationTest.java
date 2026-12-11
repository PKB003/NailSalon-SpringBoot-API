package com.ttnails.booking_service.migration;

import com.ttnails.booking_service.common.constant.BookingStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S0-04 + S1-01 — chạy toàn bộ Flyway migration trên DB trống (H2 MODE=PostgreSQL)
 * rồi kiểm tra schema của Sprint 0 và Sprint 1.
 *
 * <p>Test này bắt lỗi cú pháp migration ngay trên CI/local mà không cần Docker.
 * Trước khi deploy staging nên chạy thêm {@code flyway:migrate} trên PostgreSQL thật
 * (xem docs/db/rollback-V1.md và docs/db/rollback-V2.md).</p>
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flyway_migration;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.flyway.enabled=true",
        "spring.flyway.locations=classpath:db/migration"
})
class FlywayMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private int tableCount(String table) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE LOWER(table_name) = ?",
                Integer.class, table);
        return count != null ? count : 0;
    }

    private int columnCount(String table, String column) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns " +
                        "WHERE LOWER(table_name) = ? AND LOWER(column_name) = ?",
                Integer.class, table, column);
        return count != null ? count : 0;
    }

    @Test
    void migrationCreatesBaselineSchema() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM \"flyway_schema_history\"", Integer.class);
        assertThat(applied).isNotNull().isGreaterThanOrEqualTo(2);

        for (String table : new String[]{"app_user", "user_roles", "services", "booking", "invalid_token"}) {
            assertThat(tableCount(table))
                    .as("bảng %s phải tồn tại sau V1__init.sql", table)
                    .isEqualTo(1);
        }
    }

    @Test
    void sprint1MigrationCreatesStaffAvailabilitySchema() {
        for (String table : new String[]{"branch", "staff", "staff_skill", "staff_shift",
                "time_off", "booking_item"}) {
            assertThat(tableCount(table))
                    .as("bảng %s phải tồn tại sau V2__sprint1_staff_availability.sql", table)
                    .isEqualTo(1);
        }

        for (String column : new String[]{"staff_id", "start_at", "end_at", "buffer_end_at",
                "price_snapshot", "currency"}) {
            assertThat(columnCount("booking", column))
                    .as("booking.%s phải tồn tại sau V2", column)
                    .isEqualTo(1);
        }

        for (String column : new String[]{"buffer_minutes", "currency", "active"}) {
            assertThat(columnCount("services", column))
                    .as("services.%s phải tồn tại sau V2", column)
                    .isEqualTo(1);
        }
    }

    @Test
    void sprint3MigrationCreatesBillingTaxTseSchema() {
        for (String table : new String[]{"tax_config", "deposit_policy", "invoice_sequence", "invoice",
                "invoice_line", "payment", "refund", "tip_allocation", "tip_payout", "cash_session",
                "cash_movement", "z_report", "deposit", "tse_transaction"}) {
            assertThat(tableCount(table))
                    .as("bảng %s phải tồn tại sau V4__sprint3_billing_tax_tse.sql", table)
                    .isEqualTo(1);
        }

        for (String column : new String[]{"tax_rate", "tax_code", "revenue_account", "cost_center"}) {
            assertThat(columnCount("services", column))
                    .as("services.%s phải tồn tại sau V4", column)
                    .isEqualTo(1);
        }

        for (String column : new String[]{"invoice_number", "tax_mode", "net_total", "vat_total",
                "gross_total", "amount_due", "tse_tx_id"}) {
            assertThat(columnCount("invoice", column))
                    .as("invoice.%s phải tồn tại sau V4", column)
                    .isEqualTo(1);
        }
    }

    @Test
    void sprint4MigrationCreatesLoyaltyVoucherReviewSchema() {
        for (String table : new String[]{"loyalty_program_config", "loyalty_account",
                "loyalty_transaction", "qr_token", "tier_history", "loyalty_benefit_usage",
                "voucher", "voucher_redemption", "review", "referral"}) {
            assertThat(tableCount(table))
                    .as("bảng %s phải tồn tại sau V5__sprint4_loyalty_voucher_review.sql", table)
                    .isEqualTo(1);
        }

        for (String column : new String[]{"loyalty_customer_id", "voucher_code", "voucher_discount",
                "points_redeemed", "points_discount", "points_earned", "points_reversed",
                "redeem_restored", "loyalty_tier"}) {
            assertThat(columnCount("invoice", column))
                    .as("invoice.%s phải tồn tại sau V5", column)
                    .isEqualTo(1);
        }

        for (String column : new String[]{"earn_rate", "point_value", "gold_min_spend",
                "platinum_max_redeem_percent", "soft_landing_months"}) {
            assertThat(columnCount("loyalty_program_config", column))
                    .as("loyalty_program_config.%s phải tồn tại sau V5", column)
                    .isEqualTo(1);
        }
    }

    @Test
    void sprint1MigrationSeedsDefaultBranch() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM branch WHERE active = TRUE", Integer.class);
        assertThat(count).isEqualTo(1);

        String timezone = jdbcTemplate.queryForObject(
                "SELECT timezone FROM branch WHERE id = 1", String.class);
        assertThat(timezone).isEqualTo("Europe/Berlin");

        String open = jdbcTemplate.queryForObject("SELECT open_time FROM branch WHERE id = 1", String.class);
        String close = jdbcTemplate.queryForObject("SELECT close_time FROM branch WHERE id = 1", String.class);
        assertThat(open).startsWith("09:00");
        assertThat(close).startsWith("18:00");
    }

    /**
     * V7: booking terminal không còn chiếm unique key (staff_id, start_at).
     * Huỷ booking xong phải đặt lại được đúng slot đó.
     */
    @Test
    void cancelledBookingReleasesUniqueSlot() {
        assertThat(columnCount("booking", "active_staff_id"))
                .as("booking.active_staff_id phải tồn tại sau V7").isEqualTo(1);
        assertThat(columnCount("booking", "active_start_at"))
                .as("booking.active_start_at phải tồn tại sau V7").isEqualTo(1);

        long staffId = 9001L;
        jdbcTemplate.update("""
                INSERT INTO staff (id, user_id, branch_id, display_name, active, commission_rate)
                VALUES (?, NULL, 1, 'V7 Test Staff', TRUE, 0.4)
                """, staffId);

        LocalDateTime slot = LocalDateTime.of(2026, 12, 9, 9, 0);
        Timestamp slotTs = Timestamp.valueOf(slot);

        jdbcTemplate.update("INSERT INTO booking (id, staff_id, start_at, status) VALUES (?, ?, ?, ?)",
                90001L, staffId, slotTs, BookingStatus.CONFIRMED);

        // Booking đã huỷ cùng slot được phép tồn tại song song.
        jdbcTemplate.update("INSERT INTO booking (id, staff_id, start_at, status) VALUES (?, ?, ?, ?)",
                90002L, staffId, slotTs, BookingStatus.CANCELLED);

        // Hai booking còn hoạt động cùng staff + giờ vẫn bị unique key chặn.
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO booking (id, staff_id, start_at, status) VALUES (?, ?, ?, ?)",
                90003L, staffId, slotTs, BookingStatus.CONFIRMED))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Huỷ booking active đầu tiên → slot được giải phóng và đặt lại được.
        jdbcTemplate.update("UPDATE booking SET status = ? WHERE id = ?",
                BookingStatus.CANCELLED, 90001L);
        jdbcTemplate.update("INSERT INTO booking (id, staff_id, start_at, status) VALUES (?, ?, ?, ?)",
                90004L, staffId, slotTs, BookingStatus.CONFIRMED);

        Integer activeCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking WHERE staff_id = ? AND start_at = ? AND status = ?",
                Integer.class, staffId, slotTs, BookingStatus.CONFIRMED);
        assertThat(activeCount).isEqualTo(1);
    }
}
