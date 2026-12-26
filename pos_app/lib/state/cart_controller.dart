import 'dart:convert';
import 'dart:math' as math;

import 'package:collection/collection.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:uuid/uuid.dart';

import '../l10n/l10n.dart';
import '../models/catalog.dart';
import '../models/offers.dart';
import '../models/parties.dart';
import '../models/pharmacy.dart';
import '../models/sale.dart';
import '../models/stock_batch.dart';

const _uuid = Uuid();

/// The most of one item a single basket line may carry (POS-G23). Far above
/// any real counter sale, and far below a barcode keyed into the Qty box by
/// mistake (6001234567), which would otherwise post.
const double kMaxLineQuantity = 9999;

/// Why [qty] cannot be rung in [unit] — or null when it can (POS-G23).
///
/// A unit the company has set as whole-number only (pieces, bottles) refuses a
/// fraction, so 1.5 bottles cannot be sold and leave stock fractional; units
/// set as fractional (kg, litres) accept one as before.
String? quantityProblem(Unit unit, double qty) {
  if (qty > kMaxLineQuantity) {
    return L10n.ui.appCtlQtyTooLarge;
  }
  if (!unit.fractional && qty != qty.roundToDouble()) {
    return L10n.ui.appCtlWholeNumbersOnly(unit.name);
  }
  return null;
}

/// One basket line. Money on a line is a **preview** (PRIN-2); the server
/// re-derives the authoritative price/VAT. A `voided` line stays visible
/// (struck through) but is excluded from the posted request and totals.
class CartLine {
  CartLine({
    required this.localId,
    required this.product,
    required this.unit,
    this.unitFactor = 1,
    this.quantity = 1,
    this.unitPricePreview,
    this.lineDiscountAmount = 0,
    this.voided = false,
    this.discountAuthorisedByUid,
    this.discountAuthorisedByName,
    this.unitNetPrice,
    this.vatFraction = 0,
    this.minorUnits = 2,
    this.saleAmount,
    this.serialNumbers = const [],
    this.batch,
    this.expiredAuthorisedByUid,
    this.quoted,
  });

  final String localId;
  final Product product;
  Unit unit;

  /// Base units per one [unit] — 1 for the product's base unit, the pack's
  /// `factorToBase` for a pack line. Client-side only: the request posts
  /// [quantity] in [unit] and the server does its own conversion.
  double unitFactor;
  double quantity;
  double? unitPricePreview;
  double lineDiscountAmount;
  bool voided;

  /// The uid returned by a successful manager step-up for THIS line's discount
  /// (K7), posted as `discountAuthorisedByUid`.
  ///
  /// Per line, not per sale: a basket can hold one heavily discounted item and
  /// nine ordinary ones, and a sale-level flag would let the approval for the
  /// first wave the rest through. The server re-verifies the named user really
  /// holds `SALES.DISCOUNT.OVERRIDE` in the invoice's company, so this is a
  /// pointer to an approval, never the approval itself.
  String? discountAuthorisedByUid;

  /// Who approved, for the on-screen "Approved by …" stamp. Display only.
  String? discountAuthorisedByName;

  /// The NET unit price when the line was priced from a VAT-EXCLUSIVE price
  /// list; null when the price list is VAT-inclusive (then [unitPricePreview]
  /// is the list's own gross figure) or the line was priced the legacy way.
  ///
  /// POS-07: the server takes a line discount off the NET and adds VAT after
  /// (`InvoiceTotalsCalculator`), so a preview that took it off the gross was
  /// short by the VAT on the discount — the screen said one total, the receipt
  /// another, and an exact M-Pesa tender of the screen figure was refused.
  double? unitNetPrice;

  /// VAT rate for this line as a fraction (0.18). Only used with [unitNetPrice].
  double vatFraction;

  /// Decimal places of the sale currency (TZS 0, USD 2) — the server rounds
  /// each line to these, so the preview does too.
  int minorUnits;

  /// #487 — the money the customer asked to spend on this line ("sugar for
  /// 500"), VAT included; null for a line sold by quantity. [quantity] is then
  /// worked out from it, here for the screen and again by the server.
  double? saleAmount;

  /// The IMEI / serial number of each unit on this line (ERP ADR-0078); always
  /// empty for a product that is not tracked. Never mutated in place.
  List<String> serialNumbers;

