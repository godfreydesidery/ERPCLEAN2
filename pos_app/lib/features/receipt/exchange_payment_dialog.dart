import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/enums.dart';
import '../../models/sale.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../widgets/ui.dart';
import '../payment/payment_sheet.dart'
    show askTenderReference, tenderReferenceRequired, withTenderReference;
import '../payment/pending_sale_recovery.dart';
import '../register/offer_widgets.dart';

/// What the customer adds on top of the returned items, as keyed at the till.
class ExchangePayment {
  const ExchangePayment({required this.tenders, required this.ageVerified});

  /// Empty when nothing more is due.
  final List<PosTender> tenders;
  final bool ageVerified;
}

/// Whether the basket can be the new sale of an exchange. Says why when it
/// cannot. An earlier sale with an unknown outcome is settled first, as before
/// any payment.
Future<bool> basketReadyForExchange(
    BuildContext context, WidgetRef ref, String currency) async {
  final cart = ref.read(cartProvider);
  final t = context.l10n;
  final problem = cart.isEmpty
      ? t.returnExchangeEmptyBasket
      : cart.customer == null
          ? t.payPickCustomerFirst
          : cart.currency != currency
              ? t.returnExchangeCurrency
              : cart.hasUnpricedLine
                  ? t.returnExchangeNoPrice
                  : null;
  if (problem != null) {
    showToast(context, problem);
    return false;
  }
  if (!await resolvePendingSale(context, ref) || !context.mounted) return false;
  return basketPriced(context, ref);
}

/// Shows what the exchange comes to and takes the difference (ERP ADR-0080).
/// [refund] is the till's estimate for the returned items. Null = cancelled.
Future<ExchangePayment?> showExchangePayment(
    BuildContext context, WidgetRef ref, {required double refund}) async {
  final cart = ref.read(cartProvider);
  var ageVerified = false;
  if (cart.hasRestricted) {
    final verified = await _askAge(context, cart,
        canOverride: ref.read(appControllerProvider).can(Perms.saleAgeOverride));
    if (!context.mounted) return null;
    if (verified == null) {
      showToast(context, context.l10n.payAgeStopped);
      return null;
    }
    ageVerified = verified;
  }
  final tender = await showDialog<_Tendered>(
    context: context,
    barrierDismissible: false,
    builder: (_) => _ExchangePaymentDialog(
        refund: refund, newTotal: cart.previewSubtotal, currency: cart.currency),
  );
  if (tender == null || !context.mounted) return null;
  if (tender.amount <= 0) {
    return ExchangePayment(tenders: const [], ageVerified: ageVerified);
  }
  var paid = PosTender(tenderType: tender.type, amount: tender.amount);
  final refRequired = tenderReferenceRequired(tender.type);
  if (refRequired != null) {
    final reference = await askTenderReference(context,
        type: tender.type,
        amount: tender.amount,
        currency: cart.currency,
        required: refRequired);
    if (!context.mounted) return null;
    if (reference == null) {
      showToast(context, context.l10n.payNoReference);
      return null;
    }
    if (reference.isNotEmpty) paid = withTenderReference(paid, reference);
  }
  return ExchangePayment(tenders: [paid], ageVerified: ageVerified);
}

/// True = checked, false = overridden by someone allowed to, null = stop.
Future<bool?> _askAge(BuildContext context, CartState cart,
    {required bool canOverride}) {
  final kinds = cart.activeLines
      .map((l) => l.product.restrictedKind)
      .where((k) => k.isRestricted)
      .map((k) => k.ageLabel)
      .toSet()
      .join(', ');
  return showDialog<bool>(
    context: context,
    builder: (ctx) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(ctx.l10n.payAgeTitle),
      content: Text(ctx.l10n.payAgeConfirmBasket(kinds)),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(ctx), child: Text(ctx.l10n.commonCancel)),
        if (canOverride)
          TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: Text(ctx.l10n.payAgeOverride)),
        OrbixButton(
            label: ctx.l10n.payAgeVerified,
            onPressed: () => Navigator.pop(ctx, true)),
      ],
    ),
  );
}

