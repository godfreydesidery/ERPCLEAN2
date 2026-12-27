import 'dart:async';
import 'dart:ui' show AppExitResponse;

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/config/app_config.dart';
import '../../core/config/till_language.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/sale.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import 'display_link.dart';
import 'display_settings.dart';
import 'display_text.dart';

final displayPlatformProvider = Provider<DisplayPlatform>((ref) => const DisplayPlatform());

final customerDisplayProvider = Provider<CustomerDisplay>((ref) {
  final d = CustomerDisplay(ref.container, ref.watch(displayPlatformProvider));
  ref.onDispose(d.dispose);
  return d;
});

enum _Scene { idle, item, total, paid }

/// Tells the customer display what the till is doing (POS-G37, ERP ADR-0081).
///
/// It follows the basket and the sign-in state by itself; the payment screens
/// report the total and the finished sale. Nothing here returns a result to a
/// caller, waits, or throws: selling never depends on the display. While the
/// setting is off it listens to nothing and opens nothing.
class CustomerDisplay {
  CustomerDisplay(this._container, this._platform);

  final ProviderContainer _container;
  final DisplayPlatform _platform;

  /// How long PAID / CHANGE stays up when the cashier closes the receipt at
  /// once. The next item replaces it straight away.
  static const paidHold = Duration(seconds: 8);

  DisplaySettings _settings = const DisplaySettings();
  DisplaySender? _sender;
  List<ProviderSubscription<Object?>> _subscriptions = const [];
  AppLifecycleListener? _lifecycle;
  bool _disposed = false;

  /// The last settings change or test: they run one after the other, so two of
  /// them can never each open a port.
  Future<void> _turn = Future.value();

  _Scene _scene = _Scene.idle;
  CartState _shown = const CartState();
  bool _cartChanged = false;
  Object? _payment;
  DateTime _paidAt = DateTime(0);
  Timer? _paidTimer;
  String _shop = '';

  bool get supported => _platform.supported;
  bool get _on => _sender != null;

  /// Reads this till's setting and starts, restarts or stops accordingly.
  /// Called at start and after Setup saves.
  Future<void> reload() => _inTurn(_reload);

  Future<T> _inTurn<T>(Future<T> Function() f) {
    final done = _turn.then((_) => f());
    _turn = done.then((_) {}, onError: (_) {});
    return done;
  }

  Future<void> _reload() async {
    if (!supported || _disposed) return;
    try {
      final next = (await AppConfig.load()).customerDisplay;
      if (_disposed) return;
      if (_on && next == _settings) {
        // Nothing to restart; a test message may still be up.
        if (_scene == _Scene.idle) _guard(_idle);
        return;
      }
      await _stop();
      _settings = next;
      if (_disposed || !next.active) return;
      _connect();
      _shown = _container.read(cartProvider);
      _subscriptions = [
        _container.listen(cartProvider, (_, _) => _onCart()),
        _container.listen(
            appControllerProvider.select((s) => (s.phase, s.context?.company.name)), (_, _) => _onApp()),
        _container.listen(tillLanguageProvider.select((l) => l.screen), (_, _) => _onApp()),
      ];
      _lifecycle = AppLifecycleListener(onExitRequested: () async {
        // Long enough to blank a working display, too short to be noticed.
        await _stop(wait: const Duration(milliseconds: 300));
        return AppExitResponse.exit;
      });
      _guard(_idle);
    } catch (e) {
      debugPrint('Customer display unavailable: $e');
    }
  }

  void _connect() => _sender = DisplaySender(
      _platform.open(_settings.port, _settings.baud, displayInit(_settings.kind)));

  Future<void> _stop({Duration wait = const Duration(seconds: 2)}) async {
    for (final s in _subscriptions) {
      s.close();
    }
    _subscriptions = const [];
    _lifecycle?.dispose();
    _lifecycle = null;
    _paidTimer?.cancel();
    _payment = null;
    _scene = _Scene.idle;
    final sender = _sender;
    _sender = null;
    await sender?.close(
        last: displayClear(_settings.kind, lights: _settings.lights), wait: wait);
  }

  void dispose() {
    _disposed = true;
    unawaited(_stop());
  }

