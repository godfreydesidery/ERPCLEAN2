import 'dart:math' as math;

import '../core/json.dart';
import '../core/money.dart';
import 'enums.dart';
import 'pharmacy.dart';

/// A sellable product (subset of `ProductDto` the till needs).
/// One attribute of a variant, e.g. Colour = Black (#489).
class VariantAttribute {
  const VariantAttribute({required this.name, required this.value, this.sortOrder = 0});

  final String name;
  final String value;
  final int sortOrder;

  factory VariantAttribute.fromJson(Map<String, dynamic> j) => VariantAttribute(
        name: asStrOr(j['name']),
        value: asStrOr(j['value']),
        sortOrder: int.tryParse('${j['sortOrder']}') ?? 0,
      );

  Map<String, dynamic> toJson() => {'name': name, 'value': value, 'sortOrder': sortOrder};
}

class Product {
  Product({
    required this.id,
    required this.uid,
    required this.code,
    required this.name,
    required this.sellable,
    required this.baseUnitUid,
    required this.baseUnitCode,
    required this.baseUnitName,
    required this.cost,
    required this.vatStatus,
    required this.restrictedKind,
    required this.status,
    this.category,
    this.stockable = true,
    this.variantGroupUid,
    this.variantGroupName,
    this.attributes = const [],
    this.serialTracked = false,
    this.lotTracked = false,
    this.expiryTracked = false,
    this.medicine,
  });

  final String id;
  final String uid;
  final String code;
  final String name;
  final bool sellable;
  final String? baseUnitUid;
  final String? baseUnitCode;
  final String? baseUnitName;
  final Money cost;
  final String vatStatus;
  final RestrictedKind restrictedKind;
  final String status;

  /// The department label (PRD-03), for the category buttons. Null when unset.
  final String? category;

  /// Whether a sale takes it out of stock. Carried for the offline cache.
  final bool stockable;

  /// The group of colours/sizes it belongs to (#489), and its own values. Null
  /// and empty for a product in no group, and from a server without groups.
  final String? variantGroupUid;
  final String? variantGroupName;
  final List<VariantAttribute> attributes;
  /// Each unit is sold by its own IMEI / serial number (ERP ADR-0078). False
  /// when the server or an older offline copy does not say.
  final bool serialTracked;

  /// The till must ask for one number per unit.
  bool get needsSerials => serialTracked && stockable;

  /// Kept in batches, with or without an expiry date (ERP ADR-0083).
  final bool lotTracked;
  final bool expiryTracked;

  bool get batchTracked => (lotTracked || expiryTracked) && stockable;

  /// Generic name, strength, form and class (ERP ADR-0087); null when unset.
  final MedicineInfo? medicine;

  MedicineClass get medicineClass => medicine?.medicineClass ?? MedicineClass.general;

  bool get isActive => status == 'ACTIVE';

  factory Product.fromJson(Map<String, dynamic> j) => Product(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        code: asStrOr(j['code']),
        name: asStrOr(j['name']),
        sellable: asBool(j['sellable'], true),
        baseUnitUid: asStr(j['baseUnitUid']),
        baseUnitCode: asStr(j['baseUnitCode']),
        baseUnitName: asStr(j['baseUnitName']),
        cost: Money.fromJson(asMap(j['cost'])),
        vatStatus: asStrOr(j['vatStatus'], 'STANDARD'),
        restrictedKind: RestrictedKind.fromWire(asStr(j['restrictedKind'])),
        status: asStrOr(j['status'], 'ACTIVE'),
        category: asStr(j['category']),
        stockable: asBool(j['stockable'], true),
        variantGroupUid: asStr(j['variantGroupUid']),
        variantGroupName: asStr(j['variantGroupName']),
        attributes: asList(j['attributes'], VariantAttribute.fromJson),
        serialTracked: asBool(j['serialTracked']),
        lotTracked: asBool(j['lotTracked']),
        expiryTracked: asBool(j['expiryTracked']),
        medicine: j['medicine'] is Map ? MedicineInfo.fromJson(asMap(j['medicine'])) : null,
      );

