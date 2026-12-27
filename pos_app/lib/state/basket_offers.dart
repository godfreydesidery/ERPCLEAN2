import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/api/api_exception.dart';
import '../l10n/l10n.dart';
import '../models/offers.dart';
import '../offline/offline_controller.dart';
import '../offline/offline_providers.dart';
import 'app_controller.dart';
import 'cart_controller.dart';
import 'providers.dart';

/// What the till knows about offers (ERP ADR-0086).
class OffersState {
  const OffersState({this.enabled = false, this.asking = false, this.problem});

  /// The company uses offers: every basket is then priced by the server.
  final bool enabled;
  final bool asking;

  /// Why the basket on screen could not be priced.
  final String? problem;
}

/// Prices the basket with the server's quote and keeps it current. On an older
/// server, or while the company has offers switched off, it does nothing and the
/// till sells as before.
class BasketOffers extends Notifier<OffersState> {
  static const Duration ttl = Duration(minutes: 5);
  static const Duration _pause = Duration(milliseconds: 150);

  /// The server honours its quote for 15 minutes; ask again well before that.
  static const Duration quoteLife = Duration(minutes: 10);

  TillOffers? _known;
  String? _scope;
  DateTime? _readAt;
  Timer? _debounce;
  int _turn = 0;
  String? _failedKey;

  CartController get _cart => ref.read(cartProvider.notifier);
  bool get _offline => ref.read(offlineControllerProvider).offline;

  @override
  OffersState build() {
    ref.onDispose(() => _debounce?.cancel());
    ref.listen(cartProvider, (_, _) => _onBasket());
    ref.listen(offlineControllerProvider.select((s) => s.offline), (_, _) {
      _cart.dropQuote();
      // Back online, the offers are read again at the register's next look.
      _readAt = null;
      _offline ? refresh() : _onBasket();
    });
    return const OffersState();
  }

  /// Reads whether the company uses offers. Cheap to call often: the server is
  /// asked again only after [ttl].
  Future<void> refresh({bool force = false}) async {
    final ctx = ref.read(appControllerProvider).context;
    if (ctx == null) return;
    final scope = '${ctx.companyId}|${ctx.branchUid}';
    if (scope != _scope) {
      _scope = scope;
      _known = null;
      _readAt = null;
    }
    if (_offline) {
      _set(_saved(ctx.companyId, ctx.branchUid));
      return;
    }
    final at = _readAt;
    if (!force && at != null && DateTime.now().difference(at) < ttl) return;
    try {
      final read = await ref
          .read(offerServiceProvider)
          .offers(ctx.companyId)
          .timeout(const Duration(seconds: 8));
      if (!ref.mounted || scope != _scope) return;
      _readAt = DateTime.now();
      _set(read ?? const TillOffers());
    } catch (e) {
      debugPrint('POS could not read the offers: $e');
      // A till that knew the company uses offers must not forget it.
      if (ref.mounted && _known == null) {
        _set(_saved(ctx.companyId, ctx.branchUid) ?? const TillOffers());
      }
    }
  }

  TillOffers? _saved(String companyId, String branchUid) {
    final snap = ref.read(offlineCatalogProvider).snapshot;
    return snap.companyId == companyId && snap.branchUid == branchUid ? snap.offers : null;
  }

  void _set(TillOffers? known) {
    _known = known;
    final on = known?.enabled ?? false;
    if (on != state.enabled) state = OffersState(enabled: on);
    if (!on) _cart.dropQuote();
    _onBasket();
  }

  void _onBasket() {
    _debounce?.cancel();
    final cart = ref.read(cartProvider);
    if (cart.isEmpty) {
      _failedKey = null;
      if (state.problem != null) state = OffersState(enabled: state.enabled);
      return;
    }
    if (!state.enabled || cart.quote != null || cart.hasUnpricedLine) return;
    if (_offline) {
      scheduleMicrotask(() {
        if (ref.mounted && _offline) _applyLocal();
      });
      return;
    }
    if (cart.customer == null || cart.basketKey == _failedKey) return;
    _debounce = Timer(_pause, _ask);
  }

  /// Makes sure the basket carries a price to pay by. Returns null when it does
  /// (or none is needed), else what to tell the cashier.
  Future<String?> ensure({Duration maxAge = quoteLife}) async {
    if (_known == null) await refresh();
    if (!ref.mounted || !state.enabled) return null;
    if (_offline) {
      _applyLocal();
      return null;
    }
    final quote = ref.read(cartProvider).quote;
    if (quote != null &&
        !quote.local &&
        DateTime.now().difference(quote.receivedAt) < maxAge) {
      return null;
    }
    _debounce?.cancel();
    return _ask();
  }

  /// Forgets the price the server no longer honours, so [ensure] asks again.
  void priceChanged() {
    _failedKey = null;
    _cart.dropQuote();
  }

