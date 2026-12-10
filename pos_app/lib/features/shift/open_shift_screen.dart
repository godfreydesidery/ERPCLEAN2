import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/money.dart';
import '../../models/auth.dart';
import '../../models/pos.dart';
import '../../offline/offline_controller.dart';
import '../../state/app_controller.dart';
import '../../state/providers.dart';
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
      _tills = tills;
    });
    try {
      await tills;
    } catch (_) {/* the grid renders the failure itself */}
  }

  Future<void> _open() async {
    final app = ref.read(appControllerProvider);
    if (_tillUid == null) {
      showToast(context, 'Pick a till first.');
      return;
    }
    final float = double.tryParse(_float.text.trim()) ?? 0;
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
    final phone = MediaQuery.sizeOf(context).width < 600;
    return Scaffold(
      body: SafeArea(
        child: RefreshIndicator(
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
                    const SectionLabel('Business mode'),
                    _modeCards(app, phone: phone),
                    const SizedBox(height: 12),
                    Row(
                      children: [
                        const Expanded(child: SectionLabel('Choose a till')),
                        TextButton.icon(
                          onPressed: _reload,
                          icon: const Icon(Icons.refresh, size: 16),
                          label: const Text('Refresh'),
                        ),
                        if (app.can('POS.TILL.MANAGE'))
                          TextButton.icon(
                            onPressed: _createTill,
                            icon: const Icon(Icons.add, size: 16),
                            label: const Text('New till'),
                          ),
                      ],
                    ),
                    _tillGrid(app),
                    const SizedBox(height: 24),
                    _floatRow(app, phone: phone),
                  ],
                ),
              ),
            ),
          ),
        ),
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
              const Text('Open shift',
                  style: TextStyle(fontSize: 24, fontWeight: FontWeight.w700)),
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
                      label: const Text('Sales dashboard'),
                    ),
                    OutlinedButton.icon(
                      onPressed: () => showTodaysSales(context, ref),
                      icon: const Icon(Icons.receipt_long_outlined, size: 18),
                      label: const Text("Today's sales"),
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
              tooltip: 'Sign out',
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
                            Text(m.label,
                                style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                            Text(m.blurb,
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
                    Text(m.label,
                        style: const TextStyle(
                            fontSize: 15, fontWeight: FontWeight.w700)),
                    const SizedBox(height: 2),
                    Text(m.blurb,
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
              ? 'The till is offline, so the till list cannot be read.'
              : e is ApiException
                  ? e.message
                  : 'Could not load tills.';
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
              'No active tills on this branch yet.');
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
                    : () => setState(() => _tillUid = t.uid),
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
                              : (mine ? '${t.code} · Your shift' : t.occupantHolder),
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
                label: 'Retry', kind: BtnKind.ghost, onPressed: _reload),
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
      return note('No till has been used on this device yet, so an offline shift cannot be '
          'opened. Wait for the connection.');
    }
    if (!till.offlineAllowed) {
      return note('${till.name} is not allowed to sell offline. Wait for the connection.');
    }
    final mine = till.isHeldBy(app.cashierId) && till.openSessionUid != null;
    if (till.hasOpenSession && !mine) {
      return note('${till.name} has a shift open on the server (${till.occupantHolder}), so '
          'an offline shift cannot be opened on it.');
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
          Text(mine ? 'Resume your shift on ${till.name} offline' : 'Sell offline on ${till.name}',
              style: const TextStyle(fontWeight: FontWeight.w800, color: AppColors.danger)),
          const SizedBox(height: 4),
          Text(
            mine
                ? 'Your shift is still open on the server. Sales are kept on this till and '
                    'added to that shift when the connection is back.'
                : 'Opens a provisional shift with the float below. Sales are kept on this '
                    'till; the server creates the shift and posts them when the connection '
                    'is back.',
            style: const TextStyle(color: AppColors.ink2, fontSize: 12.5),
          ),
          const SizedBox(height: 10),
          OrbixButton(
            label: mine
                ? 'Resume offline'
                : (off.offline ? 'Open offline shift' : 'Switch to offline and open shift'),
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
    final float = double.tryParse(_float.text.trim()) ?? 0;
    await notifier.openOfflineShift(float, app.mode);
    final err = ref.read(appControllerProvider).error;
    if (err != null && mounted) showToast(context, err);
  }

  /// [phone]: the float above a full-width Open session button.
  Widget _floatRow(AppData app, {bool phone = false}) {
    final field = OrbixField(
      label: 'Opening float (${app.currency})',
      controller: _float,
      keyboardType: const TextInputType.numberWithOptions(decimal: true),
      inputFormatters: [
        FilteringTextInputFormatter.allow(RegExp(r'[0-9.]'))
      ],
      big: true,
      prefixIcon: Icons.savings_outlined,
    );
    final open = OrbixButton(
      label: 'Open session',
      icon: Icons.lock_open,
      large: true,
      block: phone,
      busy: app.busy,
      onPressed: app.busy ? null : _open,
    );
    if (phone) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [field, const SizedBox(height: 12), open],
      );
    }
    return Row(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        Expanded(child: field),
        const SizedBox(width: 16),
        open,
      ],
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
          title: const Text('Your shift'),
          content: Text(
            'You have a shift open on ${t.name}$since, but we could not load it '
            'just now. Refresh and try again.',
            style: const TextStyle(color: AppColors.ink2),
          ),
          actions: [
            OrbixButton(
                label: 'Got it', onPressed: () => Navigator.pop(context)),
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
          title: const Text('Till in use'),
          content: Text(
            '${t.occupantHolder} has a shift open on ${t.name}$since. A shift '
            'only ends once the drawer is counted — that cashier can close it '
            'from their own sign-in, or an administrator can close it in the ERP.',
            style: const TextStyle(color: AppColors.ink2),
          ),
          actions: [
            OrbixButton(
                label: 'Got it', onPressed: () => Navigator.pop(context)),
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
        title: const Text('Your shift is still open'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'You already have a shift open on ${t.name}$since. Carry on where '
              'you left off, or count the drawer and close it.',
              style: const TextStyle(color: AppColors.ink2),
            ),
            if (!canClose) ...[
              const SizedBox(height: 10),
              const Text(
                "If you're not carrying on, ask a supervisor to close it for you.",
                style: TextStyle(fontSize: 12, color: AppColors.ink3),
              ),
            ],
          ],
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('Cancel')),
          if (canClose)
            OrbixButton(
                label: 'Close shift',
                kind: BtnKind.ghost,
                onPressed: () => Navigator.pop(context, 'close')),
          OrbixButton(
              label: 'Resume shift',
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
        title: const Text("Couldn't reopen your shift"),
        content: Text(
          'Your shift on ${t.name} is still open, so nothing has been lost. '
          'Ask a supervisor for POS session access, or count the drawer and '
          'close the shift.',
          style: const TextStyle(color: AppColors.ink2),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('Not now')),
          if (app.can(Perms.sessionClose))
            OrbixButton(
                label: 'Close shift',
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
      builder: (_) => _CashUpDialog(
          sessionUid: sessionUid, tillName: t.name, currency: app.currency),
    );
    if (closed == true && mounted) {
      showToast(context, 'Shift closed. The till is free again.', ok: true);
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
    return ' since ${fmt.format(local)}';
  }

  Future<void> _createTill() async {
    final nameCtrl = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: const Text('New till'),
        content: OrbixField(
            label: 'Till name', controller: nameCtrl, autofocus: true),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('Cancel')),
          OrbixButton(
              label: 'Create',
              onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    if (ok != true || nameCtrl.text.trim().isEmpty) return;
    final ctx = ref.read(appControllerProvider).context!;
    try {
      await ref.read(tillServiceProvider).create(
          ctx.companyUid, ctx.branchId, nameCtrl.text.trim());
      if (mounted) showToast(context, 'Till created.', ok: true);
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
class _CashUpDialog extends ConsumerStatefulWidget {
  const _CashUpDialog({
    required this.sessionUid,
    required this.tillName,
    required this.currency,
  });

  final String sessionUid;
  final String tillName;
  final String currency;

  @override
  ConsumerState<_CashUpDialog> createState() => _CashUpDialogState();
}

class _CashUpDialogState extends ConsumerState<_CashUpDialog> {
  final _counted = TextEditingController();
  bool _busy = false;
  PosSession? _closed;

  @override
  void dispose() {
    _counted.dispose();
    super.dispose();
  }

  Future<void> _close() async {
    final counted = double.tryParse(_counted.text.trim());
    if (counted == null) {
      showToast(context, 'Count the drawer and enter the cash total.');
      return;
    }
    setState(() => _busy = true);
    try {
      final session = await ref
          .read(sessionServiceProvider)
          .close(widget.sessionUid, counted);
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
      title: Text(session == null ? 'Close your shift' : 'Shift closed'),
      content: session == null
          ? Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(
                  'Count the cash in the ${widget.tillName} drawer and enter the '
                  'total. This is what the shift is settled against.',
                  style: const TextStyle(color: AppColors.ink2),
                ),
                const SizedBox(height: 14),
                OrbixField(
                    label: 'Counted cash (${widget.currency})',
                    controller: _counted,
                    autofocus: true,
                    big: true,
                    keyboardType:
                        const TextInputType.numberWithOptions(decimal: true),
                    inputFormatters: [
                      FilteringTextInputFormatter.allow(RegExp(r'[0-9.]'))
                    ]),
              ],
            )
          : _variance(session),
      actions: session == null
          ? [
              TextButton(
                  onPressed: () => Navigator.pop(context, false),
                  child: const Text('Cancel')),
              OrbixButton(
                  label: 'Close shift', busy: _busy, onPressed: _close),
            ]
          : [
              OrbixButton(
                  label: 'Done', onPressed: () => Navigator.pop(context, true)),
            ],
    );
  }

  Widget _variance(PosSession session) {
    final variance = session.varianceAmount ?? 0;
    final short = variance < 0;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _row('Expected', session.expectedCashAmount ?? 0),
        _row('Counted', session.countedCashAmount ?? 0),
        _row('Variance', variance, danger: short),
        const SizedBox(height: 8),
        const Text(
            'A supervisor reconciles the shift to post the variance. The till is '
            'free to use now.',
            style: TextStyle(fontSize: 12, color: AppColors.ink3)),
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