  /// Round-trips through [Product.fromJson] — used to keep a parked basket on
  /// the till (POS-06). Not a server payload.
  Map<String, dynamic> toJson() => {
        'id': id,
        'uid': uid,
        'code': code,
        'name': name,
        'sellable': sellable,
        'baseUnitUid': baseUnitUid,
        'baseUnitCode': baseUnitCode,
        'baseUnitName': baseUnitName,
        'cost': cost.toJson(),
        'vatStatus': vatStatus,
        'restrictedKind': restrictedKind.wire,
        'status': status,
        'category': category,
        'stockable': stockable,
        if (variantGroupUid != null) ...{
          'variantGroupUid': variantGroupUid,
          'variantGroupName': variantGroupName,
          'attributes': [for (final a in attributes) a.toJson()],
        },
        'serialTracked': serialTracked,
        if (lotTracked) 'lotTracked': true,
        if (expiryTracked) 'expiryTracked': true,
        if (medicine != null) 'medicine': medicine!.toJson(),
      };
}

/// A unit found by its IMEI / serial number (`SerialSearchDto`).
class SerialHit {
  const SerialHit({required this.productUid, required this.inStock});

  final String productUid;
  final bool inStock;

  factory SerialHit.fromJson(Map<String, dynamic> j) => SerialHit(
        productUid: asStrOr(j['productUid']),
        inStock: asStr(j['status']) == 'IN_STOCK',
      );
}

/// A barcode lookup result (`ProductBarcodeDto`). The `derived*` fields are
/// populated only for an embedded weight/price scan (ADR-0044 D-1a); they are
/// null on a plain exact-match.
class ProductBarcode {
  ProductBarcode({
    required this.uid,
    required this.productId,
    required this.productUid,
    required this.barcode,
    required this.barcodeType,
    required this.uomId,
    required this.primary,
    required this.derivedQuantity,
    required this.derivedAmount,
    required this.valueKind,
  });

  final String uid;
  final String productId;

  /// The scanned product's external uid — used to fetch the full product fresh.
  final String productUid;
  final String barcode;
  final String barcodeType;
  final String? uomId;
  final bool primary;

  /// Decoded weight (e.g. kg) — non-null only for an embedded-WEIGHT scan.
  final double? derivedQuantity;

  /// Decoded amount — non-null only for an embedded-PRICE scan.
  final double? derivedAmount;

  /// `WEIGHT` | `PRICE` | null.
  final String? valueKind;

  bool get isEmbedded => valueKind != null;

  /// The price an embedded-PRICE label carries (0 when it could not be read),
  /// null for every other barcode.
  double? get labelAmount =>
      valueKind == 'PRICE' || derivedAmount != null ? derivedAmount ?? 0 : null;

  factory ProductBarcode.fromJson(Map<String, dynamic> j) => ProductBarcode(
        uid: asStrOr(j['uid']),
        productId: asStrOr(j['productId']),
        productUid: asStrOr(j['productUid']),
        barcode: asStrOr(j['barcode']),
        barcodeType: asStrOr(j['barcodeType']),
        uomId: asStr(j['uomId']),
        primary: asBool(j['primary']),
        derivedQuantity: asNum(j['derivedQuantity']),
        derivedAmount: asNum(j['derivedAmount']),
        valueKind: asStr(j['valueKind']),
      );
}

/// A configured bulk pack (`ProductBulkPackDto`) — a sellable unit larger than
/// the product's base unit, carrying the conversion factor the server applies
/// (`qty_in_base = quantity × factorToBase`). The DTO identifies its unit by
/// **uid only**, so the numeric `unitId` the sale payload needs is resolved from
/// [AppData.unitsByUid].
class ProductPack {
  ProductPack({
    required this.uid,
    required this.unitUid,
    required this.unitCode,
    required this.unitName,
    required this.factorToBase,
    required this.barcode,
    required this.saleDefault,
  });

  final String uid;
  final String? unitUid;
  final String? unitCode;
  final String? unitName;

  /// How many base units one of this pack contains. Always > 0 (DB CHECK).
  final double factorToBase;
  final String? barcode;
  final bool saleDefault;

  factory ProductPack.fromJson(Map<String, dynamic> j) => ProductPack(
        uid: asStrOr(j['uid']),
        unitUid: asStr(j['unitUid']),
        unitCode: asStr(j['unitCode']),
        unitName: asStr(j['unitName']),
        factorToBase: asNum(j['factorToBase']) ?? 1,
        barcode: asStr(j['barcode']),
        saleDefault: asBool(j['saleDefault']),
      );
}

