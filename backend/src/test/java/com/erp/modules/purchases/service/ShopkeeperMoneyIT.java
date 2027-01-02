package com.erp.modules.purchases.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.ap.domain.dto.BillReceiptRequest;
import com.erp.modules.ap.domain.dto.PaySingleBillRequest;
import com.erp.modules.ap.domain.dto.SupplierBillDto;
import com.erp.modules.ap.domain.enums.DirectReceiptRatificationState;
import com.erp.modules.ap.domain.enums.SupplierBillStatus;
import com.erp.modules.ap.service.ApAgeingQuery;
import com.erp.modules.ap.service.ApGlSeeder;
import com.erp.modules.ap.service.ApPaymentService;
import com.erp.modules.ap.service.ReceiptBillService;
import com.erp.modules.cashbank.domain.dto.ExpenseDto;
import com.erp.modules.cashbank.domain.dto.RecordExpenseRequest;
import com.erp.modules.cashbank.domain.enums.ExpenseKind;
import com.erp.modules.cashbank.service.CashBankSeeder;
import com.erp.modules.cashbank.service.ExpenseService;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptDto;
import com.erp.modules.purchases.domain.dto.LastReceiptDto;
import com.erp.platform.common.api.ConflictException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** ADR-0093: expenses in plain words, billing a receipt in one step, copying the last receipt. */
class ShopkeeperMoneyIT extends PurchaseReportFixture {

    @Autowired private ExpenseService     expenses;
    @Autowired private ReceiptBillService receiptBills;
    @Autowired private ApPaymentService   payments;
    @Autowired private ApAgeingQuery      ageing;
    @Autowired private LastReceiptQuery   lastReceipts;
    @Autowired private ApGlSeeder         apGlSeeder;
    @Autowired private CashBankSeeder     cashBankSeeder;

    private String cashUid;
    private LocalDate today;

    @BeforeEach
    void seedMoney() {
        apGlSeeder.seedDefaults(company.getId());
        cashBankSeeder.seedDefaults(company.getId());
        cashUid = jdbc.queryForObject("SELECT uid FROM cash_bank_accounts WHERE company_id = ?"
                + " AND account_type = 'CASH' ORDER BY id LIMIT 1", String.class, company.getId());
        today = LocalDate.now(ZONE);
    }

    private ExpenseDto spend(ExpenseKind kind, String amount, String note) {
        return expenses.record(new RecordExpenseRequest(company.getUid(), kind, new BigDecimal(amount),
                today, cashUid, note, null));
    }

