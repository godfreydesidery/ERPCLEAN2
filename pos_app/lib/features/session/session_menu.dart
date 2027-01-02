import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../core/version.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/context.dart';
import '../../models/customer_account.dart';
import '../../models/enums.dart';
import '../../models/pos.dart';
import '../../models/restaurant.dart';
import '../../models/sale.dart';
import '../../offline/offline_controller.dart';
import '../../services/receipt_printer.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/parked_sale_store.dart';
import '../../state/providers.dart';
import '../../state/receipt_journal.dart';
import '../../state/sold_out_store.dart';
import '../../widgets/count_warnings.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import '../offline/sync_sheet.dart';
import '../catalog/add_product_dialog.dart';
import '../rewards/rewards.dart';
import '../restaurant/money_entry.dart';
import '../restaurant/sold_out.dart';
import '../restaurant/tips.dart';
import '../customer_account/customer_account.dart';
import '../dashboard/dashboard_screen.dart';
import 'earlier_sales_dialog.dart';
import '../receipt/receipt_view.dart';
import '../receipt/report_text.dart';
import '../settings/language_dialog.dart';
import '../../models/session_report.dart';

part 'session_reports.dart';
part 'till_cash.dart';

/// The session menu drawer (prototype ☰): X-read, payout, today's sales, close,
/// reconcile, Z-read.
///
/// ## Permission-denied actions are HIDDEN, not dimmed
///
/// They used to render at 40% opacity — dimmed but perfectly legible and
/// clickable-looking. The client's objection is exactly right: a greyed row is
/// an advertisement for something the operator cannot have, it invites the tap
/// that produces a 403, and on a till it reads as a fault rather than a policy.
/// A capability the operator does not hold is simply not part of their menu.
///
/// Actions that are permitted but temporarily unavailable (close a session that
/// is not open) DO stay visible and disabled, with the reason in the subtitle —
/// those are workflow states, and hiding them would make the menu jump around
/// as the shift progresses.
Future<void> openSessionMenu(BuildContext context, WidgetRef ref) {
  // The shift may have been closed from the office: show how it stands now.
  if (!ref.read(offlineControllerProvider).offline) {
    unawaited(ref.read(appControllerProvider.notifier).refreshShift());
  }
  return showGeneralDialog(
    context: context,
    barrierDismissible: true,
    barrierLabel: context.l10n.sessionTitle,
    barrierColor: Colors.black54,
    transitionDuration: const Duration(milliseconds: 160),
    pageBuilder: (_, _, _) => const SizedBox.shrink(),
    transitionBuilder: (context, anim, _, _) {
      return Align(
        alignment: Alignment.centerRight,
        child: FractionalTranslation(
          translation: Offset(1 - anim.value, 0),
          child: const _SessionDrawer(),
        ),
      );
    },
  );
}

