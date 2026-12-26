package com.erp.modules.sales.service;

import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitListPriceDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.products.service.PriceResolutionService;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Prices a restaurant order exactly as the POS sale will (ADR-0065 D-7, D-8).
 *
 * <p>The bill must show the figure payment charges, so it is not computed by a second formula. It
 * runs the invoice's own pieces: {@link LinePriceResolver} for each line's price (the customer's
 * contract price, else their list, else the company default) and {@link InvoiceTotalsCalculator}
 * for the VAT and rounding, over throw-away {@link SalesInvoice}/{@link SalesInvoiceLine} objects
 * that are never persisted. Payment still compares the posted invoice with this figure and refuses
 * on any difference, so a drift here can only ever stop a sale, never overcharge one.
 */
@Component
class RestaurantBillCalculator {

    /**
     * One line to price; {@code discount} is in the line's price basis, or null.
     *
     * @param orderedAt when it was ordered, which decides the offers it takes (ADR-0086)
     */
    record Item(Long productId, Long unitId, BigDecimal quantity, BigDecimal discount,
                Instant orderedAt) {
        Item(Long productId, Long unitId, BigDecimal quantity) {
            this(productId, unitId, quantity, null, null);
        }

        Item withDiscount(BigDecimal newDiscount) {
            return new Item(productId, unitId, quantity, newDiscount, orderedAt);
        }
    }

    /**
     * A priced line; {@code gross} is VAT-inclusive, {@code raw} is price × quantity less any offer.
     * {@code offerSaving} includes VAT.
     */
    record PricedLine(Long productId, Long unitId, String productName, String unitName,
                      BigDecimal quantity, BigDecimal unitGross, BigDecimal net, BigDecimal vat,
                      BigDecimal gross, BigDecimal raw, String offerName, BigDecimal offerSaving) {
        PricedLine(Long productId, Long unitId, String productName, String unitName,
                   BigDecimal quantity, BigDecimal unitGross, BigDecimal net, BigDecimal vat,
                   BigDecimal gross, BigDecimal raw) {
            this(productId, unitId, productName, unitName, quantity, unitGross, net, vat, gross, raw,
                    null, BigDecimal.ZERO);
        }
    }

    /** {@code lines} is the food only; the totals include whatever the server added to the bill. */
    record Priced(List<PricedLine> lines, BigDecimal net, BigDecimal vat, BigDecimal gross) {}

    private final PriceResolutionService prices;
    private final InvoiceTotalsCalculator totals;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final CustomerRepository customers;
    private final LineVatPolicy lineVat;
    private final CompanyCalendar calendar;
    private final ProductBulkPackRepository bulkPacks;
    private final SaleOfferApplier offers;

    RestaurantBillCalculator(PriceResolutionService prices, InvoiceTotalsCalculator totals,
                             ProductRepository products, UnitOfMeasureRepository units,
                             CustomerRepository customers, LineVatPolicy lineVat,
                             CompanyCalendar calendar, ProductBulkPackRepository bulkPacks,
                             SaleOfferApplier offers) {
        this.bulkPacks = bulkPacks;
        this.offers    = offers;
        this.prices    = prices;
        this.totals    = totals;
        this.products  = products;
        this.units     = units;
        this.customers = customers;
        this.lineVat = lineVat;
        this.calendar  = calendar;
    }

    /**
     * The list price one unit of an item sells for at this branch (any currency, no customer), for
     * the audit trail only. Uses the resolver's non-throwing path, so an unpriced item yields
     * {@code null} instead of failing — or poisoning — the caller's transaction.
     */
    BigDecimal listUnitPriceOrNull(Long companyId, Long branchId, Long productId, Long unitId) {
        return prices.findSellingPriceQuote(new SellingPriceQuery(companyId, productId, unitId,
                        null, null, null, null, null, branchId))
                .quote().map(UnitPriceQuoteDto::amount).orElse(null);
    }

    /**
     * @param customerId who the sale is for (loaded company-scoped; null prices as a walk-in)
     * @param currency   the sale's currency code
     */
    Priced price(Long companyId, Long branchId, Long customerId, String currency, List<Item> items) {
        return price(companyId, branchId, customerId, currency, items, List.of());
    }

