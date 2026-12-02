import 'dart:async';

import 'package:collection/collection.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/api/api_exception.dart';
import '../core/config/app_config.dart';
import '../core/jwt.dart';
import '../models/auth.dart';
import '../models/catalog.dart';
import '../models/context.dart';
import '../models/enums.dart';
import '../models/parties.dart';
import '../models/pos.dart';
import '../offline/offline_controller.dart';
import '../offline/offline_providers.dart';
import '../services/receipt_printer.dart';
import 'providers.dart';

/// Where the app is in the shift flow.
enum AppPhase { booting, login, openShift, register }

/// Immutable top-level app state: who is signed in, the resolved numeric context,
/// the open shift (if any), the active register mode, and the reference data the
/// cart needs (walk-in customer, units by uid).
class AppData {
  const AppData({
    this.phase = AppPhase.booting,
    this.me,
    this.context,
    this.shift,
    this.mode = BusinessMode.supermarket,
    this.busy = false,
    this.error,
    this.notice,
    this.cashierId,
    this.defaultCustomer,
    this.unitsByUid = const {},
    this.currency = 'TZS',
    this.vatRates = const {},
    this.restaurantOnly = false,
    this.serverUnreachable = false,
    this.till,
    this.offlineSession = false,
    this.offlineSignInAvailable = false,
  });

  final AppPhase phase;
  final Me? me;
  final PosContext? context;
  final PosSession? shift;
  final BusinessMode mode;
  final bool busy;
  final String? error;

  /// A non-blocking message about something that did not work but does not stop
  /// the cashier — e.g. the open-shift lookup failed, so an occupied till may be
  /// their own shift rather than a colleague's. Shown as a strip, never a modal.
  final String? notice;

  /// The signed-in cashier's own user id (the JWT `sub`). Used to tell "your
  /// abandoned shift" apart from "someone else's live shift" on a busy till.
  final String? cashierId;

  final Customer? defaultCustomer;
  final Map<String, Unit> unitsByUid;
  final String currency;

  /// VAT rates by `vatStatus`, as a **fraction** (e.g. 0.18 = 18%) — this is the
  /// backend's canonical form (TaxRate.rate is stored 0 ≤ rate < 1). Empty when
  /// TAXRATE.VIEW is not granted, in which case the preview shows net prices.
  final Map<String, double> vatRates;

  /// This till shows only the Restaurant register (a per-till setting).
  final bool restaurantOnly;

  /// The last sign-in could not reach the ERP at all. The sign-in screen then
  /// shows Server setup, which is otherwise hidden behind seven taps.
  final bool serverUnreachable;

  /// The till the open shift runs on — its code numbers offline sales and its
  /// `offlineAllowed` decides whether it may sell offline (ERP ADR-0068). Null
  /// when it is not known (no shift, or a resume that could not read the till).
  final PosTill? till;

  /// Signed in OFFLINE (ERP ADR-0068 D-7): no server session; selling offline
  /// only, and nothing syncs until an online sign-in.
  final bool offlineSession;

  /// On the sign-in screen: the server does not answer and this till knows
  /// someone who may sign in offline, so the screen offers it.
  final bool offlineSignInAvailable;

  /// The registers this till offers.
  List<BusinessMode> get modes =>
      restaurantOnly ? const [BusinessMode.restaurant] : BusinessMode.values;

  bool can(String code) => me?.can(code) ?? false;

  /// Waiter mode (ERP ADR-0066 D-8): someone who takes restaurant orders but
  /// may not run a till. They work the floor with no shift — send and bill,
  /// never take money.
  bool get isWaiter => me != null && isWaiterLogin(me!);

  static bool isWaiterLogin(Me me) =>
      me.can(Perms.restaurantOrderManage) && !me.can(Perms.sessionOpen);

  /// Kitchen printer (ADR-0066 D-6): a kitchen login on the PC the station
  /// printer is plugged into. It takes no orders — it prints the station's
  /// slips for every till.
  bool get isKitchenOnly => me != null && isKitchenLogin(me!);

  static bool isKitchenLogin(Me me) =>
      me.can(Perms.restaurantKitchenManage) &&
      !me.can(Perms.restaurantOrderManage) &&
      !me.can(Perms.sessionOpen);