  /// The batch the cashier picked (ERP ADR-0083); null lets the server choose.
  StockBatch? batch;

  /// The manager who approved selling this line from an expired batch. Dropped
  /// when the batch, unit or quantity changes.
  String? expiredAuthorisedByUid;

  /// This line in the basket's [CartState.quote] (ERP ADR-0086); null without one.
  QuotedLine? quoted;

  /// The price per unit to show, VAT included: a quantity price replaces the list price.
  double? get shownUnitPrice {
    final q = quoted;
    if (q == null || !q.isQuantityPrice) return unitPricePreview;
    return q.priceInclusive ? q.unitPrice : q.unitPrice * (1 + vatFraction);
  }

  /// More than [quantity] when an offer gives more goods for the same money.
  double get shownQuantity => saleAmount == null ? quantity : quoted?.quantity ?? quantity;

  /// How many numbers the line needs: one per base unit, 0 when not tracked.
  int get serialsNeeded => product.needsSerials ? baseQuantity.ceil() : 0;

  /// True when a tracked line does not name exactly its units yet.
  bool get serialsMissing =>
      product.needsSerials && serialNumbers.length != baseQuantity;

  /// Re-derives [quantity] from [saleAmount] at the line's current price.
  void applySaleAmount() {
    final amount = saleAmount;
    if (amount == null) return;
    final q = quantityForAmount(amount, unitNetPrice, unitPricePreview, vatFraction);
    if (q != null) quantity = q;
  }

  /// True when this line carries a discount that no manager has approved. The
  /// SERVER decides whether that matters — the ceiling is company policy and
  /// the till is never told what it is — so this only ever drives what the UI
  /// *offers*, never what it allows.
  bool get hasUnapprovedDiscount =>
      !voided && lineDiscountAmount > 0 && (discountAuthorisedByUid == null);

  /// Quantity expressed in the product's base unit — what this line will consume
  /// from stock (2 cartons of 24 = 48). Used for the short-stock warning, which
  /// compares against on-hand quantities that are always in base units.
  double get baseQuantity => quantity * unitFactor;

  /// Preview line total, VAT included, mirroring `InvoiceTotalsCalculator`:
  ///
  /// * VAT-exclusive list ([unitNetPrice] set):
  ///   `net = round(qty × net − disc)`, `gross = net + round(net × VAT)`.
  /// * VAT-inclusive list: `gross = round(qty × gross − disc)`.
  ///
  /// Each line is rounded to the currency's minor units, as the server does.
  double get previewGross {
    if (quoted != null) return quoted!.gross;
    final net = unitNetPrice;
    if (net != null) {
      final rawNet = roundMinor(
          _atLeastZero(quantity * net - lineDiscountAmount), minorUnits);
      return rawNet + roundMinor(rawNet * vatFraction, minorUnits);
    }
    if (unitPricePreview == null) return 0;
    return roundMinor(
        _atLeastZero(quantity * unitPricePreview! - lineDiscountAmount),
        minorUnits);
  }

  static double _atLeastZero(double v) => v < 0 ? 0 : v;

  CartLine clone() => CartLine(
        localId: localId,
        product: product,
        unit: unit,
        unitFactor: unitFactor,
        quantity: quantity,
        unitPricePreview: unitPricePreview,
        lineDiscountAmount: lineDiscountAmount,
        voided: voided,
        discountAuthorisedByUid: discountAuthorisedByUid,
        discountAuthorisedByName: discountAuthorisedByName,
        unitNetPrice: unitNetPrice,
        vatFraction: vatFraction,
        minorUnits: minorUnits,
        saleAmount: saleAmount,
        serialNumbers: serialNumbers,
        batch: batch,
        expiredAuthorisedByUid: expiredAuthorisedByUid,
        quoted: quoted,
      );
}

/// How much [amount] buys, to the 6 decimals the server keeps; null when the
/// line has no price. Mirrors the server's `SaleByAmount`: a VAT-exclusive
/// price ([netPrice]) is grossed up first.
double? quantityForAmount(
    double amount, double? netPrice, double? grossPrice, double vatFraction) {
  final price = netPrice != null ? netPrice * (1 + vatFraction) : grossPrice;
  if (price == null || price <= 0) return null;
  return roundMinor(amount / price, 6);
}

