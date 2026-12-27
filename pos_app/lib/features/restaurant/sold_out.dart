import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/catalog.dart';
import '../../models/enums.dart';
import '../../models/restaurant_extras.dart';
import '../../state/app_controller.dart';
import '../../state/providers.dart';
import '../../state/sold_out_store.dart';
import '../../widgets/ui.dart';

/// The sold-out list at the till (ERP ADR-0085 A-1): the badges on the menu and
/// the product lists, the refusal messages, and marking an item.

String _left(double q) => formatAmount(q, decimals: q % 1 == 0 ? 0 : 2);

/// "Sold out" or "3 left" on a product. Nothing when it is not on the list.
class SoldOutBadge extends ConsumerWidget {
  const SoldOutBadge(this.productUid, {super.key, this.padding = EdgeInsets.zero});
  final String productUid;

  /// Around the badge, only when there is one.
  final EdgeInsets padding;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final mark = ref.watch(soldOutProvider.select((s) => s.of(productUid)));
    if (mark == null) return const SizedBox.shrink();
    return Padding(
      padding: padding,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
        decoration: BoxDecoration(
            color: mark.soldOut ? AppColors.danger : AppColors.warnSoft,
            borderRadius: AppRadii.brPill,
            border: Border.all(color: mark.soldOut ? AppColors.danger : const Color(0xFFFDE68A))),
        child: Text(
            mark.soldOut
                ? context.l10n.soldOutBadge
                : context.l10n.soldOutLeftBadge(_left(mark.remaining)),
            maxLines: 1,
            style: TextStyle(
                fontSize: 11,
                fontWeight: FontWeight.w700,
                color: mark.soldOut ? Colors.white : AppColors.warn)),
      ),
    );
  }
}

/// True when [p] is sold out and must not be added; the cashier is told. The
/// list is asked again at once, in case the kitchen has just put it back.
bool stoppedBySoldOut(BuildContext context, WidgetRef ref, Product p) {
  final mark = ref.read(soldOutProvider).of(p.uid);
  if (mark == null || !mark.soldOut) return false;
  showToast(context, context.l10n.soldOutRefused(p.name));
  unawaited(ref.read(soldOutProvider.notifier).refresh());
  return true;
}

/// The refusing rule on an order line: the till's own token, wherever the
/// answer carries it.
String? soldOutCodeOf(ApiException e) =>
    [e.errorCode, e.code, e.firstCode].where(isSoldOutRefusal).firstOrNull;

/// A sold-out refusal in the cashier's language, with how many are left as the
/// ERP counts now. Null when [e] is about something else.
Future<String?> soldOutMessage(WidgetRef ref, ApiException e,
    {required String productName, String? productUid}) async {
  final code = soldOutCodeOf(e);
  if (code == null) return null;
  final store = ref.read(soldOutProvider.notifier);
  await store.refresh();
  final t = L10n.ui;
  if (code == kSoldOut) return t.soldOutRefused(productName);
  final mark = ref.read(soldOutProvider).of(productUid);
  if (mark == null) return e.message;
  return mark.soldOut
      ? t.soldOutRefused(productName)
      : t.soldOutOnlyLeft(productName, _left(mark.remaining));
}

bool canMarkSoldOut(AppData app) =>
    app.can(Perms.restaurantKitchenManage) || app.can(Perms.restaurantSetupManage);

/// Today's list. Someone with the permission also marks items here.
Future<void> showSoldOutList(BuildContext context, WidgetRef ref) {
  unawaited(ref.read(soldOutProvider.notifier).refresh());
  return showDialog<void>(context: context, builder: (_) => const _SoldOutDialog());
}

class _SoldOutDialog extends ConsumerStatefulWidget {
  const _SoldOutDialog();
  @override
  ConsumerState<_SoldOutDialog> createState() => _SoldOutDialogState();
}

class _SoldOutDialogState extends ConsumerState<_SoldOutDialog> {
  final _search = TextEditingController();
  Timer? _debounce;
  List<Product> _found = const [];
  bool _busy = false;

  @override
  void dispose() {
    _debounce?.cancel();
    _search.dispose();
    super.dispose();
  }

  void _find(String q) {
    _debounce?.cancel();
    final s = q.trim();
    if (s.isEmpty) {
      setState(() => _found = const []);
      return;
    }
    _debounce = Timer(const Duration(milliseconds: 250), () async {
      final companyId = ref.read(appControllerProvider).context?.companyId;
      if (companyId == null) return;
      try {
        final hits =
            await ref.read(catalogServiceProvider).searchProducts(companyId, q: s, size: 30);
        if (mounted && _search.text.trim() == s) setState(() => _found = hits);
      } on ApiException catch (e) {
        if (mounted) showToast(context, e.message);
      }
    });
  }

