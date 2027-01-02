import '../core/json.dart';
import '../l10n/l10n.dart';
import 'enums.dart';

/// A POS till/register (`PosTillDto`).
class PosTill {
  PosTill({
    required this.id,
    required this.uid,
    required this.companyId,
    required this.branchId,
    required this.code,
    required this.name,
    required this.cashBankAccountId,
    required this.status,
    this.hasOpenSession = false,
    this.openSessionUid,
    this.openSessionCashierId,
    this.openSessionCashierName,
    this.openSessionOpenedAt,
    this.offlineAllowed = false,
    this.restaurantOfflineMain,
    this.mobileUserId,
  });

  final String id;
  final String uid;
  final String companyId;
  final String branchId;
  final String code;
  final String name;
  final String? cashBankAccountId;
  final String status; // MasterStatus

  /// `true` when a POS session in status OPEN already exists for this till, so
  /// the picker can show it as occupied BEFORE the cashier tries to open one
  /// (the backend still enforces this with a 409 as a backstop).
  final bool hasOpenSession;

  /// The occupying session, when there is one. Without these an occupied till is
  /// a dead end — the cashier whose app was force-closed cannot tell their own
  /// abandoned shift from a colleague's live one, so they can neither resume nor
  /// cash it up.
  final String? openSessionUid;
  final String? openSessionCashierId;
  final DateTime? openSessionOpenedAt;

  /// The occupant's name. The id alone only ever answered "is this shift mine?";
  /// this answers "then whose is it?". The server substitutes a neutral phrase
  /// (never an id) for a cashier it can no longer name, so it prints as-is —
  /// null only when the till is free, or against a server that predates it.
  final String? openSessionCashierName;

  /// ERP ADR-0068 D-1 (V114): an admin allowed this till to keep selling while
  /// the server is unreachable. False against a server that predates it, so an
  /// older ERP never sees a till go offline.
  final bool offlineAllowed;

  /// ERP ADR-0085 D-1: this till runs the branch's restaurant while the server
  /// is unreachable; every other device waits. Null against a server that does
  /// not know it: the restaurant then stops without internet, as before.
  final bool? restaurantOfflineMain;

  /// ERP ADR-0074: set when this is a phone till (Mobile POS in the OrbixHQ
  /// app). Only that user may open or sell on it, so the till picker leaves it
  /// out. Null for every counter till, and against a server that predates it.
  final String? mobileUserId;

  bool get isMobile => mobileUserId != null && mobileUserId!.isNotEmpty;

  bool get isActive => status == 'ACTIVE';

  /// Who is holding this till, for a sentence like "$holder has a shift open".
  /// Falls back to the wording the till has always shown when unnamed.
  String get occupantHolder {
    final name = openSessionCashierName?.trim();
    return (name == null || name.isEmpty) ? L10n.ui.msgAnotherCashier : name;
  }

  /// True when this till is held by an open shift belonging to [cashierId].
  bool isHeldBy(String? cashierId) =>
      hasOpenSession &&
      cashierId != null &&
      openSessionCashierId != null &&
      openSessionCashierId == cashierId;

  factory PosTill.fromJson(Map<String, dynamic> j) => PosTill(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        companyId: asStrOr(j['companyId']),
        branchId: asStrOr(j['branchId']),
        code: asStrOr(j['code']),
        name: asStrOr(j['name']),
        cashBankAccountId: asStr(j['cashBankAccountId']),
        status: asStrOr(j['status'], 'ACTIVE'),
        hasOpenSession: asBool(j['hasOpenSession']),
        openSessionUid: asStr(j['openSessionUid']),
        openSessionCashierId: asStr(j['openSessionCashierId']),
        openSessionCashierName: asStr(j['openSessionCashierName']),
        openSessionOpenedAt: asDate(j['openSessionOpenedAt']),
        offlineAllowed: asBool(j['offlineAllowed']),
        restaurantOfflineMain: j['restaurantOfflineMain'] == null
            ? null
            : asBool(j['restaurantOfflineMain']),
        mobileUserId: asStr(j['mobileUserId']),
      );