/// Decimal places the server rounds an invoice in (`CurrencyMinorUnits`):
/// none for TZS and the other zero-decimal currencies, two otherwise.
int minorUnitsFor(String? currency) {
  if (currency == null || currency.trim().isEmpty) return 0;
  const zeroDp = {'TZS', 'UGX', 'RWF', 'BIF', 'JPY', 'KRW'};
  return zeroDp.contains(currency.trim().toUpperCase()) ? 0 : 2;
}

/// HALF_UP rounding to [dp] places — the server's `RoundingMode.HALF_UP`.
/// A tiny epsilon absorbs binary noise (2.675 stored as 2.67499…).
double roundMinor(double v, int dp) {
  final f = math.pow(10, dp < 0 ? 0 : dp).toDouble();
  final r = (v.abs() * f + 0.5 + 1e-9).floorToDouble();
  return (v < 0 ? -r : r) / f;
}

class CartState {
  const CartState({
    this.lines = const [],
    this.customer,
    this.agent,
    this.currency = 'TZS',
    this.selectedId,
    this.notes,
    this.dispensing = const Dispensing(),
    this.quote,
    this.quotedKey,
    this.billDiscount,
  });

  final List<CartLine> lines;
  final Customer? customer;
  final Agent? agent;
  final String currency;
  final String? selectedId;

  /// Free-text carried onto the sale (e.g. pharmacy Rx / restaurant table).
  final String? notes;

  /// The price of exactly this basket, offers included (ERP ADR-0086). Any change
  /// to what is sold drops it.
  final BasketQuote? quote;
  final String? quotedKey;

  /// A discount on the whole bill. Only the quote can price it.
  final BillDiscount? billDiscount;

  /// What the price depends on. Approvals and batches are not part of it.
  String get basketKey => jsonEncode([
        customer?.id,
        currency,
        billDiscount?.percent,
        billDiscount?.amount,
        for (final l in activeLines)
          [
            l.product.id,
            l.unit.id,
            l.quantity,
            l.lineDiscountAmount,
            l.saleAmount,
            l.unitNetPrice ?? l.unitPricePreview,
          ],
      ]);

  /// The bill discount as sent: with the approval only while it is for this basket.
  Map<String, dynamic>? get _billDiscountJson {
    final d = billDiscount;
    if (d == null) return null;
    return {
      ...d.toJson(),
      if (d.authorisedFor == basketKey) 'authorisedByUid': ?d.authorisedByUid,
    };
  }

  bool get billDiscountUnapproved =>
      billDiscount != null &&
      (billDiscount!.authorisedByUid == null || billDiscount!.authorisedFor != basketKey);

  /// The question to `POST /pos/sales/quote`.
  Map<String, dynamic> quoteRequest(String sessionUid) => {
        'sessionUid': sessionUid,
        'customerId': customer?.id,
        'currency': currency,
        'lines': _requestLines,
        'billDiscount': ?_billDiscountJson,
      };

  /// How the basket's medicines are supplied (ERP ADR-0087).
  final Dispensing dispensing;

  /// The active lines of medicines that need a prescription.
  List<CartLine> get restrictedMedicines =>
      activeLines.where((l) => l.product.medicineClass.restricted).toList();

  /// Prescription (not controlled) medicines with no prescription named yet.
  List<CartLine> get medicinesWithoutPrescription => [
        for (final l in restrictedMedicines)
          if (l.product.medicineClass == MedicineClass.prescription &&
              !dispensing.links.containsKey(l.product.id))
            l
      ];

  List<CartLine> get controlledMedicines => [
        for (final l in restrictedMedicines)
          if (l.product.medicineClass == MedicineClass.controlled) l
      ];

  /// What an approval of [lines] covers: each medicine and how much of it.
  static String coverageOf(List<CartLine> lines) {
    final qty = <String, double>{};
    for (final l in lines) {
      qty.update(l.product.id, (q) => q + l.baseQuantity, ifAbsent: () => l.baseQuantity);
    }
    return (qty.entries.map((e) => '${e.key}:${e.value}').toList()..sort()).join(',');
  }

  /// The pharmacist's approval, while the basket is still what they saw.
  DispensingApproval? get validOverride {
    final o = dispensing.override;
    return o != null && o.covers == coverageOf(medicinesWithoutPrescription) ? o : null;
  }

