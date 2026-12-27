package com.erp.modules.pharmacy.service;

import com.erp.modules.pharmacy.domain.dto.BatchBalanceDto;
import com.erp.modules.pharmacy.domain.dto.ControlledProductDto;
import com.erp.modules.pharmacy.domain.dto.ControlledRegisterRowDto;
import com.erp.modules.pharmacy.domain.dto.WaitingSaleDto;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The controlled-medicine register, read from the batch entries and stock movements that are the
 * stock itself (ADR-0087), so the two cannot disagree. Quantities are never copied.
 */
@Component
public class ControlledRegisterQuery {

    /*
     * Each movement is split into what its batches took and what no batch took; stock given a batch
     * later moves from "no batch" to that batch. The running balance is in posting order.
     */
    private static final String PARTS = """
            WITH parts AS (
              SELECT b.location_id, b.lot_number, b.expiry_date, e.quantity,
                     m.id AS movement_id, e.id AS entry_id,
                     COALESCE(m.created_at, e.created_at) AS posted_at,
                     COALESCE(m.movement_type, 'BATCH_ASSIGNED') AS movement_type,
                     m.source_document_type, m.source_document_uid
                FROM stock_batch_entries e
                JOIN stock_batches b ON b.id = e.stock_batch_id
                LEFT JOIN stock_movements m ON m.id = e.stock_movement_id
               WHERE b.company_id = :companyId AND b.branch_id = :branchId
                 AND b.product_id = :productId
              UNION ALL
              SELECT m.location_id, NULL, NULL, m.quantity - COALESCE(x.batched, 0), m.id, 0,
                     m.created_at, m.movement_type, m.source_document_type, m.source_document_uid
                FROM stock_movements m
                LEFT JOIN LATERAL (SELECT SUM(e.quantity) AS batched FROM stock_batch_entries e
                                    WHERE e.stock_movement_id = m.id) x ON TRUE
               WHERE m.company_id = :companyId AND m.branch_id = :branchId
                 AND m.product_id = :productId AND m.quantity <> COALESCE(x.batched, 0)
              UNION ALL
              SELECT b.location_id, NULL, NULL, -e.quantity, NULL, e.id, e.created_at,
                     'BATCH_ASSIGNED', NULL, NULL
                FROM stock_batch_entries e
                JOIN stock_batches b ON b.id = e.stock_batch_id
               WHERE b.company_id = :companyId AND b.branch_id = :branchId
                 AND b.product_id = :productId AND e.entry_kind = 'ASSIGN'
            ), running AS (
              SELECT parts.*, SUM(quantity) OVER (
                       PARTITION BY location_id, lot_number
                       ORDER BY posted_at, movement_id, entry_id
                       ROWS UNBOUNDED PRECEDING) AS balance
                FROM parts
            )
            """;

    private static final String ROWS = PARTS + """
            SELECT r.posted_at, loc.uid AS location_uid, loc.name AS location_name, r.lot_number,
                   r.expiry_date, r.movement_type, r.source_document_type, r.quantity, r.balance,
                   COALESCE(si.invoice_number, dn.delivery_number, gr.receipt_number,
                            wo.write_off_number, tr.transfer_number) AS document_number,
                   cu.display_name AS customer_name,
                   who.patient_name, who.prescriber_name, who.prescriber_reg_no,
                   who.prescription_number, who.dispensed_by, who.witnessed_by
              FROM running r
              JOIN stock_locations loc ON loc.id = r.location_id
              LEFT JOIN sales_invoices si ON si.uid = r.source_document_uid
                   AND si.company_id = :companyId
              LEFT JOIN deliveries dn ON dn.uid = r.source_document_uid
                   AND dn.company_id = :companyId
              LEFT JOIN goods_receipts gr ON gr.uid = r.source_document_uid
                   AND gr.company_id = :companyId
              LEFT JOIN stock_write_offs wo ON wo.uid = r.source_document_uid
                   AND wo.company_id = :companyId
              LEFT JOIN stock_transfers tr ON tr.uid = r.source_document_uid
                   AND tr.company_id = :companyId
              LEFT JOIN customers cu ON cu.id = COALESCE(dn.customer_id, si.customer_id)
              LEFT JOIN LATERAL (
                   SELECT string_agg(DISTINCT rx.patient_name, ', ') AS patient_name,
                          string_agg(DISTINCT rx.prescriber_name, ', ') AS prescriber_name,
                          string_agg(DISTINCT rx.prescriber_reg_no, ', ') AS prescriber_reg_no,
                          string_agg(DISTINCT rx.prescription_number, ', ') AS prescription_number,
                          MAX(d.dispensed_by) AS dispensed_by, MAX(d.witnessed_by) AS witnessed_by
                     FROM medicine_dispenses d
                     LEFT JOIN prescription_lines rl ON rl.id = d.prescription_line_id
                     LEFT JOIN prescriptions rx ON rx.id = rl.prescription_id
                    WHERE d.company_id = :companyId AND d.product_id = :productId
                      AND d.source_uid = r.source_document_uid
              ) who ON TRUE
             WHERE (CAST(:from AS timestamptz) IS NULL OR r.posted_at >= :from)
               AND (CAST(:to AS timestamptz) IS NULL OR r.posted_at < :to)
             ORDER BY r.posted_at, r.movement_id, r.entry_id
             LIMIT 5000
            """;

    private static final String BALANCES = PARTS + """
            SELECT loc.uid AS location_uid, loc.name AS location_name, r.lot_number,
                   MAX(r.expiry_date) AS expiry_date, SUM(r.quantity) AS quantity
              FROM running r
              JOIN stock_locations loc ON loc.id = r.location_id
             GROUP BY loc.uid, loc.name, r.lot_number
            HAVING SUM(r.quantity) <> 0
             ORDER BY loc.name, r.lot_number
            """;

