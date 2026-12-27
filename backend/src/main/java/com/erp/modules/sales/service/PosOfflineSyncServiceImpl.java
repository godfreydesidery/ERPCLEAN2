package com.erp.modules.sales.service;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.sales.domain.dto.AcknowledgeOfflineReviewRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineSale;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto.RestaurantOrderResult;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto.SaleResult;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto.SessionResult;
import com.erp.modules.sales.domain.dto.PosOfflinePeriodDto;
import com.erp.modules.sales.domain.dto.PosOfflineReviewDto;
import com.erp.modules.sales.domain.dto.PostHeldSaleRequest;
import com.erp.modules.sales.domain.dto.PostedHeldSaleDto;
import com.erp.modules.sales.domain.entity.PosOfflinePeriod;
import com.erp.modules.sales.domain.entity.PosOfflineReview;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.repository.PosOfflinePeriodRepository;
import com.erp.modules.sales.repository.PosOfflineReviewRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offline POS sync and review list (ADR-0068 D-4, D-5, D-8).
 *
 * <p>{@link #sync} deliberately runs WITHOUT a surrounding transaction: every shift, sale and period
 * is written by {@link PosOfflineSaleIngestor} in its own transaction, so a sale that cannot be posted
 * is held on its own and never rolls back the sales that could.
 */
@Service
public class PosOfflineSyncServiceImpl implements PosOfflineSyncService {

    private static final Logger log = LoggerFactory.getLogger(PosOfflineSyncServiceImpl.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final PosTillRepository tills;
    private final PosSessionRepository sessions;
    private final PosOfflineReviewRepository reviews;
    private final PosOfflinePeriodRepository periods;
    private final SalesInvoiceRepository invoices;
    private final AppUserRepository users;
    private final PosOfflineSaleIngestor ingestor;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final ObjectMapper json;
    /** ADR-0069 D-6: which offline sales a read-only tenant may still sync. */
    private final com.erp.modules.subscription.service.SubscriptionGate subscriptionGate;
    /** ADR-0076 D-4: moves a late-posted sale's cash out of its shift's over/short. */
    private final LateOfflineSaleCashReclass cashReclass;
    private final com.erp.modules.products.repository.ProductRepository products;

    /** ADR-0085 D: orders taken without internet. */
    private final RestaurantOfflineOrders restaurantOrders;
    private final com.erp.platform.security.PermissionResolver permissions;

    static final String ORDERS_NEED_PERMISSION = "Sign in as someone who may take restaurant orders "
            + "to send this order. It stays on this till until then.";

    /** ADR-0075 D-8: the status of a sale the till keeps until the subscription is paid. */
    static final String DEFERRED = "DEFERRED";
    static final String REFUSED = "REFUSED";
    static final String ORDERS_NOT_IN_PLAN = "Restaurant orders are not part of your subscription "
            + "plan. This order stays on this till until the plan includes them.";

    private static final String LINE_UID_CONSTRAINT = "uq_restaurant_order_line_uid";

    static final String SOLD_WHILE_READ_ONLY = "Sold after the system became read-only for an "
            + "overdue subscription. It stays on this till and is sent again once the "
            + "subscription is paid.";

    public PosOfflineSyncServiceImpl(PosTillRepository tills, PosSessionRepository sessions,
                                     PosOfflineReviewRepository reviews,
                                     PosOfflinePeriodRepository periods,
                                     SalesInvoiceRepository invoices, AppUserRepository users,
                                     PosOfflineSaleIngestor ingestor, ScopeGuard scopeGuard,
                                     AuditService audit, ObjectMapper json,
                                     com.erp.modules.subscription.service.SubscriptionGate subscriptionGate,
                                     LateOfflineSaleCashReclass cashReclass,
                                     com.erp.modules.products.repository.ProductRepository products,
                                     RestaurantOfflineOrders restaurantOrders,
                                     com.erp.platform.security.PermissionResolver permissions) {
        this.restaurantOrders = restaurantOrders;
        this.permissions = permissions;
        this.products = products;
        this.subscriptionGate = subscriptionGate;
        this.cashReclass = cashReclass;
        this.tills = tills;
        this.sessions = sessions;
        this.reviews = reviews;
        this.periods = periods;
        this.invoices = invoices;
        this.users = users;
        this.ingestor = ingestor;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.json = json;
    }

    // -------------------------------------------------------------------------
    // Sync (D-4, D-5)
    // -------------------------------------------------------------------------

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OfflineSyncResultDto sync(OfflineSyncRequest req) {
        RequestContext.Principal principal = RequestContext.get();
        PosTill till = tills.findByUid(req.tillUid())
                .orElseThrow(() -> NotFoundException.of("PosTill", req.tillUid()));
        scopeGuard.assertCanActIn(principal, till.getCompanyId());
        // The invoices land in the caller's active branch, so it must be the till's own.
        if (principal != null && principal.branchId() != null
                && !principal.branchId().equals(till.getBranchId())) {
            throw new ForbiddenException(
                    "Switch to this till's branch before sending its offline sales.");
        }
        Long actorId = principal == null ? null : principal.userId();

        // 1 — Shifts opened offline. A key that fails stays unresolved; its sales are then held.
        List<SessionResult> sessionResults = new ArrayList<>();
        Map<String, Long> sessionIdByKey = new HashMap<>();
        for (var s : nullSafe(req.sessions())) {
            try {
                SessionResult r = ingestor.ensureSession(till, s, actorId);
                sessionResults.add(r);
                sessions.findByUid(r.sessionUid()).ifPresent(x -> sessionIdByKey.put(s.clientKey(), x.getId()));
            } catch (RuntimeException ex) {
                log.warn("Offline shift {} of till {} could not be created: {}",
                        s.clientKey(), till.getUid(), ex.getMessage());
            }
        }

        // 2 — Sales, each on its own. ADR-0069 D-6: a tenant that has gone read-only for an overdue
        // subscription still gets the sales its tills made BEFORE that moment - they really
        // happened while it was allowed to sell. Later ones are DEFERRED (ADR-0075 D-8): nothing is
        // written, the till keeps them (an unknown status never settles a sale there) and sends
        // them again on every sync, so they post by themselves once the subscription is paid.
        java.time.Instant readOnlySince = principal == null ? null
                : subscriptionGate.readOnlySince(principal.organisationId());

        // 1b — Restaurant orders, before the sales that pay them.
        Map<String, RestaurantOrderResult> orderResults = new LinkedHashMap<>();
        java.util.Set<String> unanswered = new java.util.HashSet<>();
        sendOrders(till, req, principal, readOnlySince, actorId, orderResults, unanswered);

        List<SaleResult> saleResults = new ArrayList<>();
        for (OfflineSale sale : nullSafe(req.sales())) {
            Long sessionId = resolveSessionId(till, sale.sessionUid(), sale.sessionClientKey(),
                    sessionIdByKey);
            if (readOnlySince != null && !sale.soldAt().isBefore(readOnlySince)) {
                saleResults.add(new SaleResult(sale.offlineNumber(), sale.idempotencyKey(),
                        DEFERRED, null, null, List.of(), SOLD_WHILE_READ_ONLY));
                continue;
            }
            var order = sale.restaurant() == null ? null
                    : orderResults.get(sale.restaurant().clientKey());
            if (sale.restaurant() != null && unanswered.contains(sale.restaurant().clientKey())) {
                continue;   // Its order could not be saved just now; both are sent again.
            }
            if (order != null && DEFERRED.equals(order.status())) {
                saleResults.add(new SaleResult(sale.offlineNumber(), sale.idempotencyKey(),
                        DEFERRED, null, null, List.of(), order.message()));
                continue;
            }
            if (order != null && REFUSED.equals(order.status())) {
                saleResults.add(ingestor.hold(till, sale, sessionId,
                        "Not posted: its order could not be saved. " + order.message(),
                        asJson(sale), actorId));
                continue;
            }
            try {
                var outcome = ingestor.ingest(till, sale, sessionId);
                if (outcome.followOnOrderUid() != null) {
                    addFollowOn(orderResults, sale, outcome.followOnOrderUid());
                }
                saleResults.add(outcome.result() != null ? outcome.result()
                        : ingestor.hold(till, sale, outcome.sessionId(), outcome.holdReason(),
                                asJson(sale), actorId));
            } catch (PosOfflineSaleIngestor.InFlightException ex) {
                // Left out of the answer on purpose: the till keeps it and sends it again.
                log.info("Offline sale {} of till {} is in flight; till will retry",
                        sale.offlineNumber(), till.getUid());
            } catch (RuntimeException ex) {
                String reason = friendlyReason(ex);
                if (!isBusinessRefusal(ex)) {
                    log.error("Offline sale {} of till {} could not be posted",
                            sale.offlineNumber(), till.getUid(), ex);
                }
                saleResults.add(ingestor.hold(till, sale, sessionId, reason, asJson(sale), actorId));
            }
        }

        // 3 — Offline periods (history; one bad row never blocks the rest).
        int recorded = 0;
        for (var p : nullSafe(req.periods())) {
            try {
                Long switchedBy = resolveSwitcher(p.switchedByUid(), actorId);
                Long sessionId = resolveSessionId(till, p.sessionUid(), p.sessionClientKey(),
                        sessionIdByKey);
                ingestor.recordPeriod(till, p, switchedBy, sessionId, actorId);
                recorded++;
            } catch (RuntimeException ex) {
                log.warn("Offline period {} of till {} could not be recorded: {}",
                        p.clientKey(), till.getUid(), ex.getMessage());
            }
        }
        return new OfflineSyncResultDto(sessionResults, saleResults, recorded,
                List.copyOf(orderResults.values()));
    }

    private void sendOrders(PosTill till, OfflineSyncRequest req, RequestContext.Principal principal,
                            java.time.Instant readOnlySince, Long actorId,
                            Map<String, RestaurantOrderResult> results,
                            java.util.Set<String> unanswered) {
        var list = nullSafe(req.restaurantOrders());
        if (list.isEmpty()) {
            return;
        }
        boolean mayTakeOrders = principal != null && permissions.hasPermission(principal,
                "RESTAURANT.ORDER.MANAGE", System.currentTimeMillis());
        String ordersRefusedBecause = permissions.isInPlan(principal, "RESTAURANT.ORDER.MANAGE")
                ? ORDERS_NEED_PERMISSION : ORDERS_NOT_IN_PLAN;
        java.util.Set<String> paid = nullSafe(req.sales()).stream()
                .filter(s -> s.restaurant() != null)
                .map(s -> s.restaurant().clientKey())
                .collect(Collectors.toSet());
        for (var o : list) {
            boolean afterReadOnly = readOnlySince != null && (!o.openedAt().isBefore(readOnlySince)
                    || nullSafe(o.lines()).stream()
                            .anyMatch(l -> !l.addedAt().isBefore(readOnlySince)));
            if (afterReadOnly || !mayTakeOrders) {
                results.put(o.clientKey(), new RestaurantOrderResult(o.clientKey(), o.orderUid(),
                        null, DEFERRED, null,
                        afterReadOnly ? SOLD_WHILE_READ_ONLY : ordersRefusedBecause));
                continue;
            }
            try {
                results.put(o.clientKey(), restaurantOrders.save(till, o,
                        paid.contains(o.clientKey()), actorId));
            } catch (RuntimeException ex) {
                // A line uid another tenant holds is only seen by the database, and will be on
                // every retry. Nothing of that tenant is read.
                boolean uidTaken = ex instanceof DataIntegrityViolationException
                        && String.valueOf(ex.getMessage()).contains(LINE_UID_CONSTRAINT);
                if (isBusinessRefusal(ex) || uidTaken) {
                    results.put(o.clientKey(), new RestaurantOrderResult(o.clientKey(), o.orderUid(),
                            null, REFUSED, null, uidTaken
                                    ? "An item of this order is already on another order."
                                    : ex.getMessage()));
                } else {
                    unanswered.add(o.clientKey());
                    log.error("Offline restaurant order {} of till {} could not be saved",
                            o.offlineNumber(), till.getUid(), ex);
                }
            }
        }
    }

    /** Reports the order made for what a paid order had beyond its bill. */
    private static void addFollowOn(Map<String, RestaurantOrderResult> results, OfflineSale sale,
                                    String followOnOrderUid) {
        String key = sale.restaurant().clientKey();
        var known = results.get(key);
        results.put(key, known == null
                ? new RestaurantOrderResult(key, sale.restaurant().orderUid(), null, "SAVED",
                        followOnOrderUid, null)
                : new RestaurantOrderResult(key, known.orderUid(), known.orderNumber(),
                        known.status(), followOnOrderUid, known.message()));
    }

    // -------------------------------------------------------------------------
    // Review list (D-8)
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Page<PosOfflineReviewDto> listReviews(OfflineReviewStatus status, int page, int size) {
        RequestContext.Principal p = requireBranch();
        Page<PosOfflineReview> rows = reviews.findByCompanyIdAndBranchIdAndStatusOrderByCreatedAtDesc(
                p.companyId(), p.branchId(), status == null ? OfflineReviewStatus.OPEN : status,
                PageRequest.of(Math.max(page, 0), clamp(size)));
        Map<Long, String> tillNames = tillNames(p.companyId(),
                rows.map(PosOfflineReview::getPosTillId).toList());
        Map<Long, SalesInvoice> invoiceById = invoices.findAllById(rows.stream()
                        .map(PosOfflineReview::getSalesInvoiceId).filter(Objects::nonNull).toList())
                .stream()
                .filter(i -> i.getCompanyId().equals(p.companyId()))
                .collect(Collectors.toMap(SalesInvoice::getId, Function.identity()));
        Map<Long, String> userNames = userNames(rows.map(PosOfflineReview::getAcknowledgedBy).toList());
        Map<Long, PosSession> sessionById = sessionsById(p.companyId(),
                rows.map(PosOfflineReview::getPosSessionId).toList());
        return rows.map(r -> toDto(r, tillNames, invoiceById, userNames, sessionById));
    }

    @Override
    @Transactional
    public PosOfflineReviewDto acknowledge(String reviewUid, AcknowledgeOfflineReviewRequest request) {
        RequestContext.Principal p = requireBranch();
        PosOfflineReview review = reviews.findByUid(reviewUid)
                .orElseThrow(() -> NotFoundException.of("PosOfflineReview", reviewUid));
        scopeGuard.assertCanActIn(p, review.getCompanyId());
        if (!review.getBranchId().equals(p.branchId())) {
            throw new NotFoundException("That review item was not found in this branch.");
        }
        try {
            review.acknowledge(p.userId(), request == null ? null : request.note());
        } catch (IllegalStateException ex) {
            throw new ConflictException(ex.getMessage());
        }
        reviews.save(review);
        audit.record(AuditEvent.of(AuditActions.POS_OFFLINE_REVIEW_ACK, "pos_offline_reviews",
                review.getId(), review.getUid())
                .detail(Map.of("kind", review.getKind().name(),
                        "offlineNumber", review.getOfflineNumber() == null ? "" : review.getOfflineNumber())));
        Map<Long, SalesInvoice> invoiceById = new HashMap<>();
        if (review.getSalesInvoiceId() != null) {
            invoices.findAllById(List.of(review.getSalesInvoiceId())).stream()
                    .filter(i -> i.getCompanyId().equals(p.companyId()))
                    .forEach(i -> invoiceById.put(i.getId(), i));
        }
        return toDto(review, tillNames(p.companyId(), List.of(review.getPosTillId())), invoiceById,
                userNames(List.of(p.userId())),
                sessionsById(p.companyId(), java.util.Collections.singletonList(review.getPosSessionId())));
    }

    // -------------------------------------------------------------------------
    // Post a held sale into its closed shift (ADR-0076)
    // -------------------------------------------------------------------------

    static final String NOT_POSTABLE = "Only a sale held because its shift was already closed can"
            + " be posted. Acknowledge this item instead.";

    @Override
    @Transactional
    public PostedHeldSaleDto postHeldSale(String reviewUid) {
        return postHeldSale(reviewUid, null);
    }

    @Override
    @Transactional
    public PostedHeldSaleDto postHeldSale(String reviewUid, PostHeldSaleRequest request) {
        RequestContext.Principal p = requireBranch();
        PosOfflineReview review = reviews.findByUid(reviewUid)
                .orElseThrow(() -> NotFoundException.of("PosOfflineReview", reviewUid));
        scopeGuard.assertCanActIn(p, review.getCompanyId());
        if (!review.getBranchId().equals(p.branchId())) {
            throw new NotFoundException("That review item was not found in this branch.");
        }
        if (review.getKind() != OfflineReviewKind.HELD) {
            throw new ConflictException(NOT_POSTABLE);
        }
        if (review.getStatus() != OfflineReviewStatus.OPEN) {
            throw new ConflictException("This held sale has already been dealt with.");
        }
        // D-1: identified by its linked shift being closed — never by the stored reason text.
        PosSession session = review.getPosSessionId() == null ? null
                : sessions.findByCompanyIdAndId(review.getCompanyId(), review.getPosSessionId())
                        .orElse(null);
        if (session == null || session.getStatus() == PosSessionStatus.OPEN
                || session.getClosedAt() == null) {
            throw new ConflictException(NOT_POSTABLE);
        }
        PosTill till = tills.findByCompanyIdAndId(review.getCompanyId(), review.getPosTillId())
                .orElseThrow(() -> new ConflictException(
                        "The till this sale was rung on no longer exists, so it cannot be posted."));
        OfflineSale sale = readHeld(review.getHeldRequest());
        if (sale == null) {
            throw new ConflictException("The sale as rung could not be read, so it cannot be posted."
                    + " Acknowledge this item instead.");
        }
        sale = withSerials(sale, request);

        PosOfflineSaleIngestor.IngestOutcome outcome;
        try {
            outcome = ingestor.ingestIntoClosedShift(till, sale, session.getId());
        } catch (PosOfflineSaleIngestor.InFlightException ex) {
            throw new ConflictException(
                    "This sale is being posted right now. Refresh the list in a moment.");
        } catch (RuntimeException ex) {
            if (!isBusinessRefusal(ex)) {
                log.error("Held offline sale {} could not be posted", review.getOfflineNumber(), ex);
            }
            throw new ConflictException(friendlyReason(ex));
        }
        if (outcome.result() == null) {
            // Another offline rule fails now: nothing was written; the row stays for a manager.
            throw new ConflictException(outcome.holdReason());
        }
        SaleResult result = outcome.result();
        SalesInvoice invoice = invoices.findByUid(result.invoiceUid())
                .filter(i -> i.getCompanyId().equals(review.getCompanyId()))
                .orElseThrow(() -> new ConflictException("The posted sale could not be found."));

        // Only a sale booked NOW moves cash: ALREADY_POSTED means an earlier sync booked it while
        // its shift was open (so the cash was expected) or an earlier "Post sale" did both.
        LateOfflineSaleCashReclass.Result moved = "POSTED".equals(result.status())
                ? cashReclass.reclass(session, invoice)
                : new LateOfflineSaleCashReclass.Result(BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, null, false);

        review.acknowledge(p.userId(), "Posted as " + invoice.getInvoiceNumber());
        reviews.save(review);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reviewUid", review.getUid());
        detail.put("offlineNumber", review.getOfflineNumber() == null ? "" : review.getOfflineNumber());
        detail.put("sessionNumber", session.getSessionNumber());
        detail.put("invoiceNumber", invoice.getInvoiceNumber());
        detail.put("outcome", result.status());
        detail.put("flags", String.join(",", result.flags() == null ? List.of() : result.flags()));
        detail.put("cashReclassed", moved.cashAmount().toPlainString());
        audit.record(AuditEvent.of(AuditActions.POS_OFFLINE_SALE_POST_LATE, "pos_offline_reviews",
                review.getId(), review.getUid()).detail(detail));
        audit.record(AuditEvent.of(AuditActions.POS_OFFLINE_REVIEW_ACK, "pos_offline_reviews",
                review.getId(), review.getUid())
                .detail(Map.of("kind", review.getKind().name(),
                        "offlineNumber", review.getOfflineNumber() == null ? "" : review.getOfflineNumber())));

        PosOfflineReviewDto dto = toDto(review,
                tillNames(p.companyId(), List.of(review.getPosTillId())), Map.of(),
                userNames(List.of(p.userId())), Map.of(session.getId(), session));
        return new PostedHeldSaleDto(dto, invoice.getUid(), invoice.getInvoiceNumber(),
                result.flags() == null ? List.of() : result.flags(), moved.cashAmount(),
                moved.fromOverAmount(), moved.toShortAmount(), moved.glPending());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PosOfflinePeriodDto> listPeriods(int page, int size) {
        RequestContext.Principal p = requireBranch();
        Page<PosOfflinePeriod> rows = periods.findByCompanyIdAndBranchIdOrderByStartedAtDesc(
                p.companyId(), p.branchId(), PageRequest.of(Math.max(page, 0), clamp(size)));
        Map<Long, String> tillNames = tillNames(p.companyId(),
                rows.map(PosOfflinePeriod::getPosTillId).toList());
        Map<Long, String> userNames = userNames(rows.map(PosOfflinePeriod::getSwitchedBy).toList());
        return rows.map(r -> new PosOfflinePeriodDto(r.getUid(), tillNames.get(r.getPosTillId()),
                r.getReason(), userNames.get(r.getSwitchedBy()), r.getStartedAt(), r.getEndedAt(),
                r.getSalesCount()));
    }

    // -------------------------------------------------------------------------

    private Long resolveSessionId(PosTill till, String sessionUid, String clientKey,
                                  Map<String, Long> fromThisBatch) {
        if (sessionUid != null && !sessionUid.isBlank()) {
            return sessions.findByUid(sessionUid)
                    .filter(s -> s.getCompanyId().equals(till.getCompanyId()))
                    .map(PosSession::getId)
                    .orElse(null);
        }
        if (clientKey != null && !clientKey.isBlank()) {
            Long id = fromThisBatch.get(clientKey);
            if (id != null) {
                return id;
            }
            return sessions.findByCompanyIdAndOfflineClientKey(till.getCompanyId(), clientKey)
                    .map(PosSession::getId)
                    .orElse(null);
        }
        return null;
    }

    /** The manager named by the till for a MANUAL switch; otherwise the signed-in user. */
    private Long resolveSwitcher(String uid, Long actorId) {
        if (uid == null || uid.isBlank()) {
            return actorId;
        }
        return users.findByUid(uid).map(AppUser::getId).orElse(actorId);
    }

    private RequestContext.Principal requireBranch() {
        RequestContext.Principal p = RequestContext.get();
        if (p == null || p.companyId() == null || p.branchId() == null) {
            throw new ForbiddenException("Select a branch to see its offline sales.");
        }
        return p;
    }

    private Map<Long, String> tillNames(Long companyId, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return tills.findByCompanyIdAndIdIn(companyId, ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(PosTill::getId, PosTill::getName));
    }

    private Map<Long, String> userNames(List<Long> ids) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return Map.of();
        }
        return users.findAllById(wanted).stream()
                .collect(Collectors.toMap(AppUser::getId,
                        u -> u.getDisplayName() == null ? u.getUsername() : u.getDisplayName()));
    }

    private PosOfflineReviewDto toDto(PosOfflineReview r, Map<Long, String> tillNames,
                                      Map<Long, SalesInvoice> invoiceById,
                                      Map<Long, String> userNames,
                                      Map<Long, PosSession> sessionById) {
        SalesInvoice inv = r.getSalesInvoiceId() == null ? null : invoiceById.get(r.getSalesInvoiceId());
        PosSession session = r.getPosSessionId() == null ? null : sessionById.get(r.getPosSessionId());
        boolean postable = r.getKind() == OfflineReviewKind.HELD
                && r.getStatus() == OfflineReviewStatus.OPEN
                && session != null && session.getStatus() != PosSessionStatus.OPEN
                && session.getClosedAt() != null;
        return new PosOfflineReviewDto(r.getUid(), r.getKind(), r.getStatus(), r.getOfflineNumber(),
                r.getDetail(), tillNames.get(r.getPosTillId()),
                inv == null ? null : inv.getUid(), inv == null ? null : inv.getInvoiceNumber(),
                shownHeld(r.getHeldRequest()), r.getCreatedAt(),
                r.getAcknowledgedBy() == null ? null : userNames.get(r.getAcknowledgedBy()),
                r.getAcknowledgedAt(), r.getAcknowledgeNote(),
                postable, postable ? heldCash(r.getHeldRequest()) : null,
                session == null ? null : session.getSessionNumber(),
                postable ? serialLines(r) : List.of());
    }

    /** The held sale with the numbers a manager entered, line by line. */
    /** ADR-0087: the typed prescription and old patient notes only for those who may see patients. */
    private String shownHeld(String heldRequest) {
        if (heldRequest == null || permissions.hasPermission(RequestContext.get(),
                "PHARMACY.PRESCRIPTION.VIEW", System.currentTimeMillis())) {
            return heldRequest;
        }
        try {
            var tree = json.readTree(heldRequest);
            if (!(tree instanceof com.fasterxml.jackson.databind.node.ObjectNode node)) {
                return null;
            }
            node.remove("prescription");
            if (node.hasNonNull("notes")) {
                node.put("notes", com.erp.platform.common.domain.PatientNotes.strip(
                        node.get("notes").asText()));
            }
            return json.writeValueAsString(node);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private static OfflineSale withSerials(OfflineSale sale, PostHeldSaleRequest request) {
        if (request == null || request.lines() == null || request.lines().isEmpty()) {
            return sale;
        }
        List<OfflineSyncRequest.Line> merged = new ArrayList<>(sale.lines());
        for (PostHeldSaleRequest.Line l : request.lines()) {
            if (l.lineIndex() >= merged.size()) {
                throw new IllegalArgumentException(
                        "That line is not on this sale. Refresh the list and try again.");
            }
            merged.set(l.lineIndex(), merged.get(l.lineIndex()).withSerialNumbers(l.serialNumbers()));
        }
        return sale.withLines(merged);
    }

    /** Which lines of a held sale need IMEI / serial numbers before it can be posted (ADR-0078). */
    private List<PosOfflineReviewDto.SerialLine> serialLines(PosOfflineReview r) {
        OfflineSale sale = readHeld(r.getHeldRequest());
        if (sale == null || sale.lines() == null) {
            return List.of();
        }
        List<Long> ids = sale.lines().stream().map(OfflineSyncRequest.Line::productId)
                .filter(Objects::nonNull).distinct().toList();
        List<Long> tracked = ids.isEmpty() ? List.of()
                : products.findSerialTrackedIds(r.getCompanyId(), ids);
        List<PosOfflineReviewDto.SerialLine> result = new ArrayList<>();
        for (int i = 0; i < sale.lines().size() && !tracked.isEmpty(); i++) {
            var line = sale.lines().get(i);
            if (tracked.contains(line.productId())) {
                String name = products.findByCompanyIdAndId(r.getCompanyId(), line.productId())
                        .map(com.erp.modules.products.domain.entity.Product::getName).orElse("");
                result.add(new PosOfflineReviewDto.SerialLine(i, line.productId(), name,
                        line.quantity()));
            }
        }
        return result;
    }

    /** The sessions behind a page of review rows, in one company-scoped read. */
    private Map<Long, PosSession> sessionsById(Long companyId, Collection<Long> ids) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return Map.of();
        }
        return sessions.findByCompanyIdAndIdIn(companyId, wanted).stream()
                .collect(Collectors.toMap(PosSession::getId, Function.identity()));
    }

    /** The held sale as rung, or null when its stored JSON cannot be read. */
    private OfflineSale readHeld(String heldRequest) {
        if (heldRequest == null || heldRequest.isBlank()) {
            return null;
        }
        try {
            return json.readValue(heldRequest, OfflineSale.class);
        } catch (JsonProcessingException ex) {
            log.warn("A held offline sale could not be read back: {}", ex.getOriginalMessage());
            return null;
        }
    }

    /**
     * The cash a held sale would put through the drawer: its CASH tenders less the change the
     * over-tender would give (only cash gives change). What "Post sale" moves out of over/short.
     */
    static BigDecimal heldCash(OfflineSale sale) {
        if (sale == null || sale.tenders() == null) {
            return null;
        }
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal tendered = BigDecimal.ZERO;
        for (var t : sale.tenders()) {
            if (t.amount() == null) {
                continue;
            }
            tendered = tendered.add(t.amount());
            if (t.tenderType() == TenderType.CASH) {
                cash = cash.add(t.amount());
            }
        }
        BigDecimal change = sale.grossTotal() == null ? BigDecimal.ZERO
                : tendered.subtract(sale.grossTotal()).max(BigDecimal.ZERO);
        BigDecimal tips = sale.restaurant() == null || sale.restaurant().tips() == null
                ? BigDecimal.ZERO
                : sale.restaurant().tips().stream()
                        .filter(t -> t.tenderType() == TenderType.CASH && t.amount() != null)
                        .map(OfflineSyncRequest.OfflineTip::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        return cash.subtract(change).max(BigDecimal.ZERO).add(tips);
    }

    private BigDecimal heldCash(String heldRequest) {
        return heldCash(readHeld(heldRequest));
    }

    private String asJson(OfflineSale sale) {
        try {
            return json.writeValueAsString(sale);
        } catch (JsonProcessingException ex) {
            return "{\"offlineNumber\":\"" + sale.offlineNumber() + "\"}";
        }
    }

    /** Business refusals carry user-safe text by design; anything else gets a plain sentence. */
    private static boolean isBusinessRefusal(RuntimeException ex) {
        return ex instanceof ConflictException || ex instanceof IllegalArgumentException
                || ex instanceof IllegalStateException || ex instanceof PosSaleFlowException
                || ex instanceof NotFoundException;
    }

    private static String friendlyReason(RuntimeException ex) {
        if (ex instanceof NotFoundException) {
            // Its text names internal entity types ("PosTill not found.") — never shown to a cashier.
            return "Not posted: a product, unit or customer on this sale no longer exists.";
        }
        if (isBusinessRefusal(ex) && ex.getMessage() != null && !ex.getMessage().isBlank()) {
            return "Not posted: " + ex.getMessage();
        }
        return "Not posted: the server could not record this sale. A manager can see it on the"
                + " offline review list.";
    }

    private static int clamp(int size) {
        return size <= 0 ? 20 : Math.min(size, MAX_PAGE_SIZE);
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }

    @Override
    @Transactional(readOnly = true)
    public long countOpenHeldSales(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return reviews.countByCompanyIdAndStatusAndKind(companyId, OfflineReviewStatus.OPEN,
                com.erp.modules.sales.domain.enums.OfflineReviewKind.HELD);
    }
}