  DispensingApproval? get validWitness {
    final w = dispensing.witness;
    return w != null && w.covers == coverageOf(controlledMedicines) ? w : null;
  }

  /// The `dispensing` part of the sale, or null when there is nothing to say.
  Map<String, dynamic>? get _dispensingJson {
    final d = dispensing;
    final reason = d.reason?.trim() ?? '';
    final lines = <Map<String, dynamic>>[];
    final seen = <String>{};
    for (final l in activeLines) {
      if (!seen.add(l.product.id)) continue;
      final link = d.links[l.product.id];
      if (link != null) {
        lines.add({'productId': l.product.id, 'prescriptionLineUid': link.lineUid});
      } else if (reason.isNotEmpty && l.product.medicineClass == MedicineClass.prescription) {
        lines.add({'productId': l.product.id, 'noPrescriptionReason': reason});
      }
    }
    final byReason = lines.any((l) => l.containsKey('noPrescriptionReason'));
    final witness = controlledMedicines.isEmpty ? null : validWitness?.uid;
    final collects = restrictedMedicines.isNotEmpty || lines.isNotEmpty;
    final name = collects ? d.collectedByName?.trim() ?? '' : '';
    final idNo = collects ? d.collectedByIdNo?.trim() ?? '' : '';
    if (lines.isEmpty && witness == null && name.isEmpty && idNo.isEmpty) return null;
    return {
      'lines': lines,
      if (byReason) 'authorisedByUid': ?validOverride?.uid,
      'witnessUid': ?witness,
      if (name.isNotEmpty) 'collectedByName': name,
      if (idNo.isNotEmpty) 'collectedByIdNo': idNo,
    };
  }

  List<CartLine> get activeLines => lines.where((l) => !l.voided).toList();
  bool get isEmpty => activeLines.isEmpty;
  int get lineCount => activeLines.length;

  double get itemCount =>
      activeLines.fold(0, (s, l) => s + l.quantity);

  double get previewSubtotal =>
      quote?.gross ?? activeLines.fold(0, (s, l) => s + l.previewGross);

  double get previewDiscount =>
      activeLines.fold(0, (s, l) => s + l.lineDiscountAmount);

  /// True if any active line carries an age restriction (drives the prompt).
  bool get hasRestricted =>
      activeLines.any((l) => l.product.restrictedKind.isRestricted);

  /// Active lines carrying a discount that no manager has approved (K7).
  ///
  /// Used only to decide whether offering an approval could plausibly help
  /// after the server refuses a sale — the threshold itself is the server's,
  /// and the till never guesses at it.
  List<CartLine> get linesNeedingDiscountApproval =>
      activeLines.where((l) => l.hasUnapprovedDiscount).toList();

  /// True when any active line has no preview price yet — so the on-screen total
  /// is indeterminate (the server will price it). Payment must not gate tender
  /// sufficiency on the preview when this holds.
  bool get hasUnpricedLine =>
      activeLines.any((l) => l.unitPricePreview == null);

  List<Map<String, dynamic>> get _requestLines => activeLines
      .map((l) => {
              'productId': l.product.id,
              'unitId': l.unit.id,
              'quantity': l.quantity,
              if (l.lineDiscountAmount > 0)
                'lineDiscountAmount': l.lineDiscountAmount,
              if (l.discountAuthorisedByUid != null)
                'discountAuthorisedByUid': l.discountAuthorisedByUid,
              'saleAmount': ?l.saleAmount,
              if (l.serialNumbers.isNotEmpty) 'serialNumbers': l.serialNumbers,
              if (l.batch != null)
                'batches': [
                  {
                    'lotNumber': l.batch!.lotNumber,
                    'quantity': roundMinor(l.baseQuantity, 6),
                  }
                ],
              'expiredAuthorisedByUid': ?l.expiredAuthorisedByUid,
            })
      .toList();

