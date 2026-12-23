package com.erp.modules.ar.service;

import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.gl.domain.dto.SubledgerOpening;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.OpeningSubledgerBalanceProvider;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** G-52: customer opening open items behind the AR control, for the opening trial balance tie. */
@Component
public class ArOpeningSubledger implements OpeningSubledgerBalanceProvider {

    private final ArInvoiceRepository invoices;
    private final GLConfigResolver glConfig;

    public ArOpeningSubledger(ArInvoiceRepository invoices, GLConfigResolver glConfig) {
        this.invoices = invoices;
        this.glConfig = glConfig;
    }

    @Override
    public List<SubledgerOpening> openings(Long companyId) {
        Long arAccount = glConfig.findMapped(companyId, GlConfigKey.ACCOUNTS_RECEIVABLE).map(a -> a.getId()).orElse(null);
        if (arAccount == null) {
            return List.of();
        }
        return List.of(new SubledgerOpening("Customer open items", Set.of(arAccount),
                invoices.sumOpeningBalanceBase(companyId)));
    }
}