class _SessionDrawer extends ConsumerWidget {
  const _SessionDrawer();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final app = ref.watch(appControllerProvider);
    final s = app.shift;
    final df = DateFormat('HH:mm');
    return Material(
      child: Container(
        width: 380,
        height: double.infinity,
        color: AppColors.panel,
        child: SafeArea(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(18, 14, 8, 6),
                child: Row(
                  children: [
                    Text(context.l10n.sessionTitle,
                        style: const TextStyle(
                            fontSize: 18, fontWeight: FontWeight.w700)),
                    const Spacer(),
                    IconButton(
                        tooltip: context.l10n.sessionCloseMenuTooltip,
                        onPressed: () => Navigator.pop(context),
                        icon: const Icon(Icons.close)),
                  ],
                ),
              ),
              if (s != null)
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 12),
                  child: GridView.count(
                    crossAxisCount: 2,
                    shrinkWrap: true,
                    physics: const NeverScrollableScrollPhysics(),
                    childAspectRatio: 3.4,
                    children: [
                      // A shift resumed without reading the session knows its
                      // uid and nothing else. Hide-not-dim applies to figures
                      // we cannot vouch for exactly as it does to actions the
                      // operator cannot have: a zero float printed here is a
                      // drawer figure, and it would be read as one.
                      if (s.figuresKnown)
                        _info(context.l10n.sessionTitle, s.sessionNumber),
                      _info(context.l10n.sessionInfoStatus,
                          s.status.labelIn(context.l10n)),
                      _info(
                          context.l10n.sessionInfoOpened,
                          s.openedAt == null
                              ? '—'
                              : df.format(s.openedAt!.toLocal())),
                      if (s.figuresKnown)
                        _info(
                            context.l10n.sessionInfoFloat,
                            formatMoneyParts(
                                s.openingFloatAmount, app.currency)),
                    ],
                  ),
                ),
              if (s != null && !s.figuresKnown)
                Padding(
                  padding: const EdgeInsets.fromLTRB(18, 2, 18, 4),
                  child: Text(
                      context.l10n.sessionFiguresUnavailable,
                      style: const TextStyle(fontSize: 12, color: AppColors.warn)),
                ),
              const Divider(),
              Expanded(child: _MenuList(_actions(context, ref, app, s))),
              const Divider(height: 1),
              _footer(context, ref, app, s),
              const Padding(
                padding: EdgeInsets.only(bottom: 10),
                child: Text('OrbixPOS $kAppVersion',
                    textAlign: TextAlign.center,
                    style: TextStyle(fontSize: 11.5, color: AppColors.ink3)),
              ),
            ],
          ),
        ),
      ),
    );
  }

  /// Ending the shift stays in sight whatever the list above scrolls to: Close
  /// session while it is open, then Reconcile, with Sign out beside them.
  Widget _footer(BuildContext context, WidgetRef ref, AppData app, PosSession? s) {
    final t = context.l10n;
    final offline = ref.watch(offlineControllerProvider.select((o) => o.offline));
    final closed = s != null && s.status.isClosed;
    final reconcile = closed && app.can(Perms.sessionReconcile);
    final close = !reconcile && app.can(Perms.sessionClose);
    final canClose = s != null && s.status.isOpen && !offline;
    return Padding(
      padding: const EdgeInsets.all(12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (reconcile ? offline : close && !canClose)
            Padding(
              padding: const EdgeInsets.only(bottom: 6),
              child: Text(offline ? t.sessionNeedsServer : t.sessionAlreadyClosed,
                  style: const TextStyle(fontSize: 12, color: AppColors.warn)),
            ),
          Row(
            children: [
              if (reconcile || close) ...[
                Expanded(
                  flex: 3,
                  child: _WaitButton(
                    label: reconcile ? t.sessionReconcileTitle : t.sessionCloseTitle,
                    icon: reconcile ? Icons.fact_check_outlined : Icons.lock_outline,
                    onPressed: reconcile
                        ? (offline ? null : () => _reconcile(context, ref))
                        : (canClose ? () => _close(context, ref) : null),
                  ),
                ),
                const SizedBox(width: 8),
              ],
              Expanded(
                flex: 2,
                child: OrbixButton(
                    label: t.sessionSignOut,
                    icon: Icons.logout,
                    kind: BtnKind.ghost,
                    block: true,
                    onPressed: () async {
                      if (!await confirmSignOutWhileOffline(context, ref)) return;
                      if (!context.mounted) return;
                      Navigator.pop(context);
                      ref.read(appControllerProvider.notifier).logout();
                    }),
              ),
            ],
          ),
        ],
      ),
    );
  }

  /// Builds the visible action list. A row only exists when the operator holds
  /// the permission behind it — except the two drawer reports, see below.
  List<Widget> _actions(
      BuildContext context, WidgetRef ref, AppData app, PosSession? s) {
    final cash = <Widget>[], sales = <Widget>[], reports = <Widget>[], till = <Widget>[];

    // OWNER-APPROVED EXCEPTION to the hide-not-dim rule documented at the top of
    // this file. The X-read and Z-read rows stay VISIBLE to whoever is working
    // this till even without POS.SESSION.VIEW.
    //
    // Withdrawing that permission from the cashier role is exactly how a shop
    // owner says "a drawer report takes a supervisor" — and the rows then
    // vanished, which reads as the till losing the feature rather than as the
    // policy they just set. So the row stays and a manager approves it at the
    // terminal, for that one view (see [_approverUid]). This is not a bypass:
    // the server re-verifies the approver on every single request.
    final reportsVisible = _mayAskForAReport(app);

    // ERP ADR-0068: while the till is offline, everything that needs the server
    // stays in the menu (a workflow state, not a permission) but is disabled.
    final off = ref.watch(offlineControllerProvider);
    final offline = off.offline;
    final t = context.l10n;
    final needsServer = t.sessionNeedsServer;
    if (!app.isWaiter &&
        (off.tillAllowed || off.offline || off.waiting > 0 || off.held.isNotEmpty ||
            off.ordersWaiting > 0 || off.refusedOrders.isNotEmpty || off.orderNotes.isNotEmpty ||
            !off.queueReadable)) {
      till.add(_action(
          off.offline ? Icons.cloud_off : Icons.cloud_upload_outlined,
          t.sessionOfflineSalesTitle,
          off.offline
              ? t.sessionOfflineWaiting(off.waiting)
              : off.waiting > 0
                  ? t.sessionWaitingToSync(off.waiting)
                  : off.ordersWaiting > 0
                      ? t.restOffOrdersWaiting(off.ordersWaiting)
                      : t.sessionOfflineSalesSubtitle,
          enabled: true, onTap: () {
        Navigator.pop(context);
        showOfflineSyncSheet(context);
      }));
    }

    // A waiter sets or changes their own 4-digit sign-in PIN (V111).
    if (app.isWaiter) {
      till.add(_action(Icons.pin_outlined, t.sessionChangePinTitle,
          t.sessionChangePinSubtitle,
          enabled: !offline,
          disabledNote: needsServer,
          onTap: () => _changeMyPin(context, ref)));
    }

    if (reportsVisible) {
      reports.add(_action(Icons.summarize_outlined, 'X-read',
          t.sessionXReadSubtitle,
          enabled: s != null && !offline,
          disabledNote: offline ? needsServer : null,
          onTap: () => _xRead(context, ref)));
    }
    if (app.can(Perms.sessionOpen)) {
      cash.add(_action(Icons.payments_outlined, t.sessionPayoutTitle,
          t.sessionPayoutSubtitle,
          enabled: s != null && s.status.isOpen && !offline,
          disabledNote: offline ? needsServer : t.sessionOnlyWhileOpen,
          onTap: () => _payout(context, ref)));
    }
    // ADR-0084: only a till with a safe (and a server that knows safes) offers
    // these two.
    if (s != null && s.hasSafe && app.can(Perms.sessionOpen)) {
      final safe = s.safeAccountName!.trim();
      cash.add(_action(Icons.savings_outlined, t.sessionSafeDropTitle,
          t.sessionSafeDropSubtitle(safe),
          enabled: s.status.isOpen && !offline,
          disabledNote: offline ? needsServer : t.sessionOnlyWhileOpen,
          onTap: () => _safeMove(context, ref, _SafeMove.drop)));
      cash.add(_action(Icons.add_card_outlined, t.sessionTopUpTitle,
          t.sessionTopUpSubtitle(safe),
          enabled: s.status.isOpen && !offline,
          disabledNote: offline ? needsServer : t.sessionOnlyWhileOpen,
          onTap: () => _safeMove(context, ref, _SafeMove.topUp)));
    }
    if (app.can(Perms.expenseRecord)) {
      cash.add(_action(Icons.receipt_outlined, t.sessionExpenseTitle,
          t.sessionExpenseSubtitle,
          enabled: s != null && s.status.isOpen && !offline,
          disabledNote: offline ? needsServer : t.sessionOnlyWhileOpen,
          onTap: () => _expense(context, ref)));
    }
    // ERP ADR-0085 A-5: only a restaurant till whose server knows tips.
    if (s != null &&
        app.can(Perms.sessionOpen) &&
        app.modes.contains(BusinessMode.restaurant) &&
        !offline &&
        (ref.watch(tipsOfferedProvider(s.uid)).value ?? false)) {
      cash.add(_action(Icons.volunteer_activism_outlined, t.tipPayTitle, t.tipPaySubtitle,
          enabled: s.status.isOpen,
          disabledNote: t.sessionOnlyWhileOpen,
          onTap: () async {
        await payWaiterTips(context, ref, s.uid);
        ref.read(appControllerProvider.notifier).refreshShift();
      }));
    }
    if (canMarkSoldOut(app) && ref.watch(soldOutProvider.select((x) => x.supported))) {
      sales.add(_action(Icons.block, t.soldOutTitle, t.soldOutMenuSubtitle,
          enabled: !offline,
          disabledNote: needsServer,
          onTap: () => showSoldOutList(context, ref)));
    }
    // ERP ADR-0086: only where the company sells vouchers.
    if (s != null &&
        app.can(Perms.voucherSell) &&
        !offline &&
        (ref.watch(rewardsProvider('')).value?.vouchersEnabled ?? false)) {
      sales.add(_action(Icons.card_giftcard, t.vchSellTitle, t.vchSellSubtitle,
          enabled: s.status.isOpen,
          disabledNote: t.sessionOnlyWhileOpen,
          onTap: () => sellVoucher(context, ref)));
    }
    // G-44: a named customer's balance, and taking a payment against what they
    // owe. Needs the server: credit and debt payments are never taken offline.
    if (!app.isWaiter && (app.can(Perms.arView) || app.can(Perms.arReceiptRecord))) {
      sales.add(_action(Icons.account_balance_wallet_outlined, t.sessionCustomerAccountTitle,
          t.sessionCustomerAccountSubtitle,
          enabled: !offline,
          disabledNote: creditNeedsOnlineMessage,
          onTap: () {
        Navigator.pop(context);
        openCustomerAccount(context, ref);
      }));
    }
    if (app.can(Perms.salesInvoiceView)) {
      sales.add(_action(Icons.receipt_long_outlined, t.sessionTodaysSalesTitle,
          t.sessionTodaysSalesSubtitle,
          enabled: !offline,
          disabledNote: needsServer,
          onTap: () => _todaysSales(context, ref)));
      reports.add(_action(Icons.insights_outlined, t.sessionDashboardTitle,
          t.sessionDashboardSubtitle,
          enabled: !offline,
          disabledNote: needsServer,
          onTap: () => showDashboard(context)));
    }
    if (app.can(Perms.productManage)) {
      sales.add(_action(Icons.add_box_outlined, t.sessionAddProductTitle,
          t.sessionAddProductSubtitle,
          enabled: !offline,
          disabledNote: needsServer,
          onTap: () => _addProduct(context)));
    }
    sales.add(_action(Icons.history, t.sessionRecentReceiptsTitle,
        t.sessionRecentReceiptsSubtitle,
        enabled: true, onTap: () => _recent(context, ref)));
    // G-64: this till's screen and receipt language. A local setting, so it is
    // there for everyone and works offline.
    till.add(_action(Icons.translate, t.languageSectionTitle,
        t.sessionLanguageSubtitle,
        enabled: true, onTap: () => showLanguageDialog(context)));

    // Once the shift is closed this is the button at the bottom (see [_footer]).
    if (app.can(Perms.sessionReconcile) && !(s?.status.isClosed ?? false)) {
      cash.add(_action(Icons.fact_check_outlined, t.sessionReconcileTitle,
          t.sessionReconcileSubtitle,
          enabled: false,
          disabledNote: offline ? needsServer : t.sessionCloseFirst,
          onTap: () {}));
    }
    // Reprinting the Z-read is a READ (P3 made it repeatable), so a holder of
    // POS.SESSION.VIEW reads it on their own rights — a cashier may hold that
    // without POS.SESSION.RECONCILE. Everyone else reaches the same report
    // through a manager's approval (same exception as the X-read above). The
    // manager step-up on the PRINT itself is separate and unchanged: it is what
    // keeps the closing statement a supervised document.
    if (reportsVisible) {
      reports.add(_action(Icons.print_outlined, t.sessionZReadReprintTitle,
          t.sessionZReadReprintSubtitle,
          enabled: s != null && s.status.isReconciled && !offline,
          disabledNote: offline ? needsServer : t.sessionAvailableOnceReconciled,
          onTap: () => _zReadReprint(context, ref)));
    }
    // Session reports (2026-12-02): past shifts at this till (or the branch) -
    // the full report, a Z-read copy marked REPRINT, and the items sold as their
    // own print. A read on POS.SESSION.VIEW, the endpoints' own gate.
    if (app.can(Perms.sessionView)) {
      reports.add(_action(Icons.history_edu_outlined, t.sessionReportsTitle,
          t.sessionReportsSubtitle,
          enabled: !offline,
          disabledNote: needsServer,
          onTap: () => showSessionReports(context)));
    }
    return [
      for (final (name, rows) in [
        (t.sessionGroupCash, cash),
        (t.sessionGroupSales, sales),
        (t.sessionGroupReports, reports),
        (t.sessionGroupTill, till),
      ])
        if (rows.isNotEmpty) ...[
          Padding(
            padding: const EdgeInsets.fromLTRB(14, 10, 14, 2),
            child: Text(name,
                style: const TextStyle(
                    fontSize: 12, fontWeight: FontWeight.w700, color: AppColors.brandD)),
          ),
          ...rows,
        ],
    ];
  }

  /// **Mirror of the endpoints' own gate** — `POS.SESSION.VIEW` (read it
  /// yourself) OR `POS.SALE.CREATE` (work this till, and ask a manager). Keep
  /// the two identical: a row shown on a code the server does not accept sends
  /// the cashier to fetch a manager, who types a correct password, and the
  /// report is refused anyway — which reads at the till as a broken password
  /// rather than as a policy.
  ///
  /// It is not a security check and is not trying to be one: it decides whether
  /// a row is worth showing, and the server decides everything else.
  bool _mayAskForAReport(AppData app) =>
      app.can(Perms.sessionView) || app.can(Perms.saleCreate);

  Widget _info(String label, String value) => Padding(
        padding: const EdgeInsets.all(6),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text(label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 11, color: AppColors.ink3)),
            Text(value,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style:
                    const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
          ],
        ),
      );

  /// One menu row. [enabled] false means "not right now" (a workflow state) —
  /// never "not allowed", which is handled by not building the row at all.
  Future<void> _changeMyPin(BuildContext context, WidgetRef ref) async {
    final current = TextEditingController();
    final pin = TextEditingController();
    final again = TextEditingController();
    String? error;
    var busy = false;
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => StatefulBuilder(
        builder: (dialogContext, setState) {
          Future<void> save() async {
            if (pin.text != again.text) {
              setState(() => error = context.l10n.sessionPinMismatch);
              return;
            }
            setState(() {
              busy = true;
              error = null;
            });
            try {
              await ref.read(authServiceProvider).changeMyPin(current.text, pin.text);
              if (dialogContext.mounted) Navigator.pop(dialogContext);
              if (context.mounted) showToast(context, context.l10n.sessionPinSet, ok: true);
            } on ApiException catch (e) {
              setState(() {
                busy = false;
                error = e.message;
              });
            }
          }

          final digits = [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(4)];
          return AlertDialog(
            shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
            title: Text(dialogContext.l10n.sessionChangePinTitle),
            content: SizedBox(
              width: 340,
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  OrbixField(
                      label: dialogContext.l10n.sessionPinCurrent, controller: current, obscure: true),
                  const SizedBox(height: 12),
                  OrbixField(
                      label: dialogContext.l10n.sessionPinNew,
                      controller: pin,
                      obscure: true,
                      keyboardType: TextInputType.number,
                      inputFormatters: digits),
                  const SizedBox(height: 12),
                  OrbixField(
                      label: dialogContext.l10n.sessionPinAgain,
                      controller: again,
                      obscure: true,
                      keyboardType: TextInputType.number,
                      inputFormatters: digits),
                  if (error != null) ...[
                    const SizedBox(height: 10),
                    Text(error!, style: const TextStyle(color: AppColors.danger, fontSize: 12.5)),
                  ],
                ],
              ),
            ),
            actions: [
              TextButton(
                  onPressed: busy ? null : () => Navigator.pop(dialogContext),
                  child: Text(dialogContext.l10n.commonCancel)),
              OrbixButton(
                  label: dialogContext.l10n.sessionSavePin,
                  busy: busy,
                  onPressed: busy ? null : save),
            ],
          );
        },
      ),
    );
  }

  Widget _action(IconData icon, String title, String subtitle,
      {required bool enabled,
      String? disabledNote,
      required VoidCallback onTap}) {
    final note = enabled ? subtitle : (disabledNote ?? subtitle);
    return Semantics(
      button: true,
      enabled: enabled,
      label: '$title. $note',
      child: Opacity(
        opacity: enabled ? 1 : .5,
        child: InkWell(
          borderRadius: AppRadii.brSm,
          onTap: enabled ? onTap : null,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 9),
            child: Row(
              children: [
                Icon(icon, size: 20, color: AppColors.ink2),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(title,
                          style: const TextStyle(fontWeight: FontWeight.w600)),
                      Text(note,
                          style: TextStyle(
                              fontSize: 12,
                              color:
                                  enabled ? AppColors.ink3 : AppColors.warn)),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  // ---------------------------------------------------------------- actions

  /// Obtains a manager's approval for a drawer report and returns **only** the
  /// approver's uid — or null when the cashier backed out.
  ///
  /// ## The uid is used once and thrown away. On purpose.
  ///
  /// Nothing is minted here: `verify-authority` issues no token, and this
  /// returns a bare uid which by itself grants nothing. That uid rides on ONE
  /// request, where the server re-resolves it from scratch and refuses unless it
  /// names a real, active, different user who genuinely holds the approver's
  /// permission in that session's company.
  ///
  /// So it lives in a local variable for the length of one call and no longer:
  /// it is never put in controller state, never written to shared_preferences or
  /// the secure store, and never reused for a second report. Viewing another
  /// report prompts again — that is the requirement ("it clears once viewed"),
  /// not an oversight. Do not turn this into a cached approval session.
  /// Returns the approver's uid to send, plus the name to stamp on what follows.
  Future<({String uid, String? label})?> _approverUid(
    BuildContext context,
    WidgetRef ref, {
    required GatedAction action,
    required String sessionUid,
    String? detail,
  }) async {
    final outcome = await approveIfRequired(context, ref,
        action: action, detail: detail, correlationId: sessionUid);
    // Cancelled, or refused after the manager gave up: the dialog has already
    // shown the server's own words. Nothing more to say, nothing changed.
    if (!outcome.allowed) return null;
    final approver = outcome.approval?.authoriserUid?.trim();
    if (approver == null || approver.isEmpty) {
      // Approved, but the server named nobody — there is nothing to send, and
      // guessing would be worse than stopping.
      if (context.mounted) {
        showToast(context, context.l10n.sessionApprovalNotConfirmed);
      }
      return null;
    }
    return (uid: approver, label: outcome.approverLabel);
  }

  /// Turns a refused report into a sentence a shop floor can act on.
  ///
  /// The generic 403 text ("You do not have permission for this action") is
  /// right for the operator's own request and actively misleading the moment a
  /// manager has just typed their password — it reads as though the cashier were
  /// refused. Prefer the server's own user-safe sentence when it sent one.
  /// Neither branch ever shows a status code or a permission code.
  String _reportRefusal(ApiException e, {required bool approved}) {
    if (!approved || !e.isForbidden) return e.message;
    final server = e.errors
        .map((x) => x.message.trim())
        .where((m) => m.isNotEmpty)
        .join('; ');
    return server.isEmpty ? L10n.ui.sessionApprovalNotAccepted : server;
  }

  /// The mid-shift X-read. Two doors into the same report:
  ///
  /// * an operator who holds `POS.SESSION.VIEW` reads it themselves, with no
  ///   prompt — exactly as before;
  /// * anyone else has a manager approve it at the terminal, and the approver's
  ///   uid travels on that single request.
  ///
  /// The workflow rule is the server's and is untouched: an X-read is valid
  /// while the session is OPEN or CLOSED and refused once it is RECONCILED,
  /// where the Z-read is the report to ask for.
  Future<void> _xRead(BuildContext context, WidgetRef ref) async {
    final app = ref.read(appControllerProvider);
    final uid = app.shift?.uid;
    if (uid == null) return;

    ({String uid, String? label})? approver;
    if (!app.can(Perms.sessionView)) {
      approver = await _approverUid(context, ref,
          action: GatedAction.xRead,
          sessionUid: uid,
          detail: _sessionDetail(app));
      if (approver == null || !context.mounted) return;
    }
    try {
      final sessions = ref.read(sessionServiceProvider);
      final x = approver == null
          ? await sessions.xRead(uid)
          : await sessions.xReadAuthorised(uid, authorisedByUid: approver.uid);
      if (!context.mounted) return;
      showDialog(
        context: context,
        builder: (_) => _XReadDialog(xRead: x, approved: approver != null),
      );
    } on ApiException catch (e) {
      if (context.mounted) {
        showToast(context, _reportRefusal(e, approved: approver != null));
      }
    }
    // approver goes out of scope here, and that is the whole of its life.
  }

  /// Re-reads the Z-read of a reconciled session. Same two doors as [_xRead];
  /// the server's rule that the session must be RECONCILED is untouched.
  Future<void> _zReadReprint(BuildContext context, WidgetRef ref) async {
    final app = ref.read(appControllerProvider);
    final uid = app.shift?.uid;
    if (uid == null) return;

    ({String uid, String? label})? approver;
    if (!app.can(Perms.sessionView)) {
      approver = await _approverUid(context, ref,
          action: GatedAction.zReadPrint,
          sessionUid: uid,
          detail: _sessionDetail(app));
      if (approver == null || !context.mounted) return;
    }
    try {
      final sessions = ref.read(sessionServiceProvider);
      final z = approver == null
          ? await sessions.zRead(uid)
          : await sessions.zReadAuthorised(uid, authorisedByUid: approver.uid);
      if (!context.mounted) return;
      showDialog(
        context: context,
        // Carry the approval into the sheet so printing this copy does not ask again.
        builder: (_) => _ZReadSheet(
          zRead: z,
          reprint: true,
          approvedBy: approver?.label ??
              (approver != null ? context.l10n.sessionApprovedByFallback : null),
        ),
      );
    } on ApiException catch (e) {
      if (context.mounted) {
        showToast(context, _reportRefusal(e, approved: approver != null));
      }
    }
  }

  /// The one line naming what the manager is approving. Omitted entirely for a
  /// shift resumed without reading the session, where the number is an em-dash
  /// rather than a fact.
  String? _sessionDetail(AppData app) {
    final s = app.shift;
    if (s == null || !s.figuresKnown || s.sessionNumber.isEmpty) return null;
    return L10n.ui.sessionNumber(s.sessionNumber);
  }

  Future<void> _payout(BuildContext context, WidgetRef ref) async {
    final app = ref.read(appControllerProvider);
    final uid = app.shift?.uid;
    if (uid == null) return;
    await showDialog(
      context: context,
      builder: (_) => _PayoutDialog(sessionUid: uid, currency: app.currency),
    );
    ref.read(appControllerProvider.notifier).refreshShift();
  }

  Future<void> _safeMove(BuildContext context, WidgetRef ref, _SafeMove move) async {
    final app = ref.read(appControllerProvider);
    final s = app.shift;
    if (s == null || !s.hasSafe) return;
    await showDialog(
      context: context,
      builder: (_) => _SafeMoveDialog(
          move: move,
          sessionUid: s.uid,
          safeName: s.safeAccountName!.trim(),
          currency: app.currency),
    );
    ref.read(appControllerProvider.notifier).refreshShift();
  }

  /// Re-reads the shift before it is closed or reconciled, so the form follows
  /// the office's current settings. Never holds the cashier up for long: on a
  /// slow line the last known copy is used.
  Future<void> _freshShift(WidgetRef ref) => ref
      .read(appControllerProvider.notifier)
      .refreshShift()
      .timeout(const Duration(seconds: 4), onTimeout: () {});

  Future<void> _expense(BuildContext context, WidgetRef ref) async {
    final app = ref.read(appControllerProvider);
    final uid = app.shift?.uid;
    if (uid == null) return;
    await showDialog(
      context: context,
      builder: (_) => _ExpenseDialog(sessionUid: uid, currency: app.currency),
    );
    ref.read(appControllerProvider.notifier).refreshShift();
  }

  Future<void> _addProduct(BuildContext context) async {
    final name = await showAddProductDialog(context);
    if (name != null && context.mounted) {
      showToast(context, context.l10n.sessionProductAdded(name), ok: true);
    }
  }

  Future<void> _todaysSales(BuildContext context, WidgetRef ref) =>
      showTodaysSales(context, ref);

  Future<void> _recent(BuildContext context, WidgetRef ref) async {
    final receipts = await ref.read(receiptJournalProvider).recent();
    if (!context.mounted) return;
    showDialog(
      context: context,
      builder: (_) => _RecentReceiptsDialog(receipts: receipts),
    );
  }

  Future<void> _close(BuildContext context, WidgetRef ref) async {
    final app = ref.read(appControllerProvider);
    final uid = app.shift?.uid;
    if (uid == null) return;
    // ERP ADR-0068 D-4: the Z-report must be complete, so a shift closes only
    // after every offline sale rung in it has reached the server.
    if (!await checkShiftSynced(context, ref, app.shift)) return;
    if (!context.mounted) return;
    // A tip or deposit without an answer belongs to this shift: settle it first.
    if (!await resolvePendingMoney(context, ref) || !context.mounted) return;
    if (!await _confirmUnfinishedSales(context, ref, uid) || !context.mounted) return;
    if (!await _confirmOpenRestaurantOrders(context, ref)) return;
    await _freshShift(ref);
    if (!context.mounted) return;
    final shift = ref.read(appControllerProvider).shift;
    Navigator.pop(context); // close the drawer
    await showDialog(
      context: context,
      builder: (_) => _CloseDialog(
          sessionUid: uid,
          currency: app.currency,
          countsByType: shift?.supportsCounts ?? false,
          checksCounts: shift?.checksCounts ?? false,
          byNoteAndCoin: shift?.countByDenomination ?? false),
    );
  }

  /// A basket on the screen or on hold cannot be sold once the shift is closed,
  /// so the cashier is told before, not after.
  Future<bool> _confirmUnfinishedSales(
      BuildContext context, WidgetRef ref, String sessionUid) async {
    final lines = ref.read(cartProvider).lines.length;
    final held = (await ref.read(parkedSaleStoreProvider).list(sessionUid)).length;
    if ((lines == 0 && held == 0) || !context.mounted) return true;
    final go = await showDialog<bool>(
      context: context,
      builder: (dialogContext) {
        final t = dialogContext.l10n;
        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(t.sessionUnfinishedTitle),
          content: Text([
            if (lines > 0) t.sessionUnfinishedBasket(lines),
            if (held > 0) t.sessionUnfinishedHeld(held),
            t.sessionUnfinishedAsk,
          ].join('\n\n')),
          actions: [
            TextButton(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: Text(t.commonBack)),
            OrbixButton(
                label: t.sessionCloseTitle, onPressed: () => Navigator.pop(dialogContext, true)),
          ],
        );
      },
    );
    return go == true;
  }

  /// Restaurant orders still open in this branch (ERP ADR-0065 D-5): closing the
  /// shift is allowed — the orders carry over to the next shift — but the
  /// cashier is told first, so a table is not forgotten at cash-up. Any failure
  /// to ask (older server, no permission, offline, no answer in 4 seconds) never
  /// blocks the close.
  Future<bool> _confirmOpenRestaurantOrders(BuildContext context, WidgetRef ref) async {
    if (!ref.read(appControllerProvider).can(Perms.restaurantOrderManage)) return true;
    List<RestaurantOrder> open;
    try {
      open = await ref
          .read(restaurantServiceProvider)
          .listLiveOrders()
          .timeout(const Duration(seconds: 4));
    } catch (_) {
      return true;
    }
    if (open.isEmpty || !context.mounted) return true;
    final where = open.map((o) => o.whereIn(L10n.ui)).toSet().join(', ');
    final go = await showDialog<bool>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.sessionOpenOrdersTitle(open.length)),
        content: Text(context.l10n.sessionOpenOrdersBody(where)),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(context.l10n.commonBack)),
          OrbixButton(
              label: context.l10n.sessionCloseTitle,
              onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    return go == true;
  }

  Future<void> _reconcile(BuildContext context, WidgetRef ref) async {
    final app = ref.read(appControllerProvider);
    final uid = app.shift?.uid;
    if (uid == null) return;
    await _freshShift(ref);
    if (!context.mounted) return;
    final shift = ref.read(appControllerProvider).shift;
    Navigator.pop(context);
    await showDialog(
      context: context,
      builder: (_) => _ReconcileDialog(
          sessionUid: uid, currency: app.currency, shift: shift),
    );
  }
}

/// A button whose work asks the server before anything opens. It says so from
/// the first press and takes no second one, so a slow line does not look like a
/// dead button.
class _WaitButton extends StatefulWidget {
  const _WaitButton({required this.label, required this.icon, this.onPressed});
  final String label;
  final IconData icon;
  final Future<void> Function()? onPressed;
  @override
  State<_WaitButton> createState() => _WaitButtonState();
}

class _WaitButtonState extends State<_WaitButton> {
  bool _busy = false;

  Future<void> _press() async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await widget.onPressed!();
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => OrbixButton(
      label: _busy ? context.l10n.sessionPleaseWait : widget.label,
      icon: widget.icon,
      block: true,
      busy: _busy,
      onPressed: widget.onPressed == null ? null : _press);
}

/// The rows of the menu. The scrollbar always shows, so it is plain that there
/// is more below.
class _MenuList extends StatefulWidget {
  const _MenuList(this.rows);
  final List<Widget> rows;
  @override
  State<_MenuList> createState() => _MenuListState();
}

class _MenuListState extends State<_MenuList> {
  final _scroll = ScrollController();

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scrollbar(
        controller: _scroll,
        thumbVisibility: true,
        child: ListView(
          controller: _scroll,
          padding: const EdgeInsets.symmetric(horizontal: 8),
          children: widget.rows,
        ),
      );
}

// ============================================================ printing

/// Gathers the till identity a drawer report prints. Kept in one place so the
/// X-read, the Z-read and a Z-read reprint cannot disagree about the header.
ReportContext _reportContext(AppData app) {
  final Company? company = app.context?.company;
  return ReportContext(
    companyName: company?.name ?? 'OrbixPOS',
    branchName: app.context?.branch.name ?? '',
    cashierName: app.me?.displayName ?? '',
    sessionNumber: app.shift?.sessionNumber ?? '',
    currency: app.currency,
    companyDetailLines:
        company == null ? const [] : companyReceiptLines(company),
  );
}

/// Sends an already-rendered report to the configured printer.
///
/// Returns true on success. Never kicks the cash drawer: a report is read, not
/// paid out, and popping the till on a report turns a cash-control document
/// into a cash-control problem.
Future<bool> _printReport(BuildContext context, String text) async {
  final cfg = await AppConfig.load();
  final printer = cfg.receiptPrinterName;
  if (printer == null || printer.isEmpty) {
    if (context.mounted) {
      showToast(context, context.l10n.sessionNoPrinter);
    }
    return false;
  }
  try {
    await const ReceiptPrinter()
        .printRaw(printer, encodeReportBytes(text, mode: cfg.printMode));
    if (context.mounted) showToast(context, context.l10n.sessionPrinted, ok: true);
    return true;
  } on ReceiptPrinterException catch (e) {
    if (context.mounted) showToast(context, e.message);
  } catch (_) {
    if (context.mounted) showToast(context, context.l10n.sessionPrintFailed);
  }
  return false;
}

// ============================================================ X-read

class _XReadDialog extends ConsumerStatefulWidget {
  const _XReadDialog({required this.xRead, this.approved = false});
  final XRead xRead;

  /// True when a manager approved this read at the till — they may see the
  /// expected cash; a cashier reading on their own does not (POS-04).
  final bool approved;
  @override
  ConsumerState<_XReadDialog> createState() => _XReadDialogState();
}

class _XReadDialogState extends ConsumerState<_XReadDialog> {
  bool _printing = false;

  Future<void> _print() async {
    final app = ref.read(appControllerProvider);
    final cfg = await AppConfig.load();
    if (!mounted) return;
    setState(() => _printing = true);
    final text = buildXReadText(
      x: widget.xRead,
      ctx: _reportContext(app),
      width: cfg.receiptWidthCols,
      strings: cfg.language.receiptStrings,
    );
    await _printReport(context, text);
    if (mounted) setState(() => _printing = false);
  }

  @override
  Widget build(BuildContext context) {
    final app = ref.watch(appControllerProvider);
    final x = widget.xRead;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: const Text('X-read'),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 420),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (x.takingsHidden)
                Text(context.l10n.sessionTakingsHidden,
                    style: const TextStyle(color: AppColors.ink3))
              else
                _ReportRow(
                    context.l10n.sessionSalesAllTenders, x.totalSalesAmount,
                    currency: app.currency),
              if (x.tenderSubtotals.isNotEmpty)
                _TenderBreakdown(subtotals: x.tenderSubtotals),
              if (x.tipsTotal != 0) ...[
                _ReportRow(context.l10n.sessionTips, x.tipsTotal, currency: app.currency),
                _TenderBreakdown(subtotals: x.tips),
              ],
              const Divider(),
              _ReportRow(context.l10n.sessionOpeningFloat, x.openingFloatAmount,
                  currency: app.currency),
              if (x.topUpTotal != 0)
                _ReportRow(context.l10n.sessionFloatAdded, x.topUpTotal,
                    currency: app.currency),
              if (!x.takingsHidden)
                _ReportRow(context.l10n.sessionCashSales, x.cashTenderAmount,
                    currency: app.currency),
              if (x.cashTips != 0)
                _ReportRow(context.l10n.sessionTipsCash, x.cashTips, currency: app.currency),
              if (x.depositCashTaken != 0)
                _ReportRow(context.l10n.sessionDepositsCash, x.depositCashTaken,
                    currency: app.currency),
              _ReportRow(context.l10n.sessionPayouts, -x.otherPayoutsAmount,
                  currency: app.currency),
              _PayoutBreakdown(subtotals: x.otherPayoutSubtotals),
              if (x.safeDropTotal != 0)
                _ReportRow(context.l10n.sessionSafeDrops, -x.safeDropTotal,
                    currency: app.currency),
              const Divider(),
              // POS-04 blind cash-up: only someone who may settle the till
              // (or a manager approving this read) sees what it should hold.
              if (x.expectedCashAmount != null &&
                  (widget.approved || app.can(Perms.sessionReconcile))) ...[
                _ReportRow(context.l10n.sessionExpectedCash, x.expectedCashAmount!,
                    currency: app.currency, bold: true),
                const Divider(),
              ],
              if (x.counts.isNotEmpty) ...[
                _SectionTitle(context.l10n.sessionCountedSystem),
                _CountList(
                    counts: x.counts,
                    expectedCash:
                        widget.approved || app.can(Perms.sessionReconcile)
                            ? x.expectedCashAmount
                            : null),
                const Divider(),
              ],
              Text(context.l10n.sessionInvoiceCount(x.invoiceCount),
                  style: const TextStyle(color: AppColors.ink3)),
              const SizedBox(height: 4),
              Text(context.l10n.sessionXReadNote,
                  style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
            ],
          ),
        ),
      ),
      actions: [
        // Absent on a build that has no raw spooler at all (web / Android) —
        // a control that can only ever fail is not worth the tap.
        if (const ReceiptPrinter().supported)
          OrbixButton(
              label: context.l10n.commonPrint,
              icon: Icons.print_outlined,
              kind: BtnKind.ghost,
              busy: _printing,
              onPressed: _printing ? null : _print),
        OrbixButton(
            label: context.l10n.commonClose,
            onPressed: () => Navigator.pop(context)),
      ],
    );
  }
}