  /// VAT fraction for a `vatStatus` (e.g. 0.18); 0 when unknown. Values are
  /// already fractions (see [vatRates]) — no percentage/fraction conversion.
  double vatFractionFor(String vatStatus) => vatRates[vatStatus] ?? 0;

  /// Gross (VAT-inclusive) unit price for the preview total. When the source
  /// price list is VAT-inclusive the stored [amount] is ALREADY gross, so VAT is
  /// not re-applied; otherwise VAT is added exactly once. Falls back to [amount]
  /// when the rate is unknown (net preview).
  double grossUnitPrice(double amount, String vatStatus,
          {bool vatInclusive = false}) =>
      vatInclusive ? amount : amount * (1 + vatFractionFor(vatStatus));

  AppData copyWith({
    AppPhase? phase,
    Me? me,
    PosContext? context,
    PosSession? shift,
    bool clearShift = false,
    BusinessMode? mode,
    bool? busy,
    String? error,
    bool clearError = false,
    String? notice,
    bool clearNotice = false,
    String? cashierId,
    Customer? defaultCustomer,
    Map<String, Unit>? unitsByUid,
    String? currency,
    Map<String, double>? vatRates,
    bool? restaurantOnly,
    bool? serverUnreachable,
    PosTill? till,
    bool clearTill = false,
    bool? offlineSession,
    bool? offlineSignInAvailable,
  }) {
    return AppData(
      phase: phase ?? this.phase,
      me: me ?? this.me,
      context: context ?? this.context,
      shift: clearShift ? null : (shift ?? this.shift),
      mode: mode ?? this.mode,
      busy: busy ?? this.busy,
      error: clearError ? null : (error ?? this.error),
      notice: clearNotice ? null : (notice ?? this.notice),
      cashierId: cashierId ?? this.cashierId,
      defaultCustomer: defaultCustomer ?? this.defaultCustomer,
      unitsByUid: unitsByUid ?? this.unitsByUid,
      currency: currency ?? this.currency,
      vatRates: vatRates ?? this.vatRates,
      restaurantOnly: restaurantOnly ?? this.restaurantOnly,
      serverUnreachable: serverUnreachable ?? this.serverUnreachable,
      till: clearTill ? null : (till ?? this.till),
      offlineSession: offlineSession ?? this.offlineSession,
      offlineSignInAvailable: offlineSignInAvailable ?? this.offlineSignInAvailable,
    );
  }
}

class AppController extends Notifier<AppData> {
  @override
  AppData build() => const AppData();

  /// One-time startup: load persisted config, wire the auth-lost callback,
  /// restore any session, and resolve context. Falls back to login on failure.
  /// Start-up: from the boot screen to sign-in, or straight back into the shift.
  ///
  /// Never leaves the till on the boot screen. Whatever fails here, the cashier lands on
  /// sign-in, where the server address can be fixed and a fresh sign-in made; a failure that
  /// escaped this method used to leave the spinner turning for ever.
  Future<void> bootstrap() async {
    try {
      await _bootstrap();
    } catch (e) {
      debugPrint('POS start-up failed: $e');
      if (state.phase == AppPhase.booting) {
        state = state.copyWith(phase: AppPhase.login, error: startupFailedMessage);
      }
    }
  }