  /// Sends the test message with [settings] as typed in Setup, saved or not.
  /// True when the port took it — whether it can be read is for a person to see.
  Future<bool> test(DisplaySettings settings) => _inTurn(() => _test(settings));

  Future<bool> _test(DisplaySettings settings) async {
    // The running display may hold the very port being tested.
    final running = _sender;
    if (running != null) {
      _sender = null;
      await running.close();
    }
    var ok = false;
    try {
      final link = _platform.open(settings.port, settings.baud, displayInit(settings.kind));
      try {
        ok = await link
            .send(displayBytes(settings.kind, const DisplayTest(), lights: settings.lights))
            .timeout(const Duration(seconds: 5), onTimeout: () => false);
      } finally {
        await link.close().timeout(const Duration(seconds: 2), onTimeout: () {});
      }
    } catch (_) {
      ok = false;
    }
    // Back on the saved settings, unless the display was stopped meanwhile. The
    // test stays readable until the next message.
    if (running != null && _sender == null && _subscriptions.isNotEmpty) _connect();
    return ok;
  }

  // ---------------------------------------------------------------- payment

  /// [payment] identifies the open payment screen. Null [amount] = not known.
  void readyToPay(Object payment, double? amount, String currency) => _guard(() {
        _payment = payment;
        _go(_Scene.total,
            DisplayTotal(label: _t.poleTotal, amount: amount, decimals: minorUnitsFor(currency)));
      });

  /// The payment screen closed. After a sale [paid] has already taken over;
  /// otherwise the display goes back to the basket.
  void paymentClosed(Object payment) => _guard(() {
        if (_payment != payment) return;
        _payment = null;
        if (_scene == _Scene.total) _basket(_container.read(cartProvider), null);
      });

  /// A sale was completed. What went on account or was given free is between
  /// the shop and the customer: those show no paid amount.
  void paid(Receipt receipt) => _guard(() {
        final invoice = receipt.invoice;
        final decimals = minorUnitsFor(invoice.currency);
        final free = receipt.payments.any((p) => p.tenderType == TenderType.complimentary);
        // With no payments loaded only the cash given can prove it was all paid.
        final onAccount = receipt.onAccountAmount > 0 ||
            (receipt.payments.isEmpty &&
                (receipt.tenderedAmount ?? 0) + 0.005 < invoice.grossTotalAmount);
        final change = receipt.changeDue;
        _payment = null;
        _paidAt = DateTime.now();
        _go(
            _Scene.paid,
            free
                ? DisplayIdle(text: _t.poleThanks, decimals: decimals)
                : onAccount
                    ? DisplayTotal(
                        label: _t.poleTotal, amount: invoice.grossTotalAmount, decimals: decimals)
                    : DisplayPaid(
                        paidLabel: _t.polePaid,
                        paid: invoice.grossTotalAmount + change,
                        changeLabel: _t.poleChange,
                        change: change,
                        decimals: decimals));
      });

  /// The receipt of the last sale was closed.
  void saleEnded() => _guard(() {
        if (_scene != _Scene.paid) return;
        void next() {
          if (_scene == _Scene.paid) _basket(_container.read(cartProvider), null);
        }

        _paidTimer?.cancel();
        final left = paidHold - DateTime.now().difference(_paidAt);
        if (left <= Duration.zero) return next();
        _paidTimer = Timer(left, () => _guard(next));
      });

  // ----------------------------------------------------------- basket, shift

  /// Adding an item sets it and then its price in one go; waiting for the end
  /// of that turn sends the pair once.
  void _onCart() {
    if (_cartChanged) return;
    _cartChanged = true;
    scheduleMicrotask(() {
      _cartChanged = false;
      _guard(() {
        final before = _shown;
        final now = _container.read(cartProvider);
        _shown = now;
        // The payment screen has the display until it closes.
        if (_payment != null || !_atRegister) return;
        if (now.isEmpty) {
          // A finished sale empties the basket too: its CHANGE stays up.
          if (_scene == _Scene.item || _scene == _Scene.total) _idle();
          return;
        }
        if (_changed(before, now)) _basket(now, _changedLine(before, now));
      });
    });
  }

