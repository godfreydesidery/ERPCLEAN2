package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.sales.domain.dto.CreateRestaurantTableRequest;
import com.erp.modules.sales.domain.dto.MergeRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationRequest;
import com.erp.modules.sales.domain.dto.RestaurantTableDto;
import com.erp.modules.sales.domain.dto.SeatReservationRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

/** Table bookings (ADR-0085 C-1) against a real Postgres. */
class RestaurantReservationIT extends RestaurantServiceITBase {

    private static final String URL = "/api/v1/restaurant/reservations";

    @Autowired private RestaurantReservationService reservations;
    @Autowired private RestaurantBookingReportQuery bookingReports;

    private final Instant base = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

    private RestaurantReservationRequest at(int fromHour, int untilHour, String... tableUids) {
        return booking(base.plus(Duration.ofHours(fromHour)), base.plus(Duration.ofHours(untilHour)),
                tableUids);
    }

    private static RestaurantReservationRequest booking(Instant from, Instant until, String... tables) {
        return new RestaurantReservationRequest(null, " Amani Party ", "0700000000", (short) 6, from,
                until, List.of(tables), "Window seat");
    }

    private RestaurantReservationRequest running(String... tables) {
        return booking(Instant.now().minusSeconds(600), Instant.now().plusSeconds(3600), tables);
    }

    @Test
    void booking_holdsItsTables_forItsTimeOnly() {
        as(waiter);
        RestaurantReservationDto r = reservations.create(at(0, 2, table1.uid(), table2.uid()));
        assertThat(r.number()).isEqualTo("RSV-0001");
        assertThat(r.guestName()).isEqualTo("Amani Party");
        assertThat(r.status()).isEqualTo(RestaurantReservationStatus.BOOKED);
        assertThat(r.tables()).extracting(RestaurantReservationDto.Table::name).containsExactly("T1", "T2");
        assertThat(r.depositHeld()).isEqualByComparingTo("0");
        assertThat(r.deposits()).isEmpty();
        assertThat(r.currency()).hasSize(3);

        assertThatThrownBy(() -> reservations.create(at(1, 3, table2.uid())))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Table T2 is already booked").hasMessageContaining("RSV-0001");
        // Back to back is not an overlap.
        RestaurantReservationDto next = reservations.create(at(2, 4, table2.uid()));
        // Moving a booking: its own time does not count against it, another one's does.
        assertThat(reservations.update(next.uid(), at(3, 5, table2.uid())).reservedFrom())
                .isEqualTo(base.plus(Duration.ofHours(3)));
        assertThatThrownBy(() -> reservations.update(next.uid(), at(1, 5, table2.uid())))
                .isInstanceOf(ConflictException.class);
        // Giving a table up frees it.
        reservations.update(r.uid(), at(0, 2, table1.uid()));
        assertThat(reservations.create(at(0, 2, table2.uid())).tables()).hasSize(1);
        reservations.cancel(r.uid(), "Changed plans");
        assertThat(reservations.create(at(0, 2, table1.uid())).status())
                .isEqualTo(RestaurantReservationStatus.BOOKED);
        assertThatThrownBy(() -> reservations.update(r.uid(), at(0, 2)))
                .hasMessageContaining("was cancelled");
    }