  /// Round-trips through [PosTill.fromJson] — the till kept in the offline
  /// cache so a shift can be opened on it while the server is unreachable.
  Map<String, dynamic> toJson() => {
        'id': id,
        'uid': uid,
        'companyId': companyId,
        'branchId': branchId,
        'code': code,
        'name': name,
        'cashBankAccountId': cashBankAccountId,
        'status': status,
        'hasOpenSession': hasOpenSession,
        'openSessionUid': openSessionUid,
        'openSessionCashierId': openSessionCashierId,
        'openSessionCashierName': openSessionCashierName,
        'openSessionOpenedAt': openSessionOpenedAt?.toUtc().toIso8601String(),
        'offlineAllowed': offlineAllowed,
        'restaurantOfflineMain': ?restaurantOfflineMain,
        'mobileUserId': mobileUserId,
      };

  /// The same till with its occupancy replaced (after this device opened or
  /// closed a shift on it), so the cached copy does not go stale.
  PosTill withOccupancy({String? sessionUid, String? cashierId, DateTime? openedAt}) => PosTill(
        id: id,
        uid: uid,
        companyId: companyId,
        branchId: branchId,
        code: code,
        name: name,
        cashBankAccountId: cashBankAccountId,
        status: status,
        hasOpenSession: sessionUid != null,
        openSessionUid: sessionUid,
        openSessionCashierId: sessionUid == null ? null : cashierId,
        openSessionCashierName: null,
        openSessionOpenedAt: sessionUid == null ? null : openedAt,
        offlineAllowed: offlineAllowed,
        restaurantOfflineMain: restaurantOfflineMain,
        mobileUserId: mobileUserId,
      );
}

/// A POS cash session/shift (`PosSessionDto`).
class PosSession {
  PosSession({
    required this.id,
    required this.uid,
    required this.posTillId,
    required this.cashierId,
    required this.sessionNumber,
    required this.status,
    required this.openedAt,
    required this.closedAt,
    required this.reconciledAt,
    required this.openingFloatAmount,
    required this.countedCashAmount,
    required this.expectedCashAmount,
    required this.varianceAmount,
    required this.notes,
    this.figuresKnown = true,
    this.safeAccountName,
    this.countByDenomination = false,
    this.supportsCounts = false,
    this.needsVarianceReason = false,
    this.varianceReason,
    this.counts = const [],
    this.checksCounts = false,
    this.countWarnings = const [],
  });

  final String id;
  final String uid;
  final String posTillId;
  final String cashierId;
  final String sessionNumber;
  final PosSessionStatus status;
  final DateTime? openedAt;
  final DateTime? closedAt;
  final DateTime? reconciledAt;
  final double openingFloatAmount;
  final double? countedCashAmount;
  final double? expectedCashAmount;
  final double? varianceAmount;
  final String? notes;

  /// The safe this till drops cash into (ERP ADR-0084 A-1). Null = no safe, or
  /// an older server: the till then offers no safe drop and no float top-up.
  final String? safeAccountName;

  bool get hasSafe => safeAccountName != null && safeAccountName!.trim().isNotEmpty;

  /// The company counts the drawer by note and coin at close. The setting lives
  /// in the sales settings, which only a manager may read, so the till takes it
  /// from the session.
  final bool countByDenomination;

  /// True when the server knows ADR-0084 (counts per payment type at close and
  /// a reason at reconcile). It always sends `safeAccountName`, null or not; an
  /// older server sends none of these keys and gets the request it knows.
  final bool supportsCounts;

  /// The cash difference is above the company's limit, so reconciling needs a
  /// reason. Sent only to someone who may reconcile.
  final bool needsVarianceReason;
  final String? varianceReason;

  /// What was counted at close, per payment type.
  final List<SessionCount> counts;

  /// The server can look at a count before the shift is closed (ERP ADR-0092).
  final bool checksCounts;

  /// What looks wrong in the count of a shift waiting to be reconciled. Sent
  /// only to someone who may reconcile.
  final List<CountWarning> countWarnings;

