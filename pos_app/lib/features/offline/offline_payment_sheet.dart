import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/till_language.dart';
import '../../models/enums.dart';
import '../../models/restaurant.dart';
import '../../models/sale.dart';
import '../../offline/offline_controller.dart';
import '../../offline/offline_models.dart';
import '../../offline/offline_restaurant.dart';
import '../../offline/offline_sale.dart';
import '../../offline/secret_cipher.dart';
import '../../services/customer_display/customer_display.dart';
import '../../state/basket_offers.dart';
import '../../state/basket_pricer.dart';
import '../../state/cart_controller.dart';
import '../../state/pending_sale_store.dart';
import '../../state/price_cache.dart';
import '../../state/providers.dart';
import '../../state/receipt_journal.dart';
import '../../widgets/ui.dart';
import '../pharmacy/dispensing.dart';
import '../payment/payment_sheet.dart' show RestaurantCheckout, tenderIcon;
import '../receipt/receipt_view.dart';
import '../restaurant/tips.dart';
import '../rewards/rewards.dart' show rewardsSeenProvider;

/// Takes payment for the basket while the till is offline (ERP ADR-0068 D-3).
///
/// Cash, mobile money and card only — mobile money and card each with their
/// reference; no discounts, complimentary, credit or named customers. The sale
/// is written to the encrypted on-device queue FIRST; only then does the
/// receipt (marked OFFLINE, numbered `OFF-…`) come up for printing.
///
/// [reuseKey] is the Idempotency-Key of an online attempt that got no answer:
/// the offline sale carries the same key, so if that attempt did reach the
/// server the sync answers ALREADY_POSTED rather than booking it twice.
Future<void> openOfflinePaymentSheet(BuildContext context, WidgetRef ref,
    {String? reuseKey}) async {
  final ctrl = ref.read(offlineControllerProvider.notifier);
  // The offers running right now, by the till's clock (ERP ADR-0086).
  await ref.read(basketOffersProvider.notifier).ensure();
  if (!context.mounted) return;
  final cart = ref.read(cartProvider);
  final problem = ctrl.sellingProblem() ?? offlineBasketProblem(cart);
  if (problem != null) {
    await _cannotSell(context, ref, problem);
    return;
  }
  if (!await completeOfflinePrescription(context, ref) || !context.mounted) return;
  if (!await _pastUnconfirmed(context, ref, reuseKey) || !context.mounted) return;

  final pendingStore = ref.read(pendingSaleStoreProvider);
  ctrl.paymentOpened();
  Receipt? receipt;
  try {
    receipt = await showDialog<Receipt>(
      context: context,
      barrierDismissible: false,
      builder: (_) => CustomerDisplayTotal(
          amount: offlineGross(offlineLinesFrom(cart), minorUnitsFor(cart.currency)),
          currency: cart.currency,
          child: _OfflinePaymentSheet(reuseKey: reuseKey)),
    );
    if (receipt != null) {
      ref.read(cartProvider.notifier).clearLines();
      ref.read(priceCacheProvider).clear();
      await ref.read(receiptJournalProvider).add(receipt);
      // The online attempt this sale finished now lives in the offline queue
      // under the same key; its unfinished-sale slot is settled.
      if (reuseKey != null && (await pendingStore.read())?.txnId == reuseKey) {
        await pendingStore.clear();
      }
    }
  } finally {
    ctrl.paymentClosed();
  }
  if (receipt == null || !context.mounted) return;
  final display = ref.read(customerDisplayProvider)..paid(receipt);
  await showReceiptSheet(context, ref, receipt);
  display.saleEnded();
}

