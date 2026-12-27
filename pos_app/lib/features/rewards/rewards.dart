/// Points and vouchers at the till (ERP ADR-0086, second part). Both are money
/// the shop owes, so they need the server: offline nothing here is offered.
library;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/json.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/parties.dart';
import '../../models/rewards.dart';
import '../../offline/offline_controller.dart';
import '../../services/rewards_service.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/pending_money_store.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../receipt/receipt_text.dart' show tenderPrintName;
import '../restaurant/money_entry.dart';

/// The rewards of the customer with this id ('' = nobody named). Null offline,
/// on an older server, or when the server did not answer: the till then offers
/// neither, and an ordinary sale goes on.
final rewardsProvider =
    FutureProvider.autoDispose.family<Rewards?, String>((ref, customerId) async {
  final company = ref.watch(appControllerProvider.select((a) => a.context?.companyId));
  if (company == null || ref.watch(offlineControllerProvider.select((s) => s.offline))) {
    return null;
  }
  try {
    final r = await ref
        .read(rewardsServiceProvider)
        .rewards(company, customerId: customerId.isEmpty ? null : customerId);
    ref.read(rewardsSeenProvider).any = r?.any ?? false;
    return r;
  } catch (_) {
    return null;
  }
});

/// Whether the company was using points or vouchers when the till last asked,
/// so an offline till can say why it does not offer them.
class RewardsSeen {
  bool any = false;
}

final rewardsSeenProvider = Provider<RewardsSeen>((_) => RewardsSeen());

/// Who points may belong to: anyone but [counter], the shop's own walk-in
/// customer that every sale starts with. A named customer who pays cash is of
/// the walk-in KIND too, so the kind does not decide it.
String rewardsCustomerId(Customer? c, Customer? counter) =>
    c == null || c.id == counter?.id ? '' : c.id;

/// A voucher the customer pays with, checked with the server.
typedef PaidVoucher = ({String code, VoucherCheck check});

/// Scans or types a voucher code and looks it up. Null when backed out.
/// [taken]: codes already on this payment.
Future<PaidVoucher?> askVoucher(BuildContext context,
        {required String currency, Set<String> taken = const {}}) =>
    showDialog<PaidVoucher>(
        context: context, builder: (_) => _VoucherDialog(currency: currency, taken: taken));

class _VoucherDialog extends ConsumerStatefulWidget {
  const _VoucherDialog({required this.currency, required this.taken});
  final String currency;
  final Set<String> taken;
  @override
  ConsumerState<_VoucherDialog> createState() => _VoucherDialogState();
}

class _VoucherDialogState extends ConsumerState<_VoucherDialog> {
  final _code = TextEditingController();
  final _focus = FocusNode();
  bool _busy = false;
  String? _problem;

  @override
  void dispose() {
    _code.dispose();
    _focus.dispose();
    super.dispose();
  }

  Future<void> _check() async {
    final code = _code.text.trim().toUpperCase();
    if (_busy || code.isEmpty) return;
    final t = context.l10n;
    if (widget.taken.contains(code)) return _refuse(t.vchAlreadyUsed);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final v = await ref.read(rewardsServiceProvider).checkVoucher(code);
      if (!mounted) return;
      final problem = switch (v.status) {
        'EXPIRED' => t.vchExpired(formatDay(v.expiresOn)),
        'CANCELLED' => t.vchCancelled,
        _ when v.balance <= 0 => t.vchEmpty,
        _ when v.currency.isNotEmpty && v.currency != widget.currency =>
          t.vchOtherCurrency(v.currency),
        _ => null,
      };
      if (problem != null) return _refuse(problem);
      Navigator.pop<PaidVoucher>(context, (code: code, check: v));
    } on ApiException catch (e) {
      if (mounted) _refuse(e.isAmbiguous ? t.vchNoAnswer : e.message);
    }
  }

  void _refuse(String why) {
    setState(() {
      _busy = false;
      _problem = why;
    });
    _code.selection = TextSelection(baseOffset: 0, extentOffset: _code.text.length);
    _focus.requestFocus();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.vchPayTitle),
      content: SizedBox(
        width: 360,
        child: TextField(
          key: const Key('voucher-code'),
          controller: _code,
          focusNode: _focus,
          autofocus: true,
          textCapitalization: TextCapitalization.characters,
          autocorrect: false,
          enableSuggestions: false,
          inputFormatters: [LengthLimitingTextInputFormatter(64)],
          textInputAction: TextInputAction.done,
          onSubmitted: (_) => _check(),
          decoration: InputDecoration(
              labelText: t.vchCode, errorText: _problem, errorMaxLines: 4),
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
        OrbixButton(label: t.vchUse, busy: _busy, onPressed: _busy ? null : _check),
      ],
    );
  }
}

