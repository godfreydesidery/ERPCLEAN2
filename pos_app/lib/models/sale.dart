import '../core/json.dart';
import 'enums.dart';
import 'stock_batch.dart';

/// A single tender on a POS sale request (`PosSaleRequest.PosTender`). Populate
/// only the instrument field relevant to [tenderType].
class PosTender {
  PosTender({
    required this.tenderType,
    required this.amount,
    this.reference,
    this.cashBankAccountId,
    this.chequeId,
    this.mobileMoneyRef,
    this.cardRef,
    this.authorisedByUid,
    this.voucherCode,
    this.voucherLast4,
    this.voucherLeft,
  });

  final TenderType tenderType;
  final double amount;
  final String? reference;
  final String? cashBankAccountId;
  final String? chequeId;
  final String? mobileMoneyRef;
  final String? cardRef;

  /// Complimentary only: the manager who approved it (step-up authoriser uid).
  final String? authorisedByUid;

  /// Voucher only: its code, as good as cash, so never stored or shown again.
  final String? voucherCode;
  final String? voucherLast4;

  /// Voucher only: what is left on it after this payment, for the receipt.
  final double? voucherLeft;

  Map<String, dynamic> toJson() => {
        'tenderType': tenderType.wire,
        'amount': amount,
        if (reference != null) 'reference': reference,
        if (cashBankAccountId != null) 'cashBankAccountId': cashBankAccountId,
        if (chequeId != null) 'chequeId': chequeId,
        if (mobileMoneyRef != null) 'mobileMoneyRef': mobileMoneyRef,
        if (cardRef != null) 'cardRef': cardRef,
        if (authorisedByUid != null) 'authorisedByUid': authorisedByUid,
        if (voucherCode != null) 'voucherCode': voucherCode,
      };
}

/// What is left on a voucher a sale was paid with (ERP ADR-0086).
class VoucherLeft {
  const VoucherLeft({required this.last4, required this.balance});
  final String last4;
  final double balance;

  factory VoucherLeft.fromJson(Map<String, dynamic> j) =>
      VoucherLeft(last4: asStrOr(j['last4']), balance: asNumOr(j['balance']));

  Map<String, dynamic> toJson() => {'last4': last4, 'balance': balance};
}

/// `GET /pos/sales/idempotency/{key}` — the definitive answer to "did the sale
/// I sent under this reference actually post?" (K11).
///
/// Cheap and read-only: it consults the idempotency marker alone, runs no
/// business guard and touches neither the session nor stock, so it still
/// answers correctly long after the shift was closed. That is precisely what
/// the old "replay the whole sale" recovery could not do — days later it
/// answered "the session is closed", which is not an answer, so the unfinished
/// sale question could never be closed out.
class PosSaleLookup {
  const PosSaleLookup({
    required this.idempotencyKey,
    required this.verdict,
    required this.message,
    this.invoiceUid,
    this.invoiceNumber,
    this.grossTotalAmount,
  });

  final String idempotencyKey;
  final PosSaleLookupVerdict verdict;
  final String message;

  /// Populated only when [verdict] is POSTED.
  final String? invoiceUid;
  final String? invoiceNumber;
  final double? grossTotalAmount;

  factory PosSaleLookup.fromJson(Map<String, dynamic> j) => PosSaleLookup(
        idempotencyKey: asStrOr(j['idempotencyKey']),
        verdict: PosSaleLookupVerdict.fromWire(asStr(j['verdict'])),
        message: asStrOr(j['message']),
        invoiceUid: asStr(j['invoiceUid']),
        invoiceNumber: asStr(j['invoiceNumber']),
        grossTotalAmount: asNum(j['grossTotalAmount']),
      );
}

/// The finalised invoice header returned by `POST /pos/sales` — the **receipt of
/// record** (AS-8). All money is server-authoritative.
class SalesInvoice {
  SalesInvoice({
    required this.id,
    required this.uid,
    required this.invoiceNumber,
    required this.status,
    required this.customerId,
    required this.customerName,
    required this.agentName,
    required this.currency,
    required this.netTotalAmount,
    required this.vatTotalAmount,
    required this.grossTotalAmount,
    required this.taxSummary,
    required this.finalisedAt,
    required this.notes,
    this.posSessionId,
    this.createdByName,
    this.soldOffline = false,
    this.offlineNumber,
    this.hasReturns = false,
    this.returnedGross = 0,
    this.branchId,
    this.offerSaving = 0,
    this.billDiscount = 0,
    this.pointsEarned = 0,
    this.pointsBalance,
  });

  final String id;
  final String uid;
  final String invoiceNumber;
  final InvoiceStatus status;
  final String customerId;
  final String? customerName;
  final String? agentName;
  final String currency;
  final double netTotalAmount;
  final double vatTotalAmount;
  final double grossTotalAmount;
  final String? taxSummary;
  final DateTime? finalisedAt;
  final String? notes;

