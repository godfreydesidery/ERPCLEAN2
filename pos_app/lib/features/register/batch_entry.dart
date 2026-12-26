import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/stock_batch.dart';
import '../../offline/offline_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import 'offer_widgets.dart';

// ERP ADR-0083: the batch a basket line is sold from. Inert for a product with
// no batches, offline, and when the company does not let the cashier choose.

/// The batches of one product; null offline or when the server cannot say.
final batchChoicesProvider =
    FutureProvider.autoDispose.family<BatchChoices?, String>((ref, productUid) async {
  if (ref.watch(offlineControllerProvider.select((s) => s.offline))) return null;
  try {
    return await ref.read(catalogServiceProvider).batchChoices(productUid);
  } catch (_) {
    return null;
  }
});

String _qty(double q) => formatAmount(q, decimals: q % 1 == 0 ? 0 : 3);

/// The batch and expiry of a basket line, under the line. Tapping it opens the
/// batches. A line sold by amount shows its batch but cannot pick one: the
/// server works out its quantity.
class BatchBar extends ConsumerWidget {
  const BatchBar(this.line, {super.key, this.padding = EdgeInsets.zero, this.color});
  final CartLine line;
  final EdgeInsets padding;
  final Color? color;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    if (line.voided || !line.product.batchTracked) return const SizedBox.shrink();
    if (ref.watch(offlineControllerProvider.select((s) => s.offline))) {
      return const SizedBox.shrink();
    }
    final choices = ref.watch(batchChoicesProvider(line.product.uid)).value;
    final picked = line.batch;
    // A batch picked before choosing was switched off can still be cleared.
    if (picked == null && !(choices?.allowChoice ?? false)) return const SizedBox.shrink();
    final t = context.l10n;
    final need = line.baseQuantity;
    final fresh = picked == null ? null : choices?.find(picked.lotNumber);
    final used = picked != null
        ? [fresh ?? picked]
        : (choices?.automatic(need) ?? const <StockBatch>[]);
    final short = picked != null && choices != null && (fresh?.qty ?? 0) + 0.000001 < need;
    final parts = <String>[
      if (used.isEmpty)
        t.batchNone
      else ...[
        t.batchNumber(used.first.lotNumber),
        if (batchDate(used.first.expiryDate) case final d?) t.batchExpires(d),
        if (used.length > 1) '+${used.length - 1}',
      ],
    ];
    final canPick = line.saleAmount == null || picked != null;
    return Material(
      color: color ?? Colors.transparent,
      child: InkWell(
        key: Key('batch-bar-${line.localId}'),
        onTap: canPick ? () => pickLineBatch(context, ref, line.localId) : null,
        child: Container(
          constraints: const BoxConstraints(minHeight: 36),
          padding: padding,
          child: Row(
            children: [
              const Icon(Icons.inventory_2_outlined, size: 14, color: AppColors.ink3),
              const SizedBox(width: 6),
              Flexible(
                child: Text(parts.join('  ·  '),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        fontSize: 12,
                        fontWeight: picked == null ? FontWeight.w400 : FontWeight.w700,
                        color: AppColors.ink2)),
              ),
              if (short)
                _Mark(t.batchNotEnough, danger: true)
              else if (used.any((b) => b.expired))
                _Mark(t.batchExpired, danger: true)
              else if (used.any((b) => b.nearExpiry))
                _Mark(t.batchExpiresSoon),
              if (canPick) const Icon(Icons.arrow_drop_down, size: 18, color: AppColors.ink3),
            ],
          ),
        ),
      ),
    );
  }
}

/// A basket row with its offer and [BatchBar] under it; just the row without
/// either.
class BatchLine extends StatelessWidget {
  const BatchLine(
      {super.key,
      required this.line,
      required this.child,
      this.padding = EdgeInsets.zero,
      this.color});
  final CartLine line;
  final Widget child;
  final EdgeInsets padding;
  final Color? color;

  @override
  Widget build(BuildContext context) => line.product.batchTracked || OfferNote.shownFor(line)
      ? Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            child,
            OfferNote(line, padding: padding, color: color),
            BatchBar(line, padding: padding, color: color),
          ],
        )
      : child;
}