/// How many points to use on [due]. Null when backed out.
Future<int?> askPoints(BuildContext context,
        {required Rewards rewards, required double due, required String currency}) =>
    showDialog<int>(
        context: context,
        builder: (_) => _PointsDialog(rewards: rewards, due: due, currency: currency));

class _PointsDialog extends StatefulWidget {
  const _PointsDialog({required this.rewards, required this.due, required this.currency});
  final Rewards rewards;
  final double due;
  final String currency;
  @override
  State<_PointsDialog> createState() => _PointsDialogState();
}

class _PointsDialogState extends State<_PointsDialog> {
  late final int _most = widget.rewards.pointsFor(widget.due);
  late final _text = TextEditingController(text: '$_most');

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  int get _points => int.tryParse(_text.text.trim()) ?? 0;

  String? _problem(AppLocalizations t) {
    if (_points < 1) return t.ptsEnter;
    if (_points > _most) return t.ptsTooMany(_most, '$_most');
    if (_points < widget.rewards.minPointsToUse) {
      return t.ptsAtLeast(widget.rewards.minPointsToUse.round(),
          formatAmount(widget.rewards.minPointsToUse, decimals: 0));
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final r = widget.rewards;
    final problem = _problem(t);
    void done() {
      if (problem == null) Navigator.pop(context, _points);
    }

    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.ptsPayTitle),
      content: SizedBox(
        width: 360,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(t.ptsHas(r.points.round(), formatAmount(r.points, decimals: 0),
                  formatMoneyParts(r.points * r.pointValue, widget.currency))),
              const SizedBox(height: 12),
              TextField(
                key: const Key('points-to-use'),
                controller: _text,
                autofocus: true,
                keyboardType: TextInputType.number,
                inputFormatters: [
                  FilteringTextInputFormatter.digitsOnly,
                  LengthLimitingTextInputFormatter(9),
                ],
                decoration: InputDecoration(
                    labelText: t.ptsToUse,
                    errorText: _text.text.isEmpty ? null : problem,
                    errorMaxLines: 3),
                onChanged: (_) => setState(() {}),
                onSubmitted: (_) => done(),
              ),
              const SizedBox(height: 8),
              if (problem == null)
                Text(t.ptsWorth(formatMoneyParts(_points * r.pointValue, widget.currency)),
                    style: const TextStyle(fontWeight: FontWeight.w700)),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
        OrbixButton(label: t.ptsUse, onPressed: problem == null ? done : null),
      ],
    );
  }
}

/// Asks again for the voucher codes a sale kept on the till has lost on purpose.
/// Null when the cashier backs out.
Future<Map<String, dynamic>?> completeVoucherCodes(
    BuildContext context, Map<String, dynamic> body, String currency) async {
  final codes = <String>[];
  for (var n = vouchersLeftOut(body); n > 0; n--) {
    if (!context.mounted) return null;
    final v = await askVoucher(context, currency: currency, taken: codes.toSet());
    if (v == null) return null;
    codes.add(v.code);
  }
  return codes.isEmpty ? body : withVoucherCodes(body, codes);
}

