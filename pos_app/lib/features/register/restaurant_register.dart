import 'dart:async';

import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/config/till_language.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/catalog.dart';
import '../../models/restaurant.dart';
import '../../offline/offline_controller.dart';
import '../../services/restaurant_service.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/price_cache.dart';
import '../../state/providers.dart';
import '../../state/sold_out_store.dart';
import '../../widgets/category_bar.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import '../payment/payment_sheet.dart';
import '../receipt/receipt_view.dart';
import '../restaurant/bookings.dart';
import '../restaurant/delivery.dart';
import '../restaurant/restaurant_dialogs.dart';
import '../restaurant/restaurant_printing.dart';
import '../restaurant/slip_text.dart';
import '../restaurant/sold_out.dart';
import '../restaurant/station_print_agent.dart';
import '../restaurant/tips.dart';
import 'variant_picker.dart';

/// Restaurant register (ERP ADR-0065): the floor, then one order at a time.
///
/// Order → **Send** (a slip per station: food to the kitchen, drinks to the
/// bar) → **Bill** (printed here, at the cashier; not a receipt) → **Pay** (the
/// order becomes a POS sale, the receipt prints, the table is free again).
///
/// The open order lives on the ERP, never on this till: every action asks the
/// server and redraws from its answer, so a restart loses nothing and another
/// device sees the same table.
/// Who is serving the order on screen, for the server and the ownership rule;
/// null for a cashier or manager acting on their own.
///
/// * "Ask every time": whoever confirmed with their password ([confirmed]).
/// * A waiter signed in on their own: themselves.
/// * A shared till: the waiter signed in with "Who's serving?" ([servingUid]),
///   whether the till asks before a new order or the cashier chose to sign them
///   in. Tulia Cafe 2026-11-01: on "Don't ask" the till showed "Serving: samwel"
///   but opened the order as the cashier, so the bill named the cashier.
String? actingWaiterUid({
  required WaiterPrompt prompt,
  required bool waiterLogin,
  required bool sharedTill,
  required String? meUid,
  required ({String uid, bool cashier})? confirmed,
  required String? Function() servingUid,
}) {
  if (prompt == WaiterPrompt.everyTable && confirmed != null) {
    return confirmed.cashier ? null : confirmed.uid;
  }
  if (waiterLogin) return meUid;
  if (sharedTill && prompt != WaiterPrompt.everyTable) return servingUid();
  return null;
}

class RestaurantRegister extends ConsumerStatefulWidget {
  const RestaurantRegister({super.key});
  @override
  ConsumerState<RestaurantRegister> createState() => _RestaurantRegisterState();
}

enum _Load { loading, ready, error, forbidden, unsupported }


class _RestaurantRegisterState extends ConsumerState<RestaurantRegister> {
  // ---------------------------------------------------------------- floor
  _Load _load = _Load.loading;

  /// Why the saved floor could not be shown, while offline.
  String? _loadProblem;
  List<RestaurantTable> _tables = const [];
  List<RestaurantOrder> _live = const [];

  /// The floor shows the Orders board (every open order with its items, as at
  /// Cafe Tulia's old till) instead of the table tiles.
  bool _boardView = false;

  /// The board shows today's completed (paid) bills instead of the open ones.
  bool _completedView = false;
  List<PaidOrder> _paidToday = const [];

  /// Keeps the floor current while it is on screen: orders opened or added to
  /// on other devices appear without pressing Refresh.
  Timer? _floorTicker;
  static const _floorEvery = Duration(seconds: 20);
  List<PrepStation> _stations = const [];

  /// The menu's choices (ADR-0066 D-4), and which items ask them (product uid →
  /// group uids). Empty against a server without them.
  List<ModifierGroup> _groups = const [];
  Map<String, List<String>> _links = const {};

  /// Round 6 (ADR-0085). The settings are null on an older server, which then
  /// has no tips, charges or cooked question either; riders null = no
  /// deliveries. Each is asked once and stays hidden after a "no such thing".
  RestaurantSettings? _settings;
  List<Rider>? _riders;
  bool _bookings = false;
  final Set<String> _asked = {};

  // ---------------------------------------------------------------- order
  RestaurantOrder? _order;
  bool _busy = false;

  /// The ticket action under way ('send', 'fire', 'bill'), for its spinner. It
  /// spans the request AND the printing that follows, which [_busy] does not.
  String? _doing;

  /// Runs [body] as [what]; a nested action (Bill sending pending items first)
  /// keeps the outer one's spinner.
  Future<void> _doingWhile(String what, Future<void> Function() body) async {
    if (_doing != null) return body();
    setState(() => _doing = what);
    try {
      await body();
    } finally {
      if (mounted) setState(() => _doing = null);
    }
  }

  // ---------------------------------------------------------------- menu
  final _q = TextEditingController();
  List<Product> _menu = const [];

  /// Everything the menu read returned, and the tiles that stand for a whole
  /// variant group (#489).
  List<Product> _hits = const [];
  Set<String> _groupTiles = const {};
  bool _menuLoading = true;

  /// The product categories, and the one the menu shows (null = all).
  List<String> _categories = const [];
  String? _category;
  Timer? _debounce;

  /// Products seen on the menu, by id — for the age question at payment.
  final Map<String, Product> _seen = {};

  final _printing = const RestaurantPrinting();

  RestaurantService get _svc => ref.read(restaurantServiceProvider);

  /// This till runs the restaurant without internet now (ERP ADR-0085 D).
  bool get _offline => ref.read(offlineControllerProvider).restaurantOffline;

  /// The orders taken without internet are still on their way to the server.
  bool get _locked => ref.read(offlineControllerProvider).floorLocked;

  /// Waiters picked by name only while offline: their orders say so (D-8).
  final Set<String> _unconfirmed = {};

  /// Says why nothing happened when [offline] stops an action, before anyone is
  /// asked a question or sent for a manager.
  bool _stopped(String Function(AppLocalizations t) why) {
    if (!_offline) return false;
    showToast(context, why(context.l10n));
    return true;
  }

  bool _needsInternet() => _stopped((t) => t.restOffNeedsInternet);
  bool _needsManager() => _stopped((t) => t.restOffNeedsManager);
  bool _notPossible() => _stopped((t) => t.restOffNotPossible);

  /// Only a till with an open shift takes money; a waiter's device does not.
  bool get _canTakePayment {
    final app = ref.read(appControllerProvider);
    return app.shift != null && app.can(Perms.saleCreate);
  }
  String get _companyId => ref.read(appControllerProvider).context!.companyId;
  PriceCache get _prices => ref.read(priceCacheProvider);

  // ---------------------------------------------------------------- waiter (ADR-0066 D-8)

  /// The waiter signed in on this shared till, and when they last did something.
  ({String uid, String name})? _waiter;
  DateTime? _waiterAt;

  /// A waiter left signed in is signed out after this long untouched, so the next
  /// person's orders are not put under their name.
  static const Duration _waiterIdle = Duration(minutes: 3);

  /// Who is serving? on this till (Settings, ADR-0067 D-4).
  WaiterPrompt _prompt = WaiterPrompt.off;

  /// Team service: any waiter may work any table (Settings). Off = a table
  /// belongs to the waiter holding it (ADR-0067 D-3).
  bool _teamService = false;

  /// On "ask every time": who confirmed, with their password, for the order on
  /// screen. [cashier] when it was the signed-in cashier themselves.
  ({String uid, String name, bool cashier})? _actor;

  /// The Open orders list shows one waiter's orders, or everyone's (null).
  String? _waiterFilter;

  /// A waiter signed in on a shared till (their tile on the sign-in screen) is
  /// signed out after [_waiterIdle] untouched, so the next waiter finds the
  /// tiles and not someone else's floor (J COB 2026-10-30).
  Timer? _waiterLock;

  bool get _lockWhenIdle =>
      _prompt != WaiterPrompt.off && ref.read(appControllerProvider).isWaiter;

  void _armWaiterLock() {
    _waiterLock?.cancel();
    if (!_lockWhenIdle) return;
    _waiterLock = Timer(_waiterIdle, () {
      if (mounted) ref.read(appControllerProvider.notifier).logout();
    });
  }

  /// Prints the stations this device prints for, from every till (ADR-0066 D-6).
  StationPrintAgent? _agent;

  bool get _kitchenOnly => ref.read(appControllerProvider).isKitchenOnly;

  /// A shared till: the signed-in user is not a waiter on their own device.
  bool get _sharedTill {
    final app = ref.read(appControllerProvider);
    return !app.isWaiter && !app.isKitchenOnly;
  }

  @override
  void initState() {
    super.initState();
    if (_kitchenOnly) {
      _loadStationsOnly();
    } else {
      _loadFloor();
      _browse();
      _loadCategories();
      _floorTicker = Timer.periodic(_floorEvery, (_) => _refreshLive());
    }
    _applyDeviceSettings();
  }

