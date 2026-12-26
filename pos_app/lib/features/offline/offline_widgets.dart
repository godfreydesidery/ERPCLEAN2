import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/config/step_up_policy.dart';
import '../../l10n/l10n.dart';
import '../../offline/offline_controller.dart';
import '../../offline/offline_queue.dart';
import '../../offline/secret_cipher.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import 'sync_sheet.dart';

String _hm(DateTime? t) => t == null ? '—' : DateFormat('HH:mm').format(t.toLocal());

/// Switches the till offline, applying the rules of ERP ADR-0068 D-1, and
/// tells the cashier what happened. True when the till is now offline.
///
/// * Server truly unreachable — any signed-in cashier may switch.
/// * Server answering — a manager holding `POS.OFFLINE.SWITCH` approves with
///   their PASSWORD (the existing step-up dialog; never the 4-digit PIN).
/// * A till the admin has not allowed — never.
Future<bool> switchToOffline(BuildContext context, WidgetRef ref) async {
  final ctrl = ref.read(offlineControllerProvider.notifier);
  try {
    var decision = await ctrl.switchOffline();
    if (decision == OfflineSwitchDecision.needsManager) {
      if (!context.mounted) return false;
      final till = ctrl.currentTill;
      final approval = await showManagerApproval(context, ref,
          action: GatedAction.offlineSwitch,
          detail: context.l10n.offlineSwitchDetail(till?.name ?? ''));
      final uid = approval?.authoriserUid?.trim() ?? '';
      if (approval == null || uid.isEmpty) {
        if (context.mounted) showToast(context, context.l10n.offlineNotSwitched);
        return false;
      }
      decision = await ctrl.switchOffline(managerUid: uid);
    }
    if (!context.mounted) return decision == OfflineSwitchDecision.allowed;
    switch (decision) {
      case OfflineSwitchDecision.allowed:
        showToast(context,
            context.l10n.offlineSwitched,
            ok: true, duration: const Duration(seconds: 5));
        return true;
      case OfflineSwitchDecision.notAllowed:
        showToast(
            context,
            context.l10n.offlineTillNotAllowed,
            duration: const Duration(seconds: 5));
        return false;
      case OfflineSwitchDecision.needsManager:
        showToast(context, context.l10n.offlineNotSwitched);
        return false;
    }
  } on SecretCipherException catch (e) {
    if (context.mounted) showToast(context, e.message, duration: const Duration(seconds: 6));
    return false;
  } on OfflineSaleRefused catch (e) {
    if (context.mounted) showToast(context, e.message);
    return false;
  }
}

/// The always-visible connection strip (ADR-0068 D-1): a clear OFFLINE banner
/// while offline, the "no connection — switch to offline?" offer when the
/// server cannot be reached, and the count of offline sales still to sync.
class OfflineStatusStrip extends ConsumerWidget {
  const OfflineStatusStrip({super.key, this.padding = const EdgeInsets.fromLTRB(12, 8, 12, 0)});
  final EdgeInsets padding;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = ref.watch(offlineControllerProvider);
    final app = ref.watch(appControllerProvider);
    if (app.isKitchenOnly) return const SizedBox.shrink();

