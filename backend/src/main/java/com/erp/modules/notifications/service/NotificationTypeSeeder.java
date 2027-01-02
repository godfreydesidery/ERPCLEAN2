package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.entity.NotificationType;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.domain.enums.NotificationSeverity;
import com.erp.modules.notifications.repository.NotificationTypeRepository;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.common.domain.MasterStatus;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Inserts the canonical notification-type rows for a new company on bootstrap (ADR-0024 D-9).
 *
 * <p>These types mirror the V25 CROSS JOIN seed so that newly created companies (after the initial
 * bootstrap run) also get their catalogue without requiring a manual DB patch.
 * Idempotent: a duplicate insert is silently skipped via the unique constraint on
 * (company_id, type_key).
 */
@Service
public class NotificationTypeSeeder {

    private static final Logger log = LoggerFactory.getLogger(NotificationTypeSeeder.class);

    private final NotificationTypeRepository types;

    private final CompanyRepository companies;
    private final TransactionTemplate ownTransaction;

    public NotificationTypeSeeder(NotificationTypeRepository types, CompanyRepository companies,
                                  PlatformTransactionManager transactionManager) {
        this.types = types;
        this.companies = companies;
        this.ownTransaction = new TransactionTemplate(transactionManager);
    }

    /** Seed default notification types for {@code companyId}. Call inside an active TX. */
    @Transactional
    public void seedDefaults(Long companyId) {
        seed(companyId, SPECS);
        log.info("Notification type catalogue seeded for company {}.", companyId);
    }

    /**
     * Gives every company the alerts that arrived after it was created, once the application is up
     * (ADR-0091). Only adds a missing one: a company's own on/off choice and wording are never
     * touched, and no other alert is re-created. Never throws.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void addLaterTypes() {
        try {
            List<TypeSpec> later = SPECS.stream().filter(s -> ADDED_AT_STARTUP.contains(s.typeKey())).toList();
            int added = 0;
            for (Company company : companies.findAll()) {
                if (company.getStatus() == MasterStatus.ARCHIVED) {
                    continue;
                }
                try {
                    Integer n = ownTransaction.execute(s -> seed(company.getId(), later));
                    added += n == null ? 0 : n;
                } catch (DataIntegrityViolationException ex) {
                    log.debug("Alert types of company {} were added by another instance.", company.getId());
                } catch (RuntimeException ex) {
                    log.warn("Could not add the new alert types to company {}.", company.getId(), ex);
                }
            }
            if (added > 0) {
                log.info("Added {} new alert type(s) across the companies.", added);
            }
        } catch (RuntimeException ex) {
            log.warn("Could not check the companies for new alert types.", ex);
        }
    }

    /** Types added after V135 by the application, not by a migration. */
    private static final Set<String> ADDED_AT_STARTUP = Set.of("SHIFT_LEFT_OPEN");

    private static final List<TypeSpec> SPECS = List.of(
                new TypeSpec("GOODS_RECEIVED",     "Goods Received",
                        "STOCK.VIEW", false,
                        NotificationSeverity.INFO,
                        "Goods received: {documentNo}",
                        "Stock receipt {documentNo} has been processed.",
                        "/stock/receipts/{sourceUid}"),
                new TypeSpec("DELIVERY_CONFIRMED", "Delivery Confirmed",
                        "SALES.VIEW", true,
                        NotificationSeverity.INFO,
                        "Delivery confirmed: {documentNo}",
                        "Delivery {documentNo} has been confirmed.",
                        "/sales/deliveries/{sourceUid}"),
                new TypeSpec("PAYMENT_RECEIVED",   "Payment Received",
                        "AR.VIEW", false,
                        NotificationSeverity.INFO,
                        "Payment received from {customerName}",
                        "Receipt of {amountFormatted} from {customerName} has been recorded.",
                        "/ar/receipts/{sourceUid}"),
                new TypeSpec("INVOICE_OVERDUE",    "Invoice Overdue",
                        "AR.VIEW", false,
                        NotificationSeverity.WARNING,
                        "Invoice overdue: {documentNo}",
                        "Invoice {documentNo} is overdue.",
                        "/ar/invoices/{sourceUid}"),
                new TypeSpec("LOW_STOCK",          "Low Stock Alert",
                        "STOCK.VIEW", true,
                        NotificationSeverity.WARNING,
                        "Low stock: {productName}",
                        "Stock for {productName} has fallen at or below the reorder level.",
                        "/stock/on-hand"),
                new TypeSpec("NEAR_EXPIRY",        "Stock near expiry",
                        "INVENTORY.EXPIRY.VIEW", true,
                        NotificationSeverity.WARNING,
                        "Near expiry: {productName}",
                        "Batch {lotNumber} of {productName} expires on {expiryDate}. In stock: {qtyOnHand}.",
                        "/stock/batches"),
                new TypeSpec("APPROVAL_PENDING",   "Approval Pending",
                        "APPROVALS.DECIDE", false,
                        NotificationSeverity.INFO,
                        "Approval required: {documentType} {documentUid}",
                        "{documentType} submitted by {submittedBy} requires your approval.",
                        "/approvals/{sourceUid}"),
                new TypeSpec("SHIFT_LEFT_OPEN",    "Shift left open",
                        "POS.SESSION.RECONCILE", true,
                        NotificationSeverity.WARNING,
                        "Shift still open: {tillName}",
                        "Shift {sessionNumber} of {cashierName} on {tillName}, {branchName}, has been open for"
                                + " {openFor}. Count the cash and close it.",
                        "/pos/sessions/{sourceUid}")
        );

    /** Adds the missing ones among {@code specs}; returns how many. */
    private int seed(Long companyId, List<TypeSpec> specs) {
        int added = 0;
        for (TypeSpec spec : specs) {
            if (types.findByCompanyIdAndTypeKey(companyId, spec.typeKey()).isPresent()) {
                continue; // already seeded — skip
            }
            NotificationType nt = new NotificationType();
            nt.setCompanyId(companyId);
            nt.setTypeKey(spec.typeKey());
            nt.setDisplayName(spec.displayName());
            nt.setAudiencePermission(spec.audiencePermission());
            nt.setBranchScoped(spec.branchScoped());
            nt.setDefaultChannels(NotificationChannel.IN_APP.name());
            nt.setSeverity(spec.severity().name());
            nt.setTitleTemplate(spec.titleTemplate());
            nt.setBodyTemplate(spec.bodyTemplate());
            nt.setLinkRouteTemplate(spec.linkRouteTemplate());
            nt.setCompanyEnabled(true);
            nt.setStatus(MasterStatus.ACTIVE);
            nt.setCreatedAt(Instant.now());
            nt.setCreatedBy(null); // system seeder — no actor
            types.save(nt);
            added++;
        }
        return added;
    }

    private record TypeSpec(
            String typeKey,
            String displayName,
            String audiencePermission,
            boolean branchScoped,
            NotificationSeverity severity,
            String titleTemplate,
            String bodyTemplate,
            String linkRouteTemplate
    ) {}
}
