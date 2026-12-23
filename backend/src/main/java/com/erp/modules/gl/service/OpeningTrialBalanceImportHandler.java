package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.dto.SubledgerOpening;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.bulk.ColumnSpec;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportOption;
import com.erp.platform.bulk.ImportParsers;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.bulk.WholeFileImportHandler;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opening trial balance import (G-52 / F-01): one file of account balances becomes the balanced
 * opening journal on the go-live date.
 *
 * <h2>The file states the balances; the import books only the difference</h2>
 *
 * For every account in the file the import books {@code file balance − balance the GL already holds
 * at the go-live date}. That makes it safe in any order with the sub-ledger opening paths, which
 * book their own GL legs against Opening Balance Equity (OBE): customer/supplier open items
 * (DR AR / CR OBE, CR AP / DR OBE) and the stock opening valuation (DR Inventory / CR OBE). If those
 * ran first, the AR, AP and Inventory lines of the TB book nothing (already there) and OBE — always
 * treated as part of the file, at zero unless the file names it — is cleared back to the file's
 * figure. Re-importing a corrected file books only the corrections. The GL at the go-live date
 * therefore always equals the file, and nothing is ever posted twice.
 *
 * <p>An account NOT in the file that already carries a balance at the go-live date is refused by
 * name (it would leave the GL differing from the file): add it with the balance it should have, 0
 * to clear it.
 *
 * <h2>Branches</h2>
 *
 * Leave Branch Code blank on every row for a company-level opening (one journal, no branch, the
 * same as a company-level manual journal); or fill it on every row for per-branch openings (one
 * journal per branch, each of which must balance). A file mixing the two is refused.
 *
 * <h2>Control accounts</h2>
 *
 * The journals are posted with source {@link JournalSourceType#OPENING_BALANCE}, which the posting
 * engine does not hold to the manual-journal control-account gate — so VAT, PAYE/NSSF, AR, AP and
 * Inventory openings can be booked here and ONLY here (the manual journal screen always posts as
 * MANUAL). Each import is audited ({@link AuditActions#GL_OPENING_TB_IMPORT}) with the control
 * accounts it touched. Before posting, every booked control account with a sub-ledger behind it
 * (customer and supplier open items, stock valuation, asset register — see
 * {@link OpeningSubledgerBalanceProvider}) is compared with that sub-ledger; a difference is refused
 * unless the user ticks "Accept differences", and an accepted difference is recorded in the audit
 * detail and the report notes.
 *
 * <h2>Unbalanced files</h2>
 *
 * Debits must equal credits (per journal). A difference is refused, unless the user names an
 * account to take it (typically Opening Balance Equity) — then it is booked there and reported.
 */
@Component
@Transactional
public class OpeningTrialBalanceImportHandler implements WholeFileImportHandler {

    static final String COL_ACCOUNT = "Account Code";
    static final String COL_NAME = "Account Name";
    static final String COL_DEBIT = "Debit";
    static final String COL_CREDIT = "Credit";
    static final String COL_BRANCH = "Branch Code";
    static final String COL_MEMO = "Memo";

    static final String OPT_GO_LIVE = "goLiveDate";
    static final String OPT_BALANCING = "balancingAccount";
    static final String OPT_ACCEPT = "acceptDifferences";

    private static final int MAX_NAMED = 5;

    private final ChartOfAccountRepository accounts;
    private final JournalLineRepository journalLines;
    private final BranchRepository branches;
    private final CompanyRepository companies;
    private final GLConfigResolver glConfig;
    private final GLPostingService posting;
    private final List<OpeningSubledgerBalanceProvider> subledgers;
    private final AuditService audit;

    public OpeningTrialBalanceImportHandler(ChartOfAccountRepository accounts,
                                            JournalLineRepository journalLines,
                                            BranchRepository branches,
                                            CompanyRepository companies,
                                            GLConfigResolver glConfig,
                                            GLPostingService posting,
                                            List<OpeningSubledgerBalanceProvider> subledgers,
                                            AuditService audit) {
        this.accounts = accounts;
        this.journalLines = journalLines;
        this.branches = branches;
        this.companies = companies;
        this.glConfig = glConfig;
        this.posting = posting;
        this.subledgers = subledgers == null ? List.of() : subledgers;
        this.audit = audit;
    }

    @Override
    public String key() {
        return "opening-trial-balance";
    }

    @Override
    public String displayName() {
        return "Opening trial balance (go-live)";
    }

    /** GL setup capability: the import books control accounts that manual journals cannot. */
    @Override
    public String permissionCode() {
        return "GL.MANAGE";
    }

    @Override
    public String guidance() {
        return "Import this last: first the stock on-hand levels with unit cost, the customer and "
                + "supplier open items and the fixed assets. This file then books only what the GL "
                + "does not already hold, so nothing is booked twice, and it checks the AR, AP, "
                + "inventory and asset accounts against those lists. Debits must equal credits.";
    }

    @Override
    public List<ImportOption> options(Long companyId) {
        return List.of(
                ImportOption.date(OPT_GO_LIVE, "Go-live date", true,
                        "The date the balances are at. The opening journal is dated on it, so its "
                                + "period must be open."),
                ImportOption.text(OPT_BALANCING, "Account for any difference (optional)", false,
                        "Leave blank to refuse a file whose debits and credits differ. Enter an "
                                + "account code (e.g. Opening Balance Equity) to book the difference there."),
                ImportOption.flag(OPT_ACCEPT, "Accept differences from the customer, supplier, "
                                + "stock and asset lists",
                        "Tick only if you know why a control account will not match its list "
                                + "(e.g. you will import the open items next)."));
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        return List.of(
                ColumnSpec.of(COL_ACCOUNT, true, "Account code from your chart of accounts."),
                ColumnSpec.reference(COL_NAME, "The account's name — to help you fill the sheet. Not imported."),
                ColumnSpec.number(COL_DEBIT, false,
                        "Debit balance at the go-live date. Fill Debit OR Credit; leave both blank "
                                + "(or 0) to set an account to zero."),
                ColumnSpec.number(COL_CREDIT, false, "Credit balance at the go-live date."),
                ColumnSpec.of(COL_BRANCH, false,
                        "Leave blank on every row for a company-level opening, or fill a branch "
                                + "code on every row for per-branch openings (each branch must balance)."),
                ColumnSpec.of(COL_MEMO, false, "Optional note kept on the journal line."));
    }

    /** Export = the active chart of accounts with blank amounts, ready to fill in. */
    @Override
    public List<LinkedHashMap<String, String>> exportRows(Long companyId, Map<String, String> params) {
        List<LinkedHashMap<String, String>> out = new ArrayList<>();
        accounts.findByCompanyId(companyId, org.springframework.data.domain.Pageable.unpaged())
                .stream()
                .filter(ChartOfAccount::isActive)
                .sorted((a, b) -> a.getAccountCode().compareTo(b.getAccountCode()))
                .forEach(a -> {
                    LinkedHashMap<String, String> row = new LinkedHashMap<>();
                    row.put(COL_ACCOUNT, a.getAccountCode());
                    row.put(COL_NAME, a.getName());
                    row.put(COL_DEBIT, "");
                    row.put(COL_CREDIT, "");
                    row.put(COL_BRANCH, "");
                    row.put(COL_MEMO, "");
                    out.add(row);
                });
        return out;
    }

    // ------------------------------------------------------------------------------------------

    /** One parsed row. {@code branchId} null = company level. */
    private record Line(ImportRow row, ChartOfAccount account, Long branchId, String branchCode,
                        BigDecimal signed, String memo) {
    }

    /** Target per (branch, account): the balance the file says the account should have. */
    private record Key(Long branchId, Long accountId) {
    }

    @Override
    public List<RowOutcome> processFile(Long companyId, List<ImportRow> rows, ImportMode mode,
                                        ImportContext ctx) {
        LocalDate goLive = ImportParsers.parseDateText(ctx.param(OPT_GO_LIVE), "The go-live date");
        if (goLive == null) {
            throw new IllegalArgumentException("Enter the go-live date.");
        }
        String baseCurrency = companies.findScopedById(companyId)
                .map(c -> c.getBaseCurrency())
                .orElseThrow(() -> new NotFoundException("Company not found."));

        // ---- 1. Rows ----------------------------------------------------------------------
        Map<String, Branch> branchByCode = new HashMap<>();
        for (Branch b : branches.findByCompanyIdOrderByName(companyId)) {
            if (b.getCode() != null) {
                branchByCode.put(b.getCode().trim().toUpperCase(Locale.ROOT), b);
            }
        }
        List<RowOutcome> outcomes = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        for (ImportRow row : rows) {
            try {
                lines.add(parse(companyId, row, branchByCode));
                outcomes.add(null); // filled once the delta is known
            } catch (RuntimeException e) {
                outcomes.add(RowOutcome.error(row.rowNumber(), safe(e)));
            }
        }
        if (outcomes.stream().anyMatch(Objects::nonNull)) {
            return fillOk(rows, outcomes, "Checked.");
        }

        boolean perBranch = lines.get(0).branchId() != null;
        if (lines.stream().anyMatch(l -> (l.branchId() != null) != perBranch)) {
            return fileError(rows, "Fill Branch Code on every row (per-branch openings) or on none "
                    + "(a company-level opening) — this file mixes the two.");
        }

        // ---- 2. Targets, per journal (one per branch, or one company-level) -----------------
        Map<Key, BigDecimal> target = new LinkedHashMap<>();
        Map<Key, String> memo = new HashMap<>();
        for (Line l : lines) {
            Key k = new Key(l.branchId(), l.account().getId());
            target.merge(k, l.signed(), BigDecimal::add);
            if (!l.memo().isEmpty()) {
                memo.merge(k, l.memo(), (a, b) -> a + "; " + b);
            }
        }
        Set<Long> journalBranches = lines.stream().map(Line::branchId)
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));

        List<String> fileErrors = new ArrayList<>();
        ChartOfAccount balancing = resolveBalancing(companyId, ctx.param(OPT_BALANCING), fileErrors);
        for (Long branchId : journalBranches) {
            BigDecimal diff = target.entrySet().stream()
                    .filter(e -> Objects.equals(e.getKey().branchId(), branchId))
                    .map(Map.Entry::getValue)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (diff.signum() == 0) {
                continue;
            }
            String where = branchLabel(branchId, lines);
            if (balancing == null) {
                fileErrors.add("The debits and credits" + where + " differ by " + money(diff.abs())
                        + " (" + (diff.signum() > 0 ? "debits" : "credits") + " are higher). Correct "
                        + "the file, or enter an account to take the difference.");
            } else {
                target.merge(new Key(branchId, balancing.getId()), diff.negate(), BigDecimal::add);
                ctx.addNote("The difference of " + money(diff.abs()) + where + " is booked to "
                        + label(balancing) + " (" + (diff.signum() > 0 ? "Cr" : "Dr") + "), as you chose.");
            }
        }

        // ---- 3. What the GL already holds at the go-live date -------------------------------
        Long obeId = optionalAccountId(companyId, GlConfigKey.OPENING_BALANCE_EQUITY);
        Set<Long> fileAccounts = target.keySet().stream().map(Key::accountId)
                .collect(Collectors.toSet());
        Set<Long> scope = new HashSet<>(fileAccounts);
        if (obeId != null) {
            scope.add(obeId);
        }
        Map<Key, BigDecimal> existing = new HashMap<>();
        for (Object[] r : journalLines.balancesByBranchAndAccountAsOf(companyId, goLive)) {
            Long branchId = (Long) r[0];
            Long accountId = (Long) r[1];
            BigDecimal bal = nz((BigDecimal) r[2]).subtract(nz((BigDecimal) r[3]));
            if (bal.signum() == 0) {
                continue;
            }
            // Company-level opening: compare company-wide balances.
            Key k = new Key(perBranch ? branchId : null, accountId);
            existing.merge(k, bal, BigDecimal::add);
        }
        existing.values().removeIf(v -> v.signum() == 0);

        Map<Long, ChartOfAccount> named = nameAccounts(companyId, existing.keySet(), balancing);
        List<String> outside = new ArrayList<>();
        List<String> otherBranch = new ArrayList<>();
        for (Map.Entry<Key, BigDecimal> e : existing.entrySet()) {
            Key k = e.getKey();
            boolean inJournal = journalBranches.contains(k.branchId());
            if (inJournal && !scope.contains(k.accountId())) {
                outside.add(label(named.get(k.accountId())) + " " + drCr(e.getValue())
                        + branchLabel(k.branchId(), lines));
            } else if (!inJournal && scope.contains(k.accountId())) {
                otherBranch.add(label(named.get(k.accountId())) + " " + drCr(e.getValue())
                        + (k.branchId() == null ? " at company level" : " in another branch"));
            }
        }
        if (!outside.isEmpty()) {
            fileErrors.add("These accounts already have a balance at the go-live date but are not in "
                    + "your file, so the GL would not match it: " + firstFew(outside)
                    + ". Add each with the balance it should have (blank or 0 to clear it).");
        }
        if (!otherBranch.isEmpty()) {
            fileErrors.add("These accounts already have an opening balance outside the "
                    + (perBranch ? "branches" : "company-level journal") + " in your file: "
                    + firstFew(otherBranch) + ". "
                    + (perBranch ? "Add rows for that branch, or import a company-level file instead."
                                 : "Import per-branch openings (fill Branch Code) instead."));
        }

        // ---- 4. Deltas ------------------------------------------------------------------------
        Map<Key, BigDecimal> delta = new LinkedHashMap<>();
        for (Long branchId : journalBranches) {
            for (Long accountId : scope) {
                Key k = new Key(branchId, accountId);
                BigDecimal t = target.getOrDefault(k, BigDecimal.ZERO);
                BigDecimal d = t.subtract(existing.getOrDefault(k, BigDecimal.ZERO));
                if (d.signum() != 0) {
                    delta.put(k, d);
                }
            }
        }

        // ---- 5. Sub-ledger tie ------------------------------------------------------------------
        boolean accept = ctx.flag(OPT_ACCEPT);
        List<String> accepted = new ArrayList<>();
        for (OpeningSubledgerBalanceProvider p : subledgers) {
            for (SubledgerOpening sl : p.openings(companyId)) {
                Set<Long> touched = new HashSet<>(sl.accountIds());
                touched.retainAll(fileAccounts);
                if (touched.isEmpty()) {
                    continue; // the file does not change these accounts
                }
                BigDecimal after = BigDecimal.ZERO;
                for (Long accountId : sl.accountIds()) {
                    BigDecimal held = existing.entrySet().stream()
                            .filter(e -> e.getKey().accountId().equals(accountId))
                            .map(Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
                    BigDecimal moved = delta.entrySet().stream()
                            .filter(e -> e.getKey().accountId().equals(accountId))
                            .map(Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
                    after = after.add(held).add(moved);
                }
                BigDecimal gap = round(after).subtract(round(nz(sl.balance())));
                String what = sl.label() + " total " + drCr(nz(sl.balance())) + "; the account"
                        + (sl.accountIds().size() > 1 ? "s" : "") + " will hold " + drCr(after);
                if (gap.signum() == 0) {
                    ctx.addNote(sl.label() + " agree with the GL: " + drCr(after) + ".");
                } else if (accept) {
                    accepted.add(sl.label() + " differ by " + money(gap.abs()));
                    ctx.addNote("Accepted difference: " + what + " (differ by " + money(gap.abs()) + ").");
                } else {
                    fileErrors.add("The control account will not match " + sl.label() + ": " + what
                            + ". Import or correct the list first, or tick \"Accept differences\".");
                }
            }
        }

        if (!fileErrors.isEmpty()) {
            List<RowOutcome> out = new ArrayList<>(fillOk(rows, outcomes, "Checked."));
            fileErrors.forEach(m -> out.add(RowOutcome.error(0, m)));
            return out;
        }

        // ---- 6. Post (also in VALIDATE: the framework rolls it back, so the preview runs the
        //         period, account and dimension checks a real post would) -------------------------
        Long actor = actorId();
        List<String> controlTouched = new ArrayList<>();
        List<String> posted = new ArrayList<>();
        Map<Long, ChartOfAccount> deltaAccounts = nameAccounts(companyId,
                delta.keySet(), balancing);
        for (Long branchId : journalBranches) {
            List<JournalEntryDraft.LineDraft> drafts = new ArrayList<>();
            BigDecimal dr = BigDecimal.ZERO;
            for (Map.Entry<Key, BigDecimal> e : delta.entrySet()) {
                if (!Objects.equals(e.getKey().branchId(), branchId)) {
                    continue;
                }
                BigDecimal d = e.getValue();
                ChartOfAccount acct = deltaAccounts.get(e.getKey().accountId());
                String lineMemo = memo.getOrDefault(e.getKey(), "Opening balance at " + goLive);
                if (lineMemo.length() > 250) {
                    lineMemo = lineMemo.substring(0, 250);
                }
                drafts.add(d.signum() > 0
                        ? new JournalEntryDraft.LineDraft(acct.getId(), d, BigDecimal.ZERO, baseCurrency, lineMemo)
                        : new JournalEntryDraft.LineDraft(acct.getId(), BigDecimal.ZERO, d.negate(), baseCurrency, lineMemo));
                if (d.signum() > 0) {
                    dr = dr.add(d);
                }
                if (acct.getControlType() != null && acct.getControlType().blocksManualPosting()) {
                    controlTouched.add(acct.getAccountCode() + " (" + acct.getControlType() + ")");
                }
            }
            String where = branchLabel(branchId, lines);
            if (drafts.isEmpty()) {
                ctx.addNote("The GL already holds these balances" + where + " — nothing to book.");
                continue;
            }
            JournalEntryDto entry = posting.post(new JournalEntryDraft(companyId, branchId, goLive,
                    "Opening trial balance at " + goLive, JournalSourceType.OPENING_BALANCE,
                    OpeningBalanceLedger.TRIAL_BALANCE_REF_PREFIX + goLive, null, actor, drafts));
            posted.add(entry.batchNumber());
            ctx.addNote((mode == ImportMode.COMMIT ? "Booked" : "Will book") + " the opening journal"
                    + where + (mode == ImportMode.COMMIT ? " as " + entry.batchNumber() : "")
                    + ": " + drafts.size() + " lines, " + money(dr) + " each side, dated " + goLive + ".");
        }
        if (!controlTouched.isEmpty()) {
            ctx.addNote("Control accounts booked through this opening import: "
                    + String.join(", ", controlTouched.stream().distinct().toList()) + ".");
        }
        if (mode == ImportMode.COMMIT && !posted.isEmpty()) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("goLiveDate", goLive.toString());
            detail.put("batches", String.join(",", posted));
            detail.put("controlAccounts", String.join(",", controlTouched.stream().distinct().toList()));
            detail.put("acceptedDifferences", accepted.isEmpty() ? "none" : String.join("; ", accepted));
            detail.put("balancingAccount", balancing == null ? "none" : balancing.getAccountCode());
            audit.record(AuditEvent.of(AuditActions.GL_OPENING_TB_IMPORT, "journal_entries")
                    .detail(detail));
        }

        // ---- 7. Row outcomes ------------------------------------------------------------------
        List<RowOutcome> out = new ArrayList<>();
        Set<Key> reported = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            Line l = lines.get(i);
            Key k = new Key(l.branchId(), l.account().getId());
            String ref = l.account().getAccountCode() + (l.branchCode().isEmpty() ? "" : " @ " + l.branchCode());
            BigDecimal d = delta.get(k);
            if (!reported.add(k)) {
                out.add(RowOutcome.skip(l.row().rowNumber(), ref, "Added to the account's row above."));
            } else if (d == null) {
                out.add(RowOutcome.skip(l.row().rowNumber(), ref,
                        "The GL already holds " + drCr(target.getOrDefault(k, BigDecimal.ZERO)) + " — nothing to book."));
            } else {
                out.add(RowOutcome.create(l.row().rowNumber(), ref).withMessage(
                        "Balance " + drCr(target.getOrDefault(k, BigDecimal.ZERO)) + "; books "
                                + drCr(d) + "."));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------

    private Line parse(Long companyId, ImportRow row, Map<String, Branch> branchByCode) {
        String code = ImportParsers.requireText(row, COL_ACCOUNT).trim();
        ChartOfAccount account = accounts.findByCompanyIdAndAccountCode(companyId, code)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Account '" + code + "' is not in your chart of accounts."));
        if (!account.isActive()) {
            throw new IllegalArgumentException("Account " + label(account)
                    + " is inactive. Activate it before importing its opening balance.");
        }
        BigDecimal debit = nz(ImportParsers.parseDecimal(row, COL_DEBIT));
        BigDecimal credit = nz(ImportParsers.parseDecimal(row, COL_CREDIT));
        if (debit.signum() < 0 || credit.signum() < 0) {
            throw new IllegalArgumentException("Debit and Credit cannot be negative — put a credit "
                    + "balance in the Credit column.");
        }
        if (debit.signum() > 0 && credit.signum() > 0) {
            throw new IllegalArgumentException("Fill Debit or Credit, not both.");
        }
        if (debit.scale() > 4 || credit.scale() > 4) {
            throw new IllegalArgumentException("Amounts can have at most 4 decimal places.");
        }
        String branchCode = row.get(COL_BRANCH).trim();
        Long branchId = null;
        if (!branchCode.isEmpty()) {
            Branch b = branchByCode.get(branchCode.toUpperCase(Locale.ROOT));
            if (b == null) {
                throw new IllegalArgumentException("Branch '" + branchCode + "' is not a branch of this company.");
            }
            branchId = b.getId();
        }
        return new Line(row, account, branchId, branchCode, debit.subtract(credit), row.get(COL_MEMO));
    }

    private ChartOfAccount resolveBalancing(Long companyId, String code, List<String> fileErrors) {
        if (code == null || code.isBlank()) {
            return null;
        }
        ChartOfAccount a = accounts.findByCompanyIdAndAccountCode(companyId, code.trim()).orElse(null);
        if (a == null || !a.isActive()) {
            fileErrors.add("The account for the difference ('" + code.trim()
                    + "') is not an active account in your chart of accounts.");
            return null;
        }
        return a;
    }

    private Long optionalAccountId(Long companyId, GlConfigKey key) {
        return glConfig.findMapped(companyId, key).map(ChartOfAccount::getId).orElse(null);
    }

    private Map<Long, ChartOfAccount> nameAccounts(Long companyId, Set<Key> keys, ChartOfAccount extra) {
        Set<Long> ids = keys.stream().map(Key::accountId).collect(Collectors.toSet());
        Map<Long, ChartOfAccount> out = new HashMap<>();
        if (!ids.isEmpty()) {
            accounts.findByCompanyIdAndIdIn(companyId, ids).forEach(a -> out.put(a.getId(), a));
        }
        if (extra != null) {
            out.put(extra.getId(), extra);
        }
        return out;
    }

    private static List<RowOutcome> fileError(List<ImportRow> rows, String message) {
        List<RowOutcome> out = new ArrayList<>();
        rows.forEach(r -> out.add(RowOutcome.skip(r.rowNumber(), null, "Checked.")));
        out.add(RowOutcome.error(0, message));
        return out;
    }

    /** Replace the null placeholders (rows that parsed) with a neutral "checked" outcome. */
    private static List<RowOutcome> fillOk(List<ImportRow> rows, List<RowOutcome> outcomes, String msg) {
        List<RowOutcome> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            RowOutcome o = outcomes.get(i);
            out.add(o != null ? o : RowOutcome.skip(rows.get(i).rowNumber(), null, msg));
        }
        return out;
    }

    private static String branchLabel(Long branchId, List<Line> lines) {
        if (branchId == null) {
            return "";
        }
        return lines.stream().filter(l -> branchId.equals(l.branchId())).findFirst()
                .map(l -> " for branch " + l.branchCode()).orElse(" for another branch");
    }

    private static String label(ChartOfAccount a) {
        if (a == null) {
            return "an account";
        }
        return a.getName() != null && !a.getName().isBlank()
                ? a.getAccountCode() + " (" + a.getName() + ")" : a.getAccountCode();
    }

    private static String firstFew(List<String> items) {
        String shown = String.join("; ", items.subList(0, Math.min(MAX_NAMED, items.size())));
        return items.size() > MAX_NAMED ? shown + " and " + (items.size() - MAX_NAMED) + " more" : shown;
    }

    static String drCr(BigDecimal signed) {
        if (signed.signum() == 0) {
            return "0.00";
        }
        return (signed.signum() > 0 ? "Dr " : "Cr ") + money(signed.abs());
    }

    static String money(BigDecimal v) {
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        return f.format(v.setScale(2, RoundingMode.HALF_UP));
    }

    private static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String safe(RuntimeException e) {
        if (e instanceof IllegalArgumentException || e instanceof NotFoundException) {
            return e.getMessage();
        }
        return "The row could not be read. Check the values and try again.";
    }

    private static Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
