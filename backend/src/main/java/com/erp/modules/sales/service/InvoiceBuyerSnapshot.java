package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.VatReliefKind;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Copies the buyer's name, TIN, VRN and address onto an invoice when it is finalised (G-18,
 * ADR-0082), so that a reprint still shows who bought, as they were on the day of sale.
 */
@Component
class InvoiceBuyerSnapshot {

    private final JdbcTemplate jdbc;

    InvoiceBuyerSnapshot(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void stamp(SalesInvoice inv) {
        jdbc.query("""
                SELECT COALESCE(NULLIF(TRIM(legal_name), ''), display_name),
                       NULLIF(TRIM(tin), ''), NULLIF(TRIM(vrn), ''),
                       COALESCE(NULLIF(TRIM(physical_address), ''), NULLIF(TRIM(postal_address), ''))
                FROM   customers
                WHERE  company_id = ? AND id = ?
                """,
                rs -> {
                    String billTo = inv.getBillToAddressText();
                    inv.recordBuyer(rs.getString(1), rs.getString(2), rs.getString(3),
                            billTo != null && !billTo.isBlank() ? billTo.trim() : rs.getString(4));
                },
                inv.getCompanyId(), inv.getCustomerId());
    }

    /**
     * ADR-0082: an invoice raised from a delivery takes its lines from the order, which already
     * carries no VAT for an exempt customer. This records the certificate behind that.
     */
    void inheritExemption(SalesInvoice inv) {
        jdbc.query("""
                SELECT TRIM(tax_exemption_ref)
                FROM   customers
                WHERE  company_id = ? AND id = ? AND tax_exempt
                  AND  NULLIF(TRIM(tax_exemption_ref), '') IS NOT NULL
                """,
                rs -> {
                    inv.relieveOfVat(VatReliefKind.EXEMPT_CUSTOMER, rs.getString(1));
                },
                inv.getCompanyId(), inv.getCustomerId());
    }
}