// ============================================================ Z-read

/// The Z-read view, shared by the reconcile result and a later reprint.
///
/// Printing it takes a manager (see [kStepUpPolicy]): it is the shift's closing
/// statement and the document a variance gets argued from. A reprint is stamped
/// as one — the figures are byte-identical to the original by design, which is
/// precisely why the paper has to say which copy it is.
class _ZReadSheet extends ConsumerStatefulWidget {
  const _ZReadSheet({
    required this.zRead,
    this.reprint = false,
    this.onDone,
    this.approvedBy,
    this.reportContext,
  });
  final ZRead zRead;
  final bool reprint;
  final VoidCallback? onDone;

  /// Who and what the printed copy names. Null = the current shift (the usual
  /// case); a past session's report passes its own session, cashier and branch
  /// so a reprint never carries today's session number.
  final ReportContext? reportContext;

  /// Set when a manager already approved opening THIS rendering. Viewing and printing are one
  /// act — the figures are already on screen and the paper shows the same manager the same
  /// numbers — so asking a second time protects nothing and teaches cashiers to fetch a manager
  /// twice per report, which is how a control gets worked around rather than followed. The
  /// server audited that approval on the read, so the print is already on the record.
  /// Scope is this dialog only: close it and the approval is gone with it.
  final String? approvedBy;

