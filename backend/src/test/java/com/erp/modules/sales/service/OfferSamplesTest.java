package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.products.domain.dto.OfferRuleDto;
import com.erp.modules.products.domain.dto.SellingPriceQuery;
import com.erp.modules.products.domain.dto.UnitPriceQuoteDto;
import com.erp.modules.products.domain.dto.UnitPriceQuoteResult;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.entity.UnitOfMeasure;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.products.domain.enums.PromotionEffect;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.service.OfferService;
import com.erp.modules.products.service.PriceResolutionService;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.repository.SalesSettingsRepository;
import com.erp.platform.common.money.CurrencyMinorUnits;
import com.erp.platform.common.time.CompanyCalendar;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;

/**
 * Runs the worked baskets the web and till builders build from
 * ({@code docs/decisions/0086-offer-samples.json}) through the real applier, price calculator, bill
 * discount and totals.
 */
class OfferSamplesTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Dar_es_Salaam");
    private static final Long UNIT = 100L;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final InvoiceTotalsCalculator totals = new InvoiceTotalsCalculator(JSON);

    @TestFactory
    Stream<DynamicTest> everySampleGivesExactlyItsFigures() throws IOException {
        JsonNode file = JSON.readTree(Path.of("..", "docs", "decisions", "0086-offer-samples.json")
                .toFile());
        List<JsonNode> samples = new ArrayList<>();
        file.get("samples").forEach(samples::add);
        return samples.stream().map(sample -> DynamicTest.dynamicTest(
                sample.get("name").asText(), () -> run(file, sample)));
    }

    @Test
    void applyingTwiceChangesNothing_andATypedDiscountSurvives() {
        SaleOfferApplier applier = applier(Map.of(1L, money("1000")),
                List.of(rule(11, PromotionEffect.PERCENT_DISCOUNT, "10", Set.of(1L))), Map.of(), true);
        SalesInvoice invoice = invoice();
        SalesInvoiceLine line = line(invoice, 1, 1L, money("3"), money("1000"), true);
        line.setLineDiscountAmount(money("100"));
        List<SalesInvoiceLine> lines = List.of(line);

        applier.apply(invoice, lines, Instant.now(), null);
        applier.apply(invoice, lines, Instant.now(), null);

        assertThat(line.getPromotionDiscountAmount()).isEqualByComparingTo("300");
        assertThat(line.getLineDiscountAmount()).isEqualByComparingTo("400");

        applier(Map.of(1L, money("1000")), List.of(), Map.of(), true)
                .apply(invoice, lines, Instant.now(), null);
        assertThat(line.getPromotionId()).isNull();
        assertThat(line.getLineDiscountAmount()).isEqualByComparingTo("100");
    }

    @Test
    void sugarFor500_stillCosts500_andGivesMoreSugar() {
        SaleOfferApplier applier = applier(Map.of(1L, money("3000")),
                List.of(rule(11, PromotionEffect.PERCENT_DISCOUNT, "20", Set.of(1L))), Map.of(), true);
        SalesInvoice invoice = invoice();
        BigDecimal plain = SaleByAmount.quantityFor("Sugar", money("500"), money("3000"), true,
                money("0.18"));
        SalesInvoiceLine line = line(invoice, 1, 1L, plain, money("3000"), true);
        line.setRequestedQuantity(null);
        List<SalesInvoiceLine> lines = List.of(line);

        applier.apply(invoice, lines, Instant.now(), null);
        totals.recompute(invoice, lines);
        assertThat(invoice.getGrossTotalAmount()).isEqualByComparingTo("500");
        assertThat(line.getQuantity()).isGreaterThan(plain);
        BigDecimal withOffer = line.getQuantity();

        applier.apply(invoice, lines, Instant.now(), null);
        totals.recompute(invoice, lines);
        assertThat(line.getQuantity()).isEqualByComparingTo(withOffer);
        assertThat(invoice.getGrossTotalAmount()).isEqualByComparingTo("500");
    }

    /** The lines always add up to the header, and the bill discount is what the bill came down by. */
    @Test
    void randomBaskets_addUp_withAndWithoutVatInThePrice() {
        Random random = new Random(86);
        for (int run = 0; run < 400; run++) {
            boolean inclusive = run % 2 == 0;
            Map<Long, BigDecimal> prices = Map.of(1L, money("333"), 2L, money("1275"), 3L, money("90"));
            List<OfferRuleDto> rules = List.of(
                    rule(11, PromotionEffect.PERCENT_DISCOUNT, "7.5", Set.of(2L)),
                    multi(12, PromotionEffect.BUY_X_GET_Y, "100", 2, 1, Set.of(1L, 3L)),
                    multi(14, PromotionEffect.N_FOR_PRICE, "800", 3, null, Set.of(1L)));
            SaleOfferApplier applier = applier(prices, rules, Map.of(), inclusive);
            SalesInvoice invoice = invoice();
            List<SalesInvoiceLine> lines = new ArrayList<>();
            for (int i = 0; i < 1 + random.nextInt(5); i++) {
                long product = 1 + random.nextInt(3);
                lines.add(line(invoice, i + 1, product, BigDecimal.valueOf(1 + random.nextInt(7)),
                        prices.get(product), inclusive));
            }
            applier.apply(invoice, lines, Instant.now(), null);
            totals.recompute(invoice, lines);
            BigDecimal before = invoice.getGrossTotalAmount();
            BigDecimal percent = BigDecimal.valueOf(1 + random.nextInt(40));
            BillDiscount.apply(invoice, lines,
                    BillDiscount.shares(lines, percent, null, 0), totals, 0);

            BigDecimal sum = lines.stream().map(SalesInvoiceLine::getGrossAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(invoice.getGrossTotalAmount()).isEqualByComparingTo(sum);
            assertThat(invoice.getNetTotalAmount().add(invoice.getVatTotalAmount()))
                    .isEqualByComparingTo(sum);
            assertThat(before.subtract(sum)).isEqualByComparingTo(
                    invoice.getBillDiscountAmount() == null
                            ? BigDecimal.ZERO : invoice.getBillDiscountAmount());
            BigDecimal wanted = before.multiply(percent)
                    .divide(BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP);
            // To the shilling where the price holds VAT; VAT added on top can leave one over.
            assertThat(before.subtract(sum).subtract(wanted).abs())
                    .isLessThanOrEqualTo(inclusive ? BigDecimal.ZERO : BigDecimal.ONE);
            lines.forEach(l -> assertThat(l.getGrossAmount().signum()).isNotNegative());
        }
    }

    private void run(JsonNode file, JsonNode sample) {
        boolean inclusive = sample.get("priceInclusive").asBoolean();
        Map<Long, BigDecimal> prices = new java.util.HashMap<>();
        file.get("products").forEach(p ->
                prices.put(p.get("id").asLong(), p.get("price").decimalValue()));
        List<OfferRuleDto> rules = new ArrayList<>();
        sample.get("offers").forEach(name ->
                rules.add(ruleOf(file.get("offers").get(name.asText()))));
        Map<Long, BigDecimal> tiers = new java.util.HashMap<>();
        if (sample.has("quantityPrices")) {
            sample.get("quantityPrices").forEach(t ->
                    tiers.put(t.get("productId").asLong(), t.get("unitPrice").decimalValue()));
        }
        Instant at = LocalDateTime.parse(sample.get("at").asText()).atZone(ZONE).toInstant();

        SalesInvoice invoice = invoice();
        List<SalesInvoiceLine> lines = new ArrayList<>();
        sample.get("lines").forEach(l -> {
            long product = l.get("productId").asLong();
            lines.add(line(invoice, lines.size() + 1, product, l.get("quantity").decimalValue(),
                    prices.get(product), inclusive));
        });

        applier(prices, rules, tiers, inclusive).apply(invoice, lines, at, null);
        totals.recompute(invoice, lines);
        if (sample.has("billDiscount")) {
            JsonNode bill = sample.get("billDiscount");
            BillDiscount.apply(invoice, lines, BillDiscount.shares(lines,
                    bill.has("percent") ? bill.get("percent").decimalValue() : null,
                    bill.has("amount") ? bill.get("amount").decimalValue() : null, 0), totals, 0);
        }

        JsonNode expected = sample.get("expected");
        for (int i = 0; i < lines.size(); i++) {
            SalesInvoiceLine line = lines.get(i);
            JsonNode want = expected.get("lines").get(i);
            assertThat(line.getPromotionId()).as("offer on line %d", i + 1).isEqualTo(
                    want.get("offerId").isNull() ? null : want.get("offerId").asLong());
            assertMoney(line.getUnitPriceAmount(), want, "unitPrice");
            assertMoney(line.getPromotionDiscountAmount(), want, "offerDiscount");
            assertMoney(line.getLineDiscountAmount(), want, "lineDiscount");
            assertMoney(line.getNetAmount(), want, "net");
            assertMoney(line.getVatAmount(), want, "vat");
            assertMoney(line.getGrossAmount(), want, "gross");
        }
        BigDecimal saving = lines.stream().map(l -> SaleOfferApplier.offerSaving(l, 0))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertMoney(saving, expected, "offerSaving");
        assertMoney(invoice.getBillDiscountAmount(), expected, "billDiscountAmount");
        assertMoney(invoice.getNetTotalAmount(), expected, "net");
        assertMoney(invoice.getVatTotalAmount(), expected, "vat");
        assertMoney(invoice.getGrossTotalAmount(), expected, "gross");
    }

    private static void assertMoney(BigDecimal actual, JsonNode want, String field) {
        assertThat(actual == null ? BigDecimal.ZERO : actual).as(field)
                .isEqualByComparingTo(want.get(field).decimalValue());
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    private static SalesInvoice invoice() {
        return new SalesInvoice(1L, 2L, 3L, 4L, "TZS", 5L);
    }

    private static SalesInvoiceLine line(SalesInvoice invoice, int no, long product,
                                         BigDecimal quantity, BigDecimal price, boolean inclusive) {
        SalesInvoiceLine line = new SalesInvoiceLine(invoice, (short) no, product, "P" + product,
                "Item " + product, UNIT, "Piece", quantity, quantity, price, price,
                VatStatus.STANDARD, money("0.18"), 5L);
        line.setPriceInclusive(inclusive);
        line.setPriceSource(PriceSource.LIST_PRICE);
        line.setRequestedQuantity(quantity);
        return line;
    }

    private static SaleOfferApplier applier(Map<Long, BigDecimal> prices, List<OfferRuleDto> rules,
                                            Map<Long, BigDecimal> tiers, boolean inclusive) {
        OfferService offers = mock(OfferService.class);
        when(offers.offersFor(any())).thenReturn(rules);
        PriceResolutionService resolver = mock(PriceResolutionService.class);
        when(resolver.findSellingPriceQuote(any())).thenAnswer(call -> {
            SellingPriceQuery query = call.getArgument(0);
            return UnitPriceQuoteResult.resolved(new UnitPriceQuoteDto(prices.get(query.productId()),
                    "TZS", inclusive, PriceSource.LIST_PRICE, "LIST", "List"));
        });
        when(resolver.findQuantityPrice(any(), any(), any())).thenAnswer(call -> {
            SellingPriceQuery query = call.getArgument(0);
            return Optional.ofNullable(tiers.get(query.productId()));
        });
        ProductRepository products = mock(ProductRepository.class);
        when(products.findByCompanyIdAndId(any(), any())).thenAnswer(call -> {
            UnitOfMeasure unit = mock(UnitOfMeasure.class);
            when(unit.getId()).thenReturn(UNIT);
            Product product = mock(Product.class);
            when(product.getBaseUnit()).thenReturn(unit);
            return Optional.of(product);
        });
        return new SaleOfferApplier(mock(SalesSettingsRepository.class), offers, resolver,
                mock(PriceListRepository.class), products, mock(CustomerRepository.class),
                CompanyCalendar.fixed(ZONE, Clock.systemUTC()), CurrencyMinorUnits.FALLBACK);
    }

    private static OfferRuleDto ruleOf(JsonNode offer) {
        Set<Long> ids = new LinkedHashSet<>();
        offer.get("productIds").forEach(id -> ids.add(id.asLong()));
        PromotionEffect effect = PromotionEffect.valueOf(offer.get("effect").asText());
        return new OfferRuleDto(offer.get("id").asLong(), "U" + offer.get("id").asText(), "Offer",
                effect, offer.get("effectValue").decimalValue(), 0,
                offer.has("buyQty") ? offer.get("buyQty").decimalValue() : null,
                offer.has("getQty") ? offer.get("getQty").decimalValue() : null,
                false, ids, null, effect == PromotionEffect.PERCENT_DISCOUNT,
                offer.has("minThreshold") ? offer.get("minThreshold").decimalValue() : null,
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31),
                offer.has("runDays") ? offer.get("runDays").asInt() : 127,
                offer.has("startTime") ? LocalTime.parse(offer.get("startTime").asText()) : null,
                offer.has("endTime") ? LocalTime.parse(offer.get("endTime").asText()) : null,
                false, false);
    }

    private static OfferRuleDto rule(long id, PromotionEffect effect, String value, Set<Long> ids) {
        return multi(id, effect, value, null, null, ids);
    }

    private static OfferRuleDto multi(long id, PromotionEffect effect, String value, Integer buy,
                                      Integer get, Set<Long> ids) {
        return new OfferRuleDto(id, "U" + id, "Offer", effect, money(value), 0,
                buy == null ? null : BigDecimal.valueOf(buy),
                get == null ? null : BigDecimal.valueOf(get), false, ids, null,
                effect == PromotionEffect.PERCENT_DISCOUNT, null, LocalDate.of(2020, 1, 1),
                LocalDate.of(2099, 12, 31), 127, null, null, false, false);
    }

    @org.junit.jupiter.api.Test
    void theSavingWithVat_keepsTheCurrencysDecimals() {
        var line = org.mockito.Mockito.mock(
                com.erp.modules.sales.domain.entity.SalesInvoiceLine.class);
        org.mockito.Mockito.when(line.getPromotionDiscountAmount())
                .thenReturn(new java.math.BigDecimal("1.25"));
        org.mockito.Mockito.when(line.getVatRate()).thenReturn(new java.math.BigDecimal("0.18"));

        org.assertj.core.api.Assertions.assertThat(SaleOfferApplier.offerSaving(line, 2))
                .isEqualByComparingTo("1.48");
        org.assertj.core.api.Assertions.assertThat(SaleOfferApplier.offerSaving(line, 0))
                .isEqualByComparingTo("1.25");
    }
}
