package com.ranen.ranen.notifications;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@Service
public class AdviceJob {

    private static final Logger log = LoggerFactory.getLogger(AdviceJob.class);

    private final AdviceRepository repository;
    private final SmsSender smsSender;
    private final ExecutorService pool;   // the team of workers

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

    // 07:00 every day, Nairobi time.
    @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Nairobi")
    public void scheduledRun() {
        run();
    }

    public int run() {
        List<DueAdvice> due = repository.findDue();

        // Hand every message to the team. Workers pick them up as they become free.
        List<Future<Boolean>> results = new ArrayList<>();
        for (DueAdvice advice : due) {
            results.add(pool.submit(() -> process(advice)));
        }

        // Wait for all of them and count the ones actually sent.
        int sent = 0;
        for (Future<Boolean> result : results) {
            try {
                if (result.get()) {
                    sent++;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ExecutionException e) {
                log.error("Unexpected failure while sending advice", e.getCause());
            }
        }
        log.info("Advice job finished: {} message(s) sent", sent);
        return sent;
    }

    // One message, start to finish. Returns true only if THIS call sent it.
    private boolean process(DueAdvice advice) {
        // Only the worker that records the claim may send. Same rule as before.
        if (!repository.claim(advice.plotId(), advice.templateId())) {
            return false;
        }

        SendReceipt receipt;
        try {
            receipt = smsSender.send(advice.phone(), advice.message());
        } catch (Exception e) {
            // Nothing reached the farmer, so it's safe to retry later.
            log.error("Failed to send advice for plot {}", advice.plotId(), e);
            repository.release(advice.plotId(), advice.templateId());
            return false;
        }

        // The SMS is already out. Never release the claim here, or we could send it twice.
        try {
            repository.markSent(advice.plotId(), advice.templateId(), receipt);
        } catch (Exception e) {
            log.error("SMS sent for plot {} but recording it failed", advice.plotId(), e);
        }
        return true;
    }

    // Every 10 minutes, retry messages stuck 'pending' for over 15 minutes.
    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    public int recoverStale() {
        int n = repository.requeueStale(15);
        if (n > 0) {
            log.warn("Requeued {} message(s) stuck in 'pending' (possible crash)", n);
        }
        return n;
    }
}