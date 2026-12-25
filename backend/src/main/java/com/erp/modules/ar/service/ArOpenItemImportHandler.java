package com.erp.modules.ar.service;

import com.erp.modules.ar.domain.dto.ArInvoiceDto;
import com.erp.modules.ar.domain.dto.SetOpeningBalanceRequest;
import com.erp.modules.ar.domain.enums.ArInvoiceSource;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.OpeningBalanceLedger;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.repository.CustomerRepository;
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
 * Customer open items import (G-52 / S-45 / P-37): one row per unpaid customer invoice at go-live,
 * each becoming an AR open item ({@code source = OPENING_BALANCE}) that receipts, statements and
 * ageing then work on exactly like the single "Opening balance" screen's.
 *
 * <h2>The GL is booked exactly once</h2>
 *
 * <ul>
 *   <li><b>No opening trial balance yet</b> (the recommended order): every item is booked
 *       DR Accounts Receivable / CR Opening Balance Equity, as the single screen does. The opening
 *       trial balance imported later books only the difference between its AR line and what these
 *       items already booked, and clears Opening Balance Equity — so AR is never doubled.</li>
 *   <li><b>An opening trial balance already imported</b>: the TB already holds the AR control
 *       balance, so the items are booked in the sub-ledger only (no journal). After the file, the
 *       AR control's balance at the TB's go-live date is compared with all customer opening items;
 *       a difference is refused unless the user ticks "Accept a difference".</li>
 * </ul>
 *
 * <p>All or nothing: any bad row and nothing is saved. Items belong to the active branch, like the
 * single screen (ARC-17).
 */
@Component
@Transactional
public class ArOpenItemImportHandler implements WholeFileImportHandler {

    static final String COL_CUSTOMER = "Customer Code";
    static final String COL_DOC = "Document No";
    static final String COL_DATE = "Document Date";
    static final String COL_DUE = "Due Date";
    static final String COL_AMOUNT = "Amount Outstanding";
    static final String COL_CURRENCY = "Currency";

    static final String OPT_ACCEPT = "acceptDifferences";

    private final ArOpeningBalanceService openingBalances;
    private final ArInvoiceRepository invoices;
    private final CustomerRepository customers;
    private final CompanyRepository companies;
    private final OpeningBalanceLedger ledger;
    private final GLConfigResolver glConfig;

    public ArOpenItemImportHandler(ArOpeningBalanceService openingBalances,
                                   ArInvoiceRepository invoices,
                                   CustomerRepository customers,
                                   CompanyRepository companies,
                                   OpeningBalanceLedger ledger,
                                   GLConfigResolver glConfig) {
        this.openingBalances = openingBalances;
        this.invoices = invoices;
        this.customers = customers;
        this.companies = companies;
        this.ledger = ledger;
        this.glConfig = glConfig;
    }

    @Override
    public String key() {
        return "customer-open-items";
    }

    @Override
    public String displayName() {
        return "Customer open items (go-live)";
    }

    @Override
    public String permissionCode() {
        return "AR.OPENING.SET";
    }

    @Override
    public String guidance() {
        return "One row per unpaid customer invoice at go-live, at your active branch. Before the "
                + "opening trial balance is imported, each item is also booked to Accounts "
                + "Receivable against Opening Balance Equity, and the trial balance later books only "
                + "what is left. After it, items go to the customer ledger only and must add up to "
                + "the receivables balance.";
    }

    @Override
    public List<ImportOption> options(Long companyId) {
        return List.of(ImportOption.flag(OPT_ACCEPT, "Accept a difference from the receivables balance",
                "Only used after the opening trial balance is imported: tick if these items will not "
                        + "yet add up to the receivables balance (e.g. you import them in several files)."));
    }