  /// The offline state is told which order is on screen, so the till does not
  /// go back online in the middle of one.
  OfflineController? _ctrl;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _ctrl ??= ref.read(offlineControllerProvider.notifier);
  }

  void _setOrder(RestaurantOrder? o) {
    _order = o;
    // After the frame: this runs inside setState, and it changes a provider.
    WidgetsBinding.instance.addPostFrameCallback((_) => _ctrl?.orderOnScreen(o != null));
  }

  /// The till went offline, came back, or was unlocked: the same screen, now
  /// read from the other side.
  Future<void> _sideChanged(OfflineState? was, OfflineState now) async {
    if (_kitchenOnly) return;
    if (was?.restaurantOffline == now.restaurantOffline && was?.floorLocked == now.floorLocked) {
      return;
    }
    if (now.floorLocked) {
      if (_order != null) setState(() => _setOrder(null));
      return;
    }
    // Waiters who only gave a name are asked properly again.
    if (!now.restaurantOffline && _unconfirmed.contains(_waiter?.uid)) _signOutWaiter();
    if (!now.restaurantOffline) _unconfirmed.clear();
    final open = _order;
    if (open != null) {
      try {
        final fresh = await _svc.get(open.uid);
        if (!mounted) return;
        if (_order?.uid == open.uid) _showOrder(fresh);
      } on ApiException catch (_) {
        if (!mounted) return;
        setState(() => _setOrder(null));
      }
    }
    await _loadFloor();
    unawaited(_browse());
  }

  @override
  void dispose() {
    final ctrl = _ctrl;
    if (_order != null && ctrl != null) {
      WidgetsBinding.instance.addPostFrameCallback((_) => ctrl.orderOnScreen(false));
    }
    _debounce?.cancel();
    _floorTicker?.cancel();
    _waiterLock?.cancel();
    _q.dispose();
    _agent?.dispose();
    super.dispose();
  }

  /// Reads this device's settings: waiter prompt, and whether to run the agent.
  Future<void> _applyDeviceSettings() async {
    final cfg = await AppConfig.load();
    if (!mounted) return;
    setState(() {
      _prompt = cfg.waiterPrompt;
      _teamService = cfg.teamService;
    });
    _armWaiterLock();
    if (cfg.agentStations.isEmpty) {
      _agent?.stop();
      return;
    }
    _agent ??= StationPrintAgent(
        fetch: (station, since) => _svc.stationSlips(station, since: since));
    _agent!.start();
    if (mounted) setState(() {});
  }

  Future<void> _openSettings() async {
    final app = ref.read(appControllerProvider);
    // Who is serving and team service are controls over waiters: managers set them.
    final manager = app.can(Perms.restaurantSetupManage);
    await showStationPrinters(context, _stations,
        allowWaiterSetting: !_kitchenOnly && manager,
        allowRestaurantOnly: manager);
    await _applyDeviceSettings();
    await ref.read(appControllerProvider.notifier).reloadDeviceSettings();
  }

  /// The signed-in waiter's uid — or null once they have been idle too long.
  String? get _waiterUid {
    final w = _waiter;
    final at = _waiterAt;
    if (w == null || at == null) return null;
    if (DateTime.now().difference(at) > _waiterIdle) {
      _waiter = null;
      return null;
    }
    _waiterAt = DateTime.now();
    return w.uid;
  }

  /// Who is serving: signed in with their PIN — or, without internet, only
  /// picked by name, because the till cannot check a PIN (ADR-0085 D-8).
  Future<({String uid, String name})?> _askWaiter({RestaurantWaiter? include}) async {
    if (!_offline) return askWaiterSignIn(context, ref, include: include);
    final cfg = await AppConfig.load();
    if (!mounted) return null;
    final others = cfg.waiters.where((w) => w.uid != include?.uid).toList();
    if (others.isEmpty && include == null) {
      showToast(context, context.l10n.restRegNoOtherWaiters);
      return null;
    }
    final w = await pickWaiter(context, context.l10n.restRegWhoServing, [?include, ...others]);
    if (w == null) return null;
    if (w.uid != ref.read(appControllerProvider).me?.uid) _unconfirmed.add(w.uid);
    return (uid: w.uid, name: w.name);
  }

  Future<bool> _signInWaiter() async {
    final w = await _askWaiter();
    if (w == null || !mounted) return false;
    setState(() {
      _waiter = w;
      _waiterAt = DateTime.now();
    });
    showToast(context, context.l10n.restRegWaiterServing(w.name), ok: true);
    return true;
  }

  void _signOutWaiter() => setState(() {
        _waiter = null;
        _waiterAt = null;
      });

  /// Before a new order on a shared till that asks who is serving.
  Future<bool> _ensureWaiter() async {
    if (!_sharedTill || _prompt != WaiterPrompt.newOrder || _waiterUid != null) return true;
    return _signInWaiter();
  }

  /// "Ask every time a table is opened" (ADR-0067 D-4): name and password for
  /// this order, every time. The signed-in cashier is a tile too and confirms
  /// with their own password — the till never guesses who is standing at it.
  /// False when backed out.
  Future<bool> _confirmActor() async {
    if (_prompt != WaiterPrompt.everyTable) return true;
    final app = ref.read(appControllerProvider);
    final me = app.me;
    final self = me == null
        ? null
        : RestaurantWaiter(
            uid: me.uid,
            name: app.isWaiter ? me.displayName : context.l10n.restRegCashierTile(me.displayName),
            username: me.username);
    final w = await _askWaiter(include: self);
    if (w == null || !mounted) return false;
    setState(() => _actor = (uid: w.uid, name: w.name, cashier: !app.isWaiter && w.uid == me?.uid));
    return true;
  }

  /// The waiter acting on the order on screen, for the ownership rule — or null
  /// for a cashier or manager acting on their own, who may work any table.
  String? get _actingWaiterUid {
    final app = ref.read(appControllerProvider);
    final actor = _actor;
    return actingWaiterUid(
      prompt: _prompt,
      waiterLogin: app.isWaiter,
      sharedTill: _sharedTill,
      meUid: app.me?.uid,
      confirmed: actor == null ? null : (uid: actor.uid, cashier: actor.cashier),
      // Read only when it decides the answer: the getter also refreshes the idle clock.
      servingUid: () => _waiterUid,
    );
  }

  /// The waiter the server records as serving (open, send, fire): a waiter
  /// other than the signed-in user, re-verified there.
  String? get _serverWaiterUid {
    final acting = _actingWaiterUid;
    final me = ref.read(appControllerProvider).me;
    return acting == null || acting == me?.uid ? null : acting;
  }

  /// The order on screen belongs to another waiter (ADR-0067 D-3): it opens
  /// read-only unless the till runs team service.
  bool get _ro {
    final o = _order;
    final acting = _actingWaiterUid;
    if (o == null || _teamService || acting == null || o.waiterUid == null) return false;
    return o.waiterUid != acting;
  }

  /// Says why nothing happened when a waiter tries to change another's table.
  bool _lockedOut() {
    if (!_ro) return false;
    showToast(context,
        context.l10n.restRegServedByToast(_order!.waiterName));
    return true;
  }

  Future<void> _loadStationsOnly() async {
    setState(() => _load = _Load.loading);
    try {
      final stations = await _svc.listStations();
      if (!mounted) return;
      setState(() {
        _stations = stations;
        _load = _Load.ready;
      });
      unawaited(ref.read(soldOutProvider.notifier).refresh());
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _load = e.isForbidden ? _Load.forbidden : _Load.error);
    }
  }

  // ================================================================ data

  Future<void> _loadFloor() async {
    if (_locked) return;
    setState(() => _load = _Load.loading);
    try {
      final results = await Future.wait([
        _svc.listTables(),
        _svc.listLiveOrders(),
        _svc.listStations(),
      ]);
      if (!mounted) return;
      // Keep this till's waiter tiles current while someone is signed in.
      ref.read(appControllerProvider.notifier).refreshWaiterTiles();
      setState(() {
        _tables = (results[0] as List<RestaurantTable>).where((t) => t.active).toList();
        _live = results[1] as List<RestaurantOrder>;
        _stations = results[2] as List<PrepStation>;
        _load = _Load.ready;
      });
      _ensureKnown(_live);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _load = e.isForbidden
          ? _Load.forbidden
          : e.isNotFound
              ? _Load.unsupported
              : _Load.error);
      _loadProblem = _offline ? e.message : null;
      return;
    }
    await _loadChoices();
    await _loadExtras();
  }

  /// What this server offers of round 6. Best effort: a failed ask hides
  /// nothing that was there and is tried again on the next load.
  Future<void> _loadExtras() async {
    if (!mounted) return;
    unawaited(ref.read(soldOutProvider.notifier).refresh());
    Future<void> ask(String what, Future<void> Function() read) async {
      if (_asked.contains(what) || !mounted) return;
      try {
        await read();
        _asked.add(what);
      } catch (_) {}
    }

    await ask('settings', () async {
      final s = await _svc.settings();
      if (mounted) setState(() => _settings = s);
    });
    // Deliveries and bookings live on the server; asked for when it is back.
    if (_offline) return;
    await ask('riders', () async {
      final r = await _svc.listRiders();
      if (mounted) setState(() => _riders = r);
    });
    await ask('bookings', () async {
      final b = await _svc.listReservations(DateTime.now());
      if (mounted) setState(() => _bookings = b != null);
    });
  }

  /// Best effort: a menu without choices (or an older server) just adds plain.
  Future<void> _loadChoices() async {
    try {
      final groups = await _svc.listModifierGroups();
      final links = await _svc.listModifierLinks();
      if (mounted) {
        setState(() {
          _groups = groups;
          _links = links;
        });
      }
    } catch (_) {/* plain items only */}
  }

  /// The active groups [p] offers, in order.
  List<ModifierGroup> _groupsFor(Product p) {
    final uids = _links[p.uid] ?? const [];
    return [
      for (final uid in uids) ?_groups.where((g) => g.uid == uid).firstOrNull,
    ];
  }

  /// The quiet refresh behind [_floorTicker]: only while the floor is showing
  /// and nothing else is under way. A missed refresh is not worth a message —
  /// the next one tries again.
  Future<void> _refreshLive() async {
    // The sold-out badges follow the kitchen while an order is open too.
    if (mounted && _load == _Load.ready) {
      unawaited(ref.read(soldOutProvider.notifier).refresh());
    }
    if (!mounted || _order != null || _busy || _doing != null || _load != _Load.ready) return;
    if (_locked) return;
    try {
      final results = await Future.wait([_svc.listTables(), _svc.listLiveOrders()]);
      if (!mounted || _order != null) return;
      setState(() {
        _tables = (results[0] as List<RestaurantTable>).where((t) => t.active).toList();
        _live = results[1] as List<RestaurantOrder>;
      });
      _ensureKnown(_live);
      if (_boardView && _completedView) await _loadPaidToday();
    } catch (_) {}
  }

  Future<void> _loadPaidToday() async {
    try {
      final paid = await _svc.listPaidToday();
      if (!mounted) return;
      setState(() => _paidToday = paid);
      _ensureKnown([for (final p in paid) p.order]);
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    }
  }

  Future<void> _showPaidReceipt(PaidOrder p) async {
    final invoiceUid = p.order.salesInvoiceUid;
    if (invoiceUid == null) return;
    final receipt = await _run(() => ref
        .read(saleServiceProvider)
        .loadReceipt(invoiceUid, clientTxnId: 'reprint-$invoiceUid'));
    if (receipt == null || !mounted) return;
    await showReceiptSheet(context, ref, receipt, reprint: true);
  }

  /// Loads and prices the products on open orders that the menu has not, so the
  /// Orders board can price every line.
  Future<void> _ensureKnown(List<RestaurantOrder> orders) async {
    final missing = <String>{
      for (final o in orders)
        for (final l in o.activeLines)
          if (!_seen.containsKey(l.productId) && l.productUid != null) l.productUid!,
    };
    if (missing.isEmpty) return;
    final loaded = <Product>[];
    for (final uid in missing.take(40)) {
      try {
        final p = await ref.read(catalogServiceProvider).getProduct(uid);
        _seen[p.id] = p;
        loaded.add(p);
      } catch (_) {}
    }
    if (loaded.isNotEmpty && mounted) _refreshPrices(loaded);
  }

  Future<void> _loadCategories() async {
    try {
      final c = await ref.read(catalogServiceProvider).listCategories(_companyId);
      if (mounted) setState(() => _categories = c);
    } catch (_) {
      // No buttons; the menu and its search still work.
    }
  }

  void _pickCategory(String? c) {
    setState(() => _category = c);
    _filter(_q.text);
  }

  Future<void> _browse() async {
    try {
      final hits = await ref
          .read(catalogServiceProvider)
          .searchProducts(_companyId, category: _category, size: 120);
      _setMenu(hits);
    } catch (_) {
      if (mounted) setState(() => _menu = const []);
    }
    if (mounted) setState(() => _menuLoading = false);
  }

  void _filter(String q) {
    _debounce?.cancel();
    final s = q.trim();
    if (s.isEmpty) {
      _browse();
      return;
    }
    _debounce = Timer(const Duration(milliseconds: 250), () async {
      try {
        final hits = await ref
            .read(catalogServiceProvider)
            .searchProducts(_companyId, q: s, category: _category, size: 120);
        _setMenu(hits);
      } catch (_) {}
    });
  }

  void _setMenu(List<Product> hits) {
    if (!mounted) return;
    setState(() {
      final listed = collapseVariants(hits, _q.text);
      _hits = hits;
      _menu = listed.rows;
      _groupTiles = listed.groups;
      for (final p in hits) {
        _seen[p.id] = p;
      }
    });
    _refreshPrices(hits);
  }

  /// Prices the visible menu in one batch request from the ERP's own resolver,
  /// so a tile shows what the sale will charge.
  void _refreshPrices(List<Product> items) {
    if (items.isEmpty) return;
    final cart = ref.read(cartProvider);
    _prices
        .refreshFor(items.map((p) => p.uid),
            customerUid: cart.customer?.uid, currency: cart.currency)
        .then((_) {
      if (mounted) setState(() {});
    });
  }

  /// Runs one server action with the busy flag up, showing any refusal.
  Future<T?> _run<T>(Future<T> Function() action) async {
    if (_busy || _stoppedByLock()) return null;
    setState(() => _busy = true);
    try {
      return await action();
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
      return null;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// [_run] for putting [name] on an order: a sold-out refusal is said in the
  /// cashier's language, and a product with a count left is counted again.
  Future<T?> _runItem<T>(String name, String? productUid, Future<T> Function() action) async {
    if (_busy || _stoppedByLock()) return null;
    setState(() => _busy = true);
    try {
      final done = await action();
      if (ref.read(soldOutProvider).of(productUid) != null) {
        unawaited(ref.read(soldOutProvider.notifier).refresh());
      }
      return done;
    } on ApiException catch (e) {
      final said = await soldOutMessage(ref, e, productName: name, productUid: productUid);
      if (mounted) showToast(context, said ?? e.message);
      return null;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// An action that was still under way when the floor was locked.
  bool _stoppedByLock() {
    if (!_locked) return false;
    showToast(context, context.l10n.restOffSending);
    return true;
  }

  void _showOrder(RestaurantOrder o) => setState(() => _setOrder(o));

  Future<void> _backToFloor() async {
    setState(() {
      _setOrder(null);
      _actor = null;  // "ask every time": the next order asks again
    });
    // A paid sale cleared the price cache; re-price the menu for the next order.
    _refreshPrices(_hits);
    await _loadFloor();
  }

  // ================================================================ floor actions

  Future<void> _tapTable(RestaurantTable t) async {
    if (!await _confirmActor() || !mounted) return;
    final here = _live.where((o) => o.tableUid == t.uid).toList();
    if (here.length == 1) {
      final fresh = await _run(() => _svc.get(here.first.uid));
      if (fresh != null) _showOrder(fresh);
      return;
    }
    if (here.length > 1) {
      final pick = await pickOrderAtTable(context, t.name, here);
      if (pick == null || !mounted) return;
      final chosen = pick.order;
      if (chosen != null) {
        final fresh = await _run(() => _svc.get(chosen.uid));
        if (fresh != null) _showOrder(fresh);
        return;
      }
    }
    final booked = t.nextReservation;
    final guests =
        booked == null || here.isNotEmpty ? ReservedAnswer.others : await askReserved(context, t);
    if (guests == null || !mounted) return;
    if (guests == ReservedAnswer.theirs && _needsInternet()) return;
    if (!await _ensureWaiter() || !mounted) return;
    if (guests == ReservedAnswer.theirs) {
      final waiterUid = _serverWaiterUid;
      final opened = await _run(
          () => _svc.seatReservation(booked!.uid, tableUid: t.uid, waiterUid: waiterUid));
      if (opened != null) _showOrder(opened);
      return;
    }
    final asked = await askGuestCount(context, t.name);
    if (asked == null || !mounted) return;
    final waiterUid = _serverWaiterUid;
    final opened = await _run(() => _svc.open(
        tableUid: t.uid,
        guestCount: asked.guests == 0 ? null : asked.guests,
        waiterUid: waiterUid,
        waiterUnconfirmed: _unconfirmed.contains(waiterUid),
        customerName: asked.name));
    if (opened != null) _showOrder(opened);
  }

  Future<void> _newTakeaway() async {
    if (!await _confirmActor() || !mounted) return;
    if (!await _ensureWaiter() || !mounted) return;
    final waiterUid = _serverWaiterUid;
    final opened = await _run(() => _svc.open(
        waiterUid: waiterUid, waiterUnconfirmed: _unconfirmed.contains(waiterUid)));
    if (opened != null) _showOrder(opened);
  }

  /// A delivery order: who and where first, then the food (ADR-0085 C-4).
  Future<void> _newDelivery() async {
    if (_needsInternet()) return;
    if (!await _confirmActor() || !mounted) return;
    if (!await _ensureWaiter() || !mounted) return;
    final riders = await _run(_svc.listRiders);
    if (riders == null || !mounted) return;
    final answer = await askDelivery(context,
        riders: riders,
        currency: ref.read(cartProvider).currency,
        usualFee: _settings?.deliveryFeeAmount ?? 0);
    if (answer == null || !mounted) return;
    final waiterUid = _serverWaiterUid;
    final opened = await _run(() => _svc.open(
        waiterUid: waiterUid, customerName: answer.name, delivery: answer.info));
    if (opened != null) _showOrder(opened);
  }

  Future<void> _openDeliveries() async {
    if (_needsInternet()) return;
    final chosen = await showDeliveries(context, restricted: _hasRestricted);
    if (!mounted) return;
    chosen == null ? await _refreshLive() : await _openExisting(chosen);
  }

  /// The day's bookings; seating one opens its order.
  Future<void> _openBookings() async {
    if (_needsInternet()) return;
    if (!await _confirmActor() || !mounted) return;
    final opened =
        await showBookings(context, tables: _tables, waiterUid: () => _serverWaiterUid);
    if (!mounted) return;
    opened == null ? await _refreshLive() : _showOrder(opened);
  }

  /// Where a delivery order goes, the fee and the rider.
  Future<void> _changeDelivery() async {
    final order = _order;
    if (order == null || _needsInternet()) return;
    final riders = await _run(_svc.listRiders);
    if (riders == null || !mounted) return;
    final answer = await askDelivery(context,
        riders: riders, currency: ref.read(cartProvider).currency, order: order);
    if (answer == null || !mounted) return;
    final saved = await _run(() => _svc.changeDelivery(order.uid, answer.info));
    if (saved != null) _showOrder(saved);
  }

  /// Takes the service charge off with a reason, or puts it back (A-3).
  Future<void> _serviceCharge({required bool remove}) async {
    final order = _order;
    if (order == null || _needsManager()) return;
    final t = context.l10n;
    var reason = '';
    if (remove) {
      final asked = await askMoneyReason(context,
          title: t.chargeRemoveTitle, action: t.chargeRemove, hint: t.chargeRemoveHint);
      if (asked == null || !mounted) return;
      reason = asked;
    }
    final auth = await managerOrSelf(context, ref,
        action: GatedAction.serviceCharge,
        detail: remove
            ? '${order.orderNumber}: ${t.chargeRemove} — $reason'
            : '${order.orderNumber}: ${t.chargeRestore}');
    if (!auth.ok || !mounted) return;
    final changed = await _run(() => remove
        ? _svc.removeServiceCharge(order.uid, reason: reason, authorisedByUid: auth.uid)
        : _svc.restoreServiceCharge(order.uid, authorisedByUid: auth.uid));
    if (changed == null || !mounted) return;
    _showOrder(changed);
    showToast(context, remove ? t.chargeRemoved : t.chargeRestored, ok: true);
  }

  Future<void> _openExisting(RestaurantOrder o) async {
    if (!await _confirmActor() || !mounted) return;
    final fresh = await _run(() => _svc.get(o.uid));
    if (fresh != null) _showOrder(fresh);
  }

  // ================================================================ order actions

  /// The dish a tile stands for: itself, or the size/kind picked from its group.
  Future<Product?> _chosen(Product p) async {
    if (!_groupTiles.contains(p.uid)) return p;
    final cart = ref.read(cartProvider);
    final v = await chooseVariantOf(context, ref.read(catalogServiceProvider),
        companyId: _companyId,
        p: p,
        found: _hits,
        hint: _tilePrice,
        load: (all) => _prices.refreshFor(all.map((x) => x.uid),
            customerUid: cart.customer?.uid, currency: cart.currency));
    if (v == null || !mounted) return null;
    _seen[v.id] = v;
    return v;
  }

  /// A tap: straight onto the order, unless the item asks a choice ("Milk?").
  Future<void> _add(Product tile) async {
    if (_lockedOut()) return;
    final p = await _chosen(tile);
    if (p == null || !mounted || stoppedBySoldOut(context, ref, p)) return;
    if (_groupsFor(p).isNotEmpty) return _askChoices(p);
    await _addItem(p);
  }

  /// A long-press (or an item with choices): choices, course, hold and a note.
  Future<void> _addWithChoices(Product tile) async {
    if (_lockedOut()) return;
    final p = await _chosen(tile);
    if (p == null || !mounted || stoppedBySoldOut(context, ref, p)) return;
    await _askChoices(p);
  }

  Future<void> _askChoices(Product p) async {
    if (!mounted) return;
    final choice = await askItemChoices(context, p.name, _groupsFor(p));
    if (choice == null || !mounted) return;
    await _addItem(p,
        note: choice.note,
        optionUids: choice.optionUids,
        course: choice.course,
        held: choice.held);
  }

  Future<void> _addItem(Product p,
      {String? note, List<String> optionUids = const [], int? course, bool held = false}) async {
    final order = _order;
    if (order == null) return;
    final unit = ref.read(appControllerProvider).unitsByUid[p.baseUnitUid];
    if (unit == null) {
      showToast(context, context.l10n.restRegNoUsableUnit(p.name));
      return;
    }
    final updated = await _runItem(p.name, p.uid, () => _svc.addItem(order.uid,
        productId: p.id,
        unitId: unit.id,
        note: note,
        optionUids: optionUids,
        course: course,
        held: held));
    if (updated != null) _showOrder(updated);
  }

  /// Hold an unsent item back, or release it (ADR-0066 D-5).
  Future<void> _toggleHold(List<RestaurantOrderLine> row) =>
      _plan(row, held: !row.first.held);

  /// Moves an unsent item to the next course (1 → 2 → 3 → 1).
  Future<void> _nextCourse(List<RestaurantOrderLine> row) =>
      _plan(row, course: row.first.course % 3 + 1);

  Future<void> _plan(List<RestaurantOrderLine> row, {int? course, bool? held}) => _eachOf(
      row,
      (order, l) => _svc.changeItem(order, l.uid,
          quantity: l.quantity, note: l.note, course: course, held: held));

  /// Does the same to every line behind one row; stops at the first refusal.
  Future<void> _eachOf(List<RestaurantOrderLine> row,
      Future<RestaurantOrder> Function(String orderUid, RestaurantOrderLine l) action) async {
    final order = _order;
    if (order == null) return;
    for (final l in row) {
      final updated = await _run(() => action(order.uid, l));
      if (updated == null || !mounted) return;
      _showOrder(updated);
    }
  }

  /// Fires held items: the one course waiting, or the one the waiter picks.
  Future<void> _fire() => _doingWhile('fire', _fireNow);

  Future<void> _fireNow() async {
    final order = _order;
    if (order == null) return;
    final courses = order.lines
        .where((l) => l.isPending && l.held && !l.isAddOn)
        .map((l) => l.course)
        .toSet()
        .toList()
      ..sort();
    if (courses.isEmpty) return;
    final course = courses.length == 1 ? courses.first : await askFireCourse(context, courses);
    if (course == null || !mounted) return;
    final waiterUid = _serverWaiterUid;
    final res = await _run(() => _svc.fire(order.uid, course: course, waiterUid: waiterUid));
    if (res == null || !mounted) return;
    _showOrder(res.order);
    await _printSlips(res.slips, okMessage: context.l10n.restRegCourseSent(course));
  }

  Future<void> _changeQty(RestaurantOrderLine l, double delta) async {
    final order = _order;
    if (order == null) return;
    final next = l.quantity + delta;
    final updated = await _runItem(l.productName, l.productUid, () => next < 1
        ? _svc.removeItem(order.uid, l.uid)
        : _svc.changeItem(order.uid, l.uid, quantity: next, note: l.note));
    if (updated != null) _showOrder(updated);
  }

  Future<void> _remove(List<RestaurantOrderLine> row) =>
      _eachOf(row, (order, l) => _svc.removeItem(order, l.uid));

  Future<void> _send({bool quiet = false}) => _doingWhile('send', () => _sendNow(quiet: quiet));

  Future<void> _sendNow({bool quiet = false}) async {
    final order = _order;
    if (order == null) return;
    final waiterUid = _serverWaiterUid;
    final res = await _run(() => _svc.send(order.uid, waiterUid: waiterUid));
    if (res == null || !mounted) return;
    _showOrder(res.order);
    await _printSlips(res.slips, okMessage: quiet ? null : context.l10n.restRegSent);
  }

  /// Prints slips; reports the ones that failed with a reprint per station.
  /// [mode]: each slip once (Send, Fire, Void), or always ([SlipPrintMode.reprint]).
  Future<void> _printSlips(List<PrepSlip> slips,
      {String? okMessage, SlipPrintMode mode = SlipPrintMode.once}) async {
    if (slips.isEmpty) {
      if (okMessage != null && mounted) {
        showToast(context, context.l10n.restRegSentNoPrinter(okMessage));
      }
      return;
    }
    // A delivery slip says where it goes, even when the server left it out.
    final order = _order;
    if (order != null) slips = [for (final s in slips) s.forOrder(order)];
    final failures = await _printing.printSlips(slips, mode: mode);
    final unprinted = await _printing.handedOffSlips(slips);
    final handedOff = {for (final s in unprinted) s.stationName}.toList();
    if (!mounted) return;
    final t = context.l10n;
    // Without internet no other device can print it: somebody has to walk over.
    if (_offline && handedOff.isNotEmpty) {
      await showTellStations(context, unprinted);
      if (failures.isEmpty || !mounted) return;
    }
    if (failures.isEmpty) {
      // A shared till is where the station printers are normally chosen, so a
      // slip it did not print is a setup gap to point at. A waiter's own device
      // relies on a kitchen till printing for every device; saying so each time
      // would only nag.
      if (handedOff.isNotEmpty && _sharedTill) {
        final missing = stationList(handedOff, t);
        final action = okMessage ?? t.restRegSent;
        showToast(
            context,
            handedOff.length == 1
                ? t.restRegNotPrintedOne(action, missing)
                : t.restRegNotPrintedMany(action, missing),
            duration: const Duration(seconds: 6));
        return;
      }
      if (okMessage != null) {
        showToast(context,
            t.restRegSentTo(okMessage,
                stationList({for (final s in slips) s.stationName}.toList(), t)),
            ok: true);
      }
      return;
    }
    // Once, not reprint: on a till that also prints for every till, the
    // station feed may have printed the slip since; then this says Printed.
    await showSlipFailures(context, failures, (slip) async {
      final again = await _printing.printSlips([slip]);
      return again.isEmpty ? null : again.first.message;
    }, offline: _offline);
  }

  Future<void> _reprintLast() async {
    final order = _order;
    if (order == null) return;
    final slips = await _run(() => _svc.slips(order.uid));
    if (slips == null || !mounted) return;
    if (slips.isEmpty) {
      showToast(context, context.l10n.restRegNothingSent);
      return;
    }
    await _printSlips(slips,
        okMessage: context.l10n.restRegReprinted, mode: SlipPrintMode.reprint);
  }

  /// Unsent items before billing/paying: offer to send them first. Returns
  /// false when the cashier backed out.
  Future<bool> _offerSendFirst(String doing) async {
    final order = _order;
    if (order == null || order.pendingLineCount == 0) return true;
    final answer = await askSendFirst(context, order.pendingLineCount, doing);
    if (answer == null || !mounted) return false;
    if (answer == SendFirst.send) await _send(quiet: true);
    return mounted;
  }

  Future<void> _bill() => _doingWhile('bill', _billNow);

  Future<void> _billNow() async {
    final order = _order;
    if (order == null) return;
    if (order.activeLines.isEmpty) {
      showToast(context, context.l10n.restRegAddItemFirst);
      return;
    }
    if (!await _offerSendFirst('print the bill')) return;
    final cart = ref.read(cartProvider);
    final priced = await _run(() => _svc.bill(order.uid,
        customerId: cart.customer?.id, currency: cart.currency));
    if (priced == null || !mounted) return;
    final bill = priced.forOrder(order);
    final ctx = ref.read(appControllerProvider).context;
    final err = await _printing.printBill(bill, context: ctx);
    if (!mounted) return;
    final fresh = await _run(() => _svc.get(order.uid));
    if (fresh != null) _showOrder(fresh);
    if (!mounted) return;
    if (err == null) {
      showToast(context, context.l10n.restRegBillPrinted(formatAmount(bill.grossTotal)), ok: true);
      return;
    }
    // Not printed: show it on screen so the customer can still be told the total.
    await showBillPreview(context,
        text: buildBillText(bill,
            companyName: ctx?.company.name ?? 'OrbixPOS',
            branchName: ctx?.branch.name ?? '',
            width: 32,
            strings: ref.read(tillLanguageProvider).receiptStrings),
        printError: err,
        onPrintAgain: _bill);
  }

  Future<void> _pay() async {
    final order = _order;
    if (order == null) return;
    if (order.activeLines.isEmpty) {
      showToast(context, context.l10n.restRegAddItemFirst);
      return;
    }
    if (!await _offerSendFirst('take payment')) return;
    var current = _order!;
    // The amount due is the server's own price. A printed bill already carries
    // it; otherwise price the order now (nothing is printed).
    double? total = current.status == OrderStatus.billed ? current.billedTotal : null;
    BillCharges? charges;
    if (total != null && current.charges != null) {
      // The order itself does not carry the charge's amount: ask for the bill's
      // make-up. Without an answer the total is still right, only not split.
      final cart = ref.read(cartProvider);
      final uid = current.uid;
      charges = await _run<BillCharges?>(() async {
        try {
          return (await _svc.quote(uid, customerId: cart.customer?.id, currency: cart.currency))
              .charges;
        } on ApiException {
          return null;
        }
      });
      if (!mounted) return;
    }
    if (total == null) {
      final cart = ref.read(cartProvider);
      final priceFor = current;
      final bill = await _run(() => _svc.bill(priceFor.uid,
          customerId: cart.customer?.id, currency: cart.currency));
      if (bill == null || !mounted) return;
      total = bill.grossTotal;
      charges = bill.charges;
      current = await _run(() => _svc.get(priceFor.uid)) ?? current;
      if (!mounted) return;
    }
    final restricted = await _hasRestricted(current);
    if (!mounted) return;
    final receipt = await openRestaurantPaymentSheet(context, ref,
        RestaurantCheckout(
            order: current,
            total: total,
            hasRestricted: restricted,
            charges: charges,
            tips: _settings != null));
    if (!mounted) return;
    if (receipt != null) {
      await _backToFloor();
      return;
    }
    // Backed out or refused (e.g. prices changed): show the order as it is now.
    final uid = current.uid;
    final fresh = await _run(() => _svc.get(uid));
    if (fresh == null || !mounted) return;
    if (fresh.status == OrderStatus.paid) {
      await _backToFloor();
    } else {
      _showOrder(fresh);
    }
  }

  /// Whether any item on [order] is age-restricted — from the menu already
  /// loaded, else one product read per unknown item.
  Future<bool> _hasRestricted(RestaurantOrder order) async {
    for (final l in order.activeLines) {
      var p = _seen[l.productId];
      if (p == null && l.productUid != null) {
        try {
          final loaded = await ref.read(catalogServiceProvider).getProduct(l.productUid!);
          _seen[loaded.id] = loaded;
          p = loaded;
        } catch (_) {
          continue; // the server still checks; this only decides the question
        }
      }
      if (p != null && p.restrictedKind.isRestricted) return true;
    }
    return false;
  }

  /// A manager's approval when the cashier may not void alone. Returns
  /// `ok: false` when it was refused or backed out of.
  Future<({bool ok, String? uid})> _voidAuthority(String detail) async {
    final app = ref.read(appControllerProvider);
    if (app.can(Perms.restaurantOrderVoid)) return (ok: true, uid: null);
    final approval = await showManagerApproval(context, ref,
        action: GatedAction.restaurantVoid, detail: detail);
    final uid = approval?.authoriserUid?.trim();
    if (uid == null || uid.isEmpty) return (ok: false, uid: null);
    return (ok: true, uid: uid);
  }

  Future<void> _void(RestaurantOrderLine l) async {
    final order = _order;
    if (order == null || _needsManager()) return;
    final answer = await askVoid(context, l);
    if (answer == null || !mounted) return;
    VoidOutcome? outcome;
    if (_settings != null) {
      outcome = await askWasCooked(context);
      if (outcome == null || !mounted) return;
    }
    final auth = await _voidAuthority(
        '${formatAmount(answer.quantity, decimals: 0)} x ${l.productName} — ${answer.reason}');
    if (!auth.ok || !mounted) return;
    final res = await _run(() => _svc.voidItem(order.uid, l.uid,
        reason: answer.reason,
        quantity: answer.quantity < l.quantity ? answer.quantity : null,
        authorisedByUid: auth.uid,
        outcome: outcome));
    if (res == null || !mounted) return;
    _showOrder(res.order);
    await _printSlips(res.slips, okMessage: context.l10n.restRegVoidSent);
  }

  Future<void> _cancelOrder() async {
    final order = _order;
    if (order == null || _needsManager()) return;
    final anySent = order.lines.any((l) => l.isSent);
    final reason = await askCancelOrder(context, order, anySent: anySent);
    if (reason == null || !mounted) return;
    VoidOutcome? outcome;
    if (_settings != null && order.lines.any((l) => l.isSent && !l.isVoided)) {
      outcome = await askWasCooked(context);
      if (outcome == null || !mounted) return;
    }
    String? authUid;
    if (anySent) {
      final auth = await _voidAuthority(context.l10n.restRegCancelDetail(order.orderNumber, reason));
      if (!auth.ok || !mounted) return;
      authUid = auth.uid;
    }
    final res = await _run(() => _svc.cancel(order.uid,
        reason: reason.isEmpty ? null : reason, authorisedByUid: authUid, outcome: outcome));
    if (res == null || !mounted) return;
    await _printSlips(res.slips, okMessage: anySent ? context.l10n.restRegVoidSent : null);
    if (!mounted) return;
    showToast(context, context.l10n.restRegOrderCancelled(order.orderNumber), ok: true);
    await _backToFloor();
  }

  /// Split the bill by item (ADR-0066 D-2): the chosen items move to a new
  /// check at the same table, paid on its own. Splitting evenly is done at
  /// payment, with the ÷2 ÷3 ÷4 buttons.
  Future<void> _split() async {
    final order = _order;
    if (order == null || _notPossible()) return;
    if (order.activeLines.length < 2 && (order.activeLines.firstOrNull?.quantity ?? 0) < 2) {
      showToast(context, context.l10n.restRegNothingToSplit);
      return;
    }
    final items = await askSplit(context, order);
    if (items == null || items.isEmpty || !mounted) return;
    final res = await _run(() => _svc.split(order.uid, items));
    if (res == null || !mounted) return;
    _showOrder(res.original);
    showToast(context,
        context.l10n.restRegMovedToNewCheck(res.created.orderNumber),
        ok: true);
  }

  /// Merge another open order into this one (ADR-0066 D-3) — tables pushed
  /// together, or a takeaway that sat down.
  Future<void> _merge() async {
    final order = _order;
    if (order == null || _notPossible()) return;
    final live = await _run(() => _svc.listLiveOrders());
    if (live == null || !mounted) return;
    final other = await pickOrderToMerge(
        context, live.where((o) => o.uid != order.uid).toList());
    if (other == null || !mounted) return;
    final merged = await _run(() => _svc.merge(order.uid, other.uid));
    if (merged == null || !mounted) return;
    _showOrder(merged);
    showToast(context, context.l10n.restRegMerged(other.orderNumber, merged.orderNumber),
        ok: true);
  }

  /// Moves the order to another waiter (ADR-0067 D-2): a cashier or manager on
  /// their own, or a waiter with a manager's approval at the till.
  Future<void> _transfer() async {
    final order = _order;
    if (order == null || _notPossible()) return;
    final cfg = await AppConfig.load();
    if (!mounted) return;
    final others = cfg.waiters.where((w) => w.uid != order.waiterUid).toList();
    if (others.isEmpty) {
      showToast(context,
          context.l10n.restRegNoOtherWaiters);
      return;
    }
    final to = await pickWaiter(context, context.l10n.restRegMoveToWhichWaiter(order.whereIn(context.l10n)), others);
    if (to == null || !mounted) return;
    final acting = _actingWaiterUid;
    String? approver;
    if (acting != null) {
      final approval = await showManagerApproval(context, ref,
          action: GatedAction.restaurantTransfer,
          detail: '${order.where} · ${order.orderNumber}: ${order.waiterName} → ${to.name}');
      approver = approval?.authoriserUid?.trim();
      if (approver == null || approver.isEmpty || !mounted) return;
    }
    final moved = await _run(() => _svc.transfer(order.uid,
        toWaiterUid: to.uid, actingWaiterUid: acting, authorisedByUid: approver));
    if (moved == null || !mounted) return;
    _showOrder(moved);
    showToast(context, context.l10n.restRegNowServedBy(order.whereIn(context.l10n), to.name), ok: true);
  }

  /// Whose table it is (Tulia 2026-11-03): printed on the bill.
  Future<void> _customerName() async {
    final order = _order;
    if (order == null) return;
    final name = await askCustomerName(context, order);
    if (name == null || name == (order.customerName ?? '') || !mounted) return;
    final saved = await _run(() => _svc.setCustomerName(order.uid, name));
    if (saved != null) _showOrder(saved);
  }

  Future<void> _moveTable() async {
    final order = _order;
    if (order == null || !order.dineIn || _notPossible()) return;
    final target = await pickTable(context, _tables, exceptUid: order.tableUid);
    if (target == null || !mounted) return;
    if (target.nextReservation != null) {
      final go = await askReserved(context, target, moving: true);
      if (go == null || !mounted) return;
    }
    final moved = await _run(() => _svc.moveTo(order.uid, target.uid));
    if (moved != null) {
      _showOrder(moved);
      if (mounted) showToast(context, context.l10n.restRegMovedToTable(target.name), ok: true);
    }
  }

  // ================================================================ build

  /// Below this width (a tablet in portrait) the order screen shows the menu
  /// and the order as two tabs instead of side by side (ADR-0066 D-8).
  static const double _tabletBreakpoint = 900;

  @override
  Widget build(BuildContext context) {
    ref.listen(offlineControllerProvider, _sideChanged);
    // Every touch restarts a shared-till waiter's idle sign-out.
    return Listener(
      behavior: HitTestBehavior.translucent,
      onPointerDown: (_) {
        if (_waiterLock != null) _armWaiterLock();
      },
      child: Column(
        children: [
          // Shown only after a request has waited 5 s: a weak line otherwise
          // looks like a frozen till.
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: SlowWaitHint(active: _busy),
          ),
          Expanded(child: _screen()),
        ],
      ),
    );
  }

  Widget _screen() {
    if (_kitchenOnly) return _kitchenPrinter();
    final side = ref.watch(offlineControllerProvider.select((s) => (
          locked: s.floorLocked,
          down: s.serverDown && !s.offline,
          main: s.restaurantMain,
        )));
    if (side.locked) return const _SendingOrders();
    // Another device: a till that is not the main one, or a waiter's own on a
    // server that has main tills. An older server keeps the floor as it was.
    if (side.down &&
        (side.main == false ||
            (side.main == null && _settings != null && ref.read(appControllerProvider).isWaiter))) {
      return const UseMainTill();
    }
    final order = _order;
    if (order == null) return _floor();
    return LayoutBuilder(builder: (context, box) {
      // A phone held sideways is wide but short: tabs would leave the ticket no
      // room for its lines and PAY, so the two panes sit side by side there too.
      final landscapePhone = box.maxWidth >= 640 && box.maxHeight < 500;
      if (box.maxWidth >= _tabletBreakpoint || landscapePhone) {
        return Row(
          children: [
            Expanded(child: _menuPane()),
            SizedBox(width: landscapePhone ? 330 : 400, child: _ticket(order)),
          ],
        );
      }
      final count = order.activeLines.length;
      return DefaultTabController(
        length: 2,
        child: Column(
          children: [
            Material(
              color: AppColors.panel,
              child: TabBar(
                labelColor: AppColors.brandD,
                indicatorColor: AppColors.brand,
                tabs: [
                  Tab(icon: const Icon(Icons.restaurant_menu), text: context.l10n.restRegTabMenu),
                  Tab(
                      icon: const Icon(Icons.receipt_long_outlined),
                      text: context.l10n.restRegTabOrder(count)),
                ],
              ),
            ),
            Expanded(
              child: TabBarView(
                children: [_menuPane(), _ticket(order)],
              ),
            ),
          ],
        ),
      );
    });
  }

  // ---------------------------------------------------------------- floor

  Widget _floor() {
    return Padding(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(context.l10n.restRegFloor,
                  style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
              const SizedBox(width: 12),
              Expanded(
                child: Wrap(
                  alignment: WrapAlignment.end,
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    if (_sharedTill) _waiterChip(),
                    if (ref.read(appControllerProvider).isWaiter)
                      OrbixButton(
                          label: context.l10n.restRegSignOut,
                          icon: Icons.logout,
                          kind: BtnKind.ghost,
                          onPressed: () => ref.read(appControllerProvider.notifier).logout()),
                    if (_agent?.active ?? false)
                      InfoChip(
                          icon: Icons.print_outlined,
                          label: context.l10n.restRegPrintingFor,
                          value: context.l10n.restRegAllTills),
                    OrbixButton(
                        label: context.l10n.restRegSettings,
                        icon: Icons.tune,
                        kind: BtnKind.ghost,
                        onPressed: _load == _Load.ready ? _openSettings : null),
                    OrbixButton(
                        label: context.l10n.commonRefresh,
                        icon: Icons.refresh,
                        kind: BtnKind.ghost,
                        onPressed: _busy ? null : _loadFloor),
                    OrbixButton(
                        label: context.l10n.restRegNewTakeaway,
                        icon: Icons.takeout_dining_outlined,
                        busy: _busy,
                        onPressed: _load == _Load.ready && !_busy ? _newTakeaway : null),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          LayoutBuilder(builder: (context, box) {
            final views = SegmentedButton<bool>(
              showSelectedIcon: false,
              segments: [
                ButtonSegment(
                    value: false,
                    icon: const Icon(Icons.table_restaurant_outlined),
                    label: Text(context.l10n.restRegTables)),
                ButtonSegment(
                    value: true,
                    icon: const Icon(Icons.receipt_long_outlined),
                    label: Text(context.l10n.restRegOrdersCount(_live.length))),
              ],
              selected: {_boardView},
              onSelectionChanged: (v) => setState(() => _boardView = v.first),
            );
            final extras = _extraActions();
            if (extras.isEmpty) return Align(alignment: Alignment.centerLeft, child: views);
            if (box.maxWidth >= _tabletBreakpoint) {
              return Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 8,
                children: [
                  views,
                  Wrap(spacing: 8, runSpacing: 8, children: [
                    for (final a in extras)
                      OrbixButton(
                          label: a.label,
                          icon: a.icon,
                          kind: BtnKind.ghost,
                          onPressed: _busy ? null : a.run),
                  ]),
                ],
              );
            }
            return Row(children: [
              Flexible(
                  child: FittedBox(
                      fit: BoxFit.scaleDown, alignment: Alignment.centerLeft, child: views)),
              PopupMenuButton<int>(
                key: const ValueKey('floor-more'),
                tooltip: context.l10n.dlvMore,
                enabled: !_busy,
                onSelected: (i) => extras[i].run(),
                itemBuilder: (_) => [
                  for (var i = 0; i < extras.length; i++)
                    PopupMenuItem(
                        value: i,
                        child: Row(children: [
                          Icon(extras[i].icon, size: 20, color: AppColors.ink2),
                          const SizedBox(width: 10),
                          Flexible(child: Text(extras[i].label)),
                        ])),
                ],
              ),
            ]);
          }),
          const SizedBox(height: 12),
          Expanded(child: _floorBody()),
        ],
      ),
    );
  }

  /// Deliveries, bookings and the sold-out list: only what this server has.
  List<({String label, IconData icon, VoidCallback run})> _extraActions() {
    if (_load != _Load.ready) return const [];
    final t = context.l10n;
    return [
      if (_riders != null)
        (label: t.dlvNew, icon: Icons.delivery_dining_outlined, run: _newDelivery),
      if (_riders != null) (label: t.dlvTitle, icon: Icons.two_wheeler, run: _openDeliveries),
      if (_bookings) (label: t.bookTitle, icon: Icons.event_outlined, run: _openBookings),
      if (ref.watch(soldOutProvider.select((s) => s.supported)))
        (label: t.soldOutTitle, icon: Icons.block, run: () => showSoldOutList(context, ref)),
    ];
  }

  Widget _floorBody() {
    switch (_load) {
      case _Load.loading:
        return const Center(child: CircularProgressIndicator());
      case _Load.forbidden:
        return _FloorNotice(
            icon: Icons.lock_outline,
            text: context.l10n.restRegForbidden);
      case _Load.unsupported:
        return _FloorNotice(
            icon: Icons.system_update_outlined,
            text: context.l10n.restRegUnsupported);
      case _Load.error:
        return _FloorNotice(
            icon: Icons.cloud_off_outlined,
            text: _loadProblem ?? context.l10n.restRegLoadError,
            action: OrbixButton(label: context.l10n.commonTryAgain, onPressed: _loadFloor));
      case _Load.ready:
        break;
    }
    if (_boardView) return _ordersBoard();
    final narrow = MediaQuery.sizeOf(context).width < _tabletBreakpoint;
    final ordersPanel = _openOrdersPanel();
    final tablesView = _tables.isEmpty
        ? _FloorNotice(
            icon: Icons.table_restaurant_outlined,
            text: context.l10n.restRegNoTables)
        : GridView.builder(
            gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
              maxCrossAxisExtent: 150,
              mainAxisExtent: 122,
              crossAxisSpacing: 12,
              mainAxisSpacing: 12,
            ),
            itemCount: _tables.length,
            itemBuilder: (context, i) => _TableTile(
              table: _tables[i],
              waiter: _waitersAt(_tables[i]),
              onTap: _busy ? null : () => _tapTable(_tables[i]),
            ),
          );
    if (narrow) {
      // Tablet in portrait: takeaways above the tables, both full width.
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (_live.isNotEmpty) ...[
            ConstrainedBox(
                constraints: const BoxConstraints(maxHeight: 240), child: ordersPanel),
            const SizedBox(height: 12),
          ],
          Expanded(child: tablesView),
        ],
      );
    }
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(child: tablesView),
        const SizedBox(width: 16),
        SizedBox(width: 300, child: ordersPanel),
      ],
    );
  }

  /// The waiters serving [table]'s open orders, for its tile.
  String _waitersAt(RestaurantTable table) => _live
      .where((o) => o.tableUid == table.uid)
      .map((o) => o.waiterName)
      .where((n) => n.isNotEmpty)
      .toSet()
      .join(', ');

  /// Every open order as a card with its items, waiter, time open and total —
  /// what is on a table, and what a guest has just added, without opening it
  /// (Cafe Tulia 2026-11-01). Oldest first: the longest wait leads.
  Widget _ordersBoard() {
    final source = _completedView ? [for (final p in _paidToday) p.order] : _live;
    final waiters = source.map((o) => o.waiterName).where((n) => n.isNotEmpty).toSet().toList()
      ..sort();
    final filter = waiters.contains(_waiterFilter) ? _waiterFilter : null;
    final shown = source.where((o) => filter == null || o.waiterName == filter).toList();
    if (!_completedView) {
      shown.sort((a, b) {
        final at = a.openedAt, bt = b.openedAt;
        if (at == null || bt == null) return a.orderNumber.compareTo(b.orderNumber);
        return at.compareTo(bt);
      });
    }
    final paidByUid = {for (final p in _paidToday) p.order.uid: p};
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Wrap(
          spacing: 12,
          runSpacing: 8,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            SegmentedButton<bool>(
              showSelectedIcon: false,
              segments: [
                ButtonSegment(
                    value: false, label: Text(context.l10n.restRegPending(_live.length))),
                ButtonSegment(
                    value: true,
                    label: Text(_completedView
                        ? context.l10n.restRegCompletedTodayCount(_paidToday.length)
                        : context.l10n.restRegCompletedToday)),
              ],
              selected: {_completedView},
              onSelectionChanged: (v) {
                setState(() => _completedView = v.first);
                if (_completedView) _loadPaidToday();
              },
            ),
            if (waiters.length > 1)
              DropdownButton<String?>(
              value: filter,
              isDense: true,
              hint: Text(context.l10n.restRegAllWaiters, style: const TextStyle(fontSize: 13)),
              items: [
                DropdownMenuItem<String?>(
                    value: null,
                    child: Text(context.l10n.restRegAllWaiters,
                        style: const TextStyle(fontSize: 13))),
                for (final w in waiters)
                  DropdownMenuItem<String?>(
                      value: w, child: Text(w, style: const TextStyle(fontSize: 13))),
              ],
              onChanged: (v) => setState(() => _waiterFilter = v),
            ),
          ],
        ),
        const SizedBox(height: 8),
        Expanded(
          child: shown.isEmpty
              ? _FloorNotice(
                  icon: Icons.receipt_long_outlined,
                  text: _completedView
                      ? context.l10n.restRegNoPaidToday
                      : context.l10n.restRegNoOpenOrders)
              : GridView.builder(
                  gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
                    maxCrossAxisExtent: 360,
                    mainAxisExtent: 300,
                    crossAxisSpacing: 12,
                    mainAxisSpacing: 12,
                  ),
                  itemCount: shown.length,
                  itemBuilder: (context, i) {
                    final o = shown[i];
                    final paid = paidByUid[o.uid];
                    if (_completedView && paid != null) {
                      return OrderCard(
                        order: o,
                        amountOf: _lineAmount,
                        total: paid.paidTotal,
                        note: paid.invoiceNumber,
                        onTap: _busy ? null : () => _showPaidReceipt(paid),
                        onTip: _settings == null || !_canTakePayment || _busy || _offline
                            ? null
                            : () => showPaidBillTips(context, ref,
                                order: o,
                                total: paid.paidTotal ?? 0,
                                sessionUid: ref.read(appControllerProvider).shift!.uid),
                      );
                    }
                    final billed = o.status == OrderStatus.billed && o.billedTotal != null;
                    return OrderCard(
                      order: o,
                      amountOf: _lineAmount,
                      total: billed ? o.billedTotal : _estimate(o),
                      onTap: _busy ? null : () => _openExisting(o),
                    );
                  },
                ),
        ),
      ],
    );
  }

  /// Every open order in the branch — tables and takeaways — with the waiter
  /// who serves it, so the cashier finds a bill by waiter (J COB 2026-10-30).
  Widget _openOrdersPanel() {
    final waiters = _live.map((o) => o.waiterName).where((n) => n.isNotEmpty).toSet().toList()
      ..sort();
    final filter = waiters.contains(_waiterFilter) ? _waiterFilter : null;
    final shown = _live.where((o) => filter == null || o.waiterName == filter).toList()
      ..sort((a, b) {
        // Bills printed first: those tables are waiting to pay.
        final ab = a.status == OrderStatus.billed ? 0 : 1;
        final bb = b.status == OrderStatus.billed ? 0 : 1;
        return ab != bb ? ab - bb : a.orderNumber.compareTo(b.orderNumber);
      });
    return Panel(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 12, 8, 4),
            child: Row(
              children: [
                Expanded(child: SectionLabel(context.l10n.restRegOpenOrders)),
                if (waiters.length > 1)
                  DropdownButton<String?>(
                    value: filter,
                    isDense: true,
                    underline: const SizedBox.shrink(),
                    hint: Text(context.l10n.restRegAllWaiters,
                        style: const TextStyle(fontSize: 13)),
                    items: [
                      DropdownMenuItem<String?>(
                          value: null,
                          child: Text(context.l10n.restRegAllWaiters,
                              style: const TextStyle(fontSize: 13))),
                      for (final w in waiters)
                        DropdownMenuItem<String?>(
                            value: w, child: Text(w, style: const TextStyle(fontSize: 13))),
                    ],
                    onChanged: (v) => setState(() => _waiterFilter = v),
                  ),
              ],
            ),
          ),
          if (shown.isEmpty)
            Padding(
              padding: const EdgeInsets.all(14),
              child: Text(context.l10n.restRegNoneOpen,
                  style: const TextStyle(color: AppColors.ink3)),
            )
          else
            Flexible(
              child: ListView(
                shrinkWrap: true,
                padding: const EdgeInsets.only(bottom: 6),
                children: [
                  for (final o in shown)
                    ListTile(
                      dense: true,
                      leading: Icon(o.isDelivery
                          ? Icons.delivery_dining_outlined
                          : o.takeaway
                              ? Icons.takeout_dining_outlined
                              : Icons.table_restaurant_outlined),
                      title: Text(
                          [o.whereIn(context.l10n), o.orderNumber, if ((o.customerName ?? '').isNotEmpty) o.customerName!]
                              .join(' · '),
                          style: const TextStyle(fontWeight: FontWeight.w700)),
                      subtitle: Text([
                        if (o.waiterName.isNotEmpty) o.waiterName,
                        context.l10n.restRegItemCount(o.activeLines.length),
                        if (o.status == OrderStatus.billed)
                          o.billedTotal != null
                              ? context.l10n.restRegBillAmount(formatAmount(o.billedTotal!))
                              : context.l10n.restRegBillPrintedLower,
                      ].join(' · ')),
                      trailing: o.status == OrderStatus.billed
                          ? const Icon(Icons.receipt_long_outlined, color: AppColors.warn, size: 20)
                          : null,
                      onTap: _busy ? null : () => _openExisting(o),
                    ),
                ],
              ),
            ),
        ],
      ),
    );
  }

  /// "Serving: Baraka · Sign out", or "Who's serving?" on a shared till.
  Widget _waiterChip() {
    final w = _waiter;
    if (w == null || _waiterUid == null) {
      return OrbixButton(
          label: context.l10n.restRegWhoServing,
          icon: Icons.room_service_outlined,
          kind: BtnKind.ghost,
          onPressed: _signInWaiter);
    }
    return InputChip(
      avatar: const Icon(Icons.room_service_outlined, size: 18),
      label: Text(context.l10n.restRegServingName(w.name)),
      onDeleted: _signOutWaiter,
      deleteButtonTooltipMessage: context.l10n.restRegSignOutName(w.name),
    );
  }

  // ---------------------------------------------------------------- kitchen printer

  /// The kitchen PC's screen (ADR-0066 D-6): which stations this device prints
  /// for, and what it printed. Keep it open; it fetches new slips every few seconds.
  Widget _kitchenPrinter() {
    final agent = _agent;
    return Padding(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(context.l10n.restRegKitchenPrinter,
                    style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
              ),
              if (ref.watch(soldOutProvider.select((s) => s.supported))) ...[
                OrbixButton(
                    label: context.l10n.soldOutTitle,
                    icon: Icons.block,
                    kind: BtnKind.ghost,
                    onPressed: () => showSoldOutList(context, ref)),
                const SizedBox(width: 8),
              ],
              OrbixButton(
                  label: context.l10n.restRegSettings,
                  icon: Icons.tune,
                  kind: BtnKind.ghost,
                  onPressed: _load == _Load.ready ? _openSettings : null),
            ],
          ),
          const SizedBox(height: 8),
          Text(
              agent?.active ?? false
                  ? context.l10n.restRegAgentActive
                  : context.l10n.restRegAgentInactive,
              style: const TextStyle(color: AppColors.ink2)),
          if (_load == _Load.forbidden)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Text(context.l10n.restRegStationsForbidden,
                  style: const TextStyle(color: AppColors.danger)),
            ),
          const SizedBox(height: 14),
          Expanded(
            child: Panel(
              child: agent == null
                  ? Center(
                      child: Text(context.l10n.restRegNothingPrinted,
                          style: const TextStyle(color: AppColors.ink3)))
                  : ValueListenableBuilder<List<AgentLogEntry>>(
                      valueListenable: agent.log,
                      builder: (context, entries, _) => entries.isEmpty
                          ? Center(
                              child: Text(context.l10n.restRegWaitingForOrders,
                                  style: const TextStyle(color: AppColors.ink3)))
                          : ListView(
                              padding: const EdgeInsets.all(8),
                              children: [
                                for (final e in entries)
                                  ListTile(
                                    dense: true,
                                    leading: Icon(
                                        e.failed ? Icons.error_outline : Icons.check_circle_outline,
                                        color: e.failed ? AppColors.danger : AppColors.ok),
                                    title: Text(e.text),
                                    trailing: Text(
                                        '${e.at.hour.toString().padLeft(2, '0')}:'
                                        '${e.at.minute.toString().padLeft(2, '0')}',
                                        style: const TextStyle(color: AppColors.ink3)),
                                  ),
                              ],
                            ),
                    ),
            ),
          ),
        ],
      ),
    );
  }

  // ---------------------------------------------------------------- menu

  Widget _menuPane() {
    return Padding(
      padding: const EdgeInsets.all(16),
      child: Column(
        children: [
          Row(
            children: [
              OrbixButton(
                  label: context.l10n.restRegFloor,
                  icon: Icons.arrow_back,
                  kind: BtnKind.ghost,
                  onPressed: _busy ? null : _backToFloor),
              const SizedBox(width: 12),
              Expanded(
                child: Container(
                  decoration: BoxDecoration(
                    color: AppColors.panel,
                    borderRadius: AppRadii.brLg,
                    border: Border.all(color: AppColors.line2),
                  ),
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  child: TextField(
                    controller: _q,
                    onChanged: _filter,
                    decoration: InputDecoration(
                      border: InputBorder.none,
                      enabledBorder: InputBorder.none,
                      focusedBorder: InputBorder.none,
                      filled: false,
                      hintText: context.l10n.restRegSearchMenu,
                      prefixIcon: const Icon(Icons.search, color: AppColors.ink3),
                    ),
                  ),
                ),
              ),
            ],
          ),
          if (_categories.isNotEmpty) ...[
            const SizedBox(height: 10),
            CategoryBar(
                categories: _categories, selected: _category, onSelected: _pickCategory),
          ],
          const SizedBox(height: 14),
          if (_menuLoading)
            const Expanded(child: Center(child: CircularProgressIndicator()))
          else
            Expanded(child: _grid()),
        ],
      ),
    );
  }

  Widget _grid() {
    if (_menu.isEmpty) {
      return Center(
          child: Text(context.l10n.restRegNoMenuItems,
              style: const TextStyle(color: AppColors.ink3)));
    }
    return GridView.builder(
      gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
        maxCrossAxisExtent: 160,
        // Room for a two-line dish name under the icon, plus the price.
        mainAxisExtent: 124,
        crossAxisSpacing: 12,
        mainAxisSpacing: 12,
      ),
      itemCount: _menu.length,
      itemBuilder: (context, i) {
        final p = _menu[i];
        final group = _groupTiles.contains(p.uid);
        return Material(
          color: AppColors.panel,
          borderRadius: AppRadii.brLg,
          child: InkWell(
            borderRadius: AppRadii.brLg,
            onTap: _busy ? null : () => _add(p),
            onLongPress: _busy ? null : () => _addWithChoices(p),
            child: Container(
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                borderRadius: AppRadii.brLg,
                border: Border.all(color: AppColors.line),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(children: [
                    Container(
                      width: 38,
                      height: 38,
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                          color: AppColors.brandSoft,
                          borderRadius: AppRadii.brSm),
                      child: const Icon(Icons.restaurant_menu,
                          size: 20, color: AppColors.brand),
                    ),
                    if (!group)
                      Expanded(
                          child: FittedBox(
                              fit: BoxFit.scaleDown,
                              alignment: Alignment.centerRight,
                              child: SoldOutBadge(p.uid,
                                  padding: const EdgeInsets.only(left: 6)))),
                  ]),
                  const Spacer(),
                  Text(group ? p.variantGroupName ?? p.name : p.name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                          fontWeight: FontWeight.w600, fontSize: 13.5)),
                  if (group)
                    Text(context.l10n.regVariantChoose,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 11.5, color: AppColors.ink3))
                  else
                    _tilePrice(p),
                ],
              ),
            ),
          ),
        );
      },
    );
  }

  /// The tile's price line, VAT-inclusive (J COB 2026-10-24: price, not the
  /// item code). Empty while the answer is in flight or when this till may not
  /// read prices; an explicit "No price" when the server has none.
  Widget _tilePrice(Product p) {
    if (_prices.denied) return const SizedBox(height: 15);
    final price = _prices.priceFor(p.uid);
    if (price == null) return const SizedBox(height: 15);
    if (!price.isResolved) {
      return Text(context.l10n.restRegNoPrice,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
              fontSize: 11.5,
              fontStyle: FontStyle.italic,
              color: AppColors.warn));
    }
    final gross = ref.read(appControllerProvider).grossUnitPrice(
        price.amount!, p.vatStatus,
        vatInclusive: price.vatInclusive);
    return Text(formatAmount(gross),
        maxLines: 1,
        softWrap: false,
        overflow: TextOverflow.ellipsis,
        style: numStyle(size: 12.5, weight: FontWeight.w700));
  }

  /// A rough running total from the menu prices, until the bill gives the real
  /// one. Null when any item's price is not known yet.
  double? _estimate(RestaurantOrder order) {
    var sum = 0.0;
    for (final l in order.activeLines) {
      final amount = _lineAmount(l);
      if (amount == null) return null;
      sum += amount;
    }
    return sum;
  }

  /// One line's amount at the menu price (VAT-inclusive), or null while unknown.
  double? _lineAmount(RestaurantOrderLine l) {
    final p = _seen[l.productId];
    final price = p == null ? null : _prices.priceFor(p.uid);
    if (p == null || price == null || !price.isResolved) return null;
    return l.quantity *
        ref.read(appControllerProvider)
            .grossUnitPrice(price.amount!, p.vatStatus, vatInclusive: price.vatInclusive);
  }

  // ---------------------------------------------------------------- ticket

  Widget _ticket(RestaurantOrder order) {
    final pending = _withAddOns(order.lines.where((l) => l.isPending).toList(), byCourse: true);
    final sent = _withAddOns(order.lines.where((l) => !l.isPending).toList(), byCourse: false);
    final rows = _rows(pending);
    final toSend = rows.where((r) => !r.first.held && !r.first.isAddOn).length;
    final heldCount = rows.where((r) => r.first.held && !r.first.isAddOn).length;
    final billed = order.status == OrderStatus.billed && order.billedTotal != null;
    final food = billed ? null : _estimate(order);
    final charges = order.charges;
    final percent = charges == null || charges.serviceRemoved ? 0.0 : charges.servicePercent;
    final fee = charges?.deliveryFee ?? order.delivery?.feeAmount ?? 0;
    final estimate = food == null || order.activeLines.isEmpty
        ? food
        : food +
            _toMinor(food * percent / 100, ref.read(cartProvider).currency) +
            fee;
    final hasItems = order.activeLines.isNotEmpty;

    return Container(
      decoration: const BoxDecoration(
          color: AppColors.panel,
          border: Border(left: BorderSide(color: AppColors.line))),
      child: Column(
        children: [
          Container(
            padding: const EdgeInsets.fromLTRB(14, 8, 4, 8),
            decoration: const BoxDecoration(
                border: Border(bottom: BorderSide(color: AppColors.line))),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(order.whereIn(context.l10n),
                          style: const TextStyle(
                              fontSize: 16, fontWeight: FontWeight.w700)),
                      if (order.delivery != null)
                        Text(
                            [
                              order.delivery!.phone,
                              order.delivery!.address,
                              if ((order.delivery!.riderName ?? '').isNotEmpty)
                                order.delivery!.riderName!,
                              deliveryStatusName(order.delivery!.status, context.l10n),
                            ].where((s) => s.isNotEmpty).join(' · '),
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(fontSize: 12.5, color: AppColors.ink2)),
                      if ((order.customerName ?? '').isNotEmpty)
                        Text(order.customerName!,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                                fontSize: 13.5,
                                fontWeight: FontWeight.w700,
                                color: AppColors.brand)),
                      Text(
                          '${order.orderNumber}'
                          '${order.guestCount != null ? ' · ${context.l10n.restRegGuestCount(order.guestCount!)}' : ''}'
                          '${order.waiterName.isEmpty ? '' : ' · ${context.l10n.restRegWaiterName(order.waiterName)}'}'
                          '${billed ? ' · ${context.l10n.restRegBillPrintedLower}' : ''}',
                          style: const TextStyle(color: AppColors.ink2, fontSize: 12)),
                    ],
                  ),
                ),
                if (!_ro)
                  IconButton(
                    key: const ValueKey('order-customer-name'),
                    tooltip: (order.customerName ?? '').isEmpty
                        ? context.l10n.restRegAddCustomerName
                        : context.l10n.restRegChangeCustomerName,
                    icon: Icon((order.customerName ?? '').isEmpty
                        ? Icons.person_add_alt_outlined
                        : Icons.person_outline),
                    onPressed: _busy ? null : _customerName,
                  ),
                PopupMenuButton<String>(
                  tooltip: context.l10n.restRegMore,
                  enabled: !_busy,
                  onSelected: (v) {
                    switch (v) {
                      case 'transfer':
                        _transfer();
                      case 'move':
                        _moveTable();
                      case 'split':
                        _split();
                      case 'merge':
                        _merge();
                      case 'reprint':
                        _reprintLast();
                      case 'cancel':
                        _cancelOrder();
                      case 'delivery':
                        _changeDelivery();
                      case 'charge-off':
                        _serviceCharge(remove: true);
                      case 'charge-on':
                        _serviceCharge(remove: false);
                    }
                  },
                  itemBuilder: (_) => [
                    PopupMenuItem(
                        value: 'transfer', child: Text(context.l10n.restRegMenuTransfer)),
                    // Another waiter's table: only the transfer and a reprint (ADR-0067 D-3).
                    if (!_ro) ...[
                      if (order.isDelivery)
                        PopupMenuItem(value: 'delivery', child: Text(context.l10n.dlvChange)),
                      if (percent > 0)
                        PopupMenuItem(
                            value: 'charge-off', child: Text(context.l10n.chargeRemoveTitle)),
                      if (charges?.serviceRemoved ?? false)
                        PopupMenuItem(
                            value: 'charge-on', child: Text(context.l10n.chargeRestore)),
                      if (order.dineIn)
                        PopupMenuItem(value: 'move', child: Text(context.l10n.restRegMenuMove)),
                      // A delivery stays one order: the server splits and merges none.
                      if (!order.isDelivery) ...[
                        PopupMenuItem(
                            value: 'split', child: Text(context.l10n.restRegMenuSplit)),
                        PopupMenuItem(
                            value: 'merge', child: Text(context.l10n.restRegMenuMerge)),
                      ],
                    ],
                    PopupMenuItem(
                        value: 'reprint', child: Text(context.l10n.restRegMenuReprint)),
                    if (!_ro)
                      PopupMenuItem(value: 'cancel', child: Text(context.l10n.restRegMenuCancel)),
                  ],
                ),
              ],
            ),
          ),
          if (_ro)
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
              color: AppColors.warnSoft,
              child: Text(
                  context.l10n.restRegReadOnlyBanner(order.waiterName),
                  style: const TextStyle(fontWeight: FontWeight.w600, color: AppColors.ink)),
            ),
          Expanded(
            child: order.lines.isEmpty
                ? Center(
                    child: Text(context.l10n.restRegEmptyTicket,
                        textAlign: TextAlign.center,
                        style: const TextStyle(color: AppColors.ink3)))
                : ListView(
                    padding: const EdgeInsets.symmetric(vertical: 6),
                    children: [
                      if (pending.isNotEmpty) ...[
                        _groupLabel(context.l10n.restRegNewNotSent, AppColors.warn),
                        for (final r in rows) r.first.isAddOn ? _addOnRow(r.first) : _pendingRow(r),
                      ],
                      if (sent.isNotEmpty) ...[
                        _groupLabel(context.l10n.restRegSentGroup, AppColors.ink3),
                        for (final l in sent) l.isAddOn ? _addOnRow(l) : _sentRow(l),
                      ],
                    ],
                  ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
            child: Row(
              children: [
                Expanded(
                  child: OrbixButton(
                    label: toSend == 0
                        ? context.l10n.restRegSend
                        : context.l10n.restRegSendCount(toSend),
                    icon: Icons.soup_kitchen_outlined,
                    kind: BtnKind.ghost,
                    block: true,
                    busy: _doing == 'send',
                    onPressed: toSend == 0 || _busy || _doing != null || _ro ? null : _send,
                  ),
                ),
                if (heldCount > 0) ...[
                  const SizedBox(width: 8),
                  Expanded(
                    child: OrbixButton(
                      label: context.l10n.restRegFireCount(heldCount),
                      icon: Icons.local_fire_department_outlined,
                      kind: BtnKind.ghost,
                      block: true,
                      busy: _doing == 'fire',
                      onPressed: _busy || _doing != null || _ro ? null : _fire,
                    ),
                  ),
                ],
                const SizedBox(width: 8),
                Expanded(
                  child: OrbixButton(
                    label: billed ? context.l10n.restRegReprintBill : context.l10n.restRegBill,
                    icon: Icons.receipt_long_outlined,
                    kind: BtnKind.ghost,
                    block: true,
                    busy: _doing == 'bill',
                    onPressed: !hasItems || _busy || _doing != null || _ro ? null : _bill,
                  ),
                ),
              ],
            ),
          ),
          Container(
            margin: const EdgeInsets.only(top: 8),
            padding: const EdgeInsets.all(14),
            color: AppColors.panel2,
            width: double.infinity,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(
                        billed
                            ? context.l10n.restRegBillCurrency(ref.read(cartProvider).currency)
                            : context.l10n.restRegEstimated,
                        style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18)),
                    const SizedBox(width: 8),
                    Flexible(
                      child: NumText(
                          billed
                              ? formatAmount(order.billedTotal!)
                              : estimate == null
                                  ? '—'
                                  : formatAmount(estimate),
                          style: numStyle(size: 20, weight: FontWeight.w800)),
                    ),
                  ],
                ),
                for (final note in [
                  if (percent > 0) context.l10n.chargeIncluded(_percent(percent)),
                  if (order.offlinePaymentHeld) context.l10n.restOffPaymentHeld,
                  if (charges?.serviceRemoved ?? false) context.l10n.chargeRemoved,
                  if (fee > 0) context.l10n.dlvFeeIncluded(formatAmount(fee)),
                  if ((charges?.depositAvailable ?? 0) > 0)
                    context.l10n.bookDepositHeld(formatAmount(charges!.depositAvailable)),
                ])
                  Text(note, style: const TextStyle(fontSize: 12.5, color: AppColors.ink2)),
                const SizedBox(height: 12),
                if (_canTakePayment)
                  PayButton(
                    label: context.l10n.restRegPay,
                    amount: billed
                        ? formatAmount(order.billedTotal!)
                        : estimate == null
                            ? ''
                            : formatAmount(estimate),
                    onPressed: !hasItems || _busy ? null : _pay,
                  )
                else
                  // Waiter mode (ADR-0066 D-8): money is taken over a till.
                  Container(
                    padding: const EdgeInsets.symmetric(vertical: 14),
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                        color: AppColors.panel,
                        borderRadius: AppRadii.brSm,
                        border: Border.all(color: AppColors.line2)),
                    child: Text(context.l10n.restRegPaymentAtCashier,
                        style: const TextStyle(
                            color: AppColors.ink2, fontWeight: FontWeight.w600)),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  /// An amount on the currency's smallest unit, for the estimate only.
  static double _toMinor(double v, String currency) {
    final f = math.pow(10, minorUnitsFor(currency));
    return (v * f).round() / f;
  }

  static String _percent(double p) => formatAmount(p, decimals: p % 1 == 0 ? 0 : 2);

  Widget _groupLabel(String text, Color color) => Padding(
        padding: const EdgeInsets.fromLTRB(14, 8, 14, 2),
        child: Text(text,
            style: TextStyle(
                fontSize: 11, fontWeight: FontWeight.w800, color: color, letterSpacing: .4)),
      );

  /// Items in order, each followed by its own add-ons; unsent items by course.
  static List<RestaurantOrderLine> _withAddOns(List<RestaurantOrderLine> lines,
      {required bool byCourse}) {
    final items = lines.where((l) => !l.isAddOn).toList();
    if (byCourse) {
      items.sort((a, b) => a.course.compareTo(b.course));
    } else {
      items.sort((a, b) => (a.fireRound ?? 0).compareTo(b.fireRound ?? 0));
    }
    final out = <RestaurantOrderLine>[];
    final placed = <String>{};
    for (final item in items) {
      out.add(item);
      for (final a in lines.where((x) => x.parentLineUid == item.uid)) {
        out.add(a);
        placed.add(a.uid);
      }
    }
    out.addAll(lines.where((l) => l.isAddOn && !placed.contains(l.uid)));
    return out;
  }

  /// Unsent items as rows: equal plain items (no note, no add-ons) are one row
  /// with their total. The main till puts every tap on a line of its own, so a
  /// lost answer can be told apart (ADR-0085 D); a row's − and + work on its
  /// last line.
  static List<List<RestaurantOrderLine>> _rows(List<RestaurantOrderLine> pending) {
    final parents = {for (final l in pending) ?l.parentLineUid};
    final rows = <List<RestaurantOrderLine>>[];
    final plain = <Object, List<RestaurantOrderLine>>{};
    for (final l in pending) {
      if (l.isAddOn || l.note != null || parents.contains(l.uid)) {
        rows.add([l]);
        continue;
      }
      final key = (l.productId, l.unitId, l.course, l.held);
      final row = plain[key];
      if (row != null) {
        row.add(l);
      } else {
        rows.add(plain[key] = [l]);
      }
    }
    return rows;
  }

  /// An add-on, under its item: changed, sent and voided with it, never alone.
  Widget _addOnRow(RestaurantOrderLine l) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(46, 0, 8, 4),
      child: Row(
        children: [
          Expanded(
            child: Text('+ ${l.productName}',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                    fontSize: 13,
                    color: l.isVoided ? AppColors.ink3 : AppColors.ink2,
                    decoration: l.isVoided ? TextDecoration.lineThrough : null)),
          ),
          Text(formatAmount(l.quantity, decimals: 0),
              style: const TextStyle(fontSize: 13, color: AppColors.ink2)),
        ],
      ),
    );
  }

  Widget _chip(String text, Color color, {VoidCallback? onTap, String? tooltip}) => Tooltip(
        message: tooltip ?? '',
        child: InkWell(
          borderRadius: AppRadii.brPill,
          onTap: onTap,
          child: Container(
            constraints: const BoxConstraints(minWidth: 40, minHeight: 40),
            padding: const EdgeInsets.symmetric(horizontal: 10),
            decoration: BoxDecoration(
                borderRadius: AppRadii.brPill, border: Border.all(color: color)),
            child: Center(
              widthFactor: 1,
              heightFactor: 1,
              child: Text(text,
                  style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: color)),
            ),
          ),
        ),
      );

  Widget _pendingRow(List<RestaurantOrderLine> row) {
    final l = row.first;
    final quantity = row.fold(0.0, (sum, x) => sum + x.quantity);
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l.productName,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontWeight: FontWeight.w600)),
                if (l.note != null)
                  Text(l.note!,
                      style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 4),
                  child: Wrap(
                    spacing: 8,
                    runSpacing: 6,
                    children: [
                      Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          _qbtn(Icons.remove, _busy || _ro ? null : () => _changeQty(row.last, -1)),
                          SizedBox(
                            width: 34,
                            child: Text(formatAmount(quantity, decimals: 0),
                                textAlign: TextAlign.center,
                                style: numStyle(weight: FontWeight.w700)),
                          ),
                          _qbtn(Icons.add, _busy || _ro ? null : () => _changeQty(row.last, 1)),
                        ],
                      ),
                      _chip(context.l10n.restRegCourseChip(l.course), AppColors.brand,
                          tooltip: context.l10n.restRegNextCourseTip,
                          onTap: _busy || _ro ? null : () => _nextCourse(row)),
                      _chip(l.held ? context.l10n.restRegHeld : context.l10n.restRegHold,
                          l.held ? AppColors.warn : AppColors.ink3,
                          tooltip: l.held
                              ? context.l10n.restRegReleaseTip
                              : context.l10n.restRegHoldTip,
                          onTap: _busy || _ro ? null : () => _toggleHold(row)),
                    ],
                  ),
                ),
              ],
            ),
          ),
          IconButton(
              tooltip: context.l10n.commonRemove,
              onPressed: _busy || _ro ? null : () => _remove(row),
              icon: const Icon(Icons.close, size: 16, color: AppColors.ink3)),
        ],
      ),
    );
  }

  Widget _sentRow(RestaurantOrderLine l) {
    final voided = l.isVoided;
    final style = TextStyle(
        fontWeight: FontWeight.w600,
        color: voided ? AppColors.ink3 : AppColors.ink,
        decoration: voided ? TextDecoration.lineThrough : null);
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      child: Row(
        children: [
          SizedBox(
            width: 34,
            child: Text(formatAmount(l.quantity, decimals: 0),
                textAlign: TextAlign.center, style: style),
          ),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l.productName,
                    maxLines: 1, overflow: TextOverflow.ellipsis, style: style),
                Text(
                    voided
                        ? context.l10n.restRegVoided(l.voidReason ?? '')
                        : '${l.isReady ? '${context.l10n.restRegReady} · ' : ''}'
                            '${l.prepStationName ?? context.l10n.restRegNoStation}'
                            ' · ${context.l10n.restRegRound(l.fireRound ?? 1)}'
                            '${l.course > 1 ? ' · ${context.l10n.restRegCourseLower(l.course)}' : ''}'
                            '${l.note != null ? ' · ${l.note}' : ''}',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        fontSize: 12,
                        fontWeight: l.isReady ? FontWeight.w700 : null,
                        color: voided
                            ? AppColors.danger
                            : l.isReady
                                ? AppColors.ok
                                : AppColors.ink2)),
              ],
            ),
          ),
          if (!voided)
            TextButton(
                onPressed: _busy || _ro ? null : () => _void(l),
                child: Text(context.l10n.restRegVoid,
                    style: const TextStyle(color: AppColors.danger))),
        ],
      ),
    );
  }

  Widget _qbtn(IconData i, VoidCallback? onTap) => InkWell(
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
}