  Future<void> _bootstrap() async {
    // Android: read the paired Bluetooth printers now, so the "Nearby devices"
    // permission is asked when the app opens rather than at the first receipt.
    // The list is needed only at the first receipt: a failure here never stops start-up.
    try {
      await const ReceiptPrinter().refresh();
    } catch (e) {
      debugPrint('POS printer list unavailable at start-up: $e');
    }
    final config = await AppConfig.load();
    ref.read(baseHostProvider.notifier).set(config.baseHost);
    ref.read(apiClientProvider).onAuthLost = onAuthLost;
    final tokens = ref.read(tokenManagerProvider);
    try {
      await tokens.load();
    } catch (e) {
      // A saved sign-in this till cannot read (a damaged or half-written file): forget it
      // so it is not tripped over at every start, and ask for a fresh sign-in.
      debugPrint('POS saved sign-in unreadable, cleared: $e');
      try {
        await tokens.clear();
      } catch (_) {/* nothing more to do: sign-in replaces it */}
      state = state.copyWith(phase: AppPhase.login, error: 'Please sign in again.');
      unawaited(_offerOfflineSignIn());
      return;
    }
    if (!tokens.hasSession) {
      state = state.copyWith(phase: AppPhase.login);
      unawaited(_offerOfflineSignIn());
      return;
    }
    try {
      await _afterAuth();
    } on ApiException catch (e) {
      // Only a genuine auth failure should drop the session. A transient
      // network / 5xx / permission hiccup at startup must NOT wipe a valid
      // token — surface the error and let the cashier retry by signing in.
      if (e.isUnauthorized) await tokens.clear();
      state = state.copyWith(
          phase: AppPhase.login, error: e.message, serverUnreachable: e.isUnreachable);
      // A restart in the middle of an outage: offer offline sign-in (D-7).
      if (e.isUnreachable) unawaited(_offerOfflineSignIn());
    } catch (e) {
      state = state.copyWith(phase: AppPhase.login, error: _friendly(e));
    }
  }

  /// Offers offline sign-in on the sign-in screen when the server does not
  /// answer and this till knows someone who may use it (ERP ADR-0068 D-7).
  Future<void> _offerOfflineSignIn() async {
    try {
      final ok = await ref.read(offlineControllerProvider.notifier).offlineSignInAvailable();
      if (state.phase == AppPhase.login) state = state.copyWith(offlineSignInAvailable: ok);
    } catch (e) {
      debugPrint('POS offline sign-in check failed: $e');
    }
  }

  /// Signs in WITHOUT the server (ERP ADR-0068 D-7): checks [secret] (the
  /// password, or the PIN when [pin]) against the verifier this till derived at
  /// the user's last online sign-in, then lands in the shift this till holds
  /// for them — restored from disk — with the till offline. Selling offline is
  /// all it allows. Returns null when signed in, else the message to show.
  Future<String?> loginOffline(String username, String secret, {bool pin = false}) async {
    state = state.copyWith(busy: true, clearError: true);
    final offline = ref.read(offlineControllerProvider.notifier);
    try {
      final r = await offline.verifyOfflineSignIn(username.trim(), secret, pin: pin);
      final u = r.user;
      if (u == null) {
        state = state.copyWith(busy: false, error: r.error);
        return r.error;
      }
      // Never carry another session's credentials into an offline one: nothing
      // may reach the server on them later (sync waits for an online sign-in).
      await ref.read(tokenManagerProvider).clear();
      final client = ref.read(apiClientProvider);
      client.onAuthLost = onAuthLost;
      client.branchUidOverride = u.context.branchUid;
      final cat = ref.read(offlineCatalogProvider).snapshot;
      final config = await AppConfig.load();
      final till = cat.till;
      final shift = till != null && till.isHeldBy(u.cashierId) && till.openSessionUid != null
          ? offline.restoreShift(till)
          : null;
      state = AppData(
        phase: shift != null ? AppPhase.register : AppPhase.openShift,
        me: u.toMe(),
        context: u.context,
        shift: shift,
        cashierId: u.cashierId,
        mode: config.restaurantOnly ? BusinessMode.restaurant : BusinessMode.supermarket,
        restaurantOnly: config.restaurantOnly,
        defaultCustomer: cat.walkIn,
        unitsByUid: cat.units,
        currency: cat.currency,
        vatRates: cat.vatRates,
        till: till,
        offlineSession: true,
      );
      await offline.enterOfflineSession(u);
      return null;
    } catch (e) {
      final msg = _friendly(e);
      await offline.signedOut();
      state = AppData(phase: AppPhase.login, error: msg, offlineSignInAvailable: true);
      return msg;
    }
  }

  /// The server is back after an offline sign-in: the user signs in online
  /// before anything syncs (D-7). The queue and the shift wait on the device.
  void offlineSessionEnded() {
    ref.read(apiClientProvider).branchUidOverride = null;
    state = AppData(
      phase: AppPhase.login,
      error: 'The server is back. Sign in to send the offline sales and carry on.',
    );
  }

