import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/restaurant.dart';
import '../../services/restaurant_service.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/pending_money_store.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import '../payment/payment_sheet.dart' show kNoReference;
import 'money_entry.dart';

/// Tips (ERP ADR-0085 A-5): for the waiter, never part of the bill.

double tipTotal(List<TipEntry> tips) => tips.fold(0, (s, t) => s + t.amount);

/// The cash part of [tips]: it comes out of the change, or is collected on top.
double cashTips(List<TipEntry> tips) =>
    tipTotal([for (final t in tips) if (t.tenderType == TenderType.cash) t]);

/// A tip worth a second look: more than a quarter of the bill (a note keyed in
/// the wrong box), or an amount no coin makes up.
bool tipLooksOdd(double tip, double total, String currency) =>
    tip > total * .25 || (minorUnitsFor(currency) == 0 && tip % 50 != 0);

/// "Is that right?" for a large or odd tip. True to go on.
Future<bool> confirmTip(BuildContext context,
    {required double tip, required double total, required String currency}) async {
  if (!tipLooksOdd(tip, total, currency)) return true;
  final ok = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.tipCheckTitle),
      content: Text(context.l10n.tipCheckBody(
          formatMoneyParts(tip, currency), formatMoneyParts(total, currency))),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(context.l10n.tipCheckChange)),
        OrbixButton(
            label: context.l10n.tipCheckYes, onPressed: () => Navigator.pop(context, true)),
      ],
    ),
  );
  return ok ?? false;
}

/// The tip on a payment, per payment type. Null when backed out; an empty list
/// takes the tip off again.
Future<List<TipEntry>?> askTips(BuildContext context,
        {required double total,
        required String currency,
        List<TipEntry> initial = const []}) =>
    showDialog<List<TipEntry>>(
      context: context,
      builder: (_) => _TipsDialog(total: total, currency: currency, initial: initial),
    );

class _TipsDialog extends StatefulWidget {
  const _TipsDialog({required this.total, required this.currency, required this.initial});
  final double total;
  final String currency;
  final List<TipEntry> initial;
  @override
  State<_TipsDialog> createState() => _TipsDialogState();
}

class _TipsDialogState extends State<_TipsDialog> {
  final _amount = {for (final t in kTipTenders) t: TextEditingController()};
  final _refs = {
    for (final t in kTipTenders)
      if (t != TenderType.cash) t: TextEditingController(),
  };

  @override
  void initState() {
    super.initState();
    for (final t in widget.initial) {
      _amount[t.tenderType]?.text =
          groupAmount(t.amount.toStringAsFixed(t.amount % 1 == 0 ? 0 : 2));
      _refs[t.tenderType]?.text = t.reference ?? '';
    }
  }

  @override
  void dispose() {
    for (final c in [..._amount.values, ..._refs.values]) {
      c.dispose();
    }
    super.dispose();
  }

  double _of(TenderType t) => parseAmount(_amount[t]!.text) ?? 0;

  Future<void> _save() async {
    final tips = [
      for (final t in kTipTenders)
        if (_of(t) > 0)
          TipEntry(tenderType: t, amount: _of(t), reference: _refs[t]?.text.trim()),
    ];
    if (tips.any((t) =>
        t.tenderType == TenderType.mobileMoney && (t.reference ?? '').isEmpty)) {
      showToast(context, context.l10n.moneyMobileRefNeeded);
      return;
    }
    if (tips.isNotEmpty &&
        !await confirmTip(context,
            tip: tipTotal(tips), total: widget.total, currency: widget.currency)) {
      return;
    }
    if (mounted) Navigator.pop(context, tips);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.tipTitle),
      content: SizedBox(
        width: 380,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(t.tipHint, style: const TextStyle(color: AppColors.ink2)),
              for (final type in kTipTenders) ...[
                const SizedBox(height: 10),
                TextField(
                  key: ValueKey('tip-${type.wire}'),
                  controller: _amount[type],
                  autofocus: type == TenderType.cash,
                  textAlign: TextAlign.right,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  inputFormatters: [amountInputFormatter],
                  decoration: InputDecoration(
                      labelText: type.labelIn(t), prefixText: '${widget.currency} '),
                  onChanged: (_) => setState(() {}),
                ),
                if (type != TenderType.cash && _of(type) > 0) ...[
                  const SizedBox(height: 6),
                  TextField(
                    key: ValueKey('tip-ref-${type.wire}'),
                    controller: _refs[type],
                    inputFormatters: [LengthLimitingTextInputFormatter(80)],
                    decoration: InputDecoration(
                        labelText: type == TenderType.mobileMoney
                            ? t.moneyReference
                            : t.moneyReferenceOptional),
                  ),
                  if (type == TenderType.mobileMoney) _NoReferenceButton(_refs[type]!),
                ],
              ],
            ],
          ),
        ),
      ),
      actions: [
        if (widget.initial.isNotEmpty)
          TextButton(
              onPressed: () => Navigator.pop(context, const <TipEntry>[]),
              child: Text(t.tipNone)),
        TextButton(onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
        OrbixButton(label: t.commonSave, onPressed: _save),
      ],
    );
  }
}

