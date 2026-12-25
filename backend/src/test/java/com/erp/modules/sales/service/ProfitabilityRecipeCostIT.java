package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.dto.ProfitabilityReportDto;
import com.erp.modules.sales.domain.dto.ProfitabilityRowDto;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed.Invoice;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * G-08 / RST-G03: a recipe dish sold at the till is exploded into its ingredients at sale, so its
 * SALE_ISSUE movements are on the ingredients. The Profitability Report grouped cost by the
 * movement's product, so the dish showed cost 0 and a 100% margin. The cost now follows the dish.
 *
 * <pre>
 *   inv1  2 × Chips Mayai (recipe: 0.3 kg potato + 2 eggs)  net 10,000   potato 0.6 = 1,200, eggs 4 = 1,600
 *         1 × Soda (sold as itself)                       net  1,000   soda 700
 *   inv2  1 × Soda                                          net  1,000   soda 700
 * </pre>
 */
class ProfitabilityRecipeCostIT extends ReportQueryTestBase {

    @Autowired private ProfitabilityReportQuery profitability;

    @BeforeEach
    void seedRecipeSale() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        long loc = seed.location(companyId, ownBranch.getId(), "MAIN");
        long dish = seed.product(companyId, unit, "DISH", "Chips Mayai", null);
        long soda = seed.product(companyId, unit, "SODA", "Soda", null);
        long potato = seed.product(companyId, unit, "POTATO", "Potato", null);
        long egg = seed.product(companyId, unit, "EGG", "Egg", null);
        jdbc.update("UPDATE products SET stockable = false WHERE id = ?", dish);
        jdbc.update("INSERT INTO product_components (composed_product_id, component_product_id, "
                + "quantity) VALUES (?, ?, 0.3), (?, ?, 2)", dish, potato, dish, egg);

        long customer = seed.customer(companyId, "C1", "Walk-in");
        long agent = seed.agent(companyId, "A1", "Agent");

        Invoice inv1 = seed.invoice(companyId, ownBranch.getId(), customer, agent, null,
                clerk.getId(), "FINALISED", at(1, 12));
        seed.line(inv1, 1, dish, unit, bd("2"), bd("2"), bd("10000"), bd("0"), bd("0"));
        seed.line(inv1, 2, soda, unit, bd("1"), bd("1"), bd("1000"), bd("0"), bd("0"));
        seed.movement(companyId, ownBranch.getId(), loc, potato, "SALE_ISSUE", bd("-0.6"),
                at(1, 12), bd("2000"), bd("-1200"), inv1.uid());
        seed.movement(companyId, ownBranch.getId(), loc, egg, "SALE_ISSUE", bd("-4"),
                at(1, 12), bd("400"), bd("-1600"), inv1.uid());
        seed.movement(companyId, ownBranch.getId(), loc, soda, "SALE_ISSUE", bd("-1"),
                at(1, 12), bd("700"), bd("-700"), inv1.uid());

        Invoice inv2 = seed.invoice(companyId, ownBranch.getId(), customer, agent, null,
                clerk.getId(), "FINALISED", at(1, 13));
        seed.line(inv2, 1, soda, unit, bd("1"), bd("1"), bd("1000"), bd("0"), bd("0"));
        seed.movement(companyId, ownBranch.getId(), loc, soda, "SALE_ISSUE", bd("-1"),
                at(1, 13), bd("700"), bd("-700"), inv2.uid());

