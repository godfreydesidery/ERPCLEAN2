package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.dto.SubledgerOpening;
import java.util.List;

/**
 * Implemented by a sub-ledger module (AR, AP, stock, fixed assets) so the opening trial balance
 * import can check that a control account it books agrees with the sub-ledger behind it (G-52),
 * without the GL depending on those modules. Each provider runs inside the import's transaction.
 */
public interface OpeningSubledgerBalanceProvider {

    /** The sub-ledger totals for {@code companyId}; empty when the module is not set up. */
    List<SubledgerOpening> openings(Long companyId);
}
