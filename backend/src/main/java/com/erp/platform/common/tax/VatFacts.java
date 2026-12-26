package com.erp.platform.common.tax;

import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The two VAT facts that several modules need (ADR-0082): whether a company is registered for VAT,
 * and its standard rate. Read as company-scoped scalars, so no module has to import another's
 * entity for them.
 */
@Component
public class VatFacts {

    private final JdbcTemplate jdbc;

    public VatFacts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Whether the company charges and claims VAT. An unknown company reads as registered. */
    public boolean registered(Long companyId) {
        Boolean flag = jdbc.query("SELECT vat_registered FROM companies WHERE id = ?",
                rs -> rs.next() ? rs.getBoolean(1) : null, companyId);
        return flag == null || flag;
    }

    /** The company's standard VAT rate as a fraction (0.18); zero when none is set up. */
    public BigDecimal standardRate(Long companyId) {
        BigDecimal rate = jdbc.query(
                "SELECT rate FROM tax_rates WHERE company_id = ? AND vat_status = 'STANDARD'",
                rs -> rs.next() ? rs.getBigDecimal(1) : null, companyId);
        return rate == null ? BigDecimal.ZERO : rate;
    }

    /** Refuses input VAT on a purchase of a company that cannot claim it. */
    public void assertMayClaim(Long companyId, BigDecimal vatAmount) {
        if (vatAmount != null && vatAmount.signum() > 0 && !registered(companyId)) {
            throw new IllegalArgumentException("This company is not registered for VAT, so it cannot "
                    + "claim VAT back. Enter the full price, VAT included, as the cost and leave VAT at 0.");
        }
    }
}
