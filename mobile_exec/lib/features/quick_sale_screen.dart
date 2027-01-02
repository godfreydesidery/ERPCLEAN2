import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../services/operations_service.dart';
import '../services/quick_sale_service.dart';
import '../services/receipt_printer.dart';
import '../widgets/branch_picker.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';
import 'close_till_screen.dart';
import 'scan_screen.dart';
import 'serial_numbers.dart';

/// Refusals that ask for something only the till can record (ERP ADR-0087).
const kPrescriptionRefusals = {
  'PRESCRIPTION_REQUIRED',
  'CONTROLLED_PRESCRIPTION_REQUIRED',
  'WITNESS_REQUIRED',
};
const kPrescriptionAtTheTill =
    'A medicine in this basket needs a prescription or a second person. '
    'This phone cannot record that. Sell it at the till.';

/// Quick sale: a simple till on the phone (ERP ADR-0074).
///
/// Search or scan → tap to add → +/− → Charge → payment → receipt. Everything
/// else is a default: the walk-in customer, the company's currency, the
/// branch's own prices, the user's own phone till. The server creates that
/// till and opens its shift on the first sale, refuses when the Mobile POS
/// add-on is off, and posts the sale like any counter sale.
///
/// [home] is the attendant's layout: the app opens straight on this screen, so
/// its menu also carries the branch switch, the full app and sign out.
class QuickSaleScreen extends StatefulWidget {
  const QuickSaleScreen({
    super.key,
    this.home = false,
    this.onSignOut,
    this.onOpenFullApp,
  });

  final bool home;
  final VoidCallback? onSignOut;
  final VoidCallback? onOpenFullApp;

  @override
  State<QuickSaleScreen> createState() => _QuickSaleScreenState();
}

class _QuickSaleScreenState extends State<QuickSaleScreen> {
  QuickSaleService? _svc;

  MobileTillStatus? _status;
  Object? _loadError;
  bool _loading = true;

  Map<String, QsUnit> _units = const {};
  Map<String, double> _vat = const {};

  final List<QsLine> _lines = [];
  QsCustomer? _customer;

  final _search = TextEditingController();
  Timer? _debounce;
  List<QsProduct> _results = const [];
  bool _searching = false;
  String? _searchError;

  /// Prices for [_results], filled in after the rows show. An item that is not
  /// in here shows no price.
  Map<String, QsPrice> _prices = const {};
  int _priceSeq = 0;

  /// The user's own shift still open on another till: the server refuses a
  /// second one. Null when there is none or the app cannot tell.
  SessionRow? _elsewhere;

  /// Why the server refused to start a shift.
  String? _startRefusal;

  /// The key of a sale whose outcome is unknown (the connection dropped). The
  /// basket is locked until it is settled: sending it again under the same
  /// key can never charge twice.
  String? _pendingKey;
  bool _busy = false;

  /// The last definite refusal, and whether a supervisor's approval of the
  /// basket's discounts is what could fix it.
  String? _refusal;
  bool _offerApproval = false;

  /// The company uses offers and quantity prices: the server prices the whole
  /// basket, as it does for the till (ERP ADR-0086).
  bool _offersOn = false;
  QsQuote? _quote;
  Timer? _quoteDebounce;
  int _quoteSeq = 0;

  /// Why the basket could not be priced with offers.
  String? _quoteProblem;

  /// Points and vouchers are taken at the till only; the payment sheet says so.
  ({bool points, bool vouchers}) _tillOnly = (points: false, vouchers: false);

  bool Function(QsProduct) _tillOnlyMedicine = (_) => false;

  /// Rows of [_results] that stand for all colours and sizes of one item.
  Set<String> _groups = const {};