// ---------------------------------------------------------------- selling one

/// Sells a gift voucher: not a sale and no VAT, just money the shop now owes.
Future<void> sellVoucher(BuildContext context, WidgetRef ref) async {
  if (!await resolvePendingMoney(context, ref, path: RewardsService.vouchersPath) ||
      !context.mounted) {
    return;
  }
  await showDialog<void>(
      context: context, barrierDismissible: false, builder: (_) => const _SellVoucherDialog());
}

class _SellVoucherDialog extends ConsumerStatefulWidget {
  const _SellVoucherDialog();
  @override
  ConsumerState<_SellVoucherDialog> createState() => _SellVoucherDialogState();
}

class _SellVoucherDialogState extends ConsumerState<_SellVoucherDialog>
    with MoneyFormMixin<_SellVoucherDialog> {
  final _amount = TextEditingController();
  final _reference = TextEditingController();
  TenderType _type = TenderType.cash;
  PendingMoney? _entry;

  String get _currency => ref.read(appControllerProvider).currency;

  Customer? get _customer {
    final c = ref.read(cartProvider).customer;
    return rewardsCustomerId(c, ref.read(appControllerProvider).defaultCustomer).isEmpty
        ? null
        : c;
  }

  @override
  void dispose() {
    _amount.dispose();
    _reference.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final t = context.l10n;
    final session = ref.read(appControllerProvider).shift;
    final amount = parseAmount(_amount.text) ?? 0;
    final reference = _reference.text.trim();
    if (!waiting) {
      if (ref.read(offlineControllerProvider).offline) return showToast(context, t.rwdOnlineOnly);
      if (session == null || !session.status.isOpen) return showToast(context, t.acctOpenShift);
      if (amount <= 0) return showToast(context, t.sessionEnterAmount);
      if (_type == TenderType.mobileMoney && reference.isEmpty) {
        return showToast(context, t.moneyMobileRefNeeded);
      }
    }
    final done = await submit(() => _entry = PendingMoney(
          kind: MoneyKind.voucher,
          key: entryKey,
          path: RewardsService.vouchersPath,
          body: {
            'sessionUid': session!.uid,
            'amount': amount,
            'tenderType': _type.wire,
            if (_type != TenderType.cash && reference.isNotEmpty) 'reference': reference,
            'customerId': ?_customer?.id,
          },
          what: _customer?.displayName ?? _type.labelIn(t),
          amount: amount,
          currency: _currency,
          startedAt: DateTime.now(),
        ));
    if (!done || !mounted) return;
    await handOverSoldVoucher(context, ref, _entry!, reply);
    if (mounted) Navigator.pop(context);
    ref.read(appControllerProvider.notifier).refreshShift();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final customer = _customer;
    return moneyDialog(
      title: t.vchSellTitle,
      action: t.vchSellAction,
      onSubmit: _save,
      fields: [
        Text(t.vchSellHint, style: const TextStyle(color: AppColors.ink2)),
        if (customer != null) ...[
          const SizedBox(height: 8),
          Text(t.vchFor(customer.displayName),
              style: const TextStyle(fontWeight: FontWeight.w600)),
        ],
        const SizedBox(height: 12),
        OrbixField(
            label: t.sessionAmountLabel(_currency),
            controller: _amount,
            autofocus: true,
            big: true,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            inputFormatters: [amountInputFormatter]),
        const SizedBox(height: 12),
        MoneyTenderField(value: _type, onChanged: (v) => setState(() => _type = v)),
        if (_type != TenderType.cash) ...[
          const SizedBox(height: 12),
          OrbixField(
              label: _type == TenderType.mobileMoney
                  ? t.moneyReference
                  : t.moneyReferenceOptional,
              controller: _reference,
              inputFormatters: [LengthLimitingTextInputFormatter(40)]),
        ],
      ],
    );
  }
}