    /**
     * @param extras the service charge and delivery fee (ADR-0085 A-3), each priced as the invoice
     *               prices it: one unit at its amount, VAT included, no price list, no discount
     */
    Priced price(Long companyId, Long branchId, Long customerId, String currency, List<Item> items,
                 List<BillExtra> extras) {
        var invoice = new SalesInvoice(companyId, branchId, customerId, null, currency, null);
        var customer = LinePriceResolver.pricingCustomer(customers, companyId, customerId);
        var businessDate = calendar.today(companyId);
        boolean offersOn = offers.switchedOn(companyId);
        if (offersOn && LineVatPolicy.reliefOf(customer) != null) {
            // So quantity prices are compared without VAT, as the till sale compares them.
            invoice.relieveOfVat(LineVatPolicy.reliefOf(customer), customer.getTaxExemptionRef());
        }

        List<SalesInvoiceLine> lines = new ArrayList<>(items.size());
        List<String> productNames = new ArrayList<>(items.size());
        short lineNo = 0;
        for (Item item : items) {
            Product product = products.findByCompanyIdAndId(companyId, item.productId())
                    .orElseThrow(() -> new NotFoundException("This menu item no longer exists."));
            UnitOfMeasure unit = units.findByCompanyIdAndId(companyId, item.unitId())
                    .orElseThrow(() -> new NotFoundException("This unit no longer exists."));
            UnitListPriceDto price = LinePriceResolver.resolve(prices,
                    LinePriceResolver.query(companyId, product.getId(), unit.getId(), customer,
                            currency, item.quantity(), businessDate, branchId),
                    null);
            LineVatPolicy.LineVat vat = lineVat.of(companyId, product.getVatStatus(),
                    LineVatPolicy.reliefOf(customer));
            var line = new SalesInvoiceLine(invoice, ++lineNo,
                    product.getId(), product.getCode(), product.getName(),
                    unit.getId(), unit.getName(),
                    item.quantity(), inBaseUnits(product, unit.getId(), item.quantity()),
                    price.amount(), price.amount(),
                    vat.status(), vat.rate(), null);
            line.setPriceInclusive(price.vatInclusive());
            line.setPriceSource(price.source());
            line.setRequestedQuantity(item.quantity());
            if (item.discount() != null && item.discount().signum() > 0) {
                line.setLineDiscountAmount(item.discount());
            }
            lines.add(line);
            productNames.add(product.getName());
        }
        int foodLines = lines.size();
        for (BillExtra extra : extras) {
            Product product = products.findByCompanyIdAndId(companyId, extra.productId())
                    .orElseThrow(() -> new NotFoundException(
                            "The item this charge is sold as was not found."));
            LineVatPolicy.LineVat vat = lineVat.of(companyId, product.getVatStatus(),
                    LineVatPolicy.reliefOf(customer));
            var line = new SalesInvoiceLine(invoice, ++lineNo,
                    product.getId(), product.getCode(), product.getName(),
                    product.getBaseUnit().getId(), product.getBaseUnit().getName(),
                    BigDecimal.ONE, BigDecimal.ONE,
                    extra.grossAmount(), extra.grossAmount(),
                    vat.status(), vat.rate(), null);
            line.setPriceInclusive(true);
            line.setPriceSource(extra.kind());
            lines.add(line);
        }

        if (offersOn) {
            offers.apply(invoice, lines, Instant.now(), line -> {
                int index = lines.indexOf(line);
                return index < items.size() ? items.get(index).orderedAt() : null;
            });
        }
        totals.recompute(invoice, lines);

        List<PricedLine> priced = new ArrayList<>(foodLines);
        for (int i = 0; i < foodLines; i++) {
            SalesInvoiceLine l = lines.get(i);
            BigDecimal unitGross = l.getQuantity().signum() == 0
                    ? BigDecimal.ZERO
                    : l.getGrossAmount().divide(l.getQuantity(),
                            l.getGrossAmount().scale(), RoundingMode.HALF_UP);
            priced.add(new PricedLine(l.getProductId(), l.getUnitId(), productNames.get(i),
                    l.getUnitName(), l.getQuantity(), unitGross,
                    l.getNetAmount(), l.getVatAmount(), l.getGrossAmount(),
                    l.getUnitPriceAmount().multiply(l.getQuantity()).subtract(
                            l.getPromotionDiscountAmount() == null
                                    ? BigDecimal.ZERO : l.getPromotionDiscountAmount()),
                    l.getPromotionName(), SaleOfferApplier.offerSaving(l, l.getGrossAmount().scale())));
        }
        return new Priced(priced, invoice.getNetTotalAmount(), invoice.getVatTotalAmount(),
                invoice.getGrossTotalAmount());
    }

    private BigDecimal inBaseUnits(Product product, Long unitId, BigDecimal quantity) {
        if (product.getBaseUnit().getId().equals(unitId)) {
            return quantity;
        }
        return bulkPacks.findByProductId(product.getId()).stream()
                .filter(pack -> pack.getUnit().getId().equals(unitId))
                .findFirst()
                .map(pack -> quantity.multiply(pack.getFactorToBase()))
                .orElse(quantity);
    }
}