class _Mark extends StatelessWidget {
  const _Mark(this.text, {this.danger = false});
  final String text;
  final bool danger;

  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(left: 6),
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
        decoration: BoxDecoration(
          color: danger ? AppColors.dangerSoft : AppColors.warnSoft,
          borderRadius: AppRadii.brPill,
        ),
        child: Text(text,
            style: TextStyle(
                fontSize: 10.5,
                fontWeight: FontWeight.w700,
                color: danger ? AppColors.danger : AppColors.warn)),
      );
}

CartLine? _find(WidgetRef ref, String lineId) {
  for (final l in ref.read(cartProvider).activeLines) {
    if (l.localId == lineId) return l;
  }
  return null;
}

/// A second tap while the batches are being read must not open two lists.
bool _picking = false;

/// Opens the batches of [lineId] and applies the cashier's pick.
Future<void> pickLineBatch(BuildContext context, WidgetRef ref, String lineId) async {
  final line = _find(ref, lineId);
  if (line == null || _picking) return;
  final ctrl = ref.read(cartProvider.notifier);
  ctrl.select(lineId);
  _picking = true;
  final BatchChoices? choices;
  try {
    // Read again: another till may have sold from these batches.
    choices = await ref.refresh(batchChoicesProvider(line.product.uid).future);
  } finally {
    _picking = false;
  }
  if (!context.mounted) return;
  final result = await showDialog<({StockBatch? batch})>(
    context: context,
    builder: (_) => BatchDialog(
      productName: line.product.name,
      unitName: line.product.baseUnitName ?? line.unit.name,
      needed: line.baseQuantity,
      choices: choices ?? const BatchChoices(),
      current: line.batch?.lotNumber,
    ),
  );
  if (result != null) ctrl.setBatch(lineId, result.batch);
}

/// The batches of a product in the server's order. The first row leaves the
/// choice to the server.
class BatchDialog extends StatelessWidget {
  const BatchDialog({
    super.key,
    required this.productName,
    required this.unitName,
    required this.needed,
    required this.choices,
    this.current,
  });

  final String productName;
  final String unitName;

  /// Base units on the line.
  final double needed;
  final BatchChoices choices;

  /// The lot already picked, null when automatic.
  final String? current;

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      insetPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      title: Text(t.batchTitle),
      content: SizedBox(
        width: 400,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('$productName  ·  ${_qty(needed)} $unitName',
                  style: const TextStyle(color: AppColors.ink2)),
              const SizedBox(height: 8),
              _row(context,
                  key: const Key('batch-auto'),
                  selected: current == null,
                  title: t.batchAutomatic,
                  subtitle: t.batchAutomaticHint,
                  onTap: () => Navigator.pop(context, (batch: null))),
              if (choices.allowChoice)
                for (final b in choices.batches) _batch(context, b),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
      ],
    );
  }

  Widget _batch(BuildContext context, StockBatch b) {
    final t = context.l10n;
    final date = batchDate(b.expiryDate);
    final enough = b.qty + 0.000001 >= needed;
    return _row(context,
        key: Key('batch-${b.lotNumber}'),
        selected: current == b.lotNumber,
        title: b.lotNumber,
        subtitle: [
          if (date != null) t.batchExpires(date),
          '${_qty(b.qty)} $unitName',
          if (!enough) t.batchNotEnough,
        ].join('  ·  '),
        mark: b.expired
            ? _Mark(t.batchExpired, danger: true)
            : b.nearExpiry
                ? _Mark(t.batchExpiresSoon)
                : null,
        onTap: enough ? () => Navigator.pop(context, (batch: b)) : null);
  }

  Widget _row(BuildContext context,
          {required Key key,
          required bool selected,
          required String title,
          required String subtitle,
          Widget? mark,
          VoidCallback? onTap}) =>
      InkWell(
        key: key,
        onTap: onTap,
        borderRadius: AppRadii.brSm,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 4),
          child: Row(
            children: [
              Icon(selected ? Icons.radio_button_checked : Icons.radio_button_off,
                  size: 20,
                  color: selected
                      ? AppColors.brand
                      : onTap == null
                          ? AppColors.line2
                          : AppColors.ink3),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(title,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                            fontWeight: FontWeight.w600,
                            color: onTap == null ? AppColors.ink3 : AppColors.ink)),
                    Text(subtitle, style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
                  ],
                ),
              ),
              ?mark,
            ],
          ),
        ),
      );
}

