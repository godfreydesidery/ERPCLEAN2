package com.erp.modules.purchases.service;

import com.erp.modules.purchases.domain.dto.LastReceiptDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The latest receipt from a supplier, in the branches the caller may read (ADR-0093). */
@Component
@Transactional(readOnly = true)
public class LastReceiptQuery {

    private final JdbcTemplate    jdbc;
    private final ScopeGuard      scopeGuard;
    private final BranchReadGuard branchGuard;

    public LastReceiptQuery(JdbcTemplate jdbc, ScopeGuard scopeGuard, BranchReadGuard branchGuard) {
        this.jdbc        = jdbc;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
    }

    private record Header(Long id, String number, OffsetDateTime receivedAt) {}

    public Optional<LastReceiptDto> lastFrom(String companyUid, String supplierUid) {
        Long companyId = jdbc.queryForList("SELECT id FROM companies WHERE uid = ?", Long.class,
                companyUid).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Company not found."));
        RequestContext.Principal caller = RequestContext.get();
        scopeGuard.assertCanActIn(caller, companyId);

        List<Header> found = jdbc.query("SELECT gr.id, gr.receipt_number, gr.received_at"
                        + " FROM goods_receipts gr JOIN suppliers s ON s.id = gr.supplier_id"
                        + " WHERE gr.company_id = ? AND s.company_id = gr.company_id AND s.uid = ?"
                        + " AND gr.status = 'RECEIVED'"
                        + branchGuard.readScope(caller, companyId, null).sql("gr.branch_id")
                        + " ORDER BY gr.received_at DESC, gr.id DESC LIMIT 1",
                (rs, n) -> new Header(rs.getLong("id"), rs.getString("receipt_number"),
                        rs.getObject("received_at", OffsetDateTime.class)),
                companyId, supplierUid);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Header last = found.get(0);
        List<LastReceiptDto.Line> lines = new ArrayList<>();
        List<String> currencies = new ArrayList<>();
        int[] leftOut = {0};
        jdbc.query("SELECT p.uid AS product_uid, p.code, p.name, p.status, u.uid AS unit_uid,"
                        + " u.name AS unit_name, l.received_qty, l.unit_cost_amount, l.currency"
                        + " FROM goods_receipt_lines l JOIN products p ON p.id = l.product_id"
                        + " JOIN units_of_measure u ON u.id = l.unit_id"
                        + " WHERE l.goods_receipt_id = ? ORDER BY l.line_no",
                rs -> {
                    currencies.add(rs.getString("currency"));
                    if (!"ACTIVE".equals(rs.getString("status"))) {
                        leftOut[0]++;
                        return;
                    }
                    lines.add(new LastReceiptDto.Line(rs.getString("product_uid"),
                            rs.getString("code"), rs.getString("name"), rs.getString("unit_uid"),
                            rs.getString("unit_name"), rs.getBigDecimal("received_qty"),
                            rs.getBigDecimal("unit_cost_amount")));
                }, last.id());
        return Optional.of(new LastReceiptDto(last.number(),
                last.receivedAt() == null ? null : last.receivedAt().toInstant(),
                currencies.isEmpty() ? null : currencies.get(0), leftOut[0], lines));
    }
}
