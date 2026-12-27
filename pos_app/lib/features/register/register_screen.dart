import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../offline/offline_controller.dart';
import '../../state/app_controller.dart';
import '../../state/basket_offers.dart';
import '../../state/cart_controller.dart';
import '../../state/parked_sale_store.dart';
import '../../state/sold_out_store.dart';
import '../../widgets/ui.dart';
import '../offline/offline_widgets.dart';
import '../payment/pending_sale_recovery.dart';
import '../receipt/report_text.dart' show formatQty;
import '../restaurant/money_entry.dart';
import '../session/session_menu.dart';
import 'pharmacy_register.dart';
import 'restaurant_register.dart';
import 'supermarket_register.dart';

class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});
  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  /// Keeps the sold-out badges current on the ordinary registers. The restaurant
  /// floor asks with its own refresh.
  Timer? _soldOutTicker;

  void _refreshSoldOut() {
    if (!mounted || ref.read(appControllerProvider).mode == BusinessMode.restaurant) return;
    unawaited(ref.read(soldOutProvider.notifier).refresh());
    unawaited(ref.read(basketOffersProvider.notifier).refresh());
  }

  /// A sale, tip or deposit that never got its answer is settled first.
  Future<void> _settleUnanswered() async {
    await resolvePendingSale(context, ref);
    if (mounted) await resolvePendingMoney(context, ref);
  }

  @override
  void dispose() {
    _soldOutTicker?.cancel();
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    _soldOutTicker = Timer.periodic(const Duration(minutes: 1), (_) => _refreshSoldOut());
    // Seed the basket with the resolved defaults for this shift.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final app = ref.read(appControllerProvider);
      ref.read(cartProvider.notifier).start(
            customer: app.defaultCustomer,
            currency: app.currency,
          );
      // Surface an interrupted sale as soon as the till is back at the register,
      // rather than waiting until the cashier next reaches the payment sheet.
      // Offline it cannot be checked; the offline payment sheet warns instead.
      if (mounted && !ref.read(offlineControllerProvider).offline) {
        _settleUnanswered();
      }
      _refreshSoldOut();
    });
  }

  @override
  Widget build(BuildContext context) {
    final mode = ref.watch(appControllerProvider.select((s) => s.mode));
    final offline = ref.watch(offlineControllerProvider.select((s) => s.offline));
    final main = ref.watch(offlineControllerProvider.select((s) => s.restaurantMain));
    final over = ref.watch(appControllerProvider.select((s) => s.shift?.status.isOver ?? false));
    // Without internet the main till runs the restaurant (ERP ADR-0085
    // D). An older server knows no main till, and it stops as before.
    Widget restaurant() => !offline || main == true
        ? const RestaurantRegister()
        : main == false
            ? const UseMainTill()
            : const _RestaurantOffline();
    return Scaffold(
      backgroundColor: AppColors.bg,
      body: SafeArea(
        child: Column(
          children: [
            const _TopBar(),
            const _BranchFallbackStrip(),
            const _SubscriptionBanner(),
            // ERP ADR-0068: the always-visible OFFLINE banner / connection strip.
            const OfflineStatusStrip(),
            Expanded(
              child: switch (mode) {
                // The restaurant stays alive behind the cover: this till may be
                // the one that prints the kitchen slips of every waiter.
                BusinessMode.restaurant => Stack(
                    fit: StackFit.expand,
                    children: [
                      Offstage(
                          offstage: over,
                          child: ExcludeFocus(excluding: over, child: restaurant())),
                      if (over) const _ShiftClosed(),
                    ],
                  ),
                _ when over => const _ShiftClosed(),
                BusinessMode.supermarket => const SupermarketRegister(),
                BusinessMode.pharmacy => const PharmacyRegister(),
              },
            ),
          ],
        ),
      ),
    );
  }
}

/// Covers the selling screen once the shift is closed, so nobody rings up a sale
/// the server will refuse. The session menu stays: that is where the shift is
/// reconciled. What was still in the basket or on hold is named, not dropped in
/// silence.
class _ShiftClosed extends ConsumerStatefulWidget {
  const _ShiftClosed();
  @override
  ConsumerState<_ShiftClosed> createState() => _ShiftClosedState();
}

class _ShiftClosedState extends ConsumerState<_ShiftClosed> {
  List<ParkedSale> _held = const [];

  @override
  void initState() {
    super.initState();
    _loadHeld();
  }

