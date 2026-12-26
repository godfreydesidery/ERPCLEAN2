package com.erp.api;

import com.erp.modules.iam.domain.dto.DutyConflictDto;
import com.erp.modules.iam.service.DutyConflictService;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Who can do both halves of something that should take two people (ADR-0084 B-4). */
@RestController
@RequestMapping("/api/v1/reports/access/duty-conflicts")
public class DutyConflictReportController {

    private final DutyConflictService service;
    private final TabularExporter     exporter;
    private final ExportLetterhead    letterhead;

    public DutyConflictReportController(DutyConflictService service, TabularExporter exporter,
                                        ExportLetterhead letterhead) {
        this.service    = service;
        this.exporter   = exporter;
        this.letterhead = letterhead;
    }

    @GetMapping
    @PreAuthorize("@perm.has('AUDIT.VIEW')")
    public List<DutyConflictDto> list(@RequestParam Long companyId) {
        return service.find(companyId);
    }

    @GetMapping("/export")
    @PreAuthorize("@perm.has('AUDIT.VIEW')")
    public ResponseEntity<byte[]> export(@RequestParam Long companyId) {
        List<List<String>> rows = service.find(companyId).stream()
                .map(c -> List.of(ExportLetterhead.nullToEmpty(c.displayName()), c.username(), c.title(),
                        c.permissionA(), c.permissionB(), String.join(", ", c.viaRoles())))
                .toList();
        List<Column> columns = List.of(
                new Column("Name", Align.LEFT), new Column("Username", Align.LEFT),
                new Column("Conflict", Align.LEFT), new Column("Permission A", Align.LEFT),
                new Column("Permission B", Align.LEFT), new Column("Roles", Align.LEFT));
        return ExportLetterhead.download(exporter.export(new TabularRenderModel("Duty Conflicts",
                ExportLetterhead.companyLines(letterhead.forCompany(companyId).company()),
                ExportLetterhead.generatedAt(letterhead.now(companyId)), columns, rows, null),
                ExportFormat.CSV));
    }
}
