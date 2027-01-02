package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.PosSessionCountDto;
import com.erp.modules.sales.domain.dto.PosTopUpDto;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.SalesSettings;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reads and writes behind the till cash controls (ADR-0084 A): the till's safe, float top-ups,
 * what was counted at close, and the rules for reconciling. Plain SQL, always by company: the safe
 * is a cash account of another module, and the V136 rows are append-only without a version column.
 * The caller has already checked the session or till it passes.
 */
@Component
public class TillCashStore {

    /** A till's usable safe. */
    public record Safe(Long id, String name, Long glAccountId) {}

    /** What a till is set to, usable or not — for display. */
    public record SafeLabel(String uid, String name) {}

    /** The company's rules for counting and reconciling a till. */
    public record Rules(BigDecimal tolerance, boolean allowSelf, boolean countByDenomination) {}

    /** Active cash account in the company's currency, not on the ledger account the tills use. */
    private static final String USABLE = """
             a.active AND a.account_type = 'CASH'
             AND a.currency = (SELECT c.base_currency FROM companies c WHERE c.id = a.company_id)
             AND NOT EXISTS (SELECT 1 FROM gl_configs g
                             WHERE g.company_id = a.company_id AND g.config_key = 'CASH'
                               AND g.account_id = a.gl_account_id)
            """;

    private final JdbcTemplate jdbc;
    private final SalesSettingsRepository settings;

    public TillCashStore(JdbcTemplate jdbc, SalesSettingsRepository settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    /**
     * Makes payouts, drops, top-ups and the close of one shift wait for each other, and answers the
     * shift's status now — otherwise cash could leave the drawer while the close computes what it
     * should hold. Selling is not held up by this lock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PosSessionStatus lock(PosSession session) {
        return PosSessionStatus.valueOf(jdbc.queryForObject(
                "SELECT status FROM pos_sessions WHERE company_id = ? AND id = ? FOR NO KEY UPDATE",
                String.class, session.getCompanyId(), session.getId()));
    }

    // ---- the safe --------------------------------------------------------------

    @Transactional(readOnly = true)
    public Optional<Safe> safeOf(Long companyId, Long tillId) {
        return jdbc.query("""
                SELECT a.id, a.name, a.gl_account_id
                FROM pos_tills t
                JOIN cash_bank_accounts a ON a.id = t.safe_account_id AND a.company_id = t.company_id
                WHERE t.company_id = ? AND t.id = ? AND
                """ + USABLE,
                (rs, n) -> new Safe(rs.getLong("id"), rs.getString("name"),
                        rs.getLong("gl_account_id")), companyId, tillId).stream().findFirst();
    }

    /** Names of the usable safes of these tills, by till id. */
    @Transactional(readOnly = true)
    public Map<Long, String> safeNames(Long companyId, Collection<Long> tillIds) {
        Map<Long, String> names = new LinkedHashMap<>();
        jdbc.query("""
                SELECT t.id, a.name
                FROM pos_tills t
                JOIN cash_bank_accounts a ON a.id = t.safe_account_id AND a.company_id = t.company_id
                WHERE t.company_id = ? AND t.id = ANY (?) AND
                """ + USABLE,
                rs -> {
                    names.put(rs.getLong(1), rs.getString(2));
                }, companyId, tillIds.toArray(Long[]::new));
        return names;
    }

    /** The configured safe accounts of a company's tills, by account id. */
    @Transactional(readOnly = true)
    public Map<Long, SafeLabel> safeLabels(Long companyId) {
        Map<Long, SafeLabel> labels = new LinkedHashMap<>();
        jdbc.query("""
                SELECT a.id, a.uid, a.name FROM cash_bank_accounts a
                WHERE a.company_id = ? AND a.id IN (
                    SELECT t.safe_account_id FROM pos_tills t WHERE t.company_id = ?)
                """,
                rs -> {
                    labels.put(rs.getLong(1), new SafeLabel(rs.getString(2), rs.getString(3)));
                }, companyId, companyId);
        return labels;
    }

    /** The id of the account chosen as a till's safe; null for none, refused when unsuitable. */
    @Transactional(readOnly = true)
    public Long requireSafeId(Long companyId, String accountUid) {
        if (accountUid == null || accountUid.isBlank()) {
            return null;
        }
        List<Map<String, Object>> found = jdbc.queryForList(
                "SELECT a.id, (" + USABLE + ") AS usable FROM cash_bank_accounts a"
                        + " WHERE a.company_id = ? AND a.uid = ?", companyId, accountUid.trim());
        if (found.isEmpty()) {
            throw new NotFoundException("Safe account not found.");
        }
        if (!Boolean.TRUE.equals(found.get(0).get("usable"))) {
            throw new IllegalArgumentException("The safe must be an active cash account in the"
                    + " company's own currency, with its own ledger account and not the one the"
                    + " tills' cash goes to.");
        }
        return ((Number) found.get(0).get("id")).longValue();
    }

    // ---- drops and top-ups -----------------------------------------------------

    @Transactional(readOnly = true)
    public BigDecimal topUpTotal(PosSession session) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM pos_session_top_ups
                WHERE company_id = ? AND pos_session_id = ?
                """, BigDecimal.class, session.getCompanyId(), session.getId());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void saveTopUp(PosSession session, String uid, Safe safe, BigDecimal amount, String note,
                          Long approvedBy, String journalUid, Long actorId) {
        jdbc.update("""
                INSERT INTO pos_session_top_ups (uid, company_id, branch_id, pos_session_id,
                    safe_account_id, amount, note, approved_by, journal_entry_uid, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, uid, session.getCompanyId(), session.getBranchId(), session.getId(), safe.id(),
                amount, note, approvedBy, journalUid, actorId);
    }

