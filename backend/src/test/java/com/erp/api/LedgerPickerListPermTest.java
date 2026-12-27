package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.platform.security.PermissionChecks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Pageable;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Forms outside the ledger ask for an account or a period (#563 W22). Whoever may use such a form
 * reads that one list, and nothing else of the ledger.
 */
class LedgerPickerListPermTest {

    @ParameterizedTest
    @ValueSource(strings = {"GL.VIEW", "HR.LOAN.MANAGE", "HR.PAYCOMPONENT.MANAGE",
            "FA.CATEGORY.MANAGE", "CASH.ENTRY.RECORD", "CASH.VIEW", "PETTY_CASH.MANAGE",
            "AP.BILL.ENTER"})
    void accountList_isOpenToEveryFormThatAsksForAnAccount(String held) throws Exception {
        assertThat(allowed(accountGate(), held)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GL.VIEW", "FA.DEPRECIATE", "FX.REVALUE"})
    void periodList_isOpenToEveryFormThatAsksForAPeriod(String held) throws Exception {
        assertThat(allowed(periodGate(), held)).isTrue();
    }

    @Test
    void neitherList_isOpenToAnyoneElse() throws Exception {
        for (String other : new String[] {"FA.VIEW", "HR.PAYROLL.VIEW", "POS.SALE.CREATE"}) {
            assertThat(allowed(accountGate(), other)).as(other).isFalse();
            assertThat(allowed(periodGate(), other)).as(other).isFalse();
        }
        assertThat(allowed(accountGate(), "FA.DEPRECIATE")).isFalse();
        assertThat(allowed(periodGate(), "HR.LOAN.MANAGE")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"HR.LOAN.MANAGE", "HR.PAYCOMPONENT.MANAGE", "FA.CATEGORY.MANAGE",
            "FA.DEPRECIATE", "FX.REVALUE"})
    void theRestOfTheLedger_staysClosed(String held) throws Exception {
        assertThat(allowed(gate(FiscalPeriodController.class, "listFiscalYears", Long.class), held))
                .isFalse();
        assertThat(allowed(gate(FiscalPeriodController.class, "getPeriod", String.class), held))
                .isFalse();
        assertThat(allowed(gate(ChartOfAccountController.class, "getByUid", String.class), held))
                .isFalse();
    }

    private static String accountGate() throws Exception {
        return gate(ChartOfAccountController.class, "list", Long.class, String.class, Pageable.class);
    }

    private static String periodGate() throws Exception {
        return gate(FiscalPeriodController.class, "listPeriods", Long.class);
    }

    private static String gate(Class<?> controller, String method, Class<?>... args)
            throws Exception {
        return controller.getMethod(method, args).getAnnotation(PreAuthorize.class).value();
    }

    private static boolean allowed(String gate, String held) {
        PermissionChecks perm = mock(PermissionChecks.class);
        when(perm.has(held)).thenReturn(true);
        when(perm.scoped("U1", "account", held)).thenReturn(true);
        var context = new StandardEvaluationContext();
        context.setBeanResolver((ctx, name) -> perm);
        context.setVariable("uid", "U1");
        return Boolean.TRUE.equals(
                new SpelExpressionParser().parseExpression(gate).getValue(context, Boolean.class));
    }
}
