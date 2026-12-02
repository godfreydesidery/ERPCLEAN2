package com.erp.api;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.stock.domain.dto.AddStockCountLineRequest;
import com.erp.modules.stock.domain.dto.CreateStockCountRequest;
import com.erp.modules.stock.domain.dto.EnterCountRequest;
import com.erp.modules.stock.domain.dto.StockCountDto;
import com.erp.modules.stock.domain.dto.StockCountLineDto;
import com.erp.modules.stock.domain.dto.StockCountReportDto;
import com.erp.modules.stock.domain.enums.StockCountStatus;
import com.erp.modules.stock.service.StockCountService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import com.erp.platform.security.RequestContext;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock count / physical inventory REST surface (ADR-0028 D-6, FR-INVD-12..17).
 *
 * <p>Permission gates:
 * <ul>
 *   <li>STOCK.COUNT.VIEW — read</li>
 *   <li>STOCK.COUNT.CREATE — create, enter-count, add a found item</li>
 *   <li>STOCK.COUNT.POST — post (triggers GL journal)</li>
 * </ul>
 *
 * <p>All responses are auto-wrapped in {@code ApiResponse<T>} by
 * {@link com.erp.platform.common.api.ApiResponseAdvice}.
 */
@RestController
@RequestMapping("/api/v1/stock-counts")
public class StockCountController {

    private final StockCountService countService;
    private final TabularExporter   exporter;
    private final ExportLetterhead  letterhead;

    public StockCountController(StockCountService countService, TabularExporter exporter,
                                ExportLetterhead letterhead) {
        this.countService = countService;
        this.exporter     = exporter;
        this.letterhead   = letterhead;
    }

    // -------------------------------------------------------------------------
    // Writes
    // -------------------------------------------------------------------------

    /** Create a DRAFT count, snapshot system_qty, and freeze to COUNTING. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('STOCK.COUNT.CREATE')")
    public StockCountDto create(@Valid @RequestBody CreateStockCountRequest request) {
        return countService.create(request);
    }

    /** Enter counted quantities for lines (COUNTING phase). */
    @PatchMapping("/uid/{uid}/enter")
    @PreAuthorize("@perm.scoped(#uid, 'stockcount', 'STOCK.COUNT.CREATE')")
    public StockCountDto enterCount(@PathVariable String uid,
                                     @Valid @RequestBody EnterCountRequest request) {
        return countService.enterCount(uid, request);
    }

    /** Post the count: compute variance, post ADJUSTMENT movements, post one GL journal. */
    @PatchMapping("/uid/{uid}/post")
    @PreAuthorize("@perm.scoped(#uid, 'stockcount', 'STOCK.COUNT.POST')")
    public StockCountDto post(@PathVariable String uid,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                               LocalDate postingDate) {
        return countService.post(uid, postingDate);
    }

    /** Add an item found on the shelf but not on the count sheet (COUNTING phase). */
    @PostMapping("/uid/{uid}/lines")
    @PreAuthorize("@perm.scoped(#uid, 'stockcount', 'STOCK.COUNT.CREATE')")
    public StockCountDto addLine(@PathVariable String uid,
                                 @Valid @RequestBody AddStockCountLineRequest request) {
        return countService.addLine(uid, request);
    }

    @DeleteMapping("/uid/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@perm.scoped(#uid, 'stockcount', 'STOCK.COUNT.CREATE')")
    public void cancel(@PathVariable String uid) {
        countService.cancel(uid);
    }