typedef _Tendered = ({TenderType type, double amount});

class _ExchangePaymentDialog extends StatefulWidget {
  const _ExchangePaymentDialog(
      {required this.refund, required this.newTotal, required this.currency});
  final double refund;
  final double newTotal;
  final String currency;

  @override
  State<_ExchangePaymentDialog> createState() => _ExchangePaymentDialogState();
}

class _ExchangePaymentDialogState extends State<_ExchangePaymentDialog> {
  /// To the cent, so 1,770 less 1,180.0000001 does not ask for a fraction.
  late final double _due =
      ((widget.newTotal - widget.refund) * 100).roundToDouble() / 100;
  late final _cash = TextEditingController(
      text: _due > 0
          ? (_due % 1 == 0 ? _due.toInt().toString() : _due.toStringAsFixed(2))
          : '');
  TenderType _type = TenderType.cash;
  String? _error;

  double get _received => double.tryParse(_cash.text.trim()) ?? 0;

  @override
  void dispose() {
    _cash.dispose();
    super.dispose();
  }

  void _confirm() {
    if (_due <= 0) {
      Navigator.pop<_Tendered>(context, (type: TenderType.cash, amount: 0));
      return;
    }
    if (_type == TenderType.cash && _received + 0.0001 < _due) {
      setState(() => _error = context.l10n.returnExchangeShort);
      return;
    }
    Navigator.pop<_Tendered>(context,
        (type: _type, amount: _type == TenderType.cash ? _received : _due));
  }

  Widget _row(String label, double amount, {Key? key, bool strong = false}) =>
      Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          children: [
            Expanded(
                child: Text(label,
                    style: TextStyle(
                        fontWeight: strong ? FontWeight.w700 : FontWeight.w500))),
            const SizedBox(width: 8),
            Flexible(
              child: NumText(formatMoneyParts(amount, widget.currency),
                  key: key,
                  style: numStyle(
                      size: strong ? 20 : 15,
                      weight: strong ? FontWeight.w800 : FontWeight.w600)),
            ),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final change = _received - _due;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.returnExchangeTitle),
      content: SizedBox(
        width: 400,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              _row(t.returnExchangeBack, widget.refund),
              _row(t.returnExchangeNew, widget.newTotal),
              const Divider(),
              if (_due == 0)
                Text(t.returnExchangeEven,
                    style: const TextStyle(fontWeight: FontWeight.w700))
              else
                _row(_due > 0 ? t.returnExchangePays : t.returnExchangeReceives,
                    _due.abs(),
                    key: const Key('exchange-difference'), strong: true),
              if (_due > 0) ...[
                const SizedBox(height: 10),
                Wrap(
                  spacing: 8,
                  runSpacing: 4,
                  children: [
                    for (final type in const [
                      TenderType.cash,
                      TenderType.mobileMoney,
                      TenderType.card
                    ])
                      ChoiceChip(
                        key: Key('exchange-pay-${type.wire}'),
                        label: Text(type.labelIn(t)),
                        selected: _type == type,
                        onSelected: (_) => setState(() {
                          _type = type;
                          _error = null;
                        }),
                      ),
                  ],
                ),
                if (_type == TenderType.cash) ...[
                  const SizedBox(height: 10),
                  OrbixField(
                    key: const Key('exchange-cash'),
                    label: t.returnExchangeCashReceived,
                    controller: _cash,
                    keyboardType:
                        const TextInputType.numberWithOptions(decimal: true),
                    inputFormatters: [decimalInputFormatter],
                    onChanged: (_) => setState(() => _error = null),
                  ),
                  if (change > 0.0001) _row(t.payChange, change),
                ],
              ],
              const SizedBox(height: 10),
              Text(t.returnExchangeEstimate,
                  style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.only(top: 8),
                  child: Text(_error!,
                      style: const TextStyle(
                          color: AppColors.danger, fontWeight: FontWeight.w600)),
                ),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
        OrbixButton(label: t.returnExchangeConfirm, onPressed: _confirm),
      ],
    );
  }
}