    private static final String WAITING = """
            SELECT i.uid, i.invoice_number, i.finalised_at, SUM(l.qty_in_base) AS qty
              FROM sales_invoices i
              JOIN sales_invoice_lines l ON l.invoice_id = i.id
             WHERE i.company_id = :companyId AND i.branch_id = :branchId
               AND i.status = 'FINALISED' AND i.origin IN ('DIRECT', 'POS')
               AND l.product_id = :productId
               AND NOT EXISTS (SELECT 1 FROM stock_movements m
                                WHERE m.company_id = :companyId AND m.product_id = :productId
                                  AND m.source_document_uid = i.uid)
             GROUP BY i.uid, i.invoice_number, i.finalised_at
             ORDER BY i.finalised_at
            """;

    private static final String PRODUCTS = """
            SELECT p.id, p.uid, p.code, p.name, m.generic_name, m.strength, m.dosage_form,
                   u.name AS unit_name,
                   COALESCE((SELECT SUM(s.quantity) FROM stock_on_hand s
                              WHERE s.company_id = :companyId AND s.branch_id = :branchId
                                AND s.product_id = p.id), 0) AS on_hand
              FROM product_medicines m
              JOIN products p ON p.id = m.product_id
              LEFT JOIN units_of_measure u ON u.id = p.base_unit_id
             WHERE m.company_id = :companyId AND m.controlled_since IS NOT NULL
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ControlledRegisterQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A row with the ids of the people, to be named by the caller. */
    record Entry(ControlledRegisterRowDto row, Long dispensedBy, Long witnessedBy) {
    }

    List<Entry> rows(Long companyId, Long branchId, Long productId, Instant from, Instant to) {
        var args = args(companyId, branchId, productId)
                .addValue("from", from == null ? null : Timestamp.from(from))
                .addValue("to", to == null ? null : Timestamp.from(to));
        return jdbc.query(ROWS, args, (rs, n) -> {
            java.sql.Date expiry = rs.getDate("expiry_date");
            return new Entry(new ControlledRegisterRowDto(
                    rs.getTimestamp("posted_at").toInstant(), rs.getString("location_uid"),
                    rs.getString("location_name"), rs.getString("lot_number"),
                    expiry == null ? null : expiry.toLocalDate(), rs.getString("movement_type"),
                    rs.getString("source_document_type"), rs.getString("document_number"),
                    rs.getBigDecimal("quantity"), rs.getBigDecimal("balance"),
                    rs.getString("patient_name"), rs.getString("prescriber_name"),
                    rs.getString("prescriber_reg_no"), rs.getString("prescription_number"),
                    rs.getString("customer_name"), null, null),
                    rs.getObject("dispensed_by", Long.class),
                    rs.getObject("witnessed_by", Long.class));
        });
    }

    List<BatchBalanceDto> balances(Long companyId, Long branchId, Long productId) {
        return jdbc.query(BALANCES, args(companyId, branchId, productId), (rs, n) -> {
            java.sql.Date expiry = rs.getDate("expiry_date");
            return new BatchBalanceDto(rs.getString("location_uid"), rs.getString("location_name"),
                    rs.getString("lot_number"), expiry == null ? null : expiry.toLocalDate(),
                    rs.getBigDecimal("quantity"));
        });
    }

    List<WaitingSaleDto> waiting(Long companyId, Long branchId, Long productId) {
        return jdbc.query(WAITING, args(companyId, branchId, productId), (rs, n) -> {
            Timestamp at = rs.getTimestamp("finalised_at");
            return new WaitingSaleDto(rs.getString("uid"), rs.getString("invoice_number"),
                    at == null ? null : at.toInstant(), rs.getBigDecimal("qty"));
        });
    }

    /** Medicines that are or once were controlled; one when {@code productId} is given. */
    List<ControlledProductDto> products(Long companyId, Long branchId, Long productId) {
        var args = args(companyId, branchId, productId);
        String sql = PRODUCTS + (productId == null ? "" : " AND p.id = :productId")
                + " ORDER BY p.name";
        return jdbc.query(sql, args, (rs, n) -> new ControlledProductDto(rs.getLong("id"),
                rs.getString("uid"), rs.getString("code"), rs.getString("name"),
                rs.getString("generic_name"), rs.getString("strength"), rs.getString("dosage_form"),
                rs.getString("unit_name"), rs.getBigDecimal("on_hand")));
    }

    /** What the book says is in one batch (or with no batch) at one location. */
    BigDecimal book(Long companyId, Long branchId, Long locationId, Long productId,
                    String lotNumber) {
        var args = args(companyId, branchId, productId).addValue("locationId", locationId)
                .addValue("lot", lotNumber);
        String batches = "COALESCE((SELECT SUM(qty_on_hand) FROM stock_batches WHERE company_id = "
                + ":companyId AND location_id = :locationId AND product_id = :productId";
        String sql = lotNumber != null
                ? "SELECT " + batches + " AND lot_number = :lot), 0)"
                : "SELECT COALESCE((SELECT SUM(quantity) FROM stock_on_hand WHERE company_id = "
                        + ":companyId AND location_id = :locationId AND product_id = :productId), 0) - "
                        + batches + "), 0)";
        return jdbc.queryForObject(sql, args, BigDecimal.class);
    }

    private static MapSqlParameterSource args(Long companyId, Long branchId, Long productId) {
        return new MapSqlParameterSource("companyId", companyId)
                .addValue("branchId", branchId)
                .addValue("productId", productId);
    }
}
