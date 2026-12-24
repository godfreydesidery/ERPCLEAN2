// The owner's money views (G-42): cash and bank position, sales by hour and
// by cashier, the payment mix, and stock about to expire. All read-only, all
// from endpoints the web app already uses — no new server code.
//
//   cash and bank   /cash/statements/balances + /cash/accounts   CASH.VIEW
//   by hour         /reports/restaurant/daypart                  SALES.INVOICE.VIEW
//                   (every till receipt, counter sales included — not only
//                   restaurant orders)
//   by cashier      /reports/sales-summary?groupBy=CASHIER       SALES.INVOICE.VIEW
//   payment mix     /reports/payment-summary                     POS.CASHUP.VIEW
//   expiry          /stock-batches/expiring                      INVENTORY.EXPIRY.VIEW
//
// Scope follows the rest of the app: the active branch, or (all-branches
// view) no branchUid so the server reports every branch the caller may read.
// Where an endpoint is company-wide by design (cash accounts, expiring
// batches), the app narrows the rows to the active branch itself.

import '../core/json.dart';
import '../core/session.dart';

/// Permission codes the money views check before calling.
const kCashView = 'CASH.VIEW';
const kSalesView = 'SALES.INVOICE.VIEW';
const kCashUpView = 'POS.CASHUP.VIEW';
const kExpiryView = 'INVENTORY.EXPIRY.VIEW';

String _d(DateTime d) => '${d.year.toString().padLeft(4, '0')}-'
    '${d.month.toString().padLeft(2, '0')}-'
    '${d.day.toString().padLeft(2, '0')}';

// ------------------------------------------------------------------ cash

/// One cash or bank account and its book balance.
class CashAccountLine {
  const CashAccountLine({
    required this.uid,
    required this.code,
    required this.name,
    required this.isBank,
    required this.currency,
    required this.balance,
    this.branchId,
    this.branchName,
    this.bankName,
  });

  final String uid;
  final String code;
  final String name;
  final bool isBank;
  final String currency;
  final double balance;

  /// Null for an account the whole company shares (no branch).
  final String? branchId;

  /// The branch's name when known; null for a company account.
  final String? branchName;
  final String? bankName;
}

/// Cash and bank balances in the active scope.
class CashPosition {
  const CashPosition({required this.accounts, this.scopeNarrowed = true});

  final List<CashAccountLine> accounts;

  /// False when the active branch's id could not be read, so every account
  /// of the company is listed rather than only this branch's.
  final bool scopeNarrowed;

  List<CashAccountLine> get cash =>
      accounts.where((a) => !a.isBank).toList(growable: false);
  List<CashAccountLine> get bank =>
      accounts.where((a) => a.isBank).toList(growable: false);

  /// Totals per currency — two currencies are never added together.
  Map<String, double> totalsOf(Iterable<CashAccountLine> lines) {
    final out = <String, double>{};
    for (final a in lines) {
      out[a.currency] = (out[a.currency] ?? 0) + a.balance;
    }
    return out;
  }

  Map<String, double> get totals => totalsOf(accounts);
}

/// Keeps the accounts that belong in the view: one branch's own accounts
/// and the company's shared ones, or every account in the all-branches view.
/// Pure, for tests.
List<CashAccountLine> scopeCashAccounts(
  List<CashAccountLine> all, {
  required bool allBranches,
  required String? activeBranchId,
}) {
  if (allBranches || activeBranchId == null) return all;
  return all
      .where((a) => a.branchId == null || a.branchId == activeBranchId)
      .toList(growable: false);
}

// ------------------------------------------------------------------ hours

/// One hour of the day (or day of the week) and what the tills took in it.
class SalesSlot {
  const SalesSlot({
    required this.label,
    required this.receipts,
    required this.sales,
    required this.averagePerDay,
  });

  factory SalesSlot.fromJson(Map<String, dynamic> j) => SalesSlot(
        label: asStrOr(j['label']),
        receipts: asIntOr(j['receipts']),
        sales: asNumOr(j['sales']),
        averagePerDay: asNumOr(j['averagePerDay']),
      );

  final String label;
  final int receipts;
  final double sales;
  final double averagePerDay;
}

class SalesByHour {
  const SalesByHour({
    required this.currency,
    required this.hours,
    required this.weekdays,
    required this.total,
    required this.receipts,
  });

  factory SalesByHour.fromJson(Map<String, dynamic> j) {
    final totals = asMap(j['totals']);
    return SalesByHour(
      currency: asStrOr(j['currency'], 'TZS'),
      hours: asList(j['hours'], SalesSlot.fromJson),
      weekdays: asList(j['weekdays'], SalesSlot.fromJson),
      total: asNumOr(totals['sales']),
      receipts: asIntOr(totals['receipts']),
    );
  }

  final String currency;

