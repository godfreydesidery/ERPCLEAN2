import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/api/api_exception.dart';
import '../l10n/l10n.dart';
import '../models/catalog.dart';
import '../models/pos_scan.dart';
import 'app_controller.dart';
import 'basket_pricer.dart';
import 'cart_controller.dart';
import 'catalog_cache.dart';
import 'providers.dart';
import 'stock_cache.dart';

/// A scan the server resolved in one round trip (ERP G-54), ready to ring.
class ScanHit {
  const ScanHit({
    required this.product,
    this.unit,
    this.derivedQuantity,
    this.labelAmount,
    this.price,
    this.stock,
    this.customerUid,
  });

  final Product product;

  /// The pack the label names, when it is one this product is sold in; null
  /// rings the base unit (what the separate calls did too).
  final SaleUnit? unit;

  /// Decoded weight of an embedded-weight label.
  final double? derivedQuantity;

  /// What an embedded-PRICE label says to pay (#494), VAT included; null for
  /// any other scan. See [ProductBarcode.labelAmount].
  final double? labelAmount;

  /// The server's price for [unit] (base when null) for [customerUid].
  final ResolvedUnitPrice? price;

  /// On-hand by product id, when the server could say.
  final Map<String, StockLevel>? stock;

  /// The basket customer the price was asked for.
  final String? customerUid;
}

/// Why a price label for [product] cannot be rung in [unit], or null when it
/// can. The line is sold by amount (#487), so the same rules apply: the label's
/// price is what the customer pays, and the quantity follows from today's price.
String? priceLabelProblem(Product product, Unit unit, double amount) {
  if (amount <= 0) return L10n.ui.regPriceLabelEmpty(product.name);
  if (product.needsSerials) return L10n.ui.serialNoAmount(product.name);
  if (!unit.sellsByAmount) return L10n.ui.regPriceLabelWholeUnit(product.name, unit.name);
  return null;
}

/// The answer to one scan: a [hit], or no match with the server's own words.
class ScanAnswer {
  const ScanAnswer.hit(ScanHit this.hit) : refusal = null;
  const ScanAnswer.noMatch(this.refusal) : hit = null;

  final ScanHit? hit;
  final String? refusal;
}

/// The register's one-trip scan (ERP G-54, POS-G08).
///
/// Before: a scan was a barcode lookup, then the product, then (for a pack
/// label) its packs — one after the other — and then a price and a stock read:
/// four to five requests, two to three of them in a row before the line showed.
/// Now one `GET /pos/scan` answers all of it.
///
/// [lookup] returns null whenever the one-trip read is not there to use — an
/// older server, the till offline, a user without the permission, or an answer
/// it cannot read — and the register then makes the separate calls it always
/// made, so behaviour never depends on the server's version.
class ScanLookup {
  ScanLookup(this._ref);
  final Ref _ref;

  /// Resolves [code]. An unreachable server is rethrown (POS-17), exactly as
  /// the separate barcode lookup throws it.
  Future<ScanAnswer?> lookup(String companyId, String code) async {
    final cart = _ref.read(cartProvider);
    final customerUid = cart.customer?.uid;
    PosScanResult? r;
    try {
      r = await _ref.read(catalogServiceProvider).scan(companyId, code,
          customerUid: (customerUid == null || customerUid.isEmpty) ? null : customerUid,
          currency: cart.currency);
    } on ApiException catch (e) {
      if (e.isUnreachable) rethrow;
      return null;
    } catch (_) {
      return null; // never let the faster path stop a scan the old one can ring
    }
    if (r == null) return null;
    final product = r.product;
    if (!r.found || product == null) return ScanAnswer.noMatch(r.refusal);

    final bc = r.barcode;
    SaleUnit? unit;
    final uomId = bc?.uomId;
    if (uomId != null) {
      unit = Catalogue.unitByIdFromPacks(
          product, uomId, r.packs, _ref.read(appControllerProvider).unitsByUid);
    }
    return ScanAnswer.hit(ScanHit(
      product: product,
      unit: unit,
      derivedQuantity: bc?.derivedQuantity,
      labelAmount: bc?.labelAmount,
      price: r.price,
      stock: r.stock,
      customerUid: customerUid,
    ));
  }

  /// Prices the line [lineId] from [hit] when its answer fits the line (same
  /// product and unit). False means the caller prices it as before.
  bool applyPrice(String lineId, ScanHit hit) {
    final price = hit.price;
    if (price == null) return false;
    return _ref
        .read(basketPricerProvider)
        .applyResolved(lineId, price, customerUid: hit.customerUid);
  }

  /// Stores [hit]'s stock levels. False means the caller reads stock as before.
  bool applyStock(ScanHit hit) {
    final stock = hit.stock;
    if (stock == null) return false;
    _ref.read(stockCacheProvider).absorb(stock);
    return true;
  }
}

final scanLookupProvider = Provider<ScanLookup>((ref) => ScanLookup(ref));
