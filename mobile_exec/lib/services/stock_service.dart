import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../core/session.dart';
import 'catalog_service.dart';

/// A row of `StockOnHandDto`.
class StockRow {
  const StockRow({
    required this.uid,
    required this.productCode,
    required this.productName,
    required this.quantity,
    required this.low,
    required this.negative,
    this.reorderLevel,
    this.locationUid,
    this.locationName,
  });

  factory StockRow.fromJson(Map<String, dynamic> j) => StockRow(
        uid: asStrOr(j['uid']),
        productCode: asStrOr(j['productCode']),
        productName: asStrOr(j['productName']),
        quantity: asNumOr(j['quantity']),
        low: asBool(j['low']),
        negative: asBool(j['negative']),
        reorderLevel: asNum(j['reorderLevel']),
        locationUid: asStr(j['locationUid']),
        locationName: asStr(j['locationName']),
      );

  final String uid;
  final String productCode;
  final String productName;
  final double quantity;
  final bool low;
  final bool negative;
  final double? reorderLevel;
  final String? locationUid;
  final String? locationName;
}

/// The stock a manual adjustment will act on.
class AdjustTarget {
  const AdjustTarget(this.quantity, {this.locationName}) : places = const [];

  /// Held in more than one place of the branch: the server refuses an
  /// adjustment that does not name the place, so the user picks one of
  /// [places].
  const AdjustTarget.several(this.places)
      : quantity = null,
        locationName = null;

  final double? quantity;
  final String? locationName;

  /// Empty unless the item is held in more than one place.
  final List<AdjustPlace> places;
}

/// One place of the branch that holds the item.
class AdjustPlace {
  const AdjustPlace({
    required this.uid,
    required this.name,
    required this.quantity,
  });

  final String uid;
  final String name;
  final double quantity;
}

/// A stock-valuation row from `/stock/reports/stock-value`.
/// A row of `ProductStockRowDto`.
class ValuationRowData {
  const ValuationRowData({
    required this.code,
    required this.label,
    required this.quantity,
    required this.value,
    this.unvalued = false,
    this.saleValue,
  });

  factory ValuationRowData.fromJson(Map<String, dynamic> j) {
    final cost = asNum(j['costValue']);
    return ValuationRowData(
      code: asStrOr(j['productCode']),
      label: asStrOr(j['productName'], asStrOr(j['productCode'])),
      quantity: asNumOr(j['quantityOnHand']),
      value: cost ?? 0,
      // costValue is null when a product has never been valued. It is shown
      // as unvalued rather than silently counted as zero.
      unvalued: cost == null,
      saleValue: asNum(j['saleValue']),
    );
  }

  final String code;
  final String label;
  final double quantity;

  /// Value at cost; 0 when [unvalued].
  final double value;
  final bool unvalued;

  /// Quantity times the default selling price; null when the item has no
  /// selling price — unpriced, not free.
  final double? saleValue;
}

class ValuationResult {
  const ValuationResult({
    required this.rows,
    required this.total,
    required this.unvaluedCount,
    this.saleTotal,
    this.unpricedCount = 0,
    this.priceIncludesVat = false,
    this.branchName,
    this.generatedAt,
  });

  /// Reads a `ProductStockReportDto` from `/stock/reports/stock-value`.
  ///
  /// The server's totals are preferred; the row sums are only a fallback for
  /// an older server that sends no totals block.
  factory ValuationResult.fromJson(Map<String, dynamic> map) {
    final rows = asList(map['rows'], ValuationRowData.fromJson);
    final totals = asMap(map['totals']);

    final declaredCost =
        asNum(totals['totalCostValue'] ?? totals['costValue']);
    final declaredSale =
        asNum(totals['totalSaleValue'] ?? totals['saleValue']);
    final priced = rows.where((r) => r.saleValue != null).toList();

    return ValuationResult(
      rows: rows,
      total: declaredCost ?? rows.fold<double>(0, (a, r) => a + r.value),
      unvaluedCount: asNum(totals['unvaluedItems'])?.toInt() ??
          rows.where((r) => r.unvalued).length,
      saleTotal: declaredSale ??
          (priced.isEmpty
              ? null
              : priced.fold<double>(0, (a, r) => a + r.saleValue!)),
      unpricedCount: asNum(totals['unpricedItems'])?.toInt() ??
          rows.length - priced.length,
      priceIncludesVat: asBool(map['priceIncludesVat']),
      branchName: asStr(map['branchName']),
      generatedAt: asStr(map['generatedAt']),
    );
  }

  final List<ValuationRowData> rows;

  /// Stock on hand at cost.
  final double total;

  /// How many lines carried no cost. Surfaced on screen so the total is never
  /// read as complete when it is not.
  final int unvaluedCount;

