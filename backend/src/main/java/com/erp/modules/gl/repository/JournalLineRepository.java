package com.erp.modules.gl.repository;

import com.erp.modules.gl.domain.entity.JournalLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JournalLineRepository extends JpaRepository<JournalLine, Long> {

    List<JournalLine> findByEntryIdOrderByLineNo(Long entryId);

    /**
     * Trial-balance aggregate: GROUP BY account, SUM(debit) - SUM(credit) per company
     * (ADR-0013 D-8, FR-GL-16). Hits ix_journal_lines_company_account.
     * Returns Object[] rows: [accountId, totalDebit, totalCredit].
     */
    @Query("""
            SELECT l.accountId,
                   SUM(l.debitAmount)  AS totalDebit,
                   SUM(l.creditAmount) AS totalCredit
            FROM JournalLine l
            WHERE l.companyId = :companyId
            GROUP BY l.accountId
            """)
    List<Object[]> trialBalanceSums(@Param("companyId") Long companyId);

    /**
     * Trial-balance aggregate filtered to a single fiscal period.
     * Joins journal_entries to filter by fiscal_period_id.
     */
    @Query("""
            SELECT l.accountId,
                   SUM(l.debitAmount)  AS totalDebit,
                   SUM(l.creditAmount) AS totalCredit
            FROM JournalLine l
            JOIN JournalEntry e ON e.id = l.entryId
            WHERE l.companyId = :companyId
              AND e.fiscalPeriodId = :periodId
            GROUP BY l.accountId
            """)
    List<Object[]> trialBalanceSumsByPeriod(@Param("companyId") Long companyId,
                                             @Param("periodId") Long periodId);

    /** Grand total debit and credit for a company — used to assert TB nets to zero. */
    @Query("""
            SELECT SUM(l.debitAmount), SUM(l.creditAmount)
            FROM JournalLine l
            WHERE l.companyId = :companyId
            """)
    Object[] grandTotals(@Param("companyId") Long companyId);

    /**
     * Net balance of a single GL account: SUM(debit) - SUM(credit).
     * Returns null when no lines exist — callers treat null as zero.
     * Used by CashGlReconciliationQuery (ADR-0016 D-9).
     */
    @Query("""
            SELECT SUM(l.debitAmount) - SUM(l.creditAmount)
            FROM JournalLine l
            WHERE l.companyId = :companyId
              AND l.accountId = :accountId
            """)
    BigDecimal accountBalance(@Param("companyId") Long companyId, @Param("accountId") Long accountId);

    /**
     * Debit-normal balance of one account over the entries POSTED before {@code before}
     * (ARC-01 / ARC-08): the part of a till's GL balance the cash book could not carry, because
     * it was posted before the cash book started mirroring sales. Null when no such line exists.
     */
    @Query("""
            SELECT SUM(l.debitAmount) - SUM(l.creditAmount)
            FROM JournalLine l, com.erp.modules.gl.domain.entity.JournalEntry e
            WHERE l.entryId = e.id
              AND l.companyId = :companyId
              AND l.accountId = :accountId
              AND e.postedAt < :before
            """)
    BigDecimal accountBalancePostedBefore(@Param("companyId") Long companyId,
                                          @Param("accountId") Long accountId,
                                          @Param("before") java.time.Instant before);

    /**
     * Period-windowed aggregate for Year-End Close (ADR-0019 D-3):
     * returns [accountId, sumDebit, sumCredit] for every account that has movement in
     * [fromDate, toDate] for the given company.  Used by YearEndCloseServiceImpl to compute
     * each P&L account's year balance without depending on the reporting module.
     * Hits ix_journal_entries_company_date (date window) + ix_journal_lines_company_account (group).
     */
    @Query("""
            SELECT l.accountId,
                   SUM(l.debitAmount)  AS sumDebit,
                   SUM(l.creditAmount) AS sumCredit
            FROM   JournalLine l
            JOIN   JournalEntry e ON e.id = l.entryId
            WHERE  l.companyId  = :companyId
              AND  e.postingDate BETWEEN :fromDate AND :toDate
            GROUP  BY l.accountId
            """)
    List<Object[]> periodMovementByAccount(@Param("companyId") Long companyId,
                                            @Param("fromDate")  LocalDate fromDate,
                                            @Param("toDate")    LocalDate toDate);

    /**
     * {@link #periodMovementByAccount} restricted to entries of the given source types — the GL side
     * of the sales-vs-GL revenue/VAT tie-out (ACC-02). Returns [accountId, sumDebit, sumCredit].
     */
    @Query("""
            SELECT l.accountId,
                   SUM(l.debitAmount)  AS sumDebit,
                   SUM(l.creditAmount) AS sumCredit
            FROM   JournalLine l
            JOIN   JournalEntry e ON e.id = l.entryId
            WHERE  l.companyId  = :companyId
              AND  e.postingDate BETWEEN :fromDate AND :toDate
              AND  e.sourceType IN :sourceTypes
            GROUP  BY l.accountId
            """)
    List<Object[]> periodMovementByAccountForSources(
            @Param("companyId") Long companyId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("sourceTypes") java.util.Collection<
                    com.erp.modules.gl.domain.enums.JournalSourceType> sourceTypes);

    /**
     * G-52 opening trial balance: every account's balance per branch as at {@code asOf} (posting
     * date on or before). Rows {@code [branchId (nullable), accountId, totalDebit, totalCredit]}.
     */
    @Query("""
            SELECT l.branchId, l.accountId, SUM(l.debitAmount), SUM(l.creditAmount)
            FROM JournalLine l, com.erp.modules.gl.domain.entity.JournalEntry e
            WHERE l.entryId = e.id
              AND l.companyId = :companyId
              AND e.postingDate <= :asOf
            GROUP BY l.branchId, l.accountId
            """)
    List<Object[]> balancesByBranchAndAccountAsOf(@Param("companyId") Long companyId,
                                                  @Param("asOf") java.time.LocalDate asOf);

    /**
     * G-52: debit-normal balance of one account as at {@code asOf} (posting date on or before), all
     * branches. Null when no line exists.
     */
    @Query("""
            SELECT SUM(l.debitAmount) - SUM(l.creditAmount)
            FROM JournalLine l, com.erp.modules.gl.domain.entity.JournalEntry e
            WHERE l.entryId = e.id
              AND l.companyId = :companyId
              AND l.accountId = :accountId
              AND e.postingDate <= :asOf
            """)
    BigDecimal accountBalanceAsOf(@Param("companyId") Long companyId,
                                  @Param("accountId") Long accountId,
                                  @Param("asOf") java.time.LocalDate asOf);
}