  /// All 24 hours; the screen shows only those with sales.
  final List<SalesSlot> hours;
  final List<SalesSlot> weekdays;
  final double total;
  final int receipts;

  List<SalesSlot> get activeHours => hours
      .where((h) => h.receipts > 0 || h.sales != 0)
      .toList(growable: false);

  /// The busiest hour, or null with no sales.
  SalesSlot? get peak {
    SalesSlot? best;
    for (final h in hours) {
      if (h.sales > 0 && (best == null || h.sales > best.sales)) best = h;
    }
    return best;
  }
}

// ------------------------------------------------------------------ cashiers

class CashierSales {
  const CashierSales({
    required this.name,
    required this.invoices,
    required this.gross,
    this.margin,
  });

  factory CashierSales.fromJson(Map<String, dynamic> j) => CashierSales(
        name: asStrOr(j['groupLabel'], 'Unknown'),
        invoices: asIntOr(j['invoiceCount']),
        gross: asNumOr(j['grossAmount']),
        margin: asNum(j['margin']),
      );

  final String name;
  final int invoices;
  final double gross;

  /// Null when withheld (no cost access) or unknown.
  final double? margin;

  double get averageSale => invoices == 0 ? 0 : gross / invoices;
}

class CashierReport {
  const CashierReport({
    required this.currency,
    required this.rows,
    required this.total,
    required this.invoices,
  });

  factory CashierReport.fromJson(Map<String, dynamic> j) {
    final rows = asList(j['rows'], CashierSales.fromJson)
      ..sort((a, b) => b.gross.compareTo(a.gross));
    final totals = asMap(j['totals']);
    return CashierReport(
      currency: asStrOr(j['currency'], 'TZS'),
      rows: rows,
      total: asNumOr(totals['grossAmount']),
      invoices: asIntOr(totals['invoiceCount']),
    );
  }

  final String currency;
  final List<CashierSales> rows;
  final double total;
  final int invoices;

  double shareOf(CashierSales r) => total == 0 ? 0 : r.gross / total;
}

// ------------------------------------------------------------------ payments

/// One way of paying and how much came in by it.
class TenderShare {
  const TenderShare(this.label, this.amount);

  final String label;
  final double amount;
}

/// Money taken per tender for one currency.
class PaymentTotals {
  const PaymentTotals({
    required this.currency,
    required this.cash,
    required this.mobileMoney,
    required this.card,
    required this.cheque,
    required this.total,
    required this.payments,
  });

  factory PaymentTotals.fromJson(Map<String, dynamic> j) => PaymentTotals(
        currency: asStrOr(j['currency'], 'TZS'),
        cash: asNumOr(j['cash']),
        mobileMoney: asNumOr(j['mobileMoney']),
        card: asNumOr(j['card']),
        cheque: asNumOr(j['cheque']),
        total: asNumOr(j['total']),
        payments: asIntOr(j['payments']),
      );

  final String currency;
  final double cash;
  final double mobileMoney;
  final double card;
  final double cheque;
  final double total;
  final int payments;

  /// Biggest first; tenders with nothing taken are left out.
  List<TenderShare> get tenders => [
        TenderShare('Cash', cash),
        TenderShare('Mobile money', mobileMoney),
        TenderShare('Card', card),
        TenderShare('Cheque', cheque),
      ].where((t) => t.amount != 0).toList()
        ..sort((a, b) => b.amount.compareTo(a.amount));

  double shareOf(TenderShare t) => total == 0 ? 0 : t.amount / total;
}

/// One cashier's takings, by tender (base currency).
class CashierTakings {
  CashierTakings(this.name);

  final String name;
  double cash = 0;
  double mobileMoney = 0;
  double card = 0;
  double cheque = 0;
  double total = 0;
  int payments = 0;
}

class PaymentMix {
  const PaymentMix({
    required this.baseCurrency,
    required this.totals,
    required this.cashiers,
  });

  factory PaymentMix.fromJson(Map<String, dynamic> j) {
    final base = asStrOr(j['baseCurrency'], 'TZS');
    final totals = asList(j['totals'], PaymentTotals.fromJson);
    final byCashier = <String, CashierTakings>{};
    for (final r in (j['rows'] as List? ?? const []).whereType<Map>()) {
      final row = r.cast<String, dynamic>();
      // Other currencies stay in their own totals, never in a cashier's sum.
      if (asStrOr(row['currency'], base) != base) continue;
      final key = asStrOr(row['cashierUid'], asStrOr(row['cashierName']));
      final c = byCashier.putIfAbsent(
          key, () => CashierTakings(asStrOr(row['cashierName'], 'Unknown')));
      c.cash += asNumOr(row['cash']);
      c.mobileMoney += asNumOr(row['mobileMoney']);
      c.card += asNumOr(row['card']);
      c.cheque += asNumOr(row['cheque']);
      c.total += asNumOr(row['total']);
      c.payments += asIntOr(row['payments']);
    }
    final cashiers = byCashier.values.toList()
      ..sort((a, b) => b.total.compareTo(a.total));
    return PaymentMix(baseCurrency: base, totals: totals, cashiers: cashiers);
  }

