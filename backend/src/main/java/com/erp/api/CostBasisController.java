package com.erp.api;

import com.erp.modules.products.domain.dto.CostBasisDto;
import com.erp.modules.products.service.CostBasisService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/v1/cost-basis — shown beside every box where a cost is typed (issue #598). Carries the
 * selling price only, never a cost, so it has the same read floor as the product list.
 */
@RestController
@RequestMapping("/api/v1/cost-basis")
public class CostBasisController {

    private final CostBasisService service;

    public CostBasisController(CostBasisService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@perm.hasOrMember('PRODUCT.VIEW')")
    public CostBasisDto costBasis(@RequestParam(required = false) String productUid,
                                  @RequestParam(required = false) String unitUid) {
        return service.forCaller(productUid, unitUid);
    }
}