    /** The shift's top-ups, oldest first. */
    @Transactional(readOnly = true)
    public List<PosTopUpDto> topUps(PosSession session) {
        return jdbc.query("""
                SELECT p.*, a.name AS safe_name, ab.display_name AS approver, cb.display_name AS recorder
                FROM pos_session_top_ups p
                JOIN cash_bank_accounts a ON a.id = p.safe_account_id
                LEFT JOIN app_users ab ON ab.id = p.approved_by
                LEFT JOIN app_users cb ON cb.id = p.created_by
                WHERE p.company_id = ? AND p.pos_session_id = ?
                ORDER BY p.created_at, p.id
                """,
                (rs, n) -> new PosTopUpDto(rs.getLong("id"), rs.getString("uid"),
                        rs.getLong("pos_session_id"), rs.getBigDecimal("amount"),
                        rs.getString("note"), rs.getString("safe_name"), rs.getString("approver"),
                        rs.getTimestamp("created_at").toInstant().toString(),
                        rs.getObject("created_by", Long.class), rs.getString("recorder"),
                        rs.getString("journal_entry_uid")),
                session.getCompanyId(), session.getId());
    }

    // ---- what was counted --------------------------------------------------------

    /**
     * Checks and stores what the cashier counted, with what the system had beside each payment type.
     *
     * @param system what the system had per payment type; a missing type means nothing
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveCounts(PosSession session, List<CloseSessionRequest.Count> counts,
                           Map<TenderType, BigDecimal> system, Long actorId) {
        List<Object[]> rows = new ArrayList<>();
        Map<TenderType, Boolean> seen = new EnumMap<>(TenderType.class);
        for (CloseSessionRequest.Count c : counts) {
            String label = label(c.tenderType());
            if (c.tenderType() == TenderType.COMPLIMENTARY) {
                throw new IllegalArgumentException("Complimentary sales are not counted at close.");
            }
            if (c.tenderType() == TenderType.DEPOSIT) {
                throw new IllegalArgumentException("Deposits used on bills are not counted at close:"
                        + " that money was counted on the day it was taken.");
            }
            if (c.tenderType() == TenderType.VOUCHER || c.tenderType() == TenderType.POINTS) {
                throw new IllegalArgumentException("Vouchers and points are not money in the till,"
                        + " so they are not counted at close.");
            }
            if (seen.put(c.tenderType(), true) != null) {
                throw new IllegalArgumentException(label + " was counted twice. Enter it once.");
            }
            if (c.amount().signum() < 0) {
                throw new IllegalArgumentException("A counted amount cannot be below zero.");
            }
            if (c.tenderType() == TenderType.CASH
                    && c.amount().compareTo(session.getCountedCashAmount()) != 0) {
                throw new IllegalArgumentException(
                        "The cash count does not match the counted cash. Check the amounts.");
            }
            rows.add(row(session, c.tenderType(), null, null, c.amount(),
                    system.getOrDefault(c.tenderType(), BigDecimal.ZERO), actorId));
            if (c.denominations() == null || c.denominations().isEmpty()) {
                continue;
            }
            BigDecimal sum = BigDecimal.ZERO;
            List<BigDecimal> values = new ArrayList<>();
            for (CloseSessionRequest.Denomination d : c.denominations()) {
                if (d.value().signum() <= 0 || d.quantity() < 0) {
                    throw new IllegalArgumentException(
                            "Enter each note or coin with how many there are.");
                }
                if (values.stream().anyMatch(v -> v.compareTo(d.value()) == 0)) {
                    throw new IllegalArgumentException("The same note or coin was entered twice.");
                }
                values.add(d.value());
                if (d.quantity() == 0) {
                    continue;
                }
                BigDecimal amount = d.value().multiply(BigDecimal.valueOf(d.quantity()));
                sum = sum.add(amount);
                rows.add(row(session, c.tenderType(), d.value(), d.quantity(), amount, null, actorId));
            }
            if (sum.compareTo(c.amount()) != 0) {
                throw new IllegalArgumentException("The notes and coins do not add up to the "
                        + label.toLowerCase(java.util.Locale.ROOT) + " amount. Check the count.");
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO pos_session_counts (uid, company_id, pos_session_id, tender_type,
                    denomination, quantity, counted_amount, expected_amount, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, rows);
    }

    @Transactional(readOnly = true)
    public List<PosSessionCountDto> counts(PosSession session) {
        Map<TenderType, PosSessionCountDto> byTender = new EnumMap<>(TenderType.class);
        // The total row of a payment type comes before its notes and coins.
        jdbc.query("""
                SELECT tender_type, denomination, quantity, counted_amount, expected_amount
                FROM pos_session_counts
                WHERE company_id = ? AND pos_session_id = ?
                ORDER BY tender_type, denomination DESC NULLS FIRST
                """,
                rs -> {
                    TenderType tender = TenderType.valueOf(rs.getString("tender_type"));
                    BigDecimal value = rs.getBigDecimal("denomination");
                    if (value == null) {
                        byTender.put(tender, new PosSessionCountDto(tender,
                                rs.getBigDecimal("counted_amount"),
                                rs.getBigDecimal("expected_amount"), new ArrayList<>()));
                    } else {
                        byTender.get(tender).denominations().add(
                                new PosSessionCountDto.Denomination(value, rs.getInt("quantity")));
                    }
                }, session.getCompanyId(), session.getId());
        return List.copyOf(byTender.values());
    }

    /** Was this shift's cash recorded on a bank deposit? The deposit belongs to another module. */
    @Transactional(readOnly = true)
    public boolean banked(PosSession session) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM bank_deposit_sessions d
                               JOIN pos_sessions s ON s.id = d.pos_session_id
                               WHERE s.company_id = ? AND s.id = ?)
                """, Boolean.class, session.getCompanyId(), session.getId()));
    }

    // ---- reconciling -------------------------------------------------------------

    @Transactional(readOnly = true)
    public Rules rules(Long companyId) {
        SalesSettings s = settings.findByCompanyId(companyId)
                .orElseGet(() -> new SalesSettings(companyId, null));
        return new Rules(s.getPosVarianceTolerance(), s.isPosAllowSelfReconcile(),
                s.isPosCountByDenomination());
    }

    private static Object[] row(PosSession s, TenderType tender, BigDecimal value, Integer quantity,
                                BigDecimal counted, BigDecimal expected, Long actorId) {
        return new Object[] {Ulid.next(), s.getCompanyId(), s.getId(), tender.name(), value, quantity,
                counted, expected, actorId};
    }

    private static String label(TenderType tender) {
        String s = tender.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
