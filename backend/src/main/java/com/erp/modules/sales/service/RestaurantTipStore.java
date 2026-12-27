package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantTipDto;
import com.erp.modules.sales.domain.dto.TipBalanceDto;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reads and writes behind waiters' tips (ADR-0085 A-5). Plain SQL, always by company, like
 * {@link TillCashStore}: the money's account belongs to another module, and a tip row only ever
 * changes by being voided. The caller has already checked the order, shift or branch it passes.
 *
 * <p>What a waiter is owed is kept per branch: tips not voided, less what was paid out of a drawer
 * of that branch.
 */
@Component
public class RestaurantTipStore {

    /** Where a tip's money goes: the cash book account and its ledger account. */
    public record MoneyAccount(Long id, Long glAccountId) {}

    /** A tip as far as voiding it needs to know. */
    public record Tip(Long id, String uid, Long branchId, Long sessionId, Long waiterId,
                      BigDecimal amount, String journalUid, boolean voided) {}

    private static final String LIST = """
            SELECT t.*, o.uid AS order_uid, o.order_number, w.uid AS waiter_uid,
                   w.display_name AS waiter_name, c.display_name AS taker
            FROM restaurant_tips t
            JOIN restaurant_orders o ON o.id = t.restaurant_order_id
            JOIN app_users w         ON w.id = t.waiter_id
            LEFT JOIN app_users c    ON c.id = t.created_by
            WHERE t.company_id = ?
            """;

    private static final RowMapper<RestaurantTipDto> DTO = (rs, n) -> new RestaurantTipDto(
            rs.getString("uid"), rs.getString("order_uid"), rs.getString("order_number"),
            rs.getString("waiter_uid"), rs.getString("waiter_name"),
            TenderType.valueOf(rs.getString("tender_type")), rs.getBigDecimal("amount"),
            rs.getString("currency"), rs.getString("reference"),
            rs.getTimestamp("created_at").toInstant(), rs.getString("taker"),
            rs.getTimestamp("voided_at") != null, rs.getString("void_reason"));

    private final JdbcTemplate jdbc;

    public RestaurantTipStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---- where the money goes ------------------------------------------------------

    /** The cash book account the tills' cash goes to. */
    @Transactional(readOnly = true)
    public Optional<MoneyAccount> drawerAccount(Long companyId) {
        return account("""
                SELECT a.id, a.gl_account_id
                FROM gl_configs g
                JOIN cash_bank_accounts a ON a.company_id = g.company_id
                                         AND a.gl_account_id = g.account_id
                WHERE g.company_id = ? AND g.config_key = 'CASH'
                """, companyId);
    }

    /** An account whose ledger account can take a posting; empty otherwise, as for a sale. */
    @Transactional(readOnly = true)
    public Optional<MoneyAccount> account(Long companyId, Long accountId) {
        return account("""
                SELECT a.id, a.gl_account_id
                FROM cash_bank_accounts a
                JOIN chart_of_accounts c ON c.id = a.gl_account_id AND c.company_id = a.company_id
                WHERE a.company_id = ? AND a.id = ? AND c.is_active
                """, companyId, accountId);
    }

    private Optional<MoneyAccount> account(String sql, Object... args) {
        return jdbc.query(sql, (rs, n) -> new MoneyAccount(rs.getLong(1), rs.getLong(2)), args)
                .stream().findFirst();
    }

    // ---- tips ------------------------------------------------------------------------

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(String uid, PosSession session, Long orderId, Long waiterId, TenderType tender,
                     MoneyAccount account, BigDecimal amount, String currency, String reference,
                     String journalUid, Long actorId, Instant takenAt) {
        jdbc.update("""
                INSERT INTO restaurant_tips (uid, company_id, branch_id, pos_session_id,
                    restaurant_order_id, waiter_id, tender_type, cash_bank_account_id, amount,
                    currency, reference, journal_entry_uid, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?, now()))
                """, uid, session.getCompanyId(), session.getBranchId(), session.getId(), orderId,
                waiterId, tender.name(), account.id(), amount, currency, reference, journalUid,
                actorId, takenAt == null ? null : java.sql.Timestamp.from(takenAt));
    }

    // ---- tips of a sale posted after its shift closed (ADR-0076, ADR-0085 D-7) -----------

    /**
     * Cash tips of offline sales posted into a shift after it closed. A tip and its sale carry the
     * same time, which is how they are told from tips taken while the shift was open.
     */
    private static final String LATE_CASH_TIPS = """
             FROM restaurant_tips t
             JOIN restaurant_orders o ON o.id = t.restaurant_order_id
             JOIN sales_invoices i    ON i.id = o.sales_invoice_id
             WHERE i.company_id = ? AND i.pos_session_id = ? AND t.pos_session_id = i.pos_session_id
               AND i.synced_at > ? AND t.tender_type = 'CASH' AND t.voided_at IS NULL
               AND t.created_at BETWEEN i.finalised_at - INTERVAL '1 millisecond'
                                    AND i.finalised_at + INTERVAL '1 millisecond'
            """;

    /** The cash tips that came with one late sale, and the uid of the first; 0 when none. */
    public record LateTips(BigDecimal cash, String firstUid) {}