  /// The till session the sale was rung in (null off-till, or from a server
  /// older than ERP 1.10.2). A cashier may refund only their own open shift's
  /// sales, so the till compares this with its shift before offering a refund.
  final String? posSessionId;

  /// Who rang the sale. The receipt's CASHIER line prints this, so a reprint
  /// names the person who made the sale rather than whoever is reprinting it.
  final String? createdByName;

  /// ERP ADR-0068: rung while the till was offline. The receipt is marked
  /// OFFLINE on every print, including reprints.
  final bool soldOffline;

  /// The till's provisional number (`OFF-…`). Before sync it is also the
  /// [invoiceNumber]; after sync [invoiceNumber] is the real one.
  final String? offlineNumber;

  /// True while the server has not yet posted this offline sale.
  bool get awaitingSync => soldOffline && invoiceNumber == offlineNumber;

  /// ERP ADR-0072: true once any item of this sale has been returned. The
  /// whole-sale *Refund / reverse* is then refused by the server, so the till
  /// hides it and offers only *Return items*.
  final bool hasReturns;

  /// Cash refunded by item returns so far (0 when none). [grossTotalAmount] is
  /// unchanged by a return; net of returns is `grossTotalAmount - returnedGross`.
  final double returnedGross;

  /// The branch that made the sale. Null on a receipt kept by an older till.
  final String? branchId;

  /// What offers and the bill discount took off, VAT included (ERP ADR-0086).
  final double offerSaving;
  final double billDiscount;

  /// Customer points; the balance is null when the shop has no points.
  final double pointsEarned;
  final double? pointsBalance;

  factory SalesInvoice.fromJson(Map<String, dynamic> j) => SalesInvoice(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        invoiceNumber: asStrOr(j['invoiceNumber']),
        status: InvoiceStatus.fromWire(asStr(j['status'])),
        customerId: asStrOr(j['customerId']),
        customerName: asStr(j['customerName']),
        agentName: asStr(j['agentName']),
        currency: asStrOr(j['currency']),
        netTotalAmount: asNumOr(j['netTotalAmount']),
        vatTotalAmount: asNumOr(j['vatTotalAmount']),
        grossTotalAmount: asNumOr(j['grossTotalAmount']),
        taxSummary: asStr(j['taxSummary']),
        finalisedAt: asDate(j['finalisedAt']),
        notes: asStr(j['notes']),
        posSessionId: asStr(j['posSessionId']),
        createdByName: asStr(j['createdByName']),
        soldOffline: asBool(j['soldOffline']),
        offlineNumber: asStr(j['offlineNumber']),
        hasReturns: asBool(j['hasReturns']),
        returnedGross: asNumOr(j['returnedGross']),
        branchId: asStr(j['branchId']),
        offerSaving: asNumOr(j['offerSavingAmount']),
        billDiscount: asNumOr(j['billDiscountAmount']),
        pointsEarned: asNumOr(j['pointsEarned']),
        pointsBalance: asNum(j['pointsBalance']),
      );

  Map<String, dynamic> toJson() => {
        'id': id,
        'uid': uid,
        'invoiceNumber': invoiceNumber,
        'status': status.wire,
        'customerId': customerId,
        'customerName': customerName,
        'agentName': agentName,
        'currency': currency,
        'netTotalAmount': netTotalAmount,
        'vatTotalAmount': vatTotalAmount,
        'grossTotalAmount': grossTotalAmount,
        'taxSummary': taxSummary,
        'finalisedAt': finalisedAt?.toIso8601String(),
        'notes': notes,
        'posSessionId': posSessionId,
        'createdByName': createdByName,
        'soldOffline': soldOffline,
        'offlineNumber': offlineNumber,
        'hasReturns': hasReturns,
        'returnedGross': returnedGross,
        if (offerSaving > 0) 'offerSavingAmount': offerSaving,
        if (billDiscount > 0) 'billDiscountAmount': billDiscount,
        if (pointsEarned > 0) 'pointsEarned': pointsEarned,
        'pointsBalance': ?pointsBalance,
      };
}

/// A finalised invoice line (`SalesInvoiceLineDto`) — for the printed receipt body.
class InvoiceLine {
  InvoiceLine({
    required this.lineNo,
    required this.productCode,
    required this.productName,
    required this.unitName,
    required this.quantity,
    required this.unitPriceAmount,
    required this.lineDiscountAmount,
    required this.netAmount,
    required this.vatAmount,
    required this.grossAmount,
    required this.vatRate,
    this.vatStatus = VatStatus.unknown,
    this.qtyReturned = 0,
    this.serials = const [],
    this.batches = const [],
    this.offerName,
    this.offerDiscount = 0,
  });