// ---------------------------------------------------------------- a tip on a paid bill

/// Adds a tip to a bill that is already paid, while the shift is open.
Future<void> showPaidBillTips(
  BuildContext context,
  WidgetRef ref, {
  required RestaurantOrder order,
  required double total,
  required String sessionUid,
}) async {
  if (!await resolvePendingMoney(context, ref, path: RestaurantService.tipsPath(order.uid))) {
    return;
  }
  if (!context.mounted) return;
  List<RestaurantTip>? tips;
  try {
    tips = await ref.read(restaurantServiceProvider).listTips(order.uid);
  } on ApiException catch (e) {
    if (context.mounted) showToast(context, e.message);
    return;
  }
  if (!context.mounted) return;
  if (tips == null) {
    showToast(context, context.l10n.tipNotOffered);
    return;
  }
  await showDialog<void>(
    context: context,
    builder: (_) =>
        _PaidTipDialog(order: order, total: total, sessionUid: sessionUid, tips: tips!),
  );
}

class _PaidTipDialog extends ConsumerStatefulWidget {
  const _PaidTipDialog(
      {required this.order, required this.total, required this.sessionUid, required this.tips});
  final RestaurantOrder order;
  final double total;
  final String sessionUid;
  final List<RestaurantTip> tips;
  @override
  ConsumerState<_PaidTipDialog> createState() => _PaidTipDialogState();
}

