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
 * The restaurant accounts of ADR-0085, created the first time a company needs one, so a company
 * that is not a restaurant keeps its chart as it is.
 */
@Component
public class RestaurantGlAccounts {

    private record Default(String code, String name, AccountType type) {}

    private static final Logger log = LoggerFactory.getLogger(RestaurantGlAccounts.class);

    private static final Map<GlConfigKey, Default> DEFAULTS = Map.of(
            GlConfigKey.TIPS_PAYABLE,
            new Default("2410", "Tips Payable to Waiters", AccountType.LIABILITY),
            GlConfigKey.CUSTOMER_DEPOSITS,
            new Default("2420", "Customer Deposits", AccountType.LIABILITY),
            GlConfigKey.SERVICE_CHARGE_REVENUE,
            new Default("4110", "Service Charge Income", AccountType.INCOME),
            GlConfigKey.FOOD_WASTE,
            new Default("5177", "Food Waste", AccountType.EXPENSE),
            GlConfigKey.STAFF_MEALS,
            new Default("5178", "Staff Meals", AccountType.EXPENSE));

    private final ChartOfAccountRepository accounts;
    private final GlConfigRepository       configs;
    private final TransactionTemplate      ownTransaction;

    public RestaurantGlAccounts(ChartOfAccountRepository accounts, GlConfigRepository configs,
                                PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.configs  = configs;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.ownTransaction = template;
    }

    /**
     * True when {@code key} is mapped for the company, creating the account and mapping in a
     * transaction of their own if needed. Never throws: false means a finance user must map it.
     */
    public boolean ensure(Long companyId, GlConfigKey key) {
        if (isMapped(companyId, key)) {
            return true;
        }
        try {
            ownTransaction.executeWithoutResult(status -> create(companyId, key));
        } catch (DataIntegrityViolationException ex) {
            log.debug("RestaurantGlAccounts: {} for company {} was created by another request.",
                    key, companyId);
        } catch (RuntimeException ex) {
            log.warn("RestaurantGlAccounts: could not map {} for company {}: {}", key, companyId,
                    ex.toString());
        }
        return isMapped(companyId, key);
    }

    private boolean isMapped(Long companyId, GlConfigKey key) {
        return configs.findByCompanyIdAndConfigKey(companyId, key).isPresent();
    }

    private void create(Long companyId, GlConfigKey key) {
        Default wanted = DEFAULTS.get(key);
        if (wanted == null) {
            throw new IllegalArgumentException("Not a restaurant account: " + key);
        }
        ChartOfAccount account = accounts.findByCompanyIdAndAccountCode(companyId, wanted.code())
                .orElseGet(() -> accounts.save(new ChartOfAccount(
                        companyId, wanted.code(), wanted.name(), wanted.type(), null)));
        if (account.getAccountType() != wanted.type() || !account.isActive()) {
            log.warn("RestaurantGlAccounts: account {} of company {} cannot be used for {}; a finance "
                    + "user must map it.", wanted.code(), companyId, key);
            return;
        }
        configs.save(new GlConfig(companyId, key, account.getId(), null));
    }
}