/// Takes payment for a restaurant order on the main till without internet (ERP
/// ADR-0085 D): the same payments as an offline sale, the server's cached
/// prices and service charge, and tips. The order and its sale are one write.
Future<Receipt?> openOfflineRestaurantPayment(
    BuildContext context, WidgetRef ref, RestaurantCheckout checkout) async {
  final ctrl = ref.read(offlineControllerProvider.notifier);
  final desk = ref.read(offlineRestaurantProvider);
  final customer = ref.read(cartProvider).customer;
  var problem = ctrl.restaurantProblem(money: true);
  if (problem == null && customer != null && !customer.isWalkIn) {
    problem = context.l10n.offCtlWalkInOnly;
  }
  _RestaurantBill? bill;
  if (problem == null) {
    try {
      final uid = checkout.order.uid;
      bill = _RestaurantBill(
        order: desk.get(uid),
        price: desk.price(uid),
        hasRestricted: checkout.hasRestricted,
        tips: desk.settings != null,
      );
    } on ApiException catch (e) {
      problem = e.message;
    }
  }
  if (bill == null) {
    await _cannotSell(context, ref, problem!);
    return null;
  }
  if (!await _pastUnconfirmed(context, ref, null) || !context.mounted) return null;

  final toPay = bill;
  ctrl.paymentOpened();
  Receipt? receipt;
  try {
    receipt = await showDialog<Receipt>(
      context: context,
      barrierDismissible: false,
      builder: (_) => CustomerDisplayTotal(
          amount: toPay.price.total,
          currency: ref.read(cartProvider).currency,
          child: _OfflinePaymentSheet(restaurant: toPay)),
    );
    if (receipt != null) await ref.read(receiptJournalProvider).add(receipt);
  } finally {
    ctrl.paymentClosed();
  }
  if (receipt == null || !context.mounted) return receipt;
  final display = ref.read(customerDisplayProvider)..paid(receipt);
  await showReceiptSheet(context, ref, receipt,
      served: (
        waiter: toPay.order.waiterName,
        where: toPay.order.whereIn(ref.read(tillLanguageProvider).receiptStrings),
        order: toPay.order.orderNumber,
      ));
  display.saleEnded();
  return receipt;
}

/// Tells why nothing can be sold offline now, with the walk-in customer as the
/// way out when that is all it is.
Future<void> _cannotSell(BuildContext context, WidgetRef ref, String problem) async {
  final customer = ref.read(cartProvider).customer;
  final walkInFix = customer != null && !customer.isWalkIn;
  await showDialog<void>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Row(children: [
          const Icon(Icons.cloud_off, color: AppColors.danger),
          const SizedBox(width: 10),
          Text(dialogContext.l10n.offPayCannotSell),
        ]),
        content: Text(problem),
        actions: [
          if (walkInFix)
            TextButton(
              onPressed: () {
                ref.read(cartProvider.notifier).resetCustomer();
                ref.read(basketPricerProvider).price();
                Navigator.pop(dialogContext);
              },
              child: Text(dialogContext.l10n.offPaySwitchWalkIn),
            ),
          OrbixButton(
              label: dialogContext.l10n.commonOk,
              onPressed: () => Navigator.pop(dialogContext)),
        ],
      ),
  );
}

/// An online sale that never got its answer is still on the device. It is checked
/// when the server is back; meanwhile it must not be rung again. False when the
/// cashier stops here.
Future<bool> _pastUnconfirmed(BuildContext context, WidgetRef ref, String? reuseKey) async {
  final pending = await ref.read(pendingSaleStoreProvider).read();
  if (pending != null && pending.txnId != reuseKey) {
    if (!context.mounted) return false;
    final go = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(dialogContext.l10n.offPayEarlierUnconfirmed),
        content: Text(dialogContext.l10n.offPayEarlierBody(
            formatMoneyParts(pending.amount, pending.currency),
            DateFormat('HH:mm').format(pending.startedAt.toLocal()))),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: Text(dialogContext.l10n.commonBack)),
          OrbixButton(
              label: dialogContext.l10n.offPayNewSale,
              onPressed: () => Navigator.pop(dialogContext, true)),
        ],
      ),
    );
    if (go != true) return false;
  }
  return true;
}

/// The restaurant order being paid without internet.
class _RestaurantBill {
  const _RestaurantBill(
      {required this.order,
      required this.price,
      required this.hasRestricted,
      required this.tips});
  final RestaurantOrder order;
  final OfflineOrderPrice price;
  final bool hasRestricted;
  final bool tips;
}

class _OfflinePaymentSheet extends ConsumerStatefulWidget {
  const _OfflinePaymentSheet({this.reuseKey, this.restaurant});
  final String? reuseKey;

  /// Set when paying a restaurant order rather than the basket.
  final _RestaurantBill? restaurant;
  @override
  ConsumerState<_OfflinePaymentSheet> createState() => _OfflinePaymentSheetState();
}

