package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.sales.domain.dto.PosExchangeRequest;
import com.erp.platform.security.PermissionChecks;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * ADR-0080: an exchange is a sale AND a return, so it needs the right to sell and one of the two
 * rights a return accepts, each checked against the company of the invoice in the URL.
 */
class PosExchangeControllerPermTest {

    private static final String SELL       = "POS.SALE.CREATE";
    private static final String RETURN     = "POS.SALE.VOID";
    private static final String SUPERVISOR = "SALES.INVOICE.VOID";

    @Test
    void needsTheRightToSell_andOneOfTheReturnRights() throws Exception {
        assertThat(allowed(SELL, RETURN)).as("cashier").isTrue();
        assertThat(allowed(SELL, SUPERVISOR)).as("supervisor who sells").isTrue();

        assertThat(allowed()).isFalse();
        assertThat(allowed(SELL)).as("may sell, may not return").isFalse();
        assertThat(allowed(RETURN, SUPERVISOR)).as("may return, may not sell").isFalse();
    }

    private static boolean allowed(String... held) throws Exception {
        PermissionChecks perm = mock(PermissionChecks.class);
        for (String code : Set.of(held)) {
            when(perm.scoped("INV-1", "invoice", code)).thenReturn(true);
        }
        var context = new StandardEvaluationContext();
        context.setBeanResolver((ctx, name) -> perm);
        context.setVariable("uid", "INV-1");
        String gate = PosExchangeController.class
                .getMethod("exchange", String.class, String.class, PosExchangeRequest.class)
                .getAnnotation(PreAuthorize.class).value();
        return Boolean.TRUE.equals(
                new SpelExpressionParser().parseExpression(gate).getValue(context, Boolean.class));
    }
}