  /// After a successful ONLINE sign-in, the till keeps its own verifier of the
  /// secret for offline sign-in later (D-7). Best effort: a till without a key
  /// store simply offers no offline sign-in.
  Future<void> _rememberForOffline(String username, String secret, {required bool pin}) async {
    final me = state.me;
    final ctx = state.context;
    final cashierId = state.cashierId;
    if (me == null || ctx == null || cashierId == null || !me.can(Perms.saleCreate)) return;
    try {
      await ref.read(offlineSignInStoreProvider).rememberOnline(
          username: username, secret: secret, pin: pin, me: me, cashierId: cashierId, context: ctx);
    } catch (e) {
      debugPrint('POS could not keep an offline sign-in verifier: $e');
    }
  }

  /// The server refused this user's sign-in: an account disabled, locked or
  /// removed loses its offline sign-in at once (D-7). The server does not say
  /// which refusal it was — deliberately — so any definite refusal counts; a
  /// dead line never does.
  Future<void> _forgetIfRefused(String username, ApiException e) async {
    final s = e.statusCode;
    if (s == 401 || s == 403 || s == 423) {
      try {
        await ref.read(offlineSignInStoreProvider).forget(username);
      } catch (_) {}
    }
  }

  Future<void> login(String username, String password) async {
    state = state.copyWith(busy: true, clearError: true, serverUnreachable: false);
    try {
      try {
        await ref.read(authServiceProvider).login(username.trim(), password);
      } on ApiException catch (e) {
        await _forgetIfRefused(username, e);
        rethrow;
      }
      await _afterAuth();
      await _rememberForOffline(username, password, pin: false);
    } on ApiException catch (e) {
      state = state.copyWith(busy: false, error: e.message, serverUnreachable: e.isUnreachable);
      if (e.isUnreachable) unawaited(_offerOfflineSignIn());
    } catch (e) {
      state = state.copyWith(busy: false, error: _friendly(e));
    }
  }

  /// A waiter's PIN sign-in. Returns null when signed in, else the message for
  /// the PIN pad (which stays open for another try).
  Future<String?> loginWithPin(String username, String pin) async {
    state = state.copyWith(busy: true, clearError: true, serverUnreachable: false);
    try {
      try {
        await ref.read(authServiceProvider).pinLogin(username.trim(), pin);
      } on ApiException catch (e) {
        await _forgetIfRefused(username, e);
        rethrow;
      }
      await _afterAuth();
      await _rememberForOffline(username, pin, pin: true);
      return null;
    } on ApiException catch (e) {
      state = state.copyWith(busy: false, serverUnreachable: e.isUnreachable);
      if (e.isUnreachable) unawaited(_offerOfflineSignIn());
      return e.message;
    } catch (e) {
      state = state.copyWith(busy: false);
      return _friendly(e);
    }
  }

