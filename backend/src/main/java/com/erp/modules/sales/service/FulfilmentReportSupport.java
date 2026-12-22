package com.erp.modules.sales.service;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import com.erp.platform.common.api.NotFoundException;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Shared plumbing for the order-fulfilment lists (Delivered not invoiced, Backorders): the company
 * letterhead and zone, and company-scoped resolution of a filter uid. Scalar native SQL — customers
 * and branches belong to other modules.
 */
@Component
public class FulfilmentReportSupport {

    private static final String DEFAULT_TIME_ZONE = "Africa/Dar_es_Salaam";

    private final JdbcTemplate jdbc;

    public FulfilmentReportSupport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Company(ReportCompanyHeaderDto header, ZoneId zone) {}

    record Ref(Long id, String name) {}

    Company loadCompany(Long companyId) {
        List<Company> found = jdbc.query("""
                SELECT name, legal_name, tax_id, vrn, contact_phone, contact_email,
                       address_line1, address_line2, city, region, country, time_zone
                FROM companies WHERE id = ?
                """,
                (rs, n) -> {
                    String tz = rs.getString("time_zone");
                    return new Company(new ReportCompanyHeaderDto(
                            rs.getString("name"), rs.getString("legal_name"),
                            rs.getString("address_line1"), rs.getString("address_line2"),
                            rs.getString("city"), rs.getString("region"), rs.getString("country"),
                            rs.getString("contact_phone"), rs.getString("contact_email"),
                            rs.getString("tax_id"), rs.getString("vrn")),
                            ZoneId.of(tz != null && !tz.isBlank() ? tz : DEFAULT_TIME_ZONE));
                },
                companyId);
        if (found.isEmpty()) {
            throw new NotFoundException("Company not found.");
        }
        return found.get(0);
    }

    /**
     * Resolves an optional filter uid TOGETHER with the company: an unknown or foreign uid is a 404,
     * never a filter that silently widens to "all". {@code table}/{@code nameColumn} are constants.
     */
    Ref resolve(String table, String nameColumn, String uid, Long companyId, String entityName) {
        if (uid == null || uid.isBlank()) {
            return null;
        }
        List<Ref> found = jdbc.query("SELECT id, " + nameColumn + " AS name FROM " + table
                        + " WHERE uid = ? AND company_id = ?",
                (rs, n) -> new Ref(rs.getLong("id"), rs.getString("name")), uid.trim(), companyId);
        if (found.isEmpty()) {
            throw NotFoundException.of(entityName, uid);
        }
        return found.get(0);
    }
}
