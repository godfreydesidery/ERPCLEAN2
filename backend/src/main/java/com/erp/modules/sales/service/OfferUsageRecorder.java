package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Promotion;
import com.erp.modules.products.domain.entity.PromotionUsage;
import com.erp.modules.products.repository.PromotionRepository;
import com.erp.modules.products.repository.PromotionUsageRepository;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.domain.exception.PriceChangedException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Counts the sales that used each offer, within the sale's own transaction (ADR-0086). */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class OfferUsageRecorder {

    private final PromotionRepository promotions;
    private final PromotionUsageRepository usages;

    public OfferUsageRecorder(PromotionRepository promotions, PromotionUsageRepository usages) {
        this.promotions = promotions;
        this.usages = usages;
    }

    /**
     * One use per offer per sale. A limited offer is locked first, so two tills cannot both take
     * the last use.
     *
     * @param alreadySold the sale happened without the server (offline): it is counted, not refused
     */
    public void record(SalesInvoice invoice, List<SalesInvoiceLine> lines, Long actorId,
                       boolean alreadySold) {
        Map<Long, BigDecimal> savings = new LinkedHashMap<>();
        for (SalesInvoiceLine line : lines) {
            if (line.getPromotionId() != null) {
                savings.merge(line.getPromotionId(), line.getPromotionDiscountAmount() == null
                        ? BigDecimal.ZERO : line.getPromotionDiscountAmount(), BigDecimal::add);
            }
        }
        if (savings.isEmpty()) {
            return;
        }
        Long companyId = invoice.getCompanyId();
        List<Long> limited = new ArrayList<>();
        for (Long id : savings.keySet()) {
            promotions.findByCompanyIdAndId(companyId, id)
                    .filter(offer -> offer.getUsageLimit() != null)
                    .ifPresent(offer -> limited.add(offer.getId()));
        }
        if (!limited.isEmpty() && !alreadySold) {
            for (Promotion offer : promotions.lockForUse(companyId, limited)) {
                if (usages.countByCompanyIdAndPromotionIdAndReversedAtIsNull(companyId, offer.getId())
                        >= offer.getUsageLimit()) {
                    throw new PriceChangedException("The offer " + offer.getName()
                            + " has just been used up. Check the new total with the customer.");
                }
            }
        }
        savings.forEach((promotionId, saving) -> usages.save(new PromotionUsage(companyId,
                promotionId, invoice.getCustomerId(), actorId, invoice.getUid(), saving)));
    }

    /** The sale was voided: its uses no longer count. */
    public void release(SalesInvoice invoice) {
        usages.findByCompanyIdAndOrderUidAndReversedAtIsNull(invoice.getCompanyId(), invoice.getUid())
                .forEach(usage -> usage.reverse(Instant.now()));
    }

    /**
     * The lines the below-cost rule still has to judge: a line whose whole discount is an offer a
     * manager allowed to sell below cost passes.
     */
    public List<SalesInvoiceLine> judgedForCost(Long companyId, List<SalesInvoiceLine> lines) {
        Set<Long> allowed = lines.stream()
                .map(SalesInvoiceLine::getPromotionId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .filter(id -> promotions.findByCompanyIdAndId(companyId, id)
                        .map(offer -> offer.getBelowCostAllowedBy() != null)
                        .orElse(false))
                .collect(Collectors.toSet());
        return lines.stream().filter(line -> !passes(line, allowed)).toList();
    }

    private static boolean passes(SalesInvoiceLine line, Set<Long> allowed) {
        return line.getPromotionId() != null && allowed.contains(line.getPromotionId())
                && line.getLineDiscountAmount() != null
                && line.getPromotionDiscountAmount() != null
                && line.getLineDiscountAmount().compareTo(line.getPromotionDiscountAmount()) <= 0;
    }
}
