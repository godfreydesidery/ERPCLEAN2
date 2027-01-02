package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.AccountType;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The expense accounts behind the simple "Record expense" screen (ADR-0093). A missing one is added
 * to the chart the first time somebody records that expense, in a transaction of its own; no company
 * gets an account it does not use.
 */
@Component
public class ExpenseGlAccounts {

    /** How many codes from the wanted one are tried when a company uses a code for something else. */
    private static final int CODES_TRIED = 10;

    private final ChartOfAccountRepository accounts;
    private final TransactionTemplate      ownTransaction;

    public ExpenseGlAccounts(ChartOfAccountRepository accounts,
                             PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** The uid of the standard expense account {@code code}; empty when it cannot take an expense. */
    public Optional<String> standard(Long companyId, String code) {
        return accounts.findByCompanyIdAndAccountCode(companyId, code)
                .filter(ExpenseGlAccounts::usable).map(ChartOfAccount::getUid);
    }

    /**
     * The uid of the account called {@code name} at {@code code} or just after it, adding it when the
     * company has none. Empty when none of those codes is free.
     */
    public Optional<String> findOrAdd(Long companyId, String code, String name) {
        int first = Integer.parseInt(code);
        for (int i = first; i < first + CODES_TRIED; i++) {
            String tried = String.valueOf(i);
            Optional<ChartOfAccount> there = accounts.findByCompanyIdAndAccountCode(companyId, tried);
            if (there.isEmpty()) {
                there = add(companyId, tried, name);
            }
            Optional<String> uid = there.filter(a -> name.equalsIgnoreCase(a.getName()))
                    .filter(ExpenseGlAccounts::usable).map(ChartOfAccount::getUid);
            if (uid.isPresent()) {
                return uid;
            }
        }
        return Optional.empty();
    }

    private Optional<ChartOfAccount> add(Long companyId, String code, String name) {
        try {
            return Optional.ofNullable(ownTransaction.execute(status -> accounts.save(
                    new ChartOfAccount(companyId, code, name, AccountType.EXPENSE, null))));
        } catch (DataIntegrityViolationException addedByAnotherRequest) {
            return accounts.findByCompanyIdAndAccountCode(companyId, code);
        }
    }

    private static boolean usable(ChartOfAccount a) {
        return a.getAccountType() == AccountType.EXPENSE && a.isActive() && a.isAllowManualPosting()
                && (a.getControlType() == null || !a.getControlType().blocksManualPosting());
    }
}