/// One row of the batch price read (`ResolvedUnitPriceDto`,
/// `POST /product-prices/resolve` — P2).
///
/// This is **the** answer to "what will the server charge?": the endpoint runs
/// the real `PriceResolutionService`, so a row here agrees with the invoice
/// that gets posted. When [status] is not RESOLVED the client must show "no
/// price" and must NOT substitute a locally-computed guess — that guess is the
/// bug this endpoint exists to kill.
///
/// [amount] is the price for ONE [unitUid] (a pack price is already the whole
/// pack — never multiply by the factor again).
class ResolvedUnitPrice {
  const ResolvedUnitPrice({
    required this.productUid,
    required this.unitUid,
    required this.status,
    this.amount,
    this.currency,
    this.vatInclusive = false,
  });

  final String productUid;

  /// The unit the amount is expressed in — the requested unit, or the product's
  /// own base unit when none was requested.
  final String unitUid;
  final UnitPriceStatus status;

  /// JSON **number** (a BigDecimal), not a string. Null unless RESOLVED.
  final double? amount;
  final String? currency;

  /// True => [amount] is GROSS; false => NET. Per row: a pack override inherits
  /// its OWN price list's stance (ADR-0056), so two rows in one response can
  /// legitimately disagree.
  final bool vatInclusive;

  bool get isResolved => status.isResolved && amount != null;

  factory ResolvedUnitPrice.fromJson(Map<String, dynamic> j) =>
      ResolvedUnitPrice(
        productUid: asStrOr(j['productUid']),
        unitUid: asStrOr(j['unitUid']),
        status: UnitPriceStatus.fromWire(asStr(j['status'])),
        amount: asNum(j['amount']),
        currency: asStr(j['currency']),
        vatInclusive: asBool(j['vatInclusive']),
      );
}

/// What the branch holds of one product, as far as the till can tell.
///
/// [quantity] is the physical on-hand summed over every stock location in the
/// branch. [available] is what checkout will actually honour — on-hand minus
/// reservations — and is **null when the server does not tell us**, which is
/// the case today: `StockOnHandDto` carries no `reservedQty`/`availableQty`.
/// The distinction is kept explicit rather than papered over: a hint that
/// silently promises stock the sale then refuses is worse than one that admits
/// the number is the shelf count.
class StockLevel {
  const StockLevel({required this.quantity, this.reserved, this.available});

  final double quantity;
  final double? reserved;
  final double? available;

  /// The figure to show and compare against — the honoured quantity when the
  /// server provides it, otherwise the physical on-hand.
  double get sellable => available ?? quantity;

  /// True when [sellable] is the quantity checkout enforces, not an
  /// approximation of it.
  bool get isAuthoritative => available != null;

  StockLevel plus(StockLevel other) => StockLevel(
        quantity: quantity + other.quantity,
        // Reservations only sum when EVERY contributing row reported them.
        // One silent row would understate the total and re-create exactly the
        // over-promise this type exists to avoid.
        reserved: (reserved == null || other.reserved == null)
            ? null
            : reserved! + other.reserved!,
        available: (available == null || other.available == null)
            ? null
            : available! + other.available!,
      );

  factory StockLevel.fromJson(Map<String, dynamic> j) => StockLevel(
        quantity: asNumOr(j['quantity']),
        reserved: asNum(j['reservedQty']),
        available: asNum(j['availableQty']),
      );
}

/// A unit of measure (`UnitOfMeasureDto`).
class Unit {
  Unit({
    required this.id,
    required this.uid,
    required this.code,
    required this.name,
    required this.symbol,
    required this.decimalPlaces,
    required this.fractional,
    this.dimensionType,
  });

  final String id;
  final String uid;
  final String code;
  final String name;
  final String? symbol;
  final int decimalPlaces;
  final bool fractional;

  /// COUNT, WEIGHT, VOLUME, LENGTH or TIME; null in a catalogue cached by an older till.
  final String? dimensionType;