  @override
  ConsumerState<_ZReadSheet> createState() => _ZReadSheetState();
}

class _ZReadSheetState extends ConsumerState<_ZReadSheet> {
  bool _printing = false;

  Future<void> _print() async {
    // Already approved to open this copy? Then it is approved to print this copy.
    // Anyone who opened it on their own permission still meets the print gate as before.
    String? approverLabel = widget.approvedBy;
    // A manager signed in at the till IS the authority the gate looks for. Asking them for a
    // second manager deadlocked a one-manager shop - nobody may approve themselves, so a branch
    // manager could never print their own Z-read. Same rule as the refund sheet.
    final selfAuthorised = ref
        .read(appControllerProvider)
        .can(stepUpRuleFor(GatedAction.zReadPrint).permissionCode);
    if (approverLabel == null && !selfAuthorised) {
      final outcome = await approveIfRequired(
        context,
        ref,
        action: GatedAction.zReadPrint,
        detail: context.l10n.sessionNumber(widget.reportContext?.sessionNumber ?? ref.read(appControllerProvider).shift?.sessionNumber ?? ''),
        correlationId: widget.zRead.sessionUid,
      );
      if (!outcome.allowed || !mounted) return;
      approverLabel = outcome.approverLabel;
    }

    final app = ref.read(appControllerProvider);
    final cfg = await AppConfig.load();
    if (!mounted) return;
    setState(() => _printing = true);
    final text = buildZReadText(
      z: widget.zRead,
      ctx: widget.reportContext ?? _reportContext(app),
      width: cfg.receiptWidthCols,
      reprint: widget.reprint,
      strings: cfg.language.receiptStrings,
    );
    final ok = await _printReport(context, text);
    if (!mounted) return;
    setState(() => _printing = false);
    if (ok && approverLabel != null && context.mounted) {
      showToast(context, context.l10n.sessionApprovedBy(approverLabel), ok: true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final app = ref.watch(appControllerProvider);
    final z = widget.zRead;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(widget.reprint ? context.l10n.sessionZReadReprintTitle : 'Z-read'),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 440),
        child: SingleChildScrollView(
          child: _zBody(z, app.currency),
        ),
      ),
      actions: [
        if (const ReceiptPrinter().supported)
          OrbixButton(
              label: context.l10n.commonPrint,
              icon: Icons.print_outlined,
              kind: BtnKind.ghost,
              busy: _printing,
              onPressed: _printing ? null : _print),
        OrbixButton(
            label: widget.onDone == null
                ? context.l10n.commonClose
                : context.l10n.sessionFinishShift,
            onPressed: () {
              Navigator.pop(context);
              widget.onDone?.call();
            }),
      ],
    );
  }

  Widget _zBody(ZRead z, String currency) => Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _ReportRow(context.l10n.sessionSalesAllTenders, z.totalSalesAmount,
              currency: currency),
          if (z.tenderSubtotals.isNotEmpty)
            _TenderBreakdown(subtotals: z.tenderSubtotals),
          if (z.tipsTotal != 0) ...[
            _ReportRow(context.l10n.sessionTips, z.tipsTotal, currency: currency),
            _TenderBreakdown(subtotals: z.tips),
          ],
          const Divider(),
          _ReportRow(context.l10n.sessionOpeningFloat, z.openingFloatAmount, currency: currency),
          if (z.topUpTotal != 0)
            _ReportRow(context.l10n.sessionFloatAdded, z.topUpTotal, currency: currency),
          _ReportRow(context.l10n.sessionCashSales, z.cashTenderAmount, currency: currency),
          if (z.cashTips != 0)
            _ReportRow(context.l10n.sessionTipsCash, z.cashTips, currency: currency),
          if (z.depositCashTaken != 0)
            _ReportRow(context.l10n.sessionDepositsCash, z.depositCashTaken, currency: currency),
          _ReportRow(context.l10n.sessionPayouts, -z.otherPayoutsAmount, currency: currency),
          _PayoutBreakdown(subtotals: z.otherPayoutSubtotals),
          if (z.safeDropTotal != 0)
            _ReportRow(context.l10n.sessionSafeDrops, -z.safeDropTotal, currency: currency),
          const Divider(),
          _ReportRow(context.l10n.sessionExpected, z.expectedCashAmount, currency: currency),
          _ReportRow(context.l10n.sessionCounted, z.countedCashAmount, currency: currency),
          _ReportRow(context.l10n.sessionVariance, z.varianceAmount,
              currency: currency, bold: true, danger: z.varianceAmount < 0),
          if (z.counts.isNotEmpty) ...[
            const Divider(),
            _SectionTitle(context.l10n.sessionCountedSystem),
            _CountList(counts: z.counts, expectedCash: z.expectedCashAmount),
          ],
          const SizedBox(height: 6),
          Text(context.l10n.sessionInvoiceCount(z.invoiceCount),
              style: const TextStyle(color: AppColors.ink3)),
          if (widget.reprint) ...[
            const SizedBox(height: 6),
            Text(context.l10n.sessionZReadReprintNote,
                style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
          ],
        ],
      );
}

