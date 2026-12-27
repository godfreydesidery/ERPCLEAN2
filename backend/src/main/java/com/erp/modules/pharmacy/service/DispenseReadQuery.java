package com.erp.modules.pharmacy.service;

import com.erp.modules.iam.service.UserLookupService;
import com.erp.modules.pharmacy.domain.dto.DispenseDto;
import com.erp.modules.pharmacy.domain.enums.DispenseKind;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The dispensing record with the invoice, product, patient and prescription it names. */
@Component
public class DispenseReadQuery {

    private static final String FROM = """
             FROM medicine_dispenses d
             JOIN sales_invoice_lines l ON l.id = d.sales_invoice_line_id
             JOIN sales_invoices i ON i.id = l.invoice_id
             JOIN products p ON p.id = d.product_id
             LEFT JOIN prescription_lines rl ON rl.id = d.prescription_line_id
             LEFT JOIN prescriptions rx ON rx.id = rl.prescription_id
             LEFT JOIN patients pa ON pa.id = rx.patient_id
             WHERE d.company_id = :companyId
            """;

    private static final String SELECT = """
            SELECT d.uid, d.entry_kind, d.dispensed_at, i.uid AS invoice_uid, i.invoice_number,
                   p.uid AS product_uid, p.name AS product_name, d.medicine_class, d.qty_in_base,
                   pa.uid AS patient_uid, rx.patient_name, rx.uid AS rx_uid, rx.prescription_number,
                   d.no_rx_reason, d.authorised_by, d.witnessed_by, d.dispensed_by,
                   d.collected_by_name, d.collected_by_id_no
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final UserLookupService users;

    public DispenseReadQuery(NamedParameterJdbcTemplate jdbc, UserLookupService users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    /** One branch's supplies, newest first. */
    public Page<DispenseDto> search(Long companyId, Long branchId, Instant from, Instant to,
                                    boolean withoutPrescription, Pageable page) {
        var args = new MapSqlParameterSource("companyId", companyId).addValue("branchId", branchId);
        StringBuilder where = new StringBuilder(" AND d.branch_id = :branchId");
        if (from != null) {
            where.append(" AND d.dispensed_at >= :from");
            args.addValue("from", Timestamp.from(from));
        }
        if (to != null) {
            where.append(" AND d.dispensed_at < :to");
            args.addValue("to", Timestamp.from(to));
        }
        if (withoutPrescription) {
            where.append(" AND d.prescription_line_id IS NULL");
        }
        Long total = jdbc.queryForObject("SELECT count(*)" + FROM + where, args, Long.class);
        args.addValue("limit", page.getPageSize()).addValue("offset", page.getOffset());
        List<DispenseDto> rows = read(SELECT + FROM + where
                + " ORDER BY d.dispensed_at DESC, d.id DESC LIMIT :limit OFFSET :offset", args);
        return new PageImpl<>(rows, page, total == null ? 0 : total);
    }

    public List<DispenseDto> forPatient(Long companyId, Long patientId) {
        return read(SELECT + FROM + " AND rx.patient_id = :patientId ORDER BY d.dispensed_at DESC, "
                + "d.id DESC", new MapSqlParameterSource("companyId", companyId)
                .addValue("patientId", patientId));
    }

    private record Row(DispenseDto dto, Long authorisedBy, Long witnessedBy, Long dispensedBy) {
    }

    private List<DispenseDto> read(String sql, MapSqlParameterSource args) {
        List<Row> rows = jdbc.query(sql, args, (rs, n) -> row(rs));
        Set<Long> ids = new HashSet<>();
        rows.forEach(r -> {
            ids.add(r.authorisedBy());
            ids.add(r.witnessedBy());
            ids.add(r.dispensedBy());
        });
        ids.remove(null);
        var names = ids.isEmpty() ? java.util.Map.<Long, String>of() : users.displayNamesByIds(ids);
        return rows.stream().map(r -> {
            DispenseDto d = r.dto();
            return new DispenseDto(d.uid(), d.kind(), d.dispensedAt(), d.invoiceUid(),
                    d.invoiceNumber(), d.productUid(), d.productName(), d.medicineClass(),
                    d.qtyInBase(), d.patientUid(), d.patientName(), d.prescriptionUid(),
                    d.prescriptionNumber(), d.noPrescriptionReason(), name(names, r.authorisedBy()),
                    name(names, r.witnessedBy()), name(names, r.dispensedBy()), d.collectedByName(),
                    d.collectedByIdNo());
        }).toList();
    }

    private static String name(java.util.Map<Long, String> names, Long id) {
        return id == null ? null : names.get(id);
    }

    private static Row row(ResultSet rs) throws SQLException {
        BigDecimal qty = rs.getBigDecimal("qty_in_base");
        DispenseDto dto = new DispenseDto(rs.getString("uid"),
                DispenseKind.valueOf(rs.getString("entry_kind")),
                rs.getTimestamp("dispensed_at").toInstant(), rs.getString("invoice_uid"),
                rs.getString("invoice_number"), rs.getString("product_uid"),
                rs.getString("product_name"), MedicineClass.valueOf(rs.getString("medicine_class")),
                qty, rs.getString("patient_uid"), rs.getString("patient_name"),
                rs.getString("rx_uid"), rs.getString("prescription_number"),
                rs.getString("no_rx_reason"), null, null, null, rs.getString("collected_by_name"),
                rs.getString("collected_by_id_no"));
        return new Row(dto, rs.getObject("authorised_by", Long.class),
                rs.getObject("witnessed_by", Long.class), rs.getObject("dispensed_by", Long.class));
    }
}