  Future<String?> _ask() async {
    final session = ref.read(appControllerProvider).shift;
    final cart = ref.read(cartProvider);
    if (session == null || cart.isEmpty) return null;
    final key = cart.basketKey;
    final turn = ++_turn;
    state = OffersState(enabled: true, asking: true, problem: state.problem);
    String? problem;
    try {
      final quote = await ref
          .read(offerServiceProvider)
          .quote(cart.quoteRequest(session.uid))
          .timeout(const Duration(seconds: 15));
      if (!ref.mounted) return null;
      if (turn != _turn || ref.read(cartProvider).basketKey != key) {
        // The basket moved on; its own question is on the way.
        if (turn == _turn) state = const OffersState(enabled: true);
        return L10n.ui.offerPriceNotReady;
      }
      if (quote == null || !quote.offersEnabled) {
        _known = const TillOffers();
        state = const OffersState();
        _cart.dropQuote();
        return null;
      }
      if (!_cart.applyQuote(quote, key)) problem = L10n.ui.offerPriceNotReady;
    } on ApiException catch (e) {
      problem = e.isNetwork || e.statusCode == null || e.statusCode! >= 500
          ? L10n.ui.offerPriceNotReady
          : e.message;
    } catch (_) {
      problem = L10n.ui.offerPriceNotReady;
    }
    if (!ref.mounted) return null;
    if (turn == _turn) {
      _failedKey = problem == null ? null : key;
      state = OffersState(enabled: true, problem: problem);
    }
    return problem;
  }

  void _applyLocal() {
    final cart = ref.read(cartProvider);
    final known = _known;
    if (known == null || cart.isEmpty || cart.hasUnpricedLine) return;
    final now = ref.read(offlineControllerProvider.notifier).now;
    _cart.applyQuote(offlineQuote(cart, known, now), cart.basketKey);
  }
}

final basketOffersProvider =
    NotifierProvider<BasketOffers, OffersState>(BasketOffers.new);

/// The basket priced on the till, without internet: the best single price-off
/// per line. Mirrors the server's `OfferCalculator` and `SaleOfferApplier`.
BasketQuote offlineQuote(CartState cart, TillOffers known, DateTime now) {
  final minor = minorUnitsFor(cart.currency);
  final at = now.toLocal();
  final running = known.currency.isNotEmpty && known.currency != cart.currency
      ? const <TillOffer>[]
      : ([for (final o in known.offers) if (o.openAt(at)) o]
        ..sort((a, b) {
          final p = b.priority.compareTo(a.priority);
          return p != 0 ? p : a.uid.compareTo(b.uid);
        }));
  final lines = [for (final l in cart.activeLines) _offlineLine(l, running, minor)];
  return BasketQuote(
    lines: lines,
    offerSaving: lines.fold(0, (s, l) => s + l.offerSaving),
    gross: lines.fold(0, (s, l) => s + l.gross),
    receivedAt: now,
    local: true,
  );
}

QuotedLine _offlineLine(CartLine l, List<TillOffer> running, int minor) {
  final inclusive = l.unitNetPrice == null;
  final price = l.unitNetPrice ?? l.unitPricePreview!;
  final value = price * l.quantity;
  TillOffer? best;
  var saving = 0.0;
  for (final o in running) {
    if (!o.covers(
        productId: l.product.id,
        unitId: l.unit.id,
        baseUnit: l.unit.uid == l.product.baseUnitUid)) {
      continue;
    }
    final raw = switch (o.effect) {
      'PERCENT_DISCOUNT' => value * o.effectValue / 100,
      'AMOUNT_DISCOUNT' => o.effectValue * l.quantity,
      'OVERRIDE_PRICE' => (price - o.effectValue) * l.quantity,
      _ => 0.0,
    };
    final off = math.min(roundMinor(math.max(0, raw), minor), value);
    if (off > saving + 1e-9) {
      best = o;
      saving = off;
    }
  }

  double grossOf(double inBasis) {
    final v = roundMinor(inBasis, minor);
    return inclusive ? v : v + roundMinor(v * l.vatFraction, minor);
  }

  var quantity = l.quantity;
  if (best != null && l.saleAmount != null) {
    if (saving >= value) {
      best = null;
      saving = 0;
    } else {
      // The customer still pays the sum asked for, and gets more goods.
      final offerPrice = roundMinor(price * (value - saving) / value, 6);
      quantity = quantityForAmount(grossOf(value), inclusive ? null : offerPrice,
          inclusive ? offerPrice : null, l.vatFraction)!;
      saving = roundMinor(price * quantity, minor) - roundMinor(offerPrice * quantity, minor);
    }
  }
  return QuotedLine(
    unitPrice: price,
    priceInclusive: inclusive,
    quantity: quantity,
    gross: grossOf(price * quantity - saving - l.lineDiscountAmount),
    offerId: best?.id,
    offerUid: best?.uid,
    offerName: best?.name,
    offerDiscount: saving,
    offerSaving: inclusive ? saving : saving + roundMinor(saving * l.vatFraction, minor),
  );
}
