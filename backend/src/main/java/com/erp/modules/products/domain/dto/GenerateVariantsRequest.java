package com.erp.modules.products.domain.dto;

import com.erp.modules.products.domain.enums.VatStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Creates products for a variant group, all or none (#489).
 *
 * @param copyFromProductUid a product whose settings every new variant takes; or null, and then
 *                           {@code settings} must be given
 * @param priceListUid       the price list the prices go on; required when any row has a price
 * @param currency           the currency of the prices; null = the company's own
 */
public record GenerateVariantsRequest(
        String copyFromProductUid,
        @Valid Settings settings,
        String priceListUid,
        @Size(max = 3) String currency,
        @NotEmpty @Size(max = 200, message = "Create at most 200 variants at a time.")
        List<@Valid Row> variants
) {

    public record Settings(@NotBlank String baseUnitUid, VatStatus vatStatus,
                           @Size(max = 60) String category, @Size(max = 120) String brand,
                           @DecimalMin("0") BigDecimal cost, Boolean serialTracked) {}

    /**
     * @param valueUids one value for each attribute of the group
     * @param name      blank = the group's name followed by the values
     * @param code      blank = the next PROD-#### code
     * @param barcode   the maker's barcode, if it has one
     */
    public record Row(@NotEmpty List<@NotBlank String> valueUids,
                      @Size(max = 200) String name,
                      @Size(max = 20) String code,
                      @DecimalMin(value = "0", inclusive = false) BigDecimal price,
                      @Size(max = 128) String barcode) {}
}
