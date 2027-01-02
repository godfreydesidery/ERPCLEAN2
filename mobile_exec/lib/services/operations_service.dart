import '../core/json.dart';
import '../core/api/api_exception.dart';
import '../core/session.dart';

/// A line on a direct goods receipt.
///
/// The delivered unit is part of the line, not an assumption. A supplier who
/// delivers 10 cartons of a product stocked in pieces is recorded as 10 CTN at
/// the carton cost; the server converts to base units with the pack factor. The
/// server REQUIRES [unitUid] — a line without it is rejected outright.
class ReceiptLine {
  ReceiptLine({
    required this.productUid,
    required this.productName,
    required this.baseUnit,
    required this.unitUid,
    required this.unit,
    required this.factorToBase,
    required this.qty,
    required this.unitCost,
    this.serialTracked = false,
    this.decimals = false,
  });

  /// Whether [unit] takes a part quantity such as 2.5.
  bool decimals;

  /// This item is received by IMEI / serial number: one per base unit.
  final bool serialTracked;
  List<String> serialNumbers = const [];

  bool get serialsMissing =>
      serialTracked && serialNumbers.length != qtyInBase;

  final String productUid;
  final String productName;

  /// The product's base unit code — what stock is actually counted in.
  final String baseUnit;

  /// The uid of the unit this delivery came in.
  String unitUid;

  /// That unit's code, for display.
  String unit;

  /// How many base units one [unit] holds. 1 when receiving in the base unit.
  double factorToBase;

  double qty;

  /// Cost of ONE [unit] — per carton when receiving cartons, exactly as the
  /// server reads it.
  double unitCost;

  double get total => qty * unitCost;

  /// What the receipt actually adds to stock.
  double get qtyInBase =>
      double.parse((qty * factorToBase).toStringAsFixed(6));

  bool get isBaseUnit => factorToBase == 1;
}

/// The server's count warnings (ERP ADR-0092), in words.
List<String> countWarningsFrom(dynamic v) => [
      for (final m in asList(v, (j) => asStrOr(j['message'])))
        if (m.isNotEmpty) m,
    ];

/// A till session (`PosSessionDto`): OPEN, CLOSED (counted, awaiting
/// reconcile) or RECONCILED (final, has a Z read).
class SessionRow {
  const SessionRow({
    required this.uid,
    required this.tillName,
    required this.cashierName,
    required this.openedAt,
    required this.status,
    required this.openingFloat,
    this.cashierId,
    this.expectedCash,
    this.sessionNumber = '',
    this.branchName,
    this.branchId,
    this.closedAt,
    this.reconciledAt,
    this.countedCash,
    this.variance,
    this.notes,
    this.countWarnings = const [],
  });

  factory SessionRow.fromJson(Map<String, dynamic> j) => SessionRow(
        uid: asStrOr(j['uid']),
        tillName: asStrOr(j['tillName']),
        cashierName: asStrOr(j['cashierName']),
        cashierId: asStr(j['cashierId']),
        openedAt: asStrOr(j['openedAt']),
        status: asStrOr(j['status']),
        openingFloat: asNumOr(j['openingFloatAmount']),
        expectedCash: asNum(j['expectedCashAmount']),
        sessionNumber: asStrOr(j['sessionNumber']),
        branchName: asStr(j['branchName']),
        branchId: asStr(j['branchId']),
        closedAt: asStr(j['closedAt']),
        reconciledAt: asStr(j['reconciledAt']),
        countedCash: asNum(j['countedCashAmount']),
        variance: asNum(j['varianceAmount']),
        notes: asStr(j['notes']),
        countWarnings: countWarningsFrom(j['countWarnings']),
      );

  /// What looks wrong in the count (ERP ADR-0092), in words. Only on a single
  /// closed session, and only for someone who may reconcile it.
  final List<String> countWarnings;

  final String uid;
  final String tillName;
  final String cashierName;

  /// The cashier's numeric user id (`Session.userId`).
  final String? cashierId;
  final String openedAt;
  final String status;
  final double openingFloat;
  final double? expectedCash;
  final String sessionNumber;
  final String? branchName;

  /// Numeric branch id (a JSON string, like every id).
  final String? branchId;
  final String? closedAt;
  final String? reconciledAt;
  final double? countedCash;

  /// Counted minus expected: positive = over, negative = short.
  final double? variance;
  final String? notes;

  bool get isOpen => status.toUpperCase() == 'OPEN';
  bool get isClosed => status.toUpperCase() == 'CLOSED';
  bool get isReconciled => status.toUpperCase() == 'RECONCILED';
}

