package com.ranen.ranen.notifications;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@Service
public class AdviceJob {

    private static final Logger log = LoggerFactory.getLogger(AdviceJob.class);

    private final AdviceRepository repository;
    private final SmsSender smsSender;
    private final ExecutorService pool;

    public AdviceJob(AdviceRepository repository, SmsSender smsSender,
                     @Value("${advice.send-concurrency:10}") int concurrency) {
        this.repository = repository;
        this.smsSender = smsSender;
        this.pool = Executors.newFixedThreadPool(concurrency);
    }

    @PreDestroy
    public void shutdown() {
        pool.shutdown();
    }

    @Scheduled(cron = "0 0 7,11,15 * * *", zone = "Africa/Nairobi")
    public void scheduledRun() {
        run();
    }

    /** Returns the number of SMS actually sent (one SMS may cover several plots). */
    public int run() {
        List<DueAdvice> due = repository.findDue();

        // One SMS per farmer per identical message. Different advice is never merged.
        Map<String, List<DueAdvice>> groups = new LinkedHashMap<>();
        for (DueAdvice advice : due) {
            groups.computeIfAbsent(advice.phone() + "|" + advice.message(), k -> new ArrayList<>())
                    .add(advice);
        }

        List<Future<Integer>> results = new ArrayList<>();
        for (List<DueAdvice> group : groups.values()) {
            results.add(pool.submit(() -> processGroup(group)));
        }

        int sms = 0;
        int notices = 0;
        for (Future<Integer> result : results) {
            try {
                int covered = result.get();
                if (covered > 0) {
                    sms++;
                    notices += covered;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ExecutionException e) {
                log.error("Unexpected failure while sending advice", e.getCause());
            }
        }
        log.info("Advice job finished: {} SMS sent covering {} plot notice(s)", sms, notices);
        return sms;
    }

    // One farmer, one message text, possibly several plots. Returns how many plots the SMS covered (0 = none sent).
    private int processGroup(List<DueAdvice> group) {
        List<DueAdvice> mine = repository.claimAll(group);
        if (mine.isEmpty()) {
            return 0;   // another run won every item in this group
        }

        SendReceipt receipt;
        try {
            receipt = smsSender.send(mine.get(0).phone(), mine.get(0).message());
        } catch (Exception e) {
            // Nothing reached the farmer, so the whole group can be retried later.
            log.error("Failed to send advice for plot(s) {}",
                    mine.stream().map(DueAdvice::plotId).toList(), e);
            for (DueAdvice a : mine) {
                repository.release(a.plotId(), a.templateId());
            }
            return 0;
        }

        // The SMS is already out. Never release the claims from here on.
        for (int i = 0; i < mine.size(); i++) {
            DueAdvice a = mine.get(i);
            // Cost and parts are stored once per SMS (first row only), so spend isn't counted twice.
            SendReceipt r = (i == 0) ? receipt : new SendReceipt(receipt.providerRef(), null, null);
            try {
                repository.markSent(a.plotId(), a.templateId(), r);
            } catch (Exception e) {
                log.error("SMS sent for plot {} but recording it failed", a.plotId(), e);
            }
        }
        return mine.size();
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    public int recoverStale() {
        int n = repository.requeueStale(15);
        if (n > 0) {
            log.warn("Requeued {} message(s) stuck in 'pending' (possible crash)", n);
        }
        return n;
    }
}