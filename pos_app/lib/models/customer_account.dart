import '../core/json.dart';
import '../l10n/l10n.dart';
import 'enums.dart';

/// A named customer's account as the till sees it (G-44):
/// `GET /pos/customers/uid/{uid}/account`.
///
/// Every amount is in the company base currency ([currency]). [creditLimit] and
/// [available] are null when the customer has no credit limit set.
class CustomerAccount {
  const CustomerAccount({
    required this.customerUid,
    required this.customerName,
    required this.customerKind,
    required this.creditAllowed,
    required this.onHold,
    required this.currency,
    required this.outstanding,
    required this.overdue,
    this.holdReason,
    this.creditLimit,
    this.available,
    this.message,
  });

  final String customerUid;
  final String customerName;
  final String customerKind;

  /// The server's verdict: a credit-account customer whose account is not on
  /// hold. The till offers "On account" only when this is true.
  final bool creditAllowed;
  final bool onHold;
  final String? holdReason;
  final String currency;
  final double outstanding;
  final double overdue;
  final double? creditLimit;
  final double? available;

  /// One friendly line from the server (e.g. why credit is not allowed).
  final String? message;

  bool get isWalkIn => customerKind == 'CASH_WALK_IN';
  bool get isCreditAccount => customerKind == 'CREDIT_ACCOUNT';

  factory CustomerAccount.fromJson(Map<String, dynamic> j) => CustomerAccount(
        customerUid: asStrOr(j['customerUid']),
        customerName: asStrOr(j['customerName']),
        customerKind: asStrOr(j['customerKind']),
        creditAllowed: asBool(j['creditAllowed']),
        onHold: asBool(j['onHold']),
        holdReason: asStr(j['holdReason']),
        currency: asStrOr(j['currency']),
        outstanding: asNumOr(j['outstanding']),
        overdue: asNumOr(j['overdue']),
        creditLimit: asNum(j['creditLimit']),
        available: asNum(j['available']),
        message: asStr(j['message']),
      );
}

/// One invoice a debt payment settled (oldest first).
class DebtAllocation {
  const DebtAllocation({this.documentNumber, required this.amount});

  final String? documentNumber;
  final double amount;

  factory DebtAllocation.fromJson(Map<String, dynamic> j) => DebtAllocation(
        documentNumber: asStr(j['documentNumber']),
        amount: asNumOr(j['amount']),
      );
}

/// A customer's payment against what they owe, taken at the till (G-44):
/// `POST /pos/sessions/uid/{uid}/debt-payments`.
class DebtPayment {
  const DebtPayment({
    required this.receiptUid,
    required this.receiptNumber,
    required this.customerUid,
    required this.customerName,
    required this.currency,
    required this.amount,
    required this.tenderType,
    required this.allocations,
    required this.onAccount,
    required this.balanceAfter,
    this.receiptDate,
    this.reference,
    this.sessionUid,
    this.cashierName,
  });

  final String receiptUid;
  final String receiptNumber;
  final DateTime? receiptDate;
  final String customerUid;
  final String customerName;
  final String currency;
  final double amount;
  final TenderType tenderType;
  final String? reference;
  final List<DebtAllocation> allocations;

  /// The part not applied to any invoice — kept as credit on the account.
  final double onAccount;

  /// What the customer still owes after this payment.
  final double balanceAfter;
  final String? sessionUid;
  final String? cashierName;

  factory DebtPayment.fromJson(Map<String, dynamic> j) => DebtPayment(
        receiptUid: asStrOr(j['receiptUid']),
        receiptNumber: asStrOr(j['receiptNumber']),
        receiptDate: asDate(j['receiptDate']),
        customerUid: asStrOr(j['customerUid']),
        customerName: asStrOr(j['customerName']),
        currency: asStrOr(j['currency']),
        amount: asNumOr(j['amount']),
        tenderType: TenderType.fromWire(asStr(j['tenderType'])),
        reference: asStr(j['reference']),
        allocations: asList(j['allocations'], DebtAllocation.fromJson),
        onAccount: asNumOr(j['onAccount']),
        balanceAfter: asNumOr(j['balanceAfter']),
        sessionUid: asStr(j['sessionUid']),
        cashierName: asStr(j['cashierName']),
      );
}

/// The tenders a debt payment may be taken in at the till.
const List<TenderType> kDebtPaymentTenders = [
  TenderType.cash,
  TenderType.mobileMoney,
  TenderType.card,
];

/// The server's column width for a debt payment's reference.
const int kDebtReferenceMax = 40;

/// The body of `POST /pos/sessions/uid/{uid}/debt-payments`.
Map<String, dynamic> buildDebtPaymentRequest({
  required String customerUid,
  required double amount,
  required TenderType tenderType,
  String? reference,
}) {
  final ref = reference?.trim() ?? '';
  return {
    'customerUid': customerUid,
    'amount': amount,
    'tenderType': tenderType.wire,
    'reference': ref.isEmpty
        ? null
        : (ref.length > kDebtReferenceMax ? ref.substring(0, kDebtReferenceMax) : ref),
  };
}

/// Why a debt payment cannot be submitted yet, or null when it can.
String? debtPaymentProblem({
  required double amount,
  required TenderType tenderType,
  String? reference,
}) {
  final t = L10n.ui;
  if (amount <= 0) return t.msgDebtEnterAmount;
  if (!kDebtPaymentTenders.contains(tenderType)) {
    return t.msgDebtTenderTypes;
  }
  // As on a sale: a mobile money reference is a must, a card approval number is not.
  if (tenderType == TenderType.mobileMoney && (reference?.trim() ?? '').isEmpty) {
    return t.msgDebtKeyMobileRef;
  }
  return null;
}

/// The message shown wherever credit or a debt payment is not possible offline.
const String kCreditNeedsOnline = 'Credit and debt payments need the till to be online.';

/// [kCreditNeedsOnline] in the screen language. The English constant stays for
/// callers that need a compile-time constant.
String get creditNeedsOnlineMessage => L10n.ui.msgCreditNeedsOnline;

/// Whether the payment sheet may offer "On account" for [customerKind], and
/// the one line to show when it may not (null = nothing worth saying).
///
/// [account] is the server's view when it could be read; null when it could
/// not (still loading, or the cashier may not read balances). The server
/// re-checks everything, so an unknown account does not hide the option.
({bool available, String? note}) onAccountAvailability({
  required bool offline,
  required String? customerKind,
  CustomerAccount? account,
}) {
  if (customerKind == null || customerKind == 'CASH_WALK_IN') {
    return (available: false, note: null);
  }
  if (offline) return (available: false, note: creditNeedsOnlineMessage);
  if (customerKind != 'CREDIT_ACCOUNT') {
    return (
      available: false,
      note: L10n.ui.msgNoCreditAccount
    );
  }
  if (account != null && !account.creditAllowed) {
    return (
      available: false,
      note: account.message ??
          (account.onHold
              ? L10n.ui.msgAccountOnHold
              : L10n.ui.msgCannotBuyOnAccount)
    );
  }
  return (available: true, note: null);
}
