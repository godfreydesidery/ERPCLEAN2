import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../models/catalog.dart';
import '../models/pos_scan.dart';
import '../services/catalog_service.dart';
import 'offline_catalog.dart';

/// The catalogue reads the registers make, answered from the offline cache
/// while the till is offline and from the server otherwise (ADR-0068 D-2).
///
/// Sitting at the service seam keeps the registers unchanged: the search box,
/// the scanner, the category buttons, the unit picker and the basket pricer all
/// call the same methods they always did. Online nothing changes, except that a
/// barcode resolved by the server is remembered for offline use.
///
/// Offline, prices are the server's cached answers for the walk-in customer —
/// never a figure the till worked out. A product without a cached price reads
/// NO_PRICE, exactly as the server would say it, and cannot be sold offline.
///
/// The cache holds ONE branch's menu and prices (ERP ADR-0073). Offline at any
/// other branch — another user signed in elsewhere before the refresh caught
/// up — it answers as an empty menu rather than sell another branch's items at
/// another branch's prices.
class OfflineAwareCatalogService extends CatalogService {
  OfflineAwareCatalogService(
    super.api, {
    required OfflineCatalog cache,
    required bool Function() isOffline,
    String? Function()? activeBranchUid,
  })  : _cache = cache,
        _offline = isOffline,
        _branch = activeBranchUid ?? _noBranch;

  final OfflineCatalog _cache;
  final bool Function() _offline;
  final String? Function() _branch;

  static String? _noBranch() => null;

  static ApiException _notFound() =>
      ApiException(statusCode: 404, message: 'Not found on this till while offline.');

  static const String _noMenuHereText =
      'This till has no saved menu for this branch yet, so it cannot find items while offline.';

  /// Carries its text as an error entry too, so a register that shows a refused
  /// scan's own words shows this instead of a bare "No match".
  static ApiException _noMenuHere() => ApiException(
      statusCode: 404,
      message: _noMenuHereText,
      errors: const [ApiError('', _noMenuHereText)]);

  /// The cache may answer for the active branch.
  bool get _cacheFits => _cache.servesBranch(_branch());

  @override
  Future<List<Product>> searchProducts(String companyId,
      {String? q, String? category, int page = 0, int size = 50}) async {
    if (_offline()) {
      if (!_cacheFits) return const [];
      return _cache.search(q: q, category: category, page: page, size: size);
    }
    return super.searchProducts(companyId, q: q, category: category, page: page, size: size);
  }

  @override
  Future<List<Product>> searchMedicines(String companyId,
      {required String q, int size = 50}) async {
    if (_offline()) {
      return _cacheFits ? _cache.search(q: q, size: size, includeGeneric: true) : const [];
    }
    return super.searchMedicines(companyId, q: q, size: size);
  }

  @override
  Future<List<Product>> variantsOfGroup(String companyId, String groupUid) async {
    if (_offline()) return _cacheFits ? _cache.variantsOf(groupUid) : const [];
    return super.variantsOfGroup(companyId, groupUid);
  }

  @override
  Future<List<String>> listCategories(String companyId) async {
    if (_offline()) return _cacheFits ? _cache.snapshot.categories : const [];
    return super.listCategories(companyId);
  }

  @override
  Future<Product> getProduct(String uid) async {
    if (_offline()) {
      if (!_cacheFits) throw _noMenuHere();
      return _cache.product(uid) ?? (throw _notFound());
    }
    return super.getProduct(uid);
  }

  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async {
    if (_offline()) {
      if (!_cacheFits) throw _noMenuHere();
      final hit = _cache.byBarcode(barcode);
      final label = hit == null ? _cache.byScaleLabel(barcode) : null;
      final product = hit?.product ?? label?.product ?? (throw _notFound());
      return ProductBarcode(
        uid: '',
        productId: product.id,
        productUid: product.uid,
        barcode: barcode,
        barcodeType: '',
        uomId: hit?.unitId ?? label?.unitId,
        primary: true,
        derivedQuantity: label?.kind == 'WEIGHT' ? label!.value : null,
        derivedAmount: label?.kind == 'PRICE' ? label!.value : null,
        valueKind: label?.kind,
      );
    }
    final bc = await super.lookupBarcode(companyId, barcode);
    // Embedded weight/price labels decode per scan; only plain codes are kept —
    // and only into a cache of this branch's menu.
    if (!bc.isEmbedded && _cacheFits) _cache.learnBarcode(barcode, bc.productUid, bc.uomId);
    return bc;
  }

  /// Offline there is no one-trip read: null sends the register down the
  /// separate calls above, which answer from the cache. Online, a barcode the
  /// server resolved is remembered for offline use, as [lookupBarcode] does.
  @override
  Future<PosScanResult?> scan(String companyId, String code,
      {String? customerUid, String? currency}) async {
    if (_offline()) return null;
    final r = await super.scan(companyId, code, customerUid: customerUid, currency: currency);
    final bc = r?.barcode;
    if (r != null && r.found && bc != null && !bc.isEmbedded && _cacheFits) {
      _cache.learnBarcode(code, r.product!.uid, bc.uomId);
    }
    return r;
  }

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
      {String? unitUid, String? customerUid, String? currency}) async {
    if (_offline()) {
      if (!_cacheFits) return const [];
      // Only the walk-in's prices are kept: an offline sale has no other customer.
      final walkIn = _cache.snapshot.walkIn?.uid;
      if (customerUid != null && customerUid.isNotEmpty && customerUid != walkIn) {
        return const [];
      }
      return _cache.resolve(productUids, unitUid: unitUid);
    }
    return super.resolvePrices(productUids,
        unitUid: unitUid, customerUid: customerUid, currency: currency);
  }

  @override
  Future<List<ProductPack>> listPacks(String productUid) async {
    if (_offline()) return _cacheFits ? _cache.packsOf(productUid) : const [];
    return super.listPacks(productUid);
  }

  @override
  Future<Map<String, StockLevel>> stockByProduct(
      {String? q, int page = 0, int size = 200}) async {
    // Offline sales never refuse for stock (D-5): no hint rather than a timeout.
    if (_offline()) return const {};
    return super.stockByProduct(q: q, page: page, size: size);
  }

  /// The plain, always-online service — for the refresher, which must read the
  /// server and never its own cache.
  static CatalogService online(ApiClient api) => CatalogService(api);
}