  /// The whole item list is open ("Show all items"). The basket is the main
  /// screen; item results show only while something is typed or this is on.
  bool _browsing = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_svc == null) {
      _svc = QuickSaleService(AppScope.of(context).session);
      _load();
    }
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _quoteDebounce?.cancel();
    _search.dispose();
    super.dispose();
  }

  QuickSaleService get svc => _svc!;

  String get _currency => _status?.currency ?? 'TZS';
  int get _minor => minorUnitsFor(_currency);

  String _money(num v) => '$_currency ${groupDigits(v, decimals: _minor)}';

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _loadError = null;
    });
    try {
      final status = await svc.status();
      if (status.ready && _units.isEmpty) {
        final r = await Future.wait([svc.units(), svc.vatRates()]);
        _units = r[0] as Map<String, QsUnit>;
        _vat = r[1] as Map<String, double>;
      }
      if (status.ready) {
        final r = await Future.wait<Object>([
          svc.usesOffers(),
          svc.tillOnlyPayments(),
          svc.tillOnlyMedicines(),
        ]);
        _offersOn = r[0] as bool;
        _tillOnly = r[1] as ({bool points, bool vouchers});
        _tillOnlyMedicine = r[2] as bool Function(QsProduct);
      }
      final elsewhere = status.canSell && !status.ready
          ? await _shiftElsewhere()
          : null;
      if (!mounted) return;
      setState(() {
        _status = status;
        _elsewhere = elsewhere;
        if (status.ready) _startRefusal = null;
        _customer ??= status.walkInCustomerId == null
            ? null
            : QsCustomer(
                id: status.walkInCustomerId!,
                uid: status.walkInCustomerUid ?? '',
                name: status.walkInCustomerName ?? 'Walk-in customer',
              );
        _loading = false;
      });
      if (status.ready && _lines.isEmpty && _search.text.isEmpty) {
        _runSearch('');
      }
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _loadError = e;
        _loading = false;
      });
    }
  }

  // ------------------------------------------------------------- the shift

  Future<SessionRow?> _shiftElsewhere() async {
    final scope = AppScope.of(context);
    if (!scope.session.can('POS.SESSION.VIEW')) return null;
    try {
      return await scope.operations.myOpenSession();
    } catch (_) {
      // Starting a shift still says why it is refused.
      return null;
    }
  }

  Future<void> _startSelling(double openingFloat) async {
    setState(() {
      _busy = true;
      _startRefusal = null;
    });
    try {
      await svc.openShift(openingFloat: openingFloat);
      _units = const {};
      await _load();
    } on ApiException catch (e) {
      // Kept on the screen: it names the till that is still open.
      if (mounted) setState(() => _startRefusal = e.message);
      await _load();
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _closeMyTill([String? otherShift]) async {
    final uid = otherShift ?? _status?.sessionUid;
    if (uid == null) return;
    final session = AppScope.of(context).session;
    if (!session.can('POS.SESSION.CLOSE')) {
      _toast('Ask your manager to close your till.', bad: true);
      return;
    }
    final operations = AppScope.of(context).operations;
    setState(() => _busy = true);
    try {
      final shift = await svc.shift(uid);
      final read = await operations.xRead(uid);
      if (!mounted) return;
      setState(() => _busy = false);
      await Navigator.of(context).push(
        MaterialPageRoute<void>(
          builder: (_) =>
              CloseTillScreen(session: shift, read: read, ownTill: true),
        ),
      );
      _startRefusal = null;
      if (mounted) await _load();
    } on ApiException catch (e) {
      _toast(
        e.isForbidden ? 'Ask your manager to close your till.' : e.message,
        bad: true,
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  // ------------------------------------------------------------- finding items

  void _onQuery(String q) {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 300), () => _runSearch(q));
    setState(() {
      if (q.trim().isNotEmpty) {
        _searching = true;
        _results = const [];
      }
    });
  }

  void _browse() {
    _search.clear();
    setState(() => _browsing = true);
    _runSearch('');
  }

  void _closeResults() {
    FocusScope.of(context).unfocus();
    _search.clear();
    setState(() => _browsing = false);
  }

  /// A tap on an item in the results. Typed search: add it, clear the box and
  /// go back to the basket (the line is at its top). Whole list: stay on it
  /// so more can be tapped, and say what was added.
  Future<void> _pick(QsProduct p) async {
    final typed = _search.text.trim().isNotEmpty;
    if (_groups.contains(p.uid)) {
      final chosen = await _chooseVariant(p);
      if (chosen == null || !mounted) return;
      p = chosen;
    }
    final ok = await _add(p);
    if (!ok || !mounted) return;
    if (typed) {
      _search.clear();
      setState(() {
        _results = const [];
        _browsing = false;
      });
    } else {
      ScaffoldMessenger.of(context).hideCurrentSnackBar();
      _toast('Added ${p.name}', duration: const Duration(milliseconds: 1200));
    }
  }

  /// Asks which colour or size of [p]'s group is being sold.
  Future<QsProduct?> _chooseVariant(QsProduct p) async {
    final scope = AppScope.of(context);
    setState(() => _busy = true);
    final List<QsProduct> variants;
    try {
      variants = await svc.variants(p.variantGroupUid!);
    } on ApiException catch (e) {
      _toast(e.message, bad: true);
      return null;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
    if (!mounted) return null;
    if (variants.isEmpty) {
      _toast('${p.variantGroupName ?? p.name} is not sold here.', bad: true);
      return null;
    }
    return showModalBottomSheet<QsProduct>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => VariantSheet(
        name: p.variantGroupName ?? p.name,
        variants: variants,
        money: _money,
        prices: svc.prices(
          [for (final v in variants) v.uid],
          customerUid: _customerUidForPricing,
          currency: _currency,
        ),
        stock: scope.session.can('STOCK.VIEW')
            ? scope.stock.onHandByCode(p.variantGroupName ?? p.name)
            : null,
      ),
    );
  }

  Future<void> _runSearch(String q) async {
    setState(() {
      _searching = true;
      _searchError = null;
    });
    try {
      final rows = await svc.products(search: q);
      if (!mounted || _search.text.trim() != q.trim()) return;
      final listed = collapseVariants(rows, q);
      setState(() {
        _results = listed.rows;
        _groups = listed.groups;
        _searching = false;
      });
      unawaited(_loadPrices());
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _searchError = e.message;
        _searching = false;
      });
    }
  }

  /// One price read for the rows on screen, asked exactly as [_add] asks when
  /// an item goes into the basket. The rows never wait for it, and when it
  /// fails they simply show no price.
  Future<void> _loadPrices() async {
    final seq = ++_priceSeq;
    if (_prices.isNotEmpty) setState(() => _prices = const {});
    final open = _browsing || _search.text.trim().isNotEmpty;
    if (!open || _results.isEmpty) return;
    try {
      final found = await svc.prices(
        [for (final p in _results) p.uid],
        customerUid: _customerUidForPricing,
        currency: _currency,
      );
      // A slow answer for an older search or customer is dropped.
      if (!mounted || seq != _priceSeq) return;
      setState(() => _prices = found);
    } catch (_) {
      // No price is better than a wrong one.
    }
  }

  /// "2 PCS + 1 CTN" of [p] already in the basket; null when there is none.
  String? _inBasket(QsProduct p) {
    final byUnit = <String, double>{};
    for (final l in _lines) {
      if (l.product.uid != p.uid) continue;
      byUnit[l.unitCode] = (byUnit[l.unitCode] ?? 0) + l.quantity;
    }
    if (byUnit.isEmpty) return null;
    return [
      for (final e in byUnit.entries) '${exactQty(e.value)} ${e.key}',
    ].join(' + ');
  }

  Future<void> _scan() async {
    if (_locked) return;
    final code = await scanBarcode(context);
    if (code == null || !mounted) return;
    await _addScanned(code);
  }

  /// A code typed into the search box and sent with the keyboard's Done key —
  /// what a Bluetooth barcode gun does — is treated as a scan.
  Future<void> _onSubmitted(String text) async {
    final t = text.trim();
    if (t.isEmpty || _locked) return;
    if (RegExp(r'^[0-9A-Za-z\-]{4,}$').hasMatch(t) &&
        !_results.any((p) => p.name.toLowerCase().contains(t.toLowerCase()))) {
      await _addScanned(t);
    } else if (_results.length == 1) {
      await _pick(_results.first);
    }
  }

  Future<void> _addScanned(String code) async {
    setState(() => _busy = true);
    try {
      final hit = await svc.scan(code, _units);
      await _add(
        hit.product,
        unit: hit.unit,
        quantity: hit.quantity,
        labelAmount: hit.amount,
        serial: hit.serial,
      );
      _search.clear();
    } on ApiException catch (e) {
      _toast(
        e.isNotFound && e.message.trim().isEmpty
            ? 'No item has the code $code.'
            : e.message,
        bad: true,
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  // ------------------------------------------------------------- the basket

  bool get _locked => _pendingKey != null || _busy;

  /// The server's price for exactly this basket; null while it is not known or
  /// the company does not use offers.
  QsQuote? get _priced {
    final q = _quote;
    final c = _customer;
    return _offersOn && q != null && c != null && q.key == basketKey(c.id, _lines)
        ? q
        : null;
  }

  double get _total => _priced?.gross ?? basketTotal(_lines);

  void _basketChanged() {
    _refusal = null;
    _offerApproval = false;
    _quoteProblem = null;
    _quoteDebounce?.cancel();
    if (_offersOn && _lines.isNotEmpty) {
      _quoteDebounce = Timer(const Duration(milliseconds: 250), _askQuote);
    }
  }

  /// Asks the server what the basket costs with offers. Returns null when the
  /// basket can be sold at the total on screen, else what to tell the seller.
  Future<String?> _askQuote() async {
    final session = _status?.sessionUid;
    final customer = _customer;
    if (!_offersOn || session == null || customer == null || _lines.isEmpty) {
      return null;
    }
    if (_priced?.fresh ?? false) return null;
    _quoteDebounce?.cancel();
    final seq = ++_quoteSeq;
    final lines = List<QsLine>.of(_lines);
    String? problem;
    try {
      final q = await svc.quote(
        sessionUid: session,
        customerId: customer.id,
        currency: _currency,
        lines: lines,
      );
      if (!mounted || seq != _quoteSeq) return null;
      // Null: offers were switched off since this screen opened.
      _offersOn = q != null;
      _quote = q;
    } on ApiException catch (e) {
      problem = e.isAmbiguous
          ? 'The offers could not be checked. Check the network, then try '
                'again.'
          : e.message;
    }
    if (!mounted || seq != _quoteSeq) return null;
    setState(() => _quoteProblem = problem);
    return problem;
  }

  /// Adds [p] to the basket (one more if the same item and unit is there).
  /// True when the basket changed.
  Future<bool> _add(
    QsProduct p, {
    QsUnit? unit,
    double? quantity,
    double? labelAmount,
    String? serial,
  }) async {
    if (_pendingKey != null) return false;
    if (p.serialTracked) {
      if (unit != null && unit.uid != p.baseUnitUid) {
        _toast('${p.name} is sold one by one, each with its IMEI.', bad: true);
        return false;
      }
      if (serial != null && _serialsInBasket().contains(serial)) {
        _toast('$serial is already in this sale.', bad: true);
        return false;
      }
    }
    final unitUid = unit?.uid ?? p.baseUnitUid;
    final unitId = unit?.id ?? _units[p.baseUnitUid]?.id;
    if (unitId == null) {
      _toast('This item has no unit set up. Ask your manager.', bad: true);
      return false;
    }
    final same = labelAmount == null && quantity == null
        ? _lines.where((l) => l.product.uid == p.uid && l.unitUid == unitUid)
        : const Iterable<QsLine>.empty();
    if (same.isNotEmpty) {
      final line = same.first;
      setState(() {
        line.quantity += 1;
        if (serial != null) line.serials = [...line.serials, serial];
        _basketChanged();
      });
      HapticFeedback.selectionClick();
      if (line.serialsMissing) await _editSerials(line);
      return true;
    }
    final wasBusy = _busy;
    setState(() => _busy = true);
    try {
      final price = await svc.price(
        p.uid,
        unitUid: unit?.uid,
        customerUid: _customerUidForPricing,
        currency: _currency,
      );
      if (price == null) {
        _toast(
          '${p.name} has no price at this branch. Ask your manager.',
          bad: true,
        );
        return false;
      }
      var qty = quantity ?? 1;
      if (labelAmount != null) {
        if (!(unit ?? _units[p.baseUnitUid])!.sellsByAmount) {
          _toast(
            '${p.name} is not sold by weight, so its price label cannot be '
            'used. Add it by hand.',
            bad: true,
          );
          return false;
        }
        final fromLabel = quantityForAmount(
          labelAmount,
          price,
          _vat[p.vatStatus] ?? 0,
        );
        if (fromLabel == null) {
          _toast(
            'The label on ${p.name} could not be read. Add it by hand.',
            bad: true,
          );
          return false;
        }
        qty = fromLabel;
      }
      if (!mounted) return false;
      final line = QsLine(
        product: p,
        unitId: unitId,
        unitUid: unitUid,
        unitCode: unit?.code ?? p.baseUnitCode,
        price: price,
        vatFraction: _vat[p.vatStatus] ?? 0,
        minorUnits: _minor,
        quantity: qty,
        saleAmount: labelAmount,
      );
      if (serial != null) line.serials = [serial];
      setState(() {
        _lines.insert(0, line);
        _basketChanged();
      });
      HapticFeedback.selectionClick();
      if (line.serialsMissing) await _editSerials(line);
      return true;
    } on ApiException catch (e) {
      _toast(e.message, bad: true);
      return false;
    } finally {
      if (mounted) setState(() => _busy = wasBusy);
    }
  }

  Set<String> _serialsInBasket({QsLine? except}) => {
    for (final l in _lines)
      if (l != except) ...l.serials,
  };

  /// ERP ADR-0078: the IMEI / serial number of each unit on [l].
  Future<void> _editSerials(QsLine l) async {
    if (_pendingKey != null || !mounted) return;
    final numbers = await askSerialNumbers(
      context,
      name: l.product.name,
      needed: l.serialsNeeded,
      initial: l.serials,
      elsewhere: _serialsInBasket(except: l),
    );
    if (numbers == null || !mounted) return;
    setState(() {
      l.serials = numbers;
      _basketChanged();
    });
  }

  String? get _customerUidForPricing {
    final c = _customer;
    if (c == null || c.uid.isEmpty || c.uid == _status?.walkInCustomerUid) {
      return null;
    }
    return c.uid;
  }

  void _setQty(QsLine l, double q) {
    if (_pendingKey != null) return;
    setState(() {
      if (q <= 0) {
        _lines.remove(l);
      } else {
        l.quantity = q;
        l.saleAmount = null;
        // A discount bigger than the smaller line would turn it negative.
        final before = l.grossBeforeDiscount;
        if (l.discount > before) l.discount = before;
      }
      _basketChanged();
    });
  }

  Future<void> _editLine(QsLine l) async {
    if (_pendingKey != null) return;
    final result = await showModalBottomSheet<_LineEdit>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => _LineSheet(line: l, money: _money),
    );
    if (result == null || !mounted) return;
    setState(() {
      if (result.remove) {
        _lines.remove(l);
      } else {
        // Saved without a change, a line from a price label keeps its amount.
        if (result.discount > 0 || qty(result.quantity) != qty(l.quantity)) {
          l.saleAmount = null;
        }
        if (l.saleAmount == null) l.quantity = result.quantity;
        if (result.discount != l.discount) {
          l.discount = result.discount;
          l.discountAuthorisedByUid = null;
          l.discountAuthorisedByName = null;
        }
      }
      _basketChanged();
    });
  }

  Future<void> _chooseCustomer() async {
    if (_pendingKey != null) return;
    final picked = await showModalBottomSheet<QsCustomer>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => _CustomerSheet(
        service: svc,
        walkIn: _status?.walkInCustomerId == null
            ? null
            : QsCustomer(
                id: _status!.walkInCustomerId!,
                uid: _status!.walkInCustomerUid ?? '',
                name: _status!.walkInCustomerName ?? 'Walk-in customer',
              ),
      ),
    );
    if (picked == null || !mounted || picked.id == _customer?.id) return;
    setState(() {
      _customer = picked;
      _basketChanged();
    });
    unawaited(_loadPrices());
    await _repriceAll();
  }

  /// A customer may pay their own prices: every line is priced again for them.
  Future<void> _repriceAll() async {
    if (_lines.isEmpty) return;
    setState(() => _busy = true);
    try {
      for (final l in List<QsLine>.of(_lines)) {
        final p = await svc.price(
          l.product.uid,
          unitUid: l.unitUid == l.product.baseUnitUid ? null : l.unitUid,
          customerUid: _customerUidForPricing,
          currency: _currency,
        );
        if (p != null) {
          l.price = p;
          l.applySaleAmount();
        }
      }
    } on ApiException catch (e) {
      _toast(e.message, bad: true);
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
          _basketChanged();
        });
      }
    }
  }

  // ------------------------------------------------------------- paying

  Future<void> _charge() async {
    if (_lines.isEmpty || _busy) return;
    final customer = _customer;
    if (customer == null) {
      _toast('Choose the customer first.', bad: true);
      return;
    }
    for (final l in List<QsLine>.of(_lines)) {
      if (l.serialsMissing) await _editSerials(l);
      if (!mounted) return;
      if (l.serialsMissing) {
        _toast(
          'Enter the IMEI / serial number of each ${l.product.name}.',
          bad: true,
        );
        return;
      }
    }
    if (_lines.any((l) => _tillOnlyMedicine(l.product))) {
      // Said before any money is taken.
      setState(() => _refusal = kPrescriptionAtTheTill);
      return;
    }
    if (_offersOn) {
      setState(() => _busy = true);
      final problem = await _askQuote();
      if (!mounted) return;
      setState(() => _busy = false);
      if (problem != null) {
        _toast(problem, bad: true);
        return;
      }
      // The basket moved on while the server was asked.
      if (_offersOn && _priced == null) return;
    }
    final pay = await showModalBottomSheet<_Payment>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => _PaymentSheet(
        total: _total,
        currency: _currency,
        minorUnits: _minor,
        restricted: _lines.any((l) => l.product.restricted),
        saving: _priced?.offerSaving ?? 0,
        tillOnly: _tillOnly,
      ),
    );
    if (pay == null || !mounted) return;
    _pendingKey ??= QuickSaleService.newKey();
    await _send(pay);
  }

  _Payment? _lastPayment;

  Future<void> _send(_Payment pay) async {
    final status = _status;
    final key = _pendingKey;
    final customer = _customer;
    if (status?.sessionUid == null || key == null || customer == null) return;
    _lastPayment = pay;
    final lines = List<QsLine>.of(_lines);
    final total = _total;
    final quote = _priced;
    setState(() {
      _busy = true;
      _refusal = null;
      _offerApproval = false;
    });
    try {
      final res = await svc.ring(
        saleBody(
          sessionUid: status!.sessionUid!,
          customerId: customer.id,
          currency: _currency,
          lines: lines,
          tender: pay.tender,
          total: total,
          tendered: pay.tendered,
          ageVerified: pay.ageVerified,
          quote: quote,
        ),
        key,
      );
      final gross = asNumOrNull(res['grossTotalAmount']) ?? total;
      _finish(
        invoiceUid: '${res['uid'] ?? ''}',
        invoiceNumber: '${res['invoiceNumber'] ?? ''}',
        total: gross,
        vat: asNumOrNull(res['vatTotalAmount']) ?? 0,
        lines: lines,
        pay: pay,
        customerName: '${res['customerName'] ?? customer.name}',
      );
    } on ApiException catch (e) {
      _refused(e, lines);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _refused(ApiException e, List<QsLine> lines) {
    final definite = e.code == 'REJECTED' || e.code == 'STALE_REPLAY';
    if (!mounted) return;
    final message = kPrescriptionRefusals.contains(e.errorCode)
        ? kPrescriptionAtTheTill
        : e.message;
    setState(() {
      if (definite) {
        // The server says nothing was written: the basket is free again and
        // the next attempt is a new sale.
        _pendingKey = null;
        _refusal = message;
        _offerApproval =
            e.code == 'REJECTED' &&
            e.errorCode != 'NOT_ON_BRANCH_MENU' &&
            e.errorCode != 'PRICE_CHANGED' &&
            !kPrescriptionRefusals.contains(e.errorCode) &&
            lines.any((l) => l.hasUnapprovedDiscount);
      } else {
        _refusal = null;
      }
    });
    if (definite) {
      _toast(message, bad: true);
      // An offer began or ended since the total was shown: show the new one.
      if (e.errorCode == 'PRICE_CHANGED') {
        _quote = null;
        unawaited(_askQuote());
      }
      if ((e.errorCode ?? '').startsWith('MOBILE_TILL_')) _load();
    }
  }

  /// Settles a sale whose outcome is unknown by sending it again under the
  /// same key: if the first one went through, the server returns that sale.
  Future<void> _retry() async {
    final pay = _lastPayment;
    if (pay == null || _pendingKey == null) return;
    await _send(pay);
  }

  /// Gives up on a sale whose outcome is unknown, after asking the server
  /// what became of it.
  Future<void> _cancelPending() async {
    final key = _pendingKey;
    if (key == null) return;
    setState(() => _busy = true);
    try {
      final r = await svc.lookup(key);
      if (!mounted) return;
      switch (r.verdict) {
        case QsLookup.posted:
          final pay =
              _lastPayment ??
              const _Payment(tender: QsTender.cash, ageVerified: false);
          _finish(
            invoiceUid: r.invoiceUid ?? '',
            invoiceNumber: r.invoiceNumber ?? '',
            total: r.total ?? _total,
            vat: 0,
            lines: List<QsLine>.of(_lines),
            pay: pay,
            customerName: _customer?.name ?? '',
          );
          _toast('That sale did go through. Here is its receipt.');
        case QsLookup.neverPosted:
          setState(() => _pendingKey = null);
          _toast('That sale was not made. Nothing was charged.');
        case QsLookup.unknown:
          _toast(
            'The server is still finishing that sale. Try again in a '
            'moment.',
          );
      }
    } on ApiException catch (e) {
      _toast(
        e.isAmbiguous
            ? 'No connection. Check the network, then try again.'
            : e.message,
        bad: true,
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _finish({
    required String invoiceUid,
    required String invoiceNumber,
    required double total,
    required double vat,
    required List<QsLine> lines,
    required _Payment pay,
    required String customerName,
  }) {
    final session = AppScope.of(context).session;
    final priced = _priced;
    final receipt = QsReceipt(
      invoiceUid: invoiceUid,
      invoiceNumber: invoiceNumber,
      currency: _currency,
      total: total,
      vat: vat,
      lines: [
        for (final (i, l) in lines.indexed)
          QsReceiptLine.of(l, priced?.lines.elementAtOrNull(i)),
      ],
      offerSaving: priced?.offerSaving ?? 0,
      tender: pay.tender,
      tendered: pay.tendered ?? total,
      customerName: customerName,
      at: DateTime.now(),
      companyName: session.companyName,
      branchName: session.activeBranch?.name,
      tillName: _status?.tillName,
      servedBy: session.displayName ?? session.username,
    );
    setState(() {
      _pendingKey = null;
      _browsing = false;
      _lines.clear();
      _quote = null;
      _quoteProblem = null;
      _refusal = null;
      _offerApproval = false;
      _customer = _status?.walkInCustomerId == null
          ? null
          : QsCustomer(
              id: _status!.walkInCustomerId!,
              uid: _status!.walkInCustomerUid ?? '',
              name: _status!.walkInCustomerName ?? 'Walk-in customer',
            );
    });
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => QuickSaleReceiptScreen(receipt: receipt),
      ),
    );
    // The day's count and total on the header.
    svc
        .status()
        .then((s) {
          if (mounted) setState(() => _status = s);
        })
        .catchError((Object _) {});
  }

  Future<void> _approveDiscounts() async {
    final needing = _lines.where((l) => l.hasUnapprovedDiscount).toList();
    if (needing.isEmpty) return;
    final approval = await showDialog<({String uid, String name})>(
      context: context,
      builder: (_) => _ApprovalDialog(
        service: svc,
        detail: needing
            .map((l) => '${l.product.name}: less ${_money(l.discount)}')
            .join('\n'),
      ),
    );
    if (approval == null || !mounted) return;
    setState(() {
      for (final l in needing) {
        l.discountAuthorisedByUid = approval.uid;
        l.discountAuthorisedByName = approval.name;
      }
      _offerApproval = false;
      _refusal = null;
    });
    _toast('Approved by ${approval.name}.');
    final pay = _lastPayment;
    if (pay != null) {
      _pendingKey ??= QuickSaleService.newKey();
      await _send(pay);
    }
  }

  // ------------------------------------------------------------- chrome

  void _toast(String text, {bool bad = false, Duration? duration}) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        behavior: SnackBarBehavior.floating,
        duration: duration ?? const Duration(seconds: 4),
        backgroundColor: bad ? HqColors.bad : HqColors.ink,
        content: Text(text),
      ),
    );
  }

  Future<void> _menu(String action) async {
    switch (action) {
      case 'close':
        await _closeMyTill();
      case 'printer':
        await Navigator.of(context).push(
          MaterialPageRoute<void>(builder: (_) => const ReceiptPrinterScreen()),
        );
      case 'branch':
        final session = AppScope.of(context).session;
        await showBranchPicker(context, session, forAction: 'Quick sale');
      case 'full':
        widget.onOpenFullApp?.call();
      case 'signout':
        widget.onSignOut?.call();
    }
  }

  @override
  Widget build(BuildContext context) {
    final session = AppScope.of(context).session;
    final status = _status;
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        titleSpacing: widget.home ? 20 : 0,
        // Room for the shift total on a line of its own.
        toolbarHeight: (status?.ready ?? false) ? 72 : null,
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('Quick sale', style: HqText.title),
            if (session.activeBranch?.name case final branch?)
              Text(
                branch,
                style: HqText.tiny,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
            if (status?.ready ?? false)
              Amount(
                [
                  countOf(status!.salesCount, 'sale'),
                  if (status.salesTotal case final total?) _money(total),
                ].join(' · '),
                style: HqText.tiny,
              ),
          ],
        ),
        actions: [
          if (status?.ready ?? false)
            IconButton(
              tooltip: 'Scan a barcode',
              icon: const Icon(Icons.qr_code_scanner_rounded),
              onPressed: _locked ? null : _scan,
            ),
          PopupMenuButton<String>(
            tooltip: 'More',
            onSelected: _menu,
            itemBuilder: (_) => [
              if (status?.sessionUid != null)
                const PopupMenuItem(
                  value: 'close',
                  child: Text('Close my till'),
                ),
              if (ReceiptPrinter.supported)
                const PopupMenuItem(
                  value: 'printer',
                  child: Text('Receipt printer'),
                ),
              if (widget.home && session.branchesInCompany.length > 1)
                const PopupMenuItem(
                  value: 'branch',
                  child: Text('Switch branch'),
                ),
              if (widget.home && widget.onOpenFullApp != null)
                const PopupMenuItem(
                  value: 'full',
                  child: Text('Reports and more'),
                ),
              if (widget.home && widget.onSignOut != null)
                const PopupMenuItem(value: 'signout', child: Text('Sign out')),
            ],
          ),
        ],
      ),
      body: _body(status),
    );
  }

  Widget _body(MobileTillStatus? status) {
    if (_loading && status == null) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_loadError != null && status == null) {
      final msg = _loadError is ApiException
          ? (_loadError as ApiException).message
          : 'Quick sale could not load.';
      return _Notice(
        icon: Icons.cloud_off_rounded,
        title: 'Cannot reach the shop system',
        detail: msg,
        actions: [
          FilledButton(onPressed: _load, child: const Text('Try again')),
        ],
      );
    }
    if (status == null) return const SizedBox.shrink();
    if (!status.canSell) {
      return _Notice(
        icon: Icons.point_of_sale_rounded,
        title: 'You cannot sell from this phone yet',
        detail: status.message ?? 'Ask your manager.',
        actions: [
          if (status.mustCloseShift)
            FilledButton(
              onPressed: _busy ? null : _closeMyTill,
              child: const Text('Close my till'),
            ),
          OutlinedButton(
            onPressed: _loading ? null : _load,
            child: const Text('Check again'),
          ),
        ],
      );
    }
    if (!status.ready) {
      return _StartPanel(
        tillName: status.tillName,
        lastCount: status.tillUid == null
            ? null
            : () => AppScope.of(context).operations.lastTillCount(status.tillUid!),
        busy: _busy,
        onStart: _startSelling,
        openElsewhere: _elsewhere?.tillName,
        refusal: _startRefusal,
        onCloseOther:
            _elsewhere != null &&
                AppScope.of(context).session.can('POS.SESSION.CLOSE')
            ? () => _closeMyTill(_elsewhere!.uid)
            : null,
      );
    }
    return _sellingBody();
  }

  Widget _sellingBody() {
    final showResults = _browsing || _search.text.trim().isNotEmpty;
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
          child: Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _search,
                  enabled: _pendingKey == null,
                  onChanged: _onQuery,
                  onSubmitted: _onSubmitted,
                  textInputAction: TextInputAction.search,
                  style: const TextStyle(fontSize: 15, color: HqColors.ink),
                  decoration: InputDecoration(
                    hintText: 'Search item or type a code',
                    hintStyle: const TextStyle(
                      color: HqColors.ink3,
                      fontSize: 15,
                    ),
                    prefixIcon: const Icon(
                      Icons.search_rounded,
                      size: 20,
                      color: HqColors.ink3,
                    ),
                    suffixIcon: _search.text.isEmpty
                        ? null
                        : IconButton(
                            tooltip: 'Clear',
                            icon: const Icon(Icons.close_rounded, size: 18),
                            onPressed: () {
                              _search.clear();
                              _onQuery('');
                            },
                          ),
                    contentPadding: const EdgeInsets.symmetric(vertical: 12),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              IconButton.filledTonal(
                tooltip: 'Scan a barcode',
                onPressed: _locked ? null : _scan,
                icon: const Icon(Icons.qr_code_scanner_rounded),
              ),
            ],
          ),
        ),
        _CustomerBar(
          name: _customer?.name ?? 'Choose a customer',
          missing: _customer == null,
          onTap: _pendingKey == null ? _chooseCustomer : null,
        ),
        if (_busy) const LinearProgressIndicator(minHeight: 2),
        Expanded(child: showResults ? _resultsPanel() : _basketList()),
        if (_pendingKey != null) _pendingBanner(),
        if (_refusal != null && _pendingKey == null) _refusalBanner(),
        if (_quoteProblem case final problem? when _refusal == null)
          _QuoteProblem(
            text: problem,
            onRetry: _busy || _pendingKey != null ? null : _askQuote,
          ),
        QuickSaleChargeBar(
          lines: _lines.length,
          total: _money(_total),
          saving: (_priced?.offerSaving ?? 0) > 0
              ? 'Saves ${_money(_priced!.offerSaving)}'
              : null,
          enabled: _lines.isNotEmpty && !_busy && _pendingKey == null,
          onCharge: _charge,
        ),
      ],
    );
  }

  Widget _resultsPanel() {
    final typed = _search.text.trim().isNotEmpty;
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 8, 0),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  typed ? 'Tap an item to add it' : 'All items · tap to add',
                  style: HqText.label,
                ),
              ),
              TextButton(
                onPressed: _closeResults,
                style: _inlineText,
                child: Text(_lines.isEmpty ? 'Close' : 'Back to basket'),
              ),
            ],
          ),
        ),
        Expanded(child: _resultsList()),
      ],
    );
  }

  Widget _resultsList() {
    if (_searching && _results.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_searchError != null) {
      return _Notice(
        icon: Icons.cloud_off_rounded,
        title: 'Items could not load',
        detail: _searchError!,
        actions: [
          OutlinedButton(
            onPressed: () => _runSearch(_search.text),
            child: const Text('Try again'),
          ),
        ],
      );
    }
    if (_results.isEmpty) {
      return _Notice(
        icon: Icons.inventory_2_outlined,
        title: _search.text.trim().isEmpty
            ? 'No items are sold at this branch'
            : 'No item matches "${_search.text.trim()}"',
        detail: 'Check the spelling, or scan the barcode.',
      );
    }
    return ListView.separated(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
      itemCount: _results.length,
      separatorBuilder: (_, _) => const SizedBox(height: 8),
      itemBuilder: (context, i) {
        final p = _results[i];
        final group = _groups.contains(p.uid);
        final price = group ? null : _prices[p.uid];
        final inBasket = group ? null : _inBasket(p);
        return Material(
          color: HqColors.panel,
          borderRadius: BorderRadius.circular(HqRadii.sm),
          child: InkWell(
            borderRadius: BorderRadius.circular(HqRadii.sm),
            onTap: _locked ? null : () => _pick(p),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(14, 12, 10, 12),
              child: Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          group ? p.variantGroupName ?? p.name : p.name,
                          style: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w600,
                            color: HqColors.ink,
                          ),
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                        ),
                        const SizedBox(height: 2),
                        Text(
                          group
                              ? 'Choose the colour or size'
                              : '${p.code} · ${p.baseUnitCode}',
                          style: HqText.tiny,
                        ),
                        if (inBasket != null)
                          Text(
                            '$inBasket in the basket',
                            style: HqText.tiny.copyWith(
                              color: HqColors.brand,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                      ],
                    ),
                  ),
                  if (price != null) ...[
                    const SizedBox(width: 10),
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 120),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.end,
                        children: [
                          Amount(
                            _money(price.amount),
                            alignment: Alignment.centerRight,
                            style: const TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.w700,
                              color: HqColors.ink,
                            ),
                          ),
                          if (!price.vatInclusive)
                            const Text('+ VAT', style: HqText.tiny),
                        ],
                      ),
                    ),
                    const SizedBox(width: 8),
                  ],
                  Icon(
                    group
                        ? Icons.chevron_right_rounded
                        : Icons.add_circle_outline_rounded,
                    color: HqColors.brand,
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }

  Widget _basketList() {
    if (_lines.isEmpty) {
      return _Notice(
        icon: Icons.shopping_basket_outlined,
        title: 'Scan or search an item',
        detail:
            'Type a name or code in the box above, or scan the barcode. '
            'What you add shows here.',
        actions: [
          FilledButton.icon(
            onPressed: _locked ? null : _scan,
            style: hqInlineButton,
            icon: const Icon(Icons.qr_code_scanner_rounded),
            label: const Text('Scan'),
          ),
          OutlinedButton(
            onPressed: _locked ? null : _browse,
            style: OutlinedButton.styleFrom(minimumSize: const Size(88, 44)),
            child: const Text('Show all items'),
          ),
        ],
      );
    }
    return ListView.separated(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
      itemCount: _lines.length,
      separatorBuilder: (_, _) => const SizedBox(height: 8),
      itemBuilder: (context, i) {
        final l = _lines[i];
        final priced = _priced?.lines.elementAtOrNull(i);
        return Material(
          color: HqColors.panel,
          borderRadius: BorderRadius.circular(HqRadii.sm),
          clipBehavior: Clip.antiAlias,
          child: Row(
            children: [
              Expanded(
                child: Semantics(
                  button: true,
                  hint: 'Change quantity or give a discount',
                  child: InkWell(
                    onTap: _pendingKey == null ? () => _editLine(l) : null,
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(14, 10, 4, 10),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            l.product.name,
                            style: const TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w600,
                              color: HqColors.ink,
                            ),
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                          ),
                          const SizedBox(height: 2),
                          Text(
                            '${qty(priced?.quantity ?? l.quantity)} ${l.unitCode}'
                            ' · ${_money(priced?.gross ?? l.gross)}',
                            style: HqText.label,
                          ),
                          if (priced != null &&
                              (priced.hasOffer || priced.quantityPrice))
                            Text(
                              priced.hasOffer
                                  ? '${priced.offerName}: saves '
                                        '${_money(priced.offerSaving)}'
                                  : 'Quantity price',
                              style: const TextStyle(
                                fontSize: 12,
                                color: HqColors.good,
                              ),
                            ),
                          if (l.product.serialTracked)
                            SerialCount(
                              entered: l.serials.length,
                              needed: l.serialsNeeded,
                              onTap: _pendingKey == null
                                  ? () => _editSerials(l)
                                  : null,
                            ),
                          if (l.discount > 0)
                            Text(
                              l.discountAuthorisedByName == null
                                  ? 'Less ${_money(l.discount)}'
                                  : 'Less ${_money(l.discount)} · approved by '
                                        '${l.discountAuthorisedByName}',
                              style: const TextStyle(
                                fontSize: 12,
                                color: HqColors.good,
                              ),
                            ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.only(right: 4),
                child: _Stepper(
                  onMinus: _pendingKey == null
                      ? () => _setQty(l, l.quantity - 1)
                      : null,
                  onPlus: _pendingKey == null
                      ? () => _setQty(l, l.quantity + 1)
                      : null,
                  label: l.product.name,
                ),
              ),
            ],
          ),
        );
      },
    );
  }

  Widget _pendingBanner() => Container(
    width: double.infinity,
    color: HqColors.warnSoft,
    padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text(
          'The connection dropped before the sale was confirmed. Tap Try '
          'again: the customer will not be charged twice.',
          style: TextStyle(color: HqColors.warn, fontSize: 13.5),
        ),
        const SizedBox(height: 8),
        Wrap(
          spacing: 10,
          children: [
            FilledButton(
              onPressed: _busy ? null : _retry,
              style: hqInlineButton,
              child: const Text('Try again'),
            ),
            TextButton(
              onPressed: _busy ? null : _cancelPending,
              style: _inlineText,
              child: const Text('Cancel this sale'),
            ),
          ],
        ),
      ],
    ),
  );

  Widget _refusalBanner() => Container(
    width: double.infinity,
    color: HqColors.badSoft,
    padding: const EdgeInsets.fromLTRB(16, 10, 16, 10),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          _refusal!,
          style: const TextStyle(color: HqColors.bad, fontSize: 13.5),
        ),
        if (_offerApproval) ...[
          const SizedBox(height: 6),
          OutlinedButton.icon(
            onPressed: _busy ? null : _approveDiscounts,
            icon: const Icon(Icons.verified_user_outlined, size: 18),
            label: const Text('Supervisor approves the discount'),
          ),
        ],
      ],
    ),
  );
}

