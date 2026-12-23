import '../core/json.dart';
import 'catalog.dart';

/// `GET /pos/scan` (ERP G-54): everything one scan needs, in one round trip —
/// the match, its packs, the unit the label sells in, the server's price for
/// the basket's customer and the branch stock.
///
/// "No match" is [found] false (with the server's own [refusal] words when the
/// barcode lookup gave any), never an HTTP 404 — so a 404 can only mean an
/// older server, and the till then makes the separate calls it always made.
class PosScanResult {
  const PosScanResult({
    required this.found,
    this.matchedBy,
    this.refusal,
    this.barcode,
    this.product,
    this.packs = const [],
    this.unitUid,
    this.price,
    this.stock,
  });

  final bool found;

  /// `BARCODE` or `CODE` (an exact product code on this branch's menu).
  final String? matchedBy;
  final String? refusal;

  /// The barcode row (pack unit, embedded weight/price); null for a CODE match.
  final ProductBarcode? barcode;
  final Product? product;
  final List<ProductPack> packs;

  /// The unit [price] is for: the label's pack unit, or null for the base unit.
  final String? unitUid;

  /// The server's price; null when it could not be read (the till asks itself).
  final ResolvedUnitPrice? price;

  /// On-hand by product id; null when unknown (no `STOCK.VIEW`, or unreadable).
  final Map<String, StockLevel>? stock;

  factory PosScanResult.fromJson(Map<String, dynamic> j) {
    final found = asBool(j['found']);
    final product = j['product'] is Map ? Product.fromJson(asMap(j['product'])) : null;
    return PosScanResult(
      found: found && product != null,
      matchedBy: asStr(j['matchedBy']),
      refusal: asStr(j['refusal']),
      barcode: j['barcode'] is Map ? ProductBarcode.fromJson(asMap(j['barcode'])) : null,
      product: product,
      packs: asList(j['packs'], ProductPack.fromJson),
      unitUid: asStr(j['unitUid']),
      price: j['price'] is Map ? ResolvedUnitPrice.fromJson(asMap(j['price'])) : null,
      stock: j['stock'] is List ? stockRowsByProduct(j['stock'] as List) : null,
    );
  }
}

/// One product of `GET /pos/catalogue` (ERP G-54): the product with every
/// barcode and pack it has — the offline cache's page, instead of two requests
/// per product.
class PosCatalogueItem {
  const PosCatalogueItem({required this.product, this.barcodes = const [], this.packs = const []});

  final Product product;
  final List<ProductBarcode> barcodes;
  final List<ProductPack> packs;

  factory PosCatalogueItem.fromJson(Map<String, dynamic> j) => PosCatalogueItem(
        product: Product.fromJson(asMap(j['product'])),
        barcodes: asList(j['barcodes'], ProductBarcode.fromJson),
        packs: asList(j['packs'], ProductPack.fromJson),
      );
}

/// `StockOnHandDto` rows (one per stock location) summed per product id —
/// stock is fungible within a branch, as the sale-time guard counts it.
Map<String, StockLevel> stockRowsByProduct(List<dynamic> rows) {
  final out = <String, StockLevel>{};
  for (final row in rows) {
    if (row is Map) {
      final pid = asStr(row['productId']);
      if (pid == null) continue;
      final level = StockLevel.fromJson(row.cast<String, dynamic>());
      final prior = out[pid];
      out[pid] = prior == null ? level : prior.plus(level);
    }
  }
  return out;
}
