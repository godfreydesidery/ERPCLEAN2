package com.erp.modules.ap.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything the printed AP debit note shows (P-22 / S-05), assembled in the AP module so the
 * documents module renders it without reading AP or parties tables or re-deriving a figure
 * (BR-DOC-02 / BR-DOC-09). Amounts are the note's own stored net / VAT / gross.
 *
 * @param supplierAddressLines whatever address the supplier master holds, in print order; never null
 * @param billNumber           the bill the note was raised against, or null for a general credit
 * @param supplierInvoiceNo    that bill's supplier invoice number, or null
 * @param appliedToBills       bill numbers the note has been applied to so far; never null
 * @param purchaseReturnNumber the purchase return the note was raised for, when it came from one
 */
public record ApDebitNotePrintDto(
        Long companyId,
        String uid,
        String debitNoteNumber,
        LocalDate noteDate,
        String status,
        String currency,
        String supplierName,
        String supplierTin,
        String supplierVrn,
        List<String> supplierAddressLines,
        String reason,
        String billNumber,
        String supplierInvoiceNo,
        List<String> appliedToBills,
        String purchaseReturnNumber,
        BigDecimal netAmount,
        BigDecimal vatAmount,
        BigDecimal amount,
        BigDecimal unappliedAmount
) {}
