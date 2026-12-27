package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.MoneyDto;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.KeepDepositRequest;
import com.erp.modules.sales.domain.dto.MergeRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosExchangeRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.QuoteRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.ReconcileSessionRequest;
import com.erp.modules.sales.domain.dto.RefundDepositRequest;
import com.erp.modules.sales.domain.dto.RestaurantDepositDto;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantPaymentDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationRequest;
import com.erp.modules.sales.domain.dto.SetPosTenderAccountRequest;
import com.erp.modules.sales.domain.dto.TakeDepositRequest;
import com.erp.modules.sales.domain.dto.TenderSubtotalDto;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.dto.XReadDto;
import com.erp.modules.sales.domain.enums.RestaurantDepositEntryType;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

/**
 * Deposits on table bookings (ADR-0085 C-2): the ledger, the cash book, the drawer and the bill. One
 * plate of tacos is 14,160 with VAT (12,000 + 2,160).
 */
class RestaurantDepositIT extends RestaurantServiceITBase {

    private static final String URL = "/api/v1/restaurant/reservations";
    private static final String CASH = "CASH";
    private static final String HELD = "2420";

    @Autowired private RestaurantReservationService reservations;
    @Autowired private RestaurantDepositService deposits;
    @Autowired private RestaurantDepositLedger ledger;
    @Autowired private RestaurantBookingReportQuery bookingReports;
    @Autowired private SalesInvoiceService invoices;
    @Autowired private PosTenderAccountService tenderAccounts;
    @Autowired private PosExchangeService exchanges;
    @Autowired private PosOfflineSyncService offline;

    private int keys;

    @BeforeEach
    void foodInStock() {
        stock(tacos, latte);
        setCashierCtx();
    }

    // ------------------------------------------------------------------ helpers

    private RestaurantReservationDto booking(String... tables) {
        return reservations.create(new RestaurantReservationRequest(null, "Amani Party", "0700000000",
                (short) 4, Instant.now().minusSeconds(600), Instant.now().plusSeconds(3600),
                List.of(tables), null));
    }

    private RestaurantReservationDto take(RestaurantReservationDto b, TenderType tender, String amount) {
        return deposits.take(b.uid(), "take-" + ++keys, new TakeDepositRequest(sessionUid, tender,
                new BigDecimal(amount), null, null, null));
    }

    private RestaurantReservationDto refund(String uid, String key, String amount, String approver) {
        return deposits.refund(uid, key, new RefundDepositRequest(sessionUid,
                amount == null ? null : new BigDecimal(amount), "Changed plans", approver, null));
    }

    /** Seats the guests and serves them one plate of tacos: 14,160. */
    private RestaurantOrderDto seatWithTacos(RestaurantReservationDto b) {
        RestaurantOrderDto order = reservations.seat(b.uid(), null);
        return orders.addLine(order.uid(), item(tacos));
    }

    private RestaurantPaymentDto pay(RestaurantOrderDto order, String key,
                                     List<PosSaleRequest.PosTender> tenders) {
        return orders.pay(order.uid(), key, new PayRestaurantOrderRequest(sessionUid, customerId, "TZS",
                tenders, null, new BigDecimal("14160"), null, null, null, null, null, null, null, null,
                null, true));
    }

    private static PosSaleRequest.PosTender tender(TenderType type, String amount) {
        return new PosSaleRequest.PosTender(type, new BigDecimal(amount), null, null, null, null, null);
    }

    private BigDecimal held(RestaurantReservationDto b) {
        return reservations.get(b.uid()).depositHeld();
    }

    private XReadDto xRead() {
        RequestContext.Principal me = RequestContext.get();
        setRootCtx();
        try {
            return sessionService.xRead(sessionUid);
        } finally {
            RequestContext.set(me);
        }
    }

    private Map<TenderType, BigDecimal> payments(RestaurantPaymentDto paid) {
        Map<TenderType, BigDecimal> out = new java.util.EnumMap<>(TenderType.class);
        invoices.listPayments(paid.invoice().uid()).forEach(p -> out.merge(p.tenderType(), p.amount(),
                BigDecimal::add));
        return out;
    }

    private List<RestaurantDepositDto> entries(RestaurantReservationDto b, RestaurantDepositEntryType type) {
        return reservations.get(b.uid()).deposits().stream().filter(d -> d.entryType() == type).toList();
    }

    private String mobileMoneyAccount() {
        setRootCtx();
        String gl = chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100")
                .orElseThrow().getUid();
        String uid = cashBankAccountService.create(new CreateCashBankAccountRequest(company.getUid(), null,
                "M-Pesa till", CashBankAccountType.BANK, "Some Bank", "123", null, gl, false)).uid();
        tenderAccounts.set(new SetPosTenderAccountRequest(company.getUid(), null, null,
                TenderType.MOBILE_MONEY, uid));
        setCashierCtx();
        return uid;
    }

    // ------------------------------------------------------------------ taking