  /// Build the `PosSaleRequest` body. [tenders] omitted => server settles a
  /// single exact CASH payment (the legacy path).
  /// [capturedAt] is when this basket was keyed (K11). The server refuses a
  /// basket older than its configured limit rather than re-pricing a days-old
  /// sale into the current period; omitting it is inert, so an older backend is
  /// unaffected either way.
  Map<String, dynamic> buildRequest(
    String sessionUid, {
    List<PosTender>? tenders,
    double? tenderedAmount,
    bool ageVerified = false,
    String? notes,
    DateTime? capturedAt,
    bool onAccount = false,
    String? creditAuthorisedByUid,
  }) {
    final priced = quote != null && !quote!.local ? quote : null;
    return {
      'sessionUid': sessionUid,
      'customerId': customer?.id,
      'agentId': agent?.id,
      'currency': currency,
      'lines': _requestLines,
      // G-44: on account the tenders may be fewer than the total, or none at
      // all — sent explicitly, so the server never settles it as exact cash.
      if (onAccount)
        'tenders': (tenders ?? const <PosTender>[]).map((t) => t.toJson()).toList()
      else if (tenders != null && tenders.isNotEmpty)
        'tenders': tenders.map((t) => t.toJson()).toList(),
      'tenderedAmount': ?tenderedAmount,
      'ageVerified': ageVerified,
      if (onAccount) 'onAccount': true,
      'creditAuthorisedByUid': ?creditAuthorisedByUid,
      'notes': ?(notes ?? this.notes),
      if (capturedAt != null) 'capturedAt': capturedAt.toUtc().toIso8601String(),
      'dispensing': ?_dispensingJson,
      if (priced != null) ...{
        'offersVersion': kOffersVersion,
        'expectedTotal': priced.gross,
        'pricedAt': ?priced.pricedAt,
        'billDiscount': ?_billDiscountJson,
      },
    };
  }

  CartState copyWith({
    List<CartLine>? lines,
    Customer? customer,
    Agent? agent,
    String? currency,
    String? selectedId,
    bool clearSelected = false,
    String? notes,
    Dispensing? dispensing,
    BasketQuote? quote,
    String? quotedKey,
    BillDiscount? billDiscount,
    bool clearBillDiscount = false,
  }) =>
      CartState(
        lines: lines ?? this.lines,
        customer: customer ?? this.customer,
        agent: agent ?? this.agent,
        currency: currency ?? this.currency,
        selectedId: clearSelected ? null : (selectedId ?? this.selectedId),
        notes: notes ?? this.notes,
        dispensing: dispensing ?? this.dispensing,
        quote: quote ?? this.quote,
        quotedKey: quotedKey ?? this.quotedKey,
        billDiscount: clearBillDiscount ? null : (billDiscount ?? this.billDiscount),
      );

  CartState withoutQuote() => CartState(
        lines: [for (final l in lines) l.clone()..quoted = null],
        customer: customer,
        agent: agent,
        currency: currency,
        selectedId: selectedId,
        notes: notes,
        dispensing: dispensing,
        billDiscount: billDiscount,
      );
}

class CartController extends Notifier<CartState> {
  @override
  CartState build() => const CartState();

  /// A quote is for one basket only: the moment anything it depends on changes,
  /// it is gone, so no screen and no payment can use the old total.
  @override
  set state(CartState next) => super.state =
      next.quote != null && next.quotedKey != next.basketKey ? next.withoutQuote() : next;

  /// Puts [quote] on the basket it was asked for ([key]). False when it does not
  /// fit the basket on screen.
  bool applyQuote(BasketQuote quote, String key) {
    final lines = _copy;
    final active = lines.where((l) => !l.voided).toList();
    if (state.basketKey != key || quote.lines.length != active.length) return false;
    for (var i = 0; i < active.length; i++) {
      active[i].quoted = quote.lines[i];
    }
    state = state.copyWith(lines: lines, quote: quote, quotedKey: key);
    return true;
  }

  void dropQuote() {
    if (state.quote != null) state = state.withoutQuote();
  }

  void setBillDiscount(BillDiscount? d) =>
      state = state.copyWith(billDiscount: d, clearBillDiscount: d == null);

  /// A manager approved the bill discount for the basket as it is now.
  void approveBillDiscount(String uid) {
    final d = state.billDiscount;
    if (d != null) setBillDiscount(d.approvedBy(uid, state.basketKey));
  }

  /// The customer every new basket starts with — the company's walk-in
  /// customer, captured by [start]. Null when the company has none (the
  /// register then reads "Select customer").
  Customer? _defaultCustomer;

  /// Initialise the basket for a new shift with the resolved defaults.
  void start({Customer? customer, Agent? agent, required String currency}) {
    _defaultCustomer = customer;
    state = CartState(customer: customer, agent: agent, currency: currency);
  }