  final String baseCurrency;

  /// The base currency first, then any other currency taken.
  final List<PaymentTotals> totals;
  final List<CashierTakings> cashiers;

  PaymentTotals? get base => totals.isEmpty ? null : totals.first;
}

// ------------------------------------------------------------------ expiry

class ExpiringBatch {
  const ExpiringBatch({
    required this.productId,
    required this.lot,
    required this.expiry,
    required this.quantity,
    required this.expired,
    this.branchId,
    this.productName,
    this.productCode,
    this.branchName,
  });

  final String productId;
  final String lot;
  final DateTime? expiry;
  final double quantity;
  final bool expired;
  final String? branchId;
  final String? productName;
  final String? productCode;
  final String? branchName;

  /// Whole days until expiry (negative once past), from [today].
  int? daysLeft(DateTime today) {
    final e = expiry;
    if (e == null) return null;
    final t = DateTime(today.year, today.month, today.day);
    return DateTime(e.year, e.month, e.day).difference(t).inDays;
  }
}

class ExpiryReport {
  const ExpiryReport({
    required this.batches,
    required this.horizon,
    this.truncated = false,
  });

  /// Soonest first.
  final List<ExpiringBatch> batches;
  final DateTime horizon;

  /// More batches exist than were read.
  final bool truncated;

  int get expiredCount => batches.where((b) => b.expired).length;
}

/// The batches that belong in the view: the active branch's, or (all
/// branches) those at the user's branches. [branchIds] null = unknown, keep
/// everything. Pure, for tests.
List<ExpiringBatch> scopeBatches(
  List<ExpiringBatch> all, {
  required bool allBranches,
  required String? activeBranchId,
  required Set<String>? branchIds,
}) {
  if (!allBranches) {
    if (activeBranchId == null) return all;
    return all.where((b) => b.branchId == activeBranchId).toList();
  }
  if (branchIds == null || branchIds.isEmpty) return all;
  return all
      .where((b) => b.branchId == null || branchIds.contains(b.branchId))
      .toList();
}

// ------------------------------------------------------------------ service

class MoneyService {
  MoneyService(this.session);

  final Session session;

  /// Cash and bank balances. Two company-wide reads (balances, and the
  /// accounts for their type and branch), narrowed to the view's scope.
  Future<CashPosition> cashPosition() async {
    final companyId = session.companyId;
    if (companyId == null) return const CashPosition(accounts: []);
    final results = await Future.wait([
      session.api.get('/cash/statements/balances',
          query: {'companyId': companyId}),
      session.api.get('/cash/accounts', query: {'companyId': companyId}),
    ]);
    final accounts = <String, Map<String, dynamic>>{
      for (final a in (results[1] as List? ?? const []).whereType<Map>())
        asStrOr(a['uid']): a.cast<String, dynamic>(),
    };
    final names = await session.branchNamesById();
    final lines = <CashAccountLine>[];
    for (final b in (results[0] as List? ?? const []).whereType<Map>()) {
      final bal = b.cast<String, dynamic>();
      final uid = asStrOr(bal['cashBankAccountUid']);
      final acc = accounts[uid] ?? const <String, dynamic>{};
      if (acc.isNotEmpty && !asBool(acc['active'], true)) continue;
      final branchId = asStr(acc['branchId']);
      lines.add(CashAccountLine(
        uid: uid,
        code: asStrOr(bal['accountCode']),
        name: asStrOr(bal['accountName'], 'Account'),
        isBank: asStrOr(acc['accountType']).toUpperCase() == 'BANK',
        currency: asStrOr(bal['currency'], asStrOr(acc['currency'], 'TZS')),
        balance: asNumOr(bal['bookBalance']),
        branchId: branchId,
        branchName: branchId == null ? null : names[branchId],
        bankName: asStr(acc['bankName']),
      ));
    }
    final activeId =
        session.allBranches ? null : await session.activeBranchId();
    lines.sort((a, b) => b.balance.compareTo(a.balance));
    return CashPosition(
      accounts: scopeCashAccounts(lines,
          allBranches: session.allBranches, activeBranchId: activeId),
      scopeNarrowed: session.allBranches || activeId != null,
    );
  }

  /// Till sales by hour of the day and day of the week.
  Future<SalesByHour> salesByHour({
    required DateTime from,
    required DateTime to,
  }) async {
    final res = await session.api.get('/reports/restaurant/daypart', query: {
      'fromDate': _d(from),
      'toDate': _d(to),
      'branchUid': session.reportBranchUid,
    });
    return SalesByHour.fromJson(asMap(res));
  }