  /// Stock on hand at selling price; null when nothing in scope is priced.
  final double? saleTotal;

  /// Lines holding stock with no selling price — left out of [saleTotal].
  final int unpricedCount;

  /// Whether the selling prices behind [saleTotal] already include VAT.
  final bool priceIncludesVat;
  final String? branchName;
  final String? generatedAt;

  /// What the shelf would earn over its cost if it all sold at list price.
  /// Null when there is no sale total to compare.
  double? get potentialProfit => saleTotal == null ? null : saleTotal! - total;
}

/// A line of the Product List report (`ProductStockRowDto`) — the catalogue
/// with what each item cost, what it sells for and what is on the shelf.
///
/// `buyingPrice` is the weighted-average cost of the stock in scope, not a
/// purchase-order price: what the goods on the shelf actually cost. Either
/// price may be null and that is a real answer — a product that has never been
/// costed or never been priced. Rendering those as 0.00 would read as "free".
class ProductLine {
  const ProductLine({
    required this.code,
    required this.name,
    required this.quantityOnHand,
    this.supplierName,
    this.buyingPrice,
    this.costValue,
    this.sellingPrice,
    this.saleValue,
    this.discontinued = false,
  });

  factory ProductLine.fromJson(Map<String, dynamic> j) => ProductLine(
        code: asStrOr(j['productCode']),
        name: asStrOr(j['productName'], asStrOr(j['productCode'])),
        quantityOnHand: asNumOr(j['quantityOnHand']),
        supplierName: asStr(j['supplierName']),
        buyingPrice: asNum(j['buyingPrice']),
        costValue: asNum(j['costValue']),
        sellingPrice: asNum(j['sellingPrice']),
        saleValue: asNum(j['saleValue']),
        discontinued: asBool(j['discontinued']),
      );

  final String code;
  final String name;
  final double quantityOnHand;
  final String? supplierName;

  /// Weighted-average unit cost; null when never valued.
  final double? buyingPrice;
  final double? costValue;

  /// Unit selling price from the default price list; null when never priced.
  final double? sellingPrice;
  final double? saleValue;

  /// Out of the catalogue but still holding stock.
  final bool discontinued;

  /// What one unit earns over what it cost. Null unless both are known — a
  /// margin against an unknown cost is a guess, not a figure.
  double? get margin => (buyingPrice == null || sellingPrice == null)
      ? null
      : sellingPrice! - buyingPrice!;
}

/// The Product List report as a whole.
class ProductListReport {
  const ProductListReport({
    required this.rows,
    required this.currency,
    this.branchName,
    this.priceListName,
    this.priceIncludesVat = false,
    this.generatedAt,
  });

  final List<ProductLine> rows;
  final String currency;
  final String? branchName;

  /// Which price list the selling prices came from. Stated rather than assumed:
  /// a selling price means nothing without knowing whose list it is on.
  final String? priceListName;

  /// Whether those selling prices already include VAT.
  final bool priceIncludesVat;
  final String? generatedAt;
}

/// One line of the Reorder Report (`ReorderRowDto`): a product at or below
/// its reorder level at one branch and location.
class ReorderLine {
  const ReorderLine({
    required this.productCode,
    required this.productName,
    required this.onHand,
    required this.reorderLevel,
    required this.shortfall,
    required this.suggestedQty,
    this.unitName,
    this.branchName,
    this.locationName,
    this.supplierName,
    this.lastCost,
    this.orderValue,
  });

  factory ReorderLine.fromJson(Map<String, dynamic> j) => ReorderLine(
        productCode: asStrOr(j['productCode']),
        productName: asStrOr(j['productName'], asStrOr(j['productCode'])),
        unitName: asStr(j['unitName']),
        branchName: asStr(j['branchName']),
        locationName: asStr(j['locationName']),
        onHand: asNumOr(j['onHand']),
        reorderLevel: asNumOr(j['reorderLevel']),
        shortfall: asNumOr(j['shortfall']),
        suggestedQty: asNumOr(j['suggestedOrderQty']),
        supplierName: asStr(j['supplierName']),
        lastCost: asNum(j['lastCost']),
        orderValue: asNum(j['estimatedOrderValue']),
      );

  final String productCode;
  final String productName;
  final String? unitName;
  final String? branchName;
  final String? locationName;
  final double onHand;
  final double reorderLevel;

  /// Reorder level minus on hand.
  final double shortfall;

  /// What to order to get back up (to the maximum level when one is set).
  final double suggestedQty;
  final String? supplierName;

  /// Last price paid; null when hidden from this caller or never received.
  final double? lastCost;
  final double? orderValue;

