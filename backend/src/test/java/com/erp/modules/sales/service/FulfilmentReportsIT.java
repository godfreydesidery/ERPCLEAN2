package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.dto.DeliveredNotInvoicedDto;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The order-fulfilment lists against real Postgres.
 *
 * <pre>
 *   SO-1 (own branch, CONFIRMED)  line 1: 10 ordered, 6 delivered on DN-1, 2 of them invoiced
 *                                 line 2:  5 ordered, 5 delivered on DN-1, all invoiced
 *   SO-2 (other branch)           line 1:  3 ordered, 3 delivered on DN-2, none invoiced
 * </pre>
 */
class FulfilmentReportsIT extends ReportQueryTestBase {

    @Autowired protected DeliveredNotInvoicedQuery deliveredNotInvoiced;

    protected long unit;
    protected long widget;
    protected long gadget;
    protected long customer;
    protected long so1;
    protected long so2;

    @BeforeEach
    void seedOrdersAndDeliveries() {
        long companyId = company.getId();
        unit = seed.unit(companyId, "PCS");
        widget = seed.product(companyId, unit, "W1", "Widget", null);
        gadget = seed.product(companyId, unit, "G1", "Gadget", null);
        customer = seed.customer(companyId, "C1", "Duka la Mama");

        so1 = order(ownBranch.getId(), "SO-1", "CONFIRMED", today().minusDays(10));
        long so1l1 = orderLine(so1, ownBranch.getId(), 1, widget, "10", "6");
        long so1l2 = orderLine(so1, ownBranch.getId(), 2, gadget, "5", "5");
        long dn1 = delivery(so1, ownBranch.getId(), "DN-1", today().minusDays(4));
        deliveryLine(dn1, so1l1, ownBranch.getId(), 1, widget, "6", "2");
        deliveryLine(dn1, so1l2, ownBranch.getId(), 2, gadget, "5", "5");

        so2 = order(otherBranch.getId(), "SO-2", "FULFILLED", today().minusDays(3));
        long so2l1 = orderLine(so2, otherBranch.getId(), 1, widget, "3", "3");
        long dn2 = delivery(so2, otherBranch.getId(), "DN-2", today().minusDays(2));
        deliveryLine(dn2, so2l1, otherBranch.getId(), 1, widget, "3", "0");
    }

    @Test
    void deliveredNotInvoiced_listsOnlyTheUnbilledBalance() {
        DeliveredNotInvoicedDto r = deliveredNotInvoiced.report(company.getId(), null, null,
                null, null);

        assertThat(r.rows()).hasSize(2);
        assertThat(r.rows().get(0).deliveryNumber()).isEqualTo("DN-1");
        assertThat(r.rows().get(0).uninvoicedQty()).isEqualByComparingTo("4");
        assertThat(r.rows().get(0).ageDays()).isEqualTo(4);
        assertThat(r.rows().get(1).uninvoicedQty()).isEqualByComparingTo("3");
        assertThat(r.deliveries()).isEqualTo(2);
    }

    @Test
    void deliveredNotInvoiced_branchLimitedCallerSeesOnlyTheirBranch() {
        asClerk();
        DeliveredNotInvoicedDto r = deliveredNotInvoiced.report(company.getId(), null, null,
                null, null);

        assertThat(r.rows()).singleElement()
                .satisfies(row -> assertThat(row.deliveryNumber()).isEqualTo("DN-1"));
    }

    @Test
    void deliveredNotInvoiced_dateFilterUsesTheDeliveryDate() {
        DeliveredNotInvoicedDto r = deliveredNotInvoiced.report(company.getId(),
                today().minusDays(3), today(), null, null);

        assertThat(r.rows()).singleElement()
                .satisfies(row -> assertThat(row.deliveryNumber()).isEqualTo("DN-2"));
    }

    // -------------------------------------------------------------------------

    protected long order(long branchId, String number, String status, LocalDate date) {
        return jdbc.queryForObject("INSERT INTO sales_orders (uid, company_id, branch_id, "
                        + "order_number, status, customer_id, currency, order_date) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'TZS', ?) RETURNING id", Long.class,
                Ulid.next(), company.getId(), branchId, number, status, customer, date);
    }

    protected long orderLine(long orderId, long branchId, int lineNo, long product,
                             String ordered, String fulfilled) {
        return jdbc.queryForObject("INSERT INTO sales_order_lines (uid, sales_order_id, "
                        + "company_id, branch_id, line_no, product_id, product_code, product_name, "
                        + "unit_id, unit_name, qty_ordered, qty_ordered_base, qty_fulfilled_base, "
                        + "list_price_amount, unit_price_amount, vat_status, vat_rate, currency) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'P', 'P', ?, 'PCS', ?, ?, ?, 100, 100, "
                        + "'STANDARD', 0.18, 'TZS') RETURNING id", Long.class,
                Ulid.next(), orderId, company.getId(), branchId, lineNo, product, unit,
                bd(ordered), bd(ordered), bd(fulfilled));
    }

    protected long delivery(long orderId, long branchId, String number, LocalDate date) {
        String orderUid = jdbc.queryForObject("SELECT uid FROM sales_orders WHERE id = ?",
                String.class, orderId);
        return jdbc.queryForObject("INSERT INTO deliveries (uid, company_id, branch_id, "
                        + "delivery_number, sales_order_id, sales_order_uid, customer_id, "
                        + "delivery_date, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'CONFIRMED') "
                        + "RETURNING id", Long.class,
                Ulid.next(), company.getId(), branchId, number, orderId, orderUid, customer, date);
    }

    protected void deliveryLine(long deliveryId, long orderLineId, long branchId, int lineNo,
                                long product, String delivered, String invoiced) {
        String lineUid = jdbc.queryForObject("SELECT uid FROM sales_order_lines WHERE id = ?",
                String.class, orderLineId);
        jdbc.update("INSERT INTO delivery_lines (uid, delivery_id, sales_order_line_id, "
                        + "sales_order_line_uid, company_id, branch_id, line_no, product_id, "
                        + "product_code, product_name, unit_id, unit_name, qty_delivered, "
                        + "qty_delivered_base, qty_invoiced_base, currency) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'P', 'P', ?, 'PCS', ?, ?, ?, 'TZS')",
                Ulid.next(), deliveryId, orderLineId, lineUid, company.getId(), branchId, lineNo,
                product, unit, bd(delivered), bd(delivered), bd(invoiced));
    }

    protected static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
