package com.erp.modules.stock.service;

import com.erp.modules.gl.domain.dto.SubledgerOpening;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.OpeningSubledgerBalanceProvider;
import com.erp.modules.stock.repository.StockOnHandRepository;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * G-52: the stock valuation behind the Inventory control, for the opening trial balance tie. The
 * valuation is the live one (on-hand × moving average), so import the TB before trading starts.
 */
@Component
public class StockOpeningSubledger implements OpeningSubledgerBalanceProvider {

    private final StockOnHandRepository onHands;
    private final GLConfigResolver glConfig;

    public StockOpeningSubledger(StockOnHandRepository onHands, GLConfigResolver glConfig) {
        this.onHands = onHands;
        this.glConfig = glConfig;
    }

    @Override
    public List<SubledgerOpening> openings(Long companyId) {
        Long inventoryAccount = glConfig.findMapped(companyId, GlConfigKey.INVENTORY).map(a -> a.getId()).orElse(null);
        if (inventoryAccount == null) {
            return List.of();
        }
        return List.of(new SubledgerOpening("Stock valuation", Set.of(inventoryAccount),
                onHands.sumOnHandValue(companyId)));
    }
}
