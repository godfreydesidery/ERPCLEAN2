package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.sales.domain.dto.AddRestaurantTipRequest;
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosPayoutDto;
import com.erp.modules.sales.domain.dto.PosPayoutRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.ReconcileSessionRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantPaymentDto;
import com.erp.modules.sales.domain.dto.RestaurantTipDto;
import com.erp.modules.sales.domain.dto.RestaurantTipRequest;
import com.erp.modules.sales.domain.dto.SetPosTenderAccountRequest;
import com.erp.modules.sales.domain.dto.TipPayoutRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.dto.VoidRestaurantTipRequest;
import com.erp.modules.sales.domain.enums.PosPayoutType;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Waiters' tips, from the payment to the drawer, the ledger and the payout (ADR-0085 A-5). */
class RestaurantTipIT extends RestaurantItSupport {

    @Autowired RestaurantTipService tips;
    @Autowired RestaurantTipsReportQuery tipsReport;

    private String waiterUid;

    @BeforeEach
    void aCashierWhoIsNotRoot() {
        setRootCtx();
        grantRole(cashierId, "CASHIER");
        waiterUid = userUid(cashierId);
        stock(tacos, latte);
        setCashierCtx();
    }

    private static RestaurantTipRequest tip(TenderType tender, String amount) {
        return new RestaurantTipRequest(tender, new BigDecimal(amount), null, null);
    }

    /** Tacos, 14,160 with VAT, paid in cash with these tips. */
    private RestaurantPaymentDto payWithTips(String key, RestaurantTipRequest... given) {
        RestaurantOrderDto order = openWith(tacos);
        return orders.pay(order.uid(), key, new PayRestaurantOrderRequest(sessionUid, customerId, "TZS",
                List.of(new PosSaleRequest.PosTender(TenderType.CASH, new BigDecimal("15000"), null,
                        null, null, null, null)),
                new BigDecimal("15000"), new BigDecimal("14160"), null, null, null, null, null, null,
                null, null, List.of(given)));
    }

    private BigDecimal expectedCash() {
        RequestContext.Principal me = RequestContext.get();
        setRootCtx();
        try {
            return sessionService.xRead(sessionUid).expectedCashAmount();
        } finally {
            RequestContext.set(me);
        }
    }

    private PosPayoutDto payOut(String key, String amount) {
        return sessionService.payTips(sessionUid, key,
                new TipPayoutRequest(waiterUid, new BigDecimal(amount), null));
    }

    private BigDecimal unpaid() {
        return sessionService.tipBalances(sessionUid).stream()
                .filter(b -> b.waiterUid().equals(waiterUid)).map(b -> b.unpaid())
                .findFirst().orElse(BigDecimal.ZERO);
    }

    private List<String> cashBook(String sourceUid) {
        return jdbc.queryForList("SELECT t.direction || ' ' || trim_scale(t.amount) || ' ' || a.name"
                + " FROM cash_transactions t JOIN cash_bank_accounts a ON a.id = t.cash_bank_account_id"
                + " WHERE t.company_id = ? AND t.source_ref = ?", String.class, company.getId(),
                sourceUid);
    }

    // ------------------------------------------------------------------ taking tips

