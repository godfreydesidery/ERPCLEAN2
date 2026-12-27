package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.DispensedSaleDto;
import com.erp.modules.sales.domain.dto.OfflinePrescriptionDto;
import com.erp.modules.sales.domain.dto.SaleDispensingDto;
import java.util.List;

/**
 * What a sale of medicines needs, supplied by the pharmacy module so sales never imports it
 * (ADR-0087). Every call runs inside the sale's own transaction.
 */
public interface DispensingRules {

    /**
     * An online sale or a finalised invoice: checks the rules and records what was supplied. Throws
     * {@code DispensingException} to refuse the whole sale.
     */
    void finalised(DispensedSaleDto sale, SaleDispensingDto given);

    /**
     * A sale made without internet. Never refuses: the goods are gone.
     *
     * @return what to put on the manager's review list, naming no patient; null when nothing
     */
    String offline(DispensedSaleDto sale, OfflinePrescriptionDto typed);

    /** The whole sale was voided: the prescription quantity comes back. */
    void voided(Long companyId, String invoiceUid);

    /** Items came back on a till return. */
    void returned(Long companyId, String returnUid, List<DispensedSaleDto.Returned> lines);
}
