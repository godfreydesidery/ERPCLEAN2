package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.SetApOpeningBalanceRequest;
import com.erp.modules.ap.domain.dto.SupplierBillDto;
import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.OpeningBalanceLedger;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Supplier;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.platform.bulk.ColumnSpec;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportOption;
import com.erp.platform.bulk.ImportParsers;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.bulk.WholeFileImportHandler;
import com.erp.platform.common.api.AccountingSetupException;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Supplier open items import (G-52 / P-37): one row per unpaid supplier bill at go-live, each
 * becoming an opening bill ({@code source = OPENING_BALANCE}, MATCHED) that payments and the
 * supplier statement work on exactly like the single "Opening balance" screen's.
 *
 * <h2>The GL is booked exactly once</h2>
 *
 * <ul>
 *   <li><b>No opening trial balance yet</b> (recommended order): every bill is booked
 *       DR Opening Balance Equity / CR Accounts Payable, as the single screen does. The opening
 *       trial balance imported later books only the rest of its AP line and clears Opening Balance
 *       Equity, so AP is never doubled.</li>
 *   <li><b>An opening trial balance already imported</b>: the TB already holds the AP control, so
 *       the bills go to the supplier ledger only. After the file, the AP control at the TB's go-live
 *       date is compared with all supplier opening bills; a difference is refused unless accepted.</li>
 * </ul>
 *
 * <p>All or nothing: any bad row and nothing is saved.
 */
@Component
@Transactional
public class ApOpenItemImportHandler implements WholeFileImportHandler {

    static final String COL_SUPPLIER = "Supplier Code";
    static final String COL_DOC = "Supplier Invoice No";
    static final String COL_DATE = "Document Date";
    static final String COL_DUE = "Due Date";
    static final String COL_AMOUNT = "Amount Outstanding";
    static final String COL_CURRENCY = "Currency";

    static final String OPT_ACCEPT = "acceptDifferences";

    private final ApOpeningBalanceService openingBalances;
    private final SupplierBillRepository bills;
    private final SupplierRepository suppliers;
    private final CompanyRepository companies;
    private final OpeningBalanceLedger ledger;
    private final GLConfigResolver glConfig;

    public ApOpenItemImportHandler(ApOpeningBalanceService openingBalances,
                                   SupplierBillRepository bills,
                                   SupplierRepository suppliers,
                                   CompanyRepository companies,
                                   OpeningBalanceLedger ledger,
                                   GLConfigResolver glConfig) {
        this.openingBalances = openingBalances;
        this.bills = bills;
        this.suppliers = suppliers;
        this.companies = companies;
        this.ledger = ledger;
        this.glConfig = glConfig;
    }

    @Override
    public String key() {
        return "supplier-open-items";
    }

    @Override
    public String displayName() {
        return "Supplier open items (go-live)";
    }

    @Override
    public String permissionCode() {
        return "AP.OPENING.SET";
    }

    @Override
    public String guidance() {
        return "One row per unpaid supplier bill at go-live, at your active branch. Before the "
                + "opening trial balance is imported, each bill is also booked to Accounts Payable "
                + "against Opening Balance Equity, and the trial balance later books only what is "
                + "left. After it, bills go to the supplier ledger only and must add up to the "
                + "payables balance.";
    }

    @Override
    public List<ImportOption> options(Long companyId) {
        return List.of(ImportOption.flag(OPT_ACCEPT, "Accept a difference from the payables balance",
                "Only used after the opening trial balance is imported: tick if these bills will not "
                        + "yet add up to the payables balance (e.g. you import them in several files)."));
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        return List.of(
                ColumnSpec.of(COL_SUPPLIER, true, "Existing supplier code."),
                ColumnSpec.of(COL_DOC, true, "The supplier's invoice number. Unique per supplier."),
                ColumnSpec.of(COL_DATE, true, "Bill date, e.g. 2026-11-30 or 30/11/2026."),
                ColumnSpec.of(COL_DUE, false, "Due date. Blank = the bill date."),
                ColumnSpec.number(COL_AMOUNT, true, "What you still owe on it, in its currency."),
                ColumnSpec.of(COL_CURRENCY, false, "Currency code, e.g. USD. Blank = your base currency."));
    }