double? asNumOrNull(dynamic v) {
  if (v == null) return null;
  if (v is num) return v.toDouble();
  return double.tryParse(v.toString());
}

// ---------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------

class _Notice extends StatelessWidget {
  const _Notice({
    required this.icon,
    required this.title,
    required this.detail,
    this.actions = const [],
  });

  final IconData icon;
  final String title;
  final String detail;
  final List<Widget> actions;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(28),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 44, color: HqColors.ink3),
            const SizedBox(height: 14),
            Text(title, style: HqText.verdict, textAlign: TextAlign.center),
            const SizedBox(height: 6),
            Text(detail, style: HqText.body, textAlign: TextAlign.center),
            if (actions.isNotEmpty) ...[
              const SizedBox(height: 18),
              Wrap(
                spacing: 10,
                runSpacing: 10,
                alignment: WrapAlignment.center,
                children: actions,
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _StartPanel extends StatefulWidget {
  const _StartPanel({
    required this.tillName,
    required this.busy,
    required this.onStart,
    this.openElsewhere,
    this.refusal,
    this.onCloseOther,
    this.lastCount,
  });

  /// Reads the cash the last shift left on this till (ERP ADR-0092).
  final Future<double?> Function()? lastCount;

  /// The till the user's own shift is still open on.
  final String? openElsewhere;

  /// The server's reason for the last refused start.
  final String? refusal;

  /// Null when the user may not close a till.
  final VoidCallback? onCloseOther;
  final String? tillName;
  final bool busy;
  final Future<void> Function(double openingFloat) onStart;

  @override
  State<_StartPanel> createState() => _StartPanelState();
}

class _StartPanelState extends State<_StartPanel> {
  final _float = TextEditingController();
  double? _last;

  @override
  void initState() {
    super.initState();
    _askLast();
  }

  Future<void> _askLast() async {
    final last = await widget.lastCount?.call();
    if (mounted && last != null && last > 0) setState(() => _last = last);
  }

  @override
  void dispose() {
    _float.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final openElsewhere = widget.openElsewhere;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 24, 20, 24),
      children: [
        HqCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text('Start selling', style: HqText.title),
              const SizedBox(height: 6),
              if (openElsewhere != null || widget.refusal != null) ...[
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(13),
                  margin: const EdgeInsets.only(top: 6, bottom: 12),
                  decoration: BoxDecoration(
                    color: HqColors.warnSoft,
                    borderRadius: BorderRadius.circular(HqRadii.sm),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        openElsewhere == null
                            ? widget.refusal!
                            : 'Your shift is still open on $openElsewhere. '
                                  'Close it before you start selling here.',
                        style: HqText.body.copyWith(color: HqColors.ink),
                      ),
                      if (openElsewhere != null) ...[
                        const SizedBox(height: 10),
                        if (widget.onCloseOther == null)
                          const Text(
                            'Ask your manager to close it.',
                            style: HqText.body,
                          )
                        else
                          OutlinedButton(
                            onPressed: widget.busy ? null : widget.onCloseOther,
                            child: Text(
                              'Close $openElsewhere',
                              textAlign: TextAlign.center,
                            ),
                          ),
                      ],
                    ],
                  ),
                ),
              ],
              Text(
                widget.tillName == null
                    ? 'This phone gets its own till the first time you start. '
                          'Close it at the end of the day like any till.'
                    : 'Your till "${widget.tillName}" is closed. Open it to '
                          'start selling.',
                style: HqText.body,
              ),
              const SizedBox(height: 18),
              HqField(
                label: 'Cash in the drawer now (optional)',
                hint: '0',
                controller: _float,
                keyboardType: TextInputType.number,
                helper: 'Leave it empty if you start with no cash.',
              ),
              if (_last case final last?)
                TextButton(
                  onPressed: () => setState(
                    () => _float.text = last == last.roundToDouble()
                        ? last.toStringAsFixed(0)
                        : '$last',
                  ),
                  child: Text(
                    'Last shift counted ${tzs(last)}. Still in the drawer? Tap to use it.',
                  ),
                ),
              const SizedBox(height: 18),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: widget.busy
                      ? null
                      : () => widget.onStart(
                          double.tryParse(_float.text.trim()) ?? 0,
                        ),
                  child: widget.busy
                      ? const SizedBox(
                          width: 18,
                          height: 18,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: Colors.white,
                          ),
                        )
                      : const Text('Start selling'),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Said when the basket could not be priced with offers.
