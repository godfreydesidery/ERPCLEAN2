package com.erp.modules.cashbank.domain.entity;

import com.erp.platform.common.domain.UidEntity;
import com.erp.platform.common.money.CurrencyCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;

/**
 * Cash taken to the bank with its slip — BDP-#### (ADR-0084 A-10). Never changed once recorded; the
 * money itself is the ordinary cash transfer it names. Its shifts are in bank_deposit_sessions.
 */
@Getter
@Entity
@Table(name = "bank_deposits")
public class BankDeposit extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "deposit_number", nullable = false, length = 30, updatable = false)
    private String depositNumber;

    @Column(name = "deposit_date", nullable = false, updatable = false)
    private LocalDate depositDate;

    @Column(name = "slip_number", nullable = false, length = 60, updatable = false)
    private String slipNumber;

    @Column(name = "from_account_id", nullable = false, updatable = false)
    private Long fromAccountId;

    @Column(name = "bank_account_id", nullable = false, updatable = false)
    private Long bankAccountId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private CurrencyCode currency;

    @Column(name = "note", updatable = false)
    private String note;

    @Column(name = "cash_transfer_id", nullable = false, updatable = false)
    private Long cashTransferId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected BankDeposit() {
        // JPA
    }

    public BankDeposit(Long companyId, Long branchId, String depositNumber, LocalDate depositDate,
                       String slipNumber, Long fromAccountId, Long bankAccountId, BigDecimal amount,
                       String currency, String note, Long cashTransferId, Long createdBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.depositNumber = depositNumber;
        this.depositDate = depositDate;
        this.slipNumber = slipNumber;
        this.fromAccountId = fromAccountId;
        this.bankAccountId = bankAccountId;
        this.amount = amount;
        this.currency = CurrencyCode.of(currency);
        this.note = note;
        this.cashTransferId = cashTransferId;
        this.createdBy = createdBy;
    }
}