    @Override
    public List<RowOutcome> processFile(Long companyId, List<ImportRow> rows, ImportMode mode,
                                        ImportContext ctx) {
        String companyUid = companies.findScopedById(companyId).map(c -> c.getUid())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        Optional<LocalDate> tbDate = ledger.openingTrialBalanceDate(companyId);
        boolean postToGl = tbDate.isEmpty();

        List<RowOutcome> out = new ArrayList<>();
        for (ImportRow row : rows) {
            try {
                out.add(importRow(companyId, companyUid, row, postToGl, tbDate.orElse(null), ctx));
            } catch (RuntimeException e) {
                out.add(RowOutcome.error(row.rowNumber(), safe(e)));
            }
        }
        if (out.stream().anyMatch(o -> !o.ok())) {
            return out;
        }

        if (postToGl) {
            ctx.addNote("Each bill " + (mode == ImportMode.COMMIT ? "was" : "will be") + " booked to "
                    + "Accounts Payable against Opening Balance Equity. The opening trial balance, "
                    + "imported afterwards, books only the rest of the payables balance.");
            return out;
        }
        Long apAccount = glConfig.findMapped(companyId, GlConfigKey.ACCOUNTS_PAYABLE)
                .map(a -> a.getId()).orElse(null);
        if (apAccount == null) {
            out.add(RowOutcome.error(0, "No account is mapped for Accounts Payable postings. Map "
                    + "one under General Ledger, Posting Accounts, then try again."));
            return out;
        }
        // AP is a credit balance: the GL figure is negated so both read as "what we owe".
        BigDecimal gl = ledger.accountBalanceAsOf(companyId, apAccount, tbDate.get()).negate();
        BigDecimal items = bills.sumOpeningBalanceBase(companyId);
        BigDecimal gap = gl.setScale(2, RoundingMode.HALF_UP).subtract(items.setScale(2, RoundingMode.HALF_UP));
        String what = "supplier open items total " + money(items) + "; the payables account held "
                + money(gl) + " at the go-live date " + tbDate.get();
        ctx.addNote("The opening trial balance already holds the payables balance, so these bills "
                + "go to the supplier ledger only — no second journal.");
        if (gap.signum() == 0) {
            ctx.addNote("They agree: " + what + ".");
        } else if (ctx.flag(OPT_ACCEPT)) {
            ctx.addNote("Accepted difference of " + money(gap.abs()) + ": " + what + ".");
        } else {
            out.add(RowOutcome.error(0, "The bills will not match the payables balance: " + what
                    + " (difference " + money(gap.abs()) + "). Correct the file, or tick \"Accept a "
                    + "difference\" if more bills follow."));
        }
        return out;
    }

    private RowOutcome importRow(Long companyId, String companyUid, ImportRow row, boolean postToGl,
                                 LocalDate tbDate, ImportContext ctx) {
        String code = ImportParsers.requireText(row, COL_SUPPLIER).trim();
        Supplier supplier = suppliers.findByCompanyIdAndCode(companyId, code)
                .orElseThrow(() -> new IllegalArgumentException("Supplier '" + code + "' was not found."));
        String doc = ImportParsers.requireText(row, COL_DOC).trim();
        LocalDate date = ImportParsers.parseDate(row, COL_DATE);
        if (date == null) {
            throw new IllegalArgumentException("'" + COL_DATE + "' is required.");
        }
        LocalDate due = ImportParsers.parseDate(row, COL_DUE);
        if (due == null) {
            due = date;
        }
        if (due.isBefore(date)) {
            throw new IllegalArgumentException("The due date is before the document date.");
        }
        if (tbDate != null && date.isAfter(tbDate)) {
            throw new IllegalArgumentException("Dated after the go-live date (" + tbDate
                    + ") — a bill received after go-live is entered as a normal supplier bill.");
        }
        BigDecimal amount = ImportParsers.parseDecimal(row, COL_AMOUNT);
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("'" + COL_AMOUNT + "' must be more than zero.");
        }
        String currency = row.get(COL_CURRENCY).trim().toUpperCase(Locale.ROOT);
        if (!ctx.claimSet("doc").add(supplier.getId() + "|" + doc.toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Invoice " + doc + " for " + code
                    + " appears twice in this file.");
        }
        if (bills.existsByCompanyIdAndSupplierIdAndSupplierInvoiceNo(companyId, supplier.getId(), doc)) {
            throw new IllegalArgumentException("Invoice " + doc + " for " + code
                    + " is already on the supplier's account.");
        }
        SupplierBillDto bill = openingBalances.importOpeningItem(new SetApOpeningBalanceRequest(
                companyUid, supplier.getUid(), amount, currency.isEmpty() ? null : currency,
                date, due, doc), postToGl);
        return RowOutcome.create(row.rowNumber(), code + " " + doc).withMessage(
                (currency.isEmpty() ? "" : currency + " ") + money(amount) + " due " + bill.dueDate()
                        + (postToGl ? " — booked to payables." : " — supplier ledger only."));
    }

    static String money(BigDecimal v) {
        return String.format(Locale.ENGLISH, "%,.2f", v.setScale(2, RoundingMode.HALF_UP));
    }

    private static String safe(RuntimeException e) {
        if (e instanceof IllegalArgumentException || e instanceof NotFoundException
                || e instanceof ConflictException || e instanceof AccountingSetupException) {
            return e.getMessage();
        }
        if (e.getClass().getSimpleName().startsWith("FxRate")) {
            return "No exchange rate is on file for this currency on the document date. Add one under "
                    + "Exchange Rates, then try again.";
        }
        return "The row could not be imported. Check the values and try again.";
    }
}
