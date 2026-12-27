// Session Report (ERP 2026-12-02+): GET /pos/sessions/search and
// GET /pos/sessions/uid/{uid}/report. Money tolerant of number/string; Java
// longs (counts) arrive as JSON strings and are parsed with asIntOr.
import '../core/json.dart';
import 'enums.dart';
import 'pos.dart';

/// One session in the search: the Z total and the number of paid sales.
class SessionSearchRow {
  SessionSearchRow({
    required this.uid,
    required this.sessionNumber,
    required this.status,
    required this.branchName,
    required this.tillName,
    required this.cashierName,
    required this.openedAt,
    required this.closedAt,
    required this.salesAmount,
    required this.salesCount,
  });

  factory SessionSearchRow.fromJson(Map<String, dynamic> j) => SessionSearchRow(
        uid: asStrOr(j['uid']),
        sessionNumber: asStrOr(j['sessionNumber']),
        status: PosSessionStatus.fromWire(asStr(j['status'])),
        branchName: asStrOr(j['branchName']),
        tillName: asStrOr(j['tillName']),
        cashierName: asStrOr(j['cashierName']),
        openedAt: asDate(j['openedAt']),
        closedAt: asDate(j['closedAt']),
        salesAmount: asNum(j['salesAmount']),
        salesCount: asIntOr(j['salesCount']),
      );

  final String uid;
  final String sessionNumber;
  final PosSessionStatus status;
  final String branchName;
  final String tillName;
  final String cashierName;
  final DateTime? openedAt;
  final DateTime? closedAt;

  /// Null when withheld: an unsettled shift, read by someone who counts blind.
  final double? salesAmount;
  final int salesCount;
}

/// One item sold in the session (sold less returned).
class SessionItem {
  SessionItem(this.code, this.name, this.unit, this.quantity, this.amount);

  factory SessionItem.fromJson(Map<String, dynamic> j) => SessionItem(
        asStrOr(j['productCode']),
        asStrOr(j['productName']),
        asStrOr(j['unitName']),
        asNumOr(j['quantity']),
        asNumOr(j['amount']),
      );

  final String code;
  final String name;
  final String unit;
  final double quantity;
  final double amount;
}

/// One waiter (the cashier, for a counter sale).
class SessionWaiter {
  SessionWaiter({
    required this.name,
    required this.amount,
    required this.bills,
    required this.averageBill,
    required this.guests,
    required this.complimentary,
    required this.voidedItems,
  });

  factory SessionWaiter.fromJson(Map<String, dynamic> j) => SessionWaiter(
        name: asStrOr(j['name']),
        amount: asNumOr(j['amount']),
        bills: asIntOr(j['bills']),
        averageBill: asNumOr(j['averageBill']),
        guests: asIntOr(j['guests']),
        complimentary: asNumOr(j['complimentary']),
        voidedItems: asNumOr(j['voidedItems']),
      );

  final String name;
  final double amount;
  final int bills;
  final double averageBill;
  final int guests;
  final double complimentary;
  final double voidedItems;
}

/// A table order still open (not paid, not cancelled) when the session closed.
class SessionOpenBill {
  SessionOpenBill(this.orderNumber, this.table, this.waiter, this.billed,
      this.billedAmount);

  factory SessionOpenBill.fromJson(Map<String, dynamic> j) => SessionOpenBill(
        asStrOr(j['orderNumber']),
        asStr(j['table']),
        asStr(j['waiter']),
        asStr(j['state']) == 'BILLED',
        asNum(j['billedAmount']),
      );

  final String orderNumber;
  final String? table;
  final String? waiter;

  /// True when the bill had been printed by then.
  final bool billed;
  final double? billedAmount;
}

/// Everything that happened in one session: the Z-read plus items, waiters and
/// the bills left open. Provisional (not reconciled) sessions can still change.
class SessionReport {
  SessionReport({
    required this.sessionUid,
    required this.sessionNumber,
    required this.status,
    required this.branchName,
    required this.tillName,
    required this.cashierName,
    required this.openedAt,
    required this.closedAt,
    required this.reconciledAt,
    required this.provisional,
    required this.zRead,
    required this.items,
    required this.waiters,
    required this.openBills,
    this.takingsHidden = false,
  });

  factory SessionReport.fromJson(Map<String, dynamic> j) {
    final ob = j['openBills'] is Map ? asMap(j['openBills']) : const <String, dynamic>{};
    final z = asMap(j['zRead']);
    return SessionReport(
      sessionUid: asStrOr(j['sessionUid']),
      sessionNumber: asStrOr(j['sessionNumber']),
      status: PosSessionStatus.fromWire(asStr(j['status'])),
      branchName: asStrOr(j['branchName']),
      tillName: asStrOr(j['tillName']),
      cashierName: asStrOr(j['cashierName']),
      openedAt: asDate(j['openedAt']),
      closedAt: asDate(j['closedAt']),
      reconciledAt: asDate(j['reconciledAt']),
      provisional: asBool(j['provisional'], true),
      zRead: ZRead.fromJson(z),
      items: asList(j['items'], SessionItem.fromJson),
      waiters: asList(j['waiters'], SessionWaiter.fromJson),
      openBills: asList(ob['bills'], SessionOpenBill.fromJson),
      takingsHidden:
          z.containsKey('totalSalesAmount') && z['totalSalesAmount'] == null,
    );
  }

  final String sessionUid;
  final String sessionNumber;
  final PosSessionStatus status;
  final String branchName;
  final String tillName;
  final String cashierName;
  final DateTime? openedAt;
  final DateTime? closedAt;
  final DateTime? reconciledAt;
  final bool provisional;
  final ZRead zRead;
  final List<SessionItem> items;
  final List<SessionWaiter> waiters;
  final List<SessionOpenBill> openBills;

  /// The server withheld the takings: the shift is not settled and the signed-in
  /// user counts blind. The figures are unknown here, not zero.
  final bool takingsHidden;

  double get itemsTotal => items.fold(0.0, (s, i) => s + i.amount);
}
