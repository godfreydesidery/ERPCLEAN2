package com.erp.api;

import com.erp.modules.stock.domain.dto.BranchStockDto;
import com.erp.modules.stock.service.BranchStockQuery;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock of one item by branch (G-51 / PSL-03) — shown beside a quotation, sales order or invoice
 * line so the person selling can see which branch holds it.
 *
 * <p>Gated {@code STOCK.VIEW}, like every other on-hand read. The branches answered follow the
 * report branch rule: a branch-limited caller sees only the branches they are assigned to.
 */
@RestController
@RequestMapping("/api/v1/stock/branch-availability")
public class BranchStockController {

    private final BranchStockQuery query;

    public BranchStockController(BranchStockQuery query) {
        this.query = query;
    }

    @GetMapping
    @PreAuthorize("@perm.has('STOCK.VIEW')")
    public BranchStockDto forProduct(@RequestParam String productUid) {
        return query.forProduct(productUid);
    }
}
