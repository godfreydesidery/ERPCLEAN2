package com.erp.modules.documents.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.ap.domain.dto.ApDebitNotePrintDto;
import com.erp.modules.documents.render.DocumentPdfRenderer.Col;
import com.erp.modules.documents.render.DocumentRenderModel.DocLine;
import com.erp.modules.documents.render.DocumentRenderModel.MetaPair;
import com.erp.modules.documents.render.DocumentRenderModel.TotalRow;
import com.erp.modules.documents.service.DocumentModelBuilder;
import com.erp.modules.hr.domain.dto.PayslipPrintDto;
import com.erp.modules.hr.domain.dto.PayslipPrintDto.Item;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.common.time.BusinessZone;
import com.erp.platform.common.time.CompanyCalendar;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * P-06 payslip and P-22 debit note: the model each builder produces from its print DTO, and what
 * the shared renderer then prints — read back out of the actual PDF.
 */
class PayslipAndDebitNoteLayoutTest {

    private final DocumentModelBuilder builder = new DocumentModelBuilder(new ObjectMapper(),
            Mockito.mock(CompanyRepository.class),
            CompanyCalendar.fixed(BusinessZone.DEFAULT, Clock.systemUTC()),
            org.mockito.Mockito.mock(com.erp.modules.documents.service.CustomerPrintQuery.class),
            org.mockito.Mockito.mock(com.erp.platform.common.tax.VatFacts.class));
    private final DocumentPdfRenderer renderer = new DocumentPdfRenderer();

    // -------------------------------------------------------------------------
    // Payslip
    // -------------------------------------------------------------------------

    private static PayslipPrintDto payslip(String runStatus) {
        return new PayslipPrintDto(1L, "01J0000000000000000000SLIP", "PAYSLIP-00042",
                LocalDate.of(2026, 11, 28), (short) 2026, (short) 11, "PR-0011", runStatus,
                "Neema Kileo", "EMP-007", "Finance", "TZS", "BANK", "CRDB",
                List.of(new Item("Basic Salary", new BigDecimal("900000")),
                        new Item("Housing", new BigDecimal("100000"))),
                new BigDecimal("1000000"),
                List.of(new Item("PAYE", new BigDecimal("120000")),
                        new Item("NSSF (Employee)", new BigDecimal("100000")),
                        new Item("HESLB", new BigDecimal("50000")),
                        new Item("Loan Repayment: LN-0001", new BigDecimal("30000"))),
                new BigDecimal("300000"), new BigDecimal("700000"),
                List.of(new Item("NSSF (Employer)", new BigDecimal("100000")),
                        new Item("WCF", new BigDecimal("5000"))),
                new BigDecimal("105000"),
                new BigDecimal("11000000"), new BigDecimal("1320000"),
                new BigDecimal("1100000"), new BigDecimal("7700000"));
    }

    @Test
    void payslip_listsEarningsThenDeductions_andTheFootIsTheStoredTotals() {
        DocumentRenderModel m = builder.buildPayslip(payslip("POSTED"), null, "PAYSLIP");

        assertThat(m.title()).isEqualTo("PAYSLIP");
        assertThat(m.counterparty().name()).isEqualTo("Neema Kileo");
        assertThat(m.counterparty().addressLines())
                .containsExactly("Employee No.: EMP-007", "Department: Finance");
        assertThat(m.lines()).extracting(DocLine::code)
                .containsExactly("Earning", "Earning", "Deduction", "Deduction", "Deduction", "Deduction");
        assertThat(m.lines()).extracting(DocLine::description)
                .containsExactly("Basic Salary", "Housing", "PAYE", "NSSF (Employee)", "HESLB",
                        "Loan Repayment: LN-0001");
        assertThat(m.totals()).extracting(TotalRow::label)
                .containsExactly("Gross Pay", "Total Deductions", "Net Pay");
        assertThat(m.totals().get(2).amount()).isEqualByComparingTo("700000");
        assertThat(m.meta()).extracting(MetaPair::label)
                .contains("Payslip No.", "Pay Period", "Pay Date", "Employer NSSF (Employer)",
                        "Employer WCF", "YTD Gross", "YTD PAYE", "YTD NSSF", "YTD Net");
        assertThat(m.meta()).contains(new MetaPair("Pay Period", "November 2026"));
        assertThat(m.voidLabel()).isNull();
    }

    @Test
    void payslip_fromAReversedRun_isStamped() {
        assertThat(builder.buildPayslip(payslip("REVERSED"), null, "PAYSLIP").voidLabel())
                .isEqualTo("REVERSED");
    }

