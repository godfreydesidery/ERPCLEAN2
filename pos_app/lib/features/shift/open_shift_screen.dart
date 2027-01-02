import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/pos.dart';
import '../../offline/offline_controller.dart';
import '../../state/app_controller.dart';
import '../../state/providers.dart';
import '../../widgets/count_warnings.dart';
import '../../widgets/ui.dart';
import '../dashboard/dashboard_screen.dart';
import '../offline/offline_widgets.dart';
import '../session/session_menu.dart';

class OpenShiftScreen extends ConsumerStatefulWidget {
  const OpenShiftScreen({super.key});
  @override
  ConsumerState<OpenShiftScreen> createState() => _OpenShiftScreenState();
}

class _OpenShiftScreenState extends ConsumerState<OpenShiftScreen> {
  final _float = TextEditingController(text: '0');
  String? _tillUid;

  /// What the last shift left in the chosen till (ERP ADR-0092).
  double? _lastCount;
  late Future<List<PosTill>> _tills;

  @override
  void initState() {
    super.initState();
    _tills = _loadTills();
  }

  @override
  void dispose() {
    _float.dispose();
    super.dispose();
  }

  /// Picks a till, and offers the cash its last shift left as the float.
  Future<void> _choose(PosTill t) async {
    setState(() {
      _tillUid = t.uid;
      _lastCount = null;
    });
    final last = await ref.read(sessionServiceProvider).lastTillCount(t.uid);
    if (mounted && _tillUid == t.uid) setState(() => _lastCount = last);
  }

