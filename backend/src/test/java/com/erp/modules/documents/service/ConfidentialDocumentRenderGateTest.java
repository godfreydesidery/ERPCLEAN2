package com.erp.modules.documents.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.ap.domain.dto.ApDebitNotePrintDto;
import com.erp.modules.ap.service.ApDebitNoteService;
import com.erp.modules.ar.service.ArAgeingQuery;
import com.erp.modules.ar.service.ArCreditNoteService;
import com.erp.modules.documents.domain.dto.RenderDocumentRequest;
import com.erp.modules.documents.domain.entity.DocumentTemplate;
import com.erp.modules.documents.domain.enums.DocumentType;
import com.erp.modules.documents.domain.enums.RendererKey;
import com.erp.modules.documents.render.DocumentPdfRenderer;
import com.erp.modules.documents.render.DocumentRenderModel;
import com.erp.modules.documents.repository.DocumentBrandingRepository;
import com.erp.modules.documents.repository.DocumentTemplateRepository;
import com.erp.modules.documents.repository.GeneratedDocumentRepository;
import com.erp.modules.hr.domain.dto.PayslipPrintDto;
import com.erp.modules.hr.service.PayslipService;
import com.erp.modules.purchases.service.GoodsReceiptService;
import com.erp.modules.purchases.service.PurchaseOrderService;
import com.erp.modules.reporting.export.PdfStatementRenderer;
import com.erp.modules.sales.service.DeliveryService;
import com.erp.modules.sales.service.QuotationService;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * P-06 / P-22: printing a payslip or an AP debit note needs the source module's read permission
 * on top of DOCUMENT.RENDER — every role that prints an invoice holds DOCUMENT.RENDER, and pay is
 * confidential.
 */
class ConfidentialDocumentRenderGateTest {

    private static final long COMPANY = 10L;

    private final DocumentTemplateRepository templates = mock(DocumentTemplateRepository.class);
    private final GeneratedDocumentRepository generatedDocs = mock(GeneratedDocumentRepository.class);
    private final DocumentModelBuilder modelBuilder = mock(DocumentModelBuilder.class);
    private final DocumentPdfRenderer pdfRenderer = mock(DocumentPdfRenderer.class);
    private final DocumentNumberGenerator numbers = mock(DocumentNumberGenerator.class);
    private final ScopeGuard scopeGuard = mock(ScopeGuard.class);
    private final PayslipService payslips = mock(PayslipService.class);
    private final ApDebitNoteService debitNotes = mock(ApDebitNoteService.class);
    private final PermissionResolver permissions = mock(PermissionResolver.class);

    private DocumentRenderServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DocumentRenderServiceImpl(templates, mock(DocumentBrandingRepository.class),
                generatedDocs, mock(SalesInvoiceService.class), mock(DeliveryService.class),
                mock(GoodsReceiptService.class), mock(PurchaseOrderService.class),
                mock(ArCreditNoteService.class), mock(ArAgeingQuery.class),
                mock(QuotationService.class), numbers, modelBuilder, pdfRenderer,
                mock(PdfStatementRenderer.class), scopeGuard, mock(OutboxPublisher.class),
                mock(AuditService.class), new ObjectMapper(), payslips, debitNotes, permissions,
                mock(com.erp.modules.iam.service.UserLookupService.class));

        RequestContext.set(new RequestContext.Principal(7L, "sales", false, COMPANY, 20L, null));
        for (DocumentType t : new DocumentType[] {DocumentType.PAYSLIP, DocumentType.DEBIT_NOTE}) {
            when(templates.findByCompanyIdAndDocumentType(COMPANY, t)).thenReturn(Optional.of(
                    new DocumentTemplate(COMPANY, t, RendererKey.TRANSACTIONAL_PDF, t.name())));
        }
        when(scopeGuard.companyIdOf(anyString(), anyString())).thenReturn(Optional.of(COMPANY));
        when(pdfRenderer.render(any())).thenReturn(new byte[] {1, 2, 3});
        when(numbers.next(anyLong())).thenReturn("DOC-0001");
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void payslip_withoutPayrollView_isRefused_andNothingIsRead() {
        when(permissions.hasPermission(any(), eq("HR.PAYROLL.VIEW"), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> service.render(
                new RenderDocumentRequest(DocumentType.PAYSLIP, "SLIP-1", null)))
                .isInstanceOf(ForbiddenException.class);

        verify(payslips, never()).printByUid(any());
        verify(generatedDocs, never()).save(any());
    }

    @Test
    void payslip_withPayrollView_renders() {
        when(permissions.hasPermission(any(), eq("HR.PAYROLL.VIEW"), anyLong())).thenReturn(true);
        PayslipPrintDto dto = mock(PayslipPrintDto.class);
        when(payslips.printByUid("SLIP-1")).thenReturn(dto);
        when(modelBuilder.buildPayslip(eq(dto), any(), eq("PAYSLIP")))
                .thenReturn(mock(DocumentRenderModel.class));

        var generated = service.render(new RenderDocumentRequest(DocumentType.PAYSLIP, "SLIP-1", null));

        assertThat(generated.documentType()).isEqualTo(DocumentType.PAYSLIP);
        verify(scopeGuard).companyIdOf("payslip", "SLIP-1");
    }

    @Test
    void debitNote_withoutApView_isRefused() {
        when(permissions.hasPermission(any(), eq("AP.VIEW"), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> service.render(
                new RenderDocumentRequest(DocumentType.DEBIT_NOTE, "DN-1", null)))
                .isInstanceOf(ForbiddenException.class);
        verify(debitNotes, never()).printByUid(any());
    }

    @Test
    void debitNote_withApView_renders() {
        when(permissions.hasPermission(any(), eq("AP.VIEW"), anyLong())).thenReturn(true);
        ApDebitNotePrintDto dto = mock(ApDebitNotePrintDto.class);
        when(debitNotes.printByUid("DN-1")).thenReturn(dto);
        when(modelBuilder.buildDebitNote(eq(dto), any(), eq("DEBIT_NOTE")))
                .thenReturn(mock(DocumentRenderModel.class));

        var generated = service.render(new RenderDocumentRequest(DocumentType.DEBIT_NOTE, "DN-1", null));

        assertThat(generated.documentType()).isEqualTo(DocumentType.DEBIT_NOTE);
        verify(scopeGuard).companyIdOf("apdebitnote", "DN-1");
    }
}