  void _onApp() => _guard(() {
        if (!_atRegister) {
          _payment = null;
          _idle();
        } else if (_scene == _Scene.idle) {
          _idle();
        }
      });

  bool get _atRegister => _container.read(appControllerProvider).phase == AppPhase.register;

  void _basket(CartState cart, CartLine? line) {
    if (cart.isEmpty) return _idle();
    final decimals = minorUnitsFor(cart.currency);
    final total = cart.hasUnpricedLine ? null : cart.previewSubtotal;
    _go(
        _Scene.item,
        line == null
            ? DisplayTotal(label: _t.poleTotal, amount: total, decimals: decimals)
            : DisplayItem(
                name: line.product.name,
                quantity: line.shownQuantity,
                unitPrice: line.shownUnitPrice,
                lineTotal: line.unitPricePreview == null ? null : line.previewGross,
                runningTotal: total,
                decimals: decimals));
  }

  static bool _same(CartLine a, CartLine b) =>
      a.quantity == b.quantity &&
      a.unit.id == b.unit.id &&
      a.unitPricePreview == b.unitPricePreview &&
      a.previewGross == b.previewGross;

  static bool _changed(CartState before, CartState now) {
    final old = {for (final l in before.activeLines) l.localId: l};
    return before.currency != now.currency ||
        old.length != now.lineCount ||
        now.activeLines.any((l) => old[l.localId] == null || !_same(old[l.localId]!, l));
  }

  /// The line to show: the one added or changed, the last of them when there
  /// are several. Null when a line was only taken away — the total is then what
  /// changed for the customer.
  static CartLine? _changedLine(CartState before, CartState now) {
    final old = {for (final l in before.activeLines) l.localId: l};
    CartLine? found;
    for (final l in now.activeLines) {
      final was = old[l.localId];
      if (was == null || !_same(was, l)) found = l;
    }
    return found;
  }

  void _idle() {
    final app = _container.read(appControllerProvider);
    final name = app.context?.company.name;
    if (name != null) _shop = name;
    _go(
        _Scene.idle,
        DisplayIdle(
            text: _settings.idleText.trim().isEmpty ? _shop : _settings.idleText,
            welcome: _t.poleWelcome,
            decimals: minorUnitsFor(app.currency)));
  }

  // ----------------------------------------------------------------- sending

  AppLocalizations get _t => L10n.of(_container.read(tillLanguageProvider).screen);

  void _go(_Scene scene, DisplayMessage message) {
    _paidTimer?.cancel();
    _scene = scene;
    _sender?.show(displayBytes(_settings.kind, message, lights: _settings.lights));
  }

  /// Runs [f] only while a display is set up, and keeps any fault in it away
  /// from the sale that called.
  void _guard(void Function() f) {
    if (!_on || _disposed) return;
    try {
      f();
    } catch (e) {
      debugPrint('Customer display: $e');
    }
  }
}

/// Wraps a payment screen: shows its [amount] to the customer while it is open
/// and follows it when it changes (a discount, for example).
class CustomerDisplayTotal extends ConsumerStatefulWidget {
  const CustomerDisplayTotal(
      {super.key, required this.amount, required this.currency, required this.child});

  /// Null while the till does not know the total yet.
  final double? amount;
  final String currency;
  final Widget child;

  @override
  ConsumerState<CustomerDisplayTotal> createState() => _CustomerDisplayTotalState();
}

class _CustomerDisplayTotalState extends ConsumerState<CustomerDisplayTotal> {
  late final CustomerDisplay _display = ref.read(customerDisplayProvider);

  @override
  void initState() {
    super.initState();
    _display.readyToPay(this, widget.amount, widget.currency);
  }

  @override
  void didUpdateWidget(CustomerDisplayTotal old) {
    super.didUpdateWidget(old);
    // Once paid, the screen is redrawn with the emptied basket while it fades
    // out: that zero is not a total.
    if (!(ModalRoute.of(context)?.isActive ?? true)) return;
    if (old.amount != widget.amount || old.currency != widget.currency) {
      _display.readyToPay(this, widget.amount, widget.currency);
    }
  }

  @override
  void dispose() {
    _display.paymentClosed(this);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