  /// The offer under the float; nothing once the float already says so.
  Widget _lastCountOffer(AppData app) {
    final last = _lastCount;
    if (last == null || last <= 0 || parseAmount(_float.text) == last) {
      return const SizedBox.shrink();
    }
    final t = context.l10n;
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Wrap(
        crossAxisAlignment: WrapCrossAlignment.center,
        spacing: 8,
        children: [
          Text(t.shiftLastCount(formatMoneyParts(last, app.currency)),
              style: const TextStyle(fontSize: 13, color: AppColors.ink2)),
          TextButton(
            onPressed: () => setState(() => _float.text =
                last == last.roundToDouble() ? last.toStringAsFixed(0) : '$last'),
            child: Text(t.shiftUseLastCount),
          ),
        ],
      ),
    );
  }

  Future<List<PosTill>> _loadTills() async {
    final ctx = ref.read(appControllerProvider).context!;
    final tills = await ref
        .read(tillServiceProvider)
        .listByBranch(ctx.companyId, ctx.branchId);
    // Phone tills (ERP ADR-0074) open only for their own user, in the OrbixHQ app.
    return tills.where((t) => !t.isMobile).toList();
  }

  /// Re-fetches the tills. Wired to pull-to-refresh, the Retry button and every
  /// action that frees a till, so a cashier never has to restart the app to see
  /// that a supervisor released one.
  Future<void> _reload() async {
    final tills = _loadTills();
    setState(() {
      _tillUid = null;
      _lastCount = null;
      _tills = tills;
    });
    try {
      await tills;
    } catch (_) {/* the grid renders the failure itself */}
  }

  Future<void> _open() async {
    final app = ref.read(appControllerProvider);
    if (_tillUid == null) {
      showToast(context, context.l10n.shiftPickTillFirst);
      return;
    }
    final float = parseAmount(_float.text) ?? 0;
    // The till row travels with the shift: its code numbers offline sales and
    // its setting says whether it may sell offline (ERP ADR-0068).
    PosTill? till;
    try {
      till = (await _tills).where((t) => t.uid == _tillUid).firstOrNull;
    } catch (_) {/* the open below reports the real problem */}
    await ref
        .read(appControllerProvider.notifier)
        .openShift(_tillUid!, float, app.mode, till: till);
    final err = ref.read(appControllerProvider).error;
    if (err != null && mounted) showToast(context, err);
  }

  @override
  Widget build(BuildContext context) {
    final app = ref.watch(appControllerProvider);
    final screen = MediaQuery.sizeOf(context);
    final phone = screen.width < 600;
    // On a low screen the float and Open session stay put under the scroll.
    final pinned = screen.height < 720;
    return Scaffold(
      body: SafeArea(
        child: Column(children: [
          Expanded(child: RefreshIndicator(
          onRefresh: _reload,
          child: Center(
            child: SingleChildScrollView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: EdgeInsets.symmetric(horizontal: phone ? 16 : 24, vertical: phone ? 18 : 28),
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 720),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    _head(app, phone: phone),
                    if (app.context?.branchFallback ?? false) ...[
                      const SizedBox(height: 14),
                      BranchFallbackBanner(app.context!.branch.name),
                    ],
                    const OfflineStatusStrip(padding: EdgeInsets.only(top: 14)),
                    if (app.me?.subscription?.bannerMessage() != null) ...[
                      const SizedBox(height: 14),
                      SubscriptionStrip(app.me!.subscription!.bannerMessage()!,
                          severe: app.me!.subscription!.readOnly),
                    ],
                    if (app.notice != null) ...[
                      const SizedBox(height: 14),
                      NoticeStrip(app.notice!,
                          onDismiss: () => ref
                              .read(appControllerProvider.notifier)
                              .clearNotice()),
                    ],
                    const SizedBox(height: 24),
                    SectionLabel(context.l10n.shiftBusinessMode),
                    _modeCards(app, phone: phone),
                    const SizedBox(height: 12),
                    Row(
                      children: [
                        Expanded(child: SectionLabel(context.l10n.shiftChooseTill)),
                        TextButton.icon(
                          onPressed: _reload,
                          icon: const Icon(Icons.refresh, size: 16),
                          label: Text(context.l10n.commonRefresh),
                        ),
                        if (app.can('POS.TILL.MANAGE'))
                          TextButton.icon(
                            onPressed: _createTill,
                            icon: const Icon(Icons.add, size: 16),
                            label: Text(context.l10n.shiftNewTill),
                          ),
                      ],
                    ),
                    _tillGrid(app),
                    if (!pinned) ...[
                      const SizedBox(height: 24),
                      _floatRow(app, phone: phone),
                    ],
                  ],
                ),
              ),
            ),
          ),
          )),
          if (pinned)
            Container(
              alignment: Alignment.center,
              padding: EdgeInsets.symmetric(horizontal: phone ? 16 : 24, vertical: 10),
              decoration: const BoxDecoration(
                  color: AppColors.panel,
                  border: Border(top: BorderSide(color: AppColors.line))),
              child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 720),
                  child: _floatRow(app, phone: phone)),
            ),
        ]),
      ),
    );
  }

  /// [phone]: the signed-in user shrinks to the avatar, so the header fits.
  Widget _head(AppData app, {bool phone = false}) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Brand(),
              const SizedBox(height: 14),
              Text(context.l10n.shiftOpenShiftTitle,
                  style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text(
                '${app.context?.company.name ?? ''} · ${app.context?.branch.name ?? ''}',
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(color: AppColors.ink2),
              ),
              // A manager looks at sales without opening a shift: opening one just
              // to look starts a real cash session someone must close and reconcile.
              if (app.can(Perms.salesInvoiceView)) ...[
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 4,
                  children: [
                    OutlinedButton.icon(
                      onPressed: () => showDashboard(context),
                      icon: const Icon(Icons.insights_outlined, size: 18),
                      label: Text(context.l10n.shiftSalesDashboard),
                    ),
                    OutlinedButton.icon(
                      onPressed: () => showTodaysSales(context, ref),
                      icon: const Icon(Icons.receipt_long_outlined, size: 18),
                      label: Text(context.l10n.shiftTodaysSales),
                    ),
                  ],
                ),
              ],
            ],
          ),
        ),
        const SizedBox(width: 12),
        Row(
          children: [
            Tooltip(
              message: app.me?.displayName ?? '',
              child: Avatar(app.me?.displayName ?? '?', size: 42),
            ),
            if (!phone) ...[
              const SizedBox(width: 11),
              ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 200),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(app.me?.displayName ?? '',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontWeight: FontWeight.w700)),
                    Text('@${app.me?.username ?? ''}',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(color: AppColors.ink3, fontSize: 12)),
                  ],
                ),
              ),
            ],
            const SizedBox(width: 8),
            IconButton(
              tooltip: context.l10n.shiftSignOut,
              onPressed: () =>
                  ref.read(appControllerProvider.notifier).logout(),
              icon: const Icon(Icons.logout, color: AppColors.ink2),
            ),
          ],
        ),
      ],
    );
  }

  /// [phone]: one card per row, the glyph beside the words; three cards across
  /// a phone broke "Supermarket" mid-word.
  Widget _modeCards(AppData app, {bool phone = false}) {
    if (phone) {
      return Column(
        children: [
          for (final m in app.modes)
            Padding(
              padding: EdgeInsets.only(bottom: m == app.modes.last ? 0 : 8),
              child: InkWell(
                borderRadius: AppRadii.brLg,
                onTap: () => ref.read(appControllerProvider.notifier).setMode(m),
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                  decoration: BoxDecoration(
                    color: app.mode == m ? AppColors.brandSoft : AppColors.panel,
                    borderRadius: AppRadii.brLg,
                    border: Border.all(
                        color: app.mode == m ? AppColors.brand : AppColors.line2, width: 1.5),
                  ),
                  child: Row(
                    children: [
                      Text(m.glyph, style: const TextStyle(fontSize: 24)),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(m.labelIn(context.l10n),
                                style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                            Text(m.blurbIn(context.l10n),
                                style: const TextStyle(color: AppColors.ink2, fontSize: 12)),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
        ],
      );
    }
    return Row(
      children: app.modes.map((m) {
        final active = app.mode == m;
        return Expanded(
          child: Padding(
            padding: EdgeInsets.only(right: m == app.modes.last ? 0 : 12),
            child: InkWell(
              borderRadius: AppRadii.brLg,
              onTap: () => ref.read(appControllerProvider.notifier).setMode(m),
              child: Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: active ? AppColors.brandSoft : AppColors.panel,
                  borderRadius: AppRadii.brLg,
                  border: Border.all(
                      color: active ? AppColors.brand : AppColors.line2,
                      width: 1.5),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(m.glyph, style: const TextStyle(fontSize: 26)),
                    const SizedBox(height: 6),
                    Text(m.labelIn(context.l10n),
                        style: const TextStyle(
                            fontSize: 15, fontWeight: FontWeight.w700)),
                    const SizedBox(height: 2),
                    Text(m.blurbIn(context.l10n),
                        style: const TextStyle(
                            color: AppColors.ink2, fontSize: 12)),
                  ],
                ),
              ),
            ),
          ),
        );
      }).toList(),
    );
  }

  Widget _tillGrid(AppData app) {
    return FutureBuilder<List<PosTill>>(
      future: _tills,
      builder: (context, snap) {
        if (snap.connectionState == ConnectionState.waiting) {
          return const Padding(
            padding: EdgeInsets.all(24),
            child: Center(child: CircularProgressIndicator()),
          );
        }
        final offline = ref.watch(offlineControllerProvider.select((s) => s.offline));
        if (snap.hasError || offline) {
          final e = snap.error;
          final unreachable = offline || (e is ApiException && e.isUnreachable);
          final msg = offline
              ? context.l10n.shiftTillsOffline
              : e is ApiException
                  ? e.message
                  : context.l10n.shiftCouldNotLoadTills;
          return Column(
            children: [
              _emptyBox(Icons.error_outline, msg, retry: !offline),
              // ERP ADR-0068 D-4: with no server, a shift can still be opened —
              // provisionally, on this device's own till — if it may sell offline.
              if (unreachable) ...[
                const SizedBox(height: 12),
                _offlineShiftCard(app),
              ],
            ],
          );
        }
        final tills = (snap.data ?? []).where((t) => t.isActive).toList();
        if (tills.isEmpty) {
          return _emptyBox(Icons.point_of_sale_outlined,
              context.l10n.shiftNoActiveTills);
        }
        return GridView.builder(
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
            maxCrossAxisExtent: 200,
            mainAxisExtent: 78,
            crossAxisSpacing: 12,
            mainAxisSpacing: 12,
          ),
          itemCount: tills.length,
          itemBuilder: (context, i) {
            final t = tills[i];
            final occupied = t.hasOpenSession;
            final mine = t.isHeldBy(app.cashierId);
            final active = _tillUid == t.uid;
            // An occupied till can't host a second session (backend 409s), but a
            // dead tile is a trap: the commonest cause is the cashier's OWN app
            // being force-closed, and only a counted cash-up ever closes a
            // shift. So it stays tappable and explains itself — resume/cash up
            // if it is theirs, who holds it and what to do if it is not.
            return Opacity(
              opacity: occupied && !mine ? .55 : 1,
              child: InkWell(
                borderRadius: AppRadii.brSm,
                onTap: occupied
                    ? () => _showOccupied(t, mine: mine, app: app)
                    : () => _choose(t),
                child: Container(
                  padding: const EdgeInsets.all(16),
                  decoration: BoxDecoration(
                    color: active ? AppColors.brandSoft : AppColors.panel,
                    borderRadius: AppRadii.brSm,
                    border: Border.all(
                        color: active ? AppColors.brand : AppColors.line2,
                        width: 1.5),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      Row(
                        children: [
                          Expanded(
                            child: Text(t.name,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    fontWeight: FontWeight.w700)),
                          ),
                          Icon(Icons.circle,
                              size: 9,
                              color: !occupied
                                  ? AppColors.ok
                                  : (mine
                                      ? AppColors.warn
                                      : AppColors.danger)),
                        ],
                      ),
                      const SizedBox(height: 3),
                      // A busy tile shows WHO holds it instead of the till code —
                      // the code identifies a till the row above already names,
                      // whereas "In use" left the cashier guessing which
                      // colleague to go and ask.
                      Text(
                          !occupied
                              ? t.code
                              : (mine ? context.l10n.shiftTileYourShift(t.code) : t.occupantHolder),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                              color: AppColors.ink2, fontSize: 12)),
                    ],
                  ),
                ),
              ),
            );
          },
        );
      },
    );
  }

  Widget _emptyBox(IconData icon, String msg, {bool retry = false}) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(vertical: 28, horizontal: 20),
      decoration: BoxDecoration(
        color: AppColors.panel,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: AppColors.line),
      ),
      child: Column(
        children: [
          Icon(icon, size: 34, color: AppColors.ink3),
          const SizedBox(height: 10),
          Text(msg,
              textAlign: TextAlign.center,
              style: const TextStyle(color: AppColors.ink2)),
          if (retry) ...[
            const SizedBox(height: 12),
            OrbixButton(
                label: context.l10n.commonRetry, kind: BtnKind.ghost, onPressed: _reload),
          ],
        ],
      ),
    );
  }

  /// Opening (or resuming) a shift with no server (ERP ADR-0068 D-4), on the till
  /// this device last ran a shift on. The server creates the shift at sync.
  Widget _offlineShiftCard(AppData app) {
    final off = ref.watch(offlineControllerProvider);
    final ctrl = ref.read(offlineControllerProvider.notifier);
    final till = ctrl.currentTill;
    Widget note(String text) => NoticeStrip(text);
    if (till == null) {
      return note(context.l10n.shiftOfflineNoTillYet);
    }
    if (!till.offlineAllowed) {
      return note(context.l10n.shiftOfflineTillNotAllowed(till.name));
    }
    final mine = till.isHeldBy(app.cashierId) && till.openSessionUid != null;
    if (till.hasOpenSession && !mine) {
      return note(context.l10n.shiftOfflineServerShiftOpen(till.name, till.occupantHolder));
    }
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: AppColors.dangerSoft,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: const Color(0xFFFCA5A5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(mine ? context.l10n.shiftResumeOfflineOn(till.name) : context.l10n.shiftSellOfflineOn(till.name),
              style: const TextStyle(fontWeight: FontWeight.w800, color: AppColors.danger)),
          const SizedBox(height: 4),
          Text(
            mine
                ? context.l10n.shiftResumeOfflineBody
                : context.l10n.shiftSellOfflineBody,
            style: const TextStyle(color: AppColors.ink2, fontSize: 12.5),
          ),
          const SizedBox(height: 10),
          OrbixButton(
            label: mine
                ? context.l10n.shiftResumeOffline
                : (off.offline
                    ? context.l10n.shiftOpenOfflineShift
                    : context.l10n.shiftSwitchOfflineAndOpen),
            icon: Icons.cloud_off,
            busy: app.busy,
            onPressed: app.busy ? null : () => _openOffline(till, mine: mine),
          ),
        ],
      ),
    );
  }

  Future<void> _openOffline(PosTill till, {required bool mine}) async {
    final ctrl = ref.read(offlineControllerProvider.notifier);
    if (!ref.read(offlineControllerProvider).offline) {
      if (!await switchToOffline(context, ref)) return;
    }
    if (!mounted) return;
    final app = ref.read(appControllerProvider);
    final notifier = ref.read(appControllerProvider.notifier);
    if (mine) {
      notifier.resumeShiftOffline(till, app.mode);
      await ctrl.attachPeriodToCurrentShift();
      return;
    }
    final float = parseAmount(_float.text) ?? 0;
    await notifier.openOfflineShift(float, app.mode);
    final err = ref.read(appControllerProvider).error;
    if (err != null && mounted) showToast(context, err);
  }

  /// [phone]: the float above a full-width Open session button.
  Widget _floatRow(AppData app, {bool phone = false}) {
    final field = OrbixField(
      label: context.l10n.shiftOpeningFloat(app.currency),
      controller: _float,
      keyboardType: const TextInputType.numberWithOptions(decimal: true),
      inputFormatters: [
        amountInputFormatter
      ],
      big: true,
      prefixIcon: Icons.savings_outlined,
    );
    final open = OrbixButton(
      label: context.l10n.shiftOpenSession,
      icon: Icons.lock_open,
      large: true,
      block: phone,
      busy: app.busy,
      onPressed: app.busy ? null : _open,
    );
    if (phone) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [_lastCountOffer(app), field, const SizedBox(height: 12), open],
      );
    }
    final row = Row(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        Expanded(child: field),
        const SizedBox(width: 16),
        open,
      ],
    );
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [_lastCountOffer(app), row],
    );
  }

  // ------------------------------------------------------------ occupied till

  /// Explains an occupied till instead of dead-ending on it.
  ///
  /// If the shift is the signed-in cashier's own (the usual cause: their app was
  /// force-closed and nothing closes a shift but a counted cash-up) they can
  /// resume it or cash it up right here. Otherwise they learn who holds it and
  /// what has to happen next.
  Future<void> _showOccupied(PosTill t,
      {required bool mine, required AppData app}) async {
    final sessionUid = t.openSessionUid;
    final since = _since(t.openSessionOpenedAt);

    if (sessionUid == null) {
      // Occupied, but the session reference did not come through, so we cannot
      // offer resume or close. When the shift is OURS this must not fall
      // through to the "another cashier holds it" wording — that would name the
      // signed-in cashier and tell them to go and ask themselves.
      if (!mine) {
        await _showHeldByColleague(t, since);
        return;
      }
      await showDialog<void>(
        context: context,
        builder: (_) => AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(context.l10n.shiftYourShift),
          content: Text(
            context.l10n.shiftOwnShiftNotLoaded(t.name, since),
            style: const TextStyle(color: AppColors.ink2),
          ),
          actions: [
            OrbixButton(
                label: context.l10n.shiftGotIt, onPressed: () => Navigator.pop(context)),
          ],
        ),
      );
      return;
    }

    if (!mine) {
      await _showHeldByColleague(t, since);
      return;
    }

    await _showOwnShift(t, sessionUid, since, app);
  }

  /// Someone else holds this till. Names them when the server could resolve the
  /// name, and falls back to neutral wording when it could not.
  Future<void> _showHeldByColleague(PosTill t, String since) async {
    await showDialog<void>(
        context: context,
        builder: (_) => AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(context.l10n.shiftTillInUse),
          content: Text(
            context.l10n.shiftHeldByColleague(t.occupantHolder, t.name, since),
            style: const TextStyle(color: AppColors.ink2),
          ),
          actions: [
            OrbixButton(
                label: context.l10n.shiftGotIt, onPressed: () => Navigator.pop(context)),
          ],
        ),
      );
  }

  /// Our own shift is still open on this till: offer resume, or a real cash-up.
  Future<void> _showOwnShift(
      PosTill t, String sessionUid, String since, AppData app) async {
    final canClose = app.can(Perms.sessionClose);
    final action = await showDialog<String>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.shiftStillOpenTitle),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              context.l10n.shiftStillOpenBody(t.name, since),
              style: const TextStyle(color: AppColors.ink2),
            ),
            if (!canClose) ...[
              const SizedBox(height: 10),
              Text(
                context.l10n.shiftAskSupervisorToClose,
                style: const TextStyle(fontSize: 12, color: AppColors.ink3),
              ),
            ],
          ],
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(context.l10n.commonCancel)),
          if (canClose)
            OrbixButton(
                label: context.l10n.shiftCloseShift,
                kind: BtnKind.ghost,
                onPressed: () => Navigator.pop(context, 'close')),
          OrbixButton(
              label: context.l10n.shiftResumeShift,
              icon: Icons.play_arrow,
              onPressed: () => Navigator.pop(context, 'resume')),
        ],
      ),
    );
    if (!mounted || action == null) return;

    if (action == 'resume') {
      // The till row is handed over as the fallback: the shift is open either
      // way, so a read we are not allowed to make must not cost the cashier
      // their till.
      await ref
          .read(appControllerProvider.notifier)
          .resumeShift(sessionUid, app.mode, fallbackTill: t);
      if (!mounted) return;
      if (ref.read(appControllerProvider).error != null) {
        await _showResumeFailed(t, sessionUid, app);
      }
      return;
    }

    await _cashUp(t, sessionUid, app);
  }

  /// Resume did not go through even with the fallback. A toast that fades and
  /// leaves the cashier on the picker is the dead end the client reported, so
  /// this says what to DO instead. Why it failed — a permission, a dead line —
  /// is in the log; a shop screen gets the next step, not the diagnosis.
  Future<void> _showResumeFailed(
      PosTill t, String sessionUid, AppData app) async {
    final cashUp = await showDialog<bool>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.shiftResumeFailedTitle),
        content: Text(
          context.l10n.shiftResumeFailedBody(t.name),
          style: const TextStyle(color: AppColors.ink2),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(context.l10n.shiftNotNow)),
          if (app.can(Perms.sessionClose))
            OrbixButton(
                label: context.l10n.shiftCloseShift,
                onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    if (cashUp == true && mounted) await _cashUp(t, sessionUid, app);
  }

  /// The real cash-up on an orphaned shift, reached from the shift dialog and
  /// from a failed resume — one path so both count the drawer the same way.
  Future<void> _cashUp(PosTill t, String sessionUid, AppData app) async {
    // ERP ADR-0068 D-4: not while this device holds offline sales of the shift.
    if (!await checkShiftSynced(
        context, ref, PosSession.fromOpenTill(t, sessionUid: sessionUid))) {
      return;
    }
    if (!mounted) return;
    final closed = await showDialog<bool>(
      context: context,
      builder: (_) => CashUpDialog(
          sessionUid: sessionUid, tillName: t.name, currency: app.currency),
    );
    if (closed == true && mounted) {
      showToast(context, context.l10n.shiftClosedTillFree, ok: true);
      await _reload();
    }
  }

  /// " since 09:14" / " since Aug 1, 09:14" for a shift opened on an earlier day.
  String _since(DateTime? openedAt) {
    if (openedAt == null) return '';
    final local = openedAt.toLocal();
    final now = DateTime.now();
    final sameDay = local.year == now.year &&
        local.month == now.month &&
        local.day == now.day;
    final fmt = DateFormat(sameDay ? 'HH:mm' : 'MMM d, HH:mm');
    return context.l10n.shiftSince(fmt.format(local));
  }

  Future<void> _createTill() async {
    final nameCtrl = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.shiftNewTill),
        content: OrbixField(
            label: context.l10n.shiftTillName, controller: nameCtrl, autofocus: true),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(context.l10n.commonCancel)),
          OrbixButton(
              label: context.l10n.shiftCreate,
              onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    if (ok != true || nameCtrl.text.trim().isEmpty) return;
    final ctx = ref.read(appControllerProvider).context!;
    try {
      await ref.read(tillServiceProvider).create(
          ctx.companyUid, ctx.branchId, nameCtrl.text.trim());
      if (mounted) showToast(context, context.l10n.shiftTillCreated, ok: true);
      await _reload();
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    }
  }
}

