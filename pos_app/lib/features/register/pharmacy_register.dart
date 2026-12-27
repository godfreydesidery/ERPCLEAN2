import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/barcode.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/catalog.dart';
import '../../models/pharmacy.dart';
import '../../offline/offline_controller.dart';
import '../../state/app_controller.dart';
import '../../state/basket_pricer.dart';
import '../../state/cart_controller.dart';
import '../../state/catalog_cache.dart';
import '../../state/pharmacy_policy.dart';
import '../../state/providers.dart';
import '../../state/scan_lookup.dart';
import '../../state/stock_cache.dart';
import '../../widgets/basket_list.dart';
import '../../widgets/register_keys.dart';
import '../../widgets/ui.dart';
import '../payment/payment_sheet.dart';
import '../pharmacy/dispensing.dart';
import '../pharmacy/medicine_widgets.dart';
import '../pharmacy/prescription_dialog.dart';
import 'pickers.dart';
import 'batch_entry.dart';
import 'offer_widgets.dart';
import 'quantity_dialog.dart';
import 'serial_entry.dart';
import '../../state/price_cache.dart';
import '../restaurant/sold_out.dart';
import 'variant_picker.dart';

/// Pharmacy register: a dispensing line table with an Rx/patient header. Shares
/// the payment/receipt/session spine. Patients and prescriptions are records on
/// the server (ERP ADR-0087): nothing about them goes into the sale notes.
class PharmacyRegister extends ConsumerStatefulWidget {
  const PharmacyRegister({super.key});
  @override
  ConsumerState<PharmacyRegister> createState() => _PharmacyRegisterState();
}

class _PharmacyRegisterState extends ConsumerState<PharmacyRegister> {
  final _search = TextEditingController();
  final _searchFocus = FocusNode();

  /// On Android the search box takes the scanner without the system keyboard,
  /// which would otherwise pop up over the lines after every item; a tap on the
  /// box brings it up for typing.
  static final bool _android = defaultTargetPlatform == TargetPlatform.android;
  bool _typing = false;

  void _refocusSearch() {
    if (_android && _typing && mounted) {
      setState(() => _typing = false);
      SystemChannels.textInput.invokeMethod<void>('TextInput.hide');
    }
    _searchFocus.requestFocus();
  }

  void _typeInSearch() {
    if (!_android || _typing) return;
    setState(() => _typing = true);
    WidgetsBinding.instance.addPostFrameCallback(
        (_) => SystemChannels.textInput.invokeMethod<void>('TextInput.show'));
  }

  /// The company's prescription rule; null until read, and on an older server.
  PharmacyPolicy? _policy;

  Catalogue get _cache => ref.read(catalogProvider);
  StockCache get _stock => ref.read(stockCacheProvider);
  String get _companyId => ref.read(appControllerProvider).context!.companyId;

  /// Best-effort branch on-hand refresh so a dispensed line can warn when the
  /// drug is short before checkout (repaints when it lands).
  void _refreshStock(String q) {
    _stock.refreshFor(q).then((_) {
      if (mounted) setState(() {});
    });
  }

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() {
    // No catalogue preload — products/prices are fetched fresh per action so the
    // till never shows stale data.
    _refocusSearch();
    ref.read(pharmacyPolicyProvider).read().then((p) {
      if (mounted) setState(() => _policy = p);
    });
  }

  @override
  void dispose() {
    _search.dispose();
    _searchFocus.dispose();
    super.dispose();
  }

  /// Add a line. [saleUnit] overrides the product's base unit — used when a
  /// scanned pack barcode names its own unit (a box rather than a strip).
  void _add(Product p,
      {double? fixedQty, double? overridePrice, double? labelAmount, SaleUnit? saleUnit,
      ScanHit? scanned,
      String? serial}) {
    if (p.needsSerials && ref.read(offlineControllerProvider).offline) {
      showToast(context, context.l10n.serialNotOffline(p.name));
      return;
    }
    if (stoppedBySoldOut(context, ref, p)) return;
    final app = ref.read(appControllerProvider);
    final base = app.unitsByUid[p.baseUnitUid];
    final chosen = saleUnit ?? (base == null ? null : SaleUnit(base, 1));
    if (chosen == null) {
      showToast(context, context.l10n.pharmNoUsableUnit(p.name));
      return;
    }
    if (labelAmount != null) {
      final problem = priceLabelProblem(p, chosen.unit, labelAmount);
      if (problem != null) {
        showToast(context, problem);
        return;
      }
    }
    final cart = ref.read(cartProvider.notifier);
    cart.addProduct(p, chosen.unit,
        unitFactor: chosen.factor,
        fixedQuantity: fixedQty,
        overridePrice: overridePrice,
        saleAmount: labelAmount);
    final id = ref.read(cartProvider).selectedId;
    // A one-trip scan (G-54) already carries the price and the stock.
    final quick = ref.read(scanLookupProvider);
    if (overridePrice == null && id != null) {
      if (scanned == null || !quick.applyPrice(id, scanned)) _priceLine(id, p, chosen);
    }
    if (scanned != null && quick.applyStock(scanned)) setState(() {});
    if (p.needsSerials && id != null) _askSerials(id, serial);
  }

