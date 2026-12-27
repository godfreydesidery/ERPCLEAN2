package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosQuoteDto;
import com.erp.modules.sales.domain.dto.SalePricingDto;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.parties.domain.entity.Agent;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.routes.domain.entity.Route;
import com.erp.modules.routes.repository.RouteRepository;
import com.erp.modules.routes.service.RouteService;
import com.erp.modules.parties.repository.AgentRepository;
import com.erp.modules.ar.service.ArBalanceService;
import com.erp.modules.gl.domain.entity.JournalEntry;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.parties.repository.PaymentTermsRepository;
import com.erp.modules.products.domain.dto.UnitListPriceDto;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductBulkPack;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.domain.enums.DimensionType;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.products.service.PriceResolutionService;
import com.erp.modules.sales.domain.dto.CreateTaxRateRequest;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.FinaliseInvoiceRequest;
import com.erp.modules.sales.domain.dto.InvoicePostingTotalsDto;
import com.erp.modules.sales.domain.dto.MarkInvoiceExportRequest;
import com.erp.modules.sales.domain.dto.OverrideLinePriceRequest;
import com.erp.modules.sales.domain.dto.SaleFinalisedPayload;
import com.erp.modules.sales.domain.dto.SaleVoidedPayload;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceLineDto;
import com.erp.modules.sales.domain.dto.SetLineBatchesRequest;
import com.erp.modules.sales.domain.dto.SalesInvoicePaymentDto;
import com.erp.modules.sales.domain.dto.TaxRateDto;
import com.erp.modules.sales.domain.dto.UpdateInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.UpdateTaxRateRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.VatReliefKind;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.domain.entity.SalesInvoicePayment;
import com.erp.modules.sales.domain.entity.TaxRate;
import com.erp.modules.sales.domain.enums.DocumentOrigin;
import com.erp.modules.sales.domain.enums.InvoiceStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.SalesInvoiceLineRepository;
import com.erp.modules.sales.repository.SalesInvoicePaymentRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.sales.repository.TaxRateRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.ConvertedAmount;
import com.erp.platform.common.money.FxDocumentConverter;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales invoice lifecycle service (ADR-0008, FR-SALES-01..25).
 *
 * <p>Security: {@code scopeGuard.assertCanActIn} on EVERY read path (brief §4a).
 * Cross-tenant refs (customer, agent, product, unit) resolved scoped to invoice's company (F15).
 * Paid-in-full invariant enforced at finalise (D-8). Finalised invoices immutable (BR-SALES-08).
 */
@Service
@Transactional
public class SalesInvoiceServiceImpl implements SalesInvoiceService {

    private static final Logger log = LoggerFactory.getLogger(SalesInvoiceServiceImpl.class);

    /** Shown when a sale that already has item returns is reversed or voided whole (ADR-0072). */
    static final String POS_RETURNS_BLOCK_VOID_MESSAGE =
            "Some items on this sale were already returned. Return the remaining items with "
                    + "Return items.";

    private final SalesInvoiceRepository invoices;
    private final SalesInvoiceLineRepository lines;
    private final SalesInvoicePaymentRepository payments;
    private final TaxRateRepository taxRates;
    private final CustomerRepository customers;
    private final AgentRepository agents;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final PriceResolutionService priceResolutionService;
    private final ProductBulkPackRepository bulkPacks;
    private final CompanyRepository companies;
    private final SalesInvoiceCodeGenerator codeGen;
    private final InvoiceTotalsCalculator totalsCalc;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final OutboxPublisher outbox;
    private final RouteService routeService;
    private final RouteRepository routeRepository;
    /** ADR-0014 D-9: credit-limit check at finalise for CREDIT_ACCOUNT customers. */
    private final ArBalanceService arBalanceService;
    /** Base-currency credit exposure (owner ruling 2026-10-02: per currency, reliable rows only). */
    private final CreditExposureCalculator creditExposure;
    private final PermissionResolver permissionResolver;
    /** ADR-0036 D-3/D-4: converts face amounts to base and stamps the FX triple at finalise. */
    private final FxDocumentConverter fxConverter;
    /** ADR-0041 D1: resolves customer payment terms to stamp settlement discount at finalise. */
    private final PaymentTermsRepository paymentTermsRepo;
    /** Cross-module read: resolves the posted SALES journal entry uid for the "View Journal" link. */
    private final JournalEntryRepository journalEntries;
    /** Owner decision 2026-07-05 (V87): synchronous "block negative stock on sale" pre-check. */
    private final NegativeStockGuard negativeStockGuard;
    /** Owner decision 2026-08-01 (V93): synchronous "sale at or below cost" policy check. */
    private final BelowCostGuard belowCostGuard;
    /** K7: manager-authorised discount ceiling. Ships OFF, so no tenant's behaviour changes. */
    private final DiscountAuthorisationGuard discountGuard;
    /** Makes the mandatory-agent rule satisfiable on a company whose agent master is empty. */
    private final InternalAgentProvisioner internalAgents;
    /** LSF-04: the company's "Counter" agent, for sales rung by root (who can hold no agent). */
    private final CounterAgentProvisioner counterAgents;
    /** Names the user who created each invoice (the cashier, for a POS sale). Batch-only by design. */
    private final UserLookupService userLookup;
    /** Base-currency minor units for the VAT-return output summary (converted per document). */
    private final com.erp.platform.common.money.CurrencyMinorUnits minorUnits;
    /** SAL-07: a voided order-billed invoice hands its quantities back to the delivery. */
    private final DeliveryService deliveryService;
    /** SAL-02: a POS sale whose till session is still OPEN is reversed at the till, not here. */
    private final com.erp.modules.sales.repository.PosSessionRepository posSessions;
    private final CompanyCalendar calendar;
    /** ADR-0072: a sale with item returns is not voided whole — that would refund the goods twice. */
    private final com.erp.modules.sales.repository.PosSaleReturnRepository posReturns;
    /**
     * G-44: re-verifies a manager's step-up for a credit sale over the limit. Reached through the IAM
     * service interface and a DTO return type only, exactly as the POS reversal does.
     */
    private final com.erp.modules.iam.service.StepUpAuthService stepUpAuth;

    private final LateOfflineSaleVoidReversal lateSaleVoidReversal;
    /** ADR-0078: the IMEI / serial numbers on a sale. Does nothing for untracked products. */
    private final SoldSerialService soldSerials;

    /** ADR-0083: which batches a sale is made from. */
    private final SoldBatchService soldBatches;
    /** ADR-0082: the VAT each line is given, and the buyer copied onto the finalised invoice. */
    private final LineVatPolicy lineVat;
    private final InvoiceBuyerSnapshot buyerSnapshot;
    private final com.erp.platform.common.tax.VatFacts vatFacts;
    /** ADR-0086: offers and quantity prices on draft lines, and the count of their use. */
    private final SaleOfferApplier offerApplier;
    private final OfferUsageRecorder offerUsage;

    public SalesInvoiceServiceImpl(SalesInvoiceRepository invoices,
                                   SalesInvoiceLineRepository lines,
                                   SalesInvoicePaymentRepository payments,
                                   TaxRateRepository taxRates,
                                   CustomerRepository customers,
                                   AgentRepository agents,
                                   ProductRepository products,
                                   UnitOfMeasureRepository units,
                                   PriceResolutionService priceResolutionService,
                                   ProductBulkPackRepository bulkPacks,
                                   CompanyRepository companies,
                                   SalesInvoiceCodeGenerator codeGen,
                                   InvoiceTotalsCalculator totalsCalc,
                                   ScopeGuard scopeGuard,
                                   AuditService audit,
                                   OutboxPublisher outbox,
                                   RouteService routeService,
                                   RouteRepository routeRepository,
                                   ArBalanceService arBalanceService,
                                   PermissionResolver permissionResolver,
                                   FxDocumentConverter fxConverter,
                                   PaymentTermsRepository paymentTermsRepo,
                                   JournalEntryRepository journalEntries,
                                   NegativeStockGuard negativeStockGuard,
                                   BelowCostGuard belowCostGuard,
                                   DiscountAuthorisationGuard discountGuard,
                                   InternalAgentProvisioner internalAgents,
                                   UserLookupService userLookup,
                                   com.erp.platform.common.money.CurrencyMinorUnits minorUnits,
                                   CreditExposureCalculator creditExposure,
                                   CounterAgentProvisioner counterAgents,
                                   DeliveryService deliveryService,
                                   com.erp.modules.sales.repository.PosSessionRepository posSessions,
                                   CompanyCalendar calendar,
                                   com.erp.modules.sales.repository.PosSaleReturnRepository posReturns,
                                   LateOfflineSaleVoidReversal lateSaleVoidReversal,
                                   com.erp.modules.iam.service.StepUpAuthService stepUpAuth,
                                   SoldSerialService soldSerials,
                                   SoldBatchService soldBatches,
                                   LineVatPolicy lineVat,
                                   InvoiceBuyerSnapshot buyerSnapshot,
                                   com.erp.platform.common.tax.VatFacts vatFacts,
                                   SaleOfferApplier offerApplier,
                                   OfferUsageRecorder offerUsage) {
        this.offerApplier = offerApplier;
        this.offerUsage = offerUsage;
        this.lineVat = lineVat;
        this.buyerSnapshot = buyerSnapshot;
        this.vatFacts = vatFacts;
        this.soldSerials = soldSerials;
        this.soldBatches = soldBatches;
        this.lateSaleVoidReversal = lateSaleVoidReversal;
        this.posReturns = posReturns;
        this.stepUpAuth = stepUpAuth;
        this.counterAgents = counterAgents;
        this.invoices = invoices;
        this.lines = lines;
        this.payments = payments;
        this.taxRates = taxRates;
        this.customers = customers;
        this.agents = agents;
        this.products = products;
        this.units = units;
        this.priceResolutionService = priceResolutionService;
        this.bulkPacks = bulkPacks;
        this.companies = companies;
        this.codeGen = codeGen;
        this.totalsCalc = totalsCalc;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.outbox = outbox;
        this.routeService = routeService;
        this.routeRepository = routeRepository;
        this.arBalanceService = arBalanceService;
        this.permissionResolver = permissionResolver;
        this.fxConverter = fxConverter;
        this.paymentTermsRepo = paymentTermsRepo;
        this.journalEntries = journalEntries;
        this.negativeStockGuard = negativeStockGuard;
        this.belowCostGuard = belowCostGuard;
        this.discountGuard = discountGuard;
        this.internalAgents = internalAgents;
        this.userLookup = userLookup;
        this.minorUnits = minorUnits;
        this.creditExposure = creditExposure;
        this.deliveryService = deliveryService;
        this.posSessions = posSessions;
        this.calendar    = calendar;
    }

    // -------------------------------------------------------------------------
    // Invoice lifecycle
    // -------------------------------------------------------------------------