/// Shows and prints the voucher [entry] sold. The entry stays on the till until
/// the code is printed or the cashier says it was given: sending it again
/// returns the same voucher with a new code, so a till that dies here never
/// leaves the customer without one, and never sells a second.
Future<void> handOverSoldVoucher(
    BuildContext context, WidgetRef ref, PendingMoney entry, dynamic reply) async {
  final store = ref.read(pendingMoneyStoreProvider);
  await showNewVoucher(
    context,
    ref,
    NewVoucher.fromJson(asMap(reply)),
    paidBy: TenderType.fromWire(asStr(entry.body['tenderType'])),
    onGiven: () => store.remove(entry.key),
  );
}

/// The code of a new voucher, shown this once. Prints at once; [onGiven] runs
/// when it is on paper, or when the cashier closes the window.
Future<void> showNewVoucher(BuildContext context, WidgetRef ref, NewVoucher voucher,
        {TenderType? paidBy, Future<void> Function()? onGiven}) =>
    showDialog<void>(
        context: context,
        barrierDismissible: false,
        builder: (_) => _NewVoucherDialog(voucher: voucher, paidBy: paidBy, onGiven: onGiven));

class _NewVoucherDialog extends ConsumerStatefulWidget {
  const _NewVoucherDialog({required this.voucher, this.paidBy, this.onGiven});
  final NewVoucher voucher;
  final TenderType? paidBy;
  final Future<void> Function()? onGiven;
  @override
  ConsumerState<_NewVoucherDialog> createState() => _NewVoucherDialogState();
}

class _NewVoucherDialogState extends ConsumerState<_NewVoucherDialog> {
  bool _printing = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _print());
  }

  Future<void> _print() async {
    if (_printing || !mounted) return;
    setState(() => _printing = true);
    final v = widget.voucher;
    final printed = await printMoneySlip(
      context,
      ref,
      title: (t) => t.prtVoucher,
      rows: (t) => [
        (t.prtVoucherCode, v.code),
        (t.prtVoucherAmount, formatMoneyParts(v.amount, v.currency)),
        (t.prtVoucherUntil, formatDay(v.expiresOn)),
        if (widget.paidBy != null) (t.prtVoucherPaidBy, tenderPrintName(widget.paidBy!, t)),
      ],
    );
    if (printed) await widget.onGiven?.call();
    if (mounted) setState(() => _printing = false);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final v = widget.voucher;
    return PopScope(
      canPop: false,
      child: AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(t.vchNewTitle),
        content: SizedBox(
          width: 380,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                      color: AppColors.brandSoft, borderRadius: AppRadii.brSm),
                  child: SelectableText(v.code,
                      key: const Key('voucher-new-code'),
                      textAlign: TextAlign.center,
                      style: const TextStyle(
                          fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: 1)),
                ),
                const SizedBox(height: 10),
                Text(formatMoneyParts(v.amount, v.currency),
                    textAlign: TextAlign.center,
                    style: numStyle(size: 18, weight: FontWeight.w700)),
                if ((v.expiresOn ?? '').isNotEmpty)
                  Text(t.vchValidUntil(formatDay(v.expiresOn)), textAlign: TextAlign.center),
                const SizedBox(height: 12),
                Text(t.vchShownOnce,
                    style: const TextStyle(
                        color: AppColors.warn, fontSize: 13, fontWeight: FontWeight.w600)),
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
              onPressed: _printing ? null : _print, child: Text(t.vchPrintAgain)),
          OrbixButton(
              label: t.vchGiven,
              busy: _printing,
              onPressed: _printing
                  ? null
                  : () async {
                      final nav = Navigator.of(context);
                      await widget.onGiven?.call();
                      nav.pop();
                    }),
        ],
      ),
    );
  }
}

/// A server day (`2027-12-26`) as the till prints dates; '' for none.
String formatDay(String? iso) {
  final p = (iso ?? '').split('T').first.split('-');
  return p.length == 3 ? '${p[2]}/${p[1]}/${p[0]}' : iso ?? '';
}
