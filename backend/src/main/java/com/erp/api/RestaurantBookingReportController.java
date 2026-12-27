package com.erp.api;

import static com.erp.api.RestaurantReportController.amt;
import static com.erp.api.RestaurantReportController.companyId;
import static com.erp.api.RestaurantReportController.count;
import static com.erp.api.RestaurantReportController.download;
import static com.erp.api.RestaurantReportController.header;
import static com.erp.api.RestaurantReportController.minutes;
import static com.erp.api.RestaurantReportController.text;

import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.export.TabularRenderModel;
import com.erp.modules.reporting.export.TabularRenderModel.Align;
import com.erp.modules.reporting.export.TabularRenderModel.Column;
import com.erp.modules.sales.domain.dto.RestaurantDeliveriesReportDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationsReportDto;
import com.erp.modules.sales.service.RestaurantBookingReportQuery;
import com.erp.platform.security.BranchReadGuard;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Deliveries and bookings reports (ADR-0085 C-5), gated like the other restaurant reports. */
@RestController
@RequestMapping("/api/v1/reports/restaurant")
public class RestaurantBookingReportController {

    private final RestaurantBookingReportQuery query;
    private final TabularExporter              exporter;
    private final BranchReadGuard              branchGuard;

    public RestaurantBookingReportController(RestaurantBookingReportQuery query,
                                             TabularExporter exporter,
                                             BranchReadGuard branchGuard) {
        this.query       = query;
        this.exporter    = exporter;
        this.branchGuard = branchGuard;
    }

    @GetMapping("/deliveries")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW')")
    public RestaurantDeliveriesReportDto deliveries(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid) {
        return query.deliveries(companyId(), from, to, branchUid);
    }

    @GetMapping("/deliveries/export")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportDeliveries(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        var d = query.deliveries(companyId(), from, to, branchUid);
        return download(exporter.export(new TabularRenderModel("Deliveries by Rider",
                header(d.company(), d.fromDate(), d.toDate(),
                        branchGuard.scopeHeaderLine(companyId(), branchUid), null, d.currency(),
                        false, List.of()),
                d.generatedAt(),
                List.of(new Column("Rider", Align.LEFT), new Column("Orders", Align.RIGHT),
                        new Column("Delivered", Align.RIGHT), new Column("Returned", Align.RIGHT),
                        new Column("Delivery fees", Align.RIGHT),
                        new Column("Average (min)", Align.RIGHT)),
                d.rows().stream().map(RestaurantBookingReportController::line).toList(),
                line(d.totals())), format));
    }

    private static List<String> line(RestaurantDeliveriesReportDto.Row r) {
        return List.of(text(r.riderName()), count(r.orders()), count(r.delivered()),
                count(r.returned()), amt(r.fees()), minutes(r.averageMinutes()));
    }

    @GetMapping("/reservations")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW')")
    public RestaurantReservationsReportDto reservations(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid) {
        return query.reservations(companyId(), from, to, branchUid);
    }

    @GetMapping("/reservations/export")
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> exportReservations(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        var d = query.reservations(companyId(), from, to, branchUid);
        return download(exporter.export(new TabularRenderModel("Table Bookings",
                header(d.company(), d.fromDate(), d.toDate(),
                        branchGuard.scopeHeaderLine(companyId(), branchUid), null, d.currency(),
                        false, List.of()),
                d.generatedAt(),
                List.of(new Column("Date", Align.LEFT), new Column("Booked", Align.RIGHT),
                        new Column("Seated", Align.RIGHT), new Column("No-show", Align.RIGHT),
                        new Column("Cancelled", Align.RIGHT), new Column("Guests", Align.RIGHT),
                        new Column("Deposits taken", Align.RIGHT),
                        new Column("Used", Align.RIGHT), new Column("Given back", Align.RIGHT),
                        new Column("Kept", Align.RIGHT)),
                d.rows().stream().map(RestaurantBookingReportController::line).toList(),
                line(d.totals())), format));
    }

    private static List<String> line(RestaurantReservationsReportDto.Row r) {
        return List.of(r.date(), count(r.booked()), count(r.seated()), count(r.noShow()),
                count(r.cancelled()), count(r.guests()), amt(r.depositsTaken()),
                amt(r.depositsUsed()), amt(r.depositsRefunded()), amt(r.depositsKept()));
    }
}
