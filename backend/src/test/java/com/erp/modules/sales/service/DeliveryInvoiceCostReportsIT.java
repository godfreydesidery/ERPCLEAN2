package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.dto.SalesReportDto;
import com.erp.modules.sales.domain.dto.SalesReportRowDto;
import com.erp.modules.sales.domain.enums.SalesSummaryGroupBy;
import com.erp.modules.sales.domain.dto.SalesSummaryReportDto;
import com.erp.modules.sales.domain.dto.SalesSummaryRowDto;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed.Invoice;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * An invoice raised from a sales order's delivery moves no stock itself: the SALE_ISSUE sits on the
 * DELIVERY (source_document_uid = the delivery uid). The Sales Report and Sales Summary joined
 * movements to the invoice uid, so such an invoice showed cost 0 (a 100% margin). Cost now comes
 * from the delivery's movements, scaled to the invoiced share, and an uncosted issue is unknown.
 *
 * <pre>
 *   delivery D1: 4 WIDGET issued at 1,000 each (4,000)  -> invoice A bills 1, invoice B bills 3
 *   delivery D2: 2 GADGET issued, no cost recorded       -> invoice C bills 2
 * </pre>
 * Real {@code sales_orders} / {@code deliveries} / {@code delivery_lines} rows are inserted so the
 * delivered-quantity side of the scaling is the production one.
 */
class DeliveryInvoiceCostReportsIT extends ReportQueryTestBase {

    @Autowired private SalesReportQuery salesReport;
    @Autowired private SalesSummaryReportQuery salesSummary;

    @BeforeEach
    void seedDeliveryInvoices() {
        long companyId = company.getId();
        long branchId = ownBranch.getId();
        long unit = seed.unit(companyId, "BOX");
        long loc = seed.location(companyId, branchId, "DEL");
        long widget = seed.product(companyId, unit, "WIDGET", "Widget", null);
        long gadget = seed.product(companyId, unit, "GADGET", "Gadget", null);
        long d1 = seed.customer(companyId, "D1", "Delta One");
        long d2 = seed.customer(companyId, "D2", "Delta Two");
        long agent = seed.agent(companyId, "A9", "Agent 9");

        String d1Uid = delivery(companyId, branchId, d1, unit, widget, "WIDGET", "Widget", 4);
        String d2Uid = delivery(companyId, branchId, d2, unit, gadget, "GADGET", "Gadget", 2);
        seed.movement(companyId, branchId, loc, widget, "SALE_ISSUE", bd("-4"), at(1, 9),
                bd("1000"), bd("-4000"), d1Uid);
        seed.movement(companyId, branchId, loc, gadget, "SALE_ISSUE", bd("-2"), at(1, 9),
                null, null, d2Uid);

        invoiceFromDelivery(companyId, branchId, d1, agent, unit, widget, 1, "1500", d1Uid, at(1, 12));
        invoiceFromDelivery(companyId, branchId, d1, agent, unit, widget, 3, "4500", d1Uid, at(1, 13));
        invoiceFromDelivery(companyId, branchId, d2, agent, unit, gadget, 2, "3000", d2Uid, at(1, 14));
        jdbc.update("UPDATE sales_invoice_lines l SET product_code = p.code FROM products p "
                + "WHERE p.id = l.product_id AND l.company_id = ?", companyId);
    }