  /// ERP ADR-0078: a tracked item is rung with its IMEI / serial number.
  Future<void> _askSerials(String lineId, String? serial) async {
    CartLine? line() => ref
        .read(cartProvider)
        .activeLines
        .where((l) => l.localId == lineId)
        .firstOrNull;
    if (serial != null) {
      ref.read(cartProvider.notifier)
          .setSerials(lineId, [...?line()?.serialNumbers, serial]);
    }
    if (line()?.serialsMissing ?? false) await editLineSerials(context, ref, lineId);
    if (mounted) _refocusSearch();
  }

  /// Patch a line's preview price for the unit it is being sold in — an explicit
  /// pack price where one is set, otherwise `base × factor`. Same resolution
  /// order as the server, so the preview matches the authoritative price.
  void _priceLine(String lineId, Product p, SaleUnit unit) {
    // Priced by the SERVER for the basket's customer and currency (PRD-01),
    // so an account customer's own price shows before payment, not after.
    ref.read(basketPricerProvider).price(lineIds: [lineId]).then((_) {
      if (mounted) setState(() {});
    });
  }

  /// Open the unit picker for a line and apply the choice.
  Future<void> _pickUnit(CartLine line) async {
    final app = ref.read(appControllerProvider);
    final units = await _cache.sellableUnits(line.product, app.unitsByUid);
    if (!mounted) return;
    if (units.length < 2) {
      showToast(context, context.l10n.regOnlySoldIn(line.product.name, line.unit.name));
      return;
    }
    final picked = await showUnitPicker(context,
        productName: line.product.name,
        units: units,
        currentUnitId: line.unit.id);
    if (picked == null || !mounted) return;
    ref
        .read(cartProvider.notifier)
        .setLineUnit(line.localId, picked.unit, picked.factor);
    // setLineUnit may have merged this line into an existing one — re-price the
    // line that now holds the selection.
    final id = ref.read(cartProvider).selectedId;
    if (id != null) _priceLine(id, line.product, picked);
  }

  /// Resolves [v] through the barcode lookup and adds what it names (fetched
  /// fresh by uid — no local catalogue).
  ///
  /// `handled` is true when the input was dealt with here: added, refused with
  /// a message, or the till could not reach the server (POS-17: never fall
  /// through to "No match" when offline). On a 404 `refusal` carries the
  /// server's own words when it gave any ("not sold at this branch", ERP
  /// ADR-0073), for when the branch-menu search finds nothing either.
  /// Set when the last scan was answered in one trip with the branch stock,
  /// so [_onSearch] does not read stock for it again.
  bool _scanCarriedStock = false;