// ============================================================ report parts

class _ReportRow extends StatelessWidget {
  const _ReportRow(this.label, this.value,
      {required this.currency, this.bold = false, this.danger = false});
  final String label;
  final double value;
  final String currency;
  final bool bold;
  final bool danger;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 5),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(label,
                style: TextStyle(
                    color: AppColors.ink2,
                    fontWeight: bold ? FontWeight.w800 : FontWeight.w400)),
            const SizedBox(width: 8),
            Flexible(
              child: NumText(formatMoneyParts(value, currency),
                  style: numStyle(
                      weight: bold ? FontWeight.w800 : FontWeight.w700,
                      color: danger ? AppColors.danger : AppColors.ink)),
            ),
          ],
        ),
      );
}

/// Per-tender turnover breakdown (e.g. `Cash 32,020.00 · Mobile 14,000.00`),
/// shown so the cashier sees where non-cash takings went and why gross sales
/// legitimately exceed the cash retained in the drawer.
class _TenderBreakdown extends StatelessWidget {
  const _TenderBreakdown({required this.subtotals});
  final List<TenderSubtotal> subtotals;

  @override
  Widget build(BuildContext context) {
    final text = subtotals
        .map((s) => '${s.tenderType.labelIn(context.l10n)} ${formatAmount(s.amount)}')
        .join('   ·   ');
    return Padding(
      padding: const EdgeInsets.only(top: 4, left: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(context.l10n.sessionByTender,
              style: const TextStyle(fontSize: 11, color: AppColors.ink3)),
          const SizedBox(height: 2),
          Text(text, style: numStyle(size: 12.5, weight: FontWeight.w600)),
        ],
      ),
    );
  }
}

/// Payouts split by type (P3). The subtotals always sum to the payouts line
/// above them, so these rows decompose it — they are never an extra deduction.
class _PayoutBreakdown extends StatelessWidget {
  const _PayoutBreakdown({required this.subtotals});
  final List<PayoutSubtotal> subtotals;