  Future<void> _mark(String productUid, String name, SoldOutMark? now) async {
    final answer = await askSoldOutLimit(context, name: name, marked: now != null);
    if (answer == null || !mounted) return;
    await _save(productUid, answer.limit, name);
  }

  Future<void> _save(String productUid, double? limit, String name) async {
    setState(() => _busy = true);
    try {
      await ref.read(soldOutProvider.notifier).mark(productUid, limit);
      if (!mounted) return;
      _search.clear();
      setState(() => _found = const []);
      final t = context.l10n;
      showToast(
          context,
          limit == null
              ? t.soldOutBackOn(name)
              : limit == 0
                  ? t.soldOutMarked(name)
                  : t.soldOutLimited(name, _left(limit)),
          ok: true);
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final state = ref.watch(soldOutProvider);
    final manage = canMarkSoldOut(ref.watch(appControllerProvider));
    final marks = state.marks;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.soldOutTitle),
      content: SizedBox(
        width: 460,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (manage) ...[
                TextField(
                  key: const ValueKey('sold-out-search'),
                  controller: _search,
                  decoration: InputDecoration(
                      hintText: t.soldOutFind, prefixIcon: const Icon(Icons.search)),
                  onChanged: _find,
                ),
                for (final p in _found)
                  ListTile(
                    dense: true,
                    contentPadding: EdgeInsets.zero,
                    title: Text(p.name),
                    trailing: SoldOutBadge(p.uid),
                    onTap: _busy ? null : () => _mark(p.uid, p.name, state.of(p.uid)),
                  ),
                const Divider(),
              ],
              if (marks.isEmpty)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 10),
                  child: Text(t.soldOutNone, style: const TextStyle(color: AppColors.ink3)),
                ),
              for (final m in marks)
                ListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(m.productName,
                      style: const TextStyle(fontWeight: FontWeight.w600)),
                  subtitle: (m.markedByName ?? '').isEmpty
                      ? null
                      : Text(t.soldOutMarkedBy(m.markedByName!)),
                  leading: SoldOutBadge(m.productUid),
                  trailing: manage
                      ? TextButton(
                          onPressed: _busy ? null : () => _save(m.productUid, null, m.productName),
                          child: Text(t.soldOutAvailable))
                      : null,
                  onTap: manage && !_busy ? () => _mark(m.productUid, m.productName, m) : null,
                ),
              const SizedBox(height: 6),
              Text(t.soldOutTodayOnly,
                  style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
            ],
          ),
        ),
      ),
      actions: [
        OrbixButton(label: t.commonDone, onPressed: () => Navigator.pop(context)),
      ],
    );
  }
}

/// Sold out, only N left, or available again ([limit] null). Null = backed out.
Future<({double? limit})?> askSoldOutLimit(BuildContext context,
    {required String name, required bool marked}) {
  final left = TextEditingController();
  return showDialog<({double? limit})>(
    context: context,
    builder: (_) => StatefulBuilder(
      builder: (context, setState) {
        final t = context.l10n;
        final n = double.tryParse(left.text.trim()) ?? 0;
        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(name),
          content: SizedBox(
            width: 340,
            child: SingleChildScrollView(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  OrbixButton(
                      label: t.soldOutBadge,
                      icon: Icons.block,
                      kind: BtnKind.danger,
                      block: true,
                      onPressed: () => Navigator.pop(context, (limit: 0.0))),
                  const SizedBox(height: 14),
                  OrbixField(
                      label: t.soldOutHowManyLeft,
                      controller: left,
                      keyboardType: const TextInputType.numberWithOptions(decimal: true),
                      inputFormatters: [decimalInputFormatter],
                      onChanged: (_) => setState(() {})),
                  const SizedBox(height: 8),
                  OrbixButton(
                      label: t.soldOutSetLeft,
                      block: true,
                      onPressed: n > 0 ? () => Navigator.pop(context, (limit: n)) : null),
                  if (marked) ...[
                    const SizedBox(height: 14),
                    OrbixButton(
                        label: t.soldOutAvailable,
                        icon: Icons.check,
                        kind: BtnKind.ghost,
                        block: true,
                        onPressed: () => Navigator.pop(context, (limit: null))),
                  ],
                ],
              ),
            ),
          ),
          actions: [
            TextButton(
                onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
          ],
        );
      },
    ),
  );
}