  /// False only for [PosSession.fromOpenTill] — a shift resumed without ever
  /// reading the session. The uid and the OPEN status are the till's own facts
  /// and safe to act on; the money and the session number are not known, so the
  /// UI must not present them as figures that came from the server. Anything
  /// parsed from the wire is true, so one successful read clears the condition.
  final bool figuresKnown;

  /// The resume fallback: a session assembled from the till row when the
  /// session read itself is refused or the line is down. Without it an occupied
  /// till is a dead end for the cashier who holds it — the shift is open
  /// server-side and only a counted cash-up ever ends one.
  ///
  /// Nothing is invented. The float sits at zero and the session number prints
  /// as the same em-dash the UI shows for anything unknown, both hidden behind
  /// [figuresKnown]; only what the till actually carries is filled in.
  factory PosSession.fromOpenTill(PosTill till,
          {required String sessionUid}) =>
      PosSession(
        id: '',
        uid: sessionUid,
        posTillId: till.id,
        cashierId: till.openSessionCashierId ?? '',
        sessionNumber: '—',
        status: PosSessionStatus.open,
        openedAt: till.openSessionOpenedAt,
        closedAt: null,
        reconciledAt: null,
        openingFloatAmount: 0,
        countedCashAmount: null,
        expectedCashAmount: null,
        varianceAmount: null,
        notes: null,
        figuresKnown: false,
      );

  factory PosSession.fromJson(Map<String, dynamic> j) => PosSession(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        posTillId: asStrOr(j['posTillId']),
        cashierId: asStrOr(j['cashierId']),
        sessionNumber: asStrOr(j['sessionNumber']),
        status: PosSessionStatus.fromWire(asStr(j['status'])),
        openedAt: asDate(j['openedAt']),
        closedAt: asDate(j['closedAt']),
        reconciledAt: asDate(j['reconciledAt']),
        openingFloatAmount: asNumOr(j['openingFloatAmount']),
        countedCashAmount: asNum(j['countedCashAmount']),
        expectedCashAmount: asNum(j['expectedCashAmount']),
        varianceAmount: asNum(j['varianceAmount']),
        notes: asStr(j['notes']),
        safeAccountName: asStr(j['safeAccountName']),
        countByDenomination: asBool(j['countByDenomination']),
        supportsCounts: j.containsKey('safeAccountName') ||
            j.containsKey('counts') ||
            j.containsKey('countByDenomination'),
        needsVarianceReason: asBool(j['needsVarianceReason']),
        varianceReason: asStr(j['varianceReason']),
        counts: SessionCount.listFrom(j['counts']),
        checksCounts: j.containsKey('countWarnings'),
        countWarnings: asList(j['countWarnings'], CountWarning.fromJson),
      );
}

/// Something that looks wrong in a cash count (ERP ADR-0092). It only warns.
class CountWarning {
  const CountWarning({required this.code, required this.message, this.types = const [], this.amount});

  factory CountWarning.fromJson(Map<String, dynamic> j) => CountWarning(
        code: asStrOr(j['code']),
        message: asStrOr(j['message']),
        types: [
          for (final v in (j['tenderTypes'] as List? ?? const []))
            if (TenderType.values.any((t) => t.wire == asStr(v)))
              TenderType.fromWire(asStr(v)),
        ],
        amount: asNum(j['amount']),
      );

  final String code;

  /// The server's English, for a code this till does not know.
  final String message;
  final List<TenderType> types;
  final double? amount;
}

/// How many of one note or coin were counted.
typedef CashDenomination = ({int value, int quantity});

/// The counted total of one payment type at close (ERP ADR-0084 A-5).
class SessionCount {
  const SessionCount({
    required this.tenderType,
    required this.amount,
    this.systemAmount,
    this.denominations = const [],
  });

  final TenderType tenderType;

  /// What the cashier counted.
  final double amount;

  /// What the system had. Null when the server withheld it (blind count).
  final double? systemAmount;
  final List<CashDenomination> denominations;

  /// The `counts` entry of a close request.
  Map<String, dynamic> toJson() => {
        'tenderType': tenderType.wire,
        'amount': amount,
        if (denominations.isNotEmpty)
          'denominations': [
            for (final d in denominations) {'value': d.value, 'quantity': d.quantity}
          ],
      };

