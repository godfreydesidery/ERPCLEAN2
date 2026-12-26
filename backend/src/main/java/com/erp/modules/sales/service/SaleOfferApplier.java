package com.erp.modules.sales.service;

import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.products.domain.dto.OfferContextDto;
import com.erp.modules.products.domain.dto.OfferLineDto;
import com.erp.modules.products.domain.dto.OfferResultDto;
import com.erp.modules.products.domain.dto.OfferRuleDto;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.SoldOfferDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteResult;
import com.erp.modules.products.domain.entity.PriceList;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.service.OfferCalculator;
import com.erp.modules.products.service.OfferService;
import com.erp.modules.products.service.PriceResolutionService;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.platform.common.money.CurrencyMinorUnits;
import com.erp.platform.common.time.CompanyCalendar;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * Puts offers and quantity prices on a document's draft lines (ADR-0086), and takes them off again.
 * The one place that does it: the till quote, the till sale, web invoices and restaurant bills.
 *
 * <p>The unit price stays the list price under an offer; the saving is part of the line discount. A
 * quantity price becomes the unit price. Applying twice gives the same lines.
 */
@Component
public class SaleOfferApplier {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final SalesSettingsRepository settings;
    private final OfferService offers;
    private final PriceResolutionService prices;
    private final PriceListRepository priceLists;
    private final ProductRepository products;
    private final CustomerRepository customers;
    private final CompanyCalendar calendar;
    private final CurrencyMinorUnits minorUnits;

    public SaleOfferApplier(SalesSettingsRepository settings, OfferService offers,
                            PriceResolutionService prices, PriceListRepository priceLists,
                            ProductRepository products, CustomerRepository customers,
                            CompanyCalendar calendar, CurrencyMinorUnits minorUnits) {
        this.settings = settings;
        this.offers = offers;
        this.prices = prices;
        this.priceLists = priceLists;
        this.products = products;
        this.customers = customers;
        this.calendar = calendar;
        this.minorUnits = minorUnits;
    }

    /** Whether the company has turned offers on. Off unless someone set it. */
    public boolean switchedOn(Long companyId) {
        return settings.findByCompanyId(companyId)
                .map(com.erp.modules.sales.domain.entity.SalesSettings::isOffersEnabled)
                .orElse(false);
    }

    /**
     * For a moment in time, which offers were running: two orders with the same answer may share a
     * bill line. Empty when offers are off.
     */
    public Function<Instant, String> runningOffers(Long companyId, Long branchId, Long customerId,
                                                   String currency, Set<Long> productIds,
                                                   Instant earliest) {
        if (!switchedOn(companyId) || productIds.isEmpty()) {
            return at -> "";
        }
        ZoneId zone = calendar.zoneOf(companyId);
        Customer customer = LinePriceResolver.pricingCustomer(customers, companyId, customerId);
        List<OfferRuleDto> rules = offers.offersFor(new OfferContextDto(companyId, branchId,
                customerId, customer == null ? null : customer.getSegment(), currency,
                LocalDate.ofInstant(earliest, zone).minusDays(1), calendar.today(companyId),
                productIds));
        return at -> {
            LocalDateTime local = LocalDateTime.ofInstant(at, zone);
            return rules.stream()
                    .filter(rule -> rule.openAt(local))
                    .map(rule -> rule.uid())
                    .collect(java.util.stream.Collectors.joining(","));
        };
    }

    /**
     * Records on a line the offer an offline till gave. The sale already happened, so the line is
     * posted as sold; the answer says what did not match, or is null.
     *
     * @param quantity what the till handed over (differs from the server's for a sale by amount)
     */
    public String takeTillOffer(SalesInvoice invoice, SalesInvoiceLine line, String offerUid,
                                BigDecimal discount, BigDecimal quantity, Instant soldAt) {
        int scale = minorUnits.of(invoice.getCurrency());
        Long companyId = invoice.getCompanyId();
        if (line.getQuantity().compareTo(quantity) != 0) {
            resize(line, quantity);
        }
        BigDecimal given = discount.min(value(line));
        line.setLineDiscountAmount(given);
        line.setPromotionDiscountAmount(given);
        SoldOfferDto sold = offers.offerAsSold(companyId, invoice.getBranchId(), offerUid,
                line.getProductId(), soldAt).orElse(null);
        if (sold == null) {
            return line.getProductName() + ": sold under an offer that is not known here";
        }
        line.setPromotionId(sold.rule().id());
        line.setPromotionName(sold.rule().name());
        BigDecimal due = dueFor(line, sold, soldAt, scale);
        if (due.subtract(given).abs().compareTo(BigDecimal.ONE) <= 0) {
            return null;
        }
        return line.getProductName() + ": the till took off " + given.toPlainString() + " for "
                + sold.rule().name() + ", it should have been " + due.toPlainString();
    }