class _OfflinePaymentSheetState extends ConsumerState<_OfflinePaymentSheet> {
  final _amount = TextEditingController();
  final _reference = TextEditingController();
  final List<OfflineTender> _tenders = [];
  TenderType _type = TenderType.cash;
  bool _busy = false;
  String? _problem;

  @override
  void dispose() {
    _amount.dispose();
    _reference.dispose();
    super.dispose();
  }

  int get _minor => minorUnitsFor(ref.read(cartProvider).currency);
  _RestaurantBill? get _resto => widget.restaurant;
  List<TipEntry> _tips = const [];

  double get _due =>
      _resto?.price.total ?? offlineGross(offlineLinesFrom(ref.read(cartProvider)), _minor);
  double get _paid => _tenders.fold(0.0, (s, t) => s + t.amount);
  double get _left => (_due - _paid).clamp(0, double.infinity);
  double get _typed => double.tryParse(_amount.text.trim()) ?? 0;

  void _set(String v) {
    _amount.value = TextEditingValue(text: v, selection: TextSelection.collapsed(offset: v.length));
    setState(() {});
  }

  OfflineTender? _boxTender({bool fillRemaining = false}) {
    final amt = _typed > 0 ? _typed : (fillRemaining ? _left : 0.0);
    if (amt <= 0) return null;
    final ref_ = _reference.text.trim();
    return OfflineTender(type: _type, amount: amt, reference: ref_.isEmpty ? null : ref_);
  }

  void _addTender() {
    final t = _boxTender(fillRemaining: true);
    if (t == null) return;
    if (offlineTenderNeedsReference(t.type) && t.reference == null) {
      setState(() => _problem = offlineReferencePrompt(t.type));
      return;
    }
    setState(() {
      _tenders.add(t);
      _problem = null;
      _reference.clear();
    });
    final left = _left;
    _set(left > 0 ? left.toStringAsFixed(_minor) : '');
  }