    @Override
    public List<ColumnSpec> columns(Long companyId) {
        return List.of(
                ColumnSpec.of(COL_CUSTOMER, true, "Existing customer code."),
                ColumnSpec.of(COL_DOC, true, "The invoice number from your old system. Unique per customer."),
                ColumnSpec.of(COL_DATE, true, "Invoice date, e.g. 2026-11-30 or 30/11/2026."),
                ColumnSpec.of(COL_DUE, false, "Due date. Blank = from the customer's payment terms."),
                ColumnSpec.number(COL_AMOUNT, true, "What the customer still owes on it, in its currency."),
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
            ctx.addNote("Each item " + (mode == ImportMode.COMMIT ? "was" : "will be") + " booked to "
                    + "Accounts Receivable against Opening Balance Equity. The opening trial balance, "
                    + "imported afterwards, books only the rest of the receivables balance.");
            return out;
        }
        // An opening TB already holds the AR control: the sub-ledger must add up to it.
        Long arAccount = glConfig.findMapped(companyId, GlConfigKey.ACCOUNTS_RECEIVABLE)
                .map(a -> a.getId()).orElse(null);
        if (arAccount == null) {
            out.add(RowOutcome.error(0, "No account is mapped for Accounts Receivable postings. Map "
                    + "one under General Ledger, Posting Accounts, then try again."));
            return out;
        }
        BigDecimal gl = ledger.accountBalanceAsOf(companyId, arAccount, tbDate.get());
        BigDecimal items = invoices.sumOpeningBalanceBase(companyId);
        BigDecimal gap = gl.setScale(2, RoundingMode.HALF_UP).subtract(items.setScale(2, RoundingMode.HALF_UP));
        String what = "customer open items total " + money(items) + "; the receivables account held "
                + money(gl) + " at the go-live date " + tbDate.get();
        ctx.addNote("The opening trial balance already holds the receivables balance, so these items "
                + "go to the customer ledger only — no second journal.");
        if (gap.signum() == 0) {
            ctx.addNote("They agree: " + what + ".");
        } else if (ctx.flag(OPT_ACCEPT)) {
            ctx.addNote("Accepted difference of " + money(gap.abs()) + ": " + what + ".");
        } else {
            out.add(RowOutcome.error(0, "The items will not match the receivables balance: " + what
                    + " (difference " + money(gap.abs()) + "). Correct the file, or tick \"Accept a "
                    + "difference\" if more items follow."));
        }
        return out;
    }

    private RowOutcome importRow(Long companyId, String companyUid, ImportRow row, boolean postToGl,
                                 LocalDate tbDate, ImportContext ctx) {
        String code = ImportParsers.requireText(row, COL_CUSTOMER).trim();
        Customer customer = customers.findByCompanyIdAndCode(companyId, code)
                .orElseThrow(() -> new IllegalArgumentException("Customer '" + code + "' was not found."));
        String doc = ImportParsers.requireText(row, COL_DOC).trim();
        LocalDate date = ImportParsers.parseDate(row, COL_DATE);
        if (date == null) {
            throw new IllegalArgumentException("'" + COL_DATE + "' is required.");
        }
        LocalDate due = ImportParsers.parseDate(row, COL_DUE);
        if (due != null && due.isBefore(date)) {
            throw new IllegalArgumentException("The due date is before the document date.");
        }
        if (tbDate != null && date.isAfter(tbDate)) {
            throw new IllegalArgumentException("Dated after the go-live date (" + tbDate
                    + ") — an invoice raised after go-live is entered as a normal sale.");
        }
        BigDecimal amount = ImportParsers.parseDecimal(row, COL_AMOUNT);
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("'" + COL_AMOUNT + "' must be more than zero.");
        }
        String currency = row.get(COL_CURRENCY).trim().toUpperCase(Locale.ROOT);
        if (!ctx.claimSet("doc").add(customer.getId() + "|" + doc.toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Document " + doc + " for " + code
                    + " appears twice in this file.");
        }
        if (invoices.existsByCompanyIdAndCustomerIdAndSourceAndDocumentNo(
                companyId, customer.getId(), ArInvoiceSource.OPENING_BALANCE, doc)) {
            throw new IllegalArgumentException("Document " + doc + " for " + code
                    + " was already imported as an opening balance.");
        }
        ArInvoiceDto item = openingBalances.importOpeningItem(new SetOpeningBalanceRequest(
                companyUid, customer.getUid(), amount, currency.isEmpty() ? null : currency,
                date, due, doc), postToGl);
        return RowOutcome.create(row.rowNumber(), code + " " + doc).withMessage(
                (currency.isEmpty() ? "" : currency + " ") + money(amount) + " due " + item.dueDate()
                        + (postToGl ? " — booked to receivables." : " — customer ledger only."));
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
