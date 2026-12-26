package com.erp.modules.notifications.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.notifications.service.NotificationNames;
import com.erp.modules.notifications.service.NotificationTrigger;
import com.erp.platform.events.DomainEvent;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Notices carry document numbers and names, in the placeholders of both template catalogues. */
class NotificationHandlerValuesTest {

    private final NotificationDispatcherCore core = mock(NotificationDispatcherCore.class);
    private final NotificationNames names = mock(NotificationNames.class);
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Test
    void goodsReceived_showsTheReceiptNumber() {
        when(names.goodsReceiptNumber(1L, "GR-UID")).thenReturn("GRN-0007");
        new StockReceivedNotificationHandler(core, mapper, names).handle(event("{\"receiptUid\":\"GR-UID\"}"));
        assertThat(values()).containsEntry("documentNo", "GRN-0007").containsEntry("receiptReference", "GRN-0007");
    }

    @Test
    void deliveryConfirmed_showsTheDeliveryNumber() {
        when(names.deliveryNumber(1L, "DN-UID")).thenReturn("DN-0003");
        new DeliveryConfirmedNotificationHandler(core, mapper, names).handle(event("{\"deliveryUid\":\"DN-UID\"}"));
        assertThat(values()).containsEntry("documentNo", "DN-0003").containsEntry("deliveryReference", "DN-0003");
    }

    @Test
    void approval_showsTypeNumberAndPerson_notCodesAndIds() {
        when(names.approvalDocumentNumber(1L, "PURCHASE_ORDER", "PO-UID")).thenReturn("PO-0012");
        when(names.user(9L)).thenReturn("Asha");
        new ApprovalSubmittedNotificationHandler(core, mapper, names).handle(event(
                "{\"requestUid\":\"R1\",\"documentType\":\"PURCHASE_ORDER\",\"documentUid\":\"PO-UID\",\"submittedByUserId\":9}"));
        assertThat(values()).containsEntry("documentType", "Purchase order")
                .containsEntry("documentUid", "PO-0012").containsEntry("submittedBy", "Asha");
    }

    private static DomainEvent event(String payload) {
        DomainEvent e = mock(DomainEvent.class);
        when(e.getPayload()).thenReturn(payload);
        when(e.getCompanyId()).thenReturn(1L);
        when(e.getBranchId()).thenReturn(2L);
        when(e.getUid()).thenReturn("EV1");
        return e;
    }

    private Map<String, String> values() {
        ArgumentCaptor<NotificationTrigger> captor = ArgumentCaptor.forClass(NotificationTrigger.class);
        verify(core).dispatch(any(), any(), captor.capture());
        return captor.getValue().templateValues();
    }
}