  List<CartLine> get _copy => state.lines.map((l) => l.clone()).toList();

  /// Add a product. For a non-embedded item the same product+unit merges into
  /// one line (qty += [quantity]); embedded weight/price always adds a fresh
  /// line. [fixedQuantity] (embedded weight) and [overridePrice] (embedded
  /// price) come from a scale-label decode.
  void addProduct(
    Product product,
    Unit unit, {
    double unitFactor = 1,
    double quantity = 1,
    double? unitPricePreview,
    double? fixedQuantity,
    double? overridePrice,
    double? saleAmount,
  }) {
    final lines = _copy;
    if (fixedQuantity == null && overridePrice == null && saleAmount == null) {
      final existing = lines.firstWhere(
        // A line sold by amount keeps its amount: a new scan starts its own line.
        (l) =>
            l.product.id == product.id &&
            l.unit.id == unit.id &&
            !l.voided &&
            l.saleAmount == null,
        orElse: () => CartLine(localId: '', product: product, unit: unit),
      );
      if (existing.localId.isNotEmpty) {
        existing.quantity += quantity;
        existing.expiredAuthorisedByUid = null;
        state = state.copyWith(lines: lines, selectedId: existing.localId);
        return;
      }
    }
    final line = CartLine(
      localId: _uuid.v4(),
      product: product,
      unit: unit,
      unitFactor: unitFactor,
      quantity: fixedQuantity ?? quantity,
      unitPricePreview: overridePrice ?? unitPricePreview,
      saleAmount: saleAmount,
    );
    lines.add(line);
    state = state.copyWith(lines: lines, selectedId: line.localId);
  }

  /// Switch a line to another of the product's sellable units (base ⇄ pack).
  ///
  /// Quantity is deliberately NOT rescaled: "2" with the unit changed to Carton
  /// means two cartons, which is what a cashier correcting a mis-picked unit
  /// expects. The stale price is cleared so the row shows "—" until the caller
  /// patches in the pack price — showing the per-piece price against a carton
  /// would misstate the total.
  ///
  /// If another active line already holds this product in the target unit the
  /// two merge, so the basket never shows the same product+unit twice.
  void setLineUnit(String localId, Unit unit, double factor) {
    final lines = _copy;
    final line = lines.where((l) => l.localId == localId).firstOrNull;
    if (line == null || line.unit.id == unit.id) return;

    // A line sold by amount keeps its amount in the new unit; the quantity
    // follows once that unit's price arrives. A whole-number unit cannot.
    if (line.saleAmount != null && !unit.sellsByAmount) {
      line.saleAmount = null;
      line.quantity = 1;
    }

    final twin = lines
        .where((l) =>
            l.localId != localId &&
            !l.voided &&
            l.saleAmount == null &&
            line.saleAmount == null &&
            l.product.id == line.product.id &&
            l.unit.id == unit.id)
        .firstOrNull;
    if (twin != null) {
      // Raw add, NOT a base-unit conversion. Consistent with the no-rescale rule
      // above: the cashier switching a "2" line to Carton is restating it as two
      // cartons, so the merge is 2 + the twin's cartons. Converting instead would
      // yield fractional cartons (2 pcs of 24 → 0.083), which no till can ring.
      twin.quantity += line.quantity;
      twin.serialNumbers = [...twin.serialNumbers, ...line.serialNumbers];
      if (twin.batch?.lotNumber != line.batch?.lotNumber) twin.batch = null;
      twin.expiredAuthorisedByUid = null;
      final mergedDiscount = twin.lineDiscountAmount + line.lineDiscountAmount;
      // The merged discount is one the manager never saw as a single figure, so
      // any approval on either half lapses. If it still needs one, the server
      // will say so and the cashier can ask once, for the real number.
      if (mergedDiscount != twin.lineDiscountAmount) {
        twin.discountAuthorisedByUid = null;
        twin.discountAuthorisedByName = null;
      }
      twin.lineDiscountAmount = mergedDiscount;
      lines.removeWhere((l) => l.localId == localId);
      state = state.copyWith(lines: lines, selectedId: twin.localId);
      return;
    }

    line.unit = unit;
    line.unitFactor = factor;
    line.expiredAuthorisedByUid = null;
    line.unitPricePreview = null;
    line.unitNetPrice = null;
    state = state.copyWith(lines: lines, selectedId: localId);
  }

