package com.ranen.ranen.notifications;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@TestPropertySource(properties = "sms.provider=console")
class DeliveryReportTest {

    @Autowired AdviceRepository repository;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        clean();
        jdbc.sql("INSERT INTO sms_log (plot_id, template_id, status, provider_ref) "
                + "VALUES (1, 1, 'sent', 'ATXid_a'), (2, 1, 'sent', 'ATXid_b')").update();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");
        jdbc.sql("DELETE FROM sms_log").update();
    }

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }

    @Test
    void reportUpdatesOnlyTheMatchingMessage() {
        assertEquals(1, repository.recordDelivery("ATXid_a", "Success", "", "63902"));
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE provider_ref = 'ATXid_a' "
                + "AND delivery_status = 'Success' AND network_code = '63902' AND failure_reason IS NULL"));
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE provider_ref = 'ATXid_b' "
                + "AND delivery_status IS NULL"));
    }

    @Test
    void unknownMessageIdChangesNothing() {
        assertEquals(0, repository.recordDelivery("ATXid_nope", "Success", "", ""));
    }

    @Test
    void failureReasonIsStored() {
        repository.recordDelivery("ATXid_b", "Failed", "SomeReason", "63902");
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE provider_ref = 'ATXid_b' "
                + "AND delivery_status = 'Failed' AND failure_reason = 'SomeReason'"));
    }

    @Test
    void aFinalSuccessIsNeverOverwrittenByALateReport() {
        repository.recordDelivery("ATXid_a", "Success", "", "");
        assertEquals(0, repository.recordDelivery("ATXid_a", "Buffered", "", ""));
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE provider_ref = 'ATXid_a' "
                + "AND delivery_status = 'Success'"));
        // a repeated Success is harmless
        assertEquals(1, repository.recordDelivery("ATXid_a", "Success", "", ""));
    }

    @Test
    void aFailureCanStillBecomeSuccessLater() {
        repository.recordDelivery("ATXid_b", "Failed", "x", "");
        repository.recordDelivery("ATXid_b", "Success", "", "");
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE provider_ref = 'ATXid_b' "
                + "AND delivery_status = 'Success'"));
    }
}
