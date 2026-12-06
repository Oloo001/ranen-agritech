package com.ranen.ranen.notifications;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class AdviceJobConcurrencyTest {

    // A fake sender that counts how many SMS each phone received.
    static class CountingSmsSender implements SmsSender {
        private final ConcurrentHashMap<String, AtomicInteger> perPhone = new ConcurrentHashMap<>();

        @Override
        public SendReceipt send(String phone, String message) {
            perPhone.computeIfAbsent(phone, p -> new AtomicInteger()).incrementAndGet();
            return new SendReceipt("test", new BigDecimal("0.80"), 1);
        }

        int total() {
            return perPhone.values().stream().mapToInt(AtomicInteger::get).sum();
        }

        int maxPerPhone() {
            return perPhone.values().stream().mapToInt(AtomicInteger::get).max().orElse(0);
        }

        void reset() {
            perPhone.clear();
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        CountingSmsSender countingSmsSender() {
            return new CountingSmsSender();
        }
    }

    @Autowired AdviceJob job;
    @Autowired JdbcClient jdbc;
    @Autowired CountingSmsSender sender;

    @BeforeEach
    void setUp() {
        // Safety net: this test deletes every plot, so it must only run on the test database.
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");

        sender.reset();
        jdbc.sql("DELETE FROM sms_log").update();
        jdbc.sql("DELETE FROM harvests").update();
        jdbc.sql("DELETE FROM crop_plots").update();
    }

    private void addPlot(String phone, String crop, int daysOld) {
        jdbc.sql("INSERT INTO crop_plots (phone_number, crop, planted_date) "
                        + "VALUES (:phone, :crop, CURRENT_DATE - CAST(:days AS int))")
                .param("phone", phone)
                .param("crop", crop)
                .param("days", daysOld)
                .update();
    }

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }

    // Runs the job from several threads at the same moment. Returns the total SMS the runs reported.
    private int raceTheJob(int threads) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGun = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                startGun.await();
                return job.run();
            }));
        }
        startGun.countDown();

        int reported = 0;
        for (Future<Integer> f : results) {
            reported += f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        return reported;
    }

    @Test
    void eachMessageIsSentExactlyOnce_evenWhenJobsRunAtTheSameTime() throws Exception {
        int plots = 50;
        for (int i = 0; i < plots; i++) {
            addPlot("+254700000" + String.format("%03d", i), "Cassava", 35);
        }

        int reported = raceTheJob(8);

        assertEquals(plots, sender.total(), "total SMS actually sent");
        assertEquals(1, sender.maxPerPhone(), "no phone should get more than one SMS");
        assertEquals(plots, reported, "total the job runs reported");
    }

    @Test
    void aFarmerWithTwoDuePlotsGetsOneSms_evenWhenJobsRaceEachOther() throws Exception {
        int farmers = 20;
        for (int i = 0; i < farmers; i++) {
            String phone = "+254711" + String.format("%06d", i);
            addPlot(phone, "Cassava", 35);
            addPlot(phone, "Cassava", 35);
        }

        int reported = raceTheJob(8);

        assertEquals(farmers, sender.total(), "one SMS per farmer");
        assertEquals(1, sender.maxPerPhone(), "no farmer should get two SMS");
        assertEquals(farmers, reported, "total the job runs reported");
        assertEquals(farmers * 2, count("SELECT COUNT(*) FROM sms_log WHERE status = 'sent'"),
                "every plot notice must be recorded as sent");
    }

    @Test
    void twoPlotsShareOneSms_andItsCostIsCountedOnce() {
        addPlot("+254722000002", "Cassava", 35);
        addPlot("+254722000002", "Cassava", 40);   // different age, same stage, same text

        assertEquals(1, job.run());

        assertEquals(1, sender.total());
        assertEquals(2, count("SELECT COUNT(*) FROM sms_log WHERE status = 'sent'"));
        assertEquals(1, count("SELECT COUNT(cost) FROM sms_log"), "cost stored on one row only");
        assertEquals(1, count("SELECT COUNT(*) FROM sms_log WHERE cost = 0.80"));
        assertEquals(1, count("SELECT COUNT(DISTINCT provider_ref) FROM sms_log"));
    }

    @Test
    void differentAdviceIsNeverMerged() {
        addPlot("+254722000003", "Cassava", 30);        // First Weeding
        addPlot("+254722000003", "Sweet potato", 30);   // Earthing Up

        assertEquals(2, job.run());
        assertEquals(2, sender.total());
    }
}