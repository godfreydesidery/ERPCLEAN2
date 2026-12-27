package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.BelowCostItemDto;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteResult;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.ProductBulkPack;
import com.erp.modules.products.domain.entity.Promotion;
import com.erp.modules.products.domain.enums.PromotionTarget;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.platform.common.tax.VatFacts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * The items an offer would sell at or below cost, shown to whoever saves it (ADR-0086). Compares
 * the offer price without VAT, per base unit, with the branch's average cost. An offer for all
 * branches is compared in every branch that has a cost, the dearest first. An item with no cost yet
 * is not listed.
 */
@Component
public class OfferBelowCostCheck {

    private static final int MAX_LISTED = 50;
    private static final int MAX_SCANNED = 500;
    /** Price look-ups shared between the items, so an offer on everything stays quick to save. */
    private static final int MAX_PRICED = 1000;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ProductRepository products;
    private final ProductBulkPackRepository bulkPacks;
    private final PriceResolutionService prices;
    private final LeafCostResolver costs;
    private final VatFacts vatFacts;

    public OfferBelowCostCheck(ProductRepository products, ProductBulkPackRepository bulkPacks,
                               PriceResolutionService prices, LeafCostResolver costs,
                               VatFacts vatFacts) {
        this.products = products;
        this.bulkPacks = bulkPacks;
        this.prices = prices;
        this.costs = costs;
        this.vatFacts = vatFacts;
    }

    public List<BelowCostItemDto> itemsBelowCost(Promotion offer) {
        Long companyId = offer.getCompanyId();
        List<Product> covered = covered(offer);
        if (covered.isEmpty()) {
            return List.of();
        }
        Map<Long, Map<Long, BigDecimal>> byProduct = costs.avgCostsByBranch(
                companyId, covered.stream().map(Product::getId).toList());
        int branchesEach = Math.max(1, MAX_PRICED / covered.size());
        List<BelowCostItemDto> items = new ArrayList<>();
        for (Product product : covered) {
            byProduct.getOrDefault(product.getId(), Map.of()).entrySet().stream()
                    .filter(c -> c.getValue().signum() > 0)
                    .filter(c -> offer.getTargetBranchId() == null
                            || offer.getTargetBranchId().equals(c.getKey()))
                    .sorted(Map.Entry.<Long, BigDecimal>comparingByValue().reversed())
                    .limit(branchesEach)
                    .map(c -> check(offer, product, c.getKey(), c.getValue()))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .ifPresent(items::add);
            if (items.size() == MAX_LISTED) {
                break;
            }
        }
        return items;
    }

    /** The item when the offer takes it to or below this branch's cost, else null. */
    private BelowCostItemDto check(Promotion offer, Product product, Long branchId,
                                   BigDecimal cost) {
        Long unitId = offer.getUnitId() != null ? offer.getUnitId() : product.getBaseUnit().getId();
        BigDecimal factor = factorOf(product, unitId);
        if (factor == null) {
            return null;
        }
        UnitPriceQuoteResult quoted = prices.findSellingPriceQuote(new SellingPriceQuery(
                offer.getCompanyId(), product.getId(), unitId, null, null, null, null, null,
                branchId));
        if (!quoted.isResolved()) {
            return null;
        }
        UnitPriceQuoteDto price = quoted.price();
        BigDecimal offerPrice = offerUnitPrice(offer, price.amount());
        BigDecimal net = offerPrice;
        if (price.vatInclusive() && product.getVatStatus() == VatStatus.STANDARD
                && vatFacts.registered(offer.getCompanyId())) {
            net = offerPrice.divide(
                    BigDecimal.ONE.add(vatFacts.standardRate(offer.getCompanyId())),
                    4, RoundingMode.HALF_UP);
        }
        if (net.divide(factor, 4, RoundingMode.HALF_UP).compareTo(cost) <= 0) {
            String unitName = unitId.equals(product.getBaseUnit().getId())
                    ? product.getBaseUnit().getName()
                    : bulkPacks.findByProductId(product.getId()).stream()
                            .map(ProductBulkPack::getUnit)
                            .filter(u -> u.getId().equals(unitId))
                            .findFirst()
                            .map(com.erp.modules.products.domain.entity.UnitOfMeasure::getName)
                            .orElse(null);
            return new BelowCostItemDto(product.getId(), product.getUid(), product.getName(),
                    unitName, offerPrice.setScale(2, RoundingMode.HALF_UP));
        }
        return null;
    }

    /** What one unit sells for under the offer, in the price's VAT basis. */
    private static BigDecimal offerUnitPrice(Promotion offer, BigDecimal list) {
        BigDecimal value = offer.getEffectValue();
        BigDecimal result = switch (offer.getEffect()) {
            case PERCENT_DISCOUNT -> list.subtract(list.multiply(value).divide(HUNDRED));
            case AMOUNT_DISCOUNT -> list.subtract(value);
            case OVERRIDE_PRICE -> list.min(value);
            // The average over a full set.
            case BUY_X_GET_Y -> list.subtract(list.multiply(value).divide(HUNDRED)
                    .multiply(offer.getGetQty())
                    .divide(offer.getBuyQty().add(offer.getGetQty()), 4, RoundingMode.HALF_UP));
            case N_FOR_PRICE -> list.min(value.divide(offer.getBuyQty(), 4, RoundingMode.HALF_UP));
        };
        return result.max(BigDecimal.ZERO);
    }

    private List<Product> covered(Promotion offer) {
        Long companyId = offer.getCompanyId();
        if (offer.getTarget() == PromotionTarget.ALL) {
            return products.findByCompanyId(companyId, PageRequest.of(0, MAX_SCANNED)).getContent();
        }
        List<Long> ids = switch (offer.getTarget()) {
            case PRODUCT -> List.of(offer.getTargetProductId());
            case PRODUCTS -> List.copyOf(offer.getProductIds());
            case CATEGORY -> products.findIdsByCategory(companyId, offer.getTargetCategory());
            case ALL -> List.of();
        };
        return ids.stream()
                .limit(MAX_SCANNED)
                .flatMap(id -> products.findByCompanyIdAndId(companyId, id).stream())
                .toList();
    }

    private BigDecimal factorOf(Product product, Long unitId) {
        if (product.getBaseUnit().getId().equals(unitId)) {
            return BigDecimal.ONE;
        }
        return bulkPacks.findByProductId(product.getId()).stream()
                .filter(pack -> pack.getUnit().getId().equals(unitId))
                .map(ProductBulkPack::getFactorToBase)
                .findFirst()
                .orElse(null);
    }
}