/// One table on the floor, coloured by its live state.
/// How long an order has been open: "<1m", "51m", "1h 32m".
String openFor(DateTime? openedAt, {DateTime? now}) {
  if (openedAt == null) return '';
  final d = (now ?? DateTime.now()).difference(openedAt.toLocal());
  final t = L10n.ui;
  if (d.inMinutes < 1) return t.restRegOpenUnderMinute;
  if (d.inHours < 1) return t.restRegOpenMinutes(d.inMinutes);
  return t.restRegOpenHours(d.inHours, d.inMinutes % 60);
}

/// One open order on the Orders board: where, who and how long at the top, the
/// items in the middle (add-ons under their item; NEW = not yet sent to the
/// kitchen, so a guest's addition stands out), the total at the bottom.
class OrderCard extends StatelessWidget {
  const OrderCard(
      {super.key,
      required this.order,
      required this.amountOf,
      required this.total,
      required this.onTap,
      this.onTip,
      this.note});
  final RestaurantOrder order;

  /// Adds a tip to a paid bill; null = not offered.
  final VoidCallback? onTip;

  /// Shown in place of the time open — a completed bill's invoice number.
  final String? note;
  final double? Function(RestaurantOrderLine) amountOf;
  final double? total;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final billed = order.status == OrderStatus.billed;
    final paid = order.status == OrderStatus.paid;
    final active = order.activeLines;
    final rows = <RestaurantOrderLine>[];
    for (final l in active.where((l) => !l.isAddOn)) {
      rows.add(l);
      rows.addAll(active.where((a) => a.parentLineUid == l.uid));
    }
    // An add-on whose item is gone still shows.
    rows.addAll(active.where((a) => a.isAddOn && !rows.contains(a)));