  bool get negative => onHand < 0;
}

/// The Reorder Report (`/reports/reorder`).
class ReorderReport {
  const ReorderReport({
    required this.rows,
    required this.costVisible,
    required this.currency,
    this.branchName,
    this.orderValue,
    this.rowsWithoutCost = 0,
  });

  factory ReorderReport.fromJson(Map<String, dynamic> map) => ReorderReport(
        rows: asList(map['rows'], ReorderLine.fromJson),
        costVisible: asBool(map['costVisible']),
        currency: asStrOr(map['currency'], 'TZS'),
        branchName: asStr(map['branchName']),
        orderValue: asNum(map['estimatedOrderValue']),
        rowsWithoutCost: asIntOr(map['rowsWithoutCost']),
      );

  final List<ReorderLine> rows;

  /// False when the server withheld buying prices from this caller — the
  /// cost figures are then hidden, not missing.
  final bool costVisible;
  final String currency;

  /// Null for every branch.
  final String? branchName;

  /// Sum of the order values that are known; null when cost is hidden.
  final double? orderValue;

  /// Lines left out of [orderValue] because the item was never received.
  final int rowsWithoutCost;
}

/// The reason codes the backend accepts (`AdjustmentReason`), with the wording
/// a storekeeper would use.
const Map<String, String> kAdjustReasons = <String, String>{
  'COUNT_CORRECTION': 'Stock count correction',
  'DAMAGE': 'Damaged',
  'EXPIRY': 'Expired',
  'SHRINKAGE': 'Theft or loss',
  'RECEIPT_CORRECTION': 'Receipt correction',
  'OPENING_STOCK': 'Opening stock',
  'OTHER': 'Other',
};

/// A reason the signed-in user may give, and which way it may move the stock.
class AdjustReason {
  const AdjustReason(
    this.code, {
    this.allowIncrease = true,
    this.allowDecrease = true,
  });

  factory AdjustReason.fromJson(Map<String, dynamic> j) => AdjustReason(
        asStrOr(j['code']),
        allowIncrease: asBool(j['allowIncrease']),
        allowDecrease: asBool(j['allowDecrease']),
      );

  final String code;
  final bool allowIncrease;
  final bool allowDecrease;

  String get label => kAdjustReasons[code] ?? code;

  /// Whether it may be used for a change of [delta]; 0 means not entered yet.
  bool allows(num delta) =>
      delta == 0 || (delta > 0 ? allowIncrease : allowDecrease);
}

class StockService {
  StockService(this.session);

  final Session session;

  /// The reasons this user may adjust stock with. A server from before this
  /// list existed answers 404 and takes every reason, both ways.
  Future<List<AdjustReason>> adjustReasons() async {
    try {
      final res = await session.api.get('/stock/adjustments/reasons');
      return asList(res, AdjustReason.fromJson);
    } on ApiException catch (e) {
      if (!e.isNotFound) rethrow;
      return [for (final code in kAdjustReasons.keys) AdjustReason(code)];
    }
  }

  /// Stock on hand at the active branch (the server scopes it by the
  /// `X-Branch-Uid` header), every page of it.
  ///
  /// The server answers for one branch only, so there is no all-branches
  /// version: screens show "not available" in that view instead of calling.
  ///
  /// This used to read one page of 200: past 200 lines the dashboard's item
  /// count stopped at 200 and anything low on stock beyond the first page was
  /// never flagged. [maxPages] only bounds a runaway loop.
  Future<List<StockRow>> onHand({String? search, int maxPages = 50}) async =>
      (await onHandCapped(search: search, maxPages: maxPages)).rows;

  /// Stock on hand, at most [maxPages] pages of 200 lines, saying whether it
  /// stopped at that cap. The dashboard reads a few pages for its item count
  /// instead of every line, and shows a capped count as "at least".
  Future<({List<StockRow> rows, bool truncated})> onHandCapped({
    String? search,
    int maxPages = 50,
  }) async {
    if (session.allBranches) throw const AllBranchesUnavailable();
    return _onHandHere(search: search, maxPages: maxPages);
  }