  Future<bool> _confirmAge() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Row(children: [
          const Icon(Icons.shield_outlined, color: AppColors.warn),
          const SizedBox(width: 10),
          Text(dialogContext.l10n.payAgeTitle),
        ]),
        content: Text(dialogContext.l10n.offPayAgeBody),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: Text(dialogContext.l10n.commonCancel)),
          OrbixButton(
              label: dialogContext.l10n.payAgeVerified,
              onPressed: () => Navigator.pop(dialogContext, true)),
        ],
      ),
    );
    return ok == true;
  }

  Future<void> _complete() async {
    if (_busy) return;
    final due = _due;
    // The amount still in the box is the last part (or the whole payment).
    final tenders = [..._tenders];
    final last = _boxTender(fillRemaining: _tenders.isEmpty);
    if (last != null) tenders.add(last);
    final problem = offlineTenderProblem(due, tenders);
    if (problem != null) {
      setState(() => _problem = problem);
      return;
    }
    final cart = ref.read(cartProvider);
    var ageVerified = false;
    if (_resto?.hasRestricted ?? cart.hasRestricted) {
      ageVerified = await _confirmAge();
      if (!mounted) return;
      if (!ageVerified) {
        showToast(context, context.l10n.payAgeStopped);
        return;
      }
    }
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      // Durable FIRST: the sale is sealed and on disk before any receipt exists.
      final resto = _resto;
      final sale = resto != null
          ? await ref.read(offlineRestaurantProvider).pay(resto.order.uid,
              tendered: tenders, tips: _tips, ageVerified: ageVerified)
          : await ref.read(offlineControllerProvider.notifier).recordSale(
                cart: cart,
                tendered: tenders,
                ageVerified: ageVerified,
                idempotencyKey: widget.reuseKey,
              );
      final receipt = offlineReceipt(sale, tendered: tenders, minorUnits: _minor);
      if (!mounted) return;
      Navigator.of(context).pop(receipt);
    } on OfflineSaleRefused catch (e) {
      if (mounted) setState(() => _problem = e.message);
    } on ApiException catch (e) {
      if (mounted) setState(() => _problem = e.message);
    } on SecretCipherException catch (e) {
      if (mounted) setState(() => _problem = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _problem = context.l10n.offPayStoreFailed);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final cart = ref.watch(cartProvider);
    final due = _due;
    final change = offlineChange(due, [..._tenders, ?_boxTender()]);
    final needsRef = offlineTenderNeedsReference(_type);
    return PopScope(
      canPop: !_busy,
      child: Dialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        insetPadding: const EdgeInsets.all(12),
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 520),
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(18),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    const Icon(Icons.cloud_off, color: AppColors.danger),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(context.l10n.offPayTitle,
                          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                    ),
                    IconButton(
                      onPressed: _busy ? null : () => Navigator.pop(context),
                      icon: const Icon(Icons.close),
                    ),
                  ],
                ),
                Text(context.l10n.offPaySubtitle,
                    style: const TextStyle(color: AppColors.ink2, fontSize: 12.5)),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration:
                      BoxDecoration(color: AppColors.brandSoft, borderRadius: AppRadii.brLg),
                  child: Column(children: [
                    Text(context.l10n.payAmountDue(cart.currency),
                        style: const TextStyle(
                            fontSize: 12, fontWeight: FontWeight.w600, color: AppColors.brandD)),
                    NumText(formatAmount(due),
                        alignment: Alignment.center,
                        style: const TextStyle(
                            fontSize: 30,
                            fontWeight: FontWeight.w800,
                            color: AppColors.brandD,
                            fontFeatures: kTabular)),
                  ]),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    for (final t in kOfflineTenders)
                      Expanded(
                        child: Padding(
                          padding: const EdgeInsets.only(right: 6),
                          child: ChoiceChip(
                            key: ValueKey('offline-tender-${t.wire}'),
                            avatar: Icon(tenderIcon(t), size: 16),
                            label: Text(t.labelIn(context.l10n)),
                            selected: _type == t,
                            onSelected: _busy ? null : (_) => setState(() => _type = t),
                          ),
                        ),
                      ),
                  ],
                ),
                const SizedBox(height: 10),
                OrbixField(
                  label: context.l10n.offPayAmount,
                  controller: _amount,
                  autofocus: true,
                  big: true,
                  enabled: !_busy,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  inputFormatters: [decimalInputFormatter],
                  onChanged: (_) => setState(() {}),
                ),
                if (needsRef) ...[
                  const SizedBox(height: 8),
                  OrbixField(
                    key: const ValueKey('offline-reference'),
                    label: _type == TenderType.card
                        ? context.l10n.payCardApprovalRequired
                        : context.l10n.offPayMobileRefRequired,
                    controller: _reference,
                    enabled: !_busy,
                    onChanged: (_) => setState(() {}),
                  ),
                ],
                const SizedBox(height: 8),
                Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final p in _presets(_left > 0 ? _left : due))
                      OutlinedButton(
                        onPressed: _busy ? null : () => _set(p.toStringAsFixed(_minor)),
                        child: Text(p == (_left > 0 ? _left : due)
                            ? context.l10n.payExact
                            : formatAmount(p, decimals: 0)),
                      ),
                  ],
                ),
                if (_tenders.isNotEmpty) ...[
                  const SizedBox(height: 10),
                  for (var i = 0; i < _tenders.length; i++)
                    ListTile(
                      dense: true,
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(tenderIcon(_tenders[i].type), size: 18),
                      title: Text('${_tenders[i].type.labelIn(context.l10n)} ${formatAmount(_tenders[i].amount)}'),
                      subtitle: _tenders[i].reference == null
                          ? null
                          : Text(context.l10n.offPayRef(_tenders[i].reference!)),
                      trailing: IconButton(
                        icon: const Icon(Icons.close, size: 16),
                        onPressed: _busy ? null : () => setState(() => _tenders.removeAt(i)),
                      ),
                    ),
                ],
                const Divider(),
                ..._chargeRows(),
                _sum(context.l10n.payTotal, due, bold: true),
                if (_resto == null && ref.watch(basketOffersProvider).enabled) ...[
                  if ((cart.quote?.offerSaving ?? 0) > 0)
                    _sum(context.l10n.offerYouSaved, cart.quote!.offerSaving,
                        color: AppColors.payD),
                  Text(context.l10n.offerSimpleOnly,
                      style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
                ],
                if (ref.read(rewardsSeenProvider).any)
                  Text(context.l10n.rwdOnlineOnly,
                      style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
                _sum(context.l10n.payPaid, _paid + (_boxTender()?.amount ?? 0)),
                if (change > 0) _sum(context.l10n.payChangeCash, change, color: AppColors.payD),
                ..._tipRows(change),
                if (_problem != null) ...[
                  const SizedBox(height: 8),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                    decoration: BoxDecoration(
                      color: AppColors.dangerSoft,
                      borderRadius: AppRadii.brSm,
                      border: Border.all(color: const Color(0xFFFECACA)),
                    ),
                    child: Text(_problem!,
                        style: const TextStyle(
                            color: AppColors.danger, fontSize: 12.5, fontWeight: FontWeight.w600)),
                  ),
                ],
                const SizedBox(height: 12),
                OrbixButton(
                  label: context.l10n.offPayAddSplit,
                  icon: Icons.add,
                  kind: BtnKind.ghost,
                  block: true,
                  onPressed: _busy ? null : _addTender,
                ),
                const SizedBox(height: 8),
                PayButton(
                  label: _busy ? context.l10n.offPaySaving : context.l10n.offPayComplete,
                  amount: formatAmount(due),
                  busy: _busy,
                  onPressed: _busy ? null : _complete,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  /// The service charge in the total, the deposit that cannot be used now, and
  /// a discount, which needs a manager and the server.
  List<Widget> _chargeRows() {
    final resto = _resto;
    if (resto == null) return const [];
    final t = context.l10n;
    final p = resto.price;
    final percent = p.percent % 1 == 0 ? p.percent.toStringAsFixed(0) : p.percent.toString();
    return [
      if ((resto.order.charges?.depositAvailable ?? 0) > 0)
        Padding(
          padding: const EdgeInsets.only(bottom: 8),
          child: Text(t.restOffDeposit,
              style: const TextStyle(
                  color: AppColors.warn, fontSize: 12.5, fontWeight: FontWeight.w600)),
        ),
      if (p.charge > 0) _sum(t.payServiceCharge(percent), p.charge),
      Align(
        alignment: Alignment.centerRight,
        child: TextButton(
          key: const ValueKey('offline-discount'),
          onPressed: _busy ? null : () => showToast(context, t.restOffNeedsManager),
          child: Text(t.payDiscount),
        ),
      ),
    ];
  }

  /// The tip, beside the bill and never in it, as in the online sheet.
  List<Widget> _tipRows(double change) {
    if (!(_resto?.tips ?? false)) return const [];
    final t = context.l10n;
    final cash = _tips
        .where((x) => x.tenderType == TenderType.cash)
        .fold(0.0, (s, x) => s + x.amount);
    return [
      Row(children: [
        Expanded(
          child: Text(_tips.isEmpty ? t.tipTitle : t.payTipAmount(formatAmount(tipTotal(_tips))),
              style: const TextStyle(fontWeight: FontWeight.w600, color: AppColors.ink2)),
        ),
        TextButton.icon(
          key: const Key('pay-tip'),
          onPressed: _busy ? null : _askTip,
          icon: const Icon(Icons.volunteer_activism_outlined, size: 16),
          label: Text(_tips.isEmpty ? t.commonAdd : t.payDiscountChange),
        ),
      ]),
      if (cash > 0)
        change >= cash
            ? _sum(t.payChangeAfterTip, change - cash, color: AppColors.payD)
            : _sum(t.payCollectTip, cash - change),
    ];
  }

  Future<void> _askTip() async {
    final tips = await askTips(context,
        total: _due, currency: ref.read(cartProvider).currency, initial: _tips);
    if (tips != null && mounted) setState(() => _tips = tips);
  }

  Widget _sum(String label, double v, {bool bold = false, Color? color}) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 2),
        child: Row(
          children: [
            Expanded(
              child: Text(label,
                  style: TextStyle(
                      fontWeight: bold ? FontWeight.w800 : FontWeight.w600,
                      color: color ?? AppColors.ink2)),
            ),
            Text(formatAmount(v),
                style: numStyle(weight: bold ? FontWeight.w800 : FontWeight.w700, color: color ?? AppColors.ink)),
          ],
        ),
      );

  List<double> _presets(double amount) {
    final out = <double>{amount};
    for (final step in [1000, 5000, 10000]) {
      out.add((amount / step).ceil() * step.toDouble());
    }
    return (out.toList()..sort()).take(4).toList();
  }
}