        jdbc.update("UPDATE sales_invoice_lines l SET product_code = p.code FROM products p "
                + "WHERE p.id = l.product_id AND l.company_id = ?", companyId);
    }

    @Test
    void aRecipeDishCarriesItsIngredientsCost_notZero() {
        ProfitabilityReportDto r = profitability.report(company.getId(), today().minusDays(5),
                today(), null);

        ProfitabilityRowDto dish = row(r, "DISH");
        assertThat(dish.costOfSales()).isEqualByComparingTo("2800");
        assertThat(dish.profit()).isEqualByComparingTo("7200");

        // The simple-invoice path and the recipe-invoice path both cost the soda.
        assertThat(row(r, "SODA").costOfSales()).isEqualByComparingTo("1400");

        // Ingredients sold nothing and their cost is on the dish: no double count, no stray row.
        assertThat(r.rows()).noneMatch(x -> "EGG".equals(x.productCode())
                || "POTATO".equals(x.productCode()));
        assertThat(r.totals().costOfSales()).isEqualByComparingTo("4200");
        assertThat(r.totals().rowsWithUnknownCost()).isZero();
    }

    @Test
    void anIngredientCostWithNoRecipeLineToCarryIt_isStillCounted() {
        // The recipe was removed after the sale: the dish no longer explodes, so nothing on inv1
        // claims the potato and egg. Their cost must still reach the totals.
        jdbc.update("DELETE FROM product_components");

        ProfitabilityReportDto r = profitability.report(company.getId(), today().minusDays(5),
                today(), null);

        assertThat(row(r, "EGG").costOfSales()).isEqualByComparingTo("1600");
        assertThat(row(r, "POTATO").costOfSales()).isEqualByComparingTo("1200");
        assertThat(r.totals().costOfSales()).isEqualByComparingTo("4200");
    }

    /**
     * An invoice raised from a sales order's delivery moves no stock of its own: the SALE_ISSUE sits
     * on the delivery (DeliveryIssueStockHandler). Its cost used to read as 0 (100% margin); it now
     * comes from the delivery's movements, and an uncosted delivery issue shows as unknown.
     */
    @Test
    void anInvoiceRaisedFromADelivery_isCostedFromTheDeliverysMovements() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "BOX");
        long loc = seed.location(companyId, ownBranch.getId(), "DEL");
        long widget = seed.product(companyId, unit, "WIDGET", "Widget", null);
        long gadget = seed.product(companyId, unit, "GADGET", "Gadget", null);
        long customer = seed.customer(companyId, "C2", "Account customer");
        long agent = seed.agent(companyId, "A2", "Agent 2");

        Invoice inv = seed.invoice(companyId, ownBranch.getId(), customer, agent, null,
                clerk.getId(), "FINALISED", at(1, 14));
        seed.line(inv, 1, widget, unit, bd("3"), bd("3"), bd("9000"), bd("0"), bd("0"));
        seed.line(inv, 2, gadget, unit, bd("1"), bd("1"), bd("2000"), bd("0"), bd("0"));
        String deliveryUid = com.erp.platform.common.domain.Ulid.next();
        jdbc.update("UPDATE sales_invoices SET origin = 'SALES_ORDER', source_order_uid = ?, "
                + "source_delivery_uid = ? WHERE id = ?",
                com.erp.platform.common.domain.Ulid.next(), deliveryUid, inv.id());
        jdbc.update("UPDATE sales_invoice_lines l SET product_code = p.code FROM products p "
                + "WHERE p.id = l.product_id AND l.invoice_id = ?", inv.id());
        // The stock left on the delivery, not on the invoice.
        seed.movement(companyId, ownBranch.getId(), loc, widget, "SALE_ISSUE", bd("-3"),
                at(1, 10), bd("1500"), bd("-4500"), deliveryUid);
        seed.movement(companyId, ownBranch.getId(), loc, gadget, "SALE_ISSUE", bd("-1"),
                at(1, 10), null, null, deliveryUid);

        ProfitabilityReportDto r = profitability.report(company.getId(), today().minusDays(5),
                today(), null);

        ProfitabilityRowDto widgetRow = row(r, "WIDGET");
        assertThat(widgetRow.costOfSales()).isEqualByComparingTo("4500");
        assertThat(widgetRow.profit()).isEqualByComparingTo("4500");
        // Uncosted delivery issue: unknown, never 0.
        ProfitabilityRowDto gadgetRow = row(r, "GADGET");
        assertThat(gadgetRow.costOfSales()).isNull();
        assertThat(gadgetRow.profit()).isNull();
    }

    private static ProfitabilityRowDto row(ProfitabilityReportDto r, String code) {
        return r.rows().stream().filter(x -> code.equals(x.productCode())).findFirst()
                .orElseThrow(() -> new AssertionError("no row " + code + " in " + r.rows()));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