/// A tender subtotal on an X read. The server sends the amount only, never how
/// many payments there were.
class TenderSubtotal {
  const TenderSubtotal({
    required this.tenderType,
    required this.amount,
  });

  factory TenderSubtotal.fromJson(Map<String, dynamic> j) => TenderSubtotal(
        tenderType: asStrOr(j['tenderType'], asStrOr(j['type'])),
        amount: asNumOr(j['amount']),
      );

  final String tenderType;
  final double amount;

  /// "MOBILE_MONEY" reads badly on a report; the client says "mobile money".
  String get label => tenderType
      .toLowerCase()
      .replaceAll('_', ' ')
      .replaceFirstMapped(RegExp('^.'), (m) => m[0]!.toUpperCase());
}

/// The X read (`XReadDto`) — also the body of a Z read, taken just before close.
class TillRead {
  const TillRead({
    required this.sessionUid,
    required this.tillName,
    required this.cashierName,
    required this.openedAt,
    required this.openingFloat,
    required this.totalSales,
    required this.cashTender,
    required this.payoutsNet,
    required this.expectedCash,
    required this.invoiceCount,
    required this.tenders,
    this.expectedKnown = true,
  });

  factory TillRead.fromJson(Map<String, dynamic> j) => TillRead(
        sessionUid: asStrOr(j['sessionUid']),
        tillName: asStrOr(j['tillName']),
        cashierName: asStrOr(j['cashierName']),
        openedAt: asStrOr(j['openedAt']),
        openingFloat: asNumOr(j['openingFloatAmount']),
        totalSales: asNumOr(j['totalSalesAmount']),
        cashTender: asNumOr(j['cashTenderAmount']),
        payoutsNet: asNumOr(j['totalPayoutsNetAmount']),
        expectedCash: asNumOr(j['expectedCashAmount']),
        expectedKnown: j['expectedCashAmount'] != null,
        invoiceCount: asIntOr(j['invoiceCount']),
        tenders: asList(j['tenderSubtotals'], TenderSubtotal.fromJson),
      );

  final String sessionUid;
  final String tillName;
  final String cashierName;
  final String openedAt;
  final double openingFloat;
  final double totalSales;
  final double cashTender;
  final double payoutsNet;
  final double expectedCash;

  /// False when the server withheld expected cash. A user without the
  /// reconcile permission counts "blind", so the X read leaves it out.
  final bool expectedKnown;
  final int invoiceCount;
  final List<TenderSubtotal> tenders;
}

/// One named total in a Z read's sales sections, e.g. a category.
class ZLine {
  const ZLine(this.name, this.amount, this.count);

  factory ZLine.fromJson(Map<String, dynamic> j) => ZLine(
      asStrOr(j['name']), asNumOr(j['amount']), asIntOr(j['count']));

  final String name;
  final double amount;

  /// The number of sales it covers.
  final int count;
}

/// The sales sections of a Z read (`ZReadBreakdownDto`, ERP 2026-11-26+):
/// what the shift sold, how, and by whom. Each list sums to [net].
class ZBreakdown {
  const ZBreakdown({
    required this.gross,
    required this.discount,
    required this.net,
    required this.vat,
    required this.transactions,
    required this.categories,
    required this.departments,
    required this.team,
  });

  factory ZBreakdown.fromJson(Map<String, dynamic> j) => ZBreakdown(
        gross: asNumOr(j['grossSalesAmount']),
        discount: asNumOr(j['discountAmount']),
        net: asNumOr(j['netSalesAmount']),
        vat: asNumOr(j['vatAmount']),
        transactions: asIntOr(j['transactionCount']),
        categories: asList(j['categories'], ZLine.fromJson),
        departments: asList(j['departments'], ZLine.fromJson),
        team: asList(j['teamMembers'], ZLine.fromJson),
      );

  final double gross;
  final double discount;
  final double net;
  final double vat;
  final int transactions;
  final List<ZLine> categories;
  final List<ZLine> departments;
  final List<ZLine> team;
}

/// The Z read (`ZReadDto`): the final figures of a RECONCILED session.
class ZRead {
  const ZRead({
    required this.read,
    required this.countedCash,
    required this.variance,
    this.branchName,
    this.closedAt,
    this.reconciledAt,
    this.breakdown,
  });

