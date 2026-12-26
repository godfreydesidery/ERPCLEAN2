package com.erp.modules.sales.domain.entity;

import com.erp.modules.sales.domain.enums.RestaurantDepositEntryType;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;

/**
 * One event on a booking's deposit (ADR-0085 C-2): taken, used on a bill, given back or kept.
 * Append-only. What is still held is TAKEN - USED - REFUNDED - KEPT, where a USED row stops
 * counting once its sale is voided.
 */
@Getter
@Entity
@Table(name = "restaurant_deposits")
public class RestaurantDeposit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid = Ulid.next();

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "restaurant_reservation_id", nullable = false, updatable = false)
    private Long restaurantReservationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false, length = 10)
    private RestaurantDepositEntryType entryType;

    @Column(name = "pos_session_id", updatable = false)
    private Long posSessionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tender_type", updatable = false, length = 20)
    private TenderType tenderType;

    @Column(name = "cash_bank_account_id", updatable = false)
    private Long cashBankAccountId;

    @Column(name = "sales_invoice_id", updatable = false)
    private Long salesInvoiceId;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(name = "reference", updatable = false, length = 80)
    private String reference;

    @Column(name = "reason", updatable = false, length = 255)
    private String reason;

    @Column(name = "approved_by", updatable = false)
    private Long approvedBy;

    @Column(name = "idempotency_key", updatable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "journal_entry_uid", length = 26)
    private String journalEntryUid;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected RestaurantDeposit() {}

    private RestaurantDeposit(RestaurantReservation booking, RestaurantDepositEntryType entryType,
                              BigDecimal amount, String currency, Long createdBy) {
        this.companyId               = booking.getCompanyId();
        this.branchId                = booking.getBranchId();
        this.restaurantReservationId = booking.getId();
        this.entryType               = entryType;
        this.amount                  = amount;
        this.currency                = currency;
        this.createdBy               = createdBy;
    }

    /** Money taken on a till; {@code uid} is also what its journal is booked under. */
    public static RestaurantDeposit taken(String uid, RestaurantReservation booking, Long sessionId,
                                          TenderType tender, Long accountId, BigDecimal amount,
                                          String currency, String reference, String key,
                                          String journalUid, Long by) {
        var d = new RestaurantDeposit(booking, RestaurantDepositEntryType.TAKEN, amount, currency, by);
        d.uid = uid;
        d.posSessionId = sessionId;
        d.tenderType = tender;
        d.cashBankAccountId = accountId;
        d.reference = reference;
        d.idempotencyKey = key;
        d.journalEntryUid = journalUid;
        return d;
    }

    /** Put on the sale that paid the guests' order; that sale's journal books it. */
    public static RestaurantDeposit used(RestaurantReservation booking, Long sessionId, Long invoiceId,
                                         BigDecimal amount, String currency, Long by) {
        var d = new RestaurantDeposit(booking, RestaurantDepositEntryType.USED, amount, currency, by);
        d.posSessionId = sessionId;
        d.salesInvoiceId = invoiceId;
        return d;
    }

    /** Cash given back from a drawer. */
    public static RestaurantDeposit refunded(RestaurantReservation booking, Long sessionId,
                                             Long accountId, BigDecimal amount, String currency,
                                             String reason, Long approvedBy, String key,
                                             String journalUid, Long by) {
        var d = new RestaurantDeposit(booking, RestaurantDepositEntryType.REFUNDED, amount, currency, by);
        d.posSessionId = sessionId;
        d.tenderType = TenderType.CASH;
        d.cashBankAccountId = accountId;
        d.reason = reason;
        d.approvedBy = approvedBy;
        d.idempotencyKey = key;
        d.journalEntryUid = journalUid;
        return d;
    }

    /** Kept by the business because the guests never came. */
    public static RestaurantDeposit kept(String uid, RestaurantReservation booking, BigDecimal amount,
                                         String currency, String reason, Long approvedBy, String key,
                                         String journalUid, Long by) {
        var d = new RestaurantDeposit(booking, RestaurantDepositEntryType.KEPT, amount, currency, by);
        d.uid = uid;
        d.reason = reason;
        d.approvedBy = approvedBy;
        d.idempotencyKey = key;
        d.journalEntryUid = journalUid;
        return d;
    }
}