    @Transactional(readOnly = true)
    public LateTips lateCashTipsOf(PosSession session, Long invoiceId) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(t.amount), 0), MIN(t.uid)" + LATE_CASH_TIPS
                        + " AND i.id = ?",
                (rs, n) -> new LateTips(rs.getBigDecimal(1), rs.getString(2)),
                session.getCompanyId(), session.getId(),
                java.sql.Timestamp.from(session.getClosedAt()), invoiceId);
    }

    /**
     * Cash tips already moved out of the shift's over by earlier late sales. Voiding such a sale
     * leaves its tip, and the tip's reclass, where they are, so the sale's status does not matter.
     */
    @Transactional(readOnly = true)
    public BigDecimal reclassedLateCashTips(PosSession session, Long excludeInvoiceId) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(t.amount), 0)" + LATE_CASH_TIPS
                        + " AND i.id <> ?", BigDecimal.class, session.getCompanyId(), session.getId(),
                java.sql.Timestamp.from(session.getClosedAt()), excludeInvoiceId);
    }

    @Transactional(readOnly = true)
    public List<RestaurantTipDto> ofOrder(Long companyId, Long orderId) {
        return jdbc.query(LIST + " AND t.restaurant_order_id = ? ORDER BY t.created_at, t.id", DTO,
                companyId, orderId);
    }

    @Transactional(readOnly = true)
    public Optional<RestaurantTipDto> byUid(Long companyId, String uid) {
        return jdbc.query(LIST + " AND t.uid = ?", DTO, companyId, uid).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public Optional<Tip> find(Long companyId, String uid) {
        return jdbc.query("SELECT * FROM restaurant_tips WHERE company_id = ? AND uid = ?",
                (rs, n) -> new Tip(rs.getLong("id"), rs.getString("uid"), rs.getLong("branch_id"),
                        rs.getLong("pos_session_id"), rs.getLong("waiter_id"),
                        rs.getBigDecimal("amount"), rs.getString("journal_entry_uid"),
                        rs.getTimestamp("voided_at") != null), companyId, uid).stream().findFirst();
    }

    /** False when it was already voided. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markVoided(Long companyId, Long tipId, String reason, Long actorId) {
        return jdbc.update("""
                UPDATE restaurant_tips
                SET voided_at = now(), voided_by = ?, void_reason = ?, updated_at = now(),
                    updated_by = ?, version = version + 1
                WHERE company_id = ? AND id = ? AND voided_at IS NULL
                """, actorId, reason, actorId, companyId, tipId) == 1;
    }

    /** The shift's tips by payment type; a type with none is left out. */
    @Transactional(readOnly = true)
    public Map<TenderType, BigDecimal> ofSession(PosSession session) {
        Map<TenderType, BigDecimal> sums = new EnumMap<>(TenderType.class);
        jdbc.query("""
                SELECT tender_type, SUM(amount) FROM restaurant_tips
                WHERE company_id = ? AND pos_session_id = ? AND voided_at IS NULL
                GROUP BY tender_type
                """, rs -> {
                    sums.put(TenderType.valueOf(rs.getString(1)), rs.getBigDecimal(2));
                }, session.getCompanyId(), session.getId());
        return sums;
    }

    // ---- what waiters are owed -----------------------------------------------------------

    /**
     * Makes payouts to one waiter, and voids of their tips, wait for each other, so that two tills
     * cannot hand out the same tips. Taken after the shift's lock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockWaiter(Long waiterId) {
        jdbc.queryForList("SELECT id FROM app_users WHERE id = ? FOR NO KEY UPDATE", waiterId);
    }

    @Transactional(readOnly = true)
    public BigDecimal unpaid(Long companyId, Long branchId, Long waiterId) {
        return jdbc.queryForObject("""
                SELECT COALESCE((SELECT SUM(t.amount) FROM restaurant_tips t
                                 WHERE t.company_id = ? AND t.branch_id = ? AND t.waiter_id = ?
                                   AND t.voided_at IS NULL), 0)
                     - COALESCE((SELECT SUM(p.amount) FROM pos_session_payouts p
                                 WHERE p.company_id = ? AND p.branch_id = ?
                                   AND p.tip_waiter_id = ?), 0)
                """, BigDecimal.class, companyId, branchId, waiterId, companyId, branchId, waiterId);
    }

    /** Every waiter of the branch who is owed tips. */
    @Transactional(readOnly = true)
    public List<TipBalanceDto> balances(Long companyId, Long branchId) {
        return jdbc.query("""
                SELECT w.uid, w.display_name, SUM(x.amount) AS unpaid
                FROM (SELECT waiter_id, amount FROM restaurant_tips
                      WHERE company_id = ? AND branch_id = ? AND voided_at IS NULL
                      UNION ALL
                      SELECT tip_waiter_id, -amount FROM pos_session_payouts
                      WHERE company_id = ? AND branch_id = ? AND tip_waiter_id IS NOT NULL) x
                JOIN app_users w ON w.id = x.waiter_id
                GROUP BY w.uid, w.display_name
                HAVING SUM(x.amount) <> 0
                ORDER BY w.display_name, w.uid
                """, (rs, n) -> new TipBalanceDto(rs.getString(1), rs.getString(2),
                        rs.getBigDecimal(3)), companyId, branchId, companyId, branchId);
    }
}