  void _mutate(String localId, void Function(CartLine) fn) {
    final lines = _copy;
    final line = lines.where((l) => l.localId == localId).firstOrNull;
    if (line == null) return;
    fn(line);
    state = state.copyWith(lines: lines);
  }

  /// Sets a line's quantity (zero or less means 1). Returns why [qty] was
  /// refused — see [quantityProblem] — and leaves the line as it was; null when
  /// it was set.
  String? setQuantity(String localId, double qty) {
    final line = state.lines.where((l) => l.localId == localId).firstOrNull;
    if (line == null) return null;
    final q = qty <= 0 ? 1.0 : qty;
    final problem = quantityProblem(line.unit, q);
    if (problem != null) return problem;
    final base = q * line.unitFactor;
    if (line.product.needsSerials && base != base.roundToDouble()) {
      return L10n.ui.serialWholeOnly(line.product.name);
    }
    _mutate(localId, (l) {
      l.quantity = q;
      l.saleAmount = null;
      l.expiredAuthorisedByUid = null;
    });
    return null;
  }

  /// #487: sells the line for [amount] money instead of by quantity. Returns
  /// why it was refused, leaving the line as it was; null when it was set.
  /// A discount on the line is dropped: the amount is what the customer pays.
  String? setSaleAmount(String localId, double amount) {
    final line = state.lines.where((l) => l.localId == localId).firstOrNull;
    if (line == null) return null;
    if (amount <= 0) return L10n.ui.appCtlAmountZero;
    if (line.product.needsSerials) {
      return L10n.ui.serialNoAmount(line.product.name);
    }
    if (!line.unit.sellsByAmount) return L10n.ui.appCtlWholeNumbersOnly(line.unit.name);
    final q = quantityForAmount(
        amount, line.unitNetPrice, line.unitPricePreview, line.vatFraction);
    if (q == null) return L10n.ui.appCtlAmountNoPrice(line.product.name);
    if (q < 0.0001) return L10n.ui.appCtlAmountTooSmall(line.product.name);
    final problem = quantityProblem(line.unit, q);
    if (problem != null) return problem;
    _mutate(localId, (l) {
      l.saleAmount = amount;
      l.quantity = q;
      l.batch = null;
      l.expiredAuthorisedByUid = null;
      l.lineDiscountAmount = 0;
      l.discountAuthorisedByUid = null;
      l.discountAuthorisedByName = null;
    });
    return null;
  }

  /// The units of a tracked line, by IMEI / serial number (ERP ADR-0078).
  void setSerials(String localId, List<String> numbers) =>
      _mutate(localId, (l) => l.serialNumbers = List.unmodifiable(numbers));

  /// Sells the line from [batch], or from whichever the server picks when null.
  void setBatch(String localId, StockBatch? batch) => _mutate(localId, (l) {
        l.batch = batch;
        l.expiredAuthorisedByUid = null;
      });

  /// Attaches a manager's approval to sell the line from an expired batch.
  void setExpiredAuthorisation(String localId, String uid) =>
      _mutate(localId, (l) => l.expiredAuthorisedByUid = uid);

  /// The active line whose number [number] already is, ignoring [exceptLine].
  CartLine? lineWithSerial(String number, {String? exceptLine}) => state.activeLines
      .where((l) => l.localId != exceptLine && l.serialNumbers.contains(number))
      .firstOrNull;

  void addQuantity(String localId, double delta) => _mutate(localId, (l) {
        final q = l.quantity + delta;
        l.quantity = q < 1 ? 1 : (q > kMaxLineQuantity ? l.quantity : q);
        l.expiredAuthorisedByUid = null;
        l.saleAmount = null;
      });

  /// Sets a line discount, **dropping any manager approval attached to it**.
  ///
  /// An approval is for the discount the manager actually saw. Letting a 5%
  /// approval survive an edit to 60% would turn the control into a rubber
  /// stamp that only has to be obtained once.
  void setDiscount(String localId, double amount) => _mutate(localId, (l) {
        l.lineDiscountAmount = amount < 0 ? 0 : amount;
        // A discounted line is sold by quantity (the server refuses both).
        if (amount > 0) l.saleAmount = null;
        l.discountAuthorisedByUid = null;
        l.discountAuthorisedByName = null;
      });