    @Test
    void tipsWithThePayment_areNotSales_andTheDrawerIsNotOver() {
        setRootCtx();
        String glUid = chartOfAccountRepo.findByCompanyIdAndAccountCode(company.getId(), "1100")
                .orElseThrow().getUid();
        String mpesa = cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "M-Pesa till", CashBankAccountType.BANK, "Some Bank", "123",
                null, glUid, false)).uid();
        tenderAccounts.set(new SetPosTenderAccountRequest(company.getUid(), null, null,
                TenderType.MOBILE_MONEY, mpesa));
        setCashierCtx();

        RestaurantPaymentDto paid = payWithTips("tip-1", tip(TenderType.CASH, "1000"),
                tip(TenderType.MOBILE_MONEY, "2000"));
        dispatchAll();

        assertThat(paid.invoice().grossTotalAmount()).isEqualByComparingTo("14160");
        assertThat(paid.invoice().vatTotalAmount()).isEqualByComparingTo("2160");
        assertThat(jdbc.queryForObject("SELECT p.change_amount FROM sales_invoice_payments p"
                + " JOIN sales_invoices i ON i.id = p.invoice_id WHERE i.uid = ?", BigDecimal.class,
                paid.invoice().uid())).as("change is on the bill alone").isEqualByComparingTo("840");
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(account("CASH"), money("14160")),
                entry(account("SALES_REVENUE"), money("-12000")),
                entry(account("VAT_PAYABLE"), money("-2160")));

        List<RestaurantTipDto> taken = tips.list(paid.order().uid());
        assertThat(taken).extracting(RestaurantTipDto::tenderType)
                .containsExactly(TenderType.CASH, TenderType.MOBILE_MONEY);
        assertThat(taken).allSatisfy(t -> assertThat(t.waiterUid()).isEqualTo(waiterUid));
        String cashTip = taken.get(0).uid();
        String mobileTip = taken.get(1).uid();
        assertThat(account("TIPS_PAYABLE")).isEqualTo("2410");
        assertThat(journal("CASH_DIRECT", cashTip)).containsOnly(
                entry(account("CASH"), money("1000")), entry("2410", money("-1000")));
        assertThat(journal("CASH_DIRECT", mobileTip)).containsOnly(
                entry("1100", money("2000")), entry("2410", money("-2000")));
        assertThat(cashBook(cashTip)).containsExactly("IN 1000 Till Cash");
        assertThat(cashBook(mobileTip)).containsExactly("IN 2000 M-Pesa till");

        assertThat(expectedCash()).isEqualByComparingTo("15160");
        var closed = sessionService.closeSession(sessionUid, new CloseSessionRequest(
                new BigDecimal("15160"), null, List.of(
                        new CloseSessionRequest.Count(TenderType.CASH, new BigDecimal("15160"), null),
                        new CloseSessionRequest.Count(TenderType.MOBILE_MONEY, new BigDecimal("2000"),
                                null))));
        assertThat(jdbc.queryForObject("SELECT variance_amount FROM pos_sessions WHERE uid = ?",
                BigDecimal.class, closed.uid())).isZero();
        assertThat(jdbc.queryForObject("SELECT expected_amount FROM pos_session_counts c"
                + " JOIN pos_sessions s ON s.id = c.pos_session_id"
                + " WHERE s.uid = ? AND c.tender_type = 'MOBILE_MONEY'", BigDecimal.class,
                sessionUid)).isEqualByComparingTo("2000");

        setRootCtx();
        var z = sessionService.reconcileSession(sessionUid, new ReconcileSessionRequest(null, null));
        assertThat(z.varianceJournalId()).as("nothing over, nothing short").isNull();
        assertThat(z.totalSalesAmount()).isEqualByComparingTo("14160");
        assertThat(z.cashTenderAmount()).isEqualByComparingTo("14160");
        assertThat(z.tips()).hasSize(2);
    }

    @Test
    void aRetriedPayment_doesNotTakeTheTipTwice() {
        RestaurantOrderDto order = openWith(tacos);
        var req = new PayRestaurantOrderRequest(sessionUid, customerId, "TZS", null, null,
                new BigDecimal("14160"), null, null, null, null, null, null, null, null,
                List.of(tip(TenderType.CASH, "500")));
        orders.pay(order.uid(), "tip-retry", req);
        orders.pay(order.uid(), "tip-retry", req);
        assertThat(tips.list(order.uid())).hasSize(1);
        assertThat(unpaid()).isEqualByComparingTo("500");
    }

    @Test
    void aTipThatCannotBeTaken_undoesThePaymentToo() {
        RestaurantOrderDto order = openWith(tacos);
        assertThatThrownBy(() -> orders.pay(order.uid(), "tip-bad", new PayRestaurantOrderRequest(
                sessionUid, customerId, "TZS", null, null, new BigDecimal("14160"), null, null, null,
                null, null, null, null, null, List.of(tip(TenderType.COMPLIMENTARY, "500")))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tip");
        assertThat(orders.get(order.uid()).status()).isEqualTo(RestaurantOrderStatus.OPEN);
        assertThat(invoiceRepo.count()).isZero();
    }

    @Test
    void aTipAddedAfterwards_goesToWhoServesTheOrder_onceForOneKey() {
        Long waiterId = staff("tip_waiter", "Neema Waiter", "WAITER");
        setWaiterCtx("tip_waiter");
        RestaurantOrderDto order = openWith(tacos);
        setCashierCtx();
        orders.pay(order.uid(), "later-1", payment(new BigDecimal("14160")));

        var req = new AddRestaurantTipRequest(sessionUid, TenderType.CARD, new BigDecimal("700"), null,
                "1234");
        RestaurantTipDto first = tips.add(order.uid(), "later-tip", req);
        assertThat(tips.add(order.uid(), "later-tip", req).uid()).isEqualTo(first.uid());
        assertThat(tips.list(order.uid())).hasSize(1);
        assertThat(first.waiterUid()).isEqualTo(userUid(waiterId));
        assertThat(first.takenByName()).isEqualTo("Asha Waiter");
        assertThat(expectedCash()).as("a card tip is not in the drawer").isEqualByComparingTo("14160");

        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("14160"), null));
        assertThatThrownBy(() -> tips.add(order.uid(), "too-late", req))
                .isInstanceOf(ConflictException.class).hasMessageContaining("shift is closed");
    }

    // ------------------------------------------------------------------ paying them out

    @Test
    void aPayout_takesCashOut_clearsWhatIsOwed_andReplays() {
        payWithTips("po-1", tip(TenderType.CASH, "1000"), tip(TenderType.CARD, "2000"));
        assertThat(unpaid()).isEqualByComparingTo("3000");

        assertThatThrownBy(() -> payOut("po-more", "3000.01"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("only 3000");
        PosPayoutDto paid = payOut("po-key", "2500");
        assertThat(paid.payoutType()).isEqualTo(PosPayoutType.TIP_PAYOUT);
        assertThat(payOut("po-key", "2500").uid()).as("a retry").isEqualTo(paid.uid());
        assertThat(unpaid()).isEqualByComparingTo("500");
        dispatchAll();
        assertThat(journal("CASH_DIRECT", paid.uid())).containsOnly(
                entry(account("CASH"), money("-2500")), entry("2410", money("2500")));
        assertThat(cashBook(paid.uid())).containsExactly("OUT 2500 Till Cash");
        assertThat(expectedCash()).isEqualByComparingTo("12660");
        assertThat(sessionService.listPayouts(sessionUid)).hasSize(1);

        payOut("po-rest", "500");
        assertThat(sessionService.tipBalances(sessionUid)).isEmpty();
        assertThatThrownBy(() -> payOut("po-none", "1"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("no unpaid tips");
        assertThatThrownBy(() -> payOut(" ", "1")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPayout_isNeverMoreThanTheDrawerHolds_andDoesNotSayWhatItHolds() {
        RestaurantOrderDto order = openWith(tacos);
        tips.add(order.uid(), null, new AddRestaurantTipRequest(sessionUid, TenderType.MOBILE_MONEY,
                new BigDecimal("5000"), null, null));
        tips.add(order.uid(), null, new AddRestaurantTipRequest(sessionUid, TenderType.CASH,
                new BigDecimal("321"), null, null));
        assertThatThrownBy(() -> payOut("dr-1", "5000"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("not enough cash")
                .hasMessageNotContaining("321");
        payOut("dr-2", "321");
        assertThat(expectedCash()).isZero();
    }

    @Test
    void theOrdinaryPayoutForm_refusesTipsAndDepositRefunds() {
        for (PosPayoutType type : List.of(PosPayoutType.TIP_PAYOUT, PosPayoutType.DEPOSIT_REFUND)) {
            assertThatThrownBy(() -> sessionService.recordPayout(sessionUid,
                    new PosPayoutRequest(type, new BigDecimal("10"), "some reason", null)))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Test
    void twoTillsCannotPayTheSameTips() throws Exception {
        payWithTips("race-1", tip(TenderType.CASH, "1000"));
        staff("tip_cashier2", "Second Cashier", "CASHIER");
        setRootCtx();
        String till2 = tillService.createTill(new CreatePosTillRequest(company.getUid(),
                branch.getId(), "Till 2", null)).uid();
        setWaiterCtx("tip_cashier2");
        RequestContext.Principal second = RequestContext.get();
        String session2 = sessionService.openSession(
                new OpenSessionRequest(till2, new BigDecimal("50000"))).uid();
        setCashierCtx();
        RequestContext.Principal first = RequestContext.get();

        CyclicBarrier start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> a = pool.submit(race(start, first, sessionUid, "race-a"));
            Future<Boolean> b = pool.submit(race(start, second, session2, "race-b"));
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(true, false);
        } finally {
            pool.shutdownNow();
        }
        assertThat(unpaid()).isZero();
    }

    private Callable<Boolean> race(CyclicBarrier start, RequestContext.Principal who, String session,
                                   String key) {
        return () -> {
            RequestContext.set(who);
            try {
                start.await();
                sessionService.payTips(session, key,
                        new TipPayoutRequest(waiterUid, new BigDecimal("1000"), null));
                return true;
            } catch (ConflictException refused) {
                return false;
            } finally {
                RequestContext.clear();
            }
        };
    }

    // ------------------------------------------------------------------ voiding

    @Test
    void aTipIsCancelledOnlyWithAuthority_andOnlyWhileItIsStillOwed() {
        Long managerId = staff("tip_manager", "Grace Manager", "BRANCH_MANAGER");
        RestaurantPaymentDto paid = payWithTips("v-1", tip(TenderType.CASH, "1000"));
        String tipUid = tips.list(paid.order().uid()).get(0).uid();

        assertThatThrownBy(() -> tips.cancel(tipUid, new VoidRestaurantTipRequest("typed wrong", null)))
                .isInstanceOf(ForbiddenException.class).hasMessageContaining("manager");

        PosPayoutDto out = payOut("v-out", "400");
        assertThat(out.uid()).isNotBlank();
        String manager = userUid(managerId);
        assertThatThrownBy(() -> tips.cancel(tipUid,
                new VoidRestaurantTipRequest("typed wrong", manager)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already paid");
        assertThat(tips.list(paid.order().uid()).get(0).voided()).isFalse();

        RestaurantPaymentDto other = payWithTips("v-2", tip(TenderType.CASH, "700"));
        String otherTip = tips.list(other.order().uid()).get(0).uid();
        RestaurantTipDto gone = tips.cancel(otherTip,
                new VoidRestaurantTipRequest("typed wrong", manager));
        assertThat(gone.voided()).isTrue();
        assertThat(tips.cancel(otherTip, new VoidRestaurantTipRequest("again", manager)).voidReason())
                .as("a second press changes nothing").isEqualTo("typed wrong");
        assertThat(unpaid()).isEqualByComparingTo("600");
        assertThat(expectedCash()).isEqualByComparingTo(
                new BigDecimal("14160").multiply(BigDecimal.valueOf(2)).add(new BigDecimal("600")));
        dispatchAll();
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0)"
                + " FROM journal_lines l JOIN chart_of_accounts a ON a.id = l.account_id"
                + " WHERE a.company_id = ? AND a.account_code = '2410'", BigDecimal.class,
                company.getId())).as("the ledger owes what the waiter is owed")
                .isEqualByComparingTo("-600");
        assertThat(jdbc.queryForObject("SELECT SUM(CASE WHEN direction = 'IN' THEN amount ELSE -amount"
                + " END) FROM cash_transactions WHERE company_id = ?", BigDecimal.class,
                company.getId())).as("the cash book holds what the drawer should")
                .isEqualByComparingTo(expectedCash());
    }

    @Test
    void aTipOfAClosedShift_canNoLongerBeCancelled() {
        RestaurantPaymentDto paid = payWithTips("c-1", tip(TenderType.CASH, "1000"));
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("15160"), null));
        setRootCtx();
        String tipUid = tips.list(paid.order().uid()).get(0).uid();
        assertThatThrownBy(() -> tips.cancel(tipUid, new VoidRestaurantTipRequest("late", null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("closed");
    }

    @Test
    void voidingTheSale_leavesTheTipWithTheWaiter() {
        RestaurantPaymentDto paid = payWithTips("s-1", tip(TenderType.CASH, "1000"));
        setRootCtx();
        posSales.reverseSale(paid.invoice().uid(), new VoidInvoiceRequest("Wrong table"));
        assertThat(unpaid()).isEqualByComparingTo("1000");
        assertThat(expectedCash()).isEqualByComparingTo("1000");
    }

    // ------------------------------------------------------------------ report

    @Test
    void theReport_showsTakenPaidOutAndOwed_byDay() {
        payWithTips("r-1", tip(TenderType.CASH, "1000"), tip(TenderType.MOBILE_MONEY, "2000"),
                tip(TenderType.CARD, "3000"));
        payOut("r-out", "1500");
        setRootCtx();
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        var r = tipsReport.tips(company.getId(), today, today, null);
        assertThat(r.rows()).hasSize(1);
        var row = r.rows().get(0);
        assertThat(row.waiterUid()).isEqualTo(waiterUid);
        assertThat(row.cash()).isEqualByComparingTo("1000");
        assertThat(row.mobile()).isEqualByComparingTo("2000");
        assertThat(row.card()).isEqualByComparingTo("3000");
        assertThat(row.total()).isEqualByComparingTo("6000");
        assertThat(row.paidOut()).isEqualByComparingTo("1500");
        assertThat(row.unpaid()).isEqualByComparingTo("4500");
        assertThat(row.serviceCharge()).isZero();
        assertThat(r.totals().unpaid()).isEqualByComparingTo("4500");

        var tomorrow = tipsReport.tips(company.getId(), today.plusDays(1), today.plusDays(1),
                branch.getUid());
        assertThat(tomorrow.rows().get(0).total()).isZero();
        assertThat(tomorrow.rows().get(0).unpaid()).as("still owed").isEqualByComparingTo("4500");
        assertThat(tipsReport.tips(company.getId(), today.minusDays(1), today.minusDays(1), null)
                .rows()).isEmpty();
        assertThat(controller.exportTips(today, today, null, ExportFormat.XLSX).getBody()).isNotEmpty();
    }

    @Autowired com.erp.api.RestaurantReportController controller;
}
