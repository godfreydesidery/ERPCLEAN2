package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.BillLineRequest;
import com.erp.modules.ap.domain.dto.BillReceiptRequest;
import com.erp.modules.ap.domain.dto.EnterBillRequest;
import com.erp.modules.ap.domain.dto.SupplierBillDto;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.modules.purchases.domain.dto.GoodsReceiptDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptLineDto;
import com.erp.modules.purchases.domain.dto.ReceiptBillingReader;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ReceiptBillServiceImpl implements ReceiptBillService {

    private final PurchaseMatchReader  purchases;
    private final ReceiptBillingReader billing;
    private final SupplierBillService  bills;
    private final BillMatchService     matching;
    private final CompanyRepository    companies;
    private final SupplierRepository   suppliers;

    public ReceiptBillServiceImpl(PurchaseMatchReader purchases, ReceiptBillingReader billing,
                                  SupplierBillService bills, BillMatchService matching,
                                  CompanyRepository companies, SupplierRepository suppliers) {
        this.purchases = purchases;
        this.billing   = billing;
        this.bills     = bills;
        this.matching  = matching;
        this.companies = companies;
        this.suppliers = suppliers;
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> billsFor(String goodsReceiptUid) {
        return billsFor(purchases.receipt(goodsReceiptUid));
    }

    private List<String> billsFor(GoodsReceiptDto receipt) {
        return billing.billsClaimingReceiptLines(receipt.companyId(),
                receipt.lines().stream().map(GoodsReceiptLineDto::uid).toList());
    }

    @Override
    public SupplierBillDto billReceipt(BillReceiptRequest req) {
        // Scope is checked by the receipt read, and again when the bill is entered.
        GoodsReceiptDto receipt = purchases.receipt(req.goodsReceiptUid());
        if (!"RECEIVED".equals(receipt.status().name())) {
            throw new IllegalStateException("Only goods that were received can be billed.");
        }
        List<String> already = billsFor(receipt);
        if (!already.isEmpty()) {
            throw new ConflictException("These goods are already on supplier bill "
                    + String.join(", ", already) + ".");
        }
        String companyUid = companies.findScopedById(receipt.companyId())
                .orElseThrow(() -> new NotFoundException("Company not found.")).getUid();
        String supplierUid = suppliers
                .findByCompanyIdAndIdIn(receipt.companyId(), List.of(receipt.supplierId()))
                .stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Supplier not found.")).getUid();
        // The order is named on the bill, so the three-way match has all it needs, and payment waits
        // for a manager when the goods came without an order.
        Map<Long, String> orderLines = purchases.poLineUids(receipt.purchaseOrderUid());
        List<BillLineRequest> lines = receipt.lines().stream()
                .map(l -> new BillLineRequest(l.productId(), orderLines.get(l.purchaseOrderLineId()),
                        l.uid(), l.productCode() + " - " + l.productName(), l.receivedQty(),
                        l.unitCostAmount()))
                .toList();
        String typed = req.supplierInvoiceNo() == null ? "" : req.supplierInvoiceNo().trim();
        SupplierBillDto bill = bills.enterBill(new EnterBillRequest(companyUid, supplierUid,
                typed.isEmpty() ? receipt.receiptNumber() : typed, receipt.purchaseOrderUid(),
                req.billDate(), null, req.vatAmount(), receipt.currency(), null, lines));
        matching.runMatch(bill.uid());
        return bills.getByUid(bill.uid());
    }
}
