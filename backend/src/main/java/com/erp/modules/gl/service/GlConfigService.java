package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.dto.GlConfigDto;
import com.erp.modules.gl.domain.dto.SetGlConfigRequest;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import java.util.List;

public interface GlConfigService {

    GlConfigDto set(SetGlConfigRequest req);

    List<GlConfigDto> list(Long companyId);

    /** The uses this company has no posting account for yet, for the "Add" form (#563). */
    List<GlConfigKey> unsetKeys(Long companyId);

    GlConfigDto getByUid(String uid);

    /** Seeds default gl_configs mappings for a new company. Idempotent. */
    void seedDefaults(Long companyId);
}