  Future<void> _loadHeld() async {
    final uid = ref.read(appControllerProvider).shift?.uid;
    if (uid == null) return;
    final held = await ref.read(parkedSaleStoreProvider).list(uid);
    if (mounted) setState(() => _held = held);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final done = ref.watch(
        appControllerProvider.select((s) => s.shift?.status.isReconciled ?? false));
    final lines = ref.watch(cartProvider.select((c) => c.lines));
    final notPaid = [
      for (final l in lines) '${formatQty(l.quantity)} × ${l.product.name}',
      for (final p in _held) t.regShiftHeldSale(p.label),
    ];
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(24),
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 520),
          child: Column(
            key: const Key('shift-closed'),
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.lock_outline, size: 46, color: AppColors.ink2),
              const SizedBox(height: 12),
              Text(t.regShiftClosedTitle,
                  textAlign: TextAlign.center,
                  style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
              const SizedBox(height: 8),
              Text(done ? t.regShiftDoneBody : t.regShiftClosedBody,
                  textAlign: TextAlign.center, style: const TextStyle(color: AppColors.ink2)),
              if (notPaid.isNotEmpty) ...[
                const SizedBox(height: 14),
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: AppColors.warnSoft,
                    borderRadius: AppRadii.brSm,
                    border: Border.all(color: const Color(0xFFFDE68A)),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(t.regShiftNotPaid,
                          style: const TextStyle(
                              color: AppColors.warn, fontWeight: FontWeight.w700)),
                      const SizedBox(height: 4),
                      for (final what in notPaid) Text(what),
                    ],
                  ),
                ),
              ],
              const SizedBox(height: 18),
              if (done) ...[
                OrbixButton(
                  label: t.regShiftNew,
                  icon: Icons.play_arrow,
                  large: true,
                  onPressed: () => ref.read(appControllerProvider.notifier).endShift(),
                ),
                const SizedBox(height: 8),
              ],
              OrbixButton(
                label: t.regSessionMenu,
                icon: Icons.menu,
                kind: done ? BtnKind.ghost : BtnKind.primary,
                large: !done,
                onPressed: () => openSessionMenu(context, ref),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// The restaurant register while the till is offline, on a server that knows no
/// main till (ERP ADR-0068 phase 1).
///
/// Restaurant orders — tables, kitchen and bar slips, bills — live on the
/// server, so they cannot be worked offline yet. Nothing is lost: every open
/// order stays on the server exactly as it was and is billed when the till is
/// back. Quick sales can still be rung offline on the other register.
class _RestaurantOffline extends ConsumerWidget {
  const _RestaurantOffline();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final app = ref.watch(appControllerProvider);
    final quick = app.modes.contains(BusinessMode.supermarket);
    return Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 520),
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.cloud_off, size: 46, color: AppColors.danger),
              const SizedBox(height: 12),
              Text(context.l10n.regRestaurantOfflineTitle,
                  textAlign: TextAlign.center,
                  style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
              const SizedBox(height: 8),
              Text(
                context.l10n.regRestaurantOfflineBody,
                textAlign: TextAlign.center,
                style: const TextStyle(color: AppColors.ink2),
              ),
              const SizedBox(height: 18),
              if (quick)
                OrbixButton(
                  label: context.l10n.regUseQuickSale,
                  icon: Icons.shopping_cart_outlined,
                  large: true,
                  onPressed: () =>
                      ref.read(appControllerProvider.notifier).setMode(BusinessMode.supermarket),
                )
              else
                Text(
                  context.l10n.regRestaurantOnlyOffline,
                  textAlign: TextAlign.center,
                  style: const TextStyle(color: AppColors.warn, fontWeight: FontWeight.w600),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

/// A non-blocking warning strip surfaced when the shift's branch was resolved by
/// fallback (the operator's intended branch couldn't be confirmed). Shown here so
/// a resumed session — which skips the open-shift screen — still warns the cashier.
class _BranchFallbackStrip extends ConsumerWidget {
  const _BranchFallbackStrip();
  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final ctx = ref.watch(appControllerProvider.select((s) => s.context));
    if (ctx == null || !ctx.branchFallback) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 10, 12, 0),
      child: BranchFallbackBanner(ctx.branch.name),
    );
  }
}

/// Subscription due / overdue / read-only (ERP ADR-0069 D-6, ADR-0075).
class _SubscriptionBanner extends ConsumerWidget {
  const _SubscriptionBanner();
  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final sub = ref.watch(appControllerProvider.select((s) => s.me?.subscription));
    final message = sub?.bannerMessage();
    if (sub == null || message == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 10, 12, 0),
      child: SubscriptionStrip(message, severe: sub.readOnly),
    );
  }
}

