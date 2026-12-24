package com.erp.platform.events;

import static com.erp.support.TenantFixtures.inOrganisation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * INT-G01: a parked FAILED event can be put back in the queue by a person, once its cause is
 * fixed, and the dispatcher then delivers it. Real Postgres, real dispatcher, real audit trail.
 */
@Import(FailedEventReplayIT.ReplayTestConfig.class)
class FailedEventReplayIT extends PostgresIntegrationTest {

    static final String FLAKY_EVENT_TYPE = "TEST.FLAKY";

    /** Fails while {@link #BROKEN} is set — a setup gap that someone later fixes. */
    static class FlakyHandler implements DomainEventHandler {

        static final AtomicBoolean BROKEN = new AtomicBoolean(true);
        static final AtomicInteger APPLIED = new AtomicInteger();

        @Override
        public String eventType() {
            return FLAKY_EVENT_TYPE;
        }

        @Override
        @org.springframework.transaction.annotation.Transactional(
                propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
        public void handle(DomainEvent event) {
            if (BROKEN.get()) {
                throw new IllegalStateException("simulated setup gap");
            }
            APPLIED.incrementAndGet();
        }
    }

    @TestConfiguration
    static class ReplayTestConfig {
        @Bean
        FlakyHandler flakyHandler() {
            return new FlakyHandler();
        }
    }

    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private DomainEventRepository repository;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private StuckDomainEventService stuckEvents;
    @Autowired private TransactionTemplate txTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IamTestData testData;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;

    @Value("${erp.outbox.max-attempts:5}")
    private int maxAttempts;

    private Company company;
    private Company sister;
    private Branch branch;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        FlakyHandler.BROKEN.set(true);
        FlakyHandler.APPLIED.set(0);
        Organisation org = organisations.save(new Organisation("Replay IT Org"));
        company = companies.save(new Company(org, "RPLY", "Replay IT Co"));
        sister  = companies.save(new Company(org, "RPLY2", "Replay IT Sister Co"));
        branch  = branches.save(new Branch(company, "RPLY1", "Replay IT Branch"));
        AppUser root = new AppUser("replay_root", passwordEncoder.encode("ReplayRoot1!x"), "Replay Root");
        root.setRoot(true);
        root = users.save(inOrganisation(root, org.getId()));
        RequestContext.set(new RequestContext.Principal(
                root.getId(), "replay_root", true, company.getId(), branch.getId(), null));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        FlakyHandler.BROKEN.set(true);
    }

    @Test
    void failedEvent_replayedAfterTheFix_isDeliveredOnce_andAudited() {
        DomainEvent parked = publishAndExhaust();
        assertThat(parked.getStatus()).isEqualTo(DomainEventStatus.FAILED);

        FlakyHandler.BROKEN.set(false); // the cause is fixed
        StuckDomainEventDto requeued = stuckEvents.replay(company.getId(), parked.getUid());

        assertThat(requeued.status()).isEqualTo(DomainEventStatus.PENDING);
        assertThat(requeued.attemptCount()).isZero();
        assertThat(stuckEvents.summary(company.getId()).failed()).isZero();
        Integer audits = jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs
                WHERE action = ? AND target_uid = ? AND company_id = ?
                  AND detail ->> 'previousAttemptCount' = ?
                """, Integer.class, AuditActions.OUTBOX_EVENT_REPLAYED, parked.getUid(),
                company.getId(), String.valueOf(maxAttempts));
        assertThat(audits).isEqualTo(1);

        dispatcher.poll();

        DomainEvent delivered = repository.findById(parked.getId()).orElseThrow();
        assertThat(delivered.getStatus()).isEqualTo(DomainEventStatus.DISPATCHED);
        assertThat(FlakyHandler.APPLIED.get()).isEqualTo(1);

        // Nothing left to retry: a second replay is a friendly conflict, not a second delivery.
        assertThatThrownBy(() -> stuckEvents.replay(company.getId(), parked.getUid()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already been delivered");
    }

    @Test
    void replayingAnEventStillInTheQueue_isAConflict() {
        DomainEvent parked = publishAndExhaust();
        stuckEvents.replay(company.getId(), parked.getUid()); // still broken: back in the queue

        assertThatThrownBy(() -> stuckEvents.replay(company.getId(), parked.getUid()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already queued");
    }

    @Test
    void anotherCompanysEvent_isNotFound() {
        DomainEvent parked = publishAndExhaust();

        assertThatThrownBy(() -> stuckEvents.replay(sister.getId(), parked.getUid()))
                .isInstanceOf(NotFoundException.class);
        assertThat(repository.findById(parked.getId()).orElseThrow().getStatus())
                .isEqualTo(DomainEventStatus.FAILED);
    }

    /** Publishes one flaky event and dispatches it until it is parked FAILED. */
    private DomainEvent publishAndExhaust() {
        txTemplate.executeWithoutResult(s -> outboxPublisher.publish(FLAKY_EVENT_TYPE, "TEST_AGG",
                1L, "agg-uid-flaky", company.getId(), branch.getId(), "{}"));
        Long id = repository.findAll().stream()
                .filter(e -> FLAKY_EVENT_TYPE.equals(e.getEventType()))
                .reduce((a, b) -> b)
                .map(DomainEvent::getId)
                .orElseThrow();
        for (int i = 0; i < maxAttempts; i++) {
            dispatcher.dispatchOne(id);
        }
        return repository.findById(id).orElseThrow();
    }
}
