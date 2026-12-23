package com.erp.api;

import com.erp.modules.sales.domain.dto.PosTillHealthDto;
import com.erp.modules.sales.service.PosTillHealthService;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Remote sync health of a branch's tills (G-54, POS-G32) — read-only, on the till list's own
 * {@code POS.TILL.VIEW} gate.
 */
@RestController
@RequestMapping("/api/v1/pos/till-health")
public class PosTillHealthController {

    private final PosTillHealthService health;

    public PosTillHealthController(PosTillHealthService health) {
        this.health = health;
    }

    /** GET /api/v1/pos/till-health?companyId=&branchId= — one row per till of the branch. */
    @GetMapping
    @PreAuthorize("@perm.has('POS.TILL.VIEW')")
    public List<PosTillHealthDto> list(@RequestParam Long companyId, @RequestParam Long branchId) {
        return health.listTillHealth(companyId, branchId);
    }
}
