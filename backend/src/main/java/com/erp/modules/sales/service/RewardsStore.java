package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PointEntryDto;
import com.erp.modules.sales.domain.dto.VoucherRowDto;
import com.erp.platform.common.domain.Ulid;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The rows of customer points and gift vouchers (ADR-0086, V145). Balances are only ever changed
 * under a row lock or by a guarded update, so two tills cannot spend the same money. Every
 * statement is fenced by the company of the record the caller loaded.
 */
@Component
public class RewardsStore {

    /** A company's settings; {@link #OFF} until somebody saves them. */
    public record Settings(boolean pointsEnabled, BigDecimal spendPerPoint, BigDecimal pointValue,
                           int minPointsToUse, int pointsExpiryMonths, boolean vouchersEnabled,
                           int voucherExpiryMonths, boolean refundToVoucher) {

        public static final Settings OFF = new Settings(false, new BigDecimal("1000"),
                BigDecimal.TEN, 100, 12, false, 12, false);
    }

    /** A customer as far as points need to know. */
    public record Member(Long id, String uid, Long companyId, boolean walkIn, int points) {}

    public record Voucher(Long id, String uid, Long companyId, Long branchId, String last4,
                          String kind, Long customerId, BigDecimal initialAmount, BigDecimal balance,
                          String currency, LocalDate expiresOn, String status) {

        public boolean expiredOn(LocalDate today) {
            return "EXPIRED".equals(status) || expiresOn.isBefore(today);
        }
    }

    /** One movement to write against a voucher. */
    public record VoucherEntry(String type, BigDecimal amount, Long sessionId, String tenderType,
                               Long accountId, String reference, Long invoiceId, Long returnId,
                               String reason, Long approvedBy, String idempotencyKey,
                               String journalUid) {

        static VoucherEntry of(String type, BigDecimal amount) {
            return new VoucherEntry(type, amount, null, null, null, null, null, null, null, null,
                    null, null);
        }

        VoucherEntry onSale(Long invoice, Long saleReturn) {
            return new VoucherEntry(type, amount, sessionId, tenderType, accountId, reference,
                    invoice, saleReturn, reason, approvedBy, idempotencyKey, journalUid);
        }

        VoucherEntry journal(String uid) {
            return new VoucherEntry(type, amount, sessionId, tenderType, accountId, reference,
                    invoiceId, returnId, reason, approvedBy, idempotencyKey, uid);
        }
    }

    /** Money one voucher paid on one sale, not yet given back. */
    public record VoucherSpend(Long voucherId, BigDecimal amount) {}

    private final JdbcTemplate jdbc;

    public RewardsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---- settings --------------------------------------------------------------

    public Settings settings(Long companyId) {
        return jdbc.query("""
                SELECT points_enabled, spend_per_point, point_value, min_points_to_use,
                       points_expiry_months, vouchers_enabled, voucher_expiry_months,
                       refund_to_voucher
                FROM customer_reward_settings WHERE company_id = ?
                """, (rs, n) -> new Settings(rs.getBoolean(1), rs.getBigDecimal(2),
                        rs.getBigDecimal(3), rs.getInt(4), rs.getInt(5), rs.getBoolean(6),
                        rs.getInt(7), rs.getBoolean(8)), companyId)
                .stream().findFirst().orElse(Settings.OFF);
    }

    public void saveSettings(Long companyId, Settings s, Long actor) {
        jdbc.update("""
                INSERT INTO customer_reward_settings (uid, company_id, points_enabled,
                    spend_per_point, point_value, min_points_to_use, points_expiry_months,
                    vouchers_enabled, voucher_expiry_months, refund_to_voucher, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (company_id) DO UPDATE SET
                    points_enabled = EXCLUDED.points_enabled,
                    spend_per_point = EXCLUDED.spend_per_point,
                    point_value = EXCLUDED.point_value,
                    min_points_to_use = EXCLUDED.min_points_to_use,
                    points_expiry_months = EXCLUDED.points_expiry_months,
                    vouchers_enabled = EXCLUDED.vouchers_enabled,
                    voucher_expiry_months = EXCLUDED.voucher_expiry_months,
                    refund_to_voucher = EXCLUDED.refund_to_voucher,
                    version = customer_reward_settings.version + 1,
                    updated_at = now(), updated_by = EXCLUDED.created_by
                """, Ulid.next(), companyId, s.pointsEnabled(), s.spendPerPoint(), s.pointValue(),
                s.minPointsToUse(), s.pointsExpiryMonths(), s.vouchersEnabled(),
                s.voucherExpiryMonths(), s.refundToVoucher(), actor);
    }

