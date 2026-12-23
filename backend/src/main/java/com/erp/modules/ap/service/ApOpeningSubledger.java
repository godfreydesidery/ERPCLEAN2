package com.erp.modules.ap.service;

import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.gl.domain.dto.SubledgerOpening;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.OpeningSubledgerBalanceProvider;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** G-52: supplier opening open items behind the AP control (a credit), for the opening TB tie. */
@Component
public class ApOpeningSubledger implements OpeningSubledgerBalanceProvider {

    private final SupplierBillRepository bills;
    private final GLConfigResolver glConfig;

    public ApOpeningSubledger(SupplierBillRepository bills, GLConfigResolver glConfig) {
        this.bills = bills;
        this.glConfig = glConfig;
    }

    @Override
    public List<SubledgerOpening> openings(Long companyId) {
        Long apAccount = glConfig.findMapped(companyId, GlConfigKey.ACCOUNTS_PAYABLE).map(a -> a.getId()).orElse(null);
        if (apAccount == null) {
            return List.of();
        }
        return List.of(new SubledgerOpening("Supplier open items", Set.of(apAccount),
                bills.sumOpeningBalanceBase(companyId).negate()));
    }
}
