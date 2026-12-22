package com.erp.platform.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

/** INT-G01: the failed-events queries against real Postgres — company-scoped, newest first. */
class StuckDomainEventQueryIT extends PostgresIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-01-01T08:00:00Z");

    @Autowired private DomainEventRepository repository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IamTestData testData;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;

    private Long mine;
    private Long other;
    private int seq;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        jdbc.update("DELETE FROM domain_events");
        Organisation orgA = organisations.save(new Organisation("Stuck Events Org A"));
        Organisation orgB = organisations.save(new Organisation("Stuck Events Org B"));
        mine = companies.save(new Company(orgA, "STUCKA", "Stuck A")).getId();
        other = companies.save(new Company(orgB, "STUCKB", "Stuck B")).getId();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM domain_events");
        testData.clearAll();
    }

    @Test
    void listsOnlyTheCompanysFailedEventsNewestFirst_andRetryingOnRequest() {
        Long oldFailed = insert(mine, "FAILED", 5, T0);
        Long newFailed = insert(mine, "FAILED", 5, T0.plusSeconds(60));
        Long retrying = insert(mine, "PENDING", 2, T0.plusSeconds(30));
        insert(mine, "PENDING", 0, T0.plusSeconds(90));     // never failed — not listed
        insert(mine, "DISPATCHED", 1, T0.plusSeconds(120)); // delivered — not listed
        insert(other, "FAILED", 5, T0.plusSeconds(10));     // another tenant — never listed

        var failedOnly = repository.findNeedingAttentionByCompanyId(mine, false, PageRequest.of(0, 20));
        assertThat(failedOnly.getContent()).extracting(DomainEvent::getId)
                .containsExactly(newFailed, oldFailed);
        assertThat(failedOnly.getTotalElements()).isEqualTo(2);

        var withRetrying = repository.findNeedingAttentionByCompanyId(mine, true, PageRequest.of(0, 20));
        assertThat(withRetrying.getContent()).extracting(DomainEvent::getId)
                .containsExactly(newFailed, retrying, oldFailed);

        assertThat(repository.countByCompanyIdAndStatus(mine, DomainEventStatus.FAILED)).isEqualTo(2);
        assertThat(repository.countByCompanyIdAndStatusAndAttemptCountGreaterThan(
                mine, DomainEventStatus.PENDING, 0)).isEqualTo(1);
    }

    private Long insert(Long companyId, String status, int attempts, Instant occurredAt) {
        seq++;
        String uid = String.format("STUCKEVT%018d", seq);
        return jdbc.queryForObject("""
                INSERT INTO domain_events (uid, event_type, aggregate_type, aggregate_id,
                    aggregate_uid, company_id, payload, status, occurred_at, attempt_count)
                VALUES (?, 'TEST.STUCK', 'TEST_AGG', ?, ?, ?, '{}'::jsonb, ?, ?, ?)
                RETURNING id
                """, Long.class, uid, (long) seq, uid, companyId, status,
                java.sql.Timestamp.from(occurredAt), attempts);
    }
}