    @Test
    void twoPeopleBookingOneTableAtOnce_onlyOneGetsIt() throws Exception {
        for (int round = 0; round < 5; round++) {
            int hour = round * 3;
            var barrier = new CyclicBarrier(2);
            List<String> outcomes = new ArrayList<>();
            try (var pool = Executors.newFixedThreadPool(2)) {
                List<Callable<String>> both = new ArrayList<>();
                // Listed in opposite orders: the tables are locked in id order, so no deadlock.
                for (var tables : List.of(new String[] {table1.uid(), table2.uid()},
                        new String[] {table2.uid(), table1.uid()})) {
                    both.add(() -> {
                        as(waiter);
                        try {
                            barrier.await();
                            return reservations.create(at(hour, hour + 2, tables)).number();
                        } catch (ConflictException ex) {
                            return "refused";
                        } finally {
                            RequestContext.clear();
                        }
                    });
                }
                for (Future<String> f : pool.invokeAll(both)) {
                    outcomes.add(f.get());
                }
            }
            assertThat(outcomes).as("round " + round).filteredOn("refused"::equals).hasSize(1);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurant_reservations", Long.class))
                .isEqualTo(5);
    }

    @Test
    void seating_opensTheGuestsOrder_andTheTableStopsShowingTheBooking() {
        as(waiter);
        assertThat(table(table1).nextReservation()).isNull();
        RestaurantReservationDto r = reservations.create(running(table1.uid()));
        reservations.create(at(0, 2, table2.uid()));
        assertThat(table(table1).nextReservation()).satisfies(n -> {
            assertThat(n.uid()).isEqualTo(r.uid());
            assertThat(n.guestName()).isEqualTo("Amani Party");
            assertThat(n.partySize()).isEqualTo((short) 6);
        });
        assertThat(table(table2).nextReservation()).as("tomorrow is too far away").isNull();

        RestaurantOrderDto order = reservations.seat(r.uid(), null);
        assertThat(order.tableUid()).isEqualTo(table1.uid());
        assertThat(order.orderType()).isEqualTo(RestaurantOrderType.DINE_IN);
        assertThat(order.guestCount()).isEqualTo((short) 6);
        assertThat(order.customerName()).isEqualTo("Amani Party");
        assertThat(order.delivery()).isNull();
        assertThat(reservations.get(r.uid())).satisfies(d -> {
            assertThat(d.status()).isEqualTo(RestaurantReservationStatus.SEATED);
            assertThat(d.orderUid()).isEqualTo(order.uid());
        });
        assertThat(table(table1).nextReservation()).isNull();
        assertThatThrownBy(() -> reservations.seat(r.uid(), null)).hasMessageContaining("already seated");
        assertThatThrownBy(() -> reservations.cancel(r.uid(), "x")).hasMessageContaining("already seated");

        // While they sit there the table is still taken; once their order is closed it is free.
        assertThatThrownBy(() -> reservations.create(running(table1.uid())))
                .isInstanceOf(ConflictException.class);
        orders.cancel(order.uid(), null);
        assertThat(reservations.create(running(table1.uid())).number()).isNotBlank();
    }

    @Test
    void seatingElsewhere_andAMergedOrder_keepTheBookingWithTheGuests() {
        as(waiter);
        RestaurantReservationDto r = reservations.create(at(0, 2));
        assertThatThrownBy(() -> reservations.seat(r.uid(), null)).hasMessageContaining("Choose a table");
        RestaurantOrderDto seated = reservations.seat(r.uid(), new SeatReservationRequest(table2.uid(), null));
        assertThat(seated.tableUid()).isEqualTo(table2.uid());

        RestaurantOrderDto friends = orders.open(new CreateRestaurantOrderRequest(null, table1.uid(), null, null));
        orders.merge(friends.uid(), new MergeRestaurantOrderRequest(seated.uid()));
        assertThat(reservations.get(r.uid()).orderUid()).isEqualTo(friends.uid());
    }

    @Test
    void noShow_onlyOnceItsTimeHasCome() {
        as(waiter);
        RestaurantReservationDto later = reservations.create(at(0, 2, table1.uid()));
        assertThatThrownBy(() -> reservations.noShow(later.uid())).hasMessageContaining("not started yet");
        RestaurantReservationDto now = reservations.create(running(table1.uid()));
        assertThat(reservations.noShow(now.uid()).status()).isEqualTo(RestaurantReservationStatus.NO_SHOW);
        assertThat(reservations.create(running(table1.uid())).number()).isNotBlank();
        assertThatThrownBy(() -> reservations.seat(now.uid(), null)).hasMessageContaining("no-show");
    }

    @Test
    void wrongTimesAndTables_areRefused() {
        as(waiter);
        assertThatThrownBy(() -> reservations.create(at(2, 2, table1.uid())))
                .hasMessageContaining("must end after it starts");
        assertThatThrownBy(() -> reservations.create(booking(Instant.now().minusSeconds(7200),
                Instant.now().minusSeconds(60), table1.uid()))).hasMessageContaining("already passed");
        assertThatThrownBy(() -> reservations.create(at(0, 1, "01NOSUCHTABLE0000000000000")))
                .isInstanceOf(NotFoundException.class);
        setRootCtx();
        RestaurantTableDto elsewhere = setup.createTable(new CreateRestaurantTableRequest(
                otherBranch.getUid(), "X1", (short) 2, null, 1));
        as(waiter);
        assertThatThrownBy(() -> reservations.create(at(0, 1, elsewhere.uid())))
                .hasMessageContaining("another branch");
    }

    @Test
    void otherBranchAndOtherCompany_areRefused() {
        setRootCtx();
        RestaurantReservationDto there = reservations.create(new RestaurantReservationRequest(
                otherBranch.getUid(), "Guest", null, (short) 2, base, base.plusSeconds(3600), null, null));
        as(waiter);
        assertThatThrownBy(() -> reservations.get(there.uid())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> reservations.cancel(there.uid(), "x")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> reservations.list(otherBranch.getUid(), null, null, null))
                .isInstanceOf(ForbiddenException.class);

        Organisation org2 = organisations.save(new Organisation("Another Org"));
        Company c2 = companies.save(new Company(org2, "OTH", "Another Company"));
        Branch b2 = branches.save(new Branch(c2, "OT1", "Another Branch"));
        RequestContext.set(new RequestContext.Principal(waiter.getId(), "svc_waiter", false,
                c2.getId(), b2.getId(), null, org2.getId()));
        assertThatThrownBy(() -> reservations.get(there.uid())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> reservations.seat(there.uid(), null)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void listAndReport_goByTheDayOfTheBooking() throws Exception {
        as(waiter);
        RestaurantReservationDto now = reservations.create(running(table1.uid()));
        reservations.noShow(now.uid());
        reservations.cancel(reservations.create(at(0, 1, table1.uid())).uid(), "Rain");
        ZoneId zone = ZoneId.of("Africa/Dar_es_Salaam");
        LocalDate day = LocalDate.ofInstant(now.reservedFrom(), zone);
        LocalDate next = LocalDate.ofInstant(base, zone);
        assertThat(reservations.list(null, day, day, null)).extracting(RestaurantReservationDto::uid)
                .containsExactly(now.uid());
        assertThat(reservations.list(null, day, next, null)).hasSize(2);
        assertThat(reservations.list(null, day, next, List.of(RestaurantReservationStatus.CANCELLED)))
                .singleElement().satisfies(r -> assertThat(r.cancelReason()).isEqualTo("Rain"));

        setRootCtx();
        var report = bookingReports.reservations(company.getId(), day, next, branch.getUid());
        assertThat(report.rows()).hasSize(2);
        assertThat(report.totals().booked()).isEqualTo(2);
        assertThat(report.totals().noShow()).isEqualTo(1);
        assertThat(report.totals().cancelled()).isEqualTo(1);
        assertThat(report.totals().seated()).isZero();
        assertThat(report.totals().guests()).isEqualTo(12);
        assertThat(report.totals().depositsTaken()).isEqualByComparingTo("0");

        String url = "/api/v1/reports/restaurant/reservations";
        String range = "?from=" + day + "&to=" + next;
        assertThat(http(manager, HttpMethod.GET, url + range, null).data().path("totals")
                .path("booked").asInt()).isEqualTo(2);
        var csv = http(manager, HttpMethod.GET, url + "/export" + range + "&format=CSV", null);
        assertThat(csv.status()).isEqualTo(200);
        assertThat(csv.raw()).contains("Deposits taken");
        assertThat(http(waiter, HttpMethod.GET, url + range, null).status()).isEqualTo(403);
    }

    @Test
    void overHttp_waiterCashierAndManagerBook_andTheShapesAreTheContract() throws Exception {
        Map<String, Object> body = Map.of("guestName", "Amani", "partySize", 4,
                "reservedFrom", base.toString(), "reservedUntil", base.plusSeconds(3600).toString(),
                "tableUids", List.of(table1.uid()));
        var made = http(waiter, HttpMethod.POST, URL, body);
        assertThat(made.status()).as(made.raw()).isEqualTo(201);
        assertThat(made.data().path("tables").get(0).path("name").asText()).isEqualTo("T1");
        assertThat(made.data().path("depositHeld").isNumber()).isTrue();
        assertThat(made.data().path("reservedFrom").asText()).isEqualTo(base.toString());
        String uid = made.data().path("uid").asText();

        var clash = http(cashier(), HttpMethod.POST, URL, body);
        assertThat(clash.status()).isEqualTo(409);
        assertThat(clash.raw()).contains("already booked");
        assertThat(http(cashier(), HttpMethod.PUT, URL + "/uid/" + uid, body).status()).isEqualTo(200);
        var seated = http(manager, HttpMethod.POST, URL + "/uid/" + uid + "/seat", null);
        assertThat(seated.status()).as(seated.raw()).isEqualTo(200);
        assertThat(seated.data().path("orderType").asText()).isEqualTo("DINE_IN");
        assertThat(http(waiter, HttpMethod.POST, URL + "/uid/" + uid + "/cancel", Map.of()).status())
                .as("a reason is needed").isEqualTo(400);
        assertThat(http(waiter, HttpMethod.GET, URL + "?from=" + LocalDate.ofInstant(base,
                ZoneId.of("Africa/Dar_es_Salaam")), null).data()).hasSize(1);
    }

    private RestaurantTableDto table(RestaurantTableDto t) {
        return setup.listTables(null).stream().filter(x -> x.uid().equals(t.uid())).findFirst().orElseThrow();
    }
}
