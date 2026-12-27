package com.erp.api;

import com.erp.modules.stock.domain.dto.RecipeCardDto;
import com.erp.modules.stock.service.RecipeCardQuery;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What a dish uses, costs and sells for (ADR-0085 B-3), for callers who may see cost. */
@RestController
@RequestMapping("/api/v1/products")
public class RecipeCardController {

    private final RecipeCardQuery cards;

    public RecipeCardController(RecipeCardQuery cards) {
        this.cards = cards;
    }

    @GetMapping("/uid/{uid}/recipe-card")
    @PreAuthorize("@perm.has('PRODUCT.VIEW') and @perm.has('INVENTORY.VALUATION.VIEW')")
    public RecipeCardDto recipeCard(@PathVariable String uid,
                                    @RequestParam(required = false) String branchUid) {
        return cards.card(uid, branchUid);
    }
}