  /// Resolve identity + numeric context + cart reference data after a successful
  /// authentication, then land on the open-shift screen.
  Future<void> _afterAuth() async {
    final auth = ref.read(authServiceProvider);
    final ctxSvc = ref.read(contextServiceProvider);
    final parties = ref.read(partyServiceProvider);
    final catalog = ref.read(catalogServiceProvider);

    final me = await auth.me();
    final context = await ctxSvc.resolve(me);

    // Scope every subsequent call to the chosen branch (§02), and re-attach the
    // auth-lost callback in case the API client was rebuilt (e.g. a host change).
    final client = ref.read(apiClientProvider);
    client.onAuthLost = onAuthLost;
    client.branchUidOverride = context.branchUid;

    final units = await catalog.listUnits(context.companyId);
    final unitsByUid = {for (final u in units) u.uid: u};

    Customer? walkIn;
    try {
      walkIn = await parties.findWalkIn(context.companyId);
    } catch (_) {/* CUSTOMER.VIEW may be absent — handled at cart time */}

    // No sales agent is chosen here. The sale goes up without one and the server credits it to the
    // signed-in user's own internal agent, creating it on first use. This used to send the FIRST
    // agent in the company list whenever the user could read agents (a Sales Manager, say), so
    // every sale they rang was credited to whoever happened to sort first.

    final currency = context.company.baseCurrency ??
        walkIn?.defaultCurrency ??
        'TZS';

    // Best-effort VAT rates so the preview total is VAT-inclusive and matches
    // the server gross (needs TAXRATE.VIEW; absent -> preview shows net prices).
    Map<String, double> vatRates = const {};
    try {
      vatRates = await catalog.taxRatesByStatus(context.companyId);
    } catch (_) {/* no TAXRATE.VIEW — net preview */}

    // Resume an existing OPEN session for this cashier (orphaned-shift recovery
    // after a restart / re-login) instead of forcing a duplicate-open later.
    //
    // The status filter is essential: unfiltered, this is every session the
    // company ever had, so past one page the still-OPEN row is simply not there
    // and the cashier is locked out of a till they themselves hold.
    //
    // "No open shift" and "we couldn't look" are different answers and must not
    // be swallowed into the same silence — a miss is the normal case, a failure
    // is why a cashier is left staring at an "In use" till with no explanation.
    final sub = jwtSub(ref.read(tokenManagerProvider).bundle?.accessToken);
    PosSession? resumable;
    String? notice;
    try {
      if (sub != null) {
        final open = await ref
            .read(sessionServiceProvider)
            .list(context.companyId, status: PosSessionStatus.open.wire, size: 50);
        resumable = open
            .where((s) => s.status.isOpen && s.cashierId == sub)
            .firstOrNull;
      }
    } on ApiException catch (e) {
      debugPrint('POS resume lookup failed: ${e.statusCode} ${e.message}');
      notice = "We couldn't check whether you already have a shift open. "
          'If your till shows as in use, open it again from the list below.';
    } catch (e) {
      debugPrint('POS resume lookup failed: $e');
      notice = "We couldn't check whether you already have a shift open. "
          'If your till shows as in use, open it again from the list below.';
    }

    // A shift this cashier opened OFFLINE is not on the server yet; the device's
    // till row still holds it. Resume it (the sync below creates it) rather
    // than leave the cashier to open a second shift on the same till.
    if (resumable == null && sub != null) {
      final offlineCtrl = ref.read(offlineControllerProvider.notifier);
      await ref.read(offlineCatalogProvider).load();
      await ref.read(offlineQueueProvider).load();
      final held = ref.read(offlineCatalogProvider).snapshot.till;
      if (held != null &&
          held.branchId == context.branchId &&
          held.isHeldBy(sub) &&
          (held.openSessionUid ?? '').startsWith(kOfflineShiftPrefix)) {
        resumable = offlineCtrl.restoreShift(held);
      }
    }

    // The till behind a resumed shift: its code numbers offline sales and its
    // setting says whether it may sell offline. Best effort — a cashier without
    // POS.TILL.VIEW still resumes; that till then simply cannot go offline.
    PosTill? till;
    final offlineHeld = offlineShiftKeyOf(resumable) != null;
    if (offlineHeld) till = ref.read(offlineCatalogProvider).snapshot.till;
    if (resumable != null && !offlineHeld) {
      final tillId = resumable.posTillId;
      try {
        final tills = await ref
            .read(tillServiceProvider)
            .listByBranch(context.companyId, context.branchId);
        till = tills.where((t) => t.id == tillId).firstOrNull;
      } catch (_) {/* no till detail: no offline selling on this shift */}
    }

    // A waiter has no till to open: straight to the restaurant floor.
    final waiter = AppData.isWaiterLogin(me) || AppData.isKitchenLogin(me);
    final config = await AppConfig.load();
    await _refreshWaiters(me, config);

    state = state.copyWith(
      phase: waiter || resumable != null ? AppPhase.register : AppPhase.openShift,
      mode: waiter || config.restaurantOnly ? BusinessMode.restaurant : null,
      restaurantOnly: config.restaurantOnly,
      me: me,
      context: context,
      shift: resumable,
      cashierId: sub,
      busy: false,
      clearError: true,
      notice: notice,
      clearNotice: notice == null,
      defaultCustomer: walkIn,
      unitsByUid: unitsByUid,
      currency: currency,
      vatRates: vatRates,
      till: till,
      clearTill: till == null,
    );
    final offline = ref.read(offlineControllerProvider.notifier);
    if (till != null) await offline.tillChanged(till);
    unawaited(offline.signedIn());
  }