  factory ZRead.fromJson(Map<String, dynamic> j) => ZRead(
        read: TillRead.fromJson(j),
        countedCash: asNumOr(j['countedCashAmount']),
        variance: asNum(j['varianceAmount']),
        branchName: asStr(j['branchName']),
        closedAt: asStr(j['closedAt']),
        reconciledAt: asStr(j['reconciledAt']),
        breakdown: j['breakdown'] is Map
            ? ZBreakdown.fromJson(asMap(j['breakdown']))
            : null,
      );

  /// The sales sections; null against a server older than them.
  final ZBreakdown? breakdown;

  /// Takings, tenders and expected cash: the same shape as an X read.
  final TillRead read;
  final double countedCash;

  /// Counted minus expected: positive = over, negative = short. Null when the
  /// server withheld it.
  final double? variance;
  final String? branchName;
  final String? closedAt;
  final String? reconciledAt;
}

class OperationsService {
  OperationsService(this.session);

  final Session session;

  // -- receiving -----------------------------------------------------------

  /// Receive stock with no purchase order. The backend raises the PO itself
  /// and receives against it in one call (`/goods-receipts/direct`).
  ///
  /// An idempotency key is passed because a retry after a timeout must not
  /// receive the same delivery twice.
  Future<String> receiveDirect({
    required String supplierUid,
    required List<ReceiptLine> lines,
    String? notes,
    required String idempotencyKey,
  }) async {
    final res = await session.api.post(
      '/goods-receipts/direct',
      idempotencyKey: idempotencyKey,
      body: {
        'companyUid': session.companyUid,
        'supplierUid': supplierUid,
        if (notes != null && notes.isNotEmpty) 'notes': notes,
        'lines': [
          for (final l in lines)
            {
              'productUid': l.productUid,
              'unitUid': l.unitUid,
              'receivedQty': l.qty,
              'unitCostAmount': l.unitCost,
              if (l.unitCost == 0) 'note': 'Received at zero cost',
              if (l.serialNumbers.isNotEmpty) 'serialNumbers': l.serialNumbers,
            },
        ],
      },
    );
    return asStrOr(asMap(res)['uid']);
  }

  // -- till sessions -------------------------------------------------------

  /// The signed-in user's own open shift, on whatever till and branch of the
  /// company: the server allows one at a time. Needs POS.SESSION.VIEW. Null
  /// when there is none, or when the app cannot tell which is theirs.
  Future<SessionRow?> myOpenSession() async {
    final companyId = session.companyId;
    final me = session.userId;
    if (companyId == null || me == null) return null;
    final res = await session.api.get('/pos/sessions', query: {
      'companyId': companyId,
      'status': 'OPEN',
      'size': 200,
    });
    return asList(res, SessionRow.fromJson)
        .where((s) => s.isOpen && s.cashierId == me)
        .firstOrNull;
  }

  /// Open tills at the active branch.
  ///
  /// `/pos/sessions` answers for the whole company and takes no branch filter,
  /// so the rows are narrowed here — otherwise a manager on one branch saw (and
  /// could close) another branch's tills under their own branch's name.
  Future<List<SessionRow>> openSessions() async {
    final companyId = session.companyId;
    if (companyId == null) return const [];
    final res = await session.api.get('/pos/sessions', query: {
      'companyId': companyId,
      'status': 'OPEN',
      'size': 200,
    });
    final rows = asList(res, SessionRow.fromJson)
        .where((s) => s.isOpen)
        .toList(growable: false);
    return _inScope(rows);
  }

  /// Sessions in [status] (CLOSED or RECONCILED) at the active branch, newest
  /// first. The server pages over the whole company, so a larger page is read
  /// and the first [size] at this branch are kept.
  Future<List<SessionRow>> sessionsIn(String status, {int size = 30}) async {
    final companyId = session.companyId;
    if (companyId == null) return const [];
    final res = await session.api.get('/pos/sessions', query: {
      'companyId': companyId,
      'status': status,
      'size': size * 5,
      'sort': status == 'RECONCILED' ? 'reconciledAt,desc' : 'closedAt,desc',
    });
    final rows = await _inScope(asList(res, SessionRow.fromJson));
    return rows.take(size).toList(growable: false);
  }

  /// The tills the user picked: the active branch's, or in the all-branches
  /// view those of the user's branches in this company — never a branch
  /// they are not assigned to, which the company-wide list would include.
  Future<List<SessionRow>> _inScope(List<SessionRow> rows) async {
    if (session.allBranches) {
      return sessionsAtBranches(
        rows,
        branchNames: [for (final b in session.branchesInCompany) b.name],
      );
    }
    return sessionsAtBranch(
      rows,
      branchId: await session.activeBranchId(),
      branchName: session.activeBranch?.name,
    );
  }

