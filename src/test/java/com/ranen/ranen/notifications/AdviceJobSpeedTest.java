package com.ranen.ranen.notifications;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class AdviceJobSpeedTest {

    private static final int PLOTS = 200;
    private static final int LATENCY_MS = 200;   // pretend each SMS takes this long

    // A fake sender that waits, like a real network call would.
    static class SlowSmsSender implements SmsSender {
        final AtomicInteger sends = new AtomicInteger();

        @Override
        public SendReceipt send(String phone, String message) {
            try {
                Thread.sleep(LATENCY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            sends.incrementAndGet();
            return new SendReceipt("slow", java.math.BigDecimal.ZERO, 1);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        SlowSmsSender slowSmsSender() {
            return new SlowSmsSender();
        }
    }

    @Autowired AdviceRepository repository;
    @Autowired JdbcClient jdbc;
    @Autowired SlowSmsSender sender;

    private void resetData() {
        // Safety net: this test deletes every row, so it must only run on the test database.
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");

        jdbc.sql("DELETE FROM sms_log").update();
        jdbc.sql("DELETE FROM harvests").update();
        jdbc.sql("DELETE FROM crop_plots").update();
        for (int i = 0; i < PLOTS; i++) {
            jdbc.sql("INSERT INTO crop_plots (phone_number, crop, planted_date) "
                            + "VALUES (:phone, 'Cassava', CURRENT_DATE - 35)")
                    .param("phone", "+254733" + String.format("%06d", i))
                    .update();
        }
        sender.sends.set(0);
    }

    @Test
    void howLongDoesTheJobTake() {
        System.out.printf("%n%d messages, %d ms per send%n", PLOTS, LATENCY_MS);
        System.out.printf("%-12s %10s %14s%n", "workers", "seconds", "messages/sec");

        for (int workers : new int[] {1, 5, 10, 25, 50}) {
            resetData();
            AdviceJob job = new AdviceJob(repository, sender, workers);

            long start = System.nanoTime();
            int sent = job.run();
            double seconds = (System.nanoTime() - start) / 1_000_000_000.0;
            job.shutdown();

            assertEquals(PLOTS, sent, "messages reported by the job");
            assertEquals(PLOTS, sender.sends.get(), "messages actually sent");
            System.out.printf("%-12d %10.2f %14.1f%n", workers, seconds, PLOTS / seconds);
        }

        jdbc.sql("DELETE FROM sms_log").update();
        jdbc.sql("DELETE FROM crop_plots").update();
    }
}