class _QuoteProblem extends StatelessWidget {
  const _QuoteProblem({required this.text, required this.onRetry});

  final String text;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      color: HqColors.badSoft,
      padding: const EdgeInsets.fromLTRB(16, 6, 8, 6),
      child: Row(
        children: [
          Expanded(
            child: Text(
              text,
              style: const TextStyle(color: HqColors.bad, fontSize: 13.5),
            ),
          ),
          TextButton(
            onPressed: onRetry,
            style: _inlineText,
            child: const Text('Try again'),
          ),
        ],
      ),
    );
  }
}

/// Asks which colour or size of one item is being sold, each with its price
/// and stock. Pops the product chosen.
class VariantSheet extends StatefulWidget {
  const VariantSheet({
    super.key,
    required this.name,
    required this.variants,
    required this.money,
    required this.prices,
    this.stock,
  });

  final String name;
  final List<QsProduct> variants;
  final String Function(num) money;

  /// By product uid. The list never waits for it, nor for [stock].
  final Future<Map<String, QsPrice>> prices;

  /// By product code; null for a user who may not see stock.
  final Future<Map<String, double>>? stock;

  @override
  State<VariantSheet> createState() => _VariantSheetState();
}

class _VariantSheetState extends State<VariantSheet> {
  Map<String, QsPrice> _prices = const {};
  Map<String, double> _stock = const {};