    @Override
    public SalesInvoiceDto create(CreateSalesInvoiceRequest req) {
        // Resolve companyUid → id + assert scope (brief §4b)
        Long companyId = resolveCompanyId(req.companyUid());
        RequestContext.Principal ctx = RequestContext.get();
        scopeGuard.assertCanActIn(ctx, companyId);

        // Branch from RequestContext — NOT the body (brief §4b)
        Long branchId = ctx != null ? ctx.branchId() : null;
        if (branchId == null) {
            throw new IllegalStateException("No active branch in context.");
        }

        // Resolve customer scoped to this company (F15)
        Customer customer = resolveCustomer(companyId, req.customerUid());

        // Resolve agent: explicit uid or auto-default to logged-in user's internal agent (FR-SALES-15)
        Long agentId = resolveAgentId(companyId, req.agentUid(), ctx);

        // Resolve route: explicit routeUid takes precedence; else default from agent's primary route
        // (FR-ROUTE-13, ADR-0012 D-6b). Fail open to null — never blocks a sale (BR-ROUTE-05).
        Long routeId = resolveRouteId(companyId, agentId, branchId, req.routeUid());

        SalesInvoice inv = new SalesInvoice(companyId, branchId,
                customer.getId(), agentId, req.currency(), actorId());
        inv.setNotes(req.notes());
        inv.setRouteId(routeId);
        // S-09: the customer's own LPO / PO reference (blank → null).
        String customerPo = req.customerPoNumber() == null ? "" : req.customerPoNumber().trim();
        inv.setCustomerPoNumber(customerPo.isEmpty() ? null : customerPo);

        // ADR-0041 D1 — early payment-terms override on a DIRECT invoice (optional). When present,
        // resolve scoped to this company and stamp it now; a finalise-time override still wins.
        Long createTermId = resolvePaymentTermsOverrideId(companyId, req.paymentTermsUid());
        if (createTermId != null) {
            inv.setPaymentTermsId(createTermId);
        }

        // ADR-0082: decided now and kept for the whole draft, so its lines never mix two rules.
        if (LineVatPolicy.reliefOf(customer) != null && vatFacts.registered(companyId)) {
            inv.relieveOfVat(VatReliefKind.EXEMPT_CUSTOMER, customer.getTaxExemptionRef());
        }

        SalesInvoice saved = invoices.save(inv);
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_CREATE, "sales_invoices",
                        saved.getId(), saved.getUid())
                .detail(Map.of(
                        "customerUid", req.customerUid(),
                        "agentId", String.valueOf(agentId),
                        "documentType", saved.getDocumentType().name())));

        return toDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SalesInvoiceDto getByUid(String uid) {
        SalesInvoice inv = requireInvoice(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        SalesInvoiceDto dto = toDto(inv)
                .withOfferSaving(lines.findByInvoiceIdOrderByLineNo(inv.getId()).stream()
                        .map(l -> SaleOfferApplier.offerSaving(l, minorUnits.of(inv.getCurrency())))
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
        if (rewards == null) {
            return dto;
        }
        int earned = rewards.earnedOn(inv.getCompanyId(), inv.getId());
        return dto.withPoints(earned == 0 ? null : earned,
                rewards.balance(inv.getCompanyId(), inv.getCustomerId()));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isVoid(Long companyId, String invoiceUid) {
        return companyId != null && invoiceUid != null
                && invoices.findByUidAndCompanyId(invoiceUid, companyId)
                        .map(i -> i.getStatus() == com.erp.modules.sales.domain.enums.InvoiceStatus.VOID)
                        .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<String> findInvoiceNumber(Long companyId, String invoiceUid) {
        if (companyId == null || invoiceUid == null) {
            return java.util.Optional.empty();
        }
        return invoices.findByUidAndCompanyId(invoiceUid, companyId)
                .map(i -> i.getInvoiceNumber())
                .filter(n -> !n.isBlank());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SalesInvoiceDto> list(Long companyId, String q, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (q != null && !q.isBlank()) {
            return invoices.search(companyId, q, pageable).map(this::toDto);
        }
        return invoices.findByCompanyId(companyId, pageable).map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SalesInvoiceDto> list(Long companyId, String q, String status, LocalDate fromDate,
                                      LocalDate toDate, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        java.util.List<InvoiceStatus> statuses = java.util.List.of(InvoiceStatus.values());
        boolean anyStatus = status == null || status.isBlank();
        if (!anyStatus) {
            try {
                statuses = java.util.List.of(InvoiceStatus.valueOf(status.strip().toUpperCase()));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Choose a valid invoice status to filter by.");
            }
        }
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }
        Instant from = fromDate != null
                ? calendar.startOfDay(companyId, fromDate) : Instant.EPOCH;
        Instant to = toDate != null
                ? calendar.endOfDayExclusive(companyId, toDate)
                : Instant.parse("9999-12-31T00:00:00Z");
        boolean anyText = q == null || q.isBlank();
        String pattern = anyText ? "%" : "%" + q.strip().toLowerCase()
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        // SAL-10: newest first unless the caller asked for an order (the list used to be unsorted,
        // which on Postgres reads as oldest first).
        Pageable paged = pageable.getSort().isSorted()
                ? pageable
                : org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(),
                        pageable.getPageSize(),
                        org.springframework.data.domain.Sort.by(
                                org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        return invoices.searchFiltered(companyId, anyStatus, statuses, from, to, anyText, pattern,
                paged).map(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SalesInvoiceDto> listPosSalesSince(Long companyId, Long branchId, Instant from,
                                                   Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        // The branch only narrows a company-scoped query, so a branch id from another company
        // simply matches nothing — it cannot widen what the caller sees.
        return invoices.findPosSalesSince(companyId, branchId, from, pageable).map(this::toDto);
    }

    @Override
    public void finalise(String uid, FinaliseInvoiceRequest req) {
        FinaliseInvoiceRequest safeReq = req != null ? req : new FinaliseInvoiceRequest();
        SalesInvoice inv = requireInvoice(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "finalise");

        List<SalesInvoiceLine> lineList = lines.findByInvoiceIdOrderByLineNo(inv.getId());
        if (lineList.isEmpty()) {
            throw new IllegalStateException("Cannot finalise an invoice with no lines.");
        }

        // ADR-0021 D-6: DIRECT and POS invoices issue stock on finalise (issuesStock=true).
        // POS is a DIRECT-class invoice (ADR-0029 D-5, DocumentOrigin javadoc) — it has no
        // delivery step, so stock must be issued at finalise just like a walk-in invoice.
        // SO-sourced invoices post revenue only — delivery already issued stock (issuesStock=false).
        boolean issuesStock = (inv.getOrigin() == com.erp.modules.sales.domain.enums.DocumentOrigin.DIRECT
                || inv.getOrigin() == com.erp.modules.sales.domain.enums.DocumentOrigin.POS);

        // ADR-0068 D-5: an offline sale (marked by the sync path BEFORE finalise, never by an API
        // caller) already happened and was paid for on a till that could not reach this server.
        // It is posted under its own rules: stock is still claimed but never refused, the below-cost
        // block does not apply, and the business date is the time it was SOLD. What it broke is
        // flagged for a manager by the sync service instead.
        boolean offline = inv.isSoldOffline();
        if (offline && inv.getFinalisedAt() == null) {
            throw new IllegalStateException("An offline sale must carry the time it was sold.");
        }

        // ADR-0086: a back-office draft is never finalised at a price its user has not seen.
        if (repricedForOffers(inv)) {
            BigDecimal shown = inv.getGrossTotalAmount();
            offerApplier.apply(inv, lineList, Instant.now(), null);
            requireOfferedWeights(inv, lineList);
            totalsCalc.recompute(inv, lineList);
            if (inv.getGrossTotalAmount().compareTo(shown) != 0) {
                throw new com.erp.platform.common.api.ConflictException(
                        "Prices or offers have changed since these lines were added. "
                                + "Use Refresh offers and check the total.");
            }
        }

        // Owner decision 2026-07-05 (V87, sales_settings.allow_negative_stock): synchronous
        // negative-stock pre-check — THE enforcement point (see NegativeStockGuard javadoc). Stock
        // for this invoice is deducted later, asynchronously, by SaleIssueStockHandler; the check
        // MUST run here, before this transaction commits, or a blocked sale would already be
        // irreversibly on the outbox. SO-sourced invoices never issue stock at finalise, so they
        // are exempt (the delivery that fed them was already guarded at DeliveryServiceImpl.create).
        if (issuesStock) {
            // Aggregate the requested base qty PER PRODUCT across all lines before checking, so two
            // lines of the same product are guarded against availability cumulatively — otherwise
            // each line would pass independently and the sum could still oversell (a trivial bypass).
            Map<Long, BigDecimal> requestedByProduct = new LinkedHashMap<>();
            for (SalesInvoiceLine line : lineList) {
                BigDecimal q = line.getQtyInBase() == null ? BigDecimal.ZERO : line.getQtyInBase();
                requestedByProduct.merge(line.getProductId(), q, BigDecimal::add);
            }
            for (Map.Entry<Long, BigDecimal> perProduct : requestedByProduct.entrySet()) {
                Product product = products.findByCompanyIdAndId(inv.getCompanyId(), perProduct.getKey())
                        .orElseThrow(() -> new NotFoundException("Product not found."));
                if (offline) {
                    negativeStockGuard.claimWithoutBlocking(
                            inv.getCompanyId(), inv.getBranchId(),
                            product.getId(), product.getUid(), product.isStockable(),
                            perProduct.getValue());
                } else {
                    negativeStockGuard.assertAvailable(
                            inv.getCompanyId(), inv.getBranchId(),
                            product.getId(), product.getUid(), product.isStockable(),
                            product.getName(), perProduct.getValue());
                }
            }
        }

        // ADR-0078: a tracked item must name an in-stock unit for each one sold. Only where this
        // invoice issues the stock itself; an order-billed one named its units on the delivery.
        Map<Long, List<String>> serialsByLine = issuesStock
                ? soldSerials.finaliseLines(inv, lineList, calendar.dateOf(inv.getCompanyId(),
                        offline ? inv.getFinalisedAt() : Instant.now()))
                : Map.of();
        // ADR-0083: fixes the batches; after the claim above, whose lock keeps two tills apart.
        if (issuesStock) {
            soldBatches.finaliseLines(inv, lineList, calendar.dateOf(inv.getCompanyId(),
                    offline ? inv.getFinalisedAt() : Instant.now()));
        }

        // ADR-0087: prescription medicines. An offline sale is handled by its sync, never refused.
        if (issuesStock && !offline && dispensing != null) {
            dispensing.finalised(dispensed(inv, lineList, Instant.now()), safeReq.dispensing());
        }

        buyerSnapshot.stamp(inv);

        // Recompute totals one final time and freeze
        totalsCalc.recompute(inv, lineList);

        // Owner decision 2026-08-01 (V93, sales_settings.below_cost_action): "sale at or below cost"
        // policy. Runs immediately AFTER the recompute above, and that ordering is load-bearing —
        // the guard compares against each line's freshly derived netAmount, which is where the
        // VAT-inclusive branch (ADR-0056) and the discount apportionment already live. Comparing the
        // raw unit_price_amount instead would read a GROSS figure on an inclusive price list and let
        // a line ~18% under cost through. Rejecting here rolls the whole finalise back, so nothing
        // reaches the outbox (same reasoning as the negative-stock pre-check above).
        //
        // Owner decision 2026-08-01: DIRECT and POS only — the origins where the price is agreed at
        // the moment of sale and nothing has shipped yet. An SO-billed invoice is deliberately NOT
        // checked: its delivery has already issued the stock, so rejecting at finalise would strand
        // goods the customer physically holds, with no way to raise the invoice and no override
        // under BLOCK. Below-cost order billing is a pricing question to catch on the order, not a
        // reason to refuse the paperwork after the goods have gone.
        if (issuesStock && !offline) {
            belowCostGuard.assertNotBelowCost(
                    inv.getCompanyId(), inv.getBranchId(), inv.getId(), inv.getUid(),
                    offerUsage.judgedForCost(inv.getCompanyId(), lineList).stream()
                            // A service charge or delivery fee is not goods sold below cost.
                            .filter(l -> l.getPriceSource() == null
                                    || !l.getPriceSource().isBillExtra())
                            .map(l -> new BelowCostGuard.PricedLine(
                                    l.getProductId(), l.getProductName(),
                                    l.getNetAmount(), l.getQtyInBase()))
                            .toList(),
                    Boolean.TRUE.equals(safeReq.belowCostApproved()));
        }

        offerUsage.record(inv, lineList, actorId(), offline);

        // ADR-0036 D-4: stamp the immutable FX rate-triple at finalise (totals are now frozen).
        // toBase converts the gross to company base currency; for a base-currency invoice it is the
        // identity short-circuit (rate=1, base==face) — the day-1 no-regression path (D-8). A foreign
        // currency with no effective rate throws FxRateNotFoundException (the document cannot finalise
        // without a rate — OQ-FX-06). The poster (GLPostingSafeInvoker) re-applies the same effective
        // rate on the same posting date, so the stamped base equals the posted-journal base.
        ConvertedAmount fxConv = fxConverter.toBase(
                inv.getGrossTotalAmount(), inv.getCurrency().value(), inv.getCompanyId(),
                offline ? calendar.dateOf(inv.getCompanyId(), inv.getFinalisedAt())
                        : calendar.today(inv.getCompanyId()));
        inv.setFxRate(fxConv.rate());
        inv.setBaseGrossTotalAmount(fxConv.baseAmount());
        inv.setRateAt(fxConv.rateAt());

        // ADR-0014 D-9/D-10: resolve customer kind to decide cash-vs-credit path.
        Customer customer = customers.findById(inv.getCustomerId())
                .orElseThrow(() -> new NotFoundException(
                        "The customer linked to this invoice could not be found."));
        boolean isCreditCustomer = customer.getCustomerKind()
                == com.erp.modules.parties.domain.enums.CustomerKind.CREDIT_ACCOUNT;

        // ADR-0041 D1 — resolve + stamp the payment terms on the SI (data-only). Priority:
        //   1. finalise-time override (safeReq.paymentTermsUid)
        //   2. a term already stamped at create (CreateSalesInvoiceRequest.paymentTermsUid)
        //   3. the customer's default payment_terms_id
        // The downstream AR open item (ArSalePostedHandler) derives the due date + settlement-discount
        // fields via PaymentTermsDueDateCalculator. SO-sourced invoices keep the SO-inherited term
        // (set at delivery-billing) unless a finalise override is explicitly supplied.
        Long resolvedTermId = resolvePaymentTermsOverrideId(inv.getCompanyId(), safeReq.paymentTermsUid());
        if (resolvedTermId == null) {
            resolvedTermId = inv.getPaymentTermsId();   // create-time override or SO-inherited term
        }
        if (resolvedTermId == null
                && customer.getPaymentTermsId() != null
                && paymentTermsRepo.findById(customer.getPaymentTermsId()).isPresent()) {
            resolvedTermId = customer.getPaymentTermsId();
        }
        inv.setPaymentTermsId(resolvedTermId);

        List<SalesInvoicePayment> paymentList = payments.findByInvoiceId(inv.getId());

        if (isCreditCustomer) {
            // Credit customers: validate currency only; no paid-in-full requirement (D-10).
            // Any partial payment is valid; the AR open item carries the residual.
            // Currency check: mirror BR-CUR-07 (same rule as assertPaidInFull, different path).
            for (SalesInvoicePayment p : paymentList) {
                if (!inv.getCurrency().equals(p.getCurrency())) {
                    // BR-CUR-07: payment currency must match the invoice currency
                throw new IllegalStateException(
                            "The payment currency (" + p.getCurrency()
                                    + ") does not match the invoice currency (" + inv.getCurrency()
                                    + "). All payments must be in the same currency as the invoice.");
                }
            }

            recordTillChange(inv, paymentList);

            // Credit-limit check (ADR-0014 D-9): existing AR balance + this gross must not exceed
            // limit — all in BASE currency (owner ruling 2026-10-02). Unconverted (V62-filled)
            // foreign AR and a foreign invoice gross count at today's rate; a missing rate fails
            // closed (treated as over the limit).
            //
            // LRB-05: the credit this invoice extends is what is left unpaid after the tenders
            // already applied at the counter (same currency, checked above), not its gross. A sale
            // the customer pays in full adds no exposure, so it is never a credit-limit question —
            // it used to be refused as "no permission to override the credit limit" whenever the
            // customer's existing balance was over the limit.
            //
            // ADR-0084 C-3: a hold is checked on the same condition, with the same override.
            BigDecimal unpaidOnThisInvoice = unpaidAfterCounterPayments(
                    inv.getGrossTotalAmount(), paymentList);
            if (unpaidOnThisInvoice.signum() > 0) {
                assertCreditAllowed(inv, customer, unpaidOnThisInvoice,
                        safeReq.creditOverrideAuthorisedByUid());
            }
        } else {
            // Cash customer: full paid-in-full invariant applies (ADR-0008 D-8, BR-SALES-07).
            assertPaidInFull(inv, paymentList);
        }

        // ADR-0086: points for the money paid at the till. Before the status changes, so this sale
        // does not itself keep points alive that had already run out.
        if (rewards != null && inv.getOrigin() == DocumentOrigin.POS) {
            rewards.earn(rewardSale(inv), moneyPaid(inv, lineList, paymentList));
        }

        // Assign invoice number (ADR-0008 D-7, FR-SALES-23)
        String number = codeGen.next(inv.getCompanyId());
        inv.setInvoiceNumber(number);
        inv.setStatus(InvoiceStatus.FINALISED);
        if (!offline) {
            inv.setFinalisedAt(Instant.now());   // an offline sale keeps the time it was sold
        }
        inv.setFinalisedBy(actorId());
        inv.setUpdatedAt(Instant.now());
        inv.setUpdatedBy(actorId());

        // Emit SALE.FINALISED outbox event (ADR-0008 D-9, ADR-0009 D-3) — inside the finalise TX.
        // Build line items: look up product uid for each line (scalar, batch by id).
        Map<Long, String> productUids = products.findAllById(
                        lineList.stream().map(SalesInvoiceLine::getProductId).toList())
                .stream()
                .collect(java.util.stream.Collectors.toMap(
                        com.erp.modules.products.domain.entity.Product::getId,
                        com.erp.modules.products.domain.entity.Product::getUid));

        List<SaleFinalisedPayload.LineItem> payloadLines = lineList.stream()
                .map(l -> new SaleFinalisedPayload.LineItem(
                        l.getProductId(),
                        productUids.getOrDefault(l.getProductId(), ""),
                        l.getUnitId(),
                        l.getQtyInBase(),
                        serialsByLine.get(l.getId())))
                .toList();

        // issuesStock was resolved earlier (before the negative-stock guard, above) — reused here.
        outbox.publish(
                DomainEventType.SALE_FINALISED,
                DomainEventType.AGG_SALES_INVOICE,
                inv.getId(),
                inv.getUid(),
                inv.getCompanyId(),
                inv.getBranchId(),
                new SaleFinalisedPayload(
                        inv.getUid(),
                        inv.getCompanyId(),
                        inv.getBranchId(),
                        inv.getFinalisedAt(),
                        payloadLines,
                        issuesStock,
                        number));

        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_FINALISE, "sales_invoices",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "invoiceNumber", number,
                        "grossTotal", inv.getGrossTotalAmount().toPlainString(),
                        "vatTotal", inv.getVatTotalAmount().toPlainString())));
    }

    /** The hold and the credit limit, for the part of the invoice left unpaid. */
    private void assertCreditAllowed(SalesInvoice inv, Customer customer, BigDecimal unpaid,
                                     String approverUid) {
        boolean onHold = customer.isOnCreditHold();
        com.erp.platform.common.money.Money creditLimit = customer.getCreditLimit();
        CreditExposureCalculator.Assessment exposure = null;
        if (creditLimit != null && creditLimit.isPresent()
                && creditLimit.getAmount().compareTo(BigDecimal.ZERO) > 0) {
            exposure = creditExposure.assess(
                    inv.getCompanyId(), inv.getCustomerId(), unpaid,
                    com.erp.platform.common.money.CurrencyCode.value(inv.getCurrency()),
                    creditLimit, calendar.today(inv.getCompanyId()), null, inv.getId());
        }
        boolean overLimit = exposure != null && exposure.breached();
        if (!onHold && !overLimit) {
            return;
        }

        boolean hasOverride = permissionResolver.hasPermission(
                RequestContext.get(), "SALES.CREDIT.OVERRIDE", System.currentTimeMillis());
        // G-44: a cashier without the authority may still go ahead when a manager approved it at
        // the till. The approval is re-resolved here, never trusted: a real, active, different user
        // who holds SALES.CREDIT.OVERRIDE in THIS invoice's company.
        String approvedBy = null;
        if (!hasOverride && approverUid != null && !approverUid.isBlank()) {
            var verdict = stepUpAuth.verifyAuthoriserUid(
                    approverUid.strip(), "SALES.CREDIT.OVERRIDE", inv.getCompanyId());
            if (!verdict.authorised()) {
                throw new com.erp.modules.sales.domain.exception.CreditLimitException(
                        com.erp.modules.sales.domain.exception.CreditLimitException.APPROVAL_REFUSED,
                        (onHold ? "The approval to sell on credit to a customer on hold could not"
                                : "The approval to go over this customer's credit limit could not")
                                + " be confirmed. Ask a manager who can approve credit to"
                                + " approve it, then try again.");
            }
            approvedBy = verdict.authoriserUsername();
            hasOverride = true;
        }
        if (!hasOverride) {
            // ADR-0014 D-9 / SALES.CREDIT.OVERRIDE permission required for override
            if (onHold) {
                String reason = customer.getCreditHoldReason();
                throw new com.erp.modules.sales.domain.exception.CreditLimitException(
                        com.erp.modules.sales.domain.exception.CreditLimitException.ON_HOLD,
                        "This customer's account is on hold"
                                + (reason != null && !reason.isBlank() ? " (" + reason + ")" : "")
                                + ", so nothing more can be sold to them on credit. Take full payment,"
                                + " or ask someone allowed to override the credit hold.");
            }
            // ARC-21: name the limit, the exposure and the shortfall so the counter can tell the
            // customer exactly how much to pay to continue.
            throw new com.erp.modules.sales.domain.exception.CreditLimitException(
                    com.erp.modules.sales.domain.exception.CreditLimitException.LIMIT_EXCEEDED,
                    (exposure.rateMissing()
                            ? CreditExposureCalculator.missingRateSentence(
                                    exposure.missingRateCurrencies())
                            : CreditExposureCalculator.breachSentence(exposure))
                            + " You do not have permission to override the credit limit.");
        }

        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        if (approvedBy != null) {
            detail.put("authorisedBy", approvedBy);
            detail.put("authorisedByUid", approverUid.strip());
        }
        detail.put("customerUid", customer.getUid());
        if (onHold) {
            detail.put("onHold", "true");
            detail.put("creditStatus", String.valueOf(customer.getCreditStatus()));
        }
        if (overLimit) {
            detail.put("creditLimit", creditLimit.getAmount().toPlainString());
            detail.put("creditLimitCurrency", creditLimit.getCurrency().value());
            detail.put("projectedBalance", exposure.exposure().toPlainString());
            detail.put("projectedBalanceCurrency", exposure.baseCurrency());
            if (exposure.rateMissing()) {
                detail.put("rateMissingCurrencies",
                        String.join(",", exposure.missingRateCurrencies()));
            }
        }
        audit.record(AuditEvent.of(AuditActions.SALES_CREDIT_OVERRIDE, "sales_invoices",
                        inv.getId(), inv.getUid())
                .detail(detail));
    }

    @Override
    public void voidInvoice(String uid, VoidInvoiceRequest req) {
        doVoidInvoice(uid, req, false);
    }

    @Override
    public void voidPosInvoice(String uid, VoidInvoiceRequest req) {
        doVoidInvoice(uid, req, true);
    }

    /**
     * Shared void implementation.
     *
     * <p>{@code posReversal=true} (till "reverse sale") skips the FLOW-ORDER-TO-CASH-027
     * direct-payment guard below: every POS sale is paid at the till, so that guard would make
     * the POS.SALE.VOID feature permanently unsatisfiable — a cashier could never reverse a
     * just-rung mistake. {@link PosSaleServiceImpl#reverseSale} is the only caller and already
     * restricts this path to a POS-origin invoice on an OPEN session (the till absorbs the cash
     * back); a settled/closed-session POS invoice still goes through the standard credit-note
     * flow. The AR-allocation guard always applies — a POS invoice with AR receipts allocated
     * against it (e.g. later settled on account) is not the till-reversal case.
     *
     * <p>No separate "reverse the payment leg" bookkeeping is needed: excluding VOID invoices is
     * already built into every cash-tender read (finalised-only), so a voided POS sale simply
     * stops contributing to the session's expected-cash math the next time it's computed.
     */
    private void doVoidInvoice(String uid, VoidInvoiceRequest req, boolean posReversal) {
        SalesInvoice inv = requireInvoice(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        if (inv.getStatus() != InvoiceStatus.FINALISED) {
            throw new IllegalStateException(
                    "Only FINALISED invoices can be voided; current status: " + inv.getStatus());
        }
        // ADR-0072 (owner ruling 2026-11-21): once any item has been returned and refunded, the
        // whole sale can no longer be voided — the void reverses ALL revenue, VAT, cash and stock and
        // would hand the returned goods' money back a second time. Covers the till reverse and the
        // back-office void alike (both land here).
        if (posReturns.existsByCompanyIdAndSalesInvoiceId(inv.getCompanyId(), inv.getId())) {
            throw new com.erp.platform.common.api.ConflictException(POS_RETURNS_BLOCK_VOID_MESSAGE);
        }
        // FLOW-ORDER-TO-CASH-027 (AR path): block void when AR receipts/allocations have been
        // posted against this invoice (settled or partially settled). A void on a settled invoice
        // would leave orphaned AR allocations and an unbalanced sub-ledger. Applies to POS
        // reversal too — a POS invoice later settled via AR receipt is not a till reversal.
        if (arBalanceService.hasAllocations(inv.getCompanyId(), inv.getUid())) {
            // FLOW-ORDER-TO-CASH-027: block void when AR receipts/allocations have been posted
            throw new com.erp.platform.common.api.ConflictException(
                    "This invoice cannot be voided because payments have already been received and "
                            + "allocated against it. Please raise a credit note to reverse it.");
        }
        // SAL-02 (owner ruling 2026-10-10): a FINALISED counter (DIRECT) or POS sale that was paid
        // at the counter may be voided IN FULL with a refund of those payments, by a holder of
        // SALES.INVOICE.VOID (the endpoint gate) and with a reason (@NotBlank on the request). It
        // used to be refused outright once any tender existed, and the till reversal only works
        // while the sale's own session is still open — so a paid counter sale could not be undone
        // at all. The refund follows the till reversal's pattern exactly: the payment rows stay
        // as the record of what was taken, and VOID takes the invoice — and with it its tenders —
        // out of every finalised-only cash-up and payment read; SALE.VOIDED reverses the GL sale
        // (its Cash leg included) and the stock issue. No partial refunds: that is a return.
        BigDecimal refunded = BigDecimal.ZERO;
        if (!posReversal) {
            // FLOW-ORDER-TO-CASH-027 (direct-payment path): effective amount = amount − change.
            BigDecimal settled = payments.findByInvoiceId(inv.getId()).stream()
                    .map(p -> p.getChangeAmount() != null
                            ? p.getAmount().subtract(p.getChangeAmount())
                            : p.getAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (settled.compareTo(BigDecimal.ZERO) > 0) {
                if (inv.getOrigin() == DocumentOrigin.SALES_ORDER) {
                    // An order-billed invoice is not a counter sale; its payments are reversed by
                    // a credit note, as before.
                    throw new com.erp.platform.common.api.ConflictException(
                            "This invoice cannot be voided because direct payments have been "
                                    + "applied to it. Please raise a credit note to reverse it.");
                }
                if (inv.getOrigin() == DocumentOrigin.POS && posSessionStillOpen(inv)) {
                    // The till reversal owns this case: it puts the refund through the drawer that
                    // took the money and enforces the own-drawer / supervisor rules.
                    throw new com.erp.platform.common.api.ConflictException(
                            "This sale's till session is still open. Reverse it at the till instead.");
                }
                // A deposit used on the sale is held for its booking again, not handed back here.
                refunded = settled.subtract(payments.findByInvoiceId(inv.getId()).stream()
                        .filter(p -> p.getTenderType() == TenderType.DEPOSIT
                                || p.getTenderType() == TenderType.VOUCHER
                                || p.getTenderType() == TenderType.POINTS)
                        .map(SalesInvoicePayment::getAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
            }
        }
        offerUsage.release(inv);
        if (rewards != null) {
            rewards.onVoided(rewardSale(inv));
        }
        inv.setStatus(InvoiceStatus.VOID);
        inv.setVoidedAt(Instant.now());
        inv.setVoidedBy(actorId());
        inv.setVoidReason(req.reason());
        inv.setUpdatedAt(Instant.now());
        inv.setUpdatedBy(actorId());

        if (dispensing != null) {
            dispensing.voided(inv.getCompanyId(), inv.getUid());
        }

        // ADR-0076 (G-15): a late offline sale's cash reclass is reversed with the void.
        lateSaleVoidReversal.reverseIfLate(inv);

        // Emit SALE.VOIDED in the same TX (ADR-0009 D-3) — Stock reverses the issued movements
        // for this invoice from its own ledger (OQ-STOCK-10). No-op if the invoice never issued
        // stock (i.e. nothing was emitted at finalise time — Stock dedupes/anomaly-logs).
        List<SaleVoidedPayload.SerialUnits> serials = soldSerials.releaseVoided(
                inv, lines.findByInvoiceIdOrderByLineNo(inv.getId()));
        outbox.publish(
                DomainEventType.SALE_VOIDED,
                DomainEventType.AGG_SALES_INVOICE,
                inv.getId(),
                inv.getUid(),
                inv.getCompanyId(),
                inv.getBranchId(),
                new SaleVoidedPayload(inv.getUid(), inv.getCompanyId(), inv.getBranchId(),
                        inv.getInvoiceNumber(), serials));

        // SAL-07: an order-billed invoice gives its quantities back to the delivery it billed, so
        // the delivered goods can be invoiced again (previously the void stranded them).
        if (inv.getOrigin() == DocumentOrigin.SALES_ORDER && inv.getSourceDeliveryUid() != null) {
            Map<Long, BigDecimal> billedBase = new java.util.HashMap<>();
            for (SalesInvoiceLine l : lines.findByInvoiceIdOrderByLineNo(inv.getId())) {
                billedBase.merge(l.getProductId(), l.getQtyInBase(), BigDecimal::add);
            }
            deliveryService.releaseInvoicedQuantities(inv.getSourceDeliveryUid(), billedBase);
        }

        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("invoiceNumber", inv.getInvoiceNumber());
        detail.put("voidReason", req.reason());
        if (refunded.signum() > 0) {
            detail.put("refundedAmount", refunded.toPlainString());
            detail.put("refundCurrency", inv.getCurrency().value());
        }
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_VOID, "sales_invoices",
                        inv.getId(), inv.getUid())
                .detail(detail));
    }

    /** ADR-0087; a setter so hand-built services keep compiling. */
    private DispensingRules dispensing;

    @org.springframework.beans.factory.annotation.Autowired
    void setDispensing(DispensingRules dispensing) {
        this.dispensing = dispensing;
    }

    private static com.erp.modules.sales.domain.dto.DispensedSaleDto dispensed(
            SalesInvoice inv, List<SalesInvoiceLine> lineList, Instant soldAt) {
        return new com.erp.modules.sales.domain.dto.DispensedSaleDto(inv.getCompanyId(),
                inv.getBranchId(), inv.getId(), inv.getUid(), soldAt, lineList.stream()
                .map(l -> new com.erp.modules.sales.domain.dto.DispensedSaleDto.Line(l.getId(),
                        l.getProductId(), l.getProductName(), l.getQtyInBase()))
                .toList());
    }

    @Override
    public void cancelDraft(String uid, String reason) {
        SalesInvoice inv = requireInvoice(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new com.erp.platform.common.api.ConflictException(
                    "Only a draft invoice can be cancelled. Void a finalised invoice instead.");
        }
        if (inv.getOrigin() == DocumentOrigin.POS && posSessionStillOpen(inv)) {
            throw new com.erp.platform.common.api.ConflictException(
                    "This sale is still open on a till. Cancel it at the till instead.");
        }

        List<SalesInvoiceLine> draftLines = lines.findByInvoiceIdOrderByLineNo(inv.getId());
        // SAL-07: a draft raised from a delivery reserved those quantities on the delivery and its
        // order when it was created; give them back so the goods can be invoiced again.
        if (inv.getOrigin() == DocumentOrigin.SALES_ORDER && inv.getSourceDeliveryUid() != null) {
            Map<Long, BigDecimal> billedBase = new java.util.HashMap<>();
            for (SalesInvoiceLine l : draftLines) {
                billedBase.merge(l.getProductId(), l.getQtyInBase(), BigDecimal::add);
            }
            deliveryService.releaseInvoicedQuantities(inv.getSourceDeliveryUid(), billedBase);
        }

        // A draft has no number and posted nothing (GL, stock and AR all post at finalise), and the
        // status CHECK admits VOID only with an invoice number, so the draft is removed outright.
        // Its tenders were never posted either (removePayment deletes them the same way).
        BigDecimal gross = inv.getGrossTotalAmount();
        payments.deleteAll(payments.findByInvoiceId(inv.getId()));
        soldSerials.clearDraftLines(inv.getCompanyId(), draftLines);
        soldBatches.clearDraftLines(inv.getCompanyId(), draftLines);
        lines.deleteAll(draftLines);
        invoices.delete(inv);

        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("lineCount", draftLines.size());
        detail.put("grossTotal", gross != null ? gross.toPlainString() : "0");
        if (reason != null && !reason.isBlank()) {
            detail.put("reason", reason.strip());
        }
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_DRAFT_CANCEL, "sales_invoices",
                        inv.getId(), inv.getUid())
                .detail(detail));
    }

    /** Whether the POS session this sale was rung on is still OPEN (SAL-02). */
    private boolean posSessionStillOpen(SalesInvoice inv) {
        if (inv.getPosSessionId() == null) {
            return false;
        }
        return posSessions.findByCompanyIdAndStatus(inv.getCompanyId(),
                        com.erp.modules.sales.domain.enums.PosSessionStatus.OPEN).stream()
                .anyMatch(s -> inv.getPosSessionId().equals(s.getId()));
    }

    // -------------------------------------------------------------------------
    // Lines
    // -------------------------------------------------------------------------

    @Override
    public SalesInvoiceLineDto addLine(String invoiceUid, AddInvoiceLineRequest req) {
        return addLineInternal(invoiceUid, req, null);
    }

    @Override
    public SalesInvoiceLineDto addOfflineLine(String invoiceUid, AddInvoiceLineRequest req,
                                              boolean chargedPriceInclusive) {
        if (req.unitPriceOverride() == null) {
            throw new IllegalArgumentException("An offline sale line must carry the price it was sold at.");
        }
        if (req.lineDiscountAmount() != null || req.lineDiscountPercent() != null
                || req.discountAuthorisedByUid() != null) {
            throw new IllegalArgumentException("Discounts are not allowed on offline sales.");
        }
        SalesInvoice inv = requireInvoice(invoiceUid);
        if (!inv.isSoldOffline()) {
            throw new IllegalStateException("Only an offline sale can take a line at its till price.");
        }
        return addLineInternal(invoiceUid, req, chargedPriceInclusive);
    }

    /**
     * Shared body of {@link #addLine} and {@link #addOfflineLine}. {@code offlineInclusive} is null
     * for every online caller. For an offline sale (ADR-0068 D-3) it is the VAT stance of the price
     * the till charged: the line keeps that price and stance — the customer has already paid it — and
     * a difference from today's list price is marked as an override on the line and flagged for a
     * manager by the sync, instead of demanding SALES.INVOICE.OVERRIDE from a till that sold offline.
     */
    private SalesInvoiceLineDto addLineInternal(String invoiceUid, AddInvoiceLineRequest req,
                                                Boolean offlineInclusive) {
        boolean offline = offlineInclusive != null;
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "add a line to");

        DraftedLine drafted = draftLine(inv, req, offlineInclusive,
                (short) (lines.findMaxLineNo(inv.getId()) + 1));
        SalesInvoiceLine line = drafted.line();
        Product product = drafted.product();
        BigDecimal quantity = line.getQuantity();
        BigDecimal listPrice = line.getListPriceAmount();
        BigDecimal appliedPrice = line.getUnitPriceAmount();
        UnitListPriceDto resolvedPrice = drafted.resolvedPrice();
        boolean overridesListPrice = line.isPriceOverridden();
        boolean byAmount = req.saleAmount() != null;
        boolean serialTracked = SoldSerialService.isTracked(product);
        DiscountValidator.validateLineDiscount(req.lineDiscountAmount(), req.lineDiscountPercent());
        // K7: the discount ceiling. Runs BEFORE the line is saved, so a refused discount leaves the
        // draft exactly as it was — the cashier fixes the number, or fetches a manager, and retries.
        // Company comes from the LOADED invoice, never from the request.
        //
        // The returned id is the manager who approved an over-ceiling discount, or null when none
        // was needed (the OFF default, or a discount within the ceiling). It is stamped on the line
        // (V95) as well as recorded in the audit detail below, so "who allowed this?" is answerable
        // from the document itself.
        Long discountAuthoriserId = discountGuard.authoriseLineDiscount(
                new DiscountAuthorisationGuard.DiscountRequest(
                        inv.getCompanyId(), inv.getId(), inv.getUid(), product.getName(),
                        // The line's real value: identical to list unless a price was stated, in
                        // which case the ceiling must judge the discount against what is charged.
                        appliedPrice.multiply(quantity),
                        req.lineDiscountAmount(), req.lineDiscountPercent(),
                        req.discountAuthorisedByUid()));
        line.setLineDiscountAmount(req.lineDiscountAmount());
        line.setLineDiscountPercent(req.lineDiscountPercent());
        line.setDiscountAuthorisedBy(discountAuthoriserId);

        SalesInvoiceLine saved = lines.save(line);
        boolean serialsGiven = req.serialNumbers() != null && !req.serialNumbers().isEmpty();
        if (serialsGiven) {
            soldSerials.setOnDraftLine(inv, saved, product, req.serialNumbers());
        }
        if ((req.batches() != null && !req.batches().isEmpty())
                || req.expiredAuthorisedByUid() != null) {
            soldBatches.setOnDraftLine(inv, saved, req.batches(), req.expiredAuthorisedByUid());
        }

        // Recompute header totals
        recomputeTotals(inv);

        // The discount was absent from this row entirely — the single most audit-worthy thing a
        // cashier can do to a line was the one thing the trail did not record. detail is JSONB, so
        // adding it needs no schema. authorisedBy is populated only when a manager approved.
        Map<String, Object> lineDetail = new LinkedHashMap<>();
        lineDetail.put("productUid", req.productUid());
        lineDetail.put("quantity", quantity.toPlainString());
        if (byAmount) {
            lineDetail.put("saleAmount", req.saleAmount().toPlainString());
        }
        lineDetail.put("unitPrice", appliedPrice.toPlainString());
        lineDetail.put("listPrice", listPrice.toPlainString());
        lineDetail.put("priceOverridden", String.valueOf(overridesListPrice));
        // Which rule priced the line (LIST_PRICE / CUSTOMER_PRICE) — answers "why did this customer
        // pay this?" from the trail; audit detail is JSONB, so no schema.
        lineDetail.put("priceSource", String.valueOf(resolvedPrice.source()));
        lineDetail.put("lineDiscountAmount", plainOrEmpty(req.lineDiscountAmount()));
        lineDetail.put("lineDiscountPercent", plainOrEmpty(req.lineDiscountPercent()));
        lineDetail.put("discountAuthorisedBy",
                discountAuthoriserId != null ? String.valueOf(discountAuthoriserId) : "");
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_ADD, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(lineDetail));

        // A price stated here IS a price override — the same act the dedicated override endpoint
        // performs, just done while the line was being added. Recorded under the override action as
        // well, because that is the action every compliance query filters on: leaving it only inside
        // the ADD event's detail made overrides taken on the (now common) add-line path invisible to
        // anyone reviewing price changes. The ADD event above is kept as-is — "a line was added" is
        // a separate fact, and the totals/discount trail hangs off it.
        if (overridesListPrice) {
            Map<String, Object> overrideDetail = new LinkedHashMap<>();
            overrideDetail.put("lineUid", saved.getUid());
            overrideDetail.put("listPrice", listPrice.toPlainString());
            overrideDetail.put("appliedPrice", appliedPrice.toPlainString());
            // Tells the two routes apart without needing a second action code.
            overrideDetail.put("overriddenOn", offline ? "OFFLINE_SYNC" : "LINE_ADD");
            audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_OVERRIDE,
                            "sales_invoice_lines", inv.getId(), inv.getUid())
                    .detail(overrideDetail));
        }

        return serialTracked ? withSerials(saved) : SalesInvoiceLineDto.from(saved);
    }

    /** A line as priced from the catalogue, not yet checked for discount and not saved. */
    private record DraftedLine(SalesInvoiceLine line, Product product,
                               UnitListPriceDto resolvedPrice) {
    }

    /**
     * Everything that decides what a line costs, shared by adding it and by the till's quote so the
     * two can never differ.
     */
    private DraftedLine draftLine(SalesInvoice inv, AddInvoiceLineRequest req,
                                  Boolean offlineInclusive, short lineNo) {
        boolean offline = offlineInclusive != null;
        // Resolve product scoped to invoice company (F15)
        Product product = resolveProduct(inv.getCompanyId(), req.productUid());
        assertSellable(product);

        // Resolve unit scoped to invoice company (F15)
        UnitOfMeasure unit = resolveUnit(inv.getCompanyId(), req.unitUid());

        // Reject a non-positive quantity in plain language (a @Positive annotation would leak the
        // raw field name — the weighed-goods guards below all speak plainly, so this should too).
        if (req.quantity() == null || req.quantity().signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }

        // Weighed goods (ADR-0044 D-1b): require a WEIGHT unit and normalise to the scale division.
        // Runs before price resolution so a weighed product rung on a by-count unit gets the clear
        // "sold by weight" message rather than the generic "unit not valid for this product".
        // Sold by amount (#487): the scale division is skipped, so the total stays what was asked for;
        // the quantity itself is worked out below, once the price is known.
        boolean byAmount = req.saleAmount() != null;
        boolean serialTracked = SoldSerialService.isTracked(product);
        if (byAmount && serialTracked) {
            throw new IllegalArgumentException(product.getName() + " is tracked by IMEI / serial "
                    + "number, so it cannot be sold by amount. Enter a quantity.");
        }
        if (byAmount && (req.lineDiscountAmount() != null || req.lineDiscountPercent() != null)) {
            throw new IllegalArgumentException(
                    "A line sold by amount cannot also have a discount. Remove one of them.");
        }
        // Pieces, boxes and the like are never split by amount. The unit's own "fractional" flag is not
        // enough: the starter units are all created with it on, Pieces included.
        if (byAmount && (!unit.isFractional() || unit.getDimensionType() == DimensionType.COUNT)) {
            throw new IllegalArgumentException(product.getName() + " is sold in whole "
                    + unit.getName() + " only, so it cannot be sold by amount.");
        }
        BigDecimal quantity = applyWeighedGoodsRules(product, unit, req.quantity(), !byAmount);

        // Snapshot price from price list (BR-SALES-03) — carries the VAT-inclusive stance of the
        // originating list (ADR-0056), threaded onto the line below. When the catalogue cannot price
        // the line, a price stated on the request stands in for the list price (see
        // LinePriceResolver) — otherwise a company with no price list can invoice nothing at all.
        //
        // Priced for THIS invoice's customer (PRD-01 / LSF-02): their contract price, else their
        // default price list, else the company default list. A POS sale reaches here too, through
        // PosSaleServiceImpl, so the till's posted price follows the same rule.
        BigDecimal statedPrice = req.unitPriceOverride();
        UnitListPriceDto resolvedPrice = LinePriceResolver.resolve(
                priceResolutionService,
                LinePriceResolver.vatFree(
                        LinePriceResolver.query(inv.getCompanyId(), product.getId(), unit.getId(),
                                LinePriceResolver.pricingCustomer(customers, inv.getCompanyId(),
                                        inv.getCustomerId()),
                                inv.getCurrency() == null ? null : inv.getCurrency().value(),
                                quantity, calendar.today(inv.getCompanyId()), inv.getBranchId()),
                        inv.getVatReliefKind() != null),
                statedPrice);
        BigDecimal listPrice = resolvedPrice.amount();

        // A stated price that DIFFERS from the resolved list price is a genuine price override, and
        // overriding a listed price is permissioned (the dedicated override-price endpoint is gated
        // on SALES.INVOICE.OVERRIDE). Letting add-line accept any price ungated would have made that
        // gate decorative. When the catalogue had no price, the resolver returned the stated price
        // itself, so this is false and no permission is demanded — there was nothing to override.
        boolean overridesListPrice = statedPrice != null && (statedPrice.compareTo(listPrice) != 0
                || (offline && offlineInclusive != resolvedPrice.vatInclusive()));
        if (overridesListPrice && !offline && !permissionResolver.hasPermission(
                RequestContext.get(), "SALES.INVOICE.OVERRIDE", System.currentTimeMillis())) {
            throw new IllegalArgumentException(
                    "This product already has a catalogue price. Add the line at that price, then "
                    + "ask a supervisor to approve a price change.");
        }
        BigDecimal appliedPrice = statedPrice != null ? statedPrice : listPrice;

        // Snapshot the line's VAT (ADR-0008 D-5b, ADR-0082)
        LineVatPolicy.LineVat vat = lineVat.of(
                inv.getCompanyId(), product.getVatStatus(), inv.getVatReliefKind());
        BigDecimal vatRate = vat.rate();

        if (byAmount) {
            quantity = SaleByAmount.quantityFor(product.getName(), req.saleAmount(), appliedPrice,
                    offline ? offlineInclusive : resolvedPrice.vatInclusive(), vatRate);
            // The maximum sale weight still applies to the quantity actually sold.
            quantity = applyWeighedGoodsRules(product, unit, quantity, false);
        }

        // Compute qty_in_base: qty × factor_to_base if bulk pack unit, else qty (base unit)
        BigDecimal qtyInBase = computeQtyInBase(product, unit, quantity);

        SalesInvoiceLine line = new SalesInvoiceLine(
                inv, lineNo,
                product.getId(), product.getCode(), product.getName(),
                unit.getId(), unit.getName(),
                quantity, qtyInBase,
                listPrice, appliedPrice,   // applied = list unless a permitted override was stated
                vat.status(), vatRate,
                actorId());
        line.setPriceInclusive(offline ? offlineInclusive : resolvedPrice.vatInclusive());
        // Which rule priced the line (ADR-0029 D-6): the column existed since V42 but was never
        // written, so "was this charged the branch price?" could only be read from the audit trail.
        // Diagnostic only — nothing reads it to compute an amount. Null when the resolver had none.
        line.setPriceSource(resolvedPrice.source());
        // Stamp the override marks exactly as the dedicated override-price endpoint does, so a price
        // changed at add-line time is as visible on the document as one changed afterwards.
        if (overridesListPrice) {
            line.setPriceOverridden(true);
            line.setOverriddenBy(actorId());
        }
        // Record what the caller entered so weighed-goods scale-step rounding is visible (D-1b).
        // ADR-0086: with offers on, a line sold by amount is marked by having no requested
        // quantity, so an offer can give more goods for the same money.
        line.setRequestedQuantity(byAmount && offerApplier.switchedOn(inv.getCompanyId())
                ? null : req.quantity());
        return new DraftedLine(line, product, resolvedPrice);
    }

    @Override
    public SalesInvoiceLineDto addBillExtraLine(String invoiceUid, BillExtra extra) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "add a line to");
        if (inv.getOrigin() != com.erp.modules.sales.domain.enums.DocumentOrigin.POS) {
            throw new IllegalStateException("Only a till sale can carry this charge.");
        }
        // Whether the item is still on sale is not asked: the settings chose it, and switching it
        // off must not make an open table unpayable.
        Product product = products.findByCompanyIdAndId(inv.getCompanyId(), extra.productId())
                .orElseThrow(() -> new NotFoundException(
                        "The item this charge is sold as was not found."));
        UnitOfMeasure unit = product.getBaseUnit();
        LineVatPolicy.LineVat vat = lineVat.of(
                inv.getCompanyId(), product.getVatStatus(), inv.getVatReliefKind());
        SalesInvoiceLine line = new SalesInvoiceLine(
                inv, (short) (lines.findMaxLineNo(inv.getId()) + 1),
                product.getId(), product.getCode(), product.getName(),
                unit.getId(), unit.getName(),
                BigDecimal.ONE, BigDecimal.ONE,
                extra.grossAmount(), extra.grossAmount(),
                vat.status(), vat.rate(),
                actorId());
        line.setPriceInclusive(true);
        line.setPriceSource(extra.kind());
        SalesInvoiceLine saved = lines.save(line);
        recomputeTotals(inv);
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_ADD, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "productUid", product.getUid(),
                        "quantity", "1",
                        "unitPrice", extra.grossAmount().toPlainString(),
                        "priceSource", extra.kind().name())));
        return SalesInvoiceLineDto.from(saved);
    }

    /** BigDecimal → plain string for an audit detail, or "" when absent (JSONB, but keep it flat). */
    private static String plainOrEmpty(BigDecimal value) {
        return value != null ? value.toPlainString() : "";
    }

    @Override
    public SalesInvoiceDto markExport(String uid, MarkInvoiceExportRequest req) {
        SalesInvoice inv = requireInvoice(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "mark as an export");
        if (inv.getOrigin() == DocumentOrigin.POS) {
            throw new IllegalStateException("A till sale cannot be marked as an export. "
                    + "Raise an invoice in the back office instead.");
        }
        if (inv.getVatReliefKind() == VatReliefKind.EXEMPT_CUSTOMER) {
            throw new IllegalStateException("This customer is already exempt from VAT, "
                    + "so the invoice cannot also be an export.");
        }
        if (!vatFacts.registered(inv.getCompanyId())) {
            throw new IllegalStateException("This company is not registered for VAT, "
                    + "so its invoices already carry none.");
        }
        List<SalesInvoiceLine> lineList = lines.findByInvoiceIdOrderByLineNo(inv.getId());
        BigDecimal grossBefore = inv.getGrossTotalAmount();
        BigDecimal rawBefore = rawTotal(lineList);
        inv.relieveOfVat(VatReliefKind.EXPORT, req.exportReference());
        for (SalesInvoiceLine line : lineList) {
            line.relieveVat(LineVatPolicy.reliefStatus(VatReliefKind.EXPORT));
            line.setUpdatedAt(Instant.now());
            line.setUpdatedBy(actorId());
        }
        // A fixed discount on the whole invoice was agreed against prices with VAT in them; it keeps
        // the same share of the new prices.
        BigDecimal rawAfter = rawTotal(lineList);
        if (inv.getDocDiscountAmount() != null && rawBefore.signum() > 0) {
            inv.setDocDiscountAmount(inv.getDocDiscountAmount().multiply(rawAfter)
                    .divide(rawBefore, 4, java.math.RoundingMode.HALF_UP));
        }
        recomputeTotals(inv);
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_UPDATE, "sales_invoices",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "vatRelief", VatReliefKind.EXPORT.name(),
                        "exportReference", inv.getVatReliefRef(),
                        "grossBefore", grossBefore.toPlainString(),
                        "grossAfter", inv.getGrossTotalAmount().toPlainString())));
        return toDto(inv);
    }

    /** Sum of price x quantity less line discounts, before any discount on the whole invoice. */
    private static BigDecimal rawTotal(List<SalesInvoiceLine> lineList) {
        BigDecimal sum = BigDecimal.ZERO;
        for (SalesInvoiceLine l : lineList) {
            BigDecimal value = l.getUnitPriceAmount().multiply(l.getQuantity());
            if (l.getLineDiscountAmount() != null) {
                value = value.subtract(l.getLineDiscountAmount());
            } else if (l.getLineDiscountPercent() != null) {
                value = value.subtract(value.multiply(l.getLineDiscountPercent()).movePointLeft(2));
            }
            sum = sum.add(value.max(BigDecimal.ZERO));
        }
        return sum;
    }

    @Override
    public SalesInvoiceLineDto updateLine(String invoiceUid, String lineUid,
                                          UpdateInvoiceLineRequest req) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "update a line on");

        // Resolve line scoped to parent invoice (F16)
        SalesInvoiceLine line = requireLine(lineUid, inv.getId());

        if (req.quantity() == null || req.quantity().signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }
        // A delivery-billed draft reserved exactly its quantities on the delivery when it was
        // raised (SAL-07); changing one here would leave the delivery's invoiced count wrong.
        if (inv.getOrigin() == DocumentOrigin.SALES_ORDER
                && req.quantity().compareTo(line.getQuantity()) != 0) {
            throw new IllegalArgumentException(
                    "Quantities on an invoice raised from a delivery follow the delivery. "
                            + "Change the delivery instead.");
        }

        // Recompute qty_in_base for new quantity
        UnitOfMeasure unit = resolveUnit(inv.getCompanyId(),
                units.findById(line.getUnitId())
                        .map(u -> u.getUid())
                        .orElseThrow(() -> new NotFoundException("Unit not found.")));
        Product product = resolveProduct(inv.getCompanyId(),
                products.findById(line.getProductId())
                        .map(p -> p.getUid())
                        .orElseThrow(() -> new NotFoundException("Product not found.")));
        // Weighed goods (ADR-0044 D-1b): require a WEIGHT unit and normalise to the scale division.
        BigDecimal quantity = applyWeighedGoodsRules(product, unit, req.quantity(), true);
        BigDecimal qtyInBase = computeQtyInBase(product, unit, quantity);

        DiscountValidator.validateLineDiscount(req.lineDiscountAmount(), req.lineDiscountPercent());
        // K7: gate the update too. Adding a 5% line and then editing it to 60% must hit the same
        // ceiling as adding it at 60% — otherwise "update" is simply the way round the policy.
        Long discountAuthoriserId = discountGuard.authoriseLineDiscount(
                new DiscountAuthorisationGuard.DiscountRequest(
                        inv.getCompanyId(), inv.getId(), inv.getUid(), line.getProductName(),
                        line.getUnitPriceAmount().multiply(quantity),
                        req.lineDiscountAmount(), req.lineDiscountPercent(),
                        req.discountAuthorisedByUid()));
        line.setQuantity(quantity);
        line.setQtyInBase(qtyInBase);
        line.setRequestedQuantity(req.quantity());
        // The discount entered here replaces whatever an offer had put on the line.
        line.setPromotionId(null);
        line.setPromotionName(null);
        line.setPromotionDiscountAmount(null);
        line.setLineDiscountAmount(req.lineDiscountAmount());
        line.setLineDiscountPercent(req.lineDiscountPercent());
        // Re-stamped, not merged: the approval describes THIS discount. Editing an approved 60%
        // back down to 5% must clear the approver — nobody authorised 5%, and leaving a manager's
        // name on it would credit them for a decision they never made.
        line.setDiscountAuthorisedBy(discountAuthoriserId);
        line.setUpdatedAt(Instant.now());
        line.setUpdatedBy(actorId());
        boolean serialTracked = SoldSerialService.isTracked(product);
        if (serialTracked) {
            soldSerials.onDraftQuantityChanged(line);
            soldBatches.clearDraftLines(inv.getCompanyId(), List.of(line));
        }

        recomputeTotals(inv);

        Map<String, Object> updateDetail = new LinkedHashMap<>();
        updateDetail.put("lineUid", lineUid);
        updateDetail.put("quantity", req.quantity().toPlainString());
        updateDetail.put("lineDiscountAmount", plainOrEmpty(req.lineDiscountAmount()));
        updateDetail.put("lineDiscountPercent", plainOrEmpty(req.lineDiscountPercent()));
        updateDetail.put("discountAuthorisedBy",
                discountAuthoriserId != null ? String.valueOf(discountAuthoriserId) : "");
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_UPDATE, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(updateDetail));

        return serialTracked ? withSerials(line) : SalesInvoiceLineDto.from(line);
    }

    @Override
    public SalesInvoiceLineDto setLineSerials(String invoiceUid, String lineUid,
                                              List<String> serialNumbers) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "change the IMEI / serial numbers on");
        SalesInvoiceLine line = requireLine(lineUid, inv.getId());
        Product product = products.findByCompanyIdAndId(inv.getCompanyId(), line.getProductId())
                .orElseThrow(() -> new NotFoundException("Product not found."));
        soldSerials.setOnDraftLine(inv, line, product, serialNumbers);
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_UPDATE, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(Map.of("lineUid", lineUid,
                        "serialNumbers", serialNumbers == null ? "" : String.join(", ", serialNumbers))));
        return withSerials(line);
    }

    @Override
    public SalesInvoiceLineDto setLineBatches(String invoiceUid, String lineUid,
                                              SetLineBatchesRequest req) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "change the batches on");
        SalesInvoiceLine line = requireLine(lineUid, inv.getId());
        soldBatches.setOnDraftLine(inv, line, req.batches(), req.expiredAuthorisedByUid());
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_UPDATE, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(Map.of("lineUid", lineUid, "batches", req.batches() == null ? "automatic"
                        : String.valueOf(req.batches()))));
        return withSerials(line);
    }

    private List<SalesInvoiceLineDto> describe(Long companyId, List<SalesInvoiceLineDto> dtos) {
        return soldBatches.describe(companyId, soldSerials.describe(companyId, dtos));
    }

    private SalesInvoiceLineDto withSerials(SalesInvoiceLine line) {
        return describe(line.getCompanyId(), List.of(SalesInvoiceLineDto.from(line))).get(0);
    }

    @Override
    public void removeLine(String invoiceUid, String lineUid) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "remove a line from");

        SalesInvoiceLine line = requireLine(lineUid, inv.getId());
        soldSerials.clearDraftLines(inv.getCompanyId(), List.of(line));
        soldBatches.clearDraftLines(inv.getCompanyId(), List.of(line));
        lines.delete(line);

        recomputeTotals(inv);

        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_REMOVE, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(Map.of("lineUid", lineUid)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesInvoiceLineDto> listLines(String invoiceUid) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        return describe(inv.getCompanyId(),
                lines.findByInvoiceIdOrderByLineNo(inv.getId()).stream()
                        .map(SalesInvoiceLineDto::from)
                        .toList());
    }

    @Override
    public SalesInvoiceLineDto overrideLinePrice(String invoiceUid, String lineUid,
                                                  OverrideLinePriceRequest req) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "override a price on");

        SalesInvoiceLine line = requireLine(lineUid, inv.getId());
        BigDecimal before = line.getListPriceAmount();
        BigDecimal after  = req.unitPriceAmount();
        // A price override may move up or down, but a zero/negative price is never valid — it would
        // give the goods away (or, negative, silently floor the line total to zero). Reject it plainly.
        if (after == null || after.signum() <= 0) {
            throw new IllegalArgumentException("The override price must be greater than zero.");
        }

        line.setUnitPriceAmount(after);
        line.setPriceOverridden(true);
        line.setOverriddenBy(actorId());
        line.setUpdatedAt(Instant.now());
        line.setUpdatedBy(actorId());

        recomputeTotals(inv);

        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_LINE_OVERRIDE, "sales_invoice_lines",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "lineUid", lineUid,
                        "listPrice", before.toPlainString(),
                        "appliedPrice", after.toPlainString())));

        return SalesInvoiceLineDto.from(line);
    }

    // -------------------------------------------------------------------------
    // Payments
    // -------------------------------------------------------------------------

    @Override
    public SalesInvoicePaymentDto addPayment(String invoiceUid, AddPaymentRequest req) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "add a payment to");
        // ADR-0086: a voucher or points payment moves a balance, so only the till sale writes one.
        if (req.tenderType() == TenderType.VOUCHER || req.tenderType() == TenderType.POINTS) {
            throw new IllegalArgumentException(
                    "Vouchers and points can only be used when ringing a sale at the till.");
        }
        // ADR-0085 C-2: only the server puts a booking's deposit on a sale, never a request.
        if (req.tenderType() == TenderType.DEPOSIT) {
            throw new IllegalArgumentException("A deposit can only be used on the bill of its own"
                    + " booking. Choose another way to pay.");
        }

        // Currency must match header (BR-CUR-07)
        if (!inv.getCurrency().value().equals(req.currency())) {
            throw new IllegalArgumentException(
                    "Payment currency " + req.currency()
                            + " does not match invoice currency " + inv.getCurrency().value());
        }

        Long actor = actorId();
        SalesInvoicePayment payment = new SalesInvoicePayment(
                inv, req.tenderType(), req.amount(), req.reference(), actor, actor);
        // ADR-0041 D3 — populate structured instrument links / refs (POS / immediate-payment path).
        // Stamp only the field relevant to the tender type so a CASH tender never carries a card ref.
        applyTenderInstruments(payment, req);
        SalesInvoicePayment saved = payments.save(payment);

        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_PAYMENT_ADD, "sales_invoice_payments",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "tenderType", req.tenderType().name(),
                        "amount", req.amount().toPlainString())));

        return SalesInvoicePaymentDto.from(saved);
    }

    @Override
    public SalesInvoicePaymentDto addRewardPayment(String invoiceUid, TenderType tenderType,
                                                   BigDecimal amount, String reference) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "add a payment to");
        SalesInvoicePayment saved = payments.save(new SalesInvoicePayment(
                inv, tenderType, amount, reference, actorId(), actorId()));
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_PAYMENT_ADD, "sales_invoice_payments",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "tenderType", tenderType.name(),
                        "amount", amount.toPlainString())));
        return SalesInvoicePaymentDto.from(saved);
    }

    /** ADR-0086; a setter so hand-built services keep compiling. */
    private RewardsLedger rewards;

    @org.springframework.beans.factory.annotation.Autowired
    void setRewards(RewardsLedger rewards) {
        this.rewards = rewards;
    }

    private static RewardsLedger.Sale rewardSale(SalesInvoice inv) {
        return new RewardsLedger.Sale(inv.getCompanyId(), inv.getBranchId(), inv.getId(),
                inv.getCustomerId(), inv.getCurrency().value());
    }

    /**
     * Money actually paid for goods: what points are earned on. Points, vouchers, credit and the
     * service charge or delivery fee earn nothing.
     */
    private static BigDecimal moneyPaid(SalesInvoice inv, List<SalesInvoiceLine> lineList,
                                        List<SalesInvoicePayment> paymentList) {
        BigDecimal paid = paymentList.stream()
                .filter(p -> p.getTenderType() != TenderType.VOUCHER
                        && p.getTenderType() != TenderType.POINTS
                        && p.getTenderType() != TenderType.COMPLIMENTARY)
                .map(p -> p.getChangeAmount() != null
                        ? p.getAmount().subtract(p.getChangeAmount()) : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal goods = inv.getGrossTotalAmount().subtract(lineList.stream()
                .filter(l -> l.getPriceSource() != null && l.getPriceSource().isBillExtra())
                .map(SalesInvoiceLine::getGrossAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        return paid.min(goods).max(BigDecimal.ZERO);
    }

    @Override
    public SalesInvoicePaymentDto addDepositPayment(String invoiceUid, BigDecimal amount) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "add a payment to");
        SalesInvoicePayment saved = payments.save(new SalesInvoicePayment(
                inv, TenderType.DEPOSIT, amount, null, actorId(), actorId()));
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_PAYMENT_ADD, "sales_invoice_payments",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "tenderType", TenderType.DEPOSIT.name(),
                        "amount", amount.toPlainString())));
        return SalesInvoicePaymentDto.from(saved);
    }

    @Override
    public void removePayment(String invoiceUid, String paymentUid) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "remove a payment from");

        SalesInvoicePayment payment = payments.findByUidAndInvoiceId(paymentUid, inv.getId())
                .orElseThrow(() -> new NotFoundException("Payment not found."));
        payments.delete(payment);

        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_PAYMENT_REMOVE, "sales_invoice_payments",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "tenderType", payment.getTenderType().name(),
                        "amount", payment.getAmount().toPlainString())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesInvoicePaymentDto> listPayments(String invoiceUid) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        return payments.findByInvoiceId(inv.getId()).stream()
                .map(SalesInvoicePaymentDto::from)
                .toList();
    }

    /**
     * ADR-0041 D3 — copy the structured instrument links / refs from the request onto the payment,
     * gated by tender type so each tender carries only its own instrument:
     * <ul>
     *   <li>CASH / MOBILE_MONEY / CHEQUE / CARD → cash_bank_account_id (the account the tender landed in)</li>
     *   <li>CHEQUE → cheque_id</li>
     *   <li>MOBILE_MONEY → mobile_money_ref</li>
     *   <li>CARD → card_ref</li>
     * </ul>
     * All fields are optional — when omitted the payment row keeps the legacy free-text reference only.
     */
    private void applyTenderInstruments(SalesInvoicePayment payment, AddPaymentRequest req) {
        if (req.cashBankAccountId() != null) {
            payment.setCashBankAccountId(req.cashBankAccountId());
        }
        switch (req.tenderType()) {
            case CHEQUE -> {
                if (req.chequeId() != null) {
                    payment.setChequeId(req.chequeId());
                }
            }
            case MOBILE_MONEY -> {
                if (req.mobileMoneyRef() != null && !req.mobileMoneyRef().isBlank()) {
                    payment.setMobileMoneyRef(req.mobileMoneyRef());
                }
            }
            case CARD -> {
                if (req.cardRef() != null && !req.cardRef().isBlank()) {
                    payment.setCardRef(req.cardRef());
                }
            }
            default -> {
                // CASH — no structured instrument beyond the optional cash_bank_account_id above.
            }
        }
    }

    // -------------------------------------------------------------------------
    // Tax rates
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public TaxRateDto getTaxRateByUid(String uid) {
        TaxRate rate = requireTaxRate(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), rate.getCompanyId());
        return TaxRateDto.from(rate);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaxRateDto> listTaxRates(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        boolean registered = vatFacts.registered(companyId);
        return taxRates.findAll().stream()
                .filter(r -> r.getCompanyId().equals(companyId))
                .map(TaxRateDto::from)
                // ADR-0082: tills work out VAT from this list, so a company that is not registered
                // for VAT is told zero. The stored rates are kept for the day it registers.
                .map(r -> registered ? r : r.withRate(BigDecimal.ZERO))
                .toList();
    }

    @Override
    public TaxRateDto createTaxRate(CreateTaxRateRequest req) {
        scopeGuard.assertCanActIn(RequestContext.get(), req.companyId());
        if (taxRates.existsByCompanyIdAndVatStatus(req.companyId(), req.vatStatus())) {
            throw new IllegalStateException(
                    "A tax rate for this VAT classification already exists. Update the existing rate instead.");
        }
        TaxRate rate = new TaxRate(req.companyId(), req.vatStatus(), req.rate(), actorId());
        taxRates.save(rate);
        audit.record(AuditEvent.of(AuditActions.TAXRATE_CREATE, "tax_rates", rate.getId(), rate.getUid())
                .detail(Map.of(
                        "vatStatus", rate.getVatStatus().name(),
                        "rate", req.rate().toPlainString())));
        return TaxRateDto.from(rate);
    }

    @Override
    public TaxRateDto updateTaxRate(String uid, UpdateTaxRateRequest req) {
        TaxRate rate = requireTaxRate(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), rate.getCompanyId());
        BigDecimal before = rate.getRate();
        rate.setRate(req.rate());
        rate.setUpdatedAt(Instant.now());
        rate.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.TAXRATE_UPDATE, "tax_rates",
                        rate.getId(), rate.getUid())
                .detail(Map.of(
                        "vatStatus", rate.getVatStatus().name(),
                        "before", before.toPlainString(),
                        "after", req.rate().toPlainString())));

        return TaxRateDto.from(rate);
    }

    // -------------------------------------------------------------------------
    // GL posting read (ADR-0013 D-12)
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<InvoicePostingTotalsDto> findPostingTotalsByUidAndCompany(
            String invoiceUid, Long companyId) {
        return invoices.findByUidAndCompanyId(invoiceUid, companyId)
                .map(inv -> {
                    // ADR-0014 D-10: derive isCashSale from customer kind, not hard-coded true.
                    // CASH_WALK_IN → cash (DR Cash); CREDIT_ACCOUNT → credit (DR AR control).
                    // Fully-paid credit customers also flag as cash (edge case: no receivable).
                    Customer cust = customers.findById(inv.getCustomerId()).orElse(null);
                    boolean isCreditCustomer = cust != null
                            && cust.getCustomerKind() == com.erp.modules.parties.domain.enums.CustomerKind.CREDIT_ACCOUNT;

                    // Compute outstanding: gross − Σ(payments − change)
                    List<SalesInvoicePayment> paymentList = payments.findByInvoiceId(inv.getId());
                    BigDecimal totalTendered = paymentList.stream()
                            .map(p -> {
                                BigDecimal net = p.getAmount();
                                if (p.getChangeAmount() != null) net = net.subtract(p.getChangeAmount());
                                return net;
                            })
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    BigDecimal outstanding = inv.getGrossTotalAmount().subtract(totalTendered)
                            .max(BigDecimal.ZERO);
                    boolean fullyPaid = outstanding.compareTo(BigDecimal.ZERO) == 0;

                    // A credit customer with an outstanding balance is a credit sale (DR AR).
                    // Otherwise (cash customer, or credit customer fully paid) → cash path.
                    boolean isCashSale = !isCreditCustomer || fullyPaid;

                    return new InvoicePostingTotalsDto(
                            inv.getUid(),
                            inv.getStatus().name(),
                            inv.getCurrency().value(),
                            inv.getCustomerId(),
                            isCashSale,
                            inv.getNetTotalAmount(),
                            inv.getVatTotalAmount(),
                            inv.getGrossTotalAmount(),
                            inv.getFinalisedAt(),
                            outstanding,              // ADR-0014 D-10: the AR open-item amount
                            inv.getCostCentreValueId(), // ADR-0025 D-6: dimension defaults
                            inv.getDepartmentValueId(),
                            inv.getProjectId(),        // ADR-0033 D-4c: project tag → revenue leg
                            inv.getProjectTaskId(),
                            // ADR-0036 D-4 FX triple — stamped at finalise (fix: was missing)
                            inv.getFxRate(),
                            inv.getBaseGrossTotalAmount(),
                            inv.getRateAt(),
                            // ADR-0041 D1 — the term stamped at finalise (override or customer default)
                            inv.getPaymentTermsId(),
                            // ADR-0085 A-4: the service charge has its own income account
                            lines.sumNetByPriceSource(inv.getCompanyId(), inv.getId(),
                                    PriceSource.SERVICE_CHARGE),
                            inv.getInvoiceNumber()
                    );
                });
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.erp.modules.sales.domain.dto.InvoicePostingTenderDto>
            findPostingTendersByUidAndCompany(String invoiceUid, Long companyId) {
        return invoices.findByUidAndCompanyId(invoiceUid, companyId)
                .map(inv -> payments.findByInvoiceId(inv.getId()).stream()
                        .map(p -> new com.erp.modules.sales.domain.dto.InvoicePostingTenderDto(
                                p.getTenderType().name(),
                                p.getCashBankAccountId(),
                                p.getChangeAmount() != null
                                        ? p.getAmount().subtract(p.getChangeAmount())
                                        : p.getAmount()))
                        .toList())
                .orElse(List.of());
    }

    // -------------------------------------------------------------------------
    // VAT computation read (ADR-0017 D-6) — additive, no Sales schema change
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public com.erp.modules.sales.domain.dto.VatOutputSummaryDto findVatSummaryForPeriod(
            Long companyId, java.time.LocalDate start, java.time.LocalDate end) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        // Direct JPQL projection — finalised invoices whose finalised_at falls on [start, end] in
        // the COMPANY's zone (owner ruling 2026-10-10): a 00:30 EAT sale on 1 November is
        // 21:30 UTC on 31 October and belongs to November's return.
        // Sum vat_total_amount and parse tax_summary JSONB band breakdown per invoice.
        //
        // BASE CURRENCY (live defect: USD VAT was added to a TZS return as if it were TZS). Every
        // amount on the invoice is in the DOCUMENT currency; the return is in the company's base
        // currency. Each document is converted at the rate stamped on it at finalise
        // (sales_invoices.fx_rate, ADR-0036 D-4 — the same effective rate the GL sale posting
        // re-applies on the same posting date), rounded HALF_UP to the base currency's minor units
        // PER DOCUMENT, exactly as GLPostingSafeInvoker converts the invoice's VAT header total for
        // the CR VAT Payable leg. So totalOutputVat equals the VAT Payable credits the sales
        // postings made. A base-currency invoice (fx_rate = 1) passes through untouched, so a
        // single-currency company's figures are unchanged.
        List<SalesInvoice> finalisedInPeriod = invoices.findFinalisedInPeriod(
                companyId,
                calendar.startOfDay(companyId, start),
                calendar.endOfDayExclusive(companyId, end));

        // findScopedById: companyId was scope-asserted above (assertCanActIn) — self-scope lookup.
        final int baseScale = minorUnits.of(companies.findScopedById(companyId)
                .map(c -> c.getBaseCurrency())
                .orElse(null));

        java.util.Map<String, BigDecimal> bandTaxableBase = new java.util.LinkedHashMap<>();
        java.util.Map<String, BigDecimal> bandOutputVat   = new java.util.LinkedHashMap<>();
        BigDecimal totalOutput = BigDecimal.ZERO;

        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

        for (SalesInvoice inv : finalisedInPeriod) {
            final BigDecimal rate = inv.getFxRate() != null ? inv.getFxRate() : BigDecimal.ONE;
            totalOutput = totalOutput.add(toBaseAtRate(inv.getVatTotalAmount(), rate, baseScale));

            if (inv.getTaxSummary() != null && !inv.getTaxSummary().isBlank()) {
                try {
                    // tax_summary is a JSON ARRAY produced by InvoiceTotalsCalculator.buildTaxSummary:
                    // [{"status":"STANDARD","rate":"0.1800","net":"...","vat":"..."}, ...].
                    // (Historic bug: this loop parsed it as an object keyed by band with taxableBase/
                    // vatAmount keys, so the band breakdown was always empty — Amina #4.)
                    com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(inv.getTaxSummary());
                    for (com.fasterxml.jackson.databind.JsonNode node : root) {
                        String band = node.path("status").asText(null);
                        if (band == null) {
                            continue;
                        }
                        BigDecimal base = toBaseAtRate(
                                new BigDecimal(node.path("net").asText("0")), rate, baseScale);
                        BigDecimal vat  = toBaseAtRate(
                                new BigDecimal(node.path("vat").asText("0")), rate, baseScale);
                        bandTaxableBase.merge(band, base, BigDecimal::add);
                        bandOutputVat.merge(band, vat, BigDecimal::add);
                    }
                } catch (Exception ignored) {
                    // malformed tax_summary — treat as zero-band, vat_total_amount already counted
                }
            }
        }

        java.util.Map<String, com.erp.modules.sales.domain.dto.VatOutputSummaryDto.BandTotalsDto> byBand
                = new java.util.LinkedHashMap<>();
        bandOutputVat.forEach((band, vat) -> byBand.put(band,
                new com.erp.modules.sales.domain.dto.VatOutputSummaryDto.BandTotalsDto(
                        bandTaxableBase.getOrDefault(band, BigDecimal.ZERO), vat)));

        return new com.erp.modules.sales.domain.dto.VatOutputSummaryDto(byBand, totalOutput);
    }

    @Override
    @Transactional(readOnly = true)
    public com.erp.modules.sales.domain.dto.VatOutputSummaryDto findVatVoidSummaryForPeriod(
            Long companyId, java.time.LocalDate start, java.time.LocalDate end) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        // Window: the SAME derivation as findVatSummaryForPeriod (keep the two in step).
        List<SalesInvoice> voidedInPeriod = invoices.findVoidedInPeriod(
                companyId,
                calendar.startOfDay(companyId, start),
                calendar.endOfDayExclusive(companyId, end));

        final int baseScale = minorUnits.of(companies.findScopedById(companyId)
                .map(c -> c.getBaseCurrency())
                .orElse(null));
        var voided = summariseOutputVat(voidedInPeriod, baseScale);

        // ADR-0072: POS item returns are partial voids — a negative in the month the refund was
        // paid, by band (their SALES_REVERSAL journal debits VAT Payable that day). The original
        // invoice stays FINALISED and is counted in findVatSummaryForPeriod, so without this the
        // return would overstate output VAT by exactly the VAT refunded.
        var returned = posReturns.vatRowsByCompanyIdBetween(companyId,
                calendar.startOfDay(companyId, start), calendar.endOfDayExclusive(companyId, end));
        if (returned.isEmpty()) {
            return voided;
        }
        java.util.Map<String, BigDecimal> bandBase = new java.util.LinkedHashMap<>();
        java.util.Map<String, BigDecimal> bandVat  = new java.util.LinkedHashMap<>();
        voided.byBand().forEach((band, b) -> {
            bandBase.put(band, b.taxableBase());
            bandVat.put(band, b.outputVat());
        });
        BigDecimal total = voided.totalOutputVat();
        for (var row : returned) {
            BigDecimal rate = row.fxRate() != null ? row.fxRate() : BigDecimal.ONE;
            BigDecimal vat = toBaseAtRate(row.vat(), rate, baseScale);
            bandBase.merge(row.vatStatus().name(), toBaseAtRate(row.net(), rate, baseScale),
                    BigDecimal::add);
            bandVat.merge(row.vatStatus().name(), vat, BigDecimal::add);
            total = total.add(vat);
        }
        java.util.Map<String, com.erp.modules.sales.domain.dto.VatOutputSummaryDto.BandTotalsDto> byBand
                = new java.util.LinkedHashMap<>();
        bandVat.forEach((band, vat) -> byBand.put(band,
                new com.erp.modules.sales.domain.dto.VatOutputSummaryDto.BandTotalsDto(
                        bandBase.getOrDefault(band, BigDecimal.ZERO), vat)));
        return new com.erp.modules.sales.domain.dto.VatOutputSummaryDto(byBand, total);
    }

    /**
     * Base-currency output VAT of the given invoices, by band — the arithmetic of
     * {@link #findVatSummaryForPeriod} (per-document conversion at the stamped rate, band split from
     * the tax_summary JSON array).
     */
    private static com.erp.modules.sales.domain.dto.VatOutputSummaryDto summariseOutputVat(
            List<SalesInvoice> docs, int baseScale) {
        java.util.Map<String, BigDecimal> bandBase = new java.util.LinkedHashMap<>();
        java.util.Map<String, BigDecimal> bandVat  = new java.util.LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (SalesInvoice inv : docs) {
            final BigDecimal rate = inv.getFxRate() != null ? inv.getFxRate() : BigDecimal.ONE;
            total = total.add(toBaseAtRate(inv.getVatTotalAmount(), rate, baseScale));
            if (inv.getTaxSummary() == null || inv.getTaxSummary().isBlank()) {
                continue;
            }
            try {
                for (com.fasterxml.jackson.databind.JsonNode node : mapper.readTree(inv.getTaxSummary())) {
                    String band = node.path("status").asText(null);
                    if (band == null) {
                        continue;
                    }
                    bandBase.merge(band, toBaseAtRate(
                            new BigDecimal(node.path("net").asText("0")), rate, baseScale), BigDecimal::add);
                    bandVat.merge(band, toBaseAtRate(
                            new BigDecimal(node.path("vat").asText("0")), rate, baseScale), BigDecimal::add);
                }
            } catch (Exception ignored) {
                // malformed tax_summary — zero-band; vat_total_amount already counted
            }
        }
        java.util.Map<String, com.erp.modules.sales.domain.dto.VatOutputSummaryDto.BandTotalsDto> byBand
                = new java.util.LinkedHashMap<>();
        bandVat.forEach((band, vat) -> byBand.put(band,
                new com.erp.modules.sales.domain.dto.VatOutputSummaryDto.BandTotalsDto(
                        bandBase.getOrDefault(band, BigDecimal.ZERO), vat)));
        return new com.erp.modules.sales.domain.dto.VatOutputSummaryDto(byBand, total);
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /**
     * A document-currency amount in base at the document's stamped rate, HALF_UP to the base
     * currency's minor units — the same arithmetic as {@code CurrencyConversionServiceImpl.convert}.
     * Rate 1 (a base-currency document) is the identity: the face amount, unrounded, unchanged.
     */
    static BigDecimal toBaseAtRate(BigDecimal face, BigDecimal rate, int baseScale) {
        if (face == null) {
            return BigDecimal.ZERO;
        }
        if (rate == null || rate.compareTo(BigDecimal.ONE) == 0) {
            return face;
        }
        return face.multiply(rate).setScale(baseScale, java.math.RoundingMode.HALF_UP);
    }

    private SalesInvoice requireInvoice(String uid) {
        return Lookups.orNotFound(invoices.findByUid(uid), "SalesInvoice", uid);
    }

    private SalesInvoiceLine requireLine(String lineUid, Long invoiceId) {
        return lines.findByUidAndInvoiceId(lineUid, invoiceId)
                .orElseThrow(() -> new NotFoundException("Invoice line not found."));
    }

    private TaxRate requireTaxRate(String uid) {
        return Lookups.orNotFound(taxRates.findByUid(uid), "TaxRate", uid);
    }

    private Long resolveCompanyId(String companyUid) {
        return companies.findByUid(companyUid)
                .map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    /** Cross-tenant safe customer lookup (F15 pattern). */
    private Customer resolveCustomer(Long companyId, String customerUid) {
        return customers.findByCompanyIdAndUid(companyId, customerUid)
                .orElseThrow(() -> new NotFoundException("Customer not found."));
    }

    /**
     * ADR-0041 D1 — resolves an OPTIONAL payment-terms override uid to its id, scoped to the
     * invoice's company. Returns null when {@code paymentTermsUid} is blank (caller then falls back
     * to the create-time / customer-default term). Throws when a non-blank uid does not resolve in
     * this company (mirrors SalesOrderServiceImpl.resolvePaymentTermsId — fail loud on a bad uid).
     */
    private Long resolvePaymentTermsOverrideId(Long companyId, String paymentTermsUid) {
        if (paymentTermsUid == null || paymentTermsUid.isBlank()) {
            return null;
        }
        return paymentTermsRepo.findByUid(paymentTermsUid)
                .filter(pt -> companyId.equals(pt.getCompanyId()))
                .map(pt -> pt.getId())
                .orElseThrow(() -> new NotFoundException("Payment terms not found."));
    }

    /**
     * Resolve agent id: explicit uid override, or auto-default to logged-in user's internal agent.
     * If neither is possible, throw (BR-SALES-06 — every invoice must have an agent).
     */
    private Long resolveAgentId(Long companyId, String agentUid, RequestContext.Principal ctx) {
        if (agentUid != null && !agentUid.isBlank()) {
            Agent agent = agents.findByCompanyIdAndUid(companyId, agentUid)
                    .orElseThrow(() -> new NotFoundException("Agent not found."));
            assertAgentActive(agent);
            return agent.getId();
        }
        // Auto-default: logged-in user's internal agent (FR-SALES-15), created on first use when the
        // company has never had one. Before this, a company with an empty agent master could not
        // invoice at all: the rule below told the user to select an agent or ask an administrator,
        // and neither was reachable from a sales screen. See InternalAgentProvisioner for why the
        // rule itself is kept rather than relaxed.
        Optional<Long> auto = internalAgents.resolveOrProvision(companyId, ctx);
        if (auto.isPresent()) {
            return auto.get();
        }
        // LSF-04: the system administrator (root) can never hold an internal agent, so on a fresh
        // install the owner could not ring the first sale. Their sales go to the company's
        // "Counter" agent instead (created on first use). Staff are NOT routed here: a non-root
        // user without an agent is a setup gap the refusal below names, and silently crediting
        // their sales to the counter would hide it.
        if (ctx != null && ctx.root()) {
            Optional<Long> counter = counterAgents.resolveOrProvision(companyId, ctx.userId());
            if (counter.isPresent()) {
                return counter.get();
            }
        }
        // Technical context goes to the log only; the user-facing message stays friendly and
        // carries no internal codes/identifiers (error-message hygiene standing rule).
        log.warn("Agent resolution failed (BR-SALES-06): no agentUid supplied and no internal agent "
                + "for companyId={} userId={}", companyId, ctx != null ? ctx.userId() : null);
        // persona UAT I1: this is the DIRECT-invoice creation path (create()) — the previous message
        // ("This sales order has no agent assigned") was copy-pasted from the sales-order flow and
        // misleads a user who created an invoice, not an order.
        throw new IllegalArgumentException(
                "No sales agent could be determined for this sale. Select a sales agent, or ask an "
                + "administrator to link an internal sales agent to your user account before ringing sales.");
    }

    private void assertAgentActive(Agent agent) {
        if (agent.getStatus() == MasterStatus.ARCHIVED) {
            throw new IllegalArgumentException(
                    "Agent is archived and cannot be selected.");
        }
    }

    /** Cross-tenant safe product lookup (F15 pattern). */
    private Product resolveProduct(Long companyId, String productUid) {
        return products.findByCompanyIdAndUid(companyId, productUid)
                .orElseThrow(() -> new NotFoundException("Product not found."));
    }

    private void assertSellable(Product product) {
        if (!product.isSellable()) {
            throw new IllegalArgumentException(
                    "Product is not sellable.");
        }
        if (product.getStatus() == MasterStatus.ARCHIVED) {
            throw new IllegalArgumentException(
                    "Product is archived and cannot be added to an invoice.");
        }
    }

    /** Cross-tenant safe unit lookup (F15 pattern). */
    private UnitOfMeasure resolveUnit(Long companyId, String unitUid) {
        return units.findByCompanyIdAndUid(companyId, unitUid)
                .orElseThrow(() -> new NotFoundException("Unit of measure not found."));
    }

    /**
     * Compute qty_in_base: base unit → 1:1; configured bulk-pack → multiply by factorToBase;
     * any other unit → rejected (data-integrity guard, prevents silent mis-conversion).
     */
    private BigDecimal computeQtyInBase(Product product, UnitOfMeasure unit, BigDecimal qty) {
        // Base unit: 1:1 conversion.
        if (unit.getId().equals(product.getBaseUnit().getId())) {
            return qty;
        }
        // Bulk-pack unit: find the configured factor.
        Optional<ProductBulkPack> pack = bulkPacks.findByProductId(product.getId()).stream()
                .filter(bp -> bp.getUnit().getId().equals(unit.getId()))
                .findFirst();
        if (pack.isPresent()) {
            return qty.multiply(pack.get().getFactorToBase());
        }
        // Unit is neither the base nor a configured pack — reject it.
        throw new IllegalStateException(
                unit.getName() + " is not a valid unit for " + product.getName()
                        + ". Use the product's base unit or a configured pack unit.");
    }

    /**
     * Weighed-goods rules (ADR-0044 D-1b). For a sell-by-weight product the sale unit must be a
     * WEIGHT unit (kilograms etc.) — rejecting it stops an API-only client silently ringing "1 unit"
     * instead of a weight. When the product declares a scale division, the weighed quantity is
     * rounded to the nearest multiple (HALF_UP). Returns the effective sale quantity; a no-op (the
     * caller's quantity, unchanged) for a normal by-count product.
     */
    private BigDecimal applyWeighedGoodsRules(Product product, UnitOfMeasure unit, BigDecimal qty,
                                              boolean roundToScale) {
        if (!product.isWeighed()) {
            return qty;
        }
        if (unit.getDimensionType() != DimensionType.WEIGHT) {
            throw new IllegalStateException(
                    product.getName() + " is sold by weight — choose a weight unit such as kilograms, not "
                            + unit.getName() + ".");
        }
        BigDecimal effective = qty;
        BigDecimal step = product.getScaleStep();
        if (roundToScale && step != null && step.signum() > 0) {
            // Round the net weight to the nearest whole number of scale divisions.
            effective = qty.divide(step, 0, RoundingMode.HALF_UP).multiply(step);
            // A weight that rounds down to zero would otherwise hit the raw quantity>0 DB check with
            // an opaque message — reject it in plain language instead.
            if (effective.signum() <= 0) {
                throw new IllegalStateException(
                        product.getName() + ": that weight is too small to sell. The smallest amount is "
                                + step.stripTrailingZeros().toPlainString() + " " + unit.getName() + ".");
            }
        }
        // Safety ceiling: reject an implausible weight (e.g. a kg/gram fat-finger, 813 → 813 kg).
        BigDecimal max = product.getMaxSaleWeight();
        if (max != null && effective.compareTo(max) > 0) {
            throw new IllegalStateException(
                    product.getName() + ": " + effective.stripTrailingZeros().toPlainString() + " "
                            + unit.getName() + " is above the maximum sale weight of "
                            + max.stripTrailingZeros().toPlainString() + " " + unit.getName()
                            + ". Please check the weight.");
        }
        return effective;
    }

    @Override
    public void applyPricing(String invoiceUid, SalePricingDto pricing) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "price");
        List<SalesInvoiceLine> lineList = lines.findByInvoiceIdOrderByLineNo(inv.getId());
        price(inv, lineList, pricing, true);
        inv.setUpdatedAt(Instant.now());
        inv.setUpdatedBy(actorId());
    }

    @Override
    public String applyOfflineOffer(String invoiceUid, String lineUid, String offerUid,
                                    BigDecimal discount, BigDecimal quantity, Instant soldAt) {
        SalesInvoice inv = requireInvoice(invoiceUid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "add a line to");
        String mismatch = offerApplier.takeTillOffer(
                inv, requireLine(lineUid, inv.getId()), offerUid, discount, quantity, soldAt);
        recomputeTotals(inv);
        return mismatch;
    }

    @Override
    @Transactional(readOnly = true)
    public PosQuoteDto quoteTillSale(Long companyId, Long branchId, Long customerId, String currency,
                                     List<AddInvoiceLineRequest> requests, SalePricingDto pricing) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Customer customer = customers.findByCompanyIdAndId(companyId, customerId)
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        // Never saved: the same steps as a sale, on an invoice that exists only here.
        SalesInvoice inv = new SalesInvoice(
                companyId, branchId, customer.getId(), null, currency, actorId());
        inv.setOrigin(DocumentOrigin.POS);
        if (LineVatPolicy.reliefOf(customer) != null && vatFacts.registered(companyId)) {
            inv.relieveOfVat(VatReliefKind.EXEMPT_CUSTOMER, customer.getTaxExemptionRef());
        }
        List<SalesInvoiceLine> lineList = new java.util.ArrayList<>();
        for (AddInvoiceLineRequest req : requests) {
            DraftedLine drafted = draftLine(inv, req, null, (short) (lineList.size() + 1));
            DiscountValidator.validateLineDiscount(
                    req.lineDiscountAmount(), req.lineDiscountPercent());
            drafted.line().setLineDiscountAmount(req.lineDiscountAmount());
            drafted.line().setLineDiscountPercent(req.lineDiscountPercent());
            lineList.add(drafted.line());
        }
        price(inv, lineList, pricing, false);
        return quoteOf(inv, lineList, pricing);
    }

    @Override
    public SalesInvoiceDto refreshOffers(String uid) {
        SalesInvoice inv = requireInvoice(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), inv.getCompanyId());
        assertDraft(inv, "refresh offers on");
        if (inv.getOrigin() != DocumentOrigin.DIRECT) {
            throw new IllegalStateException("Offers can only be refreshed on a counter invoice.");
        }
        if (!offerApplier.switchedOn(inv.getCompanyId())) {
            offerApplier.remove(inv, lines.findByInvoiceIdOrderByLineNo(inv.getId()));
        }
        recomputeTotals(inv);
        audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_UPDATE, "sales_invoices",
                        inv.getId(), inv.getUid())
                .detail(Map.of("offersRefreshed", "true",
                        "gross", inv.getGrossTotalAmount().toPlainString())));
        return getByUid(uid);
    }

    /**
     * Offers and quantity prices, then totals, then any discount on the whole bill.
     *
     * @param sale a real sale: the discount limit is enforced and the approver recorded
     */
    private void price(SalesInvoice inv, List<SalesInvoiceLine> lineList, SalePricingDto pricing,
                       boolean sale) {
        if (pricing.offers()) {
            offerApplier.apply(inv, lineList, pricing.at(), orderedAt(lineList, pricing));
            requireOfferedWeights(inv, lineList);
        }
        totalsCalc.recompute(inv, lineList);
        var bill = pricing.billDiscount();
        if (bill == null) {
            return;
        }
        int scale = minorUnits.of(inv.getCurrency());
        var shares = BillDiscount.shares(lineList.stream()
                        .filter(l -> l.getPriceSource() == null || !l.getPriceSource().isBillExtra())
                        .toList(),
                bill.percent(), bill.amount(), scale);
        if (sale) {
            authoriseBillDiscount(inv, shares, bill.authorisedByUid());
        }
        BillDiscount.apply(inv, lineList, shares, totalsCalc, scale);
        inv.setBillDiscountReason(bill.reason().name());
        if (sale) {
            audit.record(AuditEvent.of(AuditActions.SALES_INVOICE_UPDATE, "sales_invoices",
                            inv.getId(), inv.getUid())
                    .detail(Map.of("billDiscount",
                                    String.valueOf(inv.getBillDiscountAmount()),
                            "reason", bill.reason().name())));
        }
    }

    private static java.util.function.Function<SalesInvoiceLine, Instant> orderedAt(
            List<SalesInvoiceLine> lineList, SalePricingDto pricing) {
        List<Instant> times = pricing.orderedAt();
        if (times == null) {
            return null;
        }
        return line -> {
            int index = lineList.indexOf(line);
            return index < times.size() ? times.get(index) : null;
        };
    }

    /**
     * The discount limit judges what a person gives away: the typed line discount plus this line's
     * share of the bill discount, as a part of the price after any offer. The line with the highest
     * part decides for the whole bill.
     */
    private void authoriseBillDiscount(SalesInvoice inv,
                                       Map<SalesInvoiceLine, BigDecimal> shares,
                                       String authoriserUid) {
        SalesInvoiceLine worst = null;
        BigDecimal worstBase = null;
        BigDecimal worstGiven = null;
        for (Map.Entry<SalesInvoiceLine, BigDecimal> entry : shares.entrySet()) {
            SalesInvoiceLine line = entry.getKey();
            BigDecimal value = line.getUnitPriceAmount().multiply(line.getQuantity());
            BigDecimal offer = line.getPromotionDiscountAmount() == null
                    ? BigDecimal.ZERO : line.getPromotionDiscountAmount();
            BigDecimal stored = line.getLineDiscountAmount() == null
                    ? BigDecimal.ZERO : line.getLineDiscountAmount();
            BigDecimal typed = stored.subtract(offer).max(BigDecimal.ZERO);
            BigDecimal share = line.isPriceInclusive() ? entry.getValue() : entry.getValue()
                    .multiply(line.getNetAmount())
                    .divide(line.getGrossAmount(), 4, java.math.RoundingMode.HALF_UP);
            BigDecimal base = value.subtract(offer);
            BigDecimal given = typed.add(share);
            if (base.signum() > 0
                    && (worst == null || given.multiply(worstBase)
                            .compareTo(worstGiven.multiply(base)) > 0)) {
                worst = line;
                worstBase = base;
                worstGiven = given;
            }
        }
        if (worst == null) {
            return;
        }
        Long approver = discountGuard.authoriseLineDiscount(
                new DiscountAuthorisationGuard.DiscountRequest(
                        inv.getCompanyId(), inv.getId(), inv.getUid(), "the bill",
                        worstBase, worstGiven, null, authoriserUid));
        if (approver != null) {
            shares.keySet().forEach(line -> line.setDiscountAuthorisedBy(approver));
        }
    }

    private PosQuoteDto quoteOf(SalesInvoice inv, List<SalesInvoiceLine> lineList,
                                SalePricingDto pricing) {
        List<PosQuoteDto.Line> quoted = lineList.stream()
                .map(l -> new PosQuoteDto.Line(l.getLineNo(), l.getProductId(), l.getUnitId(),
                        l.getProductName(), l.getUnitName(), l.getQuantity(), l.getUnitPriceAmount(),
                        l.isPriceInclusive(), l.getPriceSource(), l.getPromotionId(),
                        l.getPromotionName(), zeroIfNull(l.getPromotionDiscountAmount()),
                        zeroIfNull(l.getLineDiscountAmount()), l.getNetAmount(), l.getVatAmount(),
                        l.getGrossAmount()))
                .toList();
        int scale = minorUnits.of(inv.getCurrency());
        BigDecimal saving = lineList.stream().map(l -> SaleOfferApplier.offerSaving(l, scale))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PosQuoteDto(offerApplier.switchedOn(inv.getCompanyId()), 1, pricing.at(),
                inv.getCurrency().value(), quoted, saving,
                zeroIfNull(inv.getBillDiscountAmount()), inv.getNetTotalAmount(),
                inv.getVatTotalAmount(), inv.getGrossTotalAmount());
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private void assertDraft(SalesInvoice inv, String operation) {
        // BR-SALES-08: only DRAFT invoices are mutable
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new IllegalStateException(
                    "Cannot " + operation + " an invoice that is no longer in draft. "
                            + "Only draft invoices can be changed.");
        }
    }

    /**
     * Paid-in-full invariant (ADR-0008 D-8, FR-SALES-18, BR-SALES-07).
     * Σ(amount − coalesce(change, 0)) must equal gross_total_amount.
     * Cash over-tender → set change_amount on the cash row (change accepted).
     * Mobile-money over-tender → reject (no change for mobile).
     */
    /**
     * The part of an invoice's gross that the counter tenders leave unpaid, never below zero
     * (LRB-05). Payments are net of any change given. This is the new credit a finalised credit
     * sale extends, and so the amount the credit-limit check must assess.
     */
    static BigDecimal unpaidAfterCounterPayments(BigDecimal gross,
                                                 List<SalesInvoicePayment> paymentList) {
        BigDecimal grossAmount = gross != null ? gross : BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (SalesInvoicePayment p : paymentList) {
            BigDecimal amount = p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO;
            BigDecimal change = p.getChangeAmount() != null ? p.getChangeAmount() : BigDecimal.ZERO;
            paid = paid.add(amount.subtract(change));
        }
        BigDecimal unpaid = grossAmount.subtract(paid);
        return unpaid.signum() > 0 ? unpaid : BigDecimal.ZERO;
    }

    /**
     * A credit customer who pays more than the total in cash at the till is handed the difference,
     * like any other customer (an exchange for something cheaper always does this, ADR-0080).
     * Without it the drawer is expected to hold money that has already left it.
     */
    private static void recordTillChange(SalesInvoice inv, List<SalesInvoicePayment> paymentList) {
        if (inv.getPosSessionId() == null) {
            return;
        }
        BigDecimal over = paymentList.stream().map(SalesInvoicePayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).subtract(inv.getGrossTotalAmount());
        if (over.signum() > 0) {
            paymentList.stream().filter(p -> p.getTenderType() == TenderType.CASH).findFirst()
                    .ifPresent(cash -> cash.setChangeAmount(over.min(cash.getAmount())));
        }
    }

    private void assertPaidInFull(SalesInvoice inv, List<SalesInvoicePayment> paymentList) {
        // FR-SALES-18: at least one tender must be recorded before finalising a cash invoice
        if (paymentList.isEmpty()) {
            throw new IllegalStateException(
                    "This invoice has no payments recorded. Please add at least one payment before finalising.");
        }

        BigDecimal gross = inv.getGrossTotalAmount();
        BigDecimal totalTendered = paymentList.stream()
                .map(SalesInvoicePayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int cmp = totalTendered.compareTo(gross);
        // BR-SALES-07: tenders must cover the invoice gross total
        if (cmp < 0) {
            throw new IllegalStateException(
                    "The total payments received do not cover the invoice amount. "
                            + "Required: " + gross + ", received: " + totalTendered + ".");
        }
        if (cmp > 0) {
            // Over-tender: only CASH accepts change (BR-SALES-07)
            BigDecimal change = totalTendered.subtract(gross);
            SalesInvoicePayment cashPayment = paymentList.stream()
                    .filter(p -> p.getTenderType() == TenderType.CASH)
                    .findFirst()
                    // BR-SALES-07: only CASH accepts change
                    .orElseThrow(() -> new IllegalStateException(
                            "The amount tendered exceeds the invoice total, but there is no cash "
                                    + "payment to give change against. Please adjust the tender amounts."));
            // Mobile money over-tender check: if no cash row or mobile covers the excess
            boolean onlyCashOverTender = paymentList.stream()
                    .filter(p -> p.getTenderType() == TenderType.MOBILE_MONEY)
                    .map(SalesInvoicePayment::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .compareTo(gross) <= 0;
            if (!onlyCashOverTender) {
                // BR-SALES-07: mobile money does not support change
                throw new IllegalStateException(
                        "Mobile money payments cannot be over-tendered — change is not accepted for this payment method. "
                                + "Please adjust the mobile money amount to match the invoice total.");
            }
            cashPayment.setChangeAmount(change);
        }
        // Validate all payment currencies match header (BR-CUR-07)
        for (SalesInvoicePayment p : paymentList) {
            if (!inv.getCurrency().equals(p.getCurrency())) {
                // BR-CUR-07: payment currency must match the invoice currency
                throw new IllegalStateException(
                        "The payment currency (" + p.getCurrency()
                                + ") does not match the invoice currency (" + inv.getCurrency()
                                + "). All payments must be in the same currency as the invoice.");
            }
        }
    }

    /**
     * An offer on goods sold by amount gives more of them for the same money, and that larger
     * quantity still has to respect the item's maximum sale weight.
     */
    private void requireOfferedWeights(SalesInvoice inv, List<SalesInvoiceLine> lineList) {
        for (SalesInvoiceLine line : lineList) {
            if (line.getPromotionName() == null || line.getRequestedQuantity() != null) {
                continue;
            }
            BigDecimal max = products.findByCompanyIdAndId(inv.getCompanyId(), line.getProductId())
                    .map(Product::getMaxSaleWeight).orElse(null);
            if (max != null && line.getQuantity().compareTo(max) > 0) {
                throw new IllegalStateException(line.getProductName() + ": with the offer this "
                        + "amount comes to " + line.getQuantity().stripTrailingZeros().toPlainString()
                        + " " + line.getUnitName() + ", above the maximum sale weight of "
                        + max.stripTrailingZeros().toPlainString() + " " + line.getUnitName()
                        + ". Please ask for a smaller amount.");
            }
        }
    }

    private void recomputeTotals(SalesInvoice inv) {
        List<SalesInvoiceLine> lineList = lines.findByInvoiceIdOrderByLineNo(inv.getId());
        if (repricedForOffers(inv)) {
            offerApplier.apply(inv, lineList, Instant.now(), null);
            requireOfferedWeights(inv, lineList);
        }
        totalsCalc.recompute(inv, lineList);
        inv.setUpdatedAt(Instant.now());
        inv.setUpdatedBy(actorId());
    }

    /** A back-office invoice with offers on: till sales are priced once, by the till's own call. */
    private boolean repricedForOffers(SalesInvoice inv) {
        return inv.getOrigin() == DocumentOrigin.DIRECT && inv.getStatus() == InvoiceStatus.DRAFT
                && !inv.isSoldOffline() && offerApplier.switchedOn(inv.getCompanyId());
    }

    /**
     * Display name of the user who created {@code inv} (for a POS sale, the cashier who rang it).
     * Null when unknown. Kept out of {@link #toDto(SalesInvoice)}'s own body on purpose: that
     * method's repository reads are pinned by signature in the ArchUnit freeze store.
     */
    private String creatorNameOf(SalesInvoice inv) {
        Long creator = inv.getCreatedBy();
        return creator == null ? null : userLookup.displayNamesByIds(List.of(creator)).get(creator);
    }

    /** Display name of the user who finalised {@code inv}; null while unfinalised or unresolved. */
    private String finaliserNameOf(SalesInvoice inv) {
        Long finaliser = inv.getFinalisedBy();
        return finaliser == null ? null : userLookup.displayNamesByIds(List.of(finaliser)).get(finaliser);
    }

    /** Build response DTO with enriched customer, agent, route and creator fields. */
    private SalesInvoiceDto toDto(SalesInvoice inv) {
        String createdByName = creatorNameOf(inv);
        var customer = customers.findById(inv.getCustomerId());
        String customerName = customer.map(c -> c.getDisplayName()).orElse(null);
        String customerUid = customer.map(c -> c.getUid()).orElse(null);
        String agentName = agents.findById(inv.getAgentId())
                .map(a -> a.getDisplayName())
                .orElse(null);
        // Route enrichment: nullable — resolve live uid/code/name from the scalar route_id (ADR-0012 D-6d)
        String routeUid = null;
        String routeCode = null;
        String routeName = null;
        if (inv.getRouteId() != null) {
            Optional<Route> routeOpt = routeRepository.findById(inv.getRouteId());
            if (routeOpt.isPresent()) {
                Route r = routeOpt.get();
                routeUid  = r.getUid();
                routeCode = r.getCode();
                routeName = r.getName();
            }
        }
        String postedGlEntryUid = resolvePostedGlEntryUid(inv);
        return withoutPatientNotes(SalesInvoiceDto.from(inv, customerName, agentName, routeUid, routeCode, routeName,
                postedGlEntryUid, createdByName, customerUid)
                .withFinalisedByName(finaliserNameOf(inv)));
    }

    /**
     * Read-time resolution of the posted SALES journal entry for the "View Journal" link
     * (mirrors AP SupplierBill's postedGlEntryUid). Looks up by the SAME (sourceType, sourceRef)
     * pair {@code GLPostingSafeInvoker.postSaleInNewTx} posted under: {@code JournalSourceType.SALES}
     * + the invoice uid (see {@code SaleVoidingHandler}, which finds the same entry to reverse it).
     * Defensive: never throws — null when unposted (DRAFT/VOID) or not found.
     */
    /** ADR-0087: patient text in old notes is shown only to those who may see patients. */
    private SalesInvoiceDto withoutPatientNotes(SalesInvoiceDto dto) {
        String shown = com.erp.platform.common.domain.PatientNotes.strip(dto.notes());
        if (java.util.Objects.equals(shown, dto.notes()) || permissionResolver.hasPermission(
                RequestContext.get(), "PHARMACY.PRESCRIPTION.VIEW", System.currentTimeMillis())) {
            return dto;
        }
        return dto.withNotes(shown);
    }

    private String resolvePostedGlEntryUid(SalesInvoice inv) {
        if (inv.getStatus() != InvoiceStatus.FINALISED) {
            return null;
        }
        try {
            return journalEntries
                    .findByCompanyIdAndSourceTypeAndSourceRef(
                            inv.getCompanyId(), JournalSourceType.SALES, inv.getUid())
                    .map(JournalEntry::getUid)
                    .orElse(null);
        } catch (Exception ex) {
            log.warn("SalesInvoiceServiceImpl: failed to resolve posted GL entry for invoice uid={} — {}",
                    inv.getUid(), ex.getMessage());
            return null;
        }
    }

    /**
     * Resolve route id for invoice create (ADR-0012 D-6b).
     * Priority: explicit routeUid in request → default from agent's primary route.
     * Fails open to null on any error so the sale is never blocked (BR-ROUTE-05).
     */
    private Long resolveRouteId(Long companyId, Long agentId, Long branchId, String routeUid) {
        try {
            if (routeUid != null && !routeUid.isBlank()) {
                // Explicit operator selection: resolve scoped to company (same-company guard)
                return routeRepository.findByCompanyIdAndUid(companyId, routeUid)
                        .map(Route::getId)
                        .orElse(null);
            }
            // Auto-default from agent's primary route, branch-filtered and ACTIVE (FR-ROUTE-13)
            return routeService.findPrimaryRouteIdForAgentAtBranch(companyId, agentId, branchId)
                    .orElse(null);
        } catch (Exception ex) {
            // Fail open — invoice creation must never be blocked by route resolution (BR-ROUTE-05)
            return null;
        }
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