  /// Reconcile a CLOSED session: posts the over/short to the ledger and
  /// returns the Z read. Needs POS.SESSION.RECONCILE.
  Future<ZRead> reconcile(String sessionUid, {String? notes}) async {
    final res = await session.api.post(
      '/pos/sessions/uid/$sessionUid/reconcile',
      body: {
        if (notes != null && notes.isNotEmpty) 'notes': notes,
      },
    );
    return ZRead.fromJson(asMap(res));
  }

  /// The Z read of a RECONCILED session, as often as it is asked.
  Future<ZRead> zRead(String sessionUid) async {
    final res = await session.api.get('/pos/sessions/uid/$sessionUid/z-read');
    return ZRead.fromJson(asMap(res));
  }

  /// X read — looks at the till, changes nothing.
  Future<TillRead> xRead(String sessionUid) async {
    final res = await session.api.get('/pos/sessions/uid/$sessionUid/x-read');
    return TillRead.fromJson(asMap(res));
  }

  /// Z read / close — finalises the session against a counted cash amount.
  /// There is no separate Z endpoint: the close IS the Z.
  Future<SessionRow> closeSession({
    required String sessionUid,
    required double countedCash,
    String? notes,
    Map<String, double> otherCounts = const {},
  }) async {
    final res = await session.api.post(
      '/pos/sessions/uid/$sessionUid/close',
      body: {
        'countedCashAmount': countedCash,
        if (notes != null && notes.isNotEmpty) 'notes': notes,
        if (otherCounts.isNotEmpty) 'counts': _counts(countedCash, otherCounts),
      },
    );
    return SessionRow.fromJson(asMap(res));
  }

  List<Map<String, dynamic>> _counts(double cash, Map<String, double> other) => [
        {'tenderType': 'CASH', 'amount': cash},
        for (final e in other.entries) {'tenderType': e.key, 'amount': e.value},
      ];

  /// What looks wrong in a count, before the till is closed with it (ERP
  /// ADR-0092). Nothing when it cannot be asked: the close reports for itself.
  Future<List<String>> checkCount(
    String sessionUid,
    double countedCash,
    Map<String, double> otherCounts,
  ) async {
    try {
      return countWarningsFrom(await session.api.post(
        '/pos/sessions/uid/$sessionUid/count-check',
        body: {
          'countedCashAmount': countedCash,
          'counts': _counts(countedCash, otherCounts),
        },
      ));
    } on ApiException {
      return const [];
    }
  }

  /// One session, with the warnings a list does not carry. Null when unreadable.
  Future<SessionRow?> sessionByUid(String sessionUid) async {
    try {
      return SessionRow.fromJson(
          asMap(await session.api.get('/pos/sessions/uid/$sessionUid')));
    } on ApiException {
      return null;
    }
  }

  /// The cash the last shift counted on a till and nobody banked since.
  Future<double?> lastTillCount(String tillUid) async {
    try {
      final res = await session.api
          .get('/pos/sessions/last-count', query: {'tillUid': tillUid});
      return res is Map ? asNum(res['countedCashAmount']) : null;
    } on ApiException {
      return null;
    }
  }
}

/// The rows that belong to one branch. Matched on the numeric id when both
/// sides have it, else on the branch name. With nothing to match on (no
/// active branch) the rows are returned as they came.
List<SessionRow> sessionsAtBranch(
  List<SessionRow> rows, {
  String? branchId,
  String? branchName,
}) {
  if ((branchId == null || branchId.isEmpty) &&
      (branchName == null || branchName.isEmpty)) {
    return rows;
  }
  String norm(String? v) => (v ?? '').trim().toLowerCase();
  return rows.where((r) {
    if (branchId != null &&
        branchId.isNotEmpty &&
        r.branchId != null &&
        r.branchId!.isNotEmpty) {
      return r.branchId == branchId;
    }
    return branchName != null && norm(r.branchName) == norm(branchName);
  }).toList(growable: false);
}

/// The rows at any of [branchNames] (matched case-insensitively).
List<SessionRow> sessionsAtBranches(
  List<SessionRow> rows, {
  required List<String> branchNames,
}) {
  final wanted = {for (final n in branchNames) n.trim().toLowerCase()};
  return rows
      .where((r) => wanted.contains((r.branchName ?? '').trim().toLowerCase()))
      .toList(growable: false);
}