  final int lineNo;
  final String productCode;
  final String productName;
  final String? unitName;
  final double quantity;
  final double unitPriceAmount;
  final double lineDiscountAmount;
  final double netAmount;
  final double vatAmount;
  final double grossAmount;
  final double vatRate;
  final VatStatus vatStatus;

  /// ERP ADR-0072: how much of this line has been returned (0 when none).
  final double qtyReturned;

  /// ERP ADR-0078: the units sold on this line, with their warranty.
  final List<SoldSerial> serials;

  /// ERP ADR-0083: the batches this line was sold from.
  final List<SoldBatch> batches;

  /// The offer on this line and its part of [lineDiscountAmount] (ERP ADR-0086).
  final String? offerName;
  final double offerDiscount;

  factory InvoiceLine.fromJson(Map<String, dynamic> j) => InvoiceLine(
        lineNo: asIntOr(j['lineNo']),
        productCode: asStrOr(j['productCode']),
        productName: asStrOr(j['productName']),
        unitName: asStr(j['unitName']),
        quantity: asNumOr(j['quantity']),
        unitPriceAmount: asNumOr(j['unitPriceAmount']),
        lineDiscountAmount: asNumOr(j['lineDiscountAmount']),
        netAmount: asNumOr(j['netAmount']),
        vatAmount: asNumOr(j['vatAmount']),
        grossAmount: asNumOr(j['grossAmount']),
        vatRate: asNumOr(j['vatRate']),
        vatStatus: VatStatus.fromWire(asStr(j['vatStatus'])),
        qtyReturned: asNumOr(j['qtyReturned']),
        serials: asList(j['serials'], SoldSerial.fromJson),
        batches: asList(j['batches'], SoldBatch.fromJson),
        offerName: asStr(j['promotionName']),
        offerDiscount: asNumOr(j['promotionDiscountAmount']),
      );

  Map<String, dynamic> toJson() => {
        'lineNo': lineNo,
        'productCode': productCode,
        'productName': productName,
        'unitName': unitName,
        'quantity': quantity,
        'unitPriceAmount': unitPriceAmount,
        'lineDiscountAmount': lineDiscountAmount,
        'netAmount': netAmount,
        'vatAmount': vatAmount,
        'grossAmount': grossAmount,
        'vatRate': vatRate,
        'vatStatus': vatStatus.wire,
        'qtyReturned': qtyReturned,
        if (serials.isNotEmpty) 'serials': [for (final s in serials) s.toJson()],
        if (batches.isNotEmpty) 'batches': [for (final b in batches) b.toJson()],
        'promotionName': ?offerName,
        if (offerDiscount > 0) 'promotionDiscountAmount': offerDiscount,
      };
}

/// One unit sold (`SoldSerialDto`): its IMEI / serial number and the last day
/// of its warranty (`yyyy-MM-dd`), null when it was sold without one.
class SoldSerial {
  const SoldSerial({required this.number, this.warrantyUntil, this.returned = false});

  final String number;
  final String? warrantyUntil;
  final bool returned;

  factory SoldSerial.fromJson(Map<String, dynamic> j) => SoldSerial(
        number: asStrOr(j['serialNumber']),
        warrantyUntil: asStr(j['warrantyUntil']),
        returned: asBool(j['returned']),
      );

  Map<String, dynamic> toJson() => {
        'serialNumber': number,
        'warrantyUntil': warrantyUntil,
        'returned': returned,
      };
}

/// A finalised invoice payment (`SalesInvoicePaymentDto`) — receipt tender lines.
class InvoicePayment {
  InvoicePayment({
    required this.tenderType,
    required this.amount,
    required this.changeAmount,
    required this.reference,
  });

  final TenderType tenderType;
  final double amount;
  final double changeAmount;
  final String? reference;

  static final _exchange = RegExp(r'^EXCHANGE (\d+(?:\.\d+)?)$');

  /// The part of a cash payment that is goods brought back in an exchange, not
  /// money. The server puts both in one cash payment and marks it
  /// `EXCHANGE 5000` (ERP ADR-0080). 0 for every other payment.
  double get goodsReturned {
    if (tenderType != TenderType.cash) return 0;
    final m = _exchange.firstMatch(reference?.trim() ?? '');
    return (double.tryParse(m?.group(1) ?? '') ?? 0).clamp(0, amount).toDouble();
  }

  factory InvoicePayment.fromJson(Map<String, dynamic> j) => InvoicePayment(
        tenderType: TenderType.fromWire(asStr(j['tenderType'])),
        amount: asNumOr(j['amount']),
        changeAmount: asNumOr(j['changeAmount']),
        reference: asStr(j['reference']),
      );