  /// What [product] holds where [adjust] will correct it, by the server's own
  /// rule for an adjustment that names no place: goods in transit and places
  /// holding zero do not count; one place left is the one; none left means the
  /// branch's default place, holding nothing. Needs STOCK.VIEW.
  ///
  /// In the all-branches view an adjustment goes to the anchor branch, and so
  /// does this read.
  Future<AdjustTarget> adjustTarget(ProductItem product) async {
    final here = await _onHandHere(search: product.code);
    var held = [
      for (final r in here.rows)
        if (r.productCode == product.code && r.quantity != 0) r,
    ];
    if (held.isNotEmpty) {
      // The branch list names a place but not its code, and the code is what
      // tells the in-transit place apart.
      final places = asList(
        await session.api.get(
          '/stock/on-hand/by-product/uid/${product.uid}',
          query: {'companyId': session.companyId},
        ),
        (j) => (uid: asStr(j['locationUid']), code: asStrOr(j['locationCode'])),
      );
      final transit = {
        for (final p in places)
          if (p.code.trim().toUpperCase().startsWith('TRANSIT-')) p.uid,
      };
      held = [
        for (final r in held)
          if (!transit.contains(r.locationUid)) r,
      ];
    }
    if (held.length > 1) {
      return AdjustTarget.several([
        for (final r in held)
          if (r.locationUid != null)
            AdjustPlace(
              uid: r.locationUid!,
              name: r.locationName ?? 'Unnamed place',
              quantity: r.quantity,
            ),
      ]);
    }
    if (held.isEmpty) return const AdjustTarget(0);
    return AdjustTarget(held.single.quantity,
        locationName: held.single.locationName);
  }

  Future<({List<StockRow> rows, bool truncated})> _onHandHere({
    String? search,
    int maxPages = 50,
  }) async {
    const size = 200;
    final all = <StockRow>[];
    for (var page = 0; page < maxPages; page++) {
      final res = await session.api.get('/stock/on-hand', query: {
        if (session.companyId != null) 'companyId': session.companyId,
        if (search != null && search.isNotEmpty) 'q': search,
        'page': page,
        'size': size,
      });
      final rows = asList(res, StockRow.fromJson);
      all.addAll(rows);
      if (rows.length < size) return (rows: all, truncated: false);
    }
    return (rows: all, truncated: true);
  }

  /// What the branch holds of the items matching [search], by item code, over
  /// all its places, as the till counts it. Needs STOCK.VIEW.
  Future<Map<String, double>> onHandByCode(String search) async {
    final held = <String, double>{};
    for (final r in (await _onHandHere(search: search, maxPages: 2)).rows) {
      held.update(r.productCode, (q) => q + r.quantity,
          ifAbsent: () => r.quantity);
    }
    return held;
  }

  /// Signed delta — positive adds, negative removes.
  Future<void> adjust({
    required String productUid,
    required double quantity,
    required String reasonCode,
    String? note,
    String? locationUid,
  }) async {
    await session.api.post('/stock/adjustments', body: {
      'productUid': productUid,
      'quantity': quantity,
      'reasonCode': reasonCode,
      if (note != null && note.isNotEmpty) 'note': note,
      'locationUid': ?locationUid,
    });
  }

  /// Product List — `/stock/reports/product-list`.
  ///
  /// The catalogue with cost, price and stock on one line. Takes no company id
  /// (it reads the caller's context) and no product filter: it returns every
  /// product, which is what lets the screen search without a round trip.
  ///
  /// [branchUid] defaults to what the user picked — the active branch, or
  /// every branch in the all-branches view — so it matches every other screen.
  Future<ProductListReport> productList({String? branchUid}) async {
    final res = await session.api.get('/stock/reports/product-list', query: {
      'branchUid': branchUid ?? session.reportBranchUid,
    });

    final map = asMap(res);
    return ProductListReport(
      rows: asList(map['rows'], ProductLine.fromJson),
      currency: asStrOr(map['currency'], 'TZS'),
      branchName: asStr(map['branchName']),
      priceListName: asStr(map['priceListName']),
      priceIncludesVat: asBool(map['priceIncludesVat']),
      generatedAt: asStr(map['generatedAt']),
    );
  }

  /// Reorder Report — `/reports/reorder` (STOCK.VIEW).
  ///
  /// Every stock line at or below its reorder level, in one call. Unlike stock
  /// on hand it has an all-branches version: [branchUid] defaults to what the
  /// user picked, null meaning every branch they may read.
  Future<ReorderReport> reorder({String? branchUid}) async {
    final res = await session.api.get('/reports/reorder', query: {
      'branchUid': branchUid ?? session.reportBranchUid,
    });
    return ReorderReport.fromJson(asMap(res));
  }

  /// Stock valuation — `/stock/reports/stock-value`.
  ///
  /// The endpoint takes no companyId (it reads the caller's context) and no
  /// as-at date: it always values stock as it stands now.
  ///
  /// [branchUid] defaults to what the user picked: the dashboard used to put
  /// an all-branches stock value beside one branch's items and sales.
  Future<ValuationResult> valuation({String? branchUid}) async {
    final res = await session.api.get('/stock/reports/stock-value', query: {
      'branchUid': branchUid ?? session.reportBranchUid,
    });

    return ValuationResult.fromJson(asMap(res));
  }
}