class _PaidTipDialogState extends ConsumerState<_PaidTipDialog>
    with MoneyFormMixin<_PaidTipDialog> {
  late final List<RestaurantTip> _tips = [...widget.tips];
  final _amount = TextEditingController();
  final _reference = TextEditingController();
  TenderType _type = TenderType.cash;

  String get _currency => ref.read(appControllerProvider).currency;

  @override
  void dispose() {
    _amount.dispose();
    _reference.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final amount = parseAmount(_amount.text) ?? 0;
    if (!waiting) {
      if (amount <= 0) return showToast(context, context.l10n.sessionEnterAmount);
      if (_type == TenderType.mobileMoney && _reference.text.trim().isEmpty) {
        return showToast(context, context.l10n.moneyMobileRefNeeded);
      }
      if (!await confirmTip(context, tip: amount, total: widget.total, currency: _currency)) {
        return;
      }
      if (!mounted) return;
    }
    final done = await submit(() => PendingMoney(
          kind: MoneyKind.tip,
          key: entryKey,
          path: RestaurantService.tipsPath(widget.order.uid),
          body: {
            'sessionUid': widget.sessionUid,
            ...TipEntry(
                    tenderType: _type, amount: amount, reference: _reference.text.trim())
                .toJson(),
          },
          what: widget.order.orderNumber,
          amount: amount,
          currency: _currency,
          startedAt: DateTime.now(),
          knownUids: [for (final t in _tips) t.uid],
        ));
    if (!done || !mounted) return;
    Navigator.pop(context);
    showToast(
        context,
        context.l10n.tipRecorded(formatMoneyParts(amount, _currency), widget.order.waiterName),
        ok: true);
  }

  /// A tip keyed wrongly is taken off with a reason and a manager.
  Future<void> _void(RestaurantTip tip) async {
    final t = context.l10n;
    final reason = await askMoneyReason(context, title: t.tipVoidTitle, action: t.tipVoid);
    if (reason == null || !mounted) return;
    final auth = await voidAuthority(context, ref,
        detail: '${t.tipVoidTitle} ${formatMoneyParts(tip.amount, _currency)} — $reason');
    if (!auth.ok || !mounted) return;
    setState(() => busy = true);
    try {
      await ref
          .read(restaurantServiceProvider)
          .voidTip(tip.uid, reason: reason, authorisedByUid: auth.uid);
      if (mounted) setState(() => _tips.remove(tip));
    } on ApiException catch (e) {
      if (mounted) showToast(context, serverSentence(e));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return moneyDialog(
      title: t.tipForOrder(widget.order.orderNumber),
      action: t.sessionRecord,
      onSubmit: _save,
      fields: [
        Text(t.tipGoesTo(widget.order.waiterName),
            style: const TextStyle(color: AppColors.ink2)),
        for (final tip in _tips)
          Row(
            children: [
              Expanded(
                  child: Text(
                      '${tip.tenderType.labelIn(t)} · ${formatMoneyParts(tip.amount, _currency)}')),
              TextButton(onPressed: () => _void(tip), child: Text(t.tipVoid)),
            ],
          ),
        const SizedBox(height: 12),
        MoneyTenderField(value: _type, onChanged: (v) => setState(() => _type = v)),
        const SizedBox(height: 12),
        OrbixField(
            label: t.sessionAmountLabel(_currency),
            controller: _amount,
            autofocus: true,
            big: true,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            inputFormatters: [amountInputFormatter]),
        if (_type != TenderType.cash) ...[
          const SizedBox(height: 12),
          OrbixField(
              label: _type == TenderType.mobileMoney
                  ? t.moneyReference
                  : t.moneyReferenceOptional,
              controller: _reference,
              inputFormatters: [LengthLimitingTextInputFormatter(80)]),
          if (_type == TenderType.mobileMoney) _NoReferenceButton(_reference),
        ],
      ],
    );
  }
}

/// Fills a mobile money reference box with [kNoReference], for a customer who
/// has no number to give.
class _NoReferenceButton extends StatelessWidget {
  const _NoReferenceButton(this.reference);
  final TextEditingController reference;
  @override
  Widget build(BuildContext context) => Align(
        alignment: Alignment.centerRight,
        child: TextButton(
            key: const Key('tip-reference-none'),
            onPressed: () => reference.text = kNoReference,
            child: Text(context.l10n.payRefNotAvailable)),
      );
}

/// A short reason, for taking something back. Null when backed out.
Future<String?> askMoneyReason(BuildContext context,
    {required String title, required String action, String? hint}) {
  final reason = TextEditingController();
  return showDialog<String>(
    context: context,
    builder: (_) => StatefulBuilder(
      builder: (context, setState) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(title),
        content: SizedBox(
          width: 380,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (hint != null) ...[
                  Text(hint, style: const TextStyle(color: AppColors.ink2)),
                  const SizedBox(height: 10),
                ],
                TextField(
                  key: const ValueKey('money-reason'),
                  controller: reason,
                  autofocus: true,
                  maxLength: 255,
                  decoration: InputDecoration(labelText: context.l10n.restDlgReason),
                  onChanged: (_) => setState(() {}),
                ),
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(context.l10n.commonCancel)),
          OrbixButton(
              label: action,
              onPressed: reason.text.trim().length < 3
                  ? null
                  : () => Navigator.pop(context, reason.text.trim())),
        ],
      ),
    ),
  );
}

/// The authority that voids a sent item (ADR-0085 "void authority"): the
/// permission, or a manager at the till.
Future<({bool ok, String? uid})> voidAuthority(BuildContext context, WidgetRef ref,
        {required String detail, GatedAction action = GatedAction.restaurantVoid}) =>
    managerOrSelf(context, ref, action: action, detail: detail);

/// `ok` with no uid when the operator may do it alone; otherwise the manager
/// who approved it. Not ok when that was refused or backed out of.
Future<({bool ok, String? uid})> managerOrSelf(BuildContext context, WidgetRef ref,
    {required GatedAction action, required String detail}) async {
  final app = ref.read(appControllerProvider);
  if (app.can(stepUpRuleFor(action).permissionCode)) return (ok: true, uid: null);
  final approval = await showManagerApproval(context, ref, action: action, detail: detail);
  final uid = approval?.authoriserUid?.trim() ?? '';
  return uid.isEmpty ? (ok: false, uid: null) : (ok: true, uid: uid);
}

// ---------------------------------------------------------------- paying the waiters

/// Whether this server knows tips, for the cash menu. A weak line says no this
/// time and is asked again when the menu next opens.
final tipsOfferedProvider = FutureProvider.autoDispose.family<bool, String>((ref, session) async {
  try {
    return await ref.read(restaurantServiceProvider).tipBalances(session) != null;
  } catch (_) {
    return false;
  }
});

