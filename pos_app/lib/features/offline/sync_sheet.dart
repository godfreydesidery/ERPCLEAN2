import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../offline/offline_controller.dart';
import '../../offline/offline_models.dart';
import '../../offline/offline_providers.dart';
import '../../offline/offline_queue.dart';
import '../../state/app_controller.dart';
import '../../widgets/ui.dart';
import 'offline_widgets.dart';

/// The offline-sales screen (ADR-0068 D-5): how many sales wait, when the till
/// last synced, the sales the server held for a manager, and the switch.
Future<void> showOfflineSyncSheet(BuildContext context) =>
    showDialog(context: context, builder: (_) => const _SyncSheet());

class _SyncSheet extends ConsumerStatefulWidget {
  const _SyncSheet();
  @override
  ConsumerState<_SyncSheet> createState() => _SyncSheetState();
}

class _SyncSheetState extends ConsumerState<_SyncSheet> {
  bool _checking = false;

  static String _when(DateTime? t) =>
      t == null ? '—' : DateFormat('dd MMM, HH:mm').format(t.toLocal());

  Future<void> _sync() async {
    final err = await ref.read(offlineControllerProvider.notifier).syncNow();
    if (!mounted) return;
    final s = ref.read(offlineControllerProvider);
    showToast(
        context,
        err ??
            (s.waiting == 0
                ? context.l10n.syncAllOnServer
                : context.l10n.syncStillWaiting(s.waiting)),
        ok: err == null && s.waiting == 0);
  }

  Future<void> _check() async {
    setState(() => _checking = true);
    final ok = await ref.read(offlineControllerProvider.notifier).probe();
    if (!mounted) return;
    setState(() => _checking = false);
    showToast(context, ok ? context.l10n.syncServerAnswers : context.l10n.syncStillNoAnswer, ok: ok);
  }