    Widget bar({
      required Color bg,
      required Color fg,
      required Color border,
      required IconData icon,
      required List<Widget> lines,
      List<Widget> actions = const [],
    }) =>
        Padding(
          padding: padding,
          child: Container(
            width: double.infinity,
            padding: const EdgeInsets.fromLTRB(12, 8, 8, 8),
            decoration: BoxDecoration(
              color: bg,
              borderRadius: AppRadii.brSm,
              border: Border.all(color: border, width: 1.5),
            ),
            child: Row(
              children: [
                Icon(icon, color: fg, size: 20),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    mainAxisSize: MainAxisSize.min,
                    children: lines,
                  ),
                ),
                ...actions,
              ],
            ),
          ),
        );

    TextStyle t(Color c, {bool bold = false, double size = 12.5}) =>
        TextStyle(color: c, fontSize: size, fontWeight: bold ? FontWeight.w800 : FontWeight.w600);

    final details = TextButton(
        onPressed: () => showOfflineSyncSheet(context),
        child: Text(context.l10n.offlineDetails));

    if (s.offline) {
      final cap = s.firstUnsyncedSoldAt?.add(kOfflineSellingLimit);
      final capSoon = cap != null && cap.difference(DateTime.now().toUtc()) < const Duration(hours: 3);
      return bar(
        bg: AppColors.dangerSoft,
        fg: AppColors.danger,
        border: const Color(0xFFFCA5A5),
        icon: Icons.cloud_off,
        lines: [
          Text(context.l10n.offlineBanner,
              style: t(AppColors.danger, bold: true, size: 13.5)),
          Text(
            context.l10n.offlineBannerDetail(s.waiting, _hm(s.pricesAsOf)),
            style: t(AppColors.danger),
          ),
          if (s.ordersWaiting > 0)
            Text(context.l10n.restOffOrdersWaiting(s.ordersWaiting),
                style: t(AppColors.danger)),
          if (capSoon)
            Text(context.l10n.offlineSellingStopsAt(_hm(cap)),
                style: t(AppColors.warn, bold: true)),
          if (s.offlineSession && !s.serverBack)
            Text(context.l10n.offlineSignedInOffline,
                style: t(AppColors.danger)),
          if (s.needsOnlineSignIn)
            Text(
              context.l10n.offlineServerBackSignIn(_hm(s.onlineBy)),
              style: t(AppColors.ok, bold: true),
            )
          else if (s.serverBack)
            Text(
              context.l10n.offlineServerBackReturn(_hm(s.onlineBy)),
              style: t(AppColors.ok, bold: true),
            ),
        ],
        actions: [
          if (s.needsOnlineSignIn)
            Padding(
              padding: const EdgeInsets.only(left: 6),
              child: OrbixButton(
                label: context.l10n.offlineSignInOnline,
                icon: Icons.login,
                onPressed: ref.watch(cartProvider).isEmpty
                    ? () => ref.read(offlineControllerProvider.notifier).requestOnlineSignIn()
                    : null,
              ),
            ),
          details,
        ],
      );
    }

    if (s.serverDown && !app.isWaiter) {
      return bar(
        bg: AppColors.warnSoft,
        fg: AppColors.warn,
        border: const Color(0xFFFDE68A),
        icon: Icons.wifi_off,
        lines: [
          Text(context.l10n.offlineNoConnection, style: t(AppColors.warn, bold: true, size: 13.5)),
          Text(
            s.tillAllowed
                ? context.l10n.offlineSwitchPrompt
                : context.l10n.offlineTillNotSetUp,
            style: t(AppColors.warn),
          ),
        ],
        actions: [
          if (s.tillAllowed && app.phase == AppPhase.register)
            Padding(
              padding: const EdgeInsets.only(left: 6),
              child: OrbixButton(
                label: context.l10n.offlineSwitchToOffline,
                icon: Icons.cloud_off,
                onPressed: () => switchToOffline(context, ref),
              ),
            ),
        ],
      );
    }

    if (s.waiting > 0 ||
        s.held.isNotEmpty ||
        s.ordersWaiting > 0 ||
        s.refusedOrders.isNotEmpty ||
        s.orderNotes.isNotEmpty ||
        !s.queueReadable) {
      final msg = !s.queueReadable
          ? context.l10n.offlineCannotOpen
          : s.syncing && s.waiting > 0
              ? context.l10n.offlineSending(s.waiting)
              : s.waiting > 0
                  ? (s.lastSyncError == null
                      ? context.l10n.offlineWaiting(s.waiting)
                      : context.l10n.offlineWaitingError(s.waiting, s.lastSyncError!))
                  : s.refusedOrders.isNotEmpty
                      ? context.l10n.restOffRefusedCount(s.refusedOrders.length)
                      : s.held.isNotEmpty
                          ? context.l10n.offlineHeld(s.held.length)
                          : s.ordersWaiting == 0
                          ? context.l10n.restOffNotesCount(s.orderNotes.length)
                          : [
                              context.l10n.restOffOrdersWaiting(s.ordersWaiting),
                              ?s.lastSyncError,
                            ].join(' — ');
      return bar(
        bg: AppColors.brandSoft,
        fg: AppColors.brandD,
        border: const Color(0xFFBFDBFE),
        icon: s.syncing ? Icons.sync : Icons.cloud_upload_outlined,
        lines: [Text(msg, style: t(AppColors.brandD))],
        actions: [details],
      );
    }
    return const SizedBox.shrink();
  }
}
