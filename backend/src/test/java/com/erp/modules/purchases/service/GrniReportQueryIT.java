package com.erp.modules.purchases.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptDto;
import com.erp.modules.purchases.domain.dto.GrniReportDto;
import com.erp.modules.purchases.domain.dto.GrniRowDto;
import com.erp.modules.purchases.domain.dto.PurchaseOrderDto;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link GrniReportQuery} (B-15 / F-18) against real Postgres.
 *
 * <pre>
 *   GR1  Alpha  X 10 @ 100   billed 6 (APPROVED)            -> 4 unbilled, 400
 *   GR2  Beta   Y  5 @  40   billed 5 (MATCHED) + DRAFT 5   -> fully billed, not listed
 *   GR3  Alpha  Y  4 @  50   not billed                     -> 4 unbilled, 200
 *   GR4  Alpha  X  2 @ 100   VOIDED                         -> not listed
 * </pre>
 */
class GrniReportQueryIT extends PurchaseReportFixture {

    @Autowired private GrniReportQuery query;

    @BeforeEach
    void seed() {
        ProductDto x = product("GRNI X");
        ProductDto y = product("GRNI Y");
        LocalDate billDay = LocalDate.of(2026, 3, 28);

        PurchaseOrderDto po1 = placeOrder(supplier1, "TZS", new Object[] {x.uid(), "10", "100"});
        GoodsReceiptDto gr1 = receive(po1, 0, "10");
        setReceivedAt(gr1, LocalDate.of(2026, 3, 5));
        bill(supplier1, branchA, gr1, "6", "100", billDay, "0", "APPROVED");

        PurchaseOrderDto po2 = placeOrder(supplier2, "TZS", new Object[] {y.uid(), "5", "40"});
        GoodsReceiptDto gr2 = receive(po2, 0, "5");
        setReceivedAt(gr2, LocalDate.of(2026, 3, 6));
        bill(supplier2, branchA, gr2, "5", "40", billDay, "0", "MATCHED");
        bill(supplier2, branchA, gr2, "5", "40", billDay, "0", "DRAFT");

        PurchaseOrderDto po3 = placeOrder(supplier1, "TZS", new Object[] {y.uid(), "4", "50"});
        GoodsReceiptDto gr3 = receive(po3, 0, "4");
        setReceivedAt(gr3, LocalDate.of(2026, 3, 7));

        PurchaseOrderDto po4 = placeOrder(supplier1, "TZS", new Object[] {x.uid(), "2", "100"});
        GoodsReceiptDto gr4 = receive(po4, 0, "2");
        voidReceipt(gr4);
    }

    @Test
    void listsWhatIsReceivedButNotBilled_withValues() {
        GrniReportDto r = query.report(company.getId(), null, null, null, null, true);

        assertThat(r.rows()).hasSize(2);
        GrniRowDto first = r.rows().get(0);
        assertThat(first.receivedQty()).isEqualByComparingTo("10");
        assertThat(first.billedQty()).isEqualByComparingTo("6");
        assertThat(first.unbilledQty()).isEqualByComparingTo("4");
        assertThat(first.unbilledValue()).isEqualByComparingTo("400");
        assertThat(r.rows().get(1).billedQty()).isZero();
        assertThat(r.unbilledValue()).isEqualByComparingTo("600");
        assertThat(r.receipts()).isEqualTo(2);
    }

    @Test
    void withoutTheValuePermission_everyValueIsHidden() {
        GrniReportDto r = query.report(company.getId(), null, null, null, null, false);

        assertThat(r.valuesShown()).isFalse();
        assertThat(r.unbilledValue()).isNull();
        assertThat(r.rows()).allSatisfy(row -> {
            assertThat(row.unitCost()).isNull();
            assertThat(row.unbilledValue()).isNull();
        });
    }

    @Test
    void theSupplierAndDateFiltersNarrowIt() {
        GrniReportDto beta = query.report(company.getId(), null, null, null, supplier2.uid(), true);
        assertThat(beta.rows()).isEmpty();

        GrniReportDto late = query.report(company.getId(), LocalDate.of(2026, 3, 6),
                LocalDate.of(2026, 3, 31), null, null, true);
        assertThat(late.rows()).singleElement()
                .satisfies(row -> assertThat(row.unbilledValue()).isEqualByComparingTo("200"));
    }
}