    private String delivery(long companyId, long branchId, long customer, long unit, long product,
                            String code, String name, int qty) {
        String orderUid = Ulid.next();
        long orderId = jdbc.queryForObject("INSERT INTO sales_orders (uid, company_id, branch_id, "
                + "order_number, status, customer_id, currency, order_date) "
                + "VALUES (?, ?, ?, ?, 'FULFILLED', ?, 'TZS', current_date) RETURNING id",
                Long.class, orderUid, companyId, branchId, "SO-" + orderUid.substring(16), customer);
        long lineId = jdbc.queryForObject("INSERT INTO sales_order_lines (uid, sales_order_id, "
                + "company_id, branch_id, line_no, product_id, product_code, product_name, unit_id, "
                + "unit_name, qty_ordered, qty_ordered_base, qty_fulfilled_base, list_price_amount, "
                + "unit_price_amount, vat_status, vat_rate, currency) "
                + "VALUES (?, ?, ?, ?, 1, ?, ?, ?, ?, 'BOX', ?, ?, ?, 1000, 1000, 'EXCLUSIVE', 0, 'TZS') "
                + "RETURNING id", Long.class, Ulid.next(), orderId, companyId, branchId, product,
                code, name, unit, qty, qty, qty);
        String uid = Ulid.next();
        long deliveryId = jdbc.queryForObject("INSERT INTO deliveries (uid, company_id, branch_id, "
                + "delivery_number, sales_order_id, sales_order_uid, status, customer_id, "
                + "delivery_date) VALUES (?, ?, ?, ?, ?, ?, 'CONFIRMED', ?, current_date) RETURNING id",
                Long.class, uid, companyId, branchId, "DN-" + uid.substring(16), orderId, orderUid,
                customer);
        jdbc.update("INSERT INTO delivery_lines (uid, delivery_id, sales_order_line_id, "
                + "sales_order_line_uid, company_id, branch_id, line_no, product_id, product_code, "
                + "product_name, unit_id, unit_name, qty_delivered, qty_delivered_base, currency) "
                + "VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, 'BOX', ?, ?, 'TZS')",
                Ulid.next(), deliveryId, lineId, Ulid.next(), companyId, branchId, product, code,
                name, unit, qty, qty);
        return uid;
    }

    private void invoiceFromDelivery(long companyId, long branchId, long customer, long agent,
                                     long unit, long product, int qty, String net,
                                     String deliveryUid, java.time.OffsetDateTime at) {
        Invoice inv = seed.invoice(companyId, branchId, customer, agent, null, clerk.getId(),
                "FINALISED", at);
        seed.line(inv, 1, product, unit, bd("" + qty), bd("" + qty), bd(net), bd("0"), bd("0"));
        jdbc.update("UPDATE sales_invoices SET origin = 'SALES_ORDER', source_order_uid = ?, "
                + "source_delivery_uid = ? WHERE id = ?", Ulid.next(), deliveryUid, inv.id());
    }

    @Test
    void salesReport_costsDeliveryInvoicesFromTheDelivery_scaledAndNeverZero() {
        SalesReportDto r = salesReport.report(company.getId(), today().minusDays(5), today(),
                null, null, null, null);

        SalesReportRowDto widget = row(r, "WIDGET");
        // 1/4 + 3/4 of the delivery's 4,000: each invoice carries its share, not the whole 4,000.
        assertThat(widget.amount()).isEqualByComparingTo("6000");
        assertThat(widget.margin()).isEqualByComparingTo("2000");
        // Uncosted delivery issue: unknown, never 0 (which would read as a 100% margin).
        assertThat(row(r, "GADGET").margin()).isNull();
    }

    @Test
    void salesSummary_costsDeliveryInvoicesFromTheDelivery_scaledAndNeverZero() {
        SalesSummaryReportDto r = salesSummary.report(company.getId(), today().minusDays(5), today(),
                SalesSummaryGroupBy.CUSTOMER, null);

        SalesSummaryRowDto one = r.rows().stream().filter(x -> "Delta One".equals(x.groupLabel()))
                .findFirst().orElseThrow();
        assertThat(one.costOfSales()).isEqualByComparingTo("4000");
        assertThat(one.margin()).isEqualByComparingTo("2000");
        SalesSummaryRowDto two = r.rows().stream().filter(x -> "Delta Two".equals(x.groupLabel()))
                .findFirst().orElseThrow();
        assertThat(two.costOfSales()).isNull();
        assertThat(two.margin()).isNull();
    }

    private static SalesReportRowDto row(SalesReportDto r, String code) {
        return r.rows().stream().filter(x -> code.equals(x.productCode())).findFirst()
                .orElseThrow(() -> new AssertionError("no row " + code + " in " + r.rows()));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