  /// Sales per cashier (the user who rang the sale).
  Future<CashierReport> cashiers({
    required DateTime from,
    required DateTime to,
  }) async {
    final res = await session.api.get('/reports/sales-summary', query: {
      'fromDate': _d(from),
      'toDate': _d(to),
      'groupBy': 'CASHIER',
      'branchUid': session.reportBranchUid,
    });
    return CashierReport.fromJson(asMap(res));
  }

  /// Money taken by tender, in total and per cashier.
  Future<PaymentMix> paymentMix({
    required DateTime from,
    required DateTime to,
  }) async {
    final res = await session.api.get('/reports/payment-summary', query: {
      'fromDate': _d(from),
      'toDate': _d(to),
      'branchUid': session.reportBranchUid,
    });
    return PaymentMix.fromJson(asMap(res));
  }

  /// Pages of expiring batches read at most (of [_batchPage] each).
  static const _batchPages = 5;
  static const _batchPage = 200;

  /// Stock batches that expire within [days] days (or already have), in the
  /// view's scope, soonest first. [withNames]: also look up product names
  /// (the batch list carries only a product id).
  Future<ExpiryReport> expiring({
    int days = 30,
    bool withNames = true,
    int maxPages = _batchPages,
  }) async {
    final now = DateTime.now();
    final horizon = DateTime(now.year, now.month, now.day + days);
    final companyId = session.companyId;
    if (companyId == null) {
      return ExpiryReport(batches: const [], horizon: horizon);
    }
    final raw = <Map<String, dynamic>>[];
    var truncated = false;
    for (var page = 0; page < maxPages; page++) {
      final res = await session.api.getPage('/stock-batches/expiring', query: {
        'companyId': companyId,
        'horizon': _d(horizon),
        'page': page,
        'size': _batchPage,
      });
      final rows = (res.data as List? ?? const [])
          .whereType<Map>()
          .map((m) => m.cast<String, dynamic>())
          .toList();
      raw.addAll(rows);
      final hasNext = asBool(res.meta['hasNext']);
      if (!hasNext || rows.isEmpty) break;
      if (page == maxPages - 1) truncated = true;
    }

    final names = session.allBranches
        ? await session.branchNamesById()
        : const <String, String>{};
    var batches = [
      for (final r in raw)
        if (asNumOr(r['qtyOnHand']) > 0)
          ExpiringBatch(
            productId: asStrOr(r['productId']),
            lot: asStrOr(r['lotNumber']),
            expiry: asDate(r['expiryDate']),
            quantity: asNumOr(r['qtyOnHand']),
            expired: asBool(r['expired']),
            branchId: asStr(r['branchId']),
            branchName: names[asStr(r['branchId'])],
          ),
    ];
    final activeId =
        session.allBranches ? null : await session.activeBranchId();
    batches = scopeBatches(batches,
        allBranches: session.allBranches,
        activeBranchId: activeId,
        branchIds: names.isEmpty ? null : names.keys.toSet());

    if (withNames && batches.isNotEmpty) {
      final products = await _productNames(
          companyId, batches.map((b) => b.productId).toSet());
      batches = [
        for (final b in batches)
          ExpiringBatch(
            productId: b.productId,
            lot: b.lot,
            expiry: b.expiry,
            quantity: b.quantity,
            expired: b.expired,
            branchId: b.branchId,
            branchName: b.branchName,
            productName: products[b.productId]?.$1,
            productCode: products[b.productId]?.$2,
          ),
      ];
    }
    batches.sort((a, b) {
      final ea = a.expiry, eb = b.expiry;
      if (ea == null || eb == null) return ea == null ? 1 : -1;
      return ea.compareTo(eb);
    });
    return ExpiryReport(batches: batches, horizon: horizon, truncated: truncated);
  }

  /// Names and codes of [ids], read from the product list a page at a time
  /// until all are found (the batch list carries only an id). Best-effort: an
  /// item it cannot name is shown by its lot instead.
  Future<Map<String, (String, String)>> _productNames(
      int companyId, Set<String> ids) async {
    final out = <String, (String, String)>{};
    try {
      for (var page = 0; page < 10 && out.length < ids.length; page++) {
        final res = await session.api.getPage('/products', query: {
          'companyId': companyId,
          'page': page,
          'size': 500,
        });
        final rows = (res.data as List? ?? const []).whereType<Map>();
        for (final p in rows) {
          final id = asStrOr(p['id']);
          if (ids.contains(id)) {
            out[id] = (asStrOr(p['name']), asStrOr(p['code']));
          }
        }
        if (!asBool(res.meta['hasNext']) || rows.isEmpty) break;
      }
    } catch (_) {
      // No PRODUCT.VIEW, or the list failed: the batches still show.
    }
    return out;
  }
}
