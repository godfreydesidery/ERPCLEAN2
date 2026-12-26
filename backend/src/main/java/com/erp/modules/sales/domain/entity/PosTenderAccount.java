package com.erp.modules.sales.domain.entity;

import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * Which cash/bank account a card, mobile money or cheque payment taken at a till goes to (ADR-0077,
 * #491). The most specific row wins: till, then branch, then company. Never CASH: the drawer always
 * posts to the company Cash account.
 */
@Getter
@Entity
@Table(name = "pos_tender_accounts")
public class PosTenderAccount extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    /** Null = every branch of the company. */
    @Column(name = "branch_id", updatable = false)
    private Long branchId;

    /** Null = every till of the branch. */
    @Column(name = "pos_till_id", updatable = false)
    private Long posTillId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tender_type", nullable = false, updatable = false, length = 20)
    private TenderType tenderType;

    @Column(name = "cash_bank_account_id", nullable = false)
    private Long cashBankAccountId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected PosTenderAccount() {}

    public PosTenderAccount(Long companyId, Long branchId, Long posTillId, TenderType tenderType,
                            Long cashBankAccountId, Long createdBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.posTillId = posTillId;
        this.tenderType = tenderType;
        this.cashBankAccountId = cashBankAccountId;
        this.createdBy = createdBy;
    }

    /** Point it at another account. Payments already saved keep the account they were saved with. */
    public void changeAccount(Long cashBankAccountId, Long actor) {
        this.cashBankAccountId = cashBankAccountId;
        this.updatedAt = Instant.now();
        this.updatedBy = actor;
    }

    /** Does this row cover a payment taken on that till? */
    public boolean covers(Long saleBranchId, Long saleTillId) {
        return (branchId == null || branchId.equals(saleBranchId))
                && (posTillId == null || posTillId.equals(saleTillId));
    }

    /** 2 = one till, 1 = one branch, 0 = the whole company. */
    public int specificity() {
        return posTillId != null ? 2 : branchId != null ? 1 : 0;
    }
}