    private BigDecimal dueFor(SalesInvoiceLine line, SoldOfferDto sold, Instant soldAt, int scale) {
        if (!sold.stood()) {
            return BigDecimal.ZERO;
        }
        LocalDateTime local = LocalDateTime.ofInstant(soldAt, calendar.zoneOf(line.getCompanyId()));
        boolean baseUnit = products.findByCompanyIdAndId(line.getCompanyId(), line.getProductId())
                .map(p -> p.getBaseUnit().getId().equals(line.getUnitId()))
                .orElse(false);
        OfferLineDto one = new OfferLineDto(0, line.getProductId(), line.getUnitId(), baseUnit,
                line.getQuantity(), line.getUnitPriceAmount(), null, local, true);
        return OfferCalculator.price(List.of(one), List.of(sold.rule()), scale).get(0).discount();
    }

    /** Takes every offer and quantity price off, leaving what the user entered. */
    public void remove(SalesInvoice invoice, List<SalesInvoiceLine> lines) {
        int scale = minorUnits.of(invoice.getCurrency());
        lines.forEach(line -> strip(line, scale));
    }

    /**
     * Re-prices {@code lines} for offers. Totals are not recomputed here.
     *
     * @param at        when the sale is priced
     * @param orderedAt when a line was ordered, where that decides which offers run (restaurant);
     *                  null answers mean {@code at}
     */
    public void apply(SalesInvoice invoice, List<SalesInvoiceLine> lines, Instant at,
                      Function<SalesInvoiceLine, Instant> orderedAt) {
        int scale = minorUnits.of(invoice.getCurrency());
        lines.forEach(line -> strip(line, scale));
        Long companyId = invoice.getCompanyId();
        ZoneId zone = calendar.zoneOf(companyId);
        Customer customer = LinePriceResolver.pricingCustomer(
                customers, companyId, invoice.getCustomerId());

        Map<Long, Product> byId = new HashMap<>();
        Map<Long, BigDecimal> baseQuantities = new HashMap<>();
        for (SalesInvoiceLine line : lines) {
            baseQuantities.merge(line.getProductId(), line.getQtyInBase(), BigDecimal::add);
        }

        List<SalesInvoiceLine> eligible = new ArrayList<>();
        List<OfferLineDto> offerLines = new ArrayList<>();
        Set<Long> productIds = new LinkedHashSet<>();
        LocalDate first = null;
        LocalDate last = null;
        for (SalesInvoiceLine line : lines) {
            if (!mayTakeAnOffer(line)) {
                continue;
            }
            Product product = byId.computeIfAbsent(line.getProductId(), id -> products
                    .findByCompanyIdAndId(companyId, id).orElse(null));
            if (product == null) {
                continue;
            }
            SellingPriceQuery query = queryOf(invoice, line, customer, zone, at);
            UnitPriceQuoteResult quote = prices.findSellingPriceQuote(query);
            if (quote.isResolved() && fromOwnList(companyId, customer, quote)) {
                continue;
            }
            BigDecimal tier = null;
            if (quote.isResolved() && !soldByAmount(line)
                    && quote.price().amount().compareTo(line.getListPriceAmount()) == 0) {
                tier = prices.findQuantityPrice(
                        query, quote.price(), baseQuantities.get(line.getProductId())).orElse(null);
            }
            Instant ordered = orderedAt == null ? null : orderedAt.apply(line);
            LocalDateTime local = LocalDateTime.ofInstant(ordered == null ? at : ordered, zone);
            offerLines.add(new OfferLineDto(eligible.size(), line.getProductId(), line.getUnitId(),
                    line.getUnitId().equals(product.getBaseUnit().getId()), line.getQuantity(),
                    line.getUnitPriceAmount(), tier, local,
                    product.isWeighed() || soldByAmount(line)));
            eligible.add(line);
            productIds.add(line.getProductId());
            first = first == null || local.toLocalDate().isBefore(first) ? local.toLocalDate() : first;
            last = last == null || local.toLocalDate().isAfter(last) ? local.toLocalDate() : last;
        }
        if (eligible.isEmpty()) {
            return;
        }
        List<OfferRuleDto> rules = offers.offersFor(new OfferContextDto(
                companyId, invoice.getBranchId(), invoice.getCustomerId(),
                customer == null ? null : customer.getSegment(),
                invoice.getCurrency().value(), first.minusDays(1), last, productIds));
        for (OfferResultDto result : OfferCalculator.price(offerLines, rules, scale)) {
            SalesInvoiceLine line = eligible.get(result.index());
            if (result.quantityPrice()) {
                line.setUnitPriceAmount(offerLines.get(result.index()).tierUnitPrice());
                line.setPriceSource(PriceSource.TIER);
            } else if (result.offer() != null) {
                put(line, result, scale);
            }
        }
    }

