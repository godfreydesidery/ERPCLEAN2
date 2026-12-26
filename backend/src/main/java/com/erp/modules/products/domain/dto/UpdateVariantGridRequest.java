package com.erp.modules.products.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/** Prices and barcodes for several variants at once, all or none. Absent fields are left alone. */
public record UpdateVariantGridRequest(
        String priceListUid,
        @Size(max = 3) String currency,
        @NotEmpty @Size(max = 1000) List<@Valid Row> rows
) {

    /**
     * @param barcode         a barcode for a variant that has none
     * @param generateBarcode give a variant that has none an in-house barcode
     */
    public record Row(@NotBlank String productUid,
                      @DecimalMin(value = "0", inclusive = false) BigDecimal price,
                      @Size(max = 128) String barcode,
                      Boolean generateBarcode) {}
}
