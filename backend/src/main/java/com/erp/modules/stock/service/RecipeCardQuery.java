package com.erp.modules.stock.service;

import com.erp.modules.products.domain.dto.ProductComponentDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.service.BomExplosionService;
import com.erp.modules.products.service.PriceResolutionService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.dto.RecipeCardDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The recipe card (ADR-0085 B-3): what one base unit of a dish uses at today's average cost, set
 * against its selling price without VAT. Quantities come from the resolver a sale uses, so the card
 * shows the cost the next sale will book.
 */
@Component
public class RecipeCardQuery {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MONEY_SCALE = 4;

    private final ProductService products;
    private final BomExplosionService boms;
    private final PriceResolutionService prices;
    private final InventoryValuationService valuation;
    private final BranchReadGuard branchGuard;
    private final JdbcTemplate jdbc;

    public RecipeCardQuery(ProductService products, BomExplosionService boms,
                           PriceResolutionService prices, InventoryValuationService valuation,
                           BranchReadGuard branchGuard, JdbcTemplate jdbc) {
        this.products = products;
        this.boms = boms;
        this.prices = prices;
        this.valuation = valuation;
        this.branchGuard = branchGuard;
        this.jdbc = jdbc;
    }

    /** One line of the recipe before it is costed. */
    private record Part(ProductDto product, BigDecimal quantity, BigDecimal yieldPercent,
                        BigDecimal used) {
    }

    /** @param branchUid whose selling price to use; null = the caller's branch */
    @Transactional(readOnly = true)
    public RecipeCardDto card(String productUid, String branchUid) {
        ProductDto dish = products.getByUid(productUid);
        Long companyId = dish.companyId();

        List<String> missing = new ArrayList<>();
        List<RecipeCardDto.Component> components = new ArrayList<>();
        BigDecimal cost = null;
        List<Part> parts = parts(dish);
        for (Part part : parts) {
            // An ingredient not kept in stock costs a sale nothing, so its cost is not known here.
            BigDecimal unitCost = part.product().stockable()
                    ? costOf(companyId, part.product().id()) : null;
            BigDecimal value = unitCost == null ? null
                    : unitCost.multiply(part.used()).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            if (value == null) {
                missing.add(part.product().name());
            } else {
                cost = cost == null ? value : cost.add(value);
            }
            components.add(new RecipeCardDto.Component(part.product().uid(), part.product().name(),
                    part.product().baseUnitName(), part.quantity(), part.yieldPercent(),
                    part.used(), unitCost, value));
        }
        if (parts.isEmpty()) {
            cost = dish.stockable() ? costOf(companyId, dish.id()) : null;
            if (cost == null) {
                missing.add(dish.name());
            }
        }

        Long branchId = branchId(companyId, branchUid);
        UnitPriceQuoteDto price = quote(dish, branchId, false);
        UnitPriceQuoteDto net = quote(dish, branchId, true);
        BigDecimal netPrice = net == null ? null : net.amount();
        return new RecipeCardDto(dish.uid(), dish.name(), price == null ? null : price.amount(),
                price == null ? null : price.currency(), netPrice, cost,
                netPrice == null || cost == null ? null : netPrice.subtract(cost),
                netPrice == null || cost == null || netPrice.signum() == 0 ? null
                        : cost.multiply(HUNDRED).divide(netPrice, 2, RoundingMode.HALF_UP),
                components, missing);
    }

    /** Same choice as {@link RecipeExplosionResolver#explode}: an active BOM wins. */
    private List<Part> parts(ProductDto dish) {
        List<Part> parts = new ArrayList<>();
        if (boms.hasActiveBom(dish.uid())) {
            boms.explodeToLeaves(dish.uid(), BigDecimal.ONE, false).forEach(leaf ->
                    parts.add(new Part(products.getByUid(leaf.componentProductUid()),
                            leaf.totalQuantity(), HUNDRED, leaf.totalQuantity())));
            return parts;
        }
        for (ProductComponentDto c : products.listComponents(dish.uid())) {
            parts.add(new Part(products.getByUid(c.componentProductUid()), c.quantity(),
                    c.yieldPercent(),
                    RecipeExplosionResolver.usedQuantity(c.quantity(), c.yieldPercent())));
        }
        return parts;
    }

    private BigDecimal costOf(Long companyId, Long productId) {
        BigDecimal avg = valuation.currentAvgCost(companyId, productId);
        return avg == null || avg.signum() <= 0 ? null : avg;
    }

    private UnitPriceQuoteDto quote(ProductDto dish, Long branchId, boolean withoutVat) {
        return prices.findSellingPriceQuote(new SellingPriceQuery(dish.companyId(), dish.id(),
                        unitId(dish), null, null, null, null, null, branchId, withoutVat))
                .quote().orElse(null);
    }

    private Long unitId(ProductDto dish) {
        return jdbc.queryForObject("SELECT base_unit_id FROM products WHERE company_id = ? AND id = ?",
                Long.class, dish.companyId(), dish.id());
    }

    private Long branchId(Long companyId, String branchUid) {
        RequestContext.Principal caller = RequestContext.get();
        if (branchUid == null || branchUid.isBlank()) {
            return caller != null && companyId.equals(caller.companyId()) ? caller.branchId() : null;
        }
        List<Map<String, Object>> found = jdbc.queryForList(
                "SELECT id FROM branches WHERE company_id = ? AND uid = ?", companyId,
                branchUid.trim());
        if (found.isEmpty()) {
            throw new NotFoundException("That branch was not found.");
        }
        Long id = ((Number) found.get(0).get("id")).longValue();
        branchGuard.readScope(caller, companyId, id);
        return id;
    }
}
