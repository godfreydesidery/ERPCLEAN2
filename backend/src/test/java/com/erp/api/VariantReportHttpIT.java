package com.erp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.Permission;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.repository.PermissionRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.service.UserRoleService;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed.Invoice;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The Stock and Sales by Variant endpoints through the real security chain, always as a NON-root
 * user: either code opens the report, and the figures of the code they lack never leave the server.
 */
@AutoConfigureMockMvc
class VariantReportHttpIT extends ReportQueryTestBase {

    private static final String URL = "/api/v1/reports/variants";

    @Autowired private MockMvc              mockMvc;
    @Autowired private PermissionResolver   permissionResolver;
    @Autowired private PermissionRepository permissions;
    @Autowired private RoleRepository       roles;
    @Autowired private UserRoleService      userRoleService;
    @Autowired private JwtService           jwtService;

    private String token;

    @BeforeEach
    void seedOneVariant() {
        permissionResolver.invalidate();
        long co = company.getId();
        long own = ownBranch.getId();
        long unit = seed.unit(co, "PCS");
        long product = seed.product(co, unit, "V1", "Phone X Black", null);
        long attribute = id("INSERT INTO product_attributes (uid, company_id, name) "
                + "VALUES (?, ?, 'Colour') RETURNING id", Ulid.next(), co);
        long value = id("INSERT INTO product_attribute_values (uid, company_id, attribute_id, value) "
                + "VALUES (?, ?, ?, 'Black') RETURNING id", Ulid.next(), co, attribute);
        long group = id("INSERT INTO product_variant_groups (uid, company_id, name) "
                + "VALUES (?, ?, 'Phone X') RETURNING id", Ulid.next(), co);
        jdbc.update("INSERT INTO product_variant_group_attributes (company_id, group_id, "
                + "attribute_id, position) VALUES (?, ?, ?, 0)", co, group, attribute);
        jdbc.update("INSERT INTO product_variants (product_id, company_id, group_id, variant_key) "
                + "VALUES (?, ?, ?, '1')", product, co, group);
        jdbc.update("INSERT INTO product_variant_values (company_id, product_id, attribute_id, "
                + "attribute_value_id) VALUES (?, ?, ?, ?)", co, product, attribute, value);
        seed.onHand(co, own, seed.location(co, own, "MAIN"), product, new BigDecimal("4321"),
                null, null, null, null);
        Invoice inv = seed.invoice(co, own, seed.customer(co, "W", "Walk-in"),
                seed.agent(co, "A", "Counter"), null, root.getId(), "FINALISED", at(1, 9));
        seed.line(inv, 1, product, unit, BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("8765"),
                BigDecimal.ZERO, BigDecimal.ZERO);

        token = jwtService.issueAccessToken(clerk, co, own).value();
        RequestContext.clear();
    }

    @Test
    void withNeitherCode_isRefused() throws Exception {
        grant("REPORT.EXPORT", "PRODUCT.VIEW");
        mockMvc.perform(request("")).andExpect(status().isForbidden());
        mockMvc.perform(request("/export")).andExpect(status().isForbidden());
    }

    @Test
    void withBothCodes_seesBothSides() throws Exception {
        grant("STOCK.VIEW", "SALES.INVOICE.VIEW");
        mockMvc.perform(request("")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockVisible").value(true))
                .andExpect(jsonPath("$.data.salesVisible").value(true))
                .andExpect(jsonPath("$.data.groups[0].variants[0].productCode").value("V1"))
                .andExpect(jsonPath("$.data.groups[0].onHand").value(4321))
                .andExpect(jsonPath("$.data.groups[0].salesAmount").value(8765));
        mockMvc.perform(request("/export")).andExpect(status().isForbidden());
    }

    @Test
    void stockOnly_neverReceivesSales_andNeedsNoDates() throws Exception {
        grant("STOCK.VIEW", "REPORT.EXPORT");
        String body = mockMvc.perform(get(URL).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.salesVisible").value(false))
                .andExpect(jsonPath("$.data.groups[0].onHand").value(4321))
                .andExpect(jsonPath("$.data.groups[0].salesAmount").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("8765");

        String csv = csv();
        assertThat(csv).contains("On Hand", "4,321", "Group total")
                .doesNotContain("Sales Amount", "Qty Sold", "8,765");
    }

    @Test
    void salesOnly_neverReceivesStock() throws Exception {
        grant("SALES.INVOICE.VIEW", "REPORT.EXPORT");
        String body = mockMvc.perform(request("")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockVisible").value(false))
                .andExpect(jsonPath("$.data.groups[0].onHand").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("4321");

        String csv = csv();
        assertThat(csv).contains("Sales Amount", "8,765.00").doesNotContain("On Hand", "4,321");
    }

    @Test
    void everyExportFormatDownloads_andMissingDatesAreExplained() throws Exception {
        grant("STOCK.VIEW", "SALES.INVOICE.VIEW", "REPORT.EXPORT");
        for (String format : new String[]{"PDF", "XLSX", "CSV"}) {
            byte[] file = mockMvc.perform(request("/export").param("format", format))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Disposition", containsString("attachment")))
                    .andReturn().getResponse().getContentAsByteArray();
            assertThat(file).as(format).isNotEmpty();
        }
        mockMvc.perform(get(URL).header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("Choose the dates this report should cover."));
    }

    // -------------------------------------------------------------------------

    private String csv() throws Exception {
        return new String(mockMvc.perform(request("/export").param("format", "CSV"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private MockHttpServletRequestBuilder request(String path) {
        return get(URL + path)
                .param("fromDate", today().minusDays(2).toString())
                .param("toDate", today().toString())
                .header("Authorization", "Bearer " + token);
    }

    private void grant(String... codes) {
        Set<Permission> held = Arrays.stream(codes)
                .map(c -> permissions.findByCode(c).orElseThrow())
                .collect(Collectors.toSet());
        Role role = new Role("VARIANT_READER", "Variant reader");
        role.setPermissions(held);
        role = roles.save(role);
        asRoot();
        try {
            userRoleService.grant(new GrantRoleRequest(
                    clerk.getUid(), role.getUid(), company.getUid(), null));
            permissionResolver.invalidate();
        } finally {
            RequestContext.clear();
        }
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