    // -------------------------------------------------------------------------
    // Reads
    // -------------------------------------------------------------------------

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.scoped(#uid, 'stockcount', 'STOCK.COUNT.VIEW')")
    public StockCountDto getByUid(@PathVariable String uid) {
        return countService.getByUid(uid);
    }

    /**
     * The count as a document (PDF / XLSX / CSV): the variance report once posted, the count sheet
     * before. A caller who may not post counts gets the blind sheet — no system quantity, variance
     * or cost — the same rule the screen follows.
     */
    @GetMapping("/uid/{uid}/export")
    @PreAuthorize("@perm.scoped(#uid, 'stockcount', 'STOCK.COUNT.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable String uid,
                                         @RequestParam(defaultValue = "XLSX") ExportFormat format) {
        StockCountReportDto report = countService.report(uid);
        Long companyId = RequestContext.get().companyId();
        ExportLetterhead.Letterhead head = letterhead.forCompany(companyId);
        return ExportLetterhead.download(
                exporter.export(countDocument(report, head, letterhead.now(companyId)), format));
    }

    @GetMapping
    @PreAuthorize("@perm.has('STOCK.COUNT.VIEW')")
    public ApiResponse<List<StockCountDto>> list(Pageable pageable) {
        Page<StockCountDto> page = countService.list(pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    // -------------------------------------------------------------------------
    // Export layout
    // -------------------------------------------------------------------------

    /** The count as a tabular document. Package-visible for the layout test. */
    static TabularRenderModel countDocument(StockCountReportDto r, ExportLetterhead.Letterhead head,
                                            ZonedDateTime now) {
        ReportCompanyHeaderDto company = head != null ? head.company() : null;
        boolean posted = r.status() == StockCountStatus.POSTED;
        boolean values = !r.valuesHidden();

        List<String> headerLines = new ArrayList<>(ExportLetterhead.companyLines(company));
        headerLines.add("Count: " + r.countNumber() + "    Type: " + r.countType()
                + "    Status: " + r.status());
        headerLines.add("Count date: " + (r.countDate() != null
                ? r.countDate().format(ExportLetterhead.DATE_FMT) : ""));
        addIf(headerLines, "Branch: ", r.branchName());
        addIf(headerLines, "Location: ", r.locationLabel());
        addIf(headerLines, "Created by: ", r.createdByName());
        if (posted) {
            headerLines.add("Posted: " + stamp(r.postedAt(), now)
                    + (r.postedByName() != null ? "  by " + r.postedByName() : ""));
        }
        if (values) {
            headerLines.add("Currency: " + r.currency()
                    + "    Quantities are in each item's base unit.");
        } else {
            headerLines.add("Quantities are in each item's base unit.");
        }

        List<Column> columns = new ArrayList<>();
        columns.add(new Column("Code", Align.LEFT));
        columns.add(new Column("Description", Align.LEFT));
        columns.add(new Column("Unit", Align.LEFT));
        if (values) {
            columns.add(new Column("System qty", Align.RIGHT));
        }
        columns.add(new Column("Counted qty", Align.RIGHT));
        if (values) {
            columns.add(new Column("Variance qty", Align.RIGHT));
            columns.add(new Column("Unit cost", Align.RIGHT));
            columns.add(new Column("Variance value", Align.RIGHT));
        }
        columns.add(new Column("Reason", Align.LEFT));

        List<List<String>> rows = new ArrayList<>();
        int counted = 0;
        int withVariance = 0;
        BigDecimal gains = BigDecimal.ZERO;
        BigDecimal losses = BigDecimal.ZERO;
        for (StockCountLineDto l : r.lines()) {
            List<String> row = new ArrayList<>();
            row.add(ExportLetterhead.nullToEmpty(l.productCode()));
            row.add(ExportLetterhead.nullToEmpty(l.productName()));
            row.add(ExportLetterhead.nullToEmpty(l.unitName()));
            if (values) {
                row.add(qty(l.systemQty()));
            }
            row.add(qty(l.countedQty()));
            if (values) {
                row.add(qty(l.varianceQty()));
                row.add(ExportLetterhead.fmtAmt(l.unitCostAmount()));
                row.add(ExportLetterhead.fmtAmt(l.varianceValue()));
            }
            row.add(ExportLetterhead.nullToEmpty(l.reasonCode()));
            rows.add(row);

            if (l.countedQty() != null) {
                counted++;
            }
            if (l.varianceQty() != null && l.varianceQty().signum() != 0) {
                withVariance++;
            }
            if (l.varianceValue() != null) {
                if (l.varianceValue().signum() > 0) {
                    gains = gains.add(l.varianceValue());
                } else {
                    losses = losses.add(l.varianceValue());
                }
            }
        }

        List<String> totalsRow = null;
        List<String> footer = new ArrayList<>();
        int total = r.lines().size();
        footer.add("Items on count: " + total + "    Counted: " + counted
                + "    Not counted: " + (total - counted));
        if (values && posted) {
            BigDecimal net = gains.add(losses);
            totalsRow = new ArrayList<>();
            for (int i = 0; i < columns.size(); i++) {
                totalsRow.add("");
            }
            totalsRow.set(0, "TOTAL");
            // Variance value is the column before Reason.
            totalsRow.set(columns.size() - 2, ExportLetterhead.fmtAmt(net));
            footer.add("Items with a variance: " + withVariance
                    + "    Gains: " + ExportLetterhead.fmtAmt(gains)
                    + "    Losses: " + ExportLetterhead.fmtAmt(losses.negate())
                    + "    Net: " + ExportLetterhead.fmtAmt(net) + " " + r.currency());
        } else if (!posted) {
            footer.add("Not posted yet: no variance has been recorded.");
        }
        if (r.notes() != null && !r.notes().isBlank()) {
            footer.add("Notes: " + r.notes());
        }
        footer.add(ExportLetterhead.printFootprint(company, now));

        String title = posted ? "Stock Count Report" : "Stock Count Sheet";
        return new TabularRenderModel(title, headerLines, ExportLetterhead.generatedAt(now),
                columns, rows, totalsRow, footer, head != null ? head.logoDataUri() : null);
    }

    private static void addIf(List<String> lines, String label, String value) {
        if (value != null && !value.isBlank()) {
            lines.add(label + value);
        }
    }

    /** A quantity as typed: no trailing zeros, no exponent; null prints blank. */
    private static String qty(BigDecimal v) {
        return v != null ? v.stripTrailingZeros().toPlainString() : "";
    }

    /** An instant in the company's zone, as every printed date/time reads. */
    private static String stamp(Instant at, ZonedDateTime now) {
        if (at == null) {
            return "";
        }
        ZonedDateTime z = at.atZone(now.getZone());
        return z.format(ExportLetterhead.DATE_FMT) + " " + z.format(ExportLetterhead.TIME_FMT);
    }
}