  Map<String, dynamic> toJson() => {
        'tenderType': tenderType.wire,
        'amount': amount,
        'changeAmount': changeAmount,
        'reference': reference,
      };
}

/// A fully-loaded receipt: header + lines + payments, persisted in the local
/// receipt journal so it can be reprinted without re-posting (G-8).
class Receipt {
  Receipt({
    required this.invoice,
    required this.lines,
    required this.payments,
    required this.clientTxnId,
    required this.tenderedAmount,
    this.vouchers = const [],
    this.tillChange,
    this.cashTip = 0,
  });

  /// This receipt with what is left on the vouchers among [tenders], and what
  /// the till alone knows about the money to hand back.
  Receipt withVouchers(List<PosTender> tenders, {double? tillChange, double cashTip = 0}) =>
      Receipt(
        tillChange: tillChange,
        cashTip: cashTip,
        invoice: invoice,
        lines: lines,
        payments: payments,
        clientTxnId: clientTxnId,
        tenderedAmount: tenderedAmount,
        vouchers: [
          for (final t in tenders)
            if (t.voucherLeft != null)
              VoucherLeft(last4: t.voucherLast4 ?? '', balance: t.voucherLeft!),
        ],
      );

  final SalesInvoice invoice;
  final List<InvoiceLine> lines;
  final List<InvoicePayment> payments;

  /// The durable client transaction id used as `X-Request-Id` across attempts.
  final String clientTxnId;

  /// Known only to the till that took the payment.
  final List<VoucherLeft> vouchers;

  /// The change the till worked out from several payments, for when the server's
  /// own payment rows could not be read. Null: nothing to add to [changeDue].
  final double? tillChange;

  /// Cash tips the guests left out of their change.
  final double cashTip;

  /// Cash presented (receipt aid; not stored on the invoice).
  final double? tenderedAmount;

  double get changeDue {
    final paid = payments.fold<double>(0, (s, p) => s + p.amount);
    final change = payments.fold<double>(0, (s, p) => s + p.changeAmount);
    if (change > 0) return change;
    if (tenderedAmount != null) {
      return (tenderedAmount! - invoice.grossTotalAmount).clamp(0, double.infinity);
    }
    return (paid - invoice.grossTotalAmount).clamp(0, double.infinity);
  }

  /// The money to hand back now, straight after the sale. Screen only: the
  /// receipt prints [changeDue].
  double get changeToGive {
    final recorded = payments.any((p) => p.changeAmount > 0);
    final change = recorded ? changeDue : (tillChange ?? changeDue);
    return (change - cashTip).clamp(0, double.infinity);
  }

  /// What the receipt says was paid with [p]: for cash, the money handed over.
  /// The server records a plain cash sale as the exact amount kept and no change,
  /// so the change this till worked out belongs on top. A payment that carries its
  /// own change already includes it. Goods brought back in an exchange are left out.
  double printedAmount(InvoicePayment p) {
    final carried = payments.any((x) => x.changeAmount > 0);
    final firstCash =
        payments.where((x) => x.tenderType == TenderType.cash).firstOrNull;
    final change = !carried && identical(p, firstCash) ? changeDue : 0.0;
    return p.amount - p.goodsReturned + change;
  }

  /// G-44: what this sale left on the customer's account — the total less the
  /// payments net of change. 0 for a fully paid sale, and 0 when the lines were
  /// not loaded (a receipt built from the header alone cannot tell an unloaded
  /// payment list from a sale on account, so it claims nothing).
  double get onAccountAmount {
    if (lines.isEmpty || invoice.soldOffline) return 0;
    final paid = payments.fold<double>(0, (s, p) => s + p.amount - p.changeAmount);
    final owed = invoice.grossTotalAmount - paid;
    return owed > 0.005 ? owed : 0;
  }

  Map<String, dynamic> toJson() => {
        'invoice': invoice.toJson(),
        'lines': lines.map((l) => l.toJson()).toList(),
        'payments': payments.map((p) => p.toJson()).toList(),
        'clientTxnId': clientTxnId,
        'tenderedAmount': tenderedAmount,
        if (vouchers.isNotEmpty) 'vouchers': [for (final v in vouchers) v.toJson()],
      };

  factory Receipt.fromJson(Map<String, dynamic> j) => Receipt(
        invoice: SalesInvoice.fromJson(asMap(j['invoice'])),
        lines: asList(j['lines'], InvoiceLine.fromJson),
        payments: asList(j['payments'], InvoicePayment.fromJson),
        clientTxnId: asStrOr(j['clientTxnId']),
        tenderedAmount: asNum(j['tenderedAmount']),
        vouchers: asList(j['vouchers'], VoucherLeft.fromJson),
      );
}
