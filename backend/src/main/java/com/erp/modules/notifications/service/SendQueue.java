package com.erp.modules.notifications.service;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs sending work on its own threads after the business transaction commits, so a slow provider
 * never holds up a sale or the event poller. A restart loses what is waiting; its record stays
 * PENDING.
 */
@Component
public class SendQueue {

    private static final Logger log = LoggerFactory.getLogger(SendQueue.class);
    private static final int THREADS = 2;
    private static final int QUEUE = 2000;

    /** Private, not a bean: a bean here would replace Spring Boot's own task executor. */
    private final ExecutorService senders = new ThreadPoolExecutor(THREADS, THREADS, 0,
            TimeUnit.SECONDS, new LinkedBlockingQueue<>(QUEUE),
            Thread.ofPlatform().name("alert-sender-", 1).daemon(true).factory());

    /**
     * Nothing runs if the current transaction rolls back.
     *
     * @param what names the work in the log
     */
    public void afterCommit(String what, Runnable work) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            queue(what, work);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                queue(what, work);
            }
        });
    }

    private void queue(String what, Runnable work) {
        try {
            senders.execute(() -> {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    log.error("Sending: {} could not be completed", what, e);
                }
            });
        } catch (RejectedExecutionException full) {
            log.error("Sending: too many messages waiting; {} stays pending", what);
        }
    }

    @PreDestroy
    void stop() {
        senders.shutdown();
        try {
            if (!senders.awaitTermination(15, TimeUnit.SECONDS)) {
                log.warn("Sending: stopped with messages still waiting; they stay pending.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
