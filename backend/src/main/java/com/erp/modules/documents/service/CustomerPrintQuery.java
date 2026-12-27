package com.erp.modules.documents.service;

import com.erp.modules.documents.render.DocumentRenderModel.PartyBlock;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The customer block and the original invoice for documents whose own record holds only ids — the
 * credit note and the delivery note (ADR-0082). Scalar reads, always within the document's company;
 * the caller has already checked access to the document itself.
 */
@Component
public class CustomerPrintQuery {

    /** The invoice a credit note was raised against. */
    public record OriginalInvoice(String number, LocalDate date) {}

    private final JdbcTemplate jdbc;

    public CustomerPrintQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Name, address, VRN and TIN; an empty block when the customer is unknown. */
    public PartyBlock customer(Long companyId, Long customerId) {
        PartyBlock found = jdbc.query("""
                SELECT COALESCE(NULLIF(TRIM(legal_name), ''), display_name),
                       COALESCE(NULLIF(TRIM(physical_address), ''), NULLIF(TRIM(postal_address), '')),
                       NULLIF(TRIM(vrn), ''), NULLIF(TRIM(tin), '')
                FROM   customers
                WHERE  company_id = ? AND id = ?
                """,
                rs -> rs.next()
                        ? party(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4))
                        : null,
                companyId, customerId);
        return found != null ? found : new PartyBlock("", List.of(), null);
    }

    /** Null when the note stands alone or the invoice has no number. */
    public OriginalInvoice originalInvoice(Long companyId, Long arInvoiceId) {
        if (arInvoiceId == null) {
            return null;
        }
        return jdbc.query("""
                SELECT document_no, invoice_date
                FROM   ar_invoices
                WHERE  company_id = ? AND id = ? AND document_no IS NOT NULL
                """,
                rs -> rs.next()
                        ? new OriginalInvoice(rs.getString(1), rs.getObject(2, LocalDate.class))
                        : null,
                companyId, arInvoiceId);
    }

    static PartyBlock party(String name, String address, String vrn, String tin) {
        List<String> lines = Stream.of(address, vrn == null ? null : "VRN: " + vrn)
                .filter(s -> s != null && !s.isBlank()).toList();
        return new PartyBlock(name == null ? "" : name, lines, tin);
    }
}
