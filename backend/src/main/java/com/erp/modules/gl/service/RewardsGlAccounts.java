package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.entity.GlConfig;
import com.erp.modules.gl.domain.enums.AccountType;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.repository.GlConfigRepository;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The accounts customer points and gift vouchers post to (ADR-0086). Created for a company the first
 * time it needs one, as {@link RestaurantGlAccounts} does, so a company that never switches them on
 * keeps its chart as it is.
 */
@Component
public class RewardsGlAccounts {

    private record Default(String code, String name, AccountType type) {}

    private static final Logger log = LoggerFactory.getLogger(RewardsGlAccounts.class);

    private static final Map<GlConfigKey, Default> DEFAULTS = Map.of(
            GlConfigKey.POINTS_PAYABLE,
            new Default("2430", "Customer Points Owed", AccountType.LIABILITY),
            GlConfigKey.VOUCHERS_PAYABLE,
            new Default("2440", "Gift Vouchers Owed", AccountType.LIABILITY),
            GlConfigKey.LOYALTY_EXPENSE,
            new Default("5179", "Customer Points Expense", AccountType.EXPENSE),
            GlConfigKey.EXPIRED_VOUCHER_INCOME,
            new Default("4120", "Expired Gift Vouchers", AccountType.INCOME));

    private final ChartOfAccountRepository accounts;
    private final GlConfigRepository configs;
    private final TransactionTemplate ownTransaction;

    public RewardsGlAccounts(ChartOfAccountRepository accounts, GlConfigRepository configs,
                             PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.configs = configs;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.ownTransaction = template;
    }

    /**
     * True when {@code key} is mapped for the company, creating the account and mapping in a
     * transaction of their own if needed. Never throws: false means a finance user must map it.
     */
    public boolean ensure(Long companyId, GlConfigKey key) {
        if (configs.findByCompanyIdAndConfigKey(companyId, key).isPresent()) {
            return true;
        }
        try {
            ownTransaction.executeWithoutResult(status -> create(companyId, key));
        } catch (DataIntegrityViolationException ex) {
            log.debug("RewardsGlAccounts: {} for company {} was created by another request.",
                    key, companyId);
        } catch (RuntimeException ex) {
            log.warn("RewardsGlAccounts: could not map {} for company {}: {}", key, companyId,
                    ex.toString());
        }
        return configs.findByCompanyIdAndConfigKey(companyId, key).isPresent();
    }

    private void create(Long companyId, GlConfigKey key) {
        Default wanted = DEFAULTS.get(key);
        if (wanted == null) {
            throw new IllegalArgumentException("Not a points or voucher account: " + key);
        }
        ChartOfAccount account = accounts.findByCompanyIdAndAccountCode(companyId, wanted.code())
                .orElseGet(() -> accounts.save(new ChartOfAccount(
                        companyId, wanted.code(), wanted.name(), wanted.type(), null)));
        if (account.getAccountType() != wanted.type() || !account.isActive()) {
            log.warn("RewardsGlAccounts: account {} of company {} cannot be used for {}; a finance "
                    + "user must map it.", wanted.code(), companyId, key);
            return;
        }
        configs.save(new GlConfig(companyId, key, account.getId(), null));
    }
}
