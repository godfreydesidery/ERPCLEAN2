package com.erp.modules.sales.domain.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PosSaleRequestTest {

    /** An exchange once lost the offers and the prescription because its copy left them out. */
    @Test
    void withTenders_changesOnlyTheTenders() throws Exception {
        PosSaleRequest sale = new PosSaleRequest("session", 1L, 2L, "TZS",
                List.of(new PosSaleRequest.LineItem(3L, 4L, BigDecimal.ONE, null, null)),
                List.of(), BigDecimal.TEN, "note", true, true, Instant.EPOCH, true, "approver",
                List.of(), BigDecimal.ONE,
                org.mockito.Mockito.mock(SaleDispensingDto.class), 1, new BigDecimal("5"),
                Instant.EPOCH, new BillDiscountRequest(BigDecimal.ONE, null, null, null),
                List.of(Instant.EPOCH));
        List<PosSaleRequest.PosTender> paid = List.of(new PosSaleRequest.PosTender(
                TenderType.CASH, BigDecimal.TEN, null, null, null, null, null));

        PosSaleRequest copy = sale.withTenders(paid);

        for (var part : PosSaleRequest.class.getRecordComponents()) {
            Object before = part.getAccessor().invoke(sale);
            assertThat(before).as(part.getName() + " is set in this test").isNotNull();
            assertThat(part.getAccessor().invoke(copy)).as(part.getName())
                    .isEqualTo(part.getName().equals("tenders") ? paid : before);
        }
    }
}