/// The server's tokens for a sale refused over an expired batch (ERP ADR-0083).
const String kExpiredStockApprovalRequired = 'EXPIRED_STOCK_APPROVAL_REQUIRED';
const String kExpiredStockBlocked = 'EXPIRED_STOCK_BLOCKED';

/// Whether a refusal is about an expired batch.
bool isExpiredRefusal(String? errorCode) =>
    errorCode == kExpiredStockApprovalRequired || errorCode == kExpiredStockBlocked;

/// The basket lines a manager would have to approve after the server refused an
/// expired batch. Empty when none can be approved: no such item in the basket,
/// or the company blocks expired stock.
Future<List<CartLine>> linesNeedingExpiredApproval(WidgetRef ref, String message) async {
  final catalog = ref.read(catalogServiceProvider);
  final tracked = [
    for (final l in ref.read(cartProvider).activeLines)
      if (l.product.batchTracked) l
  ];
  final byProduct = <String, List<CartLine>>{};
  for (final l in tracked) {
    byProduct.putIfAbsent(l.product.uid, () => []).add(l);
  }
  final answers = await Future.wait([
    for (final uid in byProduct.keys)
      () async {
        try {
          return (uid, await catalog.batchChoices(uid).timeout(const Duration(seconds: 10)));
        } catch (_) {
          return (uid, null);
        }
      }()
  ]);
  if (answers.any((a) => a.$2?.blocksExpired ?? false)) return const [];

  final expired = <CartLine>{};
  for (final (uid, choices) in answers) {
    if (choices == null) continue;
    var free = choices.inDateQty;
    final automatic = <CartLine>[];
    for (final l in byProduct[uid]!) {
      final picked = l.batch == null ? null : choices.find(l.batch!.lotNumber);
      if (l.batch == null) {
        automatic.add(l);
      } else if (picked?.expired ?? false) {
        expired.add(l);
      } else {
        free -= l.baseQuantity;
      }
    }
    final wanted = automatic.fold(0.0, (s, l) => s + l.baseQuantity);
    if (wanted > free + 0.000001 && choices.batches.any((b) => b.expired && b.qty > 0)) {
      expired.addAll(automatic);
    }
  }
  if (expired.isEmpty) {
    // The stock moved, or could not be read: go by the item the server named.
    final said = message.toLowerCase();
    expired.addAll(tracked.where((l) => said.contains(l.product.name.toLowerCase())));
  }
  return [
    for (final l in tracked)
      if (expired.isEmpty || expired.contains(l)) l
  ];
}

/// Asks a manager to approve selling [lines] from an expired batch and stamps
/// the approval on them. False when nobody approved.
Future<bool> approveExpiredLines(BuildContext context, WidgetRef ref, List<CartLine> lines,
    {required String correlationId}) async {
  final names = lines.map((l) => l.product.name).toSet().toList();
  final ctrl = ref.read(cartProvider.notifier);
  final approval = await showManagerApproval(context, ref,
      action: GatedAction.expiredStock,
      detail: [...names.take(3), if (names.length > 3) '+${names.length - 3}'].join(', '),
      correlationId: correlationId);
  if (approval == null || !context.mounted) return false;
  final uid = approval.authoriserUid?.trim() ?? '';
  if (uid.isEmpty) {
    showToast(context, context.l10n.payApprovalNotApplied);
    return false;
  }
  for (final l in lines) {
    ctrl.setExpiredAuthorisation(l.localId, uid);
  }
  showToast(context, context.l10n.payApprovedBy(approval.approverLabel), ok: true);
  return true;
}