/// Hands a waiter their tips from the drawer.
Future<void> payWaiterTips(BuildContext context, WidgetRef ref, String sessionUid) async {
  if (!await resolvePendingMoney(context, ref,
      path: RestaurantService.tipPayoutPath(sessionUid))) {
    return;
  }
  List<TipBalance>? owed;
  try {
    owed = await ref.read(restaurantServiceProvider).tipBalances(sessionUid);
  } on ApiException catch (e) {
    if (context.mounted) showToast(context, e.message);
    return;
  }
  if (!context.mounted) return;
  final some = [
    for (final b in owed ?? const <TipBalance>[])
      if (b.unpaid > 0) b,
  ];
  if (some.isEmpty) {
    showToast(context, owed == null ? context.l10n.tipNotOffered : context.l10n.tipPayNone);
    return;
  }
  final done = await showDialog<({String name, double amount})>(
    context: context,
    builder: (_) => _TipPayoutDialog(sessionUid: sessionUid, owed: some),
  );
  if (done == null || !context.mounted) return;
  final paid = formatMoneyParts(done.amount, ref.read(appControllerProvider).currency);
  showToast(context, context.l10n.tipPaid(paid, done.name), ok: true);
  await printMoneySlip(context, ref,
      title: (t) => t.prtTipPayout,
      rows: (t) => [(t.prtTipWaiter, done.name), (t.prtMoneyAmount, paid)],
      signature: (t) => t.prtTipSignature);
}

class _TipPayoutDialog extends ConsumerStatefulWidget {
  const _TipPayoutDialog({required this.sessionUid, required this.owed});
  final String sessionUid;
  final List<TipBalance> owed;
  @override
  ConsumerState<_TipPayoutDialog> createState() => _TipPayoutDialogState();
}

class _TipPayoutDialogState extends ConsumerState<_TipPayoutDialog>
    with MoneyFormMixin<_TipPayoutDialog> {
  late TipBalance _who = widget.owed.first;
  final _amount = TextEditingController();

  String get _currency => ref.read(appControllerProvider).currency;

  void _fill() => _amount.text =
      groupAmount(_who.unpaid.toStringAsFixed(_who.unpaid % 1 == 0 ? 0 : 2));

  @override
  void initState() {
    super.initState();
    _fill();
  }

  @override
  void dispose() {
    _amount.dispose();
    super.dispose();
  }

  Future<void> _pay() async {
    final t = context.l10n;
    final amount = parseAmount(_amount.text) ?? 0;
    final who = _who;
    String? approver;
    if (!waiting) {
      if (amount <= 0) return showToast(context, t.sessionEnterAmount);
      if (amount > who.unpaid + 0.004) {
        return showToast(
            context, t.tipPayTooMuch(formatMoneyParts(who.unpaid, _currency)));
      }
      final auth = await managerOrSelf(context, ref,
          action: GatedAction.tipPayout,
          detail: t.tipPayDetail(formatMoneyParts(amount, _currency), who.waiterName));
      if (!auth.ok || !mounted) return;
      approver = auth.uid;
    }
    final done = await submit(() => PendingMoney(
          kind: MoneyKind.tipPayout,
          key: entryKey,
          path: RestaurantService.tipPayoutPath(widget.sessionUid),
          body: {
            'waiterUid': who.waiterUid,
            'amount': amount,
            'authorisedByUid': ?approver,
          },
          what: who.waiterName,
          amount: amount,
          currency: _currency,
          startedAt: DateTime.now(),
        ));
    if (done && mounted) Navigator.pop(context, (name: who.waiterName, amount: amount));
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return moneyDialog(
      title: t.tipPayTitle,
      action: t.tipPayAction,
      onSubmit: _pay,
      fields: [
        DropdownButtonFormField<TipBalance>(
          initialValue: _who,
          isExpanded: true,
          decoration: InputDecoration(labelText: t.tipPayWho),
          items: [
            for (final b in widget.owed)
              DropdownMenuItem(
                  value: b,
                  child: Text('${b.waiterName} · ${formatMoneyParts(b.unpaid, _currency)}',
                      overflow: TextOverflow.ellipsis)),
          ],
          onChanged: (v) => setState(() {
            _who = v ?? _who;
            _fill();
          }),
        ),
        const SizedBox(height: 12),
        OrbixField(
            label: t.sessionAmountLabel(_currency),
            controller: _amount,
            big: true,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            inputFormatters: [amountInputFormatter]),
        const SizedBox(height: 8),
        Text(t.tipPayHint, style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
      ],
    );
  }
}
