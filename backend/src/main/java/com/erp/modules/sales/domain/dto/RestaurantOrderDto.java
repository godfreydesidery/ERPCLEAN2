package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A restaurant order with its items (ADR-0065 D-5). Carries no prices: the bill
 * ({@link RestaurantBillDto}) is the priced view, computed by the server.
 *
 * <p>{@code pendingLineCount} is how many items have not been sent to a prep station yet — the
 * till enables Send on it and asks "send first?" before billing.
 */
public record RestaurantOrderDto(
        Long id,
        String uid,
        Long branchId,
        String orderNumber,
        RestaurantOrderType orderType,
        RestaurantOrderStatus status,
        String tableUid,
        String tableName,
        Short guestCount,
        Long customerId,
        Long openedBy,
        String openedByName,
        Instant openedAt,
        Instant billedAt,
        BigDecimal billedTotalAmount,
        Integer billPrintCount,
        Instant paidAt,
        String salesInvoiceUid,
        Instant cancelledAt,
        String cancelReason,
        String notes,
        int pendingLineCount,
        List<RestaurantOrderLineDto> lines,
        /** The waiter holding the order now (ADR-0067): the last transfer's, else the opener. */
        String waiterUid,
        String waiterName,
        /** When it was transferred to them; null while the opener still holds it. */
        Instant waiterSince,
        /** Who is at the table, as typed (a person or a company); null when not given. */
        String customerName,
        /** ADR-0085 A-3: the percentage a live order is charged now; 0 when none, or once closed. */
        BigDecimal serviceChargePercent,
        /** What the paid bill carried; null while the order is live (the quote or bill has it). */
        BigDecimal serviceChargeAmount,
        boolean serviceChargeRemoved,
        BigDecimal deliveryFeeAmount,
        /** A booking deposit that could still be used on this order; 0 when there is none. */
        BigDecimal depositAvailable,
        /** The printed bill less the deposit; null while no bill stands, 0 once closed. */
        BigDecimal amountDue,
        /** Where a DELIVERY order goes and how far it is (ADR-0085); null for any other order. */
        RestaurantDeliveryDto delivery,
        /** ADR-0085 D: opened on a till without internet, and the number that till printed. */
        boolean openedOffline,
        String offlineNumber,
        /** A payment taken without internet is waiting for a manager; pay and cancel are refused. */
        boolean offlinePaymentHeld
) {}