  @override
  Widget build(BuildContext context) {
    if (subtotals.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 2, left: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (final s in subtotals)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 2),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(
                      s.count == 0
                          ? s.payoutType.labelIn(context.l10n)
                          : '${s.payoutType.labelIn(context.l10n)} (${s.count})',
                      style: const TextStyle(
                          fontSize: 12, color: AppColors.ink3)),
                  const SizedBox(width: 8),
                  Flexible(
                    child: NumText(formatAmount(-s.amount),
                        style: numStyle(size: 12.5)),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

// ============================================================ payout

/// Sentinel: the cashier backed out of the manager prompt.
const String _declined = '\u0000declined';

/// POS-05: cash leaving the drawer needs a manager. Returns the approver's uid
/// to send, null when the operator may settle the till themselves (no prompt),
/// or [_declined] when the prompt was cancelled.
///
/// The uid is held only for the one request, as for the X-read approval.
Future<String?> _managerApproval(
  BuildContext context,
  WidgetRef ref, {
  required GatedAction action,
  String? detail,
}) async {
  final app = ref.read(appControllerProvider);
  if (app.can(stepUpRuleFor(action).permissionCode)) return null;
  final outcome =
      await approveIfRequired(context, ref, action: action, detail: detail);
  if (!outcome.allowed) return _declined;
  final uid = outcome.approval?.authoriserUid?.trim();
  if (uid == null || uid.isEmpty) {
    if (context.mounted) {
      showToast(context, context.l10n.sessionApprovalNotConfirmed);
    }
    return _declined;
  }
  return uid;
}

/// The server's own sentence for a refusal — a 403 here means the manager's
/// approval did not check out, which the generic "no permission" text would
/// misstate as the cashier's own refusal.
String _serverSentence(ApiException e) {
  if (!e.isForbidden) return e.message;
  final server = e.errors
      .map((x) => x.message.trim())
      .where((m) => m.isNotEmpty)
      .join('; ');
  return server.isEmpty ? e.message : server;
}

class _PayoutDialog extends ConsumerStatefulWidget {
  const _PayoutDialog({required this.sessionUid, required this.currency});
  final String sessionUid;
  final String currency;
  @override
  ConsumerState<_PayoutDialog> createState() => _PayoutDialogState();
}

class _PayoutDialogState extends ConsumerState<_PayoutDialog> {
  // POS-02: a paid-out only. A "Refund" payout handed cash back with no
  // reversal of the sale's revenue, VAT, stock or ledger entry — refunds go
  // through Today's sales → Reverse, which undoes all of that.
  static const PosPayoutType _type = PosPayoutType.paidOut;
  final _amount = TextEditingController();
  final _reason = TextEditingController();
  bool _busy = false;

  @override
  void dispose() {
    _amount.dispose();
    _reason.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final amt = parseAmount(_amount.text) ?? 0;
    if (amt <= 0) {
      showToast(context, context.l10n.sessionEnterAmount);
      return;
    }
    // Mirrors the server rule (K8: @NotBlank @Size(min=3)) so the cashier is
    // told what to fix here, rather than after a round trip.
    final reason = _reason.text.trim();
    if (reason.length < 3) {
      showToast(context, context.l10n.sessionReasonTooShort);
      return;
    }
    final approver = await _managerApproval(context, ref,
        action: GatedAction.payout,
        detail: context.l10n.sessionPayoutDetail(
            formatMoneyParts(amt, widget.currency), reason));
    if (approver == _declined || !mounted) return;
    setState(() => _busy = true);
    try {
      final payout = await ref.read(sessionServiceProvider).payout(
          widget.sessionUid, _type, amt, reason,
          authorisedByUid: approver);
      if (mounted) {
        Navigator.pop(context);
        showToast(
            context,
            payout.journalEntryUid == null
                ? context.l10n.sessionPayoutRecorded
                : context.l10n.sessionPayoutPosted,
            ok: true);
      }
    } on ApiException catch (e) {
      setState(() => _busy = false);
      if (mounted) showToast(context, _serverSentence(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.sessionPayoutTitle),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(context.l10n.sessionPayoutRefundHint,
              style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
          const SizedBox(height: 14),
          OrbixField(
              label: context.l10n.sessionAmountLabel(widget.currency),
              controller: _amount,
              keyboardType:
                  const TextInputType.numberWithOptions(decimal: true),
              inputFormatters: [
                amountInputFormatter
              ],
              big: true),
          const SizedBox(height: 12),
          OrbixField(label: context.l10n.sessionReasonRequired, controller: _reason),
          const SizedBox(height: 6),
          Text(context.l10n.sessionPayoutLedgerNote,
              style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
        ],
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
        OrbixButton(label: context.l10n.sessionRecord, busy: _busy, onPressed: _submit),
      ],
    );
  }
}

// ============================================================ till expense

/// Records a categorised business expense paid out of the drawer (K8).
///
/// Unlike a plain paid-out, the expense keeps its category, so it prints as its
/// own X/Z-read line and rolls up in the managers' expense report. The category
/// is free text on the server; the chips are only the usual ones, one tap away.
class _ExpenseDialog extends ConsumerStatefulWidget {
  const _ExpenseDialog({required this.sessionUid, required this.currency});
  final String sessionUid;
  final String currency;
  @override
  ConsumerState<_ExpenseDialog> createState() => _ExpenseDialogState();
}

class _ExpenseDialogState extends ConsumerState<_ExpenseDialog> {
  static const _common = [
    'Transport',
    'Cleaning',
    'Repairs',
    'Meals',
    'Utilities',
    'Stationery',
  ];

  final _amount = TextEditingController();
  final _category = TextEditingController();
  final _reason = TextEditingController();
  bool _busy = false;

  /// One key for this expense entry, made once when the form opens and reused
  /// on every retry, so a lost response re-sends the SAME expense and the
  /// server replays it instead of taking the cash out of the ledger twice.
  final String _entryId = ApiClient.newTxnId();

  @override
  void dispose() {
    _amount.dispose();
    _category.dispose();
    _reason.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final amt = parseAmount(_amount.text) ?? 0;
    if (amt <= 0) {
      showToast(context, context.l10n.sessionEnterAmount);
      return;
    }
    // Mirror the server's rules so the cashier is told here, not after a trip.
    final category = _category.text.trim();
    if (category.length < 2 || category.length > 40) {
      showToast(context, context.l10n.sessionCategoryInvalid);
      return;
    }
    final reason = _reason.text.trim();
    if (reason.length < 3) {
      showToast(context, context.l10n.sessionReasonTooShort);
      return;
    }
    final approver = await _managerApproval(context, ref,
        action: GatedAction.expense,
        detail: '$category: ${formatMoneyParts(amt, widget.currency)} — $reason');
    if (approver == _declined || !mounted) return;
    setState(() => _busy = true);
    try {
      await ref.read(sessionServiceProvider).recordExpense(widget.sessionUid,
          amount: amt,
          category: category,
          reason: reason,
          entryId: _entryId,
          authorisedByUid: approver);
      if (mounted) {
        Navigator.pop(context);
        showToast(context, context.l10n.sessionExpensePosted,
            ok: true);
      }
    } on ApiException catch (e) {
      setState(() => _busy = false);
      if (mounted) showToast(context, _serverSentence(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.sessionExpenseTitle),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 420),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            OrbixField(
                label: context.l10n.sessionAmountLabel(widget.currency),
                controller: _amount,
                autofocus: true,
                keyboardType:
                    const TextInputType.numberWithOptions(decimal: true),
                inputFormatters: [
                  amountInputFormatter
                ],
                big: true),
            const SizedBox(height: 12),
            OrbixField(label: context.l10n.sessionCategoryRequired, controller: _category),
            const SizedBox(height: 8),
            Wrap(
              spacing: 6,
              runSpacing: 6,
              children: [
                for (final c in _common)
                  ActionChip(
                    label: Text(c),
                    onPressed: () => setState(() => _category.text = c),
                  ),
              ],
            ),
            const SizedBox(height: 12),
            OrbixField(label: context.l10n.sessionExpenseWhatFor, controller: _reason),
            const SizedBox(height: 6),
            Text(context.l10n.sessionExpenseNote,
                style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
          ],
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
        OrbixButton(label: context.l10n.sessionRecord, busy: _busy, onPressed: _submit),
      ],
    );
  }
}

// ============================================================ today's sales

/// Today's sales at the active branch: look up and reprint a receipt. Needs no
/// shift, so the open-shift screen offers it too.
Future<void> showTodaysSales(BuildContext context, WidgetRef ref) async {
  final ctx = ref.read(appControllerProvider).context;
  if (ctx == null) return;
  showDialog(
    context: context,
    builder: (_) => _TodaysSalesDialog(companyId: ctx.companyId, branchId: ctx.branchId),
  );
}

class _TodaysSalesDialog extends ConsumerStatefulWidget {
  const _TodaysSalesDialog({required this.companyId, required this.branchId});
  final String companyId;
  final String branchId;
  @override
  ConsumerState<_TodaysSalesDialog> createState() => _TodaysSalesDialogState();
}

class _TodaysSalesDialogState extends ConsumerState<_TodaysSalesDialog> {
  /// Sales per page read from the server.
  static const int _pageSize = 100;

  /// How many pages a receipt-number search reads before giving up — about
  /// 2,000 sales, more than a busy lane rings in a day.
  static const int _searchPageCap = 20;

  final _query = TextEditingController();
  final _queryFocus = FocusNode();

  /// Every sale read so far, newest first (drafts included; filtered on show).
  final List<SalesInvoice> _rows = [];
  int _nextPage = 0;
  bool _more = true;
  bool _loading = false;
  Object? _error;

  @override
  void initState() {
    super.initState();
    _loadMore();
  }

  @override
  void dispose() {
    _query.dispose();
    _queryFocus.dispose();
    super.dispose();
  }

  /// The page read in flight, so a search that asks while one is loading waits
  /// for it instead of skipping ahead.
  Future<void>? _inFlight;

  /// Reads the next page (POS-G20: the list used to stop at the first 100).
  Future<void> _loadMore() {
    if (!_more) return Future<void>.value();
    return _inFlight ??= _fetchPage().whenComplete(() => _inFlight = null);
  }

  Future<void> _fetchPage() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final got = await ref.read(saleServiceProvider).listTodaysSales(
          widget.companyId,
          branchId: widget.branchId,
          page: _nextPage,
          size: _pageSize);
      if (!mounted) return;
      setState(() {
        _rows.addAll(got);
        _nextPage++;
        _more = got.length >= _pageSize;
      });
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  /// Today's finalised sales and the ones reversed since, narrowed by the
  /// search box (receipt number or customer). A reversed sale stays in the list
  /// (marked, and reprinting as REVERSED) so a refund never makes a sale vanish
  /// from the day. Drafts never appear.
  List<SalesInvoice> get _shown {
    final q = _query.text.trim().toLowerCase();
    return _rows.where((i) {
      if (!(i.status.isFinalised || i.status.isVoid)) return false;
      if (q.isEmpty) return true;
      return i.invoiceNumber.toLowerCase().contains(q) ||
          (i.customerName ?? '').toLowerCase().contains(q);
    }).toList();
  }

  /// Enter in the search box (a typed or scanned receipt number): read further
  /// pages until it turns up, then open it when it is the only match.
  Future<void> _search() async {
    if (_query.text.trim().isEmpty) return;
    var pages = 0;
    while (_shown.isEmpty && _more && _error == null && pages < _searchPageCap) {
      await _loadMore();
      if (!mounted) return;
      pages++;
    }
    final hits = _shown;
    if (hits.length == 1) {
      await _reprint(hits.single);
    } else if (hits.isEmpty && mounted && _error == null) {
      // Not today's: look through earlier days (ERP ADR-0080).
      await showEarlierSales(context, ref, query: _query.text.trim());
    }
  }

  Future<void> _reprint(SalesInvoice inv) async {
    try {
      final receipt = await ref
          .read(saleServiceProvider)
          .loadReceipt(inv.uid, clientTxnId: inv.uid);
      if (mounted) {
        Navigator.pop(context);
        showReceiptSheet(context, ref, receipt, reprint: true);
      }
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final df = DateFormat('HH:mm');
    final list = _shown;
    final Widget body;
    if (_rows.isEmpty && _loading) {
      body = const Padding(
          padding: EdgeInsets.all(40),
          child: Center(child: CircularProgressIndicator()));
    } else if (_rows.isEmpty && _error != null) {
      final e = _error;
      body = Padding(
          padding: const EdgeInsets.all(40),
          child: Center(
              child: Text(e is ApiException ? e.message : context.l10n.sessionCouldNotLoadSales)));
    } else if (list.isEmpty && !_more) {
      body = Padding(
          padding: const EdgeInsets.all(40),
          child: Center(
              child: Text(_query.text.trim().isEmpty
                  ? context.l10n.sessionNoSalesToday
                  : context.l10n.sessionNoSaleMatches(_query.text.trim()))));
    } else {
      body = ListView.separated(
        shrinkWrap: true,
        itemCount: list.length + (_more ? 1 : 0),
        separatorBuilder: (_, _) => const Divider(height: 1),
        itemBuilder: (context, i) {
          if (i == list.length) {
            return Padding(
              padding: const EdgeInsets.all(8),
              child: Center(
                child: _loading
                    ? const SizedBox(
                        width: 22,
                        height: 22,
                        child: CircularProgressIndicator(strokeWidth: 2.4))
                    : TextButton.icon(
                        key: const Key('todays-sales-more'),
                        onPressed: _loadMore,
                        icon: const Icon(Icons.expand_more),
                        label: Text(_error == null
                            ? context.l10n.sessionLoadEarlierSales
                            : context.l10n.sessionCouldNotLoadTryAgain)),
              ),
            );
          }
          final inv = list[i];
          final when = inv.finalisedAt == null
              ? (inv.customerName ?? '')
              : df.format(inv.finalisedAt!.toLocal());
          final who = inv.createdByName?.trim() ?? '';
          return ListTile(
            title: Text(inv.status.isVoid
                ? context.l10n.sessionInvoiceReversed(inv.invoiceNumber)
                : inv.hasReturns
                    ? context.l10n.sessionInvoiceItemsReturned(inv.invoiceNumber)
                    : inv.invoiceNumber),
            subtitle: Text(who.isEmpty ? when : '$when  ·  $who'),
            trailing: Text(formatMoneyParts(inv.grossTotalAmount, inv.currency),
                style: numStyle(weight: FontWeight.w700)),
            onTap: () => _reprint(inv),
          );
        },
      );
    }
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 520, maxHeight: 600),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 8),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text(context.l10n.sessionTodaysSalesTitle,
                    style: const TextStyle(
                        fontSize: 18, fontWeight: FontWeight.w700)),
              ),
            ),
            // POS-G20: find a receipt by number (typed, or scanned with a
            // wedge scanner) instead of scrolling the day.
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
              child: TextField(
                key: const Key('todays-sales-search'),
                controller: _query,
                focusNode: _queryFocus,
                textInputAction: TextInputAction.search,
                decoration: InputDecoration(
                  isDense: true,
                  prefixIcon: const Icon(Icons.search, size: 20),
                  hintText: context.l10n.sessionSalesSearchHint,
                ),
                onChanged: (_) => setState(() {}),
                onSubmitted: (_) => _search(),
              ),
            ),
            const Divider(height: 1),
            Flexible(child: body),
            Padding(
              padding: const EdgeInsets.all(12),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Flexible(
                    child: OrbixButton(
                        label: context.l10n.sessionEarlierSales,
                        icon: Icons.manage_search,
                        kind: BtnKind.ghost,
                        onPressed: () => showEarlierSales(context, ref,
                            query: _query.text.trim())),
                  ),
                  const SizedBox(width: 8),
                  OrbixButton(
                      label: context.l10n.commonClose,
                      kind: BtnKind.ghost,
                      onPressed: () => Navigator.pop(context)),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

// ============================================================ recent receipts

class _RecentReceiptsDialog extends ConsumerWidget {
  const _RecentReceiptsDialog({required this.receipts});
  final List<Receipt> receipts;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final df = DateFormat('MMM d, HH:mm');
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 480, maxHeight: 560),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 10),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text(context.l10n.sessionRecentReceiptsDialogTitle,
                    style: const TextStyle(
                        fontSize: 18, fontWeight: FontWeight.w700)),
              ),
            ),
            const Divider(height: 1),
            Flexible(
              child: receipts.isEmpty
                  ? Padding(
                      padding: const EdgeInsets.all(40),
                      child: Center(
                          child: Text(context.l10n.sessionNoReceiptsOnDevice)))
                  : ListView.separated(
                      shrinkWrap: true,
                      itemCount: receipts.length,
                      separatorBuilder: (_, _) => const Divider(height: 1),
                      itemBuilder: (context, i) {
                        final r = receipts[i];
                        return ListTile(
                          leading: const Icon(Icons.receipt_outlined,
                              color: AppColors.brand),
                          title: Text(r.invoice.invoiceNumber),
                          subtitle: Text(r.invoice.finalisedAt == null
                              ? (r.invoice.customerName ?? '')
                              : df.format(r.invoice.finalisedAt!.toLocal())),
                          trailing: Text(
                              formatMoneyParts(r.invoice.grossTotalAmount,
                                  r.invoice.currency),
                              style: numStyle(weight: FontWeight.w700)),
                          onTap: () {
                            Navigator.pop(context);
                            showReceiptSheet(context, ref, r, reprint: true);
                          },
                        );
                      },
                    ),
            ),
            Padding(
              padding: const EdgeInsets.all(12),
              child: Align(
                alignment: Alignment.centerRight,
                child: OrbixButton(
                    label: context.l10n.commonClose,
                    kind: BtnKind.ghost,
                    onPressed: () => Navigator.pop(context)),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

// ============================================================ close

class _CloseDialog extends ConsumerStatefulWidget {
  const _CloseDialog({
    required this.sessionUid,
    required this.currency,
    this.countsByType = false,
    this.byNoteAndCoin = false,
    this.checksCounts = false,
  });
  final String sessionUid;

  /// The server can look at the count first (ERP ADR-0092).
  final bool checksCounts;
  final String currency;

  /// The server takes a count per payment type (ERP ADR-0084 A-5).
  final bool countsByType;

  /// The company counts the drawer by note and coin.
  final bool byNoteAndCoin;
  @override
  ConsumerState<_CloseDialog> createState() => _CloseDialogState();
}

class _CloseDialogState extends ConsumerState<_CloseDialog> {
  final _counted = TextEditingController();
  final _mobile = TextEditingController();
  final _card = TextEditingController();
  final _cash = _CashCounter();
  bool _busy = false;
  PosSession? _closed;

  /// The notes and coins offered are Tanzanian; a till in another currency
  /// counts one total.
  bool get _byNote =>
      widget.countsByType && widget.byNoteAndCoin && widget.currency == 'TZS';

  @override
  void dispose() {
    _counted.dispose();
    _mobile.dispose();
    _card.dispose();
    _cash.dispose();
    super.dispose();
  }

  /// What was counted per payment type; null for a server that does not take it.
  /// A payment type left blank was not counted, so it is not sent as zero.
  List<SessionCount>? _counts(double cash) {
    if (!widget.countsByType) return null;
    final mobile = parseAmount(_mobile.text);
    final card = parseAmount(_card.text);
    return [
      SessionCount(
          tenderType: TenderType.cash,
          amount: cash,
          denominations: _byNote ? _cash.denominations : const []),
      if (mobile != null)
        SessionCount(tenderType: TenderType.mobileMoney, amount: mobile),
      if (card != null)
        SessionCount(tenderType: TenderType.card, amount: card),
    ];
  }

  Future<void> _close() async {
    final counted = _byNote
        ? (_cash.touched ? _cash.total : null)
        : parseAmount(_counted.text);
    if (counted == null) {
      showToast(context, context.l10n.sessionEnterCounted);
      return;
    }
    // A total that cannot be read must not pass for "not counted".
    for (final c in [_mobile, _card]) {
      final typed = c.text.trim();
      if (typed.isNotEmpty && parseAmount(typed) == null) {
        showToast(context, context.l10n.sessionEnterAmount);
        return;
      }
    }
    setState(() => _busy = true);
    final sessions = ref.read(sessionServiceProvider);
    if (widget.checksCounts) {
      final warnings = await sessions.checkCount(widget.sessionUid, counted,
          counts: _counts(counted));
      if (!mounted) return;
      if (warnings.isNotEmpty) {
        setState(() => _busy = false);
        if (!await confirmCount(context, warnings, widget.currency) ||
            !mounted) {
          return;
        }
        setState(() => _busy = true);
      }
    }
    try {
      final s = await sessions
          .close(widget.sessionUid, counted, counts: _counts(counted));
      ref.read(appControllerProvider.notifier).updateShift(s);
      setState(() {
        _busy = false;
        _closed = s;
      });
    } on ApiException catch (e) {
      setState(() => _busy = false);
      if (mounted) showToast(context, e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = _closed;
    final phone = MediaQuery.sizeOf(context).width < 480;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      insetPadding: phone
          ? const EdgeInsets.symmetric(horizontal: 12, vertical: 16)
          : const EdgeInsets.symmetric(horizontal: 40, vertical: 24),
      title: Text(s == null
          ? context.l10n.sessionCloseTitle
          : context.l10n.sessionClosedTitle),
      content: s == null
          ? _countForm(context)
          : SingleChildScrollView(child: _variance(s)),
      actions: s == null
          ? [
              TextButton(
                  onPressed: () => Navigator.pop(context),
                  child: Text(context.l10n.commonCancel)),
              OrbixButton(
                  label: context.l10n.sessionCloseTitle, busy: _busy, onPressed: _close),
            ]
          : [
              OrbixButton(
                  label: context.l10n.commonDone, onPressed: () => Navigator.pop(context)),
            ],
    );
  }

  Widget _countForm(BuildContext context) {
    final t = context.l10n;
    final wide = MediaQuery.sizeOf(context).width >= 720;
    return SizedBox(
      width: _byNote && wide ? 620 : 420,
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Flexible(
            child: SingleChildScrollView(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Text(
                      _byNote
                          ? t.sessionCountNotesPrompt
                          : t.sessionCountDrawerPrompt,
                      style: const TextStyle(color: AppColors.ink2)),
                  const SizedBox(height: 12),
                  if (_byNote)
                    _CashCountFields(
                        counter: _cash,
                        wide: wide,
                        onChanged: () => setState(() {}))
                  else
                    _money(t.sessionCountedCashLabel(widget.currency), _counted,
                        big: true),
                  if (widget.countsByType) ...[
                    const SizedBox(height: 14),
                    if (wide && _byNote)
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.end,
                        children: [
                          Expanded(
                              child: _money(
                                  t.sessionCountMobileLabel(widget.currency),
                                  _mobile)),
                          const SizedBox(width: 24),
                          Expanded(
                              child: _money(
                                  t.sessionCountCardLabel(widget.currency),
                                  _card)),
                        ],
                      )
                    else ...[
                      _money(t.sessionCountMobileLabel(widget.currency), _mobile),
                      const SizedBox(height: 10),
                      _money(t.sessionCountCardLabel(widget.currency), _card),
                    ],
                  ],
                ],
              ),
            ),
          ),
          // Outside the scroll, so the running total is always in view.
          if (_byNote) ...[
            const Divider(),
            Row(
              children: [
                Expanded(
                  child: Text(t.sessionCountCashTotal,
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                ),
                const SizedBox(width: 8),
                Flexible(
                  child: NumText(formatMoneyParts(_cash.total, widget.currency),
                      style: numStyle(size: 18, weight: FontWeight.w800)),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }

  Widget _money(String label, TextEditingController controller,
          {bool big = false}) =>
      OrbixField(
          label: label,
          controller: controller,
          autofocus: big,
          big: big,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          inputFormatters: [
            amountInputFormatter
          ]);

  /// The payment types other than cash, which has its own rows above them.
  Widget _otherCounts(PosSession s, {double? expectedCash}) {
    final others = [
      for (final c in s.counts)
        if (c.tenderType != TenderType.cash) c
    ];
    if (others.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 6),
      child: _CountList(counts: others, expectedCash: expectedCash),
    );
  }

  Widget _variance(PosSession s) {
    // POS-04 blind cash-up: a cashier who may not settle the till is not shown
    // what the drawer should have held, or by how much they were out. The same
    // when the server withheld the figures: hidden is not zero.
    final expected = s.expectedCashAmount;
    final variance = s.varianceAmount;
    if (!ref.read(appControllerProvider).can(Perms.sessionReconcile) ||
        expected == null ||
        variance == null) {
      return Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (s.countedCashAmount case final counted?)
            _vrow(context.l10n.sessionCounted, counted),
          _otherCounts(s),
          const SizedBox(height: 8),
          Text(context.l10n.sessionBlindClosedNote,
              style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
        ],
      );
    }
    final over = variance >= 0;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _vrow(context.l10n.sessionExpected, expected),
        if (s.countedCashAmount case final counted?)
            _vrow(context.l10n.sessionCounted, counted),
        Padding(
          padding: const EdgeInsets.only(top: 2, bottom: 2),
          child: Text(
              s.hasSafe
                  ? context.l10n.sessionExpectedFormulaSafe
                  : context.l10n.sessionExpectedFormula,
              style: const TextStyle(fontSize: 11, color: AppColors.ink3)),
        ),
        Container(
          margin: const EdgeInsets.only(top: 10),
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
          decoration: BoxDecoration(
            color: variance == 0
                ? AppColors.okSoft
                : (over ? AppColors.okSoft : AppColors.dangerSoft),
            borderRadius: AppRadii.brSm,
            border: Border.all(
                color: variance == 0 || over
                    ? const Color(0xFFBBF7D0)
                    : const Color(0xFFFECACA)),
          ),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Text(context.l10n.sessionVariance,
                  style: const TextStyle(fontWeight: FontWeight.w700)),
              const SizedBox(width: 8),
              Flexible(
                child: NumText(formatMoneyParts(variance, widget.currency),
                    style: numStyle(
                        size: 17,
                        weight: FontWeight.w800,
                        color: variance == 0 || over
                            ? AppColors.payD
                            : AppColors.danger)),
              ),
            ],
          ),
        ),
        _otherCounts(s, expectedCash: expected),
        const SizedBox(height: 6),
        Text(context.l10n.sessionReconcilePostsVariance,
            style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
      ],
    );
  }

  Widget _vrow(String label, double v) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Flexible(
                child: Text(label, style: const TextStyle(color: AppColors.ink2))),
            const SizedBox(width: 8),
            Flexible(
              child: NumText(formatMoneyParts(v, widget.currency),
                  style: numStyle(weight: FontWeight.w700)),
            ),
          ],
        ),
      );
}

