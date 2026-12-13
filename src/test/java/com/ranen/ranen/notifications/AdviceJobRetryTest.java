package com.ranen.ranen.notifications;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class AdviceJobRetryTest {

    // A sender that can be switched into "outage" mode.
    static class FlakySmsSender implements SmsSender {
        volatile boolean failing = true;

        @Override
        public SendReceipt send(String phone, String message) {
            if (failing) {
                throw new IllegalStateException("simulated provider outage");
            }
            return new SendReceipt("ok", BigDecimal.ZERO, 1);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        FlakySmsSender flakySmsSender() {
            return new FlakySmsSender();
        }
    }

    @Autowired AdviceJob job;
    @Autowired JdbcClient jdbc;
    @Autowired FlakySmsSender sender;

    @BeforeEach
    void setUp() {
        clean();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");
        jdbc.sql("DELETE FROM sms_log").update();
        jdbc.sql("DELETE FROM harvests").update();
        jdbc.sql("DELETE FROM crop_plots").update();
    }

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }

    @Test
    void aFailedSendIsRetriedByALaterRun() {
        jdbc.sql("INSERT INTO crop_plots (phone_number, crop, planted_date) "
                + "VALUES ('+254744000001', 'Cassava', CURRENT_DATE - 35)").update();

        sender.failing = true;
        assertEquals(0, job.run(), "nothing can be sent during the outage");
        assertEquals(0, count("SELECT COUNT(*) FROM sms_log"), "a failed send must release its claim");

        sender.failing = false;
        assertEquals(1, job.run(), "the next run delivers it");
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE status = 'sent'"));

        assertEquals(0, job.run(), "and a third run sends nothing more");
    }
}
