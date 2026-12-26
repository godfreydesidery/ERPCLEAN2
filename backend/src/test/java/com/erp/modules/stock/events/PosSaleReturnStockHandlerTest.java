package com.erp.modules.stock.events;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.stock.domain.entity.StockMovement;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.repository.StockMovementRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.service.InventoryGlPoster;
import com.erp.modules.stock.service.InventoryValuationService;
import com.erp.modules.stock.service.LocationResolver;
import com.erp.modules.stock.service.RecipeExplosionResolver;
import com.erp.modules.stock.service.SoldSerialStockWriter;
import com.erp.modules.stock.service.StockPostingService;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.IdempotencyGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ADR-0080: where the goods of a till return go, for a kit and for events queued before it. */
class PosSaleReturnStockHandlerTest {

    private static final String EVENT = "01KVJT7VQE37PWZ9RY687BZ84Z";
    private static final Long SHELF = 10L;
    private static final Long QUARANTINE = 11L;

    private final StockPostingService posting = mock(StockPostingService.class);
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final ProductService products = mock(ProductService.class);
    private final RecipeExplosionResolver explosion = mock(RecipeExplosionResolver.class);
    private final InventoryValuationService valuation = mock(InventoryValuationService.class);
    private final LocationResolver locations = mock(LocationResolver.class);
    private final StockOnHandRepository onHands = mock(StockOnHandRepository.class);

    private final PosSaleReturnStockHandler handler = new PosSaleReturnStockHandler(
            mock(IdempotencyGuard.class), posting, movements, products, explosion, valuation,
            mock(InventoryGlPoster.class), new ObjectMapper().findAndRegisterModules(),
            mock(CompanyCalendar.class), locations, onHands,
            mock(SoldSerialStockWriter.class));

    @BeforeEach
    void setUp() {
        ProductDto kit = mock(ProductDto.class);
        when(products.getByUid("KIT")).thenReturn(kit);
        when(explosion.hasIssueRecipe(eq("KIT"), any(Boolean.class))).thenReturn(true);
        when(explosion.explodeWithoutYield(eq("KIT"), any())).thenReturn(List.of(
                new RecipeExplosionResolver.ExplosionLine(100L, new BigDecimal("2"))));
        StockMovement issue = mock(StockMovement.class);
        when(issue.getProductId()).thenReturn(100L);
        when(issue.getQuantity()).thenReturn(new BigDecimal("-2"));
        when(issue.getValueAmount()).thenReturn(new BigDecimal("600"));
        when(movements.findBySourceDocumentUidAndMovementType("INV", MovementType.SALE_ISSUE))
                .thenReturn(List.of(issue));
        when(locations.defaultLocationId(1L, 2L)).thenReturn(SHELF);
        when(locations.findQuarantineLocationId(1L, 2L)).thenReturn(Optional.of(QUARANTINE));
        StockOnHand shelf = mock(StockOnHand.class);
        when(shelf.getAvgCost()).thenReturn(new BigDecimal("310"));
        when(onHands.findByCompanyIdAndBranchIdAndLocationIdAndProductId(1L, 2L, SHELF, 100L))
                .thenReturn(Optional.of(shelf));
    }

    private static DomainEvent event(String disposition) {
        DomainEvent e = mock(DomainEvent.class);
        when(e.getUid()).thenReturn(EVENT);
        when(e.getCompanyId()).thenReturn(1L);
        when(e.getBranchId()).thenReturn(2L);
        when(e.getPayload()).thenReturn("""
                {"returnUid":"RET","returnNumber":"PRT-0001","invoiceUid":"INV","companyId":1,
                 "branchId":2,"currency":"TZS","netAmount":1,"vatAmount":0,"grossAmount":1,
                 "lines":[{"productId":5,"productUid":"KIT","qtyReturnedBase":1%s}]}"""
                .formatted(disposition));
        return e;
    }

    @Test
    void aDamagedKit_sendsItsPartsToQuarantine_withTheirValue() {
        handler.handle(event(",\"disposition\":\"DAMAGED\""));

        verify(posting).post(eq(1L), eq(2L), eq(SHELF), eq(100L), eq(new BigDecimal("-2")),
                eq(MovementType.TRANSFER_OUT), eq("01KVJT7VQE37PWZ9RY687Q0000"), any(), eq("RET"),
                isNull(), isNull(), any(), isNull(), eq(new BigDecimal("310")),
                eq(new BigDecimal("-620.0000")));
        verify(posting).post(eq(1L), eq(2L), eq(QUARANTINE), eq(100L), eq(new BigDecimal("2")),
                eq(MovementType.TRANSFER_IN), eq("01KVJT7VQE37PWZ9RY687q0000"), any(), eq("RET"),
                isNull(), isNull(), any(), isNull(), eq(new BigDecimal("310")),
                eq(new BigDecimal("620.0000")));
        verify(valuation).reverseIssue(1L, 2L, 100L, new BigDecimal("600.0000"));
        verify(valuation).transferCost(1L, 2L, SHELF, 2L, QUARANTINE, 100L, new BigDecimal("2"));
    }

    @Test
    void anEventQueuedBeforeTheChange_goesBackOnTheShelf() {
        handler.handle(event(""));

        verify(valuation).reverseIssue(1L, 2L, 100L, new BigDecimal("600.0000"));
        verify(valuation, never()).transferCost(anyLong(), anyLong(), anyLong(), anyLong(), anyLong(),
                anyLong(), any());
        verify(locations, never()).findQuarantineLocationId(any(), any());
    }

    @Test
    void quarantineSwitchedOffMeanwhile_failsTheEvent_ratherThanSellingBrokenGoods() {
        when(locations.findQuarantineLocationId(1L, 2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> handler.handle(event(",\"disposition\":\"DAMAGED\"")))
                .isInstanceOf(IllegalStateException.class);
    }
}