// ============================================================ reconcile

class _ReconcileDialog extends ConsumerStatefulWidget {
  const _ReconcileDialog(
      {required this.sessionUid, required this.currency, this.shift});
  final String sessionUid;
  final String currency;

  /// The closed shift, as last read from the server.
  final PosSession? shift;
  @override
  ConsumerState<_ReconcileDialog> createState() => _ReconcileDialogState();
}

class _ReconcileDialogState extends ConsumerState<_ReconcileDialog> {
  final _reason = TextEditingController();
  bool _busy = false;
  String? _refusal;
  ZRead? _z;

  bool get _takesReason => widget.shift?.supportsCounts ?? false;
  bool get _needsReason => _takesReason && widget.shift!.needsVarianceReason;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  /// The server refuses a cashier who confirms their own shift, unless the
  /// company allows it. Its 403 would otherwise read "you have no permission",
  /// which is not the reason and does not say who can help.
  String _refusalOf(ApiException e) {
    final shift = widget.shift;
    final own = shift != null &&
        shift.cashierId.isNotEmpty &&
        shift.cashierId == ref.read(appControllerProvider).cashierId;
    if (_takesReason && own && e.isForbidden) {
      return context.l10n.sessionOwnShiftRefused;
    }
    return _serverSentence(e);
  }

