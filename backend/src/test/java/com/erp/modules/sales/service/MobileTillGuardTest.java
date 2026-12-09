package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.subscription.domain.enums.AddOn;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** ADR-0074 D-2: who may open and sell on a phone till. */
class MobileTillGuardTest {

    private static final Long COMPANY = 1L;
    private static final Long OWNER = 7L;

    private PosTillRepository tills;
    private SubscriptionGate gate;
    private MobileTillGuard guard;

    @BeforeEach
    void setUp() {
        tills = mock(PosTillRepository.class);
        gate = mock(SubscriptionGate.class);
        guard = new MobileTillGuard(tills, gate);
    }

    private static RequestContext.Principal user(Long id, boolean root) {
        return new RequestContext.Principal(id, "u" + id, root, COMPANY, 1L, null);
    }

    @Test
    void counterTill_isNeverChecked() {
        PosTill counter = new PosTill(COMPANY, 1L, "Till 1", 3L, 1L);
        assertThat(guard.refusal(counter, user(99L, false))).isNull();
        verifyNoInteractions(gate);
    }

    @Test
    void ownerWithAddOn_mayUseIt() {
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(true);
        PosTill mobile = PosTill.mobile(COMPANY, 1L, "Mobile — Asha", 3L, OWNER);
        assertThat(guard.refusal(mobile, user(OWNER, false))).isNull();
    }

    @Test
    void anotherUser_isRefused_evenRoot() {
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(true);
        PosTill mobile = PosTill.mobile(COMPANY, 1L, "Mobile — Asha", 3L, OWNER);
        assertThat(guard.refusal(mobile, user(8L, false)))
                .isEqualTo(MobileTillGuard.Refusal.NOT_YOURS);
        assertThat(guard.refusal(mobile, user(1L, true)))
                .isEqualTo(MobileTillGuard.Refusal.NOT_YOURS);
        assertThat(guard.refusal(mobile, null)).isEqualTo(MobileTillGuard.Refusal.NOT_YOURS);
    }

    @Test
    void ownerWithoutAddOn_isRefused() {
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(false);
        PosTill mobile = PosTill.mobile(COMPANY, 1L, "Mobile — Asha", 3L, OWNER);
        assertThat(guard.refusal(mobile, user(OWNER, false)))
                .isEqualTo(MobileTillGuard.Refusal.NOT_IN_PLAN);
    }

    @Test
    void sessionOnAMobileTill_isCheckedThroughItsTill() {
        when(gate.hasAddOnInCompany(COMPANY, AddOn.MOBILE_POS)).thenReturn(false);
        PosTill mobile = PosTill.mobile(COMPANY, 1L, "Mobile — Asha", 3L, OWNER);
        ReflectionTestUtils.setField(mobile, "id", 50L);
        when(tills.findByCompanyIdAndId(COMPANY, 50L)).thenReturn(Optional.of(mobile));
        PosSession session = new PosSession(COMPANY, 1L, 50L, OWNER, "POS-1", BigDecimal.ZERO, OWNER);
        assertThat(guard.refusal(session, user(OWNER, false)))
                .isEqualTo(MobileTillGuard.Refusal.NOT_IN_PLAN);
    }
}