  Future<({bool handled, String? refusal})> _addByBarcode(String v) async {
    try {
      // One round trip when the server offers it (G-54); null = the calls
      // below.
      final quick = await ref.read(scanLookupProvider).lookup(_companyId, v);
      if (!mounted) return (handled: true, refusal: null);
      final hit = quick?.hit;
      if (quick != null && hit == null) return (handled: false, refusal: quick.refusal);
      if (hit != null) {
        _add(hit.product,
            fixedQty: hit.derivedQuantity,
            labelAmount: hit.labelAmount,
            saleUnit: hit.unit,
            scanned: hit);
        _scanCarriedStock = hit.stock != null;
        _reset();
        return (handled: true, refusal: null);
      }
      final bc = await ref.read(catalogServiceProvider).lookupBarcode(_companyId, v);
      if (!mounted) return (handled: true, refusal: null);
      final p = await _cache.productByUid(bc.productUid);
      if (!mounted) return (handled: true, refusal: null);
      if (p == null) return (handled: false, refusal: null);
      // A barcode may address a pack (a box) rather than the base unit.
      // Honour it when it is a configured unit for this product.
      SaleUnit? scanned;
      final uomId = bc.uomId;
      if (uomId != null) {
        scanned = await _cache.sellableUnitById(
            p, uomId, ref.read(appControllerProvider).unitsByUid);
        if (!mounted) return (handled: true, refusal: null);
      }
      _add(p, fixedQty: bc.derivedQuantity, labelAmount: bc.labelAmount, saleUnit: scanned);
      _reset();
      return (handled: true, refusal: null);
    } on ApiException catch (e) {
      if (e.isUnreachable) {
        if (mounted) showToast(context, ApiException.unreachableMessage);
        return (handled: true, refusal: null);
      }
      if (!e.isNotFound && mounted) showToast(context, e.message);
      return (
        handled: false,
        refusal: e.isNotFound && e.errors.isNotEmpty ? e.message : null,
      );
    }
  }

  Future<void> _onSearch(String raw) async {
    final v = raw.trim();
    if (v.isEmpty) return;
    // A scan answered in one trip brings its own stock (G-54); anything else
    // reads stock for what was typed, as before.
    if (!looksLikeBarcode(v)) _refreshStock(v);
    // Barcode lookup only for actual scans; a typed drug name always 404s here.
    // The product is fetched fresh by uid (no local catalogue). A refused scan's
    // own words ("not sold at this branch", ERP ADR-0073) are kept for when the
    // branch-menu search below finds nothing either.
    String? scanRefusal;
    if (looksLikeBarcode(v)) {
      _scanCarriedStock = false;
      final found = await _addByBarcode(v);
      if (!mounted) return;
      if (!_scanCarriedStock) _refreshStock(v);
      if (found.refusal != null) scanRefusal = found.refusal;
      if (found.handled) return;
    }
    // Fresh server search — an exact product-code match wins, then a lone match.
    List<Product> hits;
    try {
      hits = await ref
          .read(catalogServiceProvider)
          .searchMedicines(_companyId, q: v, size: 30);
    } on ApiException catch (e) {
      if (mounted) {
        showToast(context,
            e.isUnreachable ? ApiException.unreachableMessage : e.message);
      }
      return;
    } catch (_) {
      hits = const [];
    }
    if (!mounted) return;
    Product? exact;
    for (final p in hits) {
      if (p.code.toLowerCase() == v.toLowerCase()) {
        exact = p;
        break;
      }
    }
    // POS-G27: an alphanumeric or short code that is not a product code may be
    // a box label — ask the barcode lookup before the name matches, so the
    // label's pack unit is kept.
    if (exact == null && mayBeBarcode(v)) {
      final found = await _addByBarcode(v);
      if (found.refusal != null) scanRefusal = found.refusal;
      if (!mounted || found.handled) return;
    }
    // Several medicines match, or it was found by generic name: the dispenser
    // chooses, Enter never does. Adding the first of them hands out the wrong one.
    final several = hits.length > 1 && collapseVariants(hits, v).rows.length > 1;
    if (exact == null && (several || medicinesNeedChoice(hits, v))) {
      final chosen = await _chooseMedicine(v, hits);
      if (!mounted) return;
      if (chosen == null) {
        _refocusSearch();
        return;
      }
      _add(chosen);
      _reset();
      return;
    }
    final pick = exact ?? (hits.isNotEmpty ? hits.first : null);
    if (pick != null) {
      // Several strengths or sizes of one medicine: ask which, never guess.
      final group = collapseVariants(hits, v).groups;
      final chosen = group.contains(pick.uid) ? await _chooseVariant(pick, hits) : pick;
      if (!mounted) return;
      if (chosen == null) {
        _refocusSearch();
        return;
      }
      _add(chosen);
      _reset();
    } else {
      final unit = await findBySerial(ref, v);
      if (!mounted) return;
      if (unit.product != null) {
        _add(unit.product!, serial: normaliseSerial(v));
        _reset();
        return;
      }
      showToast(context, unit.message ?? scanRefusal ?? context.l10n.regNoMatch(v));
    }
  }