  /// Attribute name to the value picked.
  final _picked = <String, String>{};

  @override
  void initState() {
    super.initState();
    _fill(widget.prices, (v) => _prices = v);
    if (widget.stock case final stock?) _fill(stock, (v) => _stock = v);
  }

  /// Nothing is shown for a figure that could not be read.
  Future<void> _fill<T>(Future<T> read, void Function(T) set) async {
    try {
      final v = await read;
      if (mounted) setState(() => set(v));
    } catch (_) {}
  }

  /// Attribute name to its values among these variants, in the office's order.
  Map<String, List<String>> get _choices {
    final all = <String, Map<String, int>>{};
    for (final p in widget.variants) {
      for (final a in p.attributes) {
        (all[a.name] ??= {})[a.value] = a.order;
      }
    }
    return {
      for (final e in all.entries)
        if (e.value.length > 1)
          e.key: e.value.keys.toList()
            ..sort((x, y) => e.value[x]!.compareTo(e.value[y]!)),
    };
  }

  bool _matches(QsProduct p) => _picked.entries.every(
    (e) => p.attributes.any((a) => a.name == e.key && a.value == e.value),
  );

  @override
  Widget build(BuildContext context) {
    final shown = widget.variants.where(_matches).toList();
    return Container(
      constraints: BoxConstraints(
        maxHeight: MediaQuery.of(context).size.height * 0.8,
      ),
      decoration: const BoxDecoration(
        color: HqColors.panel,
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      padding: const EdgeInsets.fromLTRB(20, 18, 20, 12),
      child: SafeArea(
        top: false,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(widget.name, style: HqText.title),
            const SizedBox(height: 8),
            Flexible(
              child: ListView(
                shrinkWrap: true,
                children: [
                  for (final c in _choices.entries)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 8),
                      child: Wrap(
                        spacing: 8,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(c.key, style: HqText.label),
                          for (final v in c.value)
                            ChoiceChip(
                              label: Text(v),
                              selected: _picked[c.key] == v,
                              onSelected: (on) => setState(
                                () => on
                                    ? _picked[c.key] = v
                                    : _picked.remove(c.key),
                              ),
                            ),
                        ],
                      ),
                    ),
                  if (shown.isEmpty)
                    const Padding(
                      padding: EdgeInsets.symmetric(vertical: 16),
                      child: Text(
                        'There is no such combination.',
                        style: HqText.body,
                      ),
                    ),
                  for (final p in shown) _row(p),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _row(QsProduct p) {
    final price = _prices[p.uid];
    final stock = _stock[p.code];
    return InkWell(
      onTap: () => Navigator.of(context).pop(p),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 10),
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    p.variantLabel,
                    style: const TextStyle(
                      fontSize: 15,
                      fontWeight: FontWeight.w600,
                      color: HqColors.ink,
                    ),
                  ),
                  Text(p.code, style: HqText.tiny),
                ],
              ),
            ),
            const SizedBox(width: 10),
            Column(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: [
                if (price != null)
                  Text(
                    '${widget.money(price.amount)}'
                    '${price.vatInclusive ? '' : ' + VAT'}',
                    style: const TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w600,
                      color: HqColors.ink,
                    ),
                  ),
                if (stock != null)
                  Text(
                    '${exactQty(stock)} ${p.baseUnitCode} in stock',
                    style: TextStyle(
                      fontSize: 12,
                      color: stock > 0 ? HqColors.ink2 : HqColors.bad,
                    ),
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _CustomerBar extends StatelessWidget {
  const _CustomerBar({
    required this.name,
    required this.missing,
    required this.onTap,
  });

  final String name;
  final bool missing;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(20, 2, 16, 8),
        child: Row(
          children: [
            Icon(
              Icons.person_outline_rounded,
              size: 18,
              color: missing ? HqColors.bad : HqColors.ink2,
            ),
            const SizedBox(width: 6),
            Expanded(
              child: Text(
                name,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 13.5,
                  color: missing ? HqColors.bad : HqColors.ink2,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
            if (onTap != null)
              const Text(
                'Change',
                style: TextStyle(
                  fontSize: 13,
                  color: HqColors.brand,
                  fontWeight: FontWeight.w600,
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _Stepper extends StatelessWidget {
  const _Stepper({
    required this.onMinus,
    required this.onPlus,
    required this.label,
  });

  final VoidCallback? onMinus;
  final VoidCallback? onPlus;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        IconButton(
          tooltip: 'One less $label',
          onPressed: onMinus,
          icon: const Icon(Icons.remove_circle_outline_rounded),
          color: HqColors.ink2,
        ),
        IconButton(
          tooltip: 'One more $label',
          onPressed: onPlus,
          icon: const Icon(Icons.add_circle_rounded),
          color: HqColors.brand,
        ),
      ],
    );
  }
}

/// The bar under the basket: how many lines, the total, and Charge.
class QuickSaleChargeBar extends StatelessWidget {
  const QuickSaleChargeBar({
    super.key,
    required this.lines,
    required this.total,
    required this.enabled,
    required this.onCharge,
    this.saving,
  });

  final int lines;
  final String total;

  /// What offers take off, in words.
  final String? saving;
  final bool enabled;
  final VoidCallback onCharge;

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: const BoxDecoration(
        color: HqColors.panel,
        border: Border(top: BorderSide(color: HqColors.line)),
      ),
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 10),
      child: SafeArea(
        top: false,
        child: Row(
          children: [
            Expanded(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Amount(total, style: HqText.tileValue),
                  Text(
                    lines == 0
                        ? 'Basket is empty'
                        : [countOf(lines, 'item'), ?saving].join(' · '),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: HqText.tiny,
                  ),
                ],
              ),
            ),
            const SizedBox(width: 12),
            FilledButton(
              onPressed: enabled ? onCharge : null,
              style: FilledButton.styleFrom(
                minimumSize: const Size(132, 52),
                padding: const EdgeInsets.symmetric(horizontal: 26),
              ),
              child: const Text('Charge'),
            ),
          ],
        ),
      ),
    );
  }
}

/// The theme's buttons are full width (`Size.fromHeight`); these fit a Row
/// or a dialog's action bar.
final ButtonStyle _inlineText = TextButton.styleFrom(
  minimumSize: const Size(64, 44),
);

// ---------------------------------------------------------------------------
// Line sheet: quantity, discount, remove
// ---------------------------------------------------------------------------

class _LineEdit {
  const _LineEdit({this.quantity = 0, this.discount = 0, this.remove = false});
  final double quantity;
  final double discount;
  final bool remove;
}

class _LineSheet extends StatefulWidget {
  const _LineSheet({required this.line, required this.money});

  final QsLine line;
  final String Function(num) money;

  @override
  State<_LineSheet> createState() => _LineSheetState();
}

class _LineSheetState extends State<_LineSheet> {
  late final _qty = TextEditingController(text: qty(widget.line.quantity));
  late final _disc = TextEditingController(
    text: widget.line.discount > 0 ? qty(widget.line.discount) : '',
  );
  String? _error;

  @override
  void dispose() {
    _qty.dispose();
    _disc.dispose();
    super.dispose();
  }

  void _save() {
    final q = double.tryParse(_qty.text.replaceAll(',', '').trim());
    final d = double.tryParse(_disc.text.replaceAll(',', '').trim()) ?? 0;
    if (q == null || q <= 0) {
      setState(() => _error = 'Enter a quantity above zero.');
      return;
    }
    final l = widget.line;
    final before = lineGross(
      quantity: q,
      unitPrice: l.price.amount,
      vatInclusive: l.price.vatInclusive,
      vatFraction: l.vatFraction,
      discount: 0,
      minorUnits: l.minorUnits,
    );
    if (d < 0 || d >= before) {
      setState(
        () => _error = 'The discount must be less than the line amount.',
      );
      return;
    }
    Navigator.of(context).pop(_LineEdit(quantity: q, discount: d));
  }

  @override
  Widget build(BuildContext context) {
    final l = widget.line;
    return Padding(
      padding: EdgeInsets.only(
        bottom: MediaQuery.of(context).viewInsets.bottom,
      ),
      child: Container(
        decoration: const BoxDecoration(
          color: HqColors.panel,
          borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
        ),
        padding: const EdgeInsets.fromLTRB(20, 18, 20, 12),
        child: SafeArea(
          top: false,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l.product.name, style: HqText.title),
              const SizedBox(height: 4),
              Text(
                '${widget.money(l.price.amount)} per ${l.unitCode}'
                '${l.price.vatInclusive ? '' : ' + VAT'}',
                style: HqText.label,
              ),
              const SizedBox(height: 16),
              HqField(
                label: 'Quantity (${l.unitCode})',
                controller: _qty,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                ),
              ),
              const SizedBox(height: 12),
              HqField(
                label: 'Discount on this line (amount)',
                hint: '0',
                controller: _disc,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                ),
                helper:
                    'A large discount needs a supervisor to approve it '
                    'when you charge.',
              ),
              if (_error != null) ...[
                const SizedBox(height: 8),
                Text(
                  _error!,
                  style: const TextStyle(color: HqColors.bad, fontSize: 13),
                ),
              ],
              const SizedBox(height: 16),
              Row(
                children: [
                  TextButton.icon(
                    onPressed: () => Navigator.of(
                      context,
                    ).pop(const _LineEdit(remove: true)),
                    icon: const Icon(
                      Icons.delete_outline_rounded,
                      color: HqColors.bad,
                    ),
                    label: const Text(
                      'Remove',
                      style: TextStyle(color: HqColors.bad),
                    ),
                  ),
                  const Spacer(),
                  FilledButton(
                    onPressed: _save,
                    style: hqInlineButton,
                    child: const Text('Save'),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Customer sheet: walk-in, or a customer found on the server
// ---------------------------------------------------------------------------

class _CustomerSheet extends StatefulWidget {
  const _CustomerSheet({required this.service, required this.walkIn});

  final QuickSaleService service;
  final QsCustomer? walkIn;

  @override
  State<_CustomerSheet> createState() => _CustomerSheetState();
}

class _CustomerSheetState extends State<_CustomerSheet> {
  Timer? _debounce;
  String _q = '';
  List<QsCustomer> _rows = const [];
  bool _loading = false;
  String? _error;

  @override
  void dispose() {
    _debounce?.cancel();
    super.dispose();
  }

  void _onChanged(String q) {
    _q = q;
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 300), _find);
  }

  Future<void> _find() async {
    final q = _q.trim();
    if (q.length < 2) {
      setState(() => _rows = const []);
      return;
    }
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final rows = await widget.service.customers(q);
      if (!mounted || _q.trim() != q) return;
      setState(() {
        _rows = rows;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e.isForbidden
            ? 'You may not look up customers. Sell to the walk-in customer.'
            : e.message;
        _loading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final walkIn = widget.walkIn;
    return DraggableScrollableSheet(
      initialChildSize: 0.8,
      minChildSize: 0.5,
      maxChildSize: 0.94,
      expand: false,
      builder: (context, controller) => Container(
        decoration: const BoxDecoration(
          color: HqColors.panel,
          borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
        ),
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 10),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text('Who is buying?', style: HqText.title),
                  const SizedBox(height: 12),
                  HqSearchField(
                    hint: 'Search name, phone or code',
                    onChanged: _onChanged,
                  ),
                ],
              ),
            ),
            if (_loading) const LinearProgressIndicator(minHeight: 2),
            Expanded(
              child: ListView(
                controller: controller,
                children: [
                  if (walkIn != null)
                    ListTile(
                      leading: const Icon(Icons.storefront_outlined),
                      title: Text(walkIn.name),
                      subtitle: const Text('Anyone paying at the counter'),
                      onTap: () => Navigator.of(context).pop(walkIn),
                    ),
                  if (_error != null)
                    Padding(
                      padding: const EdgeInsets.all(20),
                      child: Text(_error!, style: HqText.body),
                    ),
                  for (final c in _rows)
                    ListTile(
                      leading: const Icon(Icons.person_outline_rounded),
                      title: Text(c.name),
                      onTap: () => Navigator.of(context).pop(c),
                    ),
                  if (_q.trim().length >= 2 &&
                      !_loading &&
                      _rows.isEmpty &&
                      _error == null)
                    const Padding(
                      padding: EdgeInsets.all(20),
                      child: Text('No customer matches.', style: HqText.body),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Payment sheet
// ---------------------------------------------------------------------------

class _Payment {
  const _Payment({
    required this.tender,
    this.tendered,
    required this.ageVerified,
  });

  final QsTender tender;

  /// Cash handed over, when the attendant typed it; null = exact amount.
  final double? tendered;
  final bool ageVerified;
}

class _PaymentSheet extends StatefulWidget {
  const _PaymentSheet({
    required this.total,
    required this.currency,
    required this.minorUnits,
    required this.restricted,
    required this.saving,
    required this.tillOnly,
  });

  final double total;
  final String currency;
  final int minorUnits;
  final bool restricted;

  /// What offers took off [total].
  final double saving;
  final ({bool points, bool vouchers}) tillOnly;

  @override
  State<_PaymentSheet> createState() => _PaymentSheetState();
}

class _PaymentSheetState extends State<_PaymentSheet> {
  QsTender _tender = QsTender.cash;
  final _given = TextEditingController();
  bool _ageOk = false;

  @override
  void initState() {
    super.initState();
    _given.addListener(() => setState(() {}));
  }

  @override
  void dispose() {
    _given.dispose();
    super.dispose();
  }

  String _m(num v) =>
      '${widget.currency} ${groupDigits(v, decimals: widget.minorUnits)}';

  double? get _typed => double.tryParse(_given.text.replaceAll(',', '').trim());

  String? get _tillOnlyNote {
    final what = [
      if (widget.tillOnly.points) 'points',
      if (widget.tillOnly.vouchers) 'a gift voucher',
    ].join(' or ');
    return what.isEmpty ? null : 'To pay with $what, use the till.';
  }

  @override
  Widget build(BuildContext context) {
    final typed = _typed;
    final short =
        _tender == QsTender.cash &&
        typed != null &&
        typed > 0 &&
        typed + 0.0001 < widget.total;
    final change = _tender == QsTender.cash && typed != null
        ? changeFor(total: widget.total, tendered: typed)
        : 0.0;
    final canPay = !short && (!widget.restricted || _ageOk);
    return Padding(
      padding: EdgeInsets.only(
        bottom: MediaQuery.of(context).viewInsets.bottom,
      ),
      child: Container(
        decoration: const BoxDecoration(
          color: HqColors.panel,
          borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
        ),
        padding: const EdgeInsets.fromLTRB(20, 18, 20, 12),
        child: SafeArea(
          top: false,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text('To pay', style: HqText.label),
                Amount(_m(widget.total), style: HqText.hero),
                if (widget.saving > 0)
                  Text(
                    'Offers save ${_m(widget.saving)}',
                    style: const TextStyle(color: HqColors.good, fontSize: 13),
                  ),
                const SizedBox(height: 16),
                Wrap(
                  spacing: 8,
                  children: [
                    for (final t in QsTender.values)
                      ChoiceChip(
                        label: Text(t.label),
                        selected: _tender == t,
                        onSelected: (_) => setState(() => _tender = t),
                      ),
                  ],
                ),
                if (_tender == QsTender.cash) ...[
                  const SizedBox(height: 16),
                  HqField(
                    label: 'Cash given (optional)',
                    hint: 'Exact amount',
                    controller: _given,
                    keyboardType: const TextInputType.numberWithOptions(
                      decimal: true,
                    ),
                  ),
                  const SizedBox(height: 8),
                  if (short)
                    const Text(
                      'That is less than the amount to pay.',
                      style: TextStyle(color: HqColors.bad, fontSize: 13),
                    )
                  else if (change > 0)
                    Text(
                      'Change: ${_m(change)}',
                      style: const TextStyle(
                        color: HqColors.good,
                        fontSize: 17,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                ] else ...[
                  const SizedBox(height: 12),
                  Text(
                    'Take ${_m(widget.total)} by ${_tender.label.toLowerCase()} '
                    'before you tap Complete.',
                    style: HqText.body,
                  ),
                ],
                if (_tillOnlyNote case final note?) ...[
                  const SizedBox(height: 10),
                  Text(note, style: HqText.tiny),
                ],
                if (widget.restricted) ...[
                  const SizedBox(height: 10),
                  CheckboxListTile(
                    contentPadding: EdgeInsets.zero,
                    value: _ageOk,
                    onChanged: (v) => setState(() => _ageOk = v ?? false),
                    title: const Text(
                      'I checked the customer is old enough for the '
                      'age-restricted items.',
                    ),
                  ),
                ],
                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: canPay
                        ? () => Navigator.of(context).pop(
                            _Payment(
                              tender: _tender,
                              tendered:
                                  _tender == QsTender.cash &&
                                      typed != null &&
                                      typed > 0
                                  ? typed
                                  : null,
                              ageVerified: widget.restricted && _ageOk,
                            ),
                          )
                        : null,
                    style: FilledButton.styleFrom(
                      padding: const EdgeInsets.symmetric(vertical: 15),
                    ),
                    child: const Text('Complete sale'),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Supervisor approval
// ---------------------------------------------------------------------------

class _ApprovalDialog extends StatefulWidget {
  const _ApprovalDialog({required this.service, required this.detail});

  final QuickSaleService service;
  final String detail;

  @override
  State<_ApprovalDialog> createState() => _ApprovalDialogState();
}

class _ApprovalDialogState extends State<_ApprovalDialog> {
  final _user = TextEditingController();
  final _pass = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _user.dispose();
    _pass.dispose();
    super.dispose();
  }

  Future<void> _ok() async {
    if (_user.text.trim().isEmpty || _pass.text.isEmpty) {
      setState(() => _error = 'Enter the supervisor\'s username and password.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final r = await widget.service.approveDiscount(_user.text, _pass.text);
      if (mounted) Navigator.of(context).pop(r);
    } on StateError catch (e) {
      setState(() => _error = e.message);
    } on ApiException catch (e) {
      setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Supervisor approval'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(widget.detail, style: HqText.body),
            const SizedBox(height: 14),
            TextField(
              controller: _user,
              autocorrect: false,
              decoration: const InputDecoration(labelText: 'Username'),
            ),
            const SizedBox(height: 10),
            TextField(
              controller: _pass,
              obscureText: true,
              decoration: const InputDecoration(labelText: 'Password'),
              onSubmitted: (_) => _ok(),
            ),
            if (_error != null) ...[
              const SizedBox(height: 10),
              Text(
                _error!,
                style: const TextStyle(color: HqColors.bad, fontSize: 13),
              ),
            ],
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: _busy ? null : () => Navigator.of(context).pop(),
          style: _inlineText,
          child: const Text('Cancel'),
        ),
        FilledButton(
          onPressed: _busy ? null : _ok,
          style: hqInlineButton,
          child: const Text('Approve'),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Receipt
// ---------------------------------------------------------------------------

class QuickSaleReceiptScreen extends StatefulWidget {
  const QuickSaleReceiptScreen({super.key, required this.receipt});

  final QsReceipt receipt;

  @override
  State<QuickSaleReceiptScreen> createState() => _QuickSaleReceiptScreenState();
}

class _QuickSaleReceiptScreenState extends State<QuickSaleReceiptScreen> {
  bool _printing = false;
  bool _hasPrinter = false;

  @override
  void initState() {
    super.initState();
    if (ReceiptPrinter.supported) {
      ReceiptPrinter.saved().then((p) {
        if (mounted) setState(() => _hasPrinter = p != null);
      });
    }
  }

  Future<void> _print() async {
    if (!_hasPrinter) {
      await Navigator.of(context).push(
        MaterialPageRoute<void>(builder: (_) => const ReceiptPrinterScreen()),
      );
      final p = await ReceiptPrinter.saved();
      if (!mounted) return;
      setState(() => _hasPrinter = p != null);
      if (p == null) return;
    }
    setState(() => _printing = true);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await ReceiptPrinter.print(widget.receipt);
      messenger.showSnackBar(
        const SnackBar(
          behavior: SnackBarBehavior.floating,
          content: Text('Receipt printed.'),
        ),
      );
    } on StateError catch (e) {
      messenger.showSnackBar(
        SnackBar(
          behavior: SnackBarBehavior.floating,
          backgroundColor: HqColors.bad,
          content: Text(e.message),
        ),
      );
    } finally {
      if (mounted) setState(() => _printing = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final r = widget.receipt;
    final minor = minorUnitsFor(r.currency);
    String m(num v) => '${r.currency} ${groupDigits(v, decimals: minor)}';
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        automaticallyImplyLeading: false,
        title: const Text('Sale complete', style: HqText.title),
        titleSpacing: 20,
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(20, 8, 20, 24),
        children: [
          HqCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    const Icon(
                      Icons.check_circle_rounded,
                      color: HqColors.good,
                      size: 28,
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        r.invoiceNumber,
                        style: HqText.verdict,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                Amount(m(r.total), style: HqText.hero),
                if (r.change > 0) ...[
                  const SizedBox(height: 8),
                  Text(
                    'Change: ${m(r.change)}',
                    style: const TextStyle(
                      color: HqColors.good,
                      fontSize: 20,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ],
                const SizedBox(height: 6),
                Text(
                  '${r.tender.label} · ${r.customerName}',
                  style: HqText.label,
                ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          HqCard(
            child: Column(
              children: [
                for (final l in r.lines) ...[
                  Padding(
                    padding: const EdgeInsets.symmetric(vertical: 4),
                    child: Row(
                      children: [
                        Expanded(
                          child: Text(
                            '${qty(l.quantity)} × ${l.name}',
                            style: HqText.body,
                          ),
                        ),
                        Text(m(l.amount), style: HqText.body),
                      ],
                    ),
                  ),
                  for (final s in l.serialText)
                    Container(
                      alignment: Alignment.centerLeft,
                      padding: const EdgeInsets.only(left: 14, bottom: 2),
                      child: Text(s, style: HqText.label),
                    ),
                  if (l.discount > 0)
                    Container(
                      alignment: Alignment.centerLeft,
                      padding: const EdgeInsets.only(left: 14, bottom: 4),
                      child: Text(
                        'less discount ${m(l.discount)}',
                        style: const TextStyle(
                          fontSize: 12.5,
                          color: HqColors.good,
                        ),
                      ),
                    ),
                  if (l.offer case final offer?)
                    Container(
                      alignment: Alignment.centerLeft,
                      padding: const EdgeInsets.only(left: 14, bottom: 4),
                      child: Text(
                        '${offer.name}: less ${m(offer.saving)}',
                        style: const TextStyle(
                          fontSize: 12.5,
                          color: HqColors.good,
                        ),
                      ),
                    ),
                ],
                if (r.discountTotal > 0)
                  Padding(
                    padding: const EdgeInsets.only(top: 4),
                    child: Row(
                      children: [
                        const Expanded(
                          child: Text(
                            'You saved',
                            style: TextStyle(
                              fontSize: 13.5,
                              color: HqColors.good,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                        Text(
                          m(r.discountTotal),
                          style: const TextStyle(
                            fontSize: 13.5,
                            color: HqColors.good,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ],
                    ),
                  ),
                const Divider(),
                const Text(kNotFiscalLine, style: HqText.tiny),
              ],
            ),
          ),
          const SizedBox(height: 20),
          if (ReceiptPrinter.supported) ...[
            SizedBox(
              width: double.infinity,
              child: FilledButton.icon(
                onPressed: _printing ? null : _print,
                icon: const Icon(Icons.print_rounded),
                label: Text(_hasPrinter ? 'Print receipt' : 'Choose a printer'),
              ),
            ),
            const SizedBox(height: 10),
          ],
          SizedBox(
            width: double.infinity,
            child: OutlinedButton.icon(
              onPressed: () => showShareSheet(context, receiptDoc(r)),
              icon: const Icon(Icons.ios_share_rounded),
              label: const Text('Share receipt'),
            ),
          ),
          const SizedBox(height: 10),
          SizedBox(
            width: double.infinity,
            child: FilledButton.tonal(
              onPressed: () => Navigator.of(context).pop(),
              style: FilledButton.styleFrom(
                padding: const EdgeInsets.symmetric(vertical: 15),
              ),
              child: const Text('New sale'),
            ),
          ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Receipt printer setting
// ---------------------------------------------------------------------------

class ReceiptPrinterScreen extends StatefulWidget {
  const ReceiptPrinterScreen({super.key});

  @override
  State<ReceiptPrinterScreen> createState() => _ReceiptPrinterScreenState();
}

class _ReceiptPrinterScreenState extends State<ReceiptPrinterScreen> {
  List<BtPrinter> _paired = const [];
  BtPrinter? _saved;
  int _width = 32;
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _refresh();
  }

  Future<void> _refresh() async {
    setState(() => _loading = true);
    final paired = await ReceiptPrinter.paired();
    final saved = await ReceiptPrinter.saved();
    final width = await ReceiptPrinter.width();
    if (!mounted) return;
    setState(() {
      _paired = paired;
      _saved = saved;
      _width = width;
      _loading = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Receipt printer', style: HqText.title),
        actions: [
          IconButton(
            tooltip: 'Look again',
            onPressed: _loading ? null : _refresh,
            icon: const Icon(Icons.refresh_rounded),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(20, 8, 20, 24),
        children: [
          const Text(
            'Pair the printer in the phone\'s Bluetooth settings first, then '
            'choose it here.',
            style: HqText.body,
          ),
          const SizedBox(height: 14),
          if (_loading)
            const Center(child: CircularProgressIndicator())
          else if (_paired.isEmpty)
            const HqCard(
              child: Text(
                'No paired printer found. Switch Bluetooth on, allow "Nearby '
                'devices" when the phone asks, pair the printer, then tap '
                'refresh.',
                style: HqText.body,
              ),
            )
          else
            HqCard(
              child: RadioGroup<String>(
                groupValue: _saved?.address,
                onChanged: (a) async {
                  final p = _paired.firstWhere((x) => x.address == a);
                  await ReceiptPrinter.save(p);
                  if (mounted) setState(() => _saved = p);
                },
                child: Column(
                  children: [
                    for (final p in _paired)
                      RadioListTile<String>(
                        contentPadding: EdgeInsets.zero,
                        value: p.address,
                        title: Text(p.name),
                        subtitle: Text(p.address, style: HqText.tiny),
                      ),
                  ],
                ),
              ),
            ),
          const SizedBox(height: 18),
          const SectionLabel(text: 'PAPER WIDTH'),
          const SizedBox(height: 8),
          SegmentedButton<int>(
            segments: const [
              ButtonSegment(value: 32, label: Text('58 mm')),
              ButtonSegment(value: 48, label: Text('80 mm')),
            ],
            selected: {_width},
            onSelectionChanged: (s) async {
              await ReceiptPrinter.saveWidth(s.first);
              if (mounted) setState(() => _width = s.first);
            },
          ),
          if (_saved != null) ...[
            const SizedBox(height: 18),
            TextButton(
              onPressed: () async {
                await ReceiptPrinter.save(null);
                if (mounted) setState(() => _saved = null);
              },
              child: const Text('Forget this printer'),
            ),
          ],
        ],
      ),
    );
  }
}
