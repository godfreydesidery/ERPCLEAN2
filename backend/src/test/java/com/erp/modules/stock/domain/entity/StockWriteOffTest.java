package com.erp.modules.stock.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.enums.ClaimStatus;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import com.erp.platform.common.api.ForbiddenException;
import org.junit.jupiter.api.Test;

class StockWriteOffTest {

    private final StockWriteOff doc =
            new StockWriteOff(1L, 2L, 3L, "WRO-0001", WriteOffReason.EXPIRY, null, 10L);

    @Test
    void draftIsSubmitted_thenPostedBySomeoneElse() {
        doc.submit(10L);
        assertThatThrownBy(() -> doc.markPosted(10L, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> doc.reject(10L, null)).isInstanceOf(ForbiddenException.class);

        doc.markPosted(11L, "checked");

        assertThat(doc.getStatus()).isEqualTo(WriteOffStatus.POSTED);
        assertThatThrownBy(() -> doc.markPosted(12L, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> doc.cancel(10L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void onlyADraftIsChangedOrSubmitted_andOnlyASubmittedOneDecided() {
        assertThatThrownBy(() -> doc.markPosted(11L, null)).isInstanceOf(IllegalStateException.class);
        doc.submit(10L);
        assertThatThrownBy(() -> doc.submit(10L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> doc.redraft(2L, 3L, WriteOffReason.DAMAGE, null, 10L))
                .isInstanceOf(IllegalStateException.class);
        doc.cancel(10L);
        assertThatThrownBy(() -> doc.reject(11L, null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aClaimNeedsAPostedDocumentAndASupplier() {
        assertThatThrownBy(() -> doc.claim(5L, ClaimStatus.OPEN, "R1", 10L))
                .isInstanceOf(IllegalStateException.class);
        doc.submit(10L);
        doc.markPosted(11L, null);
        assertThatThrownBy(() -> doc.claim(null, ClaimStatus.OPEN, "R1", 10L))
                .isInstanceOf(IllegalArgumentException.class);

        doc.claim(5L, ClaimStatus.ACCEPTED, "R1", 10L);
        assertThat(doc.getClaimSupplierId()).isEqualTo(5L);
        doc.claim(5L, ClaimStatus.NONE, "R1", 10L);
        assertThat(doc.getClaimSupplierId()).isNull();
        assertThat(doc.getClaimReference()).isNull();
    }

    @Test
    void reasonsBookAsAdjustmentReasons() {
        assertThat(WriteOffReason.EXPIRY.adjustmentReason()).isEqualTo(AdjustmentReason.EXPIRY);
        assertThat(WriteOffReason.DAMAGE.adjustmentReason()).isEqualTo(AdjustmentReason.DAMAGE);
        assertThat(WriteOffReason.RECALL.adjustmentReason()).isEqualTo(AdjustmentReason.OTHER);
        assertThat(WriteOffReason.OTHER.adjustmentReason()).isEqualTo(AdjustmentReason.OTHER);
        assertThat(WriteOffReason.SHRINKAGE.adjustmentReason()).isEqualTo(AdjustmentReason.SHRINKAGE);
    }
}