  /// A payment type this till does not know is left out: read as cash (the
  /// usual fallback) it would misstate the drawer.
  static List<SessionCount> listFrom(dynamic v) => [
        for (final j in asList(v, (m) => m))
          if (TenderType.values.any((t) => t.wire == asStr(j['tenderType'])))
            SessionCount(
              tenderType: TenderType.fromWire(asStr(j['tenderType'])),
              amount: asNumOr(j['amount'] ?? j['countedAmount']),
              systemAmount: asNum(j['systemAmount'] ?? j['expectedAmount']),
            ),
      ];
}

/// The reply to a safe drop or a float top-up (ERP ADR-0084 A-2 / A-3).
class SafeTransfer {
  const SafeTransfer({required this.uid, required this.amount});

  final String uid;

  /// What the server recorded. A retry replays the first entry, so this is the
  /// amount to show, not what is typed in the form. Null if it named none.
  final double? amount;

  factory SafeTransfer.fromJson(Map<String, dynamic> j) =>
      SafeTransfer(uid: asStrOr(j['uid']), amount: asNum(j['amount']));
}

/// One tender-type subtotal within an X/Z-read breakdown (`TenderSubtotalDto`).
///
/// [amount] nets CASH over-tender change (BR-SALES-07), so the CASH entry equals
/// the drawer-affecting `cashTenderAmount`; non-CASH entries are unaffected.
class TenderSubtotal {
  TenderSubtotal({required this.tenderType, required this.amount});

  final TenderType tenderType;
  final double amount;

  factory TenderSubtotal.fromJson(Map<String, dynamic> j) => TenderSubtotal(
        tenderType: TenderType.fromWire(asStr(j['tenderType'])),
        amount: asNumOr(j['amount']),
      );
}

/// One payout-type subtotal within an X/Z-read (`PayoutSubtotalDto`, P3).
///
/// [amount] is always POSITIVE — a payout is cash leaving the drawer, and the
/// whole breakdown is subtracted from expected cash. The subtotals always sum
/// to `totalPayoutsNetAmount` on the same read.
///
/// The server zero-fills one row per payout type on every read, in enum order,
/// so a printed report keeps the same shape shift to shift and two reads of one
/// session are byte-identical.
class PayoutSubtotal {
  PayoutSubtotal(
      {required this.payoutType, required this.amount, required this.count});

  final PosPayoutType payoutType;
  final double amount;

  /// How many payouts of this type. Arrives as a JSON **string** (a `Long`),
  /// like `invoiceCount` — parsed with the same tolerant helper.
  final int count;

  factory PayoutSubtotal.fromJson(Map<String, dynamic> j) => PayoutSubtotal(
        payoutType: PosPayoutType.fromWire(asStr(j['payoutType'])),
        amount: asNumOr(j['amount']),
        count: asIntOr(j['count']),
      );
}

List<PayoutSubtotal> _withoutSafeDrops(List<PayoutSubtotal> all) => [
      for (final s in all)
        if (s.payoutType != PosPayoutType.safeDrop) s
    ];

/// Booking deposits taken in cash (ERP ADR-0085): what the expected cash holds
/// beyond the float, the top-ups, the sales, the cash tips and the payouts. Only
/// from a server that sends its tips: an older one takes no deposits either.
double _depositCash(Map<String, dynamic> j) {
  final expected = asNum(j['expectedCashAmount']);
  if (expected == null || j['tips'] is! List) return 0;
  final explained = asNumOr(j['openingFloatAmount']) +
      asNumOr(j['topUpTotal']) +
      asNumOr(j['cashTenderAmount']) +
      _cashOf(asList(j['tips'], TenderSubtotal.fromJson)) -
      asNumOr(j['totalPayoutsNetAmount']);
  final rest = ((expected - explained) * 100).round() / 100;
  return rest > 0 ? rest : 0;
}

double _cashOf(List<TenderSubtotal> all) => all
    .where((s) => s.tenderType == TenderType.cash)
    .fold(0, (sum, s) => sum + s.amount);