  void setMode(BusinessMode mode) {
    if (!state.modes.contains(mode)) return;
    state = state.copyWith(mode: mode);
  }

  /// Re-reads the per-till settings after the restaurant Settings changed them.
  Future<void> reloadDeviceSettings() async {
    final config = await AppConfig.load();
    state = state.copyWith(
      restaurantOnly: config.restaurantOnly,
      mode: config.restaurantOnly ? BusinessMode.restaurant : null,
    );
  }

  /// Keeps this till's waiter tiles current (J COB 2026-10-30). Best effort: a
  /// login without the restaurant, or a server without the list, keeps the old
  /// tiles rather than wiping them.
  Future<void> _refreshWaiters(Me me, AppConfig config) async {
    if (!me.can(Perms.restaurantOrderManage) && !me.can(Perms.restaurantSetupManage)) return;
    try {
      final fresh = await ref.read(restaurantServiceProvider).listWaiters();
      config.waiters = fresh;
      await config.save();
    } catch (_) {/* keep the tiles we have */}
  }

  /// The floor's own refresh of the tiles, while a till is signed in.
  Future<void> refreshWaiterTiles() async {
    final me = state.me;
    if (me == null) return;
    await _refreshWaiters(me, await AppConfig.load());
  }

  /// Open a shift on [tillUid] with [openingFloat] in the chosen [mode].
  ///
  /// [till] is the till row picked on the open-shift screen; it is kept so the
  /// shift can sell offline later if that till allows it (ERP ADR-0068).
  Future<void> openShift(
      String tillUid, double openingFloat, BusinessMode mode, {PosTill? till}) async {
    state = state.copyWith(busy: true, clearError: true);
    try {
      final session =
          await ref.read(sessionServiceProvider).open(tillUid, openingFloat);
      final held = till?.withOccupancy(
          sessionUid: session.uid, cashierId: state.cashierId, openedAt: session.openedAt);
      state = state.copyWith(
          phase: AppPhase.register,
          shift: session,
          mode: state.restaurantOnly ? BusinessMode.restaurant : mode,
          busy: false,
          till: held,
          clearTill: held == null);
      await ref.read(offlineControllerProvider.notifier).tillChanged(held);
    } on ApiException catch (e) {
      state = state.copyWith(busy: false, error: e.message);
    }
  }

  /// Opens a provisional shift while the till is offline (ERP ADR-0068 D-4):
  /// the server creates it at sync and the sales rung in it land inside it.
  Future<void> openOfflineShift(double openingFloat, BusinessMode mode) async {
    state = state.copyWith(busy: true, clearError: true);
    try {
      final offline = ref.read(offlineControllerProvider.notifier);
      final session = await offline.openOfflineShift(openingFloat);
      final till = offline.currentTill;
      state = state.copyWith(
          phase: AppPhase.register,
          shift: session,
          mode: state.restaurantOnly ? BusinessMode.restaurant : mode,
          busy: false,
          till: till,
          clearNotice: true);
    } catch (e) {
      state = state.copyWith(busy: false, error: _friendly(e));
    }
  }

  /// Re-reads the till row (its offline setting can change in the office).
  void refreshTill(PosTill till) {
    if (state.till?.uid == till.uid) state = state.copyWith(till: till);
  }

  /// Pick up a shift this cashier already has open on a till — the recovery path
  /// after a force-close, where the session is still OPEN server-side because
  /// nothing but a counted cash-up may ever close it.
  ///
  /// [fallbackTill] is the till row the resume was launched from. Reading the
  /// session takes POS.SESSION.VIEW, which a cashier may simply not hold (the
  /// same refusal that raises the "couldn't check for an open shift" notice at
  /// login), and the power drops mid-shift on a real shop floor. Neither is an
  /// answer about the shift, so rather than strand the cashier on the picker we
  /// enter the register on what the till row already carries — the session uid
  /// the register posts against, and when it was opened.
  Future<void> resumeShift(String sessionUid, BusinessMode mode,
      {PosTill? fallbackTill}) async {
    state = state.copyWith(busy: true, clearError: true);
    try {
      final session =
          await ref.read(sessionServiceProvider).getByUid(sessionUid);
      _enterShift(session, mode, till: fallbackTill);
    } on ApiException catch (e) {
      // A 404/409 IS an answer about the session and must not be papered over;
      // a refusal or a dead line is not.
      final unanswered = e.isForbidden || e.isNetwork || e.isTimeout;
      if (fallbackTill != null && unanswered) {
        debugPrint('POS resume read failed: ${e.statusCode} ${e.message}');
        _enterShift(
            PosSession.fromOpenTill(fallbackTill, sessionUid: sessionUid),
            mode,
            till: fallbackTill);
        return;
      }
      state = state.copyWith(busy: false, error: e.message);
    } catch (e) {
      // Anything that is not an ApiException used to escape this method, and
      // the app then sat busy forever on a spinner that could never resolve.
      debugPrint('POS resume failed: $e');
      state = state.copyWith(busy: false, error: _friendly(e));
    }
  }