  Future<Product?> _chooseMedicine(String query, List<Product> found) {
    final cart = ref.read(cartProvider);
    return showMedicineList(context,
        query: query,
        medicines: found,
        loading: Future.wait<void>([
          _stock.refreshFor(query).then((_) => refreshMedicineStock(_stock, found)),
          ref.read(priceCacheProvider).refreshFor(found.map((x) => x.uid),
              customerUid: cart.customer?.uid, currency: cart.currency),
        ]),
        hint: (p) => PriceAndStock(
            price: _priceOf(p),
            stock: _stock.levelForProduct(p.id)?.sellable,
            unitName: p.baseUnitName));
  }

  double? _priceOf(Product p) {
    final price = ref.read(priceCacheProvider).priceFor(p.uid);
    return price != null && price.isResolved
        ? ref
            .read(appControllerProvider)
            .grossUnitPrice(price.amount!, p.vatStatus, vatInclusive: price.vatInclusive)
        : null;
  }

  Future<Product?> _chooseVariant(Product p, List<Product> found) {
    final cart = ref.read(cartProvider);
    final prices = ref.read(priceCacheProvider);
    final name = p.variantGroupName ?? p.name;
    return chooseVariantOf(context, ref.read(catalogServiceProvider),
        companyId: _companyId,
        p: p,
        found: found,
        load: (all) => Future.wait<void>([
              _stock.refreshFor(name),
              prices.refreshFor(all.map((x) => x.uid),
                  customerUid: cart.customer?.uid, currency: cart.currency),
            ]),
        hint: (v) {
          final price = prices.priceFor(v.uid);
          final onHand = _stock.levelForProduct(v.id)?.sellable;
          return Column(
            mainAxisAlignment: MainAxisAlignment.center,
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              if (price != null && price.isResolved)
                Text(
                    formatAmount(ref.read(appControllerProvider).grossUnitPrice(
                        price.amount!, v.vatStatus,
                        vatInclusive: price.vatInclusive)),
                    style: numStyle(size: 12.5, weight: FontWeight.w700)),
              if (onHand != null)
                Text(
                    onHand <= 0
                        ? context.l10n.regOutOfStock
                        : context.l10n.regQtyInStock(
                            formatAmount(onHand, decimals: onHand % 1 == 0 ? 0 : 2)),
                    style: TextStyle(
                        fontSize: 11,
                        color: onHand <= 0 ? AppColors.danger : AppColors.ink3)),
            ],
          );
        });
  }

  void _reset() {
    _search.clear();
    _refocusSearch();
  }

  /// Small red tag on a dispensed line when the branch on-hand is known and
  /// below the quantity being dispensed — a heads-up before checkout rather than
  /// a rejection at Pay. Silent when stock is unknown or sufficient.
  Widget _shortStockTag(CartLine line) {
    final oh = _stock.levelForProduct(line.product.id)?.sellable;
    // On-hand is in BASE units, so a pack line is checked against its base
    // equivalent (2 boxes of 20 needs 40), not the pack count.
    if (oh == null || oh >= line.baseQuantity) return const SizedBox.shrink();
    final base = line.unitFactor == 1 ? '' : ' ${line.product.baseUnitCode ?? ''}';
    final label = oh <= 0
        ? context.l10n.regOutOfStockTag
        : context.l10n.regOnlyLeft('${formatAmount(oh, decimals: oh % 1 == 0 ? 0 : 2)}$base');
    return Padding(
      padding: const EdgeInsets.only(left: 6),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
        decoration: BoxDecoration(
          color: AppColors.dangerSoft,
          borderRadius: AppRadii.brPill,
          border: Border.all(color: const Color(0xFFFCA5A5)),
        ),
        child: Text(label,
            style: const TextStyle(
                fontSize: 10,
                fontWeight: FontWeight.w700,
                color: AppColors.danger)),
      ),
    );
  }

  /// True while the payment sheet is open, so a second Pay (F12 pressed twice
  /// before the sheet takes the focus) cannot open another.
  bool _paying = false;

  Future<void> _pay() async {
    if (_paying) return;
    if (ref.read(cartProvider).isEmpty) {
      showToast(context, context.l10n.regAddItemFirst);
      return;
    }
    _paying = true;
    try {
      await openPaymentSheet(context, ref);
    } finally {
      _paying = false;
    }
    if (mounted) _refocusSearch();
  }

  /// POS-G21: F2 finds the search box, F12 pays (see [RegisterKeys]).
  @override
  Widget build(BuildContext context) {
    return CallbackShortcuts(
      bindings: {
        RegisterKeys.search: _refocusSearch,
        RegisterKeys.pay: _pay,
      },
      child: _layout(),
    );
  }

  Widget _layout() {
    return LayoutBuilder(builder: (context, box) {
      // A phone or a tablet in portrait: the totals and PAY sit under the lines.
      // A phone held sideways: the totals beside the lines, not on top of them.
      if (box.maxWidth < 860 && box.maxHeight < 520) {
        return Row(
          children: [
            Expanded(child: _main()),
            Container(
              width: 280,
              decoration: const BoxDecoration(
                  border: Border(left: BorderSide(color: AppColors.line))),
              child: SingleChildScrollView(child: _totals()),
            ),
          ],
        );
      }
      if (box.maxWidth < 860) {
        return Column(
          children: [
            Expanded(child: _main(narrow: true)),
            Container(
              decoration: const BoxDecoration(
                  border: Border(top: BorderSide(color: AppColors.line))),
              child: _totals(),
            ),
          ],
        );
      }
      return Row(
        children: [
          Expanded(child: _main()),
          SizedBox(width: box.maxWidth >= 1180 ? 360 : 300, child: _side()),
        ],
      );
    });
  }

  Widget _main({bool narrow = false}) {
    return Padding(
      padding: EdgeInsets.all(narrow ? 10 : 16),
      child: Column(
        children: [
          _rxBar(narrow: narrow),
          const SizedBox(height: 12),
          Container(
            decoration: BoxDecoration(
              color: AppColors.panel,
              borderRadius: AppRadii.brLg,
              border: Border.all(color: AppColors.line2),
            ),
            padding: const EdgeInsets.only(left: 14, right: 4),
            child: Row(
              children: [
                const Icon(Icons.qr_code_scanner, color: AppColors.ink3, size: 20),
                const SizedBox(width: 10),
                Expanded(
                  child: TextField(
                    controller: _search,
                    focusNode: _searchFocus,
                    keyboardType: _android && !_typing ? TextInputType.none : null,
                    onTap: _typeInSearch,
                    decoration: InputDecoration(
                      border: InputBorder.none,
                      enabledBorder: InputBorder.none,
                      focusedBorder: InputBorder.none,
                      filled: false,
                      hintText: RegisterKeys.showHints
                          ? context.l10n.pharmSearchHintKeys
                          : context.l10n.pharmSearchHint,
                      contentPadding: const EdgeInsets.symmetric(vertical: 14),
                    ),
                    onSubmitted: _onSearch,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          Expanded(child: _lineTable(narrow: narrow)),
        ],
      ),
    );
  }

  Future<void> _openPrescription() async {
    if (ref.read(offlineControllerProvider).offline) {
      await typeOfflinePrescription(context, ref, required: false);
    } else {
      await openPrescription(context, ref);
    }
    if (mounted) _refocusSearch();
  }

  Future<void> _openEqual(CartLine line) async {
    await chooseEqualMedicine(context, ref, line);
    if (mounted) _refocusSearch();
  }

  /// Beside a medicine's unit: its class, its prescription, and the equal medicines.
  List<Widget> _medicineTags(CartLine l) {
    final m = l.product.medicine;
    if (l.voided || m == null) return const [];
    final link = ref.watch(cartProvider).dispensing.links[l.product.id];
    final hasEqual = (m.genericName ?? '').trim().isNotEmpty;
    if (!m.medicineClass.restricted && !hasEqual && link == null) return const [];
    return [
      MedicineBadge(m.medicineClass),
      if (link != null)
        Text(context.l10n.pharmRxLinked(link.number ?? '✓'),
            style: const TextStyle(
                fontSize: 11.5, fontWeight: FontWeight.w700, color: AppColors.payD)),
      if (hasEqual)
        InkWell(
          key: Key('equal-of-${l.product.uid}'),
          onTap: () => _openEqual(l),
          child: _link(Text(context.l10n.pharmEqualTitle,
              style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w600,
                  color: AppColors.brand,
                  decoration: TextDecoration.underline))),
        ),
    ];
  }

  /// Room for a finger around a small text link.
  Widget _link(Widget child) => ConstrainedBox(
        constraints: const BoxConstraints(minHeight: 40),
        child: Center(widthFactor: 1, heightFactor: 1, child: child),
      );

  Widget _rxBar({bool narrow = false}) {
    final cart = ref.watch(cartProvider);
    final patient = InkWell(
              borderRadius: AppRadii.brSm,
              onTap: () => showCustomerPicker(context, ref),
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                decoration: BoxDecoration(
                    color: AppColors.panel2,
                    borderRadius: AppRadii.brSm,
                    border: Border.all(color: AppColors.line)),
                child: Row(
                  children: [
                    const Icon(Icons.person_outline,
                        size: 18, color: AppColors.brand),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(context.l10n.pharmCustomer,
                              style: const TextStyle(fontSize: 11, color: AppColors.ink3)),
                          Text(
                              cart.customer == null
                                  ? context.l10n.regSelectCustomer
                                  : cart.customer!.isWalkIn
                                      ? context.l10n.regWalkIn
                                      : cart.customer!.displayName,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontWeight: FontWeight.w600)),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            );
    final offline = ref.watch(offlineControllerProvider.select((o) => o.offline));
    // Nothing about prescriptions on an older server.
    final rx = _policy != null && (offline || mayUsePrescriptions(ref));
    final link = cart.dispensing.links.values.firstOrNull;
    final button = OrbixButton(
        key: const Key('pharm-prescription'),
        label: link?.number == null
            ? context.l10n.pharmPrescription
            : context.l10n.pharmRxLinked(link!.number!),
        icon: Icons.description_outlined,
        kind: BtnKind.ghost,
        block: narrow,
        onPressed: _openPrescription);
    return Container(
      padding: EdgeInsets.all(narrow ? 10 : 12),
      decoration: BoxDecoration(
        color: AppColors.panel,
        borderRadius: AppRadii.brLg,
        border: Border.all(color: AppColors.line),
      ),
      child: narrow
          ? Column(children: [
              patient,
              if (rx) ...[const SizedBox(height: 8), button],
            ])
          : Row(children: [
              Expanded(child: patient),
              if (rx) ...[const SizedBox(width: 10), button],
            ]),
    );
  }

  Widget _lineTable({bool narrow = false}) {
    final cart = ref.watch(cartProvider);
    final ctrl = ref.read(cartProvider.notifier);
    if (cart.lines.isEmpty) {
      return _empty(context.l10n.pharmEmpty);
    }
    return Container(
      decoration: BoxDecoration(
          color: AppColors.panel, border: Border.all(color: AppColors.line)),
      child: BasketList(
        lines: cart.lines,
        divider: AppColors.line,
        itemBuilder: (i) {
          final l = cart.lines[i];
          final what = Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              // The tags go under the name when there is no room beside it.
              Wrap(
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(l.product.name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontWeight: FontWeight.w600)),
                  if (l.product.restrictedKind.isRestricted)
                    const Padding(
                      padding: EdgeInsets.only(left: 6),
                      child: Icon(Icons.warning_amber,
                          size: 14, color: AppColors.warn),
                    ),
                  if (!l.voided) _shortStockTag(l), if (!l.voided) SerialTag(l),
                ],
              ),
              // The unit shown is the LINE's unit, not the product's
              // base unit — a box line must not read as a strip. Tap to
              // switch between the base unit and any configured pack.
              Wrap(
                spacing: 14,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  InkWell(
                    key: Key('unit-${l.localId}'),
                    onTap: l.voided ? null : () => _pickUnit(l),
                    child: _link(Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Flexible(
                          child: Text('${l.product.code}  ·  ${l.unit.name}',
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                  fontSize: 12,
                                  fontWeight: l.unitFactor == 1
                                      ? FontWeight.w400
                                      : FontWeight.w700,
                                  color: l.unitFactor == 1
                                      ? AppColors.ink3
                                      : AppColors.brand)),
                        ),
                        const Icon(Icons.arrow_drop_down,
                            size: 14, color: AppColors.ink3),
                      ],
                    )),
                  ),
                  ..._medicineTags(l),
                ],
              ),
            ],
          );
          final amount = NumText(formatAmount(l.previewGross),
              style: numStyle(weight: FontWeight.w700));
          final remove = IconButton(
            onPressed: () => ctrl.removeLine(l.localId),
            icon: const Icon(Icons.close, size: 16, color: AppColors.ink3),
          );
          // A phone has no room for the name beside keys a finger can hit.
          final phone = narrow && MediaQuery.sizeOf(context).width < 600;
          return Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
            child: BatchLine(
              line: l,
              child: phone
                  ? Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        what,
                        Row(children: [
                          _qtyStepper(l, ctrl),
                          const SizedBox(width: 8),
                          Expanded(child: amount),
                          remove,
                        ]),
                      ],
                    )
                  : Row(children: [
                      Expanded(child: what),
                      _qtyStepper(l, ctrl),
                      SizedBox(width: narrow ? 84 : 108, child: amount),
                      remove,
                    ]),
            ),
          );
        },
      ),
    );
  }

  Widget _qtyStepper(CartLine l, CartController ctrl) {
    return Row(
      children: [
        _qbtn(Icons.remove, () => ctrl.addQuantity(l.localId, -1)),
        // The number itself opens a box: 21 tablets is not 20 taps.
        InkWell(
          key: Key('qty-${l.localId}'),
          borderRadius: AppRadii.brSm,
          onTap: l.voided ? null : () => _editQuantity(l),
          child: Container(
            width: 44,
            height: 40,
            alignment: Alignment.center,
            child: FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(formatAmount(l.shownQuantity, decimals: l.unit.fractional ? 2 : 0),
                  style: numStyle(weight: FontWeight.w700)
                      .copyWith(decoration: l.voided ? null : TextDecoration.underline)),
            ),
          ),
        ),
        _qbtn(Icons.add, () => ctrl.addQuantity(l.localId, 1)),
      ],
    );
  }

  Future<void> _editQuantity(CartLine l) async {
    final set = await editLineQuantity(context, l);
    if (!mounted) return;
    // A tracked item then needs a number for each unit.
    if (set && l.product.needsSerials) return _askSerials(l.localId, null);
    _refocusSearch();
  }

  Widget _qbtn(IconData i, VoidCallback onTap) => InkWell(
        borderRadius: AppRadii.brSm,
        onTap: onTap,
        child: Container(
          width: 40,
          height: 40,
          alignment: Alignment.center,
          decoration: BoxDecoration(
              borderRadius: AppRadii.brSm,
              border: Border.all(color: AppColors.line2)),
          child: Icon(i, size: 18, color: AppColors.ink2),
        ),
      );

  Widget _side() {
    return Container(
      decoration: const BoxDecoration(
          color: AppColors.panel,
          border: Border(left: BorderSide(color: AppColors.line))),
      child: Column(
        children: [
          const Spacer(),
          _totals(),
        ],
      ),
    );
  }

  Widget _totals() {
    final cart = ref.watch(cartProvider);
    return Container(
            width: double.infinity,
            padding: const EdgeInsets.all(16),
            color: AppColors.panel2,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                _totalRow(context.l10n.pharmItems, cart.itemCount.toStringAsFixed(0)),
                _totalRow(context.l10n.pharmLines, '${cart.lineCount}'),
                const Divider(),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(context.l10n.regTotalCurrency(cart.currency),
                        style: const TextStyle(
                            fontWeight: FontWeight.w800, fontSize: 18)),
                    const SizedBox(width: 8),
                    Flexible(
                      child: NumText(formatAmount(cart.previewSubtotal),
                          style: numStyle(size: 20, weight: FontWeight.w800)),
                    ),
                  ],
                ),
                const SizedBox(height: 4),
                Text(context.l10n.regPreviewNote,
                    style: const TextStyle(fontSize: 11, color: AppColors.ink3)),
                const SizedBox(height: 14),
                const OfferSummary(),
                SizedBox(
                  width: double.infinity,
                  child: PayButton(
                    label: RegisterKeys.showHints ? context.l10n.regPayKey : context.l10n.regPay,
                    amount: formatAmount(cart.previewSubtotal),
                    onPressed: cart.isEmpty ? null : _pay,
                  ),
                ),
              ],
            ),
          );
  }

  Widget _totalRow(String l, String v) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 3),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(l, style: const TextStyle(color: AppColors.ink2)),
            Text(v, style: numStyle(weight: FontWeight.w700)),
          ],
        ),
      );

  Widget _empty(String msg) => Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(Icons.medication_outlined, size: 42, color: AppColors.ink3),
            const SizedBox(height: 10),
            Text(msg, style: const TextStyle(color: AppColors.ink3)),
          ],
        ),
      );
}