  @override
  Widget build(BuildContext context) {
    final s = ref.watch(offlineControllerProvider);
    final app = ref.watch(appControllerProvider);
    final queue = ref.read(offlineQueueProvider);
    final ctrl = ref.read(offlineControllerProvider.notifier);
    final cap = s.firstUnsyncedSoldAt?.add(kOfflineSellingLimit);

    Widget row(String label, String value, {Color? color}) => Padding(
          padding: const EdgeInsets.symmetric(vertical: 3),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(
                  width: 150,
                  child: Text(label, style: const TextStyle(color: AppColors.ink2, fontSize: 13))),
              Expanded(
                child: Text(value,
                    style: TextStyle(
                        fontWeight: FontWeight.w600, fontSize: 13, color: color ?? AppColors.ink)),
              ),
            ],
          ),
        );

    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Row(children: [
        Icon(s.offline ? Icons.cloud_off : Icons.cloud_done_outlined,
            color: s.offline ? AppColors.danger : AppColors.ok),
        const SizedBox(width: 10),
        Text(context.l10n.syncTitle),
      ]),
      content: SizedBox(
        width: 460,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              row(
                  context.l10n.syncTillIs,
                  s.offline
                      ? (s.reason == OfflineReason.manual
                          ? context.l10n.syncOfflineSinceManual(_when(s.startedAt))
                          : context.l10n.syncOfflineSinceNoConnection(_when(s.startedAt)))
                      : context.l10n.syncOnline,
                  color: s.offline ? AppColors.danger : AppColors.ok),
              row(
                  context.l10n.syncWaitingToSync,
                  s.ordersWaiting == 0
                      ? '${s.waiting}'
                      : '${s.waiting} · ${context.l10n.restOffOrdersWaiting(s.ordersWaiting)}'),
              if (cap != null)
                row(context.l10n.syncSellingStops, _when(cap),
                    color: cap.difference(DateTime.now().toUtc()) < const Duration(hours: 3)
                        ? AppColors.danger
                        : null),
              row(context.l10n.syncLastSync, _when(s.lastSyncAt)),
              if (s.lastSyncError != null)
                row(context.l10n.syncLastProblem, s.lastSyncError!, color: AppColors.danger),
              row(context.l10n.syncPricesAsOf, _when(s.pricesAsOf)),
              row(context.l10n.syncOfflineSelling,
                  s.tillAllowed ? context.l10n.syncAllowedOnTill : context.l10n.syncNotAllowedOnTill),
              row(context.l10n.syncStoredWith, queue.cipherName),
              if (!s.queueReadable)
                row(context.l10n.syncStoredSales,
                    context.l10n.syncCannotOpen,
                    color: AppColors.danger),
              if (s.refusedOrders.isNotEmpty) ...[
                const SizedBox(height: 12),
                SectionLabel(context.l10n.restOffRefusedTitle),
                Text(
                  context.l10n.restOffRefusedExplain,
                  style: const TextStyle(color: AppColors.ink2, fontSize: 12),
                ),
                const SizedBox(height: 6),
                for (final o in s.refusedOrders)
                  Container(
                    margin: const EdgeInsets.only(bottom: 6),
                    padding: const EdgeInsets.fromLTRB(10, 8, 4, 8),
                    decoration: BoxDecoration(
                      color: AppColors.dangerSoft,
                      borderRadius: AppRadii.brSm,
                      border: Border.all(color: const Color(0xFFFECACA)),
                    ),
                    child: Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                  [
                                    o.number,
                                    if ((o.tableName ?? '').isNotEmpty) o.tableName!,
                                    if (o.waiterName.isNotEmpty) o.waiterName,
                                    _when(o.openedAt),
                                  ].join(' · '),
                                  style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5)),
                              for (final l in o.lines)
                                Text(
                                    '${formatAmount(l.quantity, decimals: l.quantity % 1 == 0 ? 0 : 2)}'
                                    ' × ${l.productName}',
                                    style: const TextStyle(color: AppColors.ink2, fontSize: 12)),
                              Text(o.refusal ?? '',
                                  style: const TextStyle(color: AppColors.danger, fontSize: 12)),
                            ],
                          ),
                        ),
                        // One with its payment still waiting goes again with it.
                        if (!o.paid)
                          IconButton(
                            key: ValueKey('refused-order-${o.offlineNumber}'),
                            tooltip: context.l10n.syncDismiss,
                            onPressed: () => ctrl.dismissRefusedOrder(o.clientKey),
                            icon: const Icon(Icons.close, size: 16),
                          ),
                      ],
                    ),
                  ),
              ],
              if (s.orderNotes.isNotEmpty) ...[
                const SizedBox(height: 12),
                SectionLabel(context.l10n.restOffNotesTitle),
                Text(
                  context.l10n.restOffNotesExplain,
                  style: const TextStyle(color: AppColors.ink2, fontSize: 12),
                ),
                const SizedBox(height: 6),
                for (final n in s.orderNotes)
                  Container(
                    margin: const EdgeInsets.only(bottom: 6),
                    padding: const EdgeInsets.fromLTRB(10, 8, 4, 8),
                    decoration: BoxDecoration(
                      color: AppColors.warnSoft,
                      borderRadius: AppRadii.brSm,
                      border: Border.all(color: const Color(0xFFFDE68A)),
                    ),
                    child: Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                  [
                                    n.number,
                                    if ((n.tableName ?? '').isNotEmpty) n.tableName!,
                                    if (n.waiterName.isNotEmpty) n.waiterName,
                                    _when(n.at),
                                  ].join(' · '),
                                  style:
                                      const TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5)),
                              Text(n.message, style: const TextStyle(fontSize: 12)),
                            ],
                          ),
                        ),
                        IconButton(
                          key: ValueKey('order-note-${n.number}'),
                          tooltip: context.l10n.syncDismiss,
                          onPressed: () => ctrl.dismissOrderNote(n),
                          icon: const Icon(Icons.close, size: 16),
                        ),
                      ],
                    ),
                  ),
              ],
              if (s.held.isNotEmpty) ...[
                const SizedBox(height: 12),
                SectionLabel(context.l10n.syncHeldForManager),
                Text(
                  context.l10n.syncHeldExplain,
                  style: const TextStyle(color: AppColors.ink2, fontSize: 12),
                ),
                const SizedBox(height: 6),
                for (final h in s.held)
                  Container(
                    margin: const EdgeInsets.only(bottom: 6),
                    padding: const EdgeInsets.fromLTRB(10, 8, 4, 8),
                    decoration: BoxDecoration(
                      color: AppColors.warnSoft,
                      borderRadius: AppRadii.brSm,
                      border: Border.all(color: const Color(0xFFFDE68A)),
                    ),
                    child: Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                  '${h.offlineNumber} · ${formatMoneyParts(h.grossTotal, h.currency)}'
                                  ' · ${_when(h.soldAt)}',
                                  style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5)),
                              Text(h.message,
                                  style: const TextStyle(color: AppColors.warn, fontSize: 12)),
                            ],
                          ),
                        ),
                        IconButton(
                          tooltip: context.l10n.syncDismiss,
                          onPressed: () => ctrl.dismissHeld(h.offlineNumber),
                          icon: const Icon(Icons.close, size: 16),
                        ),
                      ],
                    ),
                  ),
              ],
            ],
          ),
        ),
      ),
      actions: [
        if (s.offline)
          TextButton.icon(
            onPressed: _checking ? null : _check,
            icon: const Icon(Icons.wifi_find, size: 18),
            label: Text(context.l10n.syncCheckConnection),
          ),
        if (s.offline && s.serverBack)
          TextButton.icon(
            onPressed: () => ctrl.returnOnline(),
            icon: const Icon(Icons.cloud_done_outlined, size: 18),
            label: Text(context.l10n.syncBackOnlineNow),
          ),
        if (!s.offline && s.tillAllowed && app.phase == AppPhase.register && !app.isWaiter)
          TextButton.icon(
            onPressed: () async {
              final ok = await switchToOffline(context, ref);
              if (ok && context.mounted) Navigator.pop(context);
            },
            icon: const Icon(Icons.cloud_off, size: 18),
            label: Text(context.l10n.syncGoOffline),
          ),
        if (!s.offline)
          TextButton.icon(
            onPressed: s.refreshing ? null : () => ctrl.refreshCatalog(),
            icon: const Icon(Icons.refresh, size: 18),
            label: Text(s.refreshing ? context.l10n.syncRefreshingPrices : context.l10n.syncRefreshPrices),
          ),
        if (!s.offline)
          OrbixButton(
            label: s.syncing ? context.l10n.syncSyncing : context.l10n.syncSyncNow,
            icon: Icons.cloud_upload_outlined,
            busy: s.syncing,
            onPressed: s.syncing ? null : _sync,
          ),
        OrbixButton(label: context.l10n.commonClose, kind: BtnKind.ghost, onPressed: () => Navigator.pop(context)),
      ],
    );
  }
}