  /// Land in the register on [session], clearing the login-time shift notice —
  /// whatever it warned about, we are now in the shift it was about.
  void _enterShift(PosSession session, BusinessMode mode, {PosTill? till}) {
    state = state.copyWith(
        phase: AppPhase.register,
        shift: session,
        mode: state.restaurantOnly ? BusinessMode.restaurant : mode,
        busy: false,
        clearNotice: true,
        till: till,
        clearTill: till == null);
    if (till != null) {
      unawaited(ref.read(offlineControllerProvider.notifier).tillChanged(till));
    }
  }

  /// Resumes this cashier's own server shift while the till is offline (the
  /// line went down while they were on the open-shift screen). Built from the
  /// cached till row, exactly like the online fallback in [resumeShift].
  void resumeShiftOffline(PosTill till, BusinessMode mode) {
    final uid = till.openSessionUid;
    if (uid == null) return;
    _enterShift(PosSession.fromOpenTill(till, sessionUid: uid), mode, till: till);
  }

  /// Replace the current shift snapshot (after payout/close/x-read refresh).
  void updateShift(PosSession session) => state = state.copyWith(shift: session);

  /// Refresh the shift from the server.
  Future<void> refreshShift() async {
    final uid = state.shift?.uid;
    if (uid == null) return;
    try {
      final s = await ref.read(sessionServiceProvider).getByUid(uid);
      state = state.copyWith(shift: s);
    } catch (_) {/* keep last-known on a transient read error */}
  }

  /// After a session is reconciled (terminal), drop back to the open-shift screen.
  void endShift() {
    final till = state.till;
    state = state.copyWith(phase: AppPhase.openShift, clearShift: true, clearTill: true);
    // The device's cached copy of the till must not keep saying it is occupied.
    if (till != null) {
      unawaited(ref.read(offlineControllerProvider.notifier).tillChanged(till.withOccupancy()));
    }
  }

  Future<void> logout() async {
    await ref.read(offlineControllerProvider.notifier).signedOut();
    try {
      await ref.read(authServiceProvider).logout();
    } catch (_) {}
    ref.read(apiClientProvider).branchUidOverride = null;
    state = const AppData(phase: AppPhase.login);
    // Still no server? The next person can sign in offline (D-7).
    unawaited(_offerOfflineSignIn());
  }

  /// A 401 that could not be refreshed away — force re-login.
  void onAuthLost() {
    unawaited(ref.read(offlineControllerProvider.notifier).signedOut());
    ref.read(apiClientProvider).branchUidOverride = null;
    state = const AppData(
      phase: AppPhase.login,
      error: 'Your session ended. Please sign in again.',
    );
  }

  void clearError() => state = state.copyWith(clearError: true);

  void clearNotice() => state = state.copyWith(clearNotice: true);

  /// Strips the "Bad state:" prefix that StateError.toString() adds, so context
  /// errors (e.g. "This user is not assigned to any company.") read cleanly.
  String _friendly(Object e) => e is StateError ? e.message : e.toString();

  /// Shown on the sign-in screen when start-up failed before the server was asked anything.
  static const startupFailedMessage =
      'OrbixPOS could not finish starting. Check the server address in Server setup, '
      'then sign in. If this keeps happening, reinstall OrbixPOS with '
      '"Reset this till\'s settings" ticked.';
}

final appControllerProvider =
    NotifierProvider<AppController, AppData>(AppController.new);
