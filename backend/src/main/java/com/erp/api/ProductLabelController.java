package com.erp.api;

import com.erp.modules.sales.domain.dto.LabelRowDto;
import com.erp.modules.sales.domain.dto.PrintLabelsRequest;
import com.erp.modules.sales.service.ProductLabelService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shelf and barcode label sheets (#493). */
@RestController
@RequestMapping("/api/v1/product-labels")
public class ProductLabelController {

    private final ProductLabelService labels;

    public ProductLabelController(ProductLabelService labels) {
        this.labels = labels;
    }

    /** Price and barcode per product, to check before printing. */
    @GetMapping("/rows")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public List<LabelRowDto> rows(@RequestParam Long companyId,
                                  @RequestParam @Size(max = 500) List<Long> productId) {
        return labels.rows(companyId, productId);
    }

    @PostMapping("/pdf")
    @PreAuthorize("@perm.has('PRODUCT.VIEW')")
    public ResponseEntity<byte[]> pdf(@Valid @RequestBody PrintLabelsRequest request) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"labels.pdf\"")
                .body(labels.render(request));
    }
}
