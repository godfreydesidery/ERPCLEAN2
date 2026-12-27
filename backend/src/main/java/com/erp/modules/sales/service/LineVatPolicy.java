package com.erp.modules.sales.service;

import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.sales.domain.entity.TaxRate;
import com.erp.modules.sales.domain.enums.VatReliefKind;
import com.erp.modules.sales.repository.TaxRateRepository;
import com.erp.platform.common.tax.VatFacts;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * The VAT status and rate one sales line is given (ADR-0082) — the single place that decides it for
 * invoices, orders, quotations, restaurant bills and labels.
 *
 * <ul>
 *   <li>A company that is not registered for VAT charges none on anything.</li>
 *   <li>A relieved sale changes only goods that are normally taxed: EXEMPT for a customer with an
 *       exemption certificate, ZERO_RATED for an export. Goods that were already exempt or
 *       zero-rated keep their own status, so the VAT return still shows them where they belong.</li>
 * </ul>
 * The price side of the same rule is in the products price resolver ({@code vatFree}).
 */
@Component
public class LineVatPolicy {

    /** What a line snapshots. */
    public record LineVat(VatStatus status, BigDecimal rate) {}

    private final TaxRateRepository taxRates;
    private final VatFacts vatFacts;

    public LineVatPolicy(TaxRateRepository taxRates, VatFacts vatFacts) {
        this.taxRates = taxRates;
        this.vatFacts = vatFacts;
    }

    /**
     * @param productStatus the product's own VAT status
     * @param relief        why this sale is relieved, or null when it is not
     */
    LineVat of(Long companyId, VatStatus productStatus, VatReliefKind relief) {
        if (!vatFacts.registered(companyId)) {
            return new LineVat(VatStatus.EXEMPT, BigDecimal.ZERO);
        }
        if (relief != null && productStatus == VatStatus.STANDARD) {
            return new LineVat(reliefStatus(relief), BigDecimal.ZERO);
        }
        BigDecimal rate = taxRates.findByCompanyIdAndVatStatus(companyId, productStatus)
                .map(TaxRate::getRate)
                .orElseThrow(() -> new IllegalStateException(
                        "VAT rate not configured for status " + productStatus + "."));
        return new LineVat(productStatus, rate);
    }

    /**
     * The rate a shelf label adds to a price kept without VAT. Unlike a sale, a rate that is not set
     * up counts as 0 here: one such product must not stop a whole batch of labels.
     */
    BigDecimal labelRate(Long companyId, VatStatus productStatus) {
        if (!vatFacts.registered(companyId)) {
            return BigDecimal.ZERO;
        }
        return taxRates.findByCompanyIdAndVatStatus(companyId, productStatus)
                .map(TaxRate::getRate).orElse(BigDecimal.ZERO);
    }

    static VatStatus reliefStatus(VatReliefKind relief) {
        return relief == VatReliefKind.EXPORT ? VatStatus.ZERO_RATED : VatStatus.EXEMPT;
    }

    /** EXEMPT_CUSTOMER when this customer's certificate relieves the sale, else null. */
    static VatReliefKind reliefOf(Customer customer) {
        return customer != null && customer.isVatExempt() ? VatReliefKind.EXEMPT_CUSTOMER : null;
    }
}
