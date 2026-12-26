package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import com.erp.modules.sales.domain.entity.TaxRate;
import com.erp.modules.sales.domain.enums.InvoiceStatus;
import com.erp.modules.sales.domain.enums.VatReliefKind;
import com.erp.modules.sales.repository.TaxRateRepository;
import com.erp.platform.common.tax.VatFacts;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ADR-0082: the VAT a line is given, and taking VAT off a draft. */
class LineVatPolicyTest {

    private final TaxRateRepository rates = mock(TaxRateRepository.class);
    private final VatFacts facts = mock(VatFacts.class);
    private final LineVatPolicy policy = new LineVatPolicy(rates, facts);

    @BeforeEach
    void rates() {
        when(facts.registered(any())).thenReturn(true);
        when(rates.findByCompanyIdAndVatStatus(any(), eq(VatStatus.STANDARD))).thenReturn(
                Optional.of(new TaxRate(1L, VatStatus.STANDARD, new BigDecimal("0.18"), 1L)));
        when(rates.findByCompanyIdAndVatStatus(any(), eq(VatStatus.ZERO_RATED))).thenReturn(
                Optional.of(new TaxRate(1L, VatStatus.ZERO_RATED, BigDecimal.ZERO, 1L)));
    }

    @Test
    void anOrdinarySaleUsesTheProductsOwnRate() {
        check(policy.of(1L, VatStatus.STANDARD, null), VatStatus.STANDARD, "0.18");
    }

    @Test
    void anExemptCustomerAndAnExportFallInDifferentBands() {
        check(policy.of(1L, VatStatus.STANDARD, VatReliefKind.EXEMPT_CUSTOMER), VatStatus.EXEMPT, "0");
        check(policy.of(1L, VatStatus.STANDARD, VatReliefKind.EXPORT), VatStatus.ZERO_RATED, "0");
    }

    @Test
    void goodsThatWereNotTaxedKeepTheirOwnBand() {
        check(policy.of(1L, VatStatus.ZERO_RATED, VatReliefKind.EXEMPT_CUSTOMER),
                VatStatus.ZERO_RATED, "0");
    }

    @Test
    void aCompanyNotRegisteredForVatChargesNone() {
        when(facts.registered(any())).thenReturn(false);
        check(policy.of(1L, VatStatus.STANDARD, null), VatStatus.EXEMPT, "0");
    }

    @Test
    void takingVatOffAnInclusiveLineReducesPriceAndFixedDiscount() {
        SalesInvoiceLine line = line(true, VatStatus.STANDARD, "0.18", "1180");
        line.setLineDiscountAmount(new BigDecimal("118"));
        line.relieveVat(VatStatus.ZERO_RATED);
        assertThat(line.getUnitPriceAmount()).isEqualByComparingTo("1000");
        assertThat(line.getListPriceAmount()).isEqualByComparingTo("1000");
        assertThat(line.getLineDiscountAmount()).isEqualByComparingTo("100");
        assertThat(line.getVatRate()).isEqualByComparingTo("0");
        // A second call changes nothing.
        line.relieveVat(VatStatus.ZERO_RATED);
        assertThat(line.getUnitPriceAmount()).isEqualByComparingTo("1000");
    }

    @Test
    void takingVatOffAnExclusiveLineKeepsItsPrice() {
        SalesInvoiceLine line = line(false, VatStatus.STANDARD, "0.18", "1000");
        line.relieveVat(VatStatus.ZERO_RATED);
        assertThat(line.getUnitPriceAmount()).isEqualByComparingTo("1000");
        assertThat(line.getVatStatus()).isEqualTo(VatStatus.ZERO_RATED);
    }

    @Test
    void reliefNeedsADraftAndADocument() {
        SalesInvoice inv = invoice();
        assertThatThrownBy(() -> inv.relieveOfVat(VatReliefKind.EXPORT, " "))
                .isInstanceOf(IllegalArgumentException.class);
        inv.setStatus(InvoiceStatus.FINALISED);
        assertThatThrownBy(() -> inv.relieveOfVat(VatReliefKind.EXPORT, "EXP-1"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anOfflineSaleKeepsTheVatTheTillCharged() {
        SalesInvoice inv = invoice();
        inv.relieveOfVat(VatReliefKind.EXEMPT_CUSTOMER, "C-1");
        inv.markSoldOffline("OFF-1", Instant.now(), Instant.now());
        assertThat(inv.getVatReliefKind()).isNull();
        assertThat(inv.getVatReliefRef()).isNull();
    }

    private static SalesInvoice invoice() {
        return new SalesInvoice(1L, 2L, 3L, 4L, "TZS", 5L);
    }

    private static SalesInvoiceLine line(boolean inclusive, VatStatus status, String rate, String price) {
        BigDecimal p = new BigDecimal(price);
        SalesInvoiceLine line = new SalesInvoiceLine(invoice(), (short) 1, 1L, "P", "Item", 1L, "Piece",
                BigDecimal.ONE, BigDecimal.ONE, p, p, status, new BigDecimal(rate), 1L);
        line.setPriceInclusive(inclusive);
        return line;
    }

    private static void check(LineVatPolicy.LineVat vat, VatStatus status, String rate) {
        assertThat(vat.status()).isEqualTo(status);
        assertThat(vat.rate()).isEqualByComparingTo(rate);
    }
}