/// `safeDropTotal`, or the SAFE_DROP payout subtotal if only that was sent.
double _safeDropTotal(Map<String, dynamic> j) =>
    asNum(j['safeDropTotal']) ??
    asList(j['payoutSubtotals'], PayoutSubtotal.fromJson)
        .where((s) => s.payoutType == PosPayoutType.safeDrop)
        .fold<double>(0, (sum, s) => sum + s.amount);

/// The payouts total counts the safe drops too; take them off so the two lines
/// together equal the cash that left the drawer.
double _otherPayouts(double total, List<PayoutSubtotal> subtotals, double safeDrops) {
  if (safeDrops == 0) return total;
  if (subtotals.isEmpty) return total - safeDrops;
  return _withoutSafeDrops(subtotals).fold<double>(0, (sum, s) => sum + s.amount);
}

/// One recorded cash payout (`PosPayoutDto`, K8) — the row a drawer-expense
/// list is built from.
///
/// [journalEntryUid] is populated ONLY on the response that CREATES the payout;
/// there is no column to read it back from yet, so it is always null when
/// listing. That is a known seam, not a parsing bug.
class PosPayout {
  PosPayout({
    required this.uid,
    required this.payoutType,
    required this.amount,
    required this.reason,
    required this.recordedAt,
    this.journalEntryUid,
  });

  final String uid;
  final PosPayoutType payoutType;
  final double amount;
  final String? reason;
  final DateTime? recordedAt;
  final String? journalEntryUid;

  factory PosPayout.fromJson(Map<String, dynamic> j) => PosPayout(
        uid: asStrOr(j['uid']),
        payoutType: PosPayoutType.fromWire(asStr(j['payoutType'])),
        amount: asNumOr(j['amount']),
        reason: asStr(j['reason']),
        recordedAt: asDate(j['recordedAt']),
        journalEntryUid: asStr(j['journalEntryUid']),
      );
}

/// `GET /pos/sessions/uid/{uid}/x-read` — mid-shift snapshot.
///
/// [totalSalesAmount] is gross turnover across ALL tenders (a reporting figure);
/// [cashTenderAmount] is the net CASH retained in the drawer — this, not gross
/// sales, is what [expectedCashAmount] reconciles to. [tenderSubtotals] explains
/// the difference by breaking turnover down per tender type.
class XRead {
  XRead({
    required this.sessionUid,
    required this.openedAt,
    required this.openingFloatAmount,
    required this.totalSalesAmount,
    required this.cashTenderAmount,
    required this.totalPayoutsNetAmount,
    required this.expectedCashAmount,
    required this.invoiceCount,
    required this.tenderSubtotals,
    this.payoutSubtotals = const [],
    this.safeDropTotal = 0,
    this.topUpTotal = 0,
    this.tips = const [],
    this.depositCashTaken = 0,
    this.counts = const [],
    this.takingsHidden = false,
  });

  final String sessionUid;
  final DateTime? openedAt;
  final double openingFloatAmount;
  final double totalSalesAmount;
  final double cashTenderAmount;

  /// The server withheld the takings (sales, cash taken, payment types): the
  /// reader counts blind, and those figures give the expected cash away. The
  /// amounts above are then 0 and must not be shown.
  final bool takingsHidden;
  final double totalPayoutsNetAmount;

  /// Null when the server withheld it (POS-04 blind cash-up): the reader may
  /// not settle the till, so they are not told what the drawer should hold.
  final double? expectedCashAmount;
  final int invoiceCount;
  final List<TenderSubtotal> tenderSubtotals;

  /// Payouts broken down by type (P3). Empty against a server that predates it,
  /// which prints as a single "Payouts" line — the old behaviour, not an error.
  final List<PayoutSubtotal> payoutSubtotals;

  /// Cash moved from the drawer to the safe, and from the safe to the drawer
  /// (ERP ADR-0084 A-4). Zero against an older server.
  final double safeDropTotal;
  final double topUpTotal;

  /// What was counted at close, per payment type. Empty before the close and
  /// against an older server.
  final List<SessionCount> counts;

  /// Payouts without the safe drops, which have their own line.
  double get otherPayoutsAmount => _otherPayouts(totalPayoutsNetAmount, payoutSubtotals, safeDropTotal);
  List<PayoutSubtotal> get otherPayoutSubtotals => _withoutSafeDrops(payoutSubtotals);