    @Test
    void aDepositTaken_isOwedToTheGuest_isNoSale_andTheDrawerIsNotOver() {
        mobileMoneyAccount();
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantReservationDto after = take(b, TenderType.MOBILE_MONEY, "2000");
        dispatchAll();

        assertThat(after.depositHeld()).isEqualByComparingTo("7000");
        assertThat(after.deposits()).extracting(RestaurantDepositDto::tenderType)
                .containsExactly(TenderType.CASH, TenderType.MOBILE_MONEY);
        String cash = after.deposits().get(0).uid();
        String mobile = after.deposits().get(1).uid();
        assertThat(account("CUSTOMER_DEPOSITS")).isEqualTo(HELD);
        assertThat(journal("CASH_DIRECT", cash)).containsOnly(
                entry(account(CASH), money("5000")), entry(HELD, money("-5000")));
        assertThat(journal("CASH_DIRECT", mobile)).containsOnly(
                entry("1100", money("2000")), entry(HELD, money("-2000")));
        assertThat(cashBook(cash)).containsExactly("IN 5000 Till Cash");
        assertThat(cashBook(mobile)).containsExactly("IN 2000 M-Pesa till");

        XReadDto x = xRead();
        assertThat(x.expectedCashAmount()).isEqualByComparingTo("5000");
        assertThat(x.totalSalesAmount()).isZero();
        assertThat(x.cashTenderAmount()).isZero();
        assertThat(x.deposits().taken()).extracting(TenderSubtotalDto::tenderType)
                .containsExactlyInAnyOrder(TenderType.CASH, TenderType.MOBILE_MONEY);
        assertThat(x.deposits().takenBy(TenderType.CASH)).isEqualByComparingTo("5000");
        assertThat(x.deposits().takenBy(TenderType.MOBILE_MONEY)).isEqualByComparingTo("2000");
        assertThat(x.deposits().used()).isZero();
        assertThat(x.tips()).isEmpty();
        XReadDto blind = sessionService.xRead(sessionUid);
        assertThat(blind.expectedCashAmount()).as("a cashier still counts blind").isNull();
        assertThat(blind.deposits().taken()).as("nor sees what the drawer is made of (#563 P7)").isEmpty();

        assertThatThrownBy(() -> sessionService.closeSession(sessionUid, new CloseSessionRequest(
                new BigDecimal("5000"), null, List.of(new CloseSessionRequest.Count(TenderType.DEPOSIT,
                        BigDecimal.ONE, null))))).hasMessageContaining("not counted at close");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("5000"), null, List.of(
                new CloseSessionRequest.Count(TenderType.CASH, new BigDecimal("5000"), null),
                new CloseSessionRequest.Count(TenderType.MOBILE_MONEY, new BigDecimal("2000"), null))));
        assertThat(jdbc.queryForObject("SELECT variance_amount FROM pos_sessions WHERE uid = ?",
                BigDecimal.class, sessionUid)).isZero();
        assertThat(jdbc.queryForObject("SELECT expected_amount FROM pos_session_counts"
                + " WHERE tender_type = 'MOBILE_MONEY'", BigDecimal.class)).isEqualByComparingTo("2000");
        setRootCtx();
        var z = sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest(null, null));
        assertThat(z.varianceJournalId()).as("nothing over, nothing short").isNull();
        assertThat(z.totalSalesAmount()).isZero();
        assertThat(z.deposits().takenBy(TenderType.CASH)).isEqualByComparingTo("5000");
    }

    @Test
    void whenADepositCannotBeTaken_nothingIsBooked() {
        RestaurantReservationDto b = booking(table1.uid());
        assertThatThrownBy(() -> take(b, TenderType.CHEQUE, "10")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> take(b, TenderType.DEPOSIT, "10")).isInstanceOf(IllegalArgumentException.class);
        var noKey = new TakeDepositRequest(sessionUid, TenderType.CASH, BigDecimal.TEN, null, null, " ");
        assertThatThrownBy(() -> deposits.take(b.uid(), null, noKey))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("usable reference");
        assertThatThrownBy(() -> deposits.take(b.uid(), "k".repeat(65), noKey))
                .isInstanceOf(IllegalArgumentException.class);

        reservations.cancel(b.uid(), "Rain");
        assertThatThrownBy(() -> take(b, TenderType.CASH, "10")).hasMessageContaining("booking is closed");
        RestaurantReservationDto seated = booking(table1.uid());
        RestaurantOrderDto order = seatWithTacos(seated);
        orders.pay(order.uid(), "plain", new PayRestaurantOrderRequest(sessionUid, customerId, "TZS", null,
                null, null, null, null));
        assertThatThrownBy(() -> take(seated, TenderType.CASH, "10")).hasMessageContaining("booking is closed");

        RestaurantReservationDto next = booking(table2.uid());
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("14160"), null));
        assertThatThrownBy(() -> take(next, TenderType.CASH, "10"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("shift is closed");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurant_deposits", Long.class)).isZero();
        assertThat(ledger()).doesNotContainKey(HELD);
    }

    @Test
    void otherBranchesAndCompanies_areRefused() {
        setRootCtx();
        RestaurantReservationDto there = reservations.create(new RestaurantReservationRequest(
                otherBranch.getUid(), "Guest", null, (short) 2, Instant.now(),
                Instant.now().plusSeconds(3600), null, null));
        assertThatThrownBy(() -> take(there, TenderType.CASH, "10")).as("a till of this branch")
                .isInstanceOf(ConflictException.class).hasMessageContaining("another branch");
        as(manager);
        assertThatThrownBy(() -> take(there, TenderType.CASH, "10")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> refund(there.uid(), "x1", null, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> deposits.keep(there.uid(), null, new KeepDepositRequest("x", null, null)))
                .isInstanceOf(ForbiddenException.class);

        RestaurantReservationDto here = booking(table1.uid());
        Organisation org2 = organisations.save(new Organisation("Another Org"));
        Company c2 = companies.save(new Company(org2, "OTH", "Another Company"));
        Branch b2 = branches.save(new Branch(c2, "OT1", "Another Branch"));
        RequestContext.set(new RequestContext.Principal(manager.getId(), "svc_manager", false,
                c2.getId(), b2.getId(), null, org2.getId()));
        assertThatThrownBy(() -> take(here, TenderType.CASH, "10")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> refund(here.uid(), "x2", null, null)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> deposits.keep(here.uid(), null, new KeepDepositRequest("x", null, null)))
                .isInstanceOf(NotFoundException.class);
    }

    // ------------------------------------------------------------------ on the bill

    @Test
    void theBillUsesTheDeposit_andTheTillTakesOnlyTheRest() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantOrderDto order = seatWithTacos(b);
        assertThat(order.depositAvailable()).isEqualByComparingTo("5000");
        assertThat(order.amountDue()).as("no bill printed yet").isNull();
        var bill = orders.bill(order.uid(), new BillRestaurantOrderRequest(customerId, "TZS"));
        assertThat(bill.grossTotal()).isEqualByComparingTo("14160");
        assertThat(bill.depositAvailable()).isEqualByComparingTo("5000");
        assertThat(bill.amountDue()).isEqualByComparingTo("9160");
        assertThat(orders.get(order.uid()).amountDue()).isEqualByComparingTo("9160");
        var quote = orders.quote(order.uid(), new QuoteRestaurantOrderRequest(customerId, "TZS",
                new BigDecimal("50"), null));
        assertThat(quote.depositAvailable()).isEqualByComparingTo("5000");
        assertThat(quote.amountDue()).isEqualByComparingTo("2080");

        // 10,000 in cash for the 9,160 left: 840 change.
        List<PosSaleRequest.PosTender> cash = List.of(tender(TenderType.CASH, "10000"));
        RestaurantPaymentDto paid = pay(order, "use-1", cash);
        assertThat(pay(order, "use-1", cash).invoice().uid()).as("a retry").isEqualTo(paid.invoice().uid());
        dispatchAll();

        assertThat(paid.order().status()).isEqualTo(RestaurantOrderStatus.PAID);
        assertThat(paid.order().depositAvailable()).isZero();
        assertThat(paid.order().amountDue()).isZero();
        assertThat(paid.invoice().grossTotalAmount()).isEqualByComparingTo("14160");
        assertThat(payments(paid)).containsOnlyKeys(TenderType.DEPOSIT, TenderType.CASH);
        assertThat(jdbc.queryForObject("SELECT change_amount FROM sales_invoice_payments"
                + " WHERE tender_type = 'CASH'", BigDecimal.class)).isEqualByComparingTo("840");
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(account(CASH), money("9160")), entry(HELD, money("5000")),
                entry(account("SALES_REVENUE"), money("-12000")),
                entry(account("VAT_PAYABLE"), money("-2160")));
        assertThat(cashBook(paid.invoice().uid())).containsExactly("IN 9160 Till Cash");
        assertThat(ledger()).as("nothing is owed any more").doesNotContainKey(HELD)
                .containsEntry(account(CASH), money("14160"));
        assertThat(entries(b, RestaurantDepositEntryType.USED)).singleElement()
                .satisfies(d -> assertThat(d.amount()).isEqualByComparingTo("5000"));
        assertThat(held(b)).isZero();

        XReadDto x = xRead();
        assertThat(x.expectedCashAmount()).isEqualByComparingTo("14160");
        assertThat(x.totalSalesAmount()).isEqualByComparingTo("14160");
        assertThat(x.cashTenderAmount()).isEqualByComparingTo("9160");
        assertThat(x.deposits().takenBy(TenderType.CASH)).isEqualByComparingTo("5000");
        assertThat(x.deposits().used()).isEqualByComparingTo("5000");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("14160"), null));
        assertThat(jdbc.queryForObject("SELECT variance_amount FROM pos_sessions WHERE uid = ?",
                BigDecimal.class, sessionUid)).isZero();
    }

    @Test
    void aDepositBiggerThanTheBill_paysItAll_andTheRestIsGivenBack() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "20000");
        RestaurantOrderDto order = seatWithTacos(b);
        assertThatThrownBy(() -> pay(order, "big-0", List.of(tender(TenderType.CASH, "100"))))
                .isInstanceOf(PosSaleFlowException.class).hasMessageContaining("already pays this whole bill");
        RestaurantPaymentDto paid = pay(order, "big-1", List.of());
        assertThat(payments(paid)).containsOnlyKeys(TenderType.DEPOSIT);
        assertThat(payments(paid).get(TenderType.DEPOSIT)).isEqualByComparingTo("14160");
        assertThat(held(b)).isEqualByComparingTo("5840");
        dispatchAll();
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(HELD, money("14160")), entry(account("SALES_REVENUE"), money("-12000")),
                entry(account("VAT_PAYABLE"), money("-2160")));
        assertThat(cashBook(paid.invoice().uid())).as("no cash moved").isEmpty();

        refund(b.uid(), "big-back", null, manager.getUid());
        dispatchAll();
        assertThat(held(b)).isZero();
        assertThat(ledger()).doesNotContainKey(HELD).containsEntry(account(CASH), money("14160"));
        assertThat(xRead().expectedCashAmount()).isEqualByComparingTo("14160");
    }

    @Test
    void whatTheTillSends_mustFitWhatIsLeftOfTheBill() {
        RestaurantReservationDto b = booking(table1.uid());
        RestaurantOrderDto order = seatWithTacos(b);
        assertThatThrownBy(() -> pay(order, "none", null)).isInstanceOf(PosSaleFlowException.class)
                .satisfies(e -> assertThat(((PosSaleFlowException) e).getErrorCode()).isEqualTo("NO_DEPOSIT"));
        take(b, TenderType.CASH, "5000");
        // The till thought the deposit covered it all: nothing may be assumed about the rest.
        assertThatThrownBy(() -> pay(order, "fit-1", List.of())).isInstanceOf(PosSaleFlowException.class)
                .hasMessageContaining("9160 is left to pay");
        assertThatThrownBy(() -> pay(order, "fit-2", List.of(tender(TenderType.CASH, "9000"))))
                .hasMessageContaining("9160 is left to pay");
        assertThatThrownBy(() -> pay(order, "fit-3", List.of(tender(TenderType.CARD, "14160"))))
                .hasMessageContaining("only 9160");
        assertThat(held(b)).as("a refused payment spends nothing").isEqualByComparingTo("5000");
        assertThat(invoiceRepo.count()).isZero();

        // No tenders at all: the rest in exact cash, as for any bill.
        RestaurantPaymentDto paid = pay(order, "fit-4", null);
        assertThat(payments(paid).get(TenderType.CASH)).isEqualByComparingTo("9160");
        assertThat(payments(paid).get(TenderType.DEPOSIT)).isEqualByComparingTo("5000");
    }

    @Test
    void withoutUseDeposit_theBillIsPaidInFull_andTheDepositStaysHeld() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantOrderDto order = seatWithTacos(b);
        RestaurantPaymentDto paid = orders.pay(order.uid(), "no-use", new PayRestaurantOrderRequest(
                sessionUid, customerId, "TZS", null, null, null, null, null));
        assertThat(payments(paid)).containsOnlyKeys(TenderType.CASH);
        assertThat(held(b)).isEqualByComparingTo("5000");
        assertThat(xRead().expectedCashAmount()).isEqualByComparingTo("19160");
        assertThat(refund(b.uid(), "later", null, manager.getUid()).depositHeld()).isZero();
    }

    @Test
    void theRestMayGoOnTheCustomersAccount() {
        setRootCtx();
        Long credit = customerService.create(new CreateCustomerRequest(company.getId(), PartyType.INDIVIDUAL,
                "Duka la Mama", null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CREDIT_ACCOUNT, new MoneyDto("50000", "TZS"), null, null)).id();
        setCashierCtx();
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantOrderDto order = seatWithTacos(b);
        RestaurantPaymentDto paid = orders.pay(order.uid(), "acc-1", new PayRestaurantOrderRequest(sessionUid,
                credit, "TZS", List.of(), null, new BigDecimal("14160"), null, null, null, null, null, true,
                null, null, null, true));
        dispatchAll();
        assertThat(payments(paid)).containsOnlyKeys(TenderType.DEPOSIT);
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(HELD, money("5000")), entry(account("ACCOUNTS_RECEIVABLE"), money("9160")),
                entry(account("SALES_REVENUE"), money("-12000")),
                entry(account("VAT_PAYABLE"), money("-2160")));
        assertThat(jdbc.queryForObject("SELECT SUM(outstanding_amount) FROM ar_invoices", BigDecimal.class))
                .isEqualByComparingTo("9160");
    }

    @Test
    void whenTwoPartiesSitTogether_bothDepositsPayTheOneBill() {
        RestaurantReservationDto one = booking(table1.uid());
        RestaurantReservationDto two = booking(table2.uid());
        take(one, TenderType.CASH, "5000");
        take(two, TenderType.CASH, "12000");
        RestaurantOrderDto order = seatWithTacos(one);
        RestaurantOrderDto friends = reservations.seat(two.uid(), null);
        orders.merge(order.uid(), new MergeRestaurantOrderRequest(friends.uid()));
        assertThat(orders.get(order.uid()).depositAvailable()).isEqualByComparingTo("17000");
        pay(order, "both", List.of());
        assertThat(held(one)).isZero();
        assertThat(held(two)).isEqualByComparingTo("2840");
    }

    // ------------------------------------------------------------------ undoing a sale

    @Test
    void voidingTheSale_putsTheDepositBack_andItCanThenBeRefunded() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantPaymentDto paid = pay(seatWithTacos(b), "void-1",
                List.of(tender(TenderType.CASH, "9160")));
        dispatchAll();
        setRootCtx();
        posSales.reverseSale(paid.invoice().uid(), new VoidInvoiceRequest("Wrong bill"));
        dispatchAll();
        setCashierCtx();

        assertThat(journal("SALES_REVERSAL", paid.invoice().uid())).containsOnly(
                entry(account(CASH), money("-9160")), entry(HELD, money("-5000")),
                entry(account("SALES_REVENUE"), money("12000")),
                entry(account("VAT_PAYABLE"), money("2160")));
        assertThat(held(b)).isEqualByComparingTo("5000");
        assertThat(entries(b, RestaurantDepositEntryType.USED)).singleElement()
                .satisfies(d -> assertThat(d.returned()).isTrue());
        assertThat(ledger()).containsEntry(HELD, money("-5000")).containsEntry(account(CASH), money("5000"));
        XReadDto x = xRead();
        assertThat(x.expectedCashAmount()).isEqualByComparingTo("5000");
        assertThat(x.deposits().used()).isZero();

        refund(b.uid(), "void-back", null, manager.getUid());
        dispatchAll();
        assertThat(held(b)).isZero();
        assertThat(ledger()).doesNotContainKey(HELD).doesNotContainKey(account(CASH));
        assertThat(xRead().expectedCashAmount()).isZero();
    }

    @Test
    void returningItems_givesCashBack_andTheDepositStaysUsed() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantPaymentDto paid = pay(seatWithTacos(b), "ret-1", List.of(tender(TenderType.CASH, "9160")));
        dispatchAll();
        setRootCtx();
        String sale = paid.invoice().uid();
        String line = posReturns.listForSale(sale).lines().get(0).invoiceLineUid();
        var back = posReturns.returnItems(sale, null, new PosSaleReturnRequest("Cold", null,
                List.of(new PosSaleReturnRequest.LineDto(line, BigDecimal.ONE))));
        dispatchAll();
        assertThat(back.grossAmount()).isEqualByComparingTo("14160");
        assertThat(xRead().expectedCashAmount()).as("all of it in cash, as for a card sale").isZero();
        assertThat(held(b)).as("not paid out a second time").isZero();
        assertThat(ledger()).doesNotContainKey(HELD).doesNotContainKey(account(CASH));
        assertThatThrownBy(() -> refund(b.uid(), "ret-back", null, null))
                .hasMessageContaining("holds no deposit");
        assertThatThrownBy(() -> posSales.reverseSale(sale, new VoidInvoiceRequest("x")))
                .isInstanceOf(ConflictException.class);
        assertThat(held(b)).isZero();
    }

    // ------------------------------------------------------------------ giving it back

    @Test
    void aRefund_isCashOut_neverMoreThanHeld_andHappensOncePerKey() {
        RestaurantReservationDto b = booking(table1.uid());
        assertThatThrownBy(() -> refund(b.uid(), "r-0", null, manager.getUid()))
                .hasMessageContaining("holds no deposit");
        take(b, TenderType.CASH, "5000");
        assertThatThrownBy(() -> refund(b.uid(), "r-1", null, null))
                .isInstanceOf(ForbiddenException.class).hasMessageContaining("manager's approval");
        assertThatThrownBy(() -> refund(b.uid(), "r-1", null, waiter.getUid()))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> refund(b.uid(), "r-1", "5000.01", manager.getUid()))
                .hasMessageContaining("holds only 5000");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action ="
                + " 'RESTAURANT.DEPOSIT.REFUND' AND detail->>'outcome' = 'NOT_AUTHORISED'", Long.class))
                .as("kept although refused").isEqualTo(2);

        assertThat(refund(b.uid(), "r-1", "2000", manager.getUid()).depositHeld()).isEqualByComparingTo("3000");
        assertThat(refund(b.uid(), "r-1", "2000", manager.getUid()).depositHeld()).as("a retry")
                .isEqualByComparingTo("3000");
        dispatchAll();
        var payout = sessionService.listPayouts(sessionUid);
        assertThat(payout).singleElement().satisfies(p -> {
            assertThat(p.payoutType().name()).isEqualTo("DEPOSIT_REFUND");
            assertThat(p.amount()).isEqualByComparingTo("2000");
            assertThat(p.journalEntryUid()).isNotBlank();
        });
        assertThat(journal("CASH_DIRECT", payout.get(0).uid())).containsOnly(
                entry(account(CASH), money("-2000")), entry(HELD, money("2000")));
        assertThat(cashBook(payout.get(0).uid())).containsExactly("OUT 2000 Till Cash");
        assertThat(ledger()).containsEntry(HELD, money("-3000"));
        assertThat(xRead().expectedCashAmount()).isEqualByComparingTo("3000");
        assertThat(entries(b, RestaurantDepositEntryType.REFUNDED)).singleElement()
                .satisfies(d -> assertThat(d.reason()).isEqualTo("Changed plans"));

        // The whole rest; the booking can then be cancelled, which held money stops.
        assertThatThrownBy(() -> reservations.cancel(b.uid(), "Rain"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("still holds a deposit");
        refund(b.uid(), "r-2", null, manager.getUid());
        assertThat(held(b)).isZero();
        reservations.cancel(b.uid(), "Rain");
    }

    @Test
    void aRefund_needsTheCashInThisDrawer_andDoesNotSayWhatItHolds() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CARD, "5000");
        take(b, TenderType.CASH, "321");
        assertThatThrownBy(() -> refund(b.uid(), "d-1", null, manager.getUid()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("not enough cash")
                .hasMessageNotContaining("321");
        assertThat(held(b)).isEqualByComparingTo("5321");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("321"), null));
        assertThatThrownBy(() -> refund(b.uid(), "d-2", "1", manager.getUid()))
                .isInstanceOf(ConflictException.class);
        assertThat(held(b)).isEqualByComparingTo("5321");
    }

    @Test
    void theSameKey_isTheSameEntry_andNoOtherOne() {
        RestaurantReservationDto b = booking(table1.uid());
        var body = new TakeDepositRequest(sessionUid, TenderType.CASH, new BigDecimal("1000"), null, null,
                "same-key");
        deposits.take(b.uid(), null, body);
        assertThat(deposits.take(b.uid(), null, body).depositHeld()).isEqualByComparingTo("1000");
        assertThat(deposits.take(b.uid(), "same-key", body).depositHeld()).as("sent as a header")
                .isEqualByComparingTo("1000");
        assertThatThrownBy(() -> refund(b.uid(), "same-key", null, manager.getUid()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already used");
        RestaurantReservationDto other = booking(table2.uid());
        assertThatThrownBy(() -> deposits.take(other.uid(), null, body))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already used");
        assertThat(xRead().expectedCashAmount()).isEqualByComparingTo("1000");

        // A retry is answered even when the shift has closed since.
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("1000"), null));
        assertThat(deposits.take(b.uid(), "same-key", body).deposits()).hasSize(1);
    }

    @Test
    void oneDeposit_cannotBeGivenBackTwiceAtOnce() throws Exception {
        for (boolean sameKey : new boolean[] {true, false}) {
            RestaurantReservationDto b = booking(sameKey ? table1.uid() : table2.uid());
            take(b, TenderType.CASH, "3000");
            take(booking(), TenderType.CASH, "3000");
            RequestContext.Principal me = RequestContext.get();
            var barrier = new CyclicBarrier(2);
            List<Callable<Boolean>> both = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                String key = sameKey ? "race" : "race-" + i;
                both.add(() -> {
                    RequestContext.set(me);
                    try {
                        barrier.await();
                        refund(b.uid(), key, null, manager.getUid());
                        return true;
                    } catch (ConflictException refused) {
                        return false;
                    } finally {
                        RequestContext.clear();
                    }
                });
            }
            List<Boolean> done = new ArrayList<>();
            try (var pool = Executors.newFixedThreadPool(2)) {
                for (Future<Boolean> f : pool.invokeAll(both)) {
                    done.add(f.get());
                }
            }
            assertThat(done).containsExactlyInAnyOrder(true, sameKey);
            assertThat(entries(b, RestaurantDepositEntryType.REFUNDED)).hasSize(1);
            assertThat(held(b)).isZero();
        }
    }

    // ------------------------------------------------------------------ keeping it

    @Test
    void aKeptDeposit_becomesIncome_onlyAfterANoShow() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        var why = new KeepDepositRequest("They never came", manager.getUid(), null);
        assertThatThrownBy(() -> deposits.keep(b.uid(), null, why)).hasMessageContaining("no-show first");
        reservations.noShow(b.uid());
        assertThatThrownBy(() -> deposits.keep(b.uid(), null, new KeepDepositRequest("x", null, null)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(deposits.keep(b.uid(), "keep-1", why).depositHeld()).isZero();
        assertThat(deposits.keep(b.uid(), "keep-1", why).depositHeld()).as("a retry").isZero();
        assertThatThrownBy(() -> deposits.keep(b.uid(), null, why)).hasMessageContaining("holds no deposit");
        dispatchAll();

        RestaurantDepositDto kept = entries(b, RestaurantDepositEntryType.KEPT).get(0);
        assertThat(kept.amount()).isEqualByComparingTo("5000");
        assertThat(journal("CASH_DIRECT", kept.uid())).as("no VAT").containsOnly(
                entry(HELD, money("5000")), entry(account("SALES_REVENUE"), money("-5000")));
        assertThat(cashBook(kept.uid())).isEmpty();
        assertThat(ledger()).doesNotContainKey(HELD).containsEntry(account(CASH), money("5000"))
                .containsEntry(account("SALES_REVENUE"), money("-5000"));
        assertThat(xRead().expectedCashAmount()).as("the cash is still in the drawer")
                .isEqualByComparingTo("5000");
        assertThatThrownBy(() -> refund(b.uid(), "keep-2", null, manager.getUid()))
                .hasMessageContaining("holds no deposit");
    }

    // ------------------------------------------------------------------ only the server uses one

    @Test
    void noRequestCanPutADepositOnASale() throws Exception {
        PosSaleRequest read = json.readValue("""
                {"sessionUid":"S","customerId":"1","currency":"TZS","lines":[],"depositAmount":5000}""",
                PosSaleRequest.class);
        assertThat(read.depositAmount()).isNull();
        var line = new PosSaleRequest.LineItem(tacos.id(), pcsId, BigDecimal.ONE, null, null);
        var plain = new PosSaleRequest(sessionUid, customerId, null, "TZS", List.of(line), null, null, null);
        String sale = posSales.processTillSale("own", plain.withServerParts(null, new BigDecimal("5000")))
                .uid();
        assertThat(invoices.listPayments(sale)).singleElement()
                .satisfies(p -> assertThat(p.tenderType()).as("stripped").isEqualTo(TenderType.CASH));

        var deposit = List.of(tender(TenderType.DEPOSIT, "14160"));
        var body = new PosSaleRequest(sessionUid, customerId, null, "TZS", List.of(line), deposit, null, null);
        assertThatThrownBy(() -> posSales.processTillSale("dep", body))
                .isInstanceOf(PosSaleFlowException.class);
        // Even beside a real deposit, a DEPOSIT payment from the till is refused.
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        RestaurantOrderDto order = seatWithTacos(b);
        assertThatThrownBy(() -> pay(order, "dep-2", List.of(tender(TenderType.DEPOSIT, "9160"))))
                .isInstanceOf(PosSaleFlowException.class);
        assertThat(held(b)).isEqualByComparingTo("5000");

        String soldLine = posReturns.listForSale(sale).lines().get(0).invoiceLineUid();
        assertThatThrownBy(() -> exchanges.exchange(sale, "dep-3", new PosExchangeRequest(
                new PosSaleReturnRequest("Swap", null, List.of(new PosSaleReturnRequest.LineDto(soldLine,
                        BigDecimal.ONE))),
                new PosSaleRequest(sessionUid, customerId, null, "TZS", List.of(new PosSaleRequest.LineItem(
                        tacos.id(), pcsId, new BigDecimal("2"), null, null)), deposit, null, null))))
                .isInstanceOf(RuntimeException.class);

        jdbc.update("UPDATE pos_tills SET offline_allowed = TRUE");
        String tillUid = jdbc.queryForObject("SELECT uid FROM pos_tills LIMIT 1", String.class);
        var held = offline.sync(new OfflineSyncRequest(tillUid, List.of(), List.of(
                new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), "OFF-T1-000001",
                        Instant.now().minusSeconds(60), sessionUid, null, customerId, "TZS",
                        List.of(offlineTacos()), List.of(new OfflineSyncRequest.Tender(TenderType.DEPOSIT,
                                new BigDecimal("14160"), null)), new BigDecimal("14160"), null, null)),
                List.of())).sales().get(0);
        assertThat(held.status()).isEqualTo("HELD");
        assertThat(held.message()).contains("cash, mobile money or card");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_invoice_payments"
                + " WHERE tender_type = 'DEPOSIT'", Long.class)).isZero();
    }

    // ------------------------------------------------------------------ report and roles

    @Test
    void theReservationsReport_showsWhatHappenedToTheMoney() {
        RestaurantReservationDto eaten = booking(table1.uid());
        take(eaten, TenderType.CASH, "5000");
        pay(seatWithTacos(eaten), "rep-1", List.of(tender(TenderType.CASH, "9160")));
        RestaurantReservationDto undone = booking(table1.uid());
        take(undone, TenderType.CASH, "1000");
        var voided = pay(seatWithTacos(undone), "rep-2", List.of(tender(TenderType.CASH, "13160")));
        RestaurantReservationDto gone = booking(table2.uid());
        take(gone, TenderType.CARD, "700");
        reservations.noShow(gone.uid());
        as(manager);
        posSales.reverseSale(voided.invoice().uid(), new VoidInvoiceRequest("Wrong bill"));
        refund(undone.uid(), "rep-3", "400", null);
        deposits.keep(gone.uid(), null, new KeepDepositRequest("Never came", null, null));

        setRootCtx();
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        var t = bookingReports.reservations(company.getId(), today.minusDays(1), today, branch.getUid())
                .totals();
        assertThat(t.depositsTaken()).isEqualByComparingTo("6700");
        assertThat(t.depositsUsed()).as("the voided sale does not count").isEqualByComparingTo("5000");
        assertThat(t.depositsRefunded()).isEqualByComparingTo("400");
        assertThat(t.depositsKept()).isEqualByComparingTo("700");
        assertThat(held(undone)).isEqualByComparingTo("600");
    }

    @Test
    void overHttp_eachRoleMayDoItsPart_andEitherKeyWorks() throws Exception {
        AppUser cashier = cashier();
        String uid = booking(table1.uid()).uid();
        String url = URL + "/uid/" + uid + "/deposits";
        Map<String, Object> take = Map.of("sessionUid", sessionUid, "tenderType", "CASH", "amount", 5000,
                "idempotencyKey", "web-1");
        assertThat(http(waiter, HttpMethod.POST, url, take).status()).as("a waiter takes no money")
                .isEqualTo(403);
        var taken = http(cashier, HttpMethod.POST, url, take);
        assertThat(taken.status()).as(taken.raw()).isEqualTo(200);
        assertThat(taken.data().path("depositHeld").decimalValue()).isEqualByComparingTo("5000");
        var one = taken.data().path("deposits").get(0);
        assertThat(one.path("entryType").asText()).isEqualTo("TAKEN");
        assertThat(one.path("createdByName").asText()).isEqualTo("Asha Waiter");
        assertThat(http(cashier, HttpMethod.POST, url, take, "web-1").data().path("deposits")).hasSize(1);
        var headerOnly = Map.of("sessionUid", sessionUid, "tenderType", "CASH", "amount", 300);
        for (int i = 0; i < 2; i++) {
            assertThat(http(cashier, HttpMethod.POST, url, headerOnly, "web-2").data().path("depositHeld")
                    .decimalValue()).isEqualByComparingTo("5300");
        }
        assertThat(http(cashier, HttpMethod.POST, url, headerOnly).status()).as("no key").isEqualTo(400);

        var back = Map.of("sessionUid", sessionUid, "amount", 300, "reason", "Fewer guests");
        assertThat(http(waiter, HttpMethod.POST, url + "/refund", back, "web-3").status()).isEqualTo(403);
        assertThat(http(cashier, HttpMethod.POST, url + "/refund", back, "web-3").status()).isEqualTo(403);
        var approved = Map.of("sessionUid", sessionUid, "amount", 300, "reason", "Fewer guests",
                "authorisedByUid", manager.getUid());
        for (int i = 0; i < 2; i++) {
            var r = http(cashier, HttpMethod.POST, url + "/refund", approved, "web-3");
            assertThat(r.status()).as(r.raw()).isEqualTo(200);
            assertThat(r.data().path("depositHeld").decimalValue()).isEqualByComparingTo("5000");
        }

        assertThat(http(manager, HttpMethod.POST, url + "/keep", Map.of("reason", "x")).status()).isEqualTo(409);
        as(cashier);
        reservations.noShow(uid);
        assertThat(http(manager, HttpMethod.POST, url + "/keep", Map.of()).status()).isEqualTo(400);
        assertThat(http(cashier, HttpMethod.POST, url + "/keep", Map.of("reason", "x"), "web-4").status())
                .isEqualTo(403);
        for (int i = 0; i < 2; i++) {
            var k = http(manager, HttpMethod.POST, url + "/keep", Map.of("reason", "Never came"), "web-4");
            assertThat(k.status()).as(k.raw()).isEqualTo(200);
            assertThat(k.data().path("depositHeld").decimalValue()).isZero();
            assertThat(k.data().path("deposits")).hasSize(4);
        }

        String xRead = "/api/v1/pos/sessions/uid/" + sessionUid + "/x-read";
        var hidden = http(cashier, HttpMethod.GET, xRead, null);
        assertThat(hidden.status()).as(hidden.raw()).isEqualTo(200);
        assertThat(hidden.data().path("deposits").path("taken")).as("a cashier counts blind").isEmpty();
        assertThat(hidden.data().path("totalSalesAmount").isNumber()).isFalse();
        var x = http(manager, HttpMethod.GET, xRead, null);
        assertThat(x.data().path("deposits").path("taken").get(0).path("tenderType").asText()).isEqualTo("CASH");
        assertThat(x.data().path("deposits").path("taken").get(0).path("amount").decimalValue())
                .isEqualByComparingTo("5300");
        assertThat(x.data().path("deposits").path("used").isNumber()).isTrue();

        assertThat(http(manager, HttpMethod.GET, "/api/v1/pos/sessions/uid/" + sessionUid
                + "/report/export?format=CSV", null).raw()).contains("Booking deposits in cash");

        // Money that met its own first attempt still running names itself.
        jdbc.update("INSERT INTO pos_expense_idempotency (company_id, pos_session_id, idem_key)"
                + " SELECT company_id, id, 'tips:stuck' FROM pos_sessions WHERE uid = ?", sessionUid);
        var stuck = http(cashier, HttpMethod.POST, "/api/v1/pos/sessions/uid/" + sessionUid + "/tips/payout",
                Map.of("waiterUid", cashier.getUid(), "amount", 10), "stuck");
        assertThat(stuck.status()).isEqualTo(409);
        assertThat(stuck.data().path("errorCode").asText()).isEqualTo("IN_FLIGHT");
        assertThat(stuck.raw()).contains("still being recorded");
    }

    @Test
    void anotherShiftMayUseIt_andEachShiftCountsItsOwnCash() {
        RestaurantReservationDto b = booking(table1.uid());
        take(b, TenderType.CASH, "5000");
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("5000"), null));
        setRootCtx();
        String till2 = tillService.createTill(new CreatePosTillRequest(company.getUid(), branch.getId(),
                "Till 2", null)).uid();
        setCashierCtx();
        sessionUid = sessionService.openSession(new OpenSessionRequest(till2, BigDecimal.ZERO)).uid();
        pay(seatWithTacos(b), "next-day", List.of(tender(TenderType.CASH, "9160")));
        XReadDto x = xRead();
        assertThat(x.expectedCashAmount()).isEqualByComparingTo("9160");
        assertThat(x.deposits().taken()).isEmpty();
        assertThat(x.deposits().used()).isEqualByComparingTo("5000");
    }

    private OfflineSyncRequest.Line offlineTacos() {
        return new OfflineSyncRequest.Line(tacos.id(), pcsId, BigDecimal.ONE, new BigDecimal("12000"), false);
    }
}