// ============================================================ orphan cash-up

/// Closes an orphaned shift from the till picker. This is a real cash-up, not a
/// tidy-up: the counted amount is what the cashier physically counts in the
/// drawer, so the field starts EMPTY and is never pre-filled with the expected
/// figure — a defaulted count would post a fake zero variance and hide a
/// genuine shortage. Requires `POS.SESSION.CLOSE`, which the cashier role holds.
class CashUpDialog extends ConsumerStatefulWidget {
  const CashUpDialog({
    super.key,
    required this.sessionUid,
    required this.tillName,
    required this.currency,
  });

  final String sessionUid;
  final String tillName;
  final String currency;

  @override
  ConsumerState<CashUpDialog> createState() => _CashUpDialogState();
}

class _CashUpDialogState extends ConsumerState<CashUpDialog> {
  final _counted = TextEditingController();
  bool _busy = false;
  PosSession? _closed;

  @override
  void dispose() {
    _counted.dispose();
    super.dispose();
  }

  Future<void> _close() async {
    final counted = parseAmount(_counted.text);
    if (counted == null) {
      showToast(context, context.l10n.shiftCountDrawerFirst);
      return;
    }
    setState(() => _busy = true);
    final sessions = ref.read(sessionServiceProvider);
    final warnings = await sessions.checkCount(widget.sessionUid, counted);
    if (!mounted) return;
    if (warnings.isNotEmpty) {
      setState(() => _busy = false);
      if (!await confirmCount(context, warnings, widget.currency) ||
          !mounted) {
        return;
      }
      setState(() => _busy = true);
    }
    try {
      final session = await sessions.close(widget.sessionUid, counted);
      setState(() {
        _busy = false;
        _closed = session;
      });
    } on ApiException catch (e) {
      setState(() => _busy = false);
      if (mounted) showToast(context, e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final session = _closed;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(session == null ? context.l10n.shiftCloseYourShift : context.l10n.shiftClosed),
      content: session == null
          ? Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(
                  context.l10n.shiftCountCashIn(widget.tillName),
                  style: const TextStyle(color: AppColors.ink2),
                ),
                const SizedBox(height: 14),
                OrbixField(
                    label: context.l10n.shiftCountedCash(widget.currency),
                    controller: _counted,
                    autofocus: true,
                    big: true,
                    keyboardType:
                        const TextInputType.numberWithOptions(decimal: true),
                    inputFormatters: [
                      amountInputFormatter
                    ]),
              ],
            )
          : _variance(session),
      actions: session == null
          ? [
              TextButton(
                  onPressed: () => Navigator.pop(context, false),
                  child: Text(context.l10n.commonCancel)),
              OrbixButton(
                  label: context.l10n.shiftCloseShift, busy: _busy, onPressed: _close),
            ]
          : [
              OrbixButton(
                  label: context.l10n.commonDone, onPressed: () => Navigator.pop(context, true)),
            ],
    );
  }

  Widget _variance(PosSession session) {
    final expected = session.expectedCashAmount;
    final variance = session.varianceAmount;
    // POS-04 blind cash-up: the server withholds both from a cashier who may not
    // settle the till. Hidden is not zero, so never print a drawer that agrees.
    if (expected == null || variance == null) {
      return Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (session.countedCashAmount case final counted?)
            _row(context.l10n.shiftCounted, counted),
          const SizedBox(height: 8),
          Text(context.l10n.sessionBlindClosedNote,
              style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
        ],
      );
    }
    final short = variance < 0;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _row(context.l10n.shiftExpected, expected),
        if (session.countedCashAmount case final counted?)
            _row(context.l10n.shiftCounted, counted),
        _row(context.l10n.shiftVariance, variance, danger: short),
        const SizedBox(height: 8),
        Text(context.l10n.shiftSupervisorReconciles,
            style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
      ],
    );
  }

  Widget _row(String label, double value, {bool danger = false}) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(label, style: const TextStyle(color: AppColors.ink2)),
            Text(formatMoneyParts(value, widget.currency),
                style: numStyle(
                    weight: FontWeight.w700,
                    color: danger ? AppColors.danger : AppColors.ink)),
          ],
        ),
      );
}
