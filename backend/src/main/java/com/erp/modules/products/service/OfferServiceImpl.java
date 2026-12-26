package com.erp.modules.products.service;

import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.products.domain.dto.OfferContextDto;
import com.erp.modules.products.domain.dto.OfferRuleDto;
import com.erp.modules.products.domain.dto.PosOfferDto;
import com.erp.modules.products.domain.dto.SoldOfferDto;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.Promotion;
import com.erp.modules.products.domain.enums.PromotionEffect;
import com.erp.modules.products.domain.enums.PromotionTarget;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.PromotionRepository;
import com.erp.modules.products.repository.PromotionUsageRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OfferServiceImpl implements OfferService {

    /** A far-off end date for "every offer that is still to run". */
    private static final LocalDate NO_END = LocalDate.of(9999, 12, 31);

    private final PromotionRepository promotions;
    private final PromotionUsageRepository usages;
    private final ProductRepository products;
    private final CompanyRepository companies;

    public OfferServiceImpl(PromotionRepository promotions, PromotionUsageRepository usages,
                            ProductRepository products, CompanyRepository companies) {
        this.promotions = promotions;
        this.usages = usages;
        this.products = products;
        this.companies = companies;
    }

    @Override
    public List<OfferRuleDto> offersFor(OfferContextDto context) {
        List<Promotion> running = promotions.findRunning(
                context.companyId(), context.from(), context.to());
        if (running.isEmpty()) {
            return List.of();
        }
        boolean homeCurrency = isHomeCurrency(context.companyId(), context.currency());
        List<OfferRuleDto> rules = new ArrayList<>();
        for (Promotion offer : running) {
            if (!openTo(offer, context) || (!homeCurrency && inMoney(offer)) || usedUp(offer)) {
                continue;
            }
            Set<Long> ids = coveredAmong(offer, context);
            if (offer.getTarget() != PromotionTarget.ALL && ids.isEmpty()) {
                continue;
            }
            rules.add(toRule(offer, ids));
        }
        return rules;
    }

    @Override
    public List<PosOfferDto> offlineOffers(Long companyId, Long branchId, LocalDate today) {
        List<PosOfferDto> result = new ArrayList<>();
        for (Promotion offer : promotions.findRunning(companyId, today.minusDays(1), NO_END)) {
            if (!needsNoServer(offer, branchId)) {
                continue;
            }
            List<Long> ids = switch (offer.getTarget()) {
                case ALL -> List.of();
                case PRODUCT -> List.of(offer.getTargetProductId());
                case PRODUCTS -> List.copyOf(offer.getProductIds());
                case CATEGORY -> products.findIdsByCategory(companyId, offer.getTargetCategory());
            };
            boolean all = offer.getTarget() == PromotionTarget.ALL;
            if (!all && ids.isEmpty()) {
                continue;
            }
            result.add(new PosOfferDto(offer.getId(), offer.getUid(), offer.getName(),
                    offer.getEffect(), offer.getEffectValue(), offer.getPriority(), all, ids,
                    offer.getUnitId(), anyUnit(offer), offer.getEffectiveFrom(),
                    offer.getEffectiveTo(), offer.getRunDays(), offer.getStartTime(),
                    offer.getEndTime()));
        }
        return result;
    }

    @Override
    public Optional<SoldOfferDto> offerAsSold(Long companyId, Long branchId, String offerUid,
                                              Long productId, Instant soldAt) {
        return promotions.findByCompanyIdAndUid(companyId, offerUid).map(offer -> {
            OfferContextDto context = new OfferContextDto(companyId, branchId, null, null, null,
                    null, null, Set.of(productId));
            Set<Long> ids = coveredAmong(offer, context);
            boolean running = offer.getStatus() == MasterStatus.ACTIVE
                    || (offer.getUpdatedAt() != null && offer.getUpdatedAt().isAfter(soldAt));
            return new SoldOfferDto(toRule(offer, ids), running && needsNoServer(offer, branchId));
        });
    }

    private static boolean needsNoServer(Promotion offer, Long branchId) {
        boolean singleItem = offer.getEffect() != PromotionEffect.BUY_X_GET_Y
                && offer.getEffect() != PromotionEffect.N_FOR_PRICE;
        boolean forEveryone = offer.getTargetCustomerId() == null && offer.getTargetSegment() == null
                && isBlank(offer.getCouponCode());
        boolean here = offer.getTargetBranchId() == null || offer.getTargetBranchId().equals(branchId);
        return singleItem && forEveryone && here
                && offer.getMinThreshold() == null && offer.getUsageLimit() == null;
    }

    private static boolean openTo(Promotion offer, OfferContextDto context) {
        return isBlank(offer.getCouponCode())
                && matches(offer.getTargetBranchId(), context.branchId())
                && matches(offer.getTargetCustomerId(), context.customerId())
                && matches(offer.getTargetSegment(), context.segment());
    }

    /** A rule without a restriction matches anyone. */
    private static boolean matches(Object restriction, Object actual) {
        return restriction == null || Objects.equals(restriction, actual);
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /** Offers stated in money belong to the company currency. */
    private static boolean inMoney(Promotion offer) {
        return offer.getMinThreshold() != null
                || offer.getEffect() == PromotionEffect.AMOUNT_DISCOUNT
                || offer.getEffect() == PromotionEffect.OVERRIDE_PRICE
                || offer.getEffect() == PromotionEffect.N_FOR_PRICE;
    }

    private boolean isHomeCurrency(Long companyId, String currency) {
        return currency == null || companies.findScopedById(companyId)
                .map(Company::getBaseCurrency)
                .map(currency::equalsIgnoreCase)
                .orElse(true);
    }

    private boolean usedUp(Promotion offer) {
        return offer.getUsageLimit() != null
                && usages.countByCompanyIdAndPromotionIdAndReversedAtIsNull(
                        offer.getCompanyId(), offer.getId()) >= offer.getUsageLimit();
    }

    private Set<Long> coveredAmong(Promotion offer, OfferContextDto context) {
        Set<Long> ids = new LinkedHashSet<>(context.productIds());
        switch (offer.getTarget()) {
            case ALL -> ids.clear();
            case PRODUCT -> ids.retainAll(List.of(offer.getTargetProductId()));
            case PRODUCTS -> ids.retainAll(offer.getProductIds());
            case CATEGORY -> ids.removeIf(id -> !inCategory(context.companyId(), id,
                    offer.getTargetCategory()));
        }
        return ids;
    }

    private boolean inCategory(Long companyId, Long productId, String category) {
        return products.findByCompanyIdAndId(companyId, productId)
                .map(Product::getCategory)
                .filter(c -> c.equalsIgnoreCase(category))
                .isPresent();
    }

    private static boolean anyUnit(Promotion offer) {
        return offer.getUnitId() == null && offer.getEffect() == PromotionEffect.PERCENT_DISCOUNT;
    }

    private static OfferRuleDto toRule(Promotion offer, Set<Long> productIds) {
        return new OfferRuleDto(offer.getId(), offer.getUid(), offer.getName(), offer.getEffect(),
                offer.getEffectValue(), offer.getPriority(), offer.getBuyQty(), offer.getGetQty(),
                offer.getTarget() == PromotionTarget.ALL, productIds, offer.getUnitId(),
                anyUnit(offer), offer.getMinThreshold(), offer.getEffectiveFrom(),
                offer.getEffectiveTo(), offer.getRunDays(), offer.getStartTime(), offer.getEndTime(),
                offer.getUsageLimit() != null, offer.getBelowCostAllowedBy() != null);
    }
}
