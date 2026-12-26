package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.service.StepUpAuthService;
import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.repository.ProductBulkPackRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.products.service.BranchMenuService;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantOrderLine;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.repository.ModifierGroupRepository;
import com.erp.modules.sales.repository.ModifierOptionRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PrepStationCategoryRepository;
import com.erp.modules.sales.repository.PrepStationRepository;
import com.erp.modules.sales.repository.ProductModifierGroupRepository;
import com.erp.modules.sales.repository.RestaurantOrderLineRepository;
import com.erp.modules.sales.repository.RestaurantOrderRepository;
import com.erp.modules.sales.repository.RestaurantReservationRepository;
import com.erp.modules.sales.repository.RestaurantTableRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.PermissionResolver;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * RST-G19: taking an unsent item off a restaurant order, or cutting its quantity, needs no
 * approval — but it must leave an audit trace (item, quantity, price, order, billed or not).
 */
class RestaurantUnsentLineAuditTest {

    private static final long COMPANY = 1L;
    private static final long BRANCH = 2L;
    private static final long PRODUCT = 30L;
    private static final long UNIT = 40L;

    private final RestaurantOrderRepository orders = mock(RestaurantOrderRepository.class);
    private final RestaurantOrderLineRepository lines = mock(RestaurantOrderLineRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final RestaurantBillCalculator calculator = mock(RestaurantBillCalculator.class);
    private final RestaurantScope scope = mock(RestaurantScope.class);
    private final AuditService audit = mock(AuditService.class);

    private RestaurantOrderServiceImpl service;
    private RestaurantOrder order;
    private RestaurantOrderLine line;

    @BeforeEach
    void setUp() {
        service = new RestaurantOrderServiceImpl(orders, lines, mock(RestaurantTableRepository.class),
                mock(PrepStationRepository.class), mock(PrepStationCategoryRepository.class), products,
                mock(UnitOfMeasureRepository.class), mock(ProductBulkPackRepository.class),
                mock(CustomerRepository.class), mock(PosSessionRepository.class),
                mock(PosSaleService.class), mock(SalesInvoiceService.class), calculator,
                mock(SalesDepthNumberGenerator.class), scope, mock(PermissionResolver.class),
                mock(StepUpAuthService.class), mock(AppUserRepository.class),
                mock(UserLookupService.class), audit, mock(ModifierGroupRepository.class),
                mock(ModifierOptionRepository.class), mock(ProductModifierGroupRepository.class),
                mock(CompanyCalendar.class), mock(BranchMenuService.class),
                mock(RestaurantCharges.class),
                mock(RestaurantDeliveryStore.class), mock(RestaurantReservationRepository.class));
        service.setSoldOut(mock(SoldOutService.class));
        service.setDeposits(mock(RestaurantDepositLedger.class));

        order = new RestaurantOrder(COMPANY, BRANCH, "RO-0007", RestaurantOrderType.TAKEAWAY, null, 5L);
        ReflectionTestUtils.setField(order, "id", 100L);
        ReflectionTestUtils.setField(order, "uid", "ORDER");
        line = new RestaurantOrderLine(order, 1, PRODUCT, UNIT, new BigDecimal("3"), null, 5L);
        ReflectionTestUtils.setField(line, "id", 200L);
        ReflectionTestUtils.setField(line, "uid", "LINE");

        Product product = mock(Product.class);
        when(product.getName()).thenReturn("Chips Mayai");
        when(product.getCode()).thenReturn("CM-1");

        when(scope.companyId()).thenReturn(COMPANY);
        when(scope.actorId()).thenReturn(5L);
        when(orders.findByCompanyIdAndUidForUpdate(COMPANY, "ORDER")).thenReturn(Optional.of(order));
        when(lines.findByRestaurantOrderIdAndUid(100L, "LINE")).thenReturn(Optional.of(line));
        when(lines.findByRestaurantOrderIdOrderByLineNoAsc(100L)).thenReturn(List.of(line));
        when(lines.findByRestaurantOrderIdInOrderByLineNoAsc(any())).thenReturn(List.of());
        when(products.findByCompanyIdAndId(eq(COMPANY), anyLong())).thenReturn(Optional.of(product));
        when(calculator.listUnitPriceOrNull(COMPANY, BRANCH, PRODUCT, UNIT))
                .thenReturn(new BigDecimal("6000.0000"));
    }

    private AuditEvent recorded() {
        var captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(captor.capture());
        return captor.getValue();
    }

    @Test
    void removingAnUnsentItemFromABilledOrder_isAudited_withTheItemAndTheBill() {
        order.markBilled(new BigDecimal("18000"), java.time.Instant.now());

        service.deleteLine("ORDER", "LINE");

        AuditEvent e = recorded();
        assertThat(e.action()).isEqualTo(AuditActions.RESTAURANT_ORDER_LINE_REMOVE);
        assertThat(e.targetUid()).isEqualTo("ORDER");
        assertThat(e.detail())
                .containsEntry("outcome", "REMOVED")
                .containsEntry("orderNumber", "RO-0007")
                .containsEntry("lineUid", "LINE")
                .containsEntry("productName", "Chips Mayai")
                .containsEntry("productCode", "CM-1")
                .containsEntry("quantity", "3")
                .containsEntry("unitPrice", "6000.0000")
                .containsEntry("wasBilled", "true")
                .containsEntry("billPrintCount", "1")
                .containsEntry("addOnsRemoved", "0");
        // The behaviour itself is unchanged: the row goes and the bill is reopened.
        verify(lines).delete(line);
        assertThat(order.getStatus()).isEqualTo(RestaurantOrderStatus.OPEN);
    }

    @Test
    void anUnpricedItem_isStillRemoved_andAuditedWithABlankPrice() {
        when(calculator.listUnitPriceOrNull(COMPANY, BRANCH, PRODUCT, UNIT)).thenReturn(null);

        service.deleteLine("ORDER", "LINE");

        assertThat(recorded().detail())
                .containsEntry("unitPrice", "")
                .containsEntry("wasBilled", "false");
    }

    @Test
    void cuttingAnUnsentQuantity_isAudited_oldToNew() {
        service.updateLine("ORDER", "LINE",
                new UpdateRestaurantOrderLineRequest(new BigDecimal("1"), null));

        AuditEvent e = recorded();
        assertThat(e.action()).isEqualTo(AuditActions.RESTAURANT_ORDER_LINE_REDUCE);
        assertThat(e.detail())
                .containsEntry("outcome", "QUANTITY_REDUCED")
                .containsEntry("quantityBefore", "3")
                .containsEntry("quantityAfter", "1")
                .containsEntry("productName", "Chips Mayai");
        assertThat(line.getQuantity()).isEqualByComparingTo("1");
    }

    @Test
    void raisingAQuantity_orLeavingItAlone_writesNoAudit() {
        service.updateLine("ORDER", "LINE",
                new UpdateRestaurantOrderLineRequest(new BigDecimal("5"), "no salt"));
        service.updateLine("ORDER", "LINE",
                new UpdateRestaurantOrderLineRequest(new BigDecimal("5"), null));

        verify(audit, never()).record(any());
    }
}