class _TopBar extends ConsumerWidget {
  const _TopBar();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final app = ref.watch(appControllerProvider);
    final ctx = app.context;
    final shift = app.shift;
    // A tablet in portrait has no room for the chips; the branch and session
    // are still in the session menu.
    final width = MediaQuery.sizeOf(context).width;
    final compact = width < 900;
    // A phone: the brand mark alone, and the mode switch as a dropdown.
    final phone = width < 600;
    // On a small till the three pills only fit scaled down to nothing.
    final menu = width < 1200;
    return Container(
      height: 60,
      padding: EdgeInsets.symmetric(horizontal: phone ? 8 : 18),
      decoration: const BoxDecoration(
        color: AppColors.panel,
        border: Border(bottom: BorderSide(color: AppColors.line)),
      ),
      child: Row(
        children: [
          if (!phone) const Brand(),
          if (!phone) const SizedBox(width: 16),
          if (ctx != null && !compact)
            InfoChip(
                icon: Icons.store_outlined,
                label: ctx.branch.name,
                value: ctx.company.name),
          const SizedBox(width: 8),
          if (shift != null && !compact)
            InfoChip(
                icon: Icons.receipt_long_outlined,
                label: context.l10n.regChipSession,
                value: shift.status.isOver
                    ? '${shift.sessionNumber} · ${shift.status.labelIn(context.l10n)}'
                    : shift.sessionNumber,
                ok: !shift.status.isOver),
          if (app.isWaiter && !compact)
            InfoChip(
                icon: Icons.room_service_outlined,
                label: context.l10n.regChipWaiter,
                value: context.l10n.regChipOrdersOnly),
          if (app.isKitchenOnly && !compact)
            InfoChip(
                icon: Icons.print_outlined,
                label: context.l10n.regChipKitchenPrinter,
                value: context.l10n.regChipPrintsSlips),
          const Spacer(),
          // A waiter works the restaurant only; the other modes sell over a till.
          if (!app.isWaiter && !app.isKitchenOnly)
            Expanded(
              flex: 20,
              child: Center(
                child: FittedBox(
                    fit: BoxFit.scaleDown,
                    child: menu ? const _ModeMenu() : const _ModeSwitch()),
              ),
            ),
          const Spacer(),
          IconButton(
            tooltip: context.l10n.regSessionMenu,
            onPressed: () => openSessionMenu(context, ref),
            icon: const Icon(Icons.menu, color: AppColors.ink2),
          ),
          const SizedBox(width: 4),
          Avatar(app.me?.displayName ?? '?', size: 34),
        ],
      ),
    );
  }
}

/// Switching mode mid-basket would orphan lines — guard it.
void _switchMode(BuildContext context, WidgetRef ref, BusinessMode m) {
  final mode = ref.read(appControllerProvider).mode;
  if (!ref.read(cartProvider).isEmpty && m != mode) {
    showToast(context, context.l10n.regFinishBeforeSwitch);
    return;
  }
  ref.read(appControllerProvider.notifier).setMode(m);
}

/// The mode switch on a narrow screen: the current mode, tap to pick another.
/// Scaled-down pills were unreadable on a phone.
class _ModeMenu extends ConsumerWidget {
  const _ModeMenu();
  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final mode = ref.watch(appControllerProvider.select((s) => s.mode));
    final modes = ref.watch(appControllerProvider.select((s) => s.modes));
    final label = Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        color: AppColors.panel2,
        borderRadius: AppRadii.brPill,
        border: Border.all(color: AppColors.line),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text('${mode.glyph}  ${mode.labelIn(context.l10n)}',
              style: const TextStyle(
                  fontSize: 13.5, fontWeight: FontWeight.w600, color: AppColors.ink)),
          if (modes.length > 1) const Icon(Icons.arrow_drop_down, color: AppColors.ink2),
        ],
      ),
    );
    if (modes.length < 2) return label;
    return PopupMenuButton<BusinessMode>(
      tooltip: context.l10n.regChangeMode,
      onSelected: (m) => _switchMode(context, ref, m),
      itemBuilder: (_) => [
        for (final m in modes)
          CheckedPopupMenuItem<BusinessMode>(
              value: m, checked: m == mode, child: Text('${m.glyph}  ${m.labelIn(context.l10n)}')),
      ],
      child: label,
    );
  }
}

class _ModeSwitch extends ConsumerWidget {
  const _ModeSwitch();
  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final mode = ref.watch(appControllerProvider.select((s) => s.mode));
    // A restaurant-only till (J COB 2026-10-30) offers no other register.
    final modes = ref.watch(appControllerProvider.select((s) => s.modes));
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(
        color: AppColors.panel2,
        borderRadius: AppRadii.brPill,
        border: Border.all(color: AppColors.line),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: modes.map((m) {
          final active = mode == m;
          return InkWell(
            borderRadius: AppRadii.brPill,
            onTap: () => _switchMode(context, ref, m),
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
              decoration: BoxDecoration(
                color: active ? AppColors.ink : Colors.transparent,
                borderRadius: AppRadii.brPill,
              ),
              child: Text('${m.glyph}  ${m.labelIn(context.l10n)}',
                  style: TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w600,
                      color: active ? Colors.white : AppColors.ink2)),
            ),
          );
        }).toList(),
      ),
    );
  }
}