  Future<void> _reconcile() async {
    final reason = _reason.text.trim();
    if (_takesReason &&
        (_needsReason || reason.isNotEmpty) &&
        reason.length < 3) {
      setState(() => _refusal = context.l10n.sessionVarianceReasonMissing);
      return;
    }
    setState(() {
      _busy = true;
      _refusal = null;
    });
    try {
      final z = await ref.read(sessionServiceProvider).reconcile(
          widget.sessionUid,
          varianceReason: reason.isEmpty ? null : reason);
      // Keep the shift in state so the Z-read stays reachable for a reprint
      // until the cashier explicitly finishes.
      await ref.read(appControllerProvider.notifier).refreshShift();
      if (!mounted) return;
      setState(() {
        _busy = false;
        _z = z;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _refusal = _refusalOf(e);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final z = _z;
    if (z != null) {
      // Same view, same renderer, same print path as a later reprint — so the
      // reprint cannot drift from what was shown here.
      return _ZReadSheet(
        zRead: z,
        onDone: () => ref.read(appControllerProvider.notifier).endShift(),
      );
    }
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.sessionReconcileDialogTitle),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 440),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(context.l10n.sessionReconcileBody),
              if (widget.shift?.countWarnings.isNotEmpty ?? false) ...[
                const SizedBox(height: 12),
                CountWarningBox(
                    warnings: widget.shift!.countWarnings,
                    currency: widget.currency,
                    note: context.l10n.countWarnReconcile),
              ],
              if (_takesReason) ...[
                if (widget.shift!.varianceAmount != null) ...[
                  const SizedBox(height: 12),
                  Text(
                      context.l10n.sessionReconcileDifference(formatMoneyParts(
                          widget.shift!.varianceAmount!, widget.currency)),
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                ],
                const SizedBox(height: 12),
                OrbixField(
                    label: _needsReason
                        ? context.l10n.sessionVarianceReasonRequired
                        : context.l10n.sessionVarianceReasonOptional,
                    controller: _reason,
                    autofocus: _needsReason,
                    inputFormatters: [LengthLimitingTextInputFormatter(255)]),
              ],
              if (_refusal != null) ...[
                const SizedBox(height: 12),
                _RefusalBox(_refusal!),
              ],
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
        OrbixButton(
            label: context.l10n.sessionReconcileButton,
            busy: _busy,
            onPressed: _reconcile),
      ],
    );
  }
}

/// ERP ADR-0068 D-4: closing a shift waits until its offline sales are on the
/// server, so the Z-report counts them. True when the close may go ahead;
/// otherwise the cashier is told why (plainly) and offered the sync.
Future<bool> checkShiftSynced(BuildContext context, WidgetRef ref, PosSession? shift) async {
  final ctrl = ref.read(offlineControllerProvider.notifier);
  if (!ctrl.shiftHasUnsynced(shift)) return true;
  final openedOffline = offlineShiftKeyOf(shift) != null;
  await showDialog<void>(
    context: context,
    builder: (dialogContext) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(dialogContext.l10n.sessionSyncBeforeClosingTitle),
      content: Text(openedOffline
          ? dialogContext.l10n.sessionOpenedOfflineBody
          : dialogContext.l10n.sessionUnsyncedSalesBody),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(dialogContext), child: Text(dialogContext.l10n.commonBack)),
        OrbixButton(
          label: dialogContext.l10n.sessionSyncNow,
          icon: Icons.cloud_upload_outlined,
          onPressed: () {
            Navigator.pop(dialogContext);
            ref.read(offlineControllerProvider.notifier).syncNow();
          },
        ),
      ],
    ),
  );
  return false;
}

/// Signing out while offline (or with offline sales still waiting) is allowed,
/// but the cashier is told what it means first: signing in needs the server.
Future<bool> confirmSignOutWhileOffline(BuildContext context, WidgetRef ref) async {
  final off = ref.read(offlineControllerProvider);
  if (!off.offline && off.waiting == 0 && off.ordersWaiting == 0) return true;
  final go = await showDialog<bool>(
    context: context,
    builder: (dialogContext) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(dialogContext.l10n.sessionSignOutQuestion),
      content: Text([
        if (off.offline)
          dialogContext.l10n.sessionSignOutOfflineBody(off.waiting)
        else if (off.waiting > 0)
          dialogContext.l10n.sessionSignOutWaitingBody(off.waiting),
        if (off.ordersWaiting > 0) dialogContext.l10n.restOffOrdersWaiting(off.ordersWaiting),
      ].join('\n\n')),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(dialogContext, false), child: Text(dialogContext.l10n.commonBack)),
        OrbixButton(
            label: dialogContext.l10n.sessionSignOut,
            onPressed: () => Navigator.pop(dialogContext, true)),
      ],
    ),
  );
  return go == true;
}
