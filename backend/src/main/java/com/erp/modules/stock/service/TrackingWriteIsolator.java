package com.erp.modules.stock.service;

import com.erp.platform.events.IdempotencyGuard;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a secondary write (a lot / serial row on a goods receipt) so that its failure cannot undo
 * the primary work of the same outbox dispatch (G-12), and so that it is written at most once.
 *
 * <p><b>Why not a try/catch, and why not a savepoint.</b> The tracking services are
 * {@code MANDATORY}: they join the caller's transaction, and an exception through that proxy marks
 * the whole transaction rollback-only - catching it afterwards does not save the stock receipt.
 * A nested transaction (savepoint) would be the textbook answer, but Spring's JPA transaction
 * manager with Hibernate does not support savepoints ({@code NestedTransactionNotSupported}).
 *
 * <p><b>So the write runs in its own transaction ({@code REQUIRES_NEW})</b> together with an
 * idempotency marker (the {@code processed_events} table, consumer {@value #CONSUMER}, key a hash
 * of the event and the write). Both commit or both roll back. A separately committed write would
 * otherwise survive a retry of the receipt event (its own transaction rolled back, or its commit
 * failed) and, a lot quantity not being idempotent, be added twice; with the marker the retry
 * finds it and skips. The marker is also what the Posting Exceptions re-post checks.
 */
@Component
public class TrackingWriteIsolator {

    static final String CONSUMER = "STOCK.GR_TRACKING";

    private static final Logger log = LoggerFactory.getLogger(TrackingWriteIsolator.class);

    private final IdempotencyGuard guard;
    private final TransactionTemplate ownTransaction;

    public TrackingWriteIsolator(IdempotencyGuard guard,
                                 PlatformTransactionManager transactionManager) {
        this.guard = guard;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.ownTransaction = template;
    }

    /** A 26-character marker key (the width of {@code processed_events.event_uid}). */
    public static String key(String eventUid, String discriminator) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest((eventUid + "|" + discriminator).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) {
                hex.append(String.format("%02x", b));
            }
            return hex.substring(0, 26);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Runs {@code write} once per {@code key} in a transaction of its own.
     *
     * @return {@code null} when the write succeeded or had already been done; otherwise the
     *         failure (that transaction rolled back, the caller's is untouched)
     */
    public RuntimeException attempt(String key, Runnable write) {
        try {
            ownTransaction.executeWithoutResult(status -> writeOnce(key, write));
            return null;
        } catch (RuntimeException ex) {
            log.warn("Isolated write failed and was rolled back: {}", ex.getMessage());
            return ex;
        }
    }

    /**
     * Runs {@code write} unless its marker exists, then records the marker - in the CURRENT
     * transaction (the re-post path); a failure propagates.
     *
     * @return true when the write ran, false when it had already been done
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean writeOnce(String key, Runnable write) {
        if (key != null && guard.alreadyProcessed(CONSUMER, key)) {
            return false;
        }
        write.run();
        if (key != null) {
            guard.markProcessed(CONSUMER, key);
        }
        return true;
    }
}