    Widget tag(String text, Color color) => Container(
          margin: const EdgeInsets.only(left: 6),
          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
          decoration: BoxDecoration(
              color: color.withValues(alpha: .12), borderRadius: AppRadii.brPill),
          child: Text(text,
              style: TextStyle(fontSize: 10.5, fontWeight: FontWeight.w800, color: color)),
        );

    return Material(
      color: AppColors.panel,
      borderRadius: AppRadii.brLg,
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Container(
          decoration: BoxDecoration(
            borderRadius: AppRadii.brLg,
            border: Border.all(color: billed ? AppColors.warn : AppColors.line2),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Container(
                padding: const EdgeInsets.fromLTRB(14, 10, 14, 10),
                color: billed ? AppColors.warnSoft : AppColors.brandSoft,
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(order.whereIn(context.l10n),
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
                          if ((order.customerName ?? '').isNotEmpty)
                            Text(order.customerName!,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    fontSize: 13.5,
                                    fontWeight: FontWeight.w700,
                                    color: AppColors.brand)),
                          Text(
                              [order.orderNumber, note ?? (paid ? '' : openFor(order.openedAt))]
                                  .where((s) => s.isNotEmpty)
                                  .join(' · '),
                              style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
                        ],
                      ),
                    ),
                    const SizedBox(width: 8),
                    Column(
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        if (order.waiterName.isNotEmpty)
                          ConstrainedBox(
                            constraints: const BoxConstraints(maxWidth: 130),
                            child: Text(order.waiterName,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style:
                                    const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
                          ),
                        if (billed) tag(context.l10n.restRegBillPrintedTag, AppColors.warn),
                        if (paid) tag(context.l10n.restRegPaidTag, AppColors.ok),
                      ],
                    ),
                  ],
                ),
              ),
              Expanded(
                child: rows.isEmpty
                    ? Center(
                        child: Text(context.l10n.restRegNoItemsYet,
                            style: const TextStyle(color: AppColors.ink3)))
                    : ListView(
                        padding: const EdgeInsets.fromLTRB(14, 8, 14, 8),
                        children: [
                          for (final l in rows)
                            Padding(
                              padding: const EdgeInsets.symmetric(vertical: 3),
                              child: Row(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  SizedBox(
                                    width: l.isAddOn ? 40 : 28,
                                    child: Text(
                                        '${l.isAddOn ? '+ ' : ''}'
                                        '${formatAmount(l.quantity, decimals: l.quantity % 1 == 0 ? 0 : 2)}',
                                        textAlign: TextAlign.right,
                                        style: TextStyle(
                                            fontWeight: FontWeight.w700,
                                            fontSize: l.isAddOn ? 12.5 : 14)),
                                  ),
                                  const SizedBox(width: 8),
                                  Expanded(
                                    child: Text.rich(
                                      TextSpan(children: [
                                        TextSpan(text: l.productName),
                                        if (l.isPending && !l.held)
                                          WidgetSpan(child: tag(context.l10n.restRegNewTag, AppColors.brand)),
                                        if (l.isPending && l.held)
                                          WidgetSpan(child: tag(context.l10n.restRegHeldTag, AppColors.ink3)),
                                        if (!l.isPending && l.readyAt != null)
                                          WidgetSpan(child: tag(context.l10n.restRegReady, AppColors.ok)),
                                      ]),
                                      style: TextStyle(
                                          fontSize: l.isAddOn ? 12.5 : 14,
                                          fontWeight: l.isAddOn ? FontWeight.w400 : FontWeight.w600,
                                          color: l.isAddOn ? AppColors.ink2 : AppColors.ink),
                                    ),
                                  ),
                                  const SizedBox(width: 8),
                                  Text(
                                      amountOf(l) == null ? '' : formatAmount(amountOf(l)!),
                                      style: numStyle(
                                          size: 12.5,
                                          weight: FontWeight.w600,
                                          color: AppColors.ink2)),
                                ],
                              ),
                            ),
                        ],
                      ),
              ),
              Container(
                padding: const EdgeInsets.fromLTRB(14, 8, 14, 10),
                decoration: const BoxDecoration(
                    color: AppColors.panel2, border: Border(top: BorderSide(color: AppColors.line))),
                child: Row(
                  children: [
                    Text(
                        paid
                            ? context.l10n.restRegPaidTag
                            : billed
                                ? context.l10n.restRegBillTag
                                : context.l10n.restRegTotalTag,
                        style: const TextStyle(
                            fontSize: 12, fontWeight: FontWeight.w800, color: AppColors.ink2)),
                    if (onTip != null)
                      TextButton(
                          style: TextButton.styleFrom(visualDensity: VisualDensity.compact),
                          onPressed: onTip,
                          child: Text(context.l10n.tipAdd)),
                    const SizedBox(width: 8),
                    Expanded(
                      child: NumText(total == null ? '—' : formatAmount(total!),
                          style: numStyle(size: 17, weight: FontWeight.w800)),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _TableTile extends StatelessWidget {
  const _TableTile({required this.table, required this.onTap, this.waiter = ''});
  final RestaurantTable table;
  final VoidCallback? onTap;

  /// Who is serving the table's open orders (J COB 2026-10-30), so the cashier
  /// knows whose bill it is at a glance. Empty for a free table.
  final String waiter;

  @override
  Widget build(BuildContext context) {
    final (bg, border, label) = switch (table.state) {
      TableState.free => (AppColors.panel, AppColors.line2, context.l10n.restRegTableFree),
      TableState.occupied =>
        (AppColors.brandSoft, AppColors.brand, context.l10n.restRegTableOccupied),
      TableState.billed =>
        (AppColors.warnSoft, AppColors.warn, context.l10n.restRegTableBillPrinted),
    };
    final booked = table.nextReservation;
    final free = table.state == TableState.free;
    final seats = '${context.l10n.restRegSeats(table.seats)}'
        '${table.area != null ? ' · ${table.area}' : ''}';
    return Material(
      color: bg,
      borderRadius: AppRadii.brLg,
      child: InkWell(
        borderRadius: AppRadii.brLg,
        onTap: onTap,
        child: Container(
          padding: const EdgeInsets.all(12),
          decoration: BoxDecoration(
            borderRadius: AppRadii.brLg,
            border: Border.all(color: border, width: 1.5),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(table.name,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                  ),
                  if (table.liveOrderCount > 1)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                      decoration: BoxDecoration(
                          color: border, borderRadius: AppRadii.brPill),
                      child: Text('${table.liveOrderCount}',
                          style: const TextStyle(
                              color: Colors.white, fontSize: 11, fontWeight: FontWeight.w800)),
                    ),
                ],
              ),
              const Spacer(),
              if (booked != null && free) ...[
                Text(context.l10n.bookReserved,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(color: AppColors.danger, fontWeight: FontWeight.w800)),
                Text(reservedFor(booked),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700)),
              ] else
                Text(table.readyItemCount > 0 ? context.l10n.restRegFoodReady : label,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        color: table.readyItemCount > 0 ? AppColors.ok : border,
                        fontWeight: FontWeight.w800)),
              if (waiter.isNotEmpty)
                Row(
                  children: [
                    const Icon(Icons.room_service_outlined, size: 13, color: AppColors.ink2),
                    const SizedBox(width: 4),
                    Expanded(
                      child: Text(waiter,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                              fontSize: 12.5, fontWeight: FontWeight.w700, color: AppColors.ink)),
                    ),
                  ],
                ),
              if (booked != null && !free)
                Row(children: [
                  Icon(Icons.event_outlined,
                      size: 13, color: AppColors.danger, semanticLabel: context.l10n.bookReserved),
                  const SizedBox(width: 3),
                  Expanded(
                    child: Text(reservedFor(booked),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                            fontSize: 11, fontWeight: FontWeight.w700, color: AppColors.danger)),
                  ),
                ])
              else
                Text(seats,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 11, color: AppColors.ink3)),
            ],
          ),
        ),
      ),
    );
  }
}