    private BigDecimal balanceOf(String code) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0)"
                + " FROM journal_lines l JOIN chart_of_accounts a ON a.id = l.account_id"
                + " WHERE a.company_id = ? AND a.account_code = ?", BigDecimal.class, company.getId(), code);
    }

    private int accounts(String name) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM chart_of_accounts WHERE company_id = ?"
                + " AND name = ?", Integer.class, company.getId(), name);
    }

    @Test
    void anExpenseIsBookedToItsAccount_andListedInPlainWords() {
        ExpenseDto rent = spend(ExpenseKind.RENT, "300000", " January ");

        assertThat(rent.what()).isEqualTo("Rent");
        assertThat(rent.note()).isEqualTo("January");
        assertThat(rent.paidFrom()).isNotBlank();
        assertThat(balanceOf("5200")).isEqualByComparingTo("300000");
        spend(ExpenseKind.UTILITIES, "45000", null);

        assertThat(expenses.recent(company.getId(), 10)).extracting(ExpenseDto::kind)
                .containsExactly(ExpenseKind.UTILITIES, ExpenseKind.RENT);
        assertThat(expenses.recent(company.getId(), 10)).extracting(ExpenseDto::note)
                .containsExactly(null, "January");
    }

    @Test
    void withoutTheRightToSeeCash_aPersonListsOnlyTheirOwn() {
        spend(ExpenseKind.WAGES, "500000", "manager");
        asClerk();
        assertThat(expenses.recent(company.getId(), 10)).isEmpty();
        asRoot(branchA);
        jdbc.update("UPDATE cash_transactions SET created_by = ? WHERE company_id = ?", clerk.getId(),
                company.getId());
        asClerk();
        assertThat(expenses.recent(company.getId(), 10)).extracting(ExpenseDto::note).containsExactly("manager");
    }

    @Test
    void transportAndOther_getTheirAccountOnFirstUse_outsideCostOfSales() {
        assertThat(accounts("Transport")).as("nothing is added before it is used").isZero();
        // The company already uses 5410 for something of its own.
        jdbc.update("INSERT INTO chart_of_accounts (uid, company_id, account_code, name, account_type,"
                + " normal_balance) VALUES (?, ?, '5410', 'Internet', 'EXPENSE', 'DEBIT')",
                uid(), company.getId());

        spend(ExpenseKind.TRANSPORT, "5000", "to the market");
        spend(ExpenseKind.TRANSPORT, "7000", "back");
        spend(ExpenseKind.OTHER, "2000", null);

        assertThat(accounts("Transport")).isEqualTo(1);
        assertThat(balanceOf("5411")).isEqualByComparingTo("12000");
        assertThat(balanceOf("5410")).isEqualByComparingTo("0");
        assertThat(balanceOf("5490")).isEqualByComparingTo("2000");
        assertThat(expenses.recent(company.getId(), 1).get(0).kind()).isEqualTo(ExpenseKind.OTHER);
    }

    @Test
    void aSecondTap_andAFutureDate_areRefused() {
        spend(ExpenseKind.WAGES, "10000", null);
        assertThatThrownBy(() -> spend(ExpenseKind.WAGES, "10000", null))
                .isInstanceOf(ConflictException.class).hasMessageContaining("a moment ago");
        assertThat(spend(ExpenseKind.WAGES, "10000", "second helper").txnNumber()).isNotBlank();

        RecordExpenseRequest tomorrow = new RecordExpenseRequest(company.getUid(), ExpenseKind.RENT,
                BigDecimal.TEN, today.plusDays(1), cashUid, null, null);
        assertThatThrownBy(() -> expenses.record(tomorrow)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void goodsReceivedOnAnOrder_areBilledInOneStep_once_andPaid() {
        ProductDto x = product("Bill X");
        var order = placeOrder(supplier1, "TZS", new Object[] {x.uid(), "10", "100"});
        GoodsReceiptDto receipt = receive(order, 0, "10");
        assertThat(receiptBills.billsFor(receipt.uid())).isEmpty();

        SupplierBillDto bill = receiptBills.billReceipt(
                new BillReceiptRequest(receipt.uid(), "INV-77", today, null));

        assertThat(bill.status()).isEqualTo(SupplierBillStatus.MATCHED);
        assertThat(bill.outstandingAmount()).isEqualByComparingTo("1000");
        assertThat(bill.purchaseOrderUid()).isEqualTo(order.uid());
        assertThat(receiptBills.billsFor(receipt.uid())).containsExactly("INV-77");
        assertThatThrownBy(() -> receiptBills.billReceipt(
                new BillReceiptRequest(receipt.uid(), "INV-78", today, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("INV-77");

        assertThat(ageing.supplierAgeing(company.getId(), today)).singleElement().satisfies(r -> {
            assertThat(r.total()).isEqualByComparingTo("1000");
            assertThat(r.oldestBillDate()).isEqualTo(today);
        });
        payments.paySingle(new PaySingleBillRequest(company.getUid(), bill.uid(),
                new BigDecimal("1000"), today, "CASH", null, cashUid));
        assertThat(ageing.supplierAgeing(company.getId(), today)).isEmpty();
    }

    @Test
    void goodsWithoutAnOrder_areOwedAtOnce_andPaidWhenNoOneHasToApprove() {
        GoodsReceiptDto receipt = receiveDirect(supplier2, product("Bill Y"), "4", "55");

        SupplierBillDto bill = receiptBills.billReceipt(
                new BillReceiptRequest(receipt.uid(), "  ", today, null));

        assertThat(bill.supplierInvoiceNo()).as("the supplier gave no paper")
                .isEqualTo(receipt.receiptNumber());
        assertThat(bill.status()).isEqualTo(SupplierBillStatus.MATCHED);
        assertThat(bill.directReceiptRatification())
                .as("no approval rule here; waiting for one is in DirectReceiptRatificationGuardTest")
                .isEqualTo(DirectReceiptRatificationState.RATIFIED);
        payments.paySingle(new PaySingleBillRequest(company.getUid(), bill.uid(),
                new BigDecimal("220"), today, "CASH", null, cashUid));
        assertThat(ageing.supplierAgeing(company.getId(), today)).isEmpty();
    }

    @Test
    void aVoidedReceiptIsNotBilled() {
        GoodsReceiptDto receipt = receiveDirect(supplier2, product("Bill Z"), "1", "10");
        voidReceipt(receipt);
        assertThatThrownBy(() -> receiptBills.billReceipt(
                new BillReceiptRequest(receipt.uid(), null, today, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theLastReceipt_isTheLatestFromThatSupplier_withoutSwitchedOffItems() {
        ProductDto kept = product("Copy kept");
        ProductDto gone = product("Copy gone");
        assertThat(lastReceipts.lastFrom(company.getUid(), supplier1.uid())).isEmpty();
        receiveDirect(supplier1, kept, "3", "20");
        receiveDirect(supplier2, kept, "9", "99");
        var order = placeOrder(supplier1, "TZS", new Object[] {gone.uid(), "1", "5"});
        GoodsReceiptDto latest = receive(order, 0, "1");
        jdbc.update("UPDATE products SET status = 'INACTIVE' WHERE uid = ?", gone.uid());

        LastReceiptDto last = lastReceipts.lastFrom(company.getUid(), supplier1.uid()).orElseThrow();
        assertThat(last.receiptNumber()).isEqualTo(latest.receiptNumber());
        assertThat(last.leftOut()).isEqualTo(1);
        assertThat(last.lines()).isEmpty();

        voidReceipt(latest);
        last = lastReceipts.lastFrom(company.getUid(), supplier1.uid()).orElseThrow();
        assertThat(last.lines()).singleElement().satisfies(l -> {
            assertThat(l.productUid()).isEqualTo(kept.uid());
            assertThat(l.unitUid()).isEqualTo(pcsUid);
            assertThat(l.qty()).isEqualByComparingTo("3");
            assertThat(l.unitCostAmount()).isEqualByComparingTo("20");
        });
    }
}