  /// Attaches a manager's approval to a line's discount (K7). [uid] is the
  /// `authoriserUid` from a successful step-up; [name] is for display only.
  void setDiscountAuthorisation(String localId, String uid, String name) =>
      _mutate(localId, (l) {
        l.discountAuthorisedByUid = uid;
        l.discountAuthorisedByName = name;
      });

  /// Patch the preview unit price once the (async) price-list lookup returns.
  /// [price] is a GROSS per-unit figure (legacy shape, no net/VAT split).
  void setLinePrice(String localId, double? price) => _mutate(localId, (l) {
        l.unitPricePreview = price;
        l.unitNetPrice = null;
        l.applySaleAmount();
      });

  /// Patch a line with the SERVER's resolved unit price (POS-07 / PRD-01).
  ///
  /// [amount] is the price list's figure: NET when [vatInclusive] is false,
  /// GROSS when true. [vatFraction] is the product's VAT rate. A null [amount]
  /// means the server has no price for this line — it shows "—" and the
  /// payment step stops trusting the on-screen total.
  void setLinePricing(
    String localId, {
    required double? amount,
    required bool vatInclusive,
    required double vatFraction,
    required int minorUnits,
  }) =>
      _mutate(localId, (l) {
        l.minorUnits = minorUnits;
        l.vatFraction = vatFraction;
        if (amount == null) {
          l.unitPricePreview = null;
          l.unitNetPrice = null;
        } else if (vatInclusive) {
          l.unitPricePreview = amount;
          l.unitNetPrice = null;
        } else {
          l.unitNetPrice = amount;
          l.unitPricePreview = amount * (1 + vatFraction);
        }
        l.applySaleAmount();
      });

  void toggleVoid(String localId) {
    _mutate(localId, (l) => l.voided = !l.voided);
    // If the selected line was just voided, drop the selection so the numpad
    // cannot silently edit a struck-through line that is excluded from the sale.
    final line = state.lines.where((l) => l.localId == localId).firstOrNull;
    if (state.selectedId == localId && (line?.voided ?? false)) {
      state = state.copyWith(clearSelected: true);
    }
    _pruneDispensing();
  }

  void removeLine(String localId) {
    final lines = _copy..removeWhere((l) => l.localId == localId);
    state = state.copyWith(
        lines: lines,
        clearSelected: state.selectedId == localId);
    _pruneDispensing();
  }

  void select(String localId) => state = state.copyWith(selectedId: localId);

  void setCustomer(Customer c) => state = state.copyWith(customer: c);

  /// Back to the default (walk-in) customer — the only customer an offline
  /// sale may have (ERP ADR-0068). The caller re-prices the basket.
  void resetCustomer() {
    final c = _defaultCustomer;
    if (c != null) state = state.copyWith(customer: c);
  }
  void setAgent(Agent a) => state = state.copyWith(agent: a);
  void setCurrency(String c) => state = state.copyWith(currency: c);
  void setNotes(String? n) =>
      state = CartState(
        lines: state.lines,
        customer: state.customer,
        agent: state.agent,
        currency: state.currency,
        selectedId: state.selectedId,
        notes: n,
        dispensing: state.dispensing,
        quote: state.quote,
        quotedKey: state.quotedKey,
        billDiscount: state.billDiscount,
      );

  void setDispensing(Dispensing d) => state = state.copyWith(dispensing: d);

  /// A medicine that left the basket takes its prescription with it, and an
  /// empty basket forgets the lot: the next customer is someone else.
  void _pruneDispensing() {
    final d = state.dispensing;
    if (state.isEmpty) {
      state = state.copyWith(dispensing: const Dispensing(), clearBillDiscount: true);
      return;
    }
    final here = {for (final l in state.activeLines) l.product.id};
    if (d.links.keys.every(here.contains)) return;
    state = state.copyWith(
        dispensing: d.copyWith(links: {
      for (final e in d.links.entries)
        if (here.contains(e.key)) e.key: e.value
    }));
  }

  /// Empties the basket for the next sale.
  ///
  /// POS-15: the customer goes back to the default (walk-in). Keeping the last
  /// sale's named customer booked every following anonymous sale to them.
  void clearLines() => state = CartState(
        customer: _defaultCustomer,
        agent: state.agent,
        currency: state.currency,
      );
}

final cartProvider =
    NotifierProvider<CartController, CartState>(CartController.new);