    @Test
    void payslip_printsAsTypeDescriptionAmount_withNoProductColumns() throws IOException {
        DocumentRenderModel m = builder.buildPayslip(payslip("POSTED"), null, "PAYSLIP");
        var plan = DocumentPdfRenderer.planColumns(m.lines(), true, true,
                m.layout().codeHeading(), m.layout().descriptionHeading());
        assertThat(plan.cols()).extracting(Col::header)
                .containsExactly("Type", "Description", "Amount");

        String text = extract(renderer.render(m));
        assertThat(text).contains("PAYSLIP", "Neema Kileo", "PAYSLIP-00042", "Loan Repayment: LN-0001",
                "Net Pay", "700,000.00", "November 2026");
        assertThat(text).doesNotContain("Product Description", "Unit Price");
    }

    // -------------------------------------------------------------------------
    // Debit note
    // -------------------------------------------------------------------------

    private static ApDebitNotePrintDto debitNote(String vat, String total) {
        return new ApDebitNotePrintDto(1L, "01J000000000000000000000DN", "DN-0009",
                LocalDate.of(2026, 12, 1), "UNAPPLIED", "TZS",
                "Mbasha Holdings Ltd", "109-876-543", "40-012345-K",
                List.of("Plot 12, Nyerere Rd", "Ilala, Dar es Salaam"),
                "Purchase return PRET-0012: Damaged in transit",
                "BILL-0031", "INV-778", List.of("BILL-0031", "BILL-0040"), "PRET-0012",
                new BigDecimal("72000"), new BigDecimal(vat), new BigDecimal(total),
                new BigDecimal(total));
    }

    @Test
    void debitNote_namesTheSupplierAndWhatItRefersTo() {
        DocumentRenderModel m = builder.buildDebitNote(debitNote("12960", "84960"), null, "DEBIT NOTE");

        assertThat(m.counterparty().name()).isEqualTo("Mbasha Holdings Ltd");
        assertThat(m.counterparty().taxId()).isEqualTo("109-876-543");
        assertThat(m.counterparty().addressLines()).contains("VRN: 40-012345-K");
        assertThat(m.meta()).contains(
                new MetaPair("Debit Note No.", "DN-0009"),
                new MetaPair("Bill No.", "BILL-0031"),
                new MetaPair("Your Invoice No.", "INV-778"),
                new MetaPair("Purchase Return", "PRET-0012"),
                // The bill it was raised against is not repeated under "Applied To".
                new MetaPair("Applied To", "BILL-0040"));
        assertThat(m.lines()).hasSize(1);
        assertThat(m.lines().get(0).lineTotal()).isEqualByComparingTo("72000");
        assertThat(m.totals()).extracting(TotalRow::label)
                .containsExactly("Net Amount", "VAT Amount", "Total Amount");
    }

    @Test
    void debitNote_withoutVat_hasNoVatRow() {
        DocumentRenderModel m = builder.buildDebitNote(debitNote("0", "72000"), null, "DEBIT NOTE");
        assertThat(m.totals()).extracting(TotalRow::label)
                .containsExactly("Net Amount", "Total Amount");
    }

    @Test
    void debitNote_rendersToAReadablePdf() throws IOException {
        String text = extract(renderer.render(
                builder.buildDebitNote(debitNote("12960", "84960"), null, "DEBIT NOTE")));
        assertThat(text).contains("DEBIT NOTE", "DN-0009", "Mbasha Holdings Ltd", "TIN: 109-876-543",
                "84,960.00", "Damaged in transit");
        assertThat(text).doesNotContain("Product Description", "Unit Price");
    }

    @Test
    void productDocuments_keepEveryColumn() {
        // The column drop only fires when NO line carries qty / unit / unit price.
        var plan = DocumentPdfRenderer.planColumns(List.of(new DocLine(1, "P1", "Item",
                new BigDecimal("2"), "EA", new BigDecimal("100"), null, null, new BigDecimal("200"))),
                true, false);
        assertThat(plan.cols()).extracting(Col::header)
                .containsExactly("#", "Product Description", "Qty", "Unit", "Unit Price", "Amount");
    }

    private static String extract(byte[] pdf) throws IOException {
        PdfReader reader = new PdfReader(pdf);
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            StringBuilder sb = new StringBuilder();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                sb.append(extractor.getTextFromPage(page)).append('\n');
            }
            return sb.toString();
        } finally {
            reader.close();
        }
    }
}