    /**
     * What the offer on a line saves the customer, VAT included, to the currency's decimals
     * ({@code scale}) like the rest of the sale.
     */
    static BigDecimal offerSaving(SalesInvoiceLine line, int scale) {
        BigDecimal saving = line.getPromotionDiscountAmount();
        if (saving == null) {
            return BigDecimal.ZERO;
        }
        return line.isPriceInclusive() ? saving : saving.add(
                saving.multiply(line.getVatRate()).setScale(scale, RoundingMode.HALF_UP));
    }

    /** Service charges, delivery fees, changed prices and a customer's agreed price never do. */
    private static boolean mayTakeAnOffer(SalesInvoiceLine line) {
        PriceSource source = line.getPriceSource();
        return !line.isPriceOverridden()
                && source != PriceSource.CUSTOMER_PRICE
                && (source == null || !source.isBillExtra());
    }

    /**
     * A line sold for a sum of money ("sugar for 500") is marked by having no requested quantity.
     */
    private static boolean soldByAmount(SalesInvoiceLine line) {
        return line.getRequestedQuantity() == null
                && (line.getPriceSource() == null || !line.getPriceSource().isBillExtra());
    }

    private boolean fromOwnList(Long companyId, Customer customer, UnitPriceQuoteResult quote) {
        if (customer == null || customer.getDefaultPriceListId() == null
                || quote.price().priceListUid() == null) {
            return false;
        }
        return priceLists.findByCompanyIdAndId(companyId, customer.getDefaultPriceListId())
                .filter(list -> !list.isDefault())
                .map(PriceList::getUid)
                .filter(quote.price().priceListUid()::equals)
                .isPresent();
    }

    private SellingPriceQuery queryOf(SalesInvoice invoice, SalesInvoiceLine line, Customer customer,
                                      ZoneId zone, Instant at) {
        return LinePriceResolver.vatFree(
                LinePriceResolver.query(invoice.getCompanyId(), line.getProductId(), line.getUnitId(),
                        customer, invoice.getCurrency().value(), line.getQuantity(),
                        LocalDate.ofInstant(at, zone), invoice.getBranchId()),
                invoice.getVatReliefKind() != null);
    }

    private void put(SalesInvoiceLine line, OfferResultDto result, int scale) {
        OfferRuleDto offer = result.offer();
        BigDecimal saving = result.discount();
        line.setPromotionId(offer.id());
        line.setPromotionName(offer.name());
        line.setPromotionDiscountAmount(saving);
        if (soldByAmount(line)) {
            giveMoreForTheMoney(line, saving, scale);
            return;
        }
        BigDecimal left = value(line).subtract(saving).max(BigDecimal.ZERO);
        line.setLineDiscountAmount(saving.add(manualDiscount(line, left, scale)));
    }

