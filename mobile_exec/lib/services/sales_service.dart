import '../core/json.dart';
import '../core/session.dart';

/// One row of `SalesReportDto.rows` (a product line).
class SalesReportRow {
  const SalesReportRow({
    required this.productCode,
    required this.productName,
    required this.qtySold,
    required this.amount,
    required this.margin,
    required this.vat,
    required this.discount,
    this.category,
  });

  factory SalesReportRow.fromJson(Map<String, dynamic> j) => SalesReportRow(
        // The item's category (ERP 2026-11-26+); an older server sends none,
        // and a blank one is the same as none.
        category: (asStr(j['category']) ?? '').trim().isEmpty
            ? null
            : asStr(j['category'])!.trim(),
        productCode: asStrOr(j['productCode']),
        productName: asStrOr(j['productName']),
        qtySold: asNumOr(j['qtySold']),
        amount: asNumOr(j['amount']),
        // NULL since ERP 1.9.3 when the product's cost of sale was never
        // established. Kept null: reading it as 0 reports the sale as a
        // break-even, and summing it as 0 hides the gap in the total.
        margin: asNum(j['margin']),
        vat: asNumOr(j['vat']),
        discount: asNumOr(j['discount']),
      );

  final String productCode;
  final String productName;
  final double qtySold;
  final double amount;

  /// Null = not known (no cost of sale on record), never "zero".
  final double? margin;
  final double vat;
  final double discount;

  /// Null = the item has no category, or the server is older than categories.
  final String? category;
}

class SalesReport {
  const SalesReport({
    required this.rows,
    required this.total,
    required this.qtySold,
    required this.margin,
    required this.marginRowsUnknown,
    required this.vat,
    required this.discount,
    required this.currency,
    this.generatedAt,
    this.costVisible = true,
  });

  /// The `SalesReportDto` envelope body. Totals the server declares win; a
  /// missing one is summed from the rows.
  factory SalesReport.fromJson(Map<String, dynamic> map) {
    final rows = asList(map['rows'], SalesReportRow.fromJson);
    final totals = asMap(map['totals']);

    double sum(String key, double Function(SalesReportRow) pick) {
      final declared = asNum(totals[key]);
      if (declared != null) return declared;
      return rows.fold<double>(0, (a, r) => a + pick(r));
    }

    // The server counts the rows it left out of the margin total (ERP 1.9.3+).
    // An older server sends no count — and never a null margin — so counting
    // the null rows here gives the same answer against either.
    final unknown = asNum(totals['marginRowsUnknown'])?.toInt() ??
        rows.where((r) => r.margin == null).length;

    return SalesReport(
      rows: rows,
      total: sum('amount', (r) => r.amount),
      qtySold: sum('qtySold', (r) => r.qtySold),
      margin: sum('margin', (r) => r.margin ?? 0),
      marginRowsUnknown: unknown,
      vat: sum('vat', (r) => r.vat),
      discount: sum('discount', (r) => r.discount),
      currency: asStrOr(map['currency'], 'TZS'),
      generatedAt: asStr(map['generatedAt']),
      // False when the server WITHHELD cost from this caller (no
      // INVENTORY.VALUATION.VIEW): the margin is then hidden, not unknown.
      // An older server sends no flag and never withholds.
      costVisible: asBool(map['costVisible'], true),
    );
  }

  final List<SalesReportRow> rows;
  final double total;
  final double qtySold;

  /// Summed over the rows whose margin is KNOWN only — see [marginIsPartial].
  final double margin;

  /// How many rows [margin] leaves out because their cost is unknown.
  final int marginRowsUnknown;

  final double vat;
  final double discount;
  final String currency;
  final String? generatedAt;

  /// Whether the caller may see cost and margin at all.
  final bool costVisible;

  /// The margin covers only part of the sales and must be shown as partial.
  bool get marginIsPartial => marginRowsUnknown > 0;

  /// No row's margin is known at all — there is no margin figure to show.
  bool get marginUnknown => rows.isNotEmpty && marginRowsUnknown >= rows.length;
}

/// One branch's line of `SalesByBranchDto`.
class BranchSalesRow {
  const BranchSalesRow({
    required this.branchName,
    required this.branchCode,
    required this.total,
    required this.count,
  });

  factory BranchSalesRow.fromJson(Map<String, dynamic> j) => BranchSalesRow(
        branchName: asStrOr(j['branchName'], asStrOr(j['branchCode'])),
        branchCode: asStrOr(j['branchCode']),
        total: asNumOr(j['total']),
        count: asIntOr(j['count']),
      );

  final String branchName;
  final String branchCode;
  final double total;

  /// Invoices finalised; 0 when the branch only had returns.
  final int count;
}

/// Sales by branch (`/bi/sales-by-branch`), biggest first as the server sends.
class BranchSales {
  const BranchSales({
    required this.rows,
    required this.total,
    required this.invoiceCount,
    required this.currency,
  });

  factory BranchSales.fromJson(Map<String, dynamic> map) {
    final rows = asList(map['rows'], BranchSalesRow.fromJson)
      ..sort((a, b) => b.total.compareTo(a.total));
    return BranchSales(
      rows: rows,
      total: asNum(map['grandTotal']) ??
          rows.fold<double>(0, (a, r) => a + r.total),
      invoiceCount: asInt(map['invoiceCount']) ??
          rows.fold<int>(0, (a, r) => a + r.count),
      currency: asStrOr(map['currency'], 'TZS'),
    );
  }

  final List<BranchSalesRow> rows;
  final double total;
  final int invoiceCount;
  final String currency;

  /// A branch's share of the total, 0..1; 0 when there is no positive total.
  double shareOf(BranchSalesRow r) => total > 0 ? r.total / total : 0;
}

class SalesService {
  SalesService(this.session);

  final Session session;

  static String _d(DateTime d) =>
      '${d.year.toString().padLeft(4, '0')}-'
      '${d.month.toString().padLeft(2, '0')}-'
      '${d.day.toString().padLeft(2, '0')}';

  /// `/reports/sales` over a date range. This is the endpoint behind the
  /// client's "range of date" request.
  ///
  /// Scoped to what the user picked: one branch, or (in the all-branches view)
  /// no `branchUid`, so the server reports every branch the caller may see.
  /// Sending nothing while a single branch was picked made the dashboard's
  /// sales disagree with its stock figures.
  Future<SalesReport> report({
    required DateTime from,
    required DateTime to,
  }) async {
    final res = await session.api.get('/reports/sales', query: {
      if (session.companyId != null) 'companyId': session.companyId,
      'branchUid': session.reportBranchUid,
      'fromDate': _d(from),
      'toDate': _d(to),
    });

    return SalesReport.fromJson(asMap(res));
  }

  /// Sales per branch over a period — `/bi/sales-by-branch` (BI.FINANCE.VIEW).
  ///
  /// Covers every branch of the active company that the caller may read (the
  /// server applies the branch rule), so it is the all-branches comparison.
  /// Finalised invoices, VAT included, net of POS returns in the period.
  Future<BranchSales> byBranch({
    required DateTime from,
    required DateTime to,
  }) async {
    final res = await session.api.get('/bi/sales-by-branch', query: {
      'companyId': session.companyId,
      'from': _d(from),
      'to': _d(to),
    });
    return BranchSales.fromJson(asMap(res));
  }

  /// Today's takings, used by the dashboard.
  Future<SalesReport> today() {
    final now = DateTime.now();
    final d = DateTime(now.year, now.month, now.day);
    return report(from: d, to: d);
  }
}