  /// Can be sold by money amount (#487): weight, volume or length, never pieces.
  /// The server applies the same rule. [fractional] alone is not enough, because
  /// the starter units all have it on, Pieces included.
  bool get sellsByAmount =>
      fractional && dimensionType != null && dimensionType != 'COUNT';

  factory Unit.fromJson(Map<String, dynamic> j) => Unit(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        code: asStrOr(j['code']),
        name: asStrOr(j['name']),
        symbol: asStr(j['symbol']),
        decimalPlaces: asIntOr(j['decimalPlaces'], 0),
        fractional: asBool(j['fractional']),
        dimensionType: asStr(j['dimensionType']),
      );

  /// Round-trips through [Unit.fromJson] (the offline catalogue cache).
  Map<String, dynamic> toJson() => {
        'id': id,
        'uid': uid,
        'code': code,
        'name': name,
        'symbol': symbol,
        'decimalPlaces': decimalPlaces,
        'fractional': fractional,
        'dimensionType': dimensionType,
      };
}

/// A product price row (`ProductPriceDto`) — used for the **preview** unit price
/// only (the ERP re-derives the authoritative price at sale time, PRIN-2).
class ProductPrice {
  ProductPrice({
    required this.priceListUid,
    required this.priceListCode,
    required this.price,
    this.unitUid,
    this.priceIncludesVat = false,
  });

  final String priceListUid;
  final String priceListCode;
  final Money price;

  /// The unit this price is for. **Null means the base-unit price** (ADR-0048).
  /// A non-null value is an explicit per-pack override — a carton price set by
  /// hand that is deliberately NOT piece price × factor.
  final String? unitUid;

  /// Whether [price] already includes VAT (the source price list's stance,
  /// ADR-0056). When true the POS preview must NOT add VAT on top.
  final bool priceIncludesVat;

  factory ProductPrice.fromJson(Map<String, dynamic> j) => ProductPrice(
        priceListUid: asStrOr(j['priceListUid']),
        priceListCode: asStrOr(j['priceListCode']),
        price: Money.fromJson(asMap(j['price'])),
        unitUid: asStr(j['unitUid']),
        priceIncludesVat: asBool(j['priceIncludesVat']),
      );
}

/// How one kind of scale label is read: which digits are the item, and which
/// the weight or price (ERP ADR-0044). Used offline only; online the server
/// reads the label, by the same rule.
class ScaleLabelRule {
  const ScaleLabelRule({
    required this.prefix,
    required this.valueKind,
    required this.itemStart,
    required this.itemLength,
    required this.valueStart,
    required this.valueLength,
    required this.valueDecimals,
  });

  final String prefix;

  /// WEIGHT or PRICE.
  final String valueKind;
  final int itemStart;
  final int itemLength;
  final int valueStart;
  final int valueLength;
  final int valueDecimals;

  /// The item code and value on [code]; null when this rule does not fit it.
  ({String itemCode, double value})? read(String code) {
    if (prefix.isEmpty || !code.startsWith(prefix)) return null;
    final itemEnd = itemStart + itemLength;
    final valueEnd = valueStart + valueLength;
    if (itemEnd > code.length || valueEnd > code.length) return null;
    final digits = code.substring(valueStart, valueEnd);
    if (!RegExp(r'^\d+$').hasMatch(digits)) return null;
    return (
      itemCode: code.substring(itemStart, itemEnd),
      value: int.parse(digits) / math.pow(10, valueDecimals),
    );
  }

  Map<String, dynamic> toJson() => {
        'prefix': prefix,
        'valueKind': valueKind,
        'itemCodeStart': itemStart,
        'itemCodeLength': itemLength,
        'valueStart': valueStart,
        'valueLength': valueLength,
        'valueDecimals': valueDecimals,
      };

  factory ScaleLabelRule.fromJson(Map<String, dynamic> j) => ScaleLabelRule(
        prefix: asStrOr(j['prefix']),
        valueKind: asStrOr(j['valueKind']),
        itemStart: asIntOr(j['itemCodeStart'], 0),
        itemLength: asIntOr(j['itemCodeLength'], 0),
        valueStart: asIntOr(j['valueStart'], 0),
        valueLength: asIntOr(j['valueLength'], 0),
        valueDecimals: asIntOr(j['valueDecimals'], 0),
      );
}
