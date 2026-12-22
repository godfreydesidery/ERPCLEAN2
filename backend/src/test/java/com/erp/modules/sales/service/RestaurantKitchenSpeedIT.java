package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.sales.domain.dto.RestaurantKitchenSpeedDto;
import com.erp.modules.sales.domain.dto.RestaurantKitchenSpeedDto.Row;
import com.erp.modules.sales.domain.dto.RestaurantPendingBillRowDto;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Kitchen speed (RST-G27) and pending-bill age (RST-G21) against real Postgres.
 *
 * <pre>
 *   Own branch, order RO-1 (OPEN, opened 3 h ago):
 *     Kitchen: sent 2 days ago 12:00, ready after 10 min and after 20 min; a third never marked
 *     Bar:     sent 2 days ago 12:00, ready after 4 min
 *     Kitchen: a voided item and an add-on (child) line — both left out
 *   Other branch, order RO-2: Kitchen item ready after 60 min
 * </pre>
 */
class RestaurantKitchenSpeedIT extends ReportQueryTestBase {

    @Autowired RestaurantKitchenSpeedQuery kitchenSpeed;
    @Autowired RestaurantReportQuery reports;

    private long product;
    private long unit;
    private int lineNo;

    @BeforeEach
    void seedKitchen() {
        long companyId = company.getId();
        unit = seed.unit(companyId, "PCS");
        product = seed.product(companyId, unit, "F1", "Chips", null);
        long kitchen = station(ownBranch.getId(), "Kitchen");
        long bar = station(ownBranch.getId(), "Bar");
        long otherKitchen = station(otherBranch.getId(), "Kitchen");

        long ro1 = order(ownBranch.getId(), "RO-1",
                OffsetDateTime.now().minusHours(3).minusMinutes(5));
        OffsetDateTime sent = at(2, 12);
        line(ro1, ownBranch.getId(), kitchen, sent, sent.plusMinutes(10), "SENT", null);
        line(ro1, ownBranch.getId(), kitchen, sent, sent.plusMinutes(20), "SENT", null);
        long parent = line(ro1, ownBranch.getId(), kitchen, sent, null, "SENT", null);
        line(ro1, ownBranch.getId(), kitchen, sent, sent.plusMinutes(90), "SENT", parent);
        line(ro1, ownBranch.getId(), bar, sent, sent.plusMinutes(4), "SENT", null);
        jdbc.update("INSERT INTO restaurant_order_lines (uid, restaurant_order_id, company_id, "
                        + "branch_id, line_no, product_id, unit_id, quantity, status, fire_round, "
                        + "prep_station_id, sent_at, voided_at, void_reason) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 1, 'VOIDED', 1, ?, ?, ?, 'x')",
                Ulid.next(), ro1, companyId, ownBranch.getId(), ++lineNo, product, unit, kitchen,
                sent, sent.plusMinutes(1));

        long ro2 = order(otherBranch.getId(), "RO-2", OffsetDateTime.now().minusMinutes(30));
        line(ro2, otherBranch.getId(), otherKitchen, sent, sent.plusMinutes(60), "SENT", null);
    }

    @Test
    void timesEveryReadyItemPerStationAndDay() {
        RestaurantKitchenSpeedDto r = kitchenSpeed.kitchenSpeed(company.getId(),
                today().minusDays(3), today(), null);

        Row kitchenRow = r.stations().stream().filter(x -> "Kitchen".equals(x.label()))
                .findFirst().orElseThrow();
        // own-branch kitchen 10, 20, not marked; other-branch kitchen 60
        assertThat(kitchenRow.linesSent()).isEqualTo(4);
        assertThat(kitchenRow.linesReady()).isEqualTo(3);
        assertThat(kitchenRow.avgMinutes()).isEqualByComparingTo("30");
        assertThat(kitchenRow.medianMinutes()).isEqualByComparingTo("20");
        assertThat(kitchenRow.maxMinutes()).isEqualByComparingTo("60");

        assertThat(r.days()).singleElement()
                .satisfies(d -> assertThat(d.label()).isEqualTo(today().minusDays(2).toString()));
        assertThat(r.total().linesSent()).isEqualTo(5);
        assertThat(r.total().linesReady()).isEqualTo(4);
    }

    @Test
    void branchLimitedCallerTimesOnlyTheirBranch() {
        asClerk();
        RestaurantKitchenSpeedDto r = kitchenSpeed.kitchenSpeed(company.getId(),
                today().minusDays(3), today(), null);

        Row kitchenRow = r.stations().stream().filter(x -> "Kitchen".equals(x.label()))
                .findFirst().orElseThrow();
        assertThat(kitchenRow.linesSent()).isEqualTo(3);
        assertThat(kitchenRow.maxMinutes()).isEqualByComparingTo("20");
    }

    @Test
    void pendingBillsCarryTheirAge() {
        RestaurantPendingBillRowDto ro1 = reports.pendingBills(company.getId(), null, null)
                .rows().stream().filter(x -> "RO-1".equals(x.orderNumber()))
                .findFirst().orElseThrow();

        assertThat(ro1.ageMinutes()).isBetween(184L, 187L);
    }

    // -------------------------------------------------------------------------

    private long station(long branchId, String name) {
        return jdbc.queryForObject("INSERT INTO prep_stations (uid, company_id, branch_id, name) "
                + "VALUES (?, ?, ?, ?) RETURNING id", Long.class,
                Ulid.next(), company.getId(), branchId, name);
    }

    private long order(long branchId, String number, OffsetDateTime openedAt) {
        return jdbc.queryForObject("INSERT INTO restaurant_orders (uid, company_id, branch_id, "
                + "order_number, order_type, opened_by, opened_at) "
                + "VALUES (?, ?, ?, ?, 'TAKEAWAY', ?, ?) RETURNING id", Long.class,
                Ulid.next(), company.getId(), branchId, number, root.getId(),
                openedAt.truncatedTo(ChronoUnit.SECONDS));
    }

    private long line(long orderId, long branchId, long station, OffsetDateTime sentAt,
                      OffsetDateTime readyAt, String status, Long parentId) {
        return jdbc.queryForObject("INSERT INTO restaurant_order_lines (uid, restaurant_order_id, "
                        + "company_id, branch_id, line_no, product_id, unit_id, quantity, status, "
                        + "fire_round, prep_station_id, sent_at, ready_at, parent_line_id) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, 1, ?, ?, ?, ?) RETURNING id",
                Long.class, Ulid.next(), orderId, company.getId(), branchId, ++lineNo, product,
                unit, status, station, sentAt, readyAt, parentId);
    }
}