  /// Tips by payment type (ERP ADR-0085 A-5): in no sales figure, but the cash
  /// ones are in the expected cash. Empty against an older server.
  final List<TenderSubtotal> tips;
  double get tipsTotal => tips.fold(0, (sum, s) => sum + s.amount);
  double get cashTips => _cashOf(tips);

  /// Booking deposits taken in cash: in the expected cash, not a sale. 0 when
  /// there were none, or the expected cash was withheld.
  final double depositCashTaken;

  factory XRead.fromJson(Map<String, dynamic> j) => XRead(
        sessionUid: asStrOr(j['sessionUid']),
        openedAt: asDate(j['openedAt']),
        openingFloatAmount: asNumOr(j['openingFloatAmount']),
        takingsHidden:
            j.containsKey('totalSalesAmount') && j['totalSalesAmount'] == null,
        totalSalesAmount: asNumOr(j['totalSalesAmount']),
        cashTenderAmount: asNumOr(j['cashTenderAmount']),
        totalPayoutsNetAmount: asNumOr(j['totalPayoutsNetAmount']),
        expectedCashAmount: asNum(j['expectedCashAmount']),
        invoiceCount: asIntOr(j['invoiceCount']),
        tenderSubtotals: asList(j['tenderSubtotals'], TenderSubtotal.fromJson),
        payoutSubtotals: asList(j['payoutSubtotals'], PayoutSubtotal.fromJson),
        safeDropTotal: _safeDropTotal(j),
        topUpTotal: asNumOr(j['topUpTotal']),
        tips: asList(j['tips'], TenderSubtotal.fromJson),
        depositCashTaken: _depositCash(j),
        counts: SessionCount.listFrom(j['counts']),
      );
}

/// The end-of-shift Z-read, returned by BOTH
/// `POST /pos/sessions/uid/{uid}/reconcile` (once, the reconciling call) and
/// `GET /pos/sessions/uid/{uid}/z-read` (repeatable, read-only — P3).
///
/// The server builds both through one private builder over persisted columns,
/// so a reprint can never drift from the document the cashier signed off.
class ZRead {
  ZRead({
    required this.sessionUid,
    required this.openedAt,
    required this.closedAt,
    required this.reconciledAt,
    required this.openingFloatAmount,
    required this.totalSalesAmount,
    required this.cashTenderAmount,
    required this.totalPayoutsNetAmount,
    required this.expectedCashAmount,
    required this.countedCashAmount,
    required this.varianceAmount,
    required this.invoiceCount,
    required this.tenderSubtotals,
    this.payoutSubtotals = const [],
    this.safeDropTotal = 0,
    this.topUpTotal = 0,
    this.tips = const [],
    this.depositCashTaken = 0,
    this.counts = const [],
    this.breakdown,
  });

  /// The shift's sales sections (summary, categories, departments, team).
  /// Null against a server older than them — the Z-read then prints as before.
  final ZReadBreakdown? breakdown;

  final String sessionUid;
  final DateTime? openedAt;
  final DateTime? closedAt;
  final DateTime? reconciledAt;
  final double openingFloatAmount;
  final double totalSalesAmount;
  final double cashTenderAmount;
  final double totalPayoutsNetAmount;
  final double expectedCashAmount;
  final double countedCashAmount;
  final double varianceAmount;
  final int invoiceCount;
  final List<TenderSubtotal> tenderSubtotals;

  /// Payouts broken down by type (P3). Empty against an older server.
  final List<PayoutSubtotal> payoutSubtotals;

  /// Cash moved from the drawer to the safe, and from the safe to the drawer
  /// (ERP ADR-0084 A-4). Zero against an older server.
  final double safeDropTotal;
  final double topUpTotal;

  /// What was counted at close, per payment type. Empty before the close and
  /// against an older server.
  final List<SessionCount> counts;

  /// Payouts without the safe drops, which have their own line.
  double get otherPayoutsAmount => _otherPayouts(totalPayoutsNetAmount, payoutSubtotals, safeDropTotal);
  List<PayoutSubtotal> get otherPayoutSubtotals => _withoutSafeDrops(payoutSubtotals);

