package com.erp.modules.fixedassets.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.fixedassets.domain.entity.AssetCategory;
import com.erp.modules.fixedassets.domain.enums.DepreciationMethod;
import com.erp.modules.fixedassets.repository.AssetCategoryRepository;
import com.erp.modules.fixedassets.repository.FixedAssetRepository;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class FixedAssetReconQueryTest {

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void reconcile_sumsEveryCategoryAccount() {
        FixedAssetRepository assets = mock(FixedAssetRepository.class);
        AssetCategoryRepository cats = mock(AssetCategoryRepository.class);
        JournalLineRepository lines = mock(JournalLineRepository.class);
        when(assets.sumCarryingCostInService(1L)).thenReturn(new BigDecimal("1500"));
        when(assets.sumAccumulatedDepreciationInService(1L)).thenReturn(new BigDecimal("250"));
        when(cats.findByCompanyId(1L)).thenReturn(List.of(
                new AssetCategory(1L, "VEH", "Vehicles", DepreciationMethod.STRAIGHT_LINE, 60, null,
                        10L, 11L, 12L, 1L),
                new AssetCategory(1L, "IT", "IT", DepreciationMethod.STRAIGHT_LINE, 36, null,
                        13L, 14L, 12L, 1L)));
        when(lines.accountBalance(1L, 10L)).thenReturn(new BigDecimal("1000"));
        when(lines.accountBalance(1L, 13L)).thenReturn(new BigDecimal("500"));
        when(lines.accountBalance(1L, 11L)).thenReturn(new BigDecimal("-150"));
        when(lines.accountBalance(1L, 14L)).thenReturn(new BigDecimal("-100"));

        var dto = new FixedAssetReconQuery(assets, cats, mock(GlConfigRepository.class), lines,
                mock(ScopeGuard.class)).reconcile(1L);

        assertThat(dto.glCostBalance()).isEqualByComparingTo("1500");
        assertThat(dto.costTies()).isTrue();
        assertThat(dto.glAccumDepBalance()).isEqualByComparingTo("250");
        assertThat(dto.accumDepTies()).isTrue();
    }
}