    /** The line's own discount, taken on what is left after the offer. */
    private static BigDecimal manualDiscount(SalesInvoiceLine line, BigDecimal left, int scale) {
        BigDecimal percent = line.getLineDiscountPercent();
        if (percent != null && percent.signum() > 0) {
            return left.multiply(percent).divide(HUNDRED, scale, RoundingMode.HALF_UP);
        }
        BigDecimal amount = line.getLineDiscountAmount();
        return amount == null ? BigDecimal.ZERO : amount.min(left);
    }

    /**
     * Sold by amount: the customer still pays the sum asked for and gets more goods. The offer's
     * saving is turned into a lower price per unit, and the difference from list is the discount.
     */
    private void giveMoreForTheMoney(SalesInvoiceLine line, BigDecimal saving, int scale) {
        BigDecimal value = value(line);
        if (saving.signum() <= 0 || saving.compareTo(value) >= 0) {
            return;
        }
        BigDecimal offerPrice = line.getUnitPriceAmount()
                .multiply(value.subtract(saving))
                .divide(value, 6, RoundingMode.HALF_UP);
        BigDecimal asked = gross(line, value.setScale(scale, RoundingMode.HALF_UP), scale);
        BigDecimal quantity = SaleByAmount.quantityFor(line.getProductName(), asked, offerPrice,
                line.isPriceInclusive(), line.getVatRate());
        BigDecimal full = line.getUnitPriceAmount().multiply(quantity)
                .setScale(scale, RoundingMode.HALF_UP);
        BigDecimal paid = offerPrice.multiply(quantity).setScale(scale, RoundingMode.HALF_UP);
        resize(line, quantity);
        line.setPromotionDiscountAmount(full.subtract(paid));
        line.setLineDiscountAmount(full.subtract(paid));
    }

    private static BigDecimal gross(SalesInvoiceLine line, BigDecimal discounted, int scale) {
        return line.isPriceInclusive() ? discounted : discounted.add(
                discounted.multiply(line.getVatRate()).setScale(scale, RoundingMode.HALF_UP));
    }

    private static void resize(SalesInvoiceLine line, BigDecimal quantity) {
        BigDecimal factor = line.getQtyInBase()
                .divide(line.getQuantity(), 6, RoundingMode.HALF_UP);
        line.setQuantity(quantity);
        line.setQtyInBase(quantity.multiply(factor).setScale(6, RoundingMode.HALF_UP));
    }

    /** Takes an offer or a quantity price off a line, leaving what the user entered. */
    private void strip(SalesInvoiceLine line, int scale) {
        if (line.getPriceSource() == PriceSource.TIER) {
            if (!line.isPriceOverridden()) {
                line.setUnitPriceAmount(line.getListPriceAmount());
            }
            line.setPriceSource(PriceSource.LIST_PRICE);
        }
        BigDecimal saving = line.getPromotionDiscountAmount();
        if (saving == null) {
            line.setPromotionId(null);
            line.setPromotionName(null);
            return;
        }
        line.setPromotionId(null);
        line.setPromotionName(null);
        line.setPromotionDiscountAmount(null);
        if (soldByAmount(line)) {
            BigDecimal paid = gross(line, value(line).subtract(saving)
                    .setScale(scale, RoundingMode.HALF_UP), scale);
            resize(line, SaleByAmount.quantityFor(line.getProductName(), paid,
                    line.getUnitPriceAmount(), line.isPriceInclusive(), line.getVatRate()));
            line.setLineDiscountAmount(null);
            return;
        }
        BigDecimal percent = line.getLineDiscountPercent();
        BigDecimal stored = line.getLineDiscountAmount();
        if ((percent != null && percent.signum() > 0) || stored == null) {
            line.setLineDiscountAmount(null);
            return;
        }
        BigDecimal typed = stored.subtract(saving);
        line.setLineDiscountAmount(typed.signum() > 0 ? typed : null);
    }

    private static BigDecimal value(SalesInvoiceLine line) {
        return line.getUnitPriceAmount().multiply(line.getQuantity());
    }
}