  /// Tips by payment type (ERP ADR-0085 A-5): in no sales figure, but the cash
  /// ones are in the expected cash. Empty against an older server.
  final List<TenderSubtotal> tips;
  double get tipsTotal => tips.fold(0, (sum, s) => sum + s.amount);
  double get cashTips => _cashOf(tips);

  /// Booking deposits taken in cash: in the expected cash, not a sale. 0 when
  /// there were none, or the expected cash was withheld.
  final double depositCashTaken;

  factory ZRead.fromJson(Map<String, dynamic> j) => ZRead(
        sessionUid: asStrOr(j['sessionUid']),
        openedAt: asDate(j['openedAt']),
        closedAt: asDate(j['closedAt']),
        reconciledAt: asDate(j['reconciledAt']),
        openingFloatAmount: asNumOr(j['openingFloatAmount']),
        totalSalesAmount: asNumOr(j['totalSalesAmount']),
        cashTenderAmount: asNumOr(j['cashTenderAmount']),
        totalPayoutsNetAmount: asNumOr(j['totalPayoutsNetAmount']),
        expectedCashAmount: asNumOr(j['expectedCashAmount']),
        countedCashAmount: asNumOr(j['countedCashAmount']),
        varianceAmount: asNumOr(j['varianceAmount']),
        invoiceCount: asIntOr(j['invoiceCount']),
        tenderSubtotals: asList(j['tenderSubtotals'], TenderSubtotal.fromJson),
        payoutSubtotals: asList(j['payoutSubtotals'], PayoutSubtotal.fromJson),
        safeDropTotal: _safeDropTotal(j),
        topUpTotal: asNumOr(j['topUpTotal']),
        tips: asList(j['tips'], TenderSubtotal.fromJson),
        depositCashTaken: _depositCash(j),
        counts: SessionCount.listFrom(j['counts']),
        breakdown: j['breakdown'] is Map
            ? ZReadBreakdown.fromJson(asMap(j['breakdown']))
            : null,
      );
}

/// One named total in a Z-read's sales sections, e.g. a category.
class ZReadLine {
  ZReadLine(this.name, this.amount, this.count);

  factory ZReadLine.fromJson(Map<String, dynamic> j) =>
      ZReadLine(asStrOr(j['name']), asNumOr(j['amount']), asIntOr(j['count']));

  final String name;
  final double amount;

  /// The number of sales it covers.
  final int count;
}

/// `ZReadDto.breakdown` (ERP 2026-11-26+). Every list sums to [net], which
/// equals the Z-read's total sales.
class ZReadBreakdown {
  ZReadBreakdown({
    required this.gross,
    required this.discount,
    required this.net,
    required this.vat,
    required this.transactions,
    required this.categories,
    required this.departments,
    required this.team,
    this.voids,
    this.voidAmount = 0,
    this.returns,
    this.returnAmount = 0,
  });

  factory ZReadBreakdown.fromJson(Map<String, dynamic> j) => ZReadBreakdown(
        gross: asNumOr(j['grossSalesAmount']),
        discount: asNumOr(j['discountAmount']),
        net: asNumOr(j['netSalesAmount']),
        vat: asNumOr(j['vatAmount']),
        transactions: asIntOr(j['transactionCount']),
        categories: asList(j['categories'], ZReadLine.fromJson),
        departments: asList(j['departments'], ZReadLine.fromJson),
        team: asList(j['teamMembers'], ZReadLine.fromJson),
        voids: asInt(j['voidCount']),
        voidAmount: asNumOr(j['voidAmount']),
        returns: asInt(j['returnCount']),
        returnAmount: asNumOr(j['returnAmount']),
      );

  final double gross;
  final double discount;
  final double net;
  final double vat;
  final int transactions;
  final List<ZReadLine> categories;
  final List<ZReadLine> departments;
  final List<ZReadLine> team;

  /// G-29: the session's voided sales and refunded returns, counted and
  /// valued. Null when the server is older and does not send them.
  final int? voids;
  final double voidAmount;
  final int? returns;
  final double returnAmount;
}