/// The floor while the orders taken without internet go to the server (ERP
/// ADR-0085 D-4). It opens by itself; a problem is shown with a retry.
class _SendingOrders extends ConsumerWidget {
  const _SendingOrders();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = ref.watch(offlineControllerProvider);
    final t = context.l10n;
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(24),
        child: _FloorNotice(
          icon: Icons.cloud_upload_outlined,
          title: t.restOffSending,
          text: [
            t.restOffSendingBody,
            if (s.ordersWaiting > 0) t.restOffOrdersWaiting(s.ordersWaiting),
            if (s.lastSyncError != null && !s.syncing) s.lastSyncError!,
          ].join('\n'),
          action: s.syncing || s.lastSyncError == null
              ? const CircularProgressIndicator()
              : OrbixButton(
                  label: t.commonTryAgain,
                  icon: Icons.refresh,
                  onPressed: () => ref.read(offlineControllerProvider.notifier).syncNow()),
        ),
      ),
    );
  }
}

/// Without internet only the main till works the restaurant (D-1).
class UseMainTill extends StatelessWidget {
  const UseMainTill({super.key});

  @override
  Widget build(BuildContext context) => Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: _FloorNotice(
              icon: Icons.cloud_off,
              title: context.l10n.restOffUseMainTill,
              text: context.l10n.restOffUseMainTillBody),
        ),
      );
}

class _FloorNotice extends StatelessWidget {
  const _FloorNotice({required this.icon, required this.text, this.title, this.action});
  final IconData icon;
  final String? title;
  final String text;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 440),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 40, color: AppColors.ink3),
            const SizedBox(height: 10),
            if (title != null) ...[
              Text(title!,
                  textAlign: TextAlign.center,
                  style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
              const SizedBox(height: 8),
            ],
            Text(text,
                textAlign: TextAlign.center,
                style: const TextStyle(color: AppColors.ink2)),
            if (action != null) ...[const SizedBox(height: 12), action!],
          ],
        ),
      ),
    );
  }
}