    public boolean anyPointsHeld(Long companyId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM customers WHERE company_id = ? AND loyalty_points <> 0)",
                Boolean.class, companyId));
    }

    // ---- points ----------------------------------------------------------------

    /**
     * The walk-in is the ONE counter customer: the company's first active cash customer, the same one
     * the tills start every sale with. The kind alone will not do, because a named customer who pays
     * cash has it too, and those are the people points are for.
     */
    private static final String MEMBER = """
            SELECT id, uid, company_id,
                   id = COALESCE((SELECT MIN(w.id) FROM customers w
                                  WHERE w.company_id = customers.company_id
                                    AND w.customer_kind = 'CASH_WALK_IN' AND w.status = 'ACTIVE'), -1),
                   loyalty_points
            FROM customers
            """;

    public Optional<Member> member(Long companyId, Long customerId) {
        return jdbc.query(MEMBER + "WHERE company_id = ? AND id = ?", RewardsStore::mapMember,
                companyId, customerId).stream().findFirst();
    }

    /** By uid alone: the caller checks the company of what comes back. */
    public Optional<Member> memberByUid(String uid) {
        return jdbc.query(MEMBER + "WHERE uid = ?", RewardsStore::mapMember, uid)
                .stream().findFirst();
    }

    private static Member mapMember(ResultSet rs, int n) throws SQLException {
        return new Member(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getBoolean(4),
                rs.getInt(5));
    }

    /**
     * Moves a customer's balance. Unless {@code mayGoBelowZero}, a spend that the balance does not
     * cover changes nothing and answers false; the update itself is the guard, so two spends at
     * once cannot both succeed on the same points.
     */
    public boolean movePoints(Long companyId, Long customerId, int delta, boolean mayGoBelowZero) {
        return jdbc.update("""
                UPDATE customers SET loyalty_points = loyalty_points + ?, version = version + 1
                WHERE company_id = ? AND id = ? AND (? OR loyalty_points + ? >= 0)
                """, delta, companyId, customerId, mayGoBelowZero || delta > 0, delta) == 1;
    }

    public String addPointEntry(Long companyId, Long branchId, Long customerId, String type,
                                int points, BigDecimal amount, String currency, Long invoiceId,
                                Long returnId, String reason, String journalUid, Long actor) {
        String uid = Ulid.next();
        jdbc.update("""
                INSERT INTO customer_point_entries (uid, company_id, branch_id, customer_id,
                    entry_type, points, amount, currency, sales_invoice_id, pos_sale_return_id,
                    reason, journal_entry_uid, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, uid, companyId, branchId, customerId, type, points, amount.abs(), currency,
                invoiceId, returnId, reason, journalUid, actor);
        return uid;
    }

    /** Points of one kind written for a sale or its returns, signed. */
    public int pointsOnSale(Long companyId, Long invoiceId, String type) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(points), 0) FROM customer_point_entries
                WHERE company_id = ? AND sales_invoice_id = ? AND entry_type = ?
                """, Integer.class, companyId, invoiceId, type);
    }

    /** Money value of one kind of point entry on a sale. */
    public BigDecimal moneyOfPoints(Long companyId, Long invoiceId, String type) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM customer_point_entries
                WHERE company_id = ? AND sales_invoice_id = ? AND entry_type = ?
                """, BigDecimal.class, companyId, invoiceId, type);
    }

    public List<PointEntryDto> latestPointEntries(Long companyId, Long customerId) {
        return jdbc.query("""
                SELECT e.uid, e.entry_type, e.points, e.amount, e.currency, i.uid, e.reason,
                       e.created_at
                FROM customer_point_entries e
                LEFT JOIN sales_invoices i
                       ON i.id = e.sales_invoice_id AND i.company_id = e.company_id
                WHERE e.company_id = ? AND e.customer_id = ?
                ORDER BY e.created_at DESC, e.id DESC
                LIMIT 100
                """, (rs, n) -> new PointEntryDto(rs.getString(1), rs.getString(2), rs.getInt(3),
                        rs.getBigDecimal(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getTimestamp(8).toInstant()), companyId, customerId);
    }

    /** Customers holding points whose last purchase or use is older than the company allows. */
    public List<Long> lapsedMembers(Long companyId, Timestamp cutOff, Long only) {
        List<Object> args = new ArrayList<>(List.of(companyId, cutOff));
        String one = "";
        if (only != null) {
            one = " AND c.id = ?";
            args.add(only);
        }
        args.add(cutOff);
        return jdbc.queryForList("""
                SELECT c.id FROM customers c
                WHERE c.company_id = ? AND c.loyalty_points > 0
                  AND NOT EXISTS (SELECT 1 FROM customer_point_entries e
                                  WHERE e.company_id = c.company_id AND e.customer_id = c.id
                                    AND e.entry_type IN ('EARNED','USED','ADJUSTED')
                                    AND e.created_at >= ?)
                """ + one + """
                  AND NOT EXISTS (SELECT 1 FROM sales_invoices i
                                  WHERE i.company_id = c.company_id AND i.customer_id = c.id
                                    AND i.status = 'FINALISED' AND i.finalised_at >= ?)
                """, Long.class, args.toArray());
    }

    public List<Long> companiesWithSettings() {
        return jdbc.queryForList("SELECT company_id FROM customer_reward_settings", Long.class);
    }

    // ---- returns ---------------------------------------------------------------

    /** What the sale had had returned before this return. */
    public BigDecimal returnedBefore(Long companyId, Long invoiceId, Long returnId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(gross_amount), 0) FROM pos_sale_returns
                WHERE company_id = ? AND sales_invoice_id = ? AND id <> ?
                """, BigDecimal.class, companyId, invoiceId, returnId);
    }

    public void setReturnSplit(Long companyId, Long returnId, BigDecimal voucher,
                               BigDecimal points) {
        jdbc.update("""
                UPDATE pos_sale_returns SET voucher_refund_amount = ?, points_refund_amount = ?
                WHERE company_id = ? AND id = ?
                """, voucher, points, companyId, returnId);
    }

    /** Where the money of a return went, and the points it took back. */
    public record ReturnSplit(BigDecimal voucher, BigDecimal points, int pointsTakenBack,
                              LocalDate voucherExpiresOn) {}

    public ReturnSplit returnSplit(Long companyId, Long returnId) {
        return jdbc.queryForObject("""
                SELECT r.voucher_refund_amount, r.points_refund_amount,
                       (SELECT COALESCE(-SUM(e.points), 0) FROM customer_point_entries e
                        WHERE e.company_id = r.company_id AND e.pos_sale_return_id = r.id
                          AND e.entry_type = 'TAKEN_BACK'),
                       (SELECT v.expires_on FROM gift_voucher_entries g
                        JOIN gift_vouchers v ON v.id = g.gift_voucher_id
                                            AND v.company_id = g.company_id
                        WHERE g.company_id = r.company_id AND g.pos_sale_return_id = r.id
                          AND g.entry_type = 'REFUND')
                FROM pos_sale_returns r
                WHERE r.company_id = ? AND r.id = ?
                """, (rs, n) -> new ReturnSplit(rs.getBigDecimal(1), rs.getBigDecimal(2),
                        rs.getInt(3), rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate()),
                companyId, returnId);
    }

    /** Voucher money one shift took in ({@code SOLD}) and handed back ({@code CANCELLED}). */
    public record ShiftMoney(String type, String tenderType, BigDecimal amount) {}

    public List<ShiftMoney> voucherMoneyOfShift(Long companyId, Long sessionId) {
        return jdbc.query("""
                SELECT entry_type, tender_type, SUM(amount) FROM gift_voucher_entries
                WHERE company_id = ? AND pos_session_id = ?
                  AND entry_type IN ('SOLD','CANCELLED')
                GROUP BY entry_type, tender_type
                ORDER BY entry_type, tender_type
                """, (rs, n) -> new ShiftMoney(rs.getString(1), rs.getString(2),
                        rs.getBigDecimal(3)), companyId, sessionId);
    }

    // ---- vouchers --------------------------------------------------------------

    private static final String VOUCHER = """
            SELECT id, uid, company_id, branch_id, code_last4, kind, customer_id, initial_amount,
                   balance_amount, currency, expires_on, status
            FROM gift_vouchers
            """;

    private static Voucher mapVoucher(ResultSet rs, int n) throws SQLException {
        long customer = rs.getLong(7);
        Long customerId = rs.wasNull() ? null : customer;
        return new Voucher(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4),
                rs.getString(5), rs.getString(6), customerId, rs.getBigDecimal(8),
                rs.getBigDecimal(9), rs.getString(10), rs.getDate(11).toLocalDate(),
                rs.getString(12));
    }

    public Optional<Voucher> voucherByHash(Long companyId, String hash) {
        return jdbc.query(VOUCHER + "WHERE company_id = ? AND code_hash = ?",
                RewardsStore::mapVoucher, companyId, hash).stream().findFirst();
    }

    /** As {@link #voucherByHash}, holding the row until the transaction ends. */
    public Optional<Voucher> lockVoucherByHash(Long companyId, String hash) {
        return jdbc.query(VOUCHER + "WHERE company_id = ? AND code_hash = ? FOR UPDATE",
                RewardsStore::mapVoucher, companyId, hash).stream().findFirst();
    }

    public Optional<Voucher> lockVoucher(Long companyId, Long id) {
        return jdbc.query(VOUCHER + "WHERE company_id = ? AND id = ? FOR UPDATE",
                RewardsStore::mapVoucher, companyId, id).stream().findFirst();
    }

    /** By uid alone: the caller checks the company of what comes back. */
    public Optional<Voucher> voucherByUid(String uid) {
        return jdbc.query(VOUCHER + "WHERE uid = ?", RewardsStore::mapVoucher, uid)
                .stream().findFirst();
    }

    public Long insertVoucher(String uid, Long companyId, Long branchId, String hash, String last4,
                              String kind, Long customerId, BigDecimal amount, String currency,
                              LocalDate expiresOn, Long actor) {
        return jdbc.queryForObject("""
                INSERT INTO gift_vouchers (uid, company_id, branch_id, code_hash, code_last4, kind,
                    customer_id, initial_amount, balance_amount, currency, expires_on, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, Long.class, uid, companyId, branchId, hash, last4, kind, customerId, amount,
                amount, currency, expiresOn, actor);
    }

    /** The caller holds the row lock. */
    public void setVoucher(Voucher v, BigDecimal balance, String status, LocalDate expiresOn,
                           Long actor) {
        jdbc.update("""
                UPDATE gift_vouchers SET balance_amount = ?, status = ?, expires_on = ?,
                       version = version + 1, updated_at = now(), updated_by = ?
                WHERE company_id = ? AND id = ?
                """, balance, status, expiresOn, actor, v.companyId(), v.id());
    }

    /** A new code for the same voucher; the old one stops working. */
    public void setCode(Voucher v, String hash, String last4, Long actor) {
        jdbc.update("""
                UPDATE gift_vouchers SET code_hash = ?, code_last4 = ?, version = version + 1,
                       updated_at = now(), updated_by = ?
                WHERE company_id = ? AND id = ?
                """, hash, last4, actor, v.companyId(), v.id());
    }

    public void addVoucherEntry(Voucher v, Long branchId, VoucherEntry e, Long actor) {
        jdbc.update("""
                INSERT INTO gift_voucher_entries (uid, company_id, branch_id, gift_voucher_id,
                    entry_type, amount, pos_session_id, tender_type, cash_bank_account_id, reference,
                    sales_invoice_id, pos_sale_return_id, reason, approved_by, idempotency_key,
                    journal_entry_uid, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, Ulid.next(), v.companyId(), branchId, v.id(), e.type(), e.amount(),
                e.sessionId(), e.tenderType(), e.accountId(), e.reference(), e.invoiceId(),
                e.returnId(), e.reason(), e.approvedBy(), e.idempotencyKey(), e.journalUid(), actor);
    }

    /** Serialises requests carrying one key, until the transaction ends. */
    public void lockKey(Long companyId, String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, ?))", rs -> { },
                "voucher:" + key, companyId);
    }

    /** The voucher an earlier request with this key made, with who made it. */
    public record Issued(Long voucherId, Long createdBy) {}

    public Optional<Issued> issuedWithKey(Long companyId, String key) {
        return jdbc.query("""
                SELECT gift_voucher_id, created_by FROM gift_voucher_entries
                WHERE company_id = ? AND idempotency_key = ?
                """, (rs, n) -> new Issued(rs.getLong(1), rs.getLong(2)), companyId, key)
                .stream().findFirst();
    }

    /** Sold or refunded onto, and nothing since. */
    public boolean untouched(Voucher v) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT NOT EXISTS (SELECT 1 FROM gift_voucher_entries
                                   WHERE company_id = ? AND gift_voucher_id = ?
                                     AND entry_type NOT IN ('SOLD','REFUND'))
                """, Boolean.class, v.companyId(), v.id()));
    }

    /** The sale of a voucher, when it was sold in a shift that is still open. */
    public record OpenSale(Long sessionId, String sessionUid, Long branchId, String tenderType,
                           Long accountId) {}

    public Optional<OpenSale> soldInOpenShift(Voucher v) {
        return jdbc.query("""
                SELECT s.id, s.uid, e.branch_id, e.tender_type, e.cash_bank_account_id
                FROM gift_voucher_entries e
                JOIN pos_sessions s ON s.id = e.pos_session_id AND s.company_id = e.company_id
                WHERE e.company_id = ? AND e.gift_voucher_id = ? AND e.entry_type = 'SOLD'
                  AND s.status = 'OPEN'
                """, (rs, n) -> new OpenSale(rs.getLong(1), rs.getString(2), rs.getLong(3),
                        rs.getString(4), rs.getLong(5)), v.companyId(), v.id())
                .stream().findFirst();
    }

    /** What each voucher paid on a sale and has not had back. */
    public List<VoucherSpend> spentOnSale(Long companyId, Long invoiceId) {
        return jdbc.query("""
                SELECT gift_voucher_id,
                       SUM(CASE WHEN entry_type = 'USED' THEN amount ELSE -amount END)
                FROM gift_voucher_entries
                WHERE company_id = ? AND sales_invoice_id = ?
                  AND entry_type IN ('USED','GIVEN_BACK')
                GROUP BY gift_voucher_id
                HAVING SUM(CASE WHEN entry_type = 'USED' THEN amount ELSE -amount END) > 0
                ORDER BY gift_voucher_id
                """, (rs, n) -> new VoucherSpend(rs.getLong(1), rs.getBigDecimal(2)),
                companyId, invoiceId);
    }

    public List<Voucher> expiredButOpen(Long companyId, LocalDate today) {
        return jdbc.query(VOUCHER + """
                WHERE company_id = ? AND status = 'ACTIVE' AND expires_on < ? AND balance_amount > 0
                ORDER BY id
                """, RewardsStore::mapVoucher, companyId, today);
    }

    /** What the office sees: a voucher with nothing left is used up, not one that can be used. */
    private static final String ROWS = """
            FROM gift_vouchers v
            LEFT JOIN customers c ON c.id = v.customer_id AND c.company_id = v.company_id
            WHERE v.company_id = ?
              AND (CAST(? AS VARCHAR) IS NULL OR ? = CASE WHEN v.status = 'ACTIVE' AND v.balance_amount = 0
                                                    THEN 'USED' ELSE v.status END)
              AND (CAST(? AS VARCHAR) IS NULL OR v.code_last4 = UPPER(?)
                   OR LOWER(c.display_name) LIKE '%' || LOWER(?) || '%')
            """;

    public long countVouchers(Long companyId, String status, String q) {
        return jdbc.queryForObject("SELECT COUNT(*) " + ROWS, Long.class,
                companyId, status, status, q, q, q);
    }

    public List<VoucherRowDto> voucherRows(Long companyId, String status, String q, int size,
                                           long offset) {
        return jdbc.query("""
                SELECT v.uid, v.code_last4, v.kind, c.display_name, v.initial_amount, v.balance_amount,
                       v.currency, v.expires_on,
                       CASE WHEN v.status = 'ACTIVE' AND v.balance_amount = 0 THEN 'USED' ELSE v.status END,
                       v.created_at
                """ + ROWS + " ORDER BY v.created_at DESC, v.id DESC LIMIT ? OFFSET ?",
                (rs, n) -> new VoucherRowDto(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7),
                        rs.getDate(8).toLocalDate(), rs.getString(9), rs.getTimestamp(10).toInstant(),
                        null),
                companyId, status, status, q, q, q, size, offset);
    }
}
