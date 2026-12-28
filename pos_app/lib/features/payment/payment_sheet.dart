import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/config/till_language.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/customer_account.dart';
import '../../models/enums.dart';
import '../../models/offers.dart';
import '../../models/parties.dart';
import '../../models/pharmacy.dart';
import '../../models/restaurant.dart';
import '../../models/sale.dart';
import '../../offline/offline_controller.dart';
import '../../offline/offline_providers.dart';
import '../../services/customer_display/customer_display.dart';
import '../../state/app_controller.dart';
import '../../state/basket_offers.dart';
import '../../state/cart_controller.dart';
import '../../state/price_cache.dart';
import '../../state/pending_sale_store.dart';
import '../../state/providers.dart';
import '../../state/receipt_journal.dart';
import '../../state/sold_out_store.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import '../customer_account/customer_account.dart';
import '../offline/offline_payment_sheet.dart';
import '../offline/offline_widgets.dart';
import '../pharmacy/dispensing.dart';
import '../register/offer_widgets.dart';
import '../../models/rewards.dart';
import '../rewards/rewards.dart';
import '../receipt/receipt_view.dart';
import '../register/batch_entry.dart';
import '../register/serial_entry.dart';
import '../register/pickers.dart';
import '../restaurant/sold_out.dart';
import '../restaurant/tips.dart';
import 'pending_sale_recovery.dart';

/// Set by the online sheet when the cashier chose to finish an unanswered sale
/// offline: the Idempotency-Key of that attempt (ERP ADR-0068).
String? _offlineHandoffKey;

/// Opens the payment modal. On a completed sale it clears the basket lines and
/// shows the receipt.
///
/// While the till is offline (ERP ADR-0068) the offline payment sheet takes the
/// payment instead: cash, mobile money or card, kept on the till until sync.
Future<void> openPaymentSheet(BuildContext context, WidgetRef ref) async {
  if (ref.read(offlineControllerProvider).offline) {
    return openOfflinePaymentSheet(context, ref);
  }
  // ERP ADR-0078: a phone is paid for only once its IMEI is known.
  if (!await completeSerials(context, ref) || !context.mounted) return;
  // ERP ADR-0087: a prescription medicine needs its prescription.
  if (!await completeDispensing(context, ref) || !context.mounted) return;
  // An earlier attempt whose outcome is still unknown must be settled FIRST.
  // Ringing a new basket on top of one is how the same sale gets charged twice.
  if (!await resolvePendingSale(context, ref)) return;
  if (!context.mounted) return;
  // A sale needs a customer (AS-3). The cart normally defaults to the company's
  // walk-in customer; if none is set — no walk-in / no customer registered for
  // this company, or CUSTOMER.VIEW not granted — posting would fail server-side
  // with a raw "customerId: must not be null". Prompt for one here with a
  // friendly, actionable message instead.
  if (ref.read(cartProvider).customer == null) {
    showToast(context, context.l10n.payPickCustomerFirst);
    await showCustomerPicker(context, ref);
    if (!context.mounted || ref.read(cartProvider).customer == null) return;
  }
  // ERP ADR-0086: the total the customer is told is the server's own.
  if (!await basketPriced(context, ref) || !context.mounted) return;
  _offlineHandoffKey = null;
  final receipt = await showDialog<Receipt>(
    context: context,
    barrierDismissible: false,
    builder: (_) => const _PaymentSheet(),
  );
  final handoff = _offlineHandoffKey;
  _offlineHandoffKey = null;
  if (receipt == null && handoff != null && context.mounted) {
    // The server stopped answering mid-sale and the cashier chose to finish it
    // offline. Same key: if the attempt did land, the sync answers
    // ALREADY_POSTED instead of booking it twice.
    if (await switchToOffline(context, ref) && context.mounted) {
      await openOfflinePaymentSheet(context, ref, reuseKey: handoff);
    }
    return;
  }
  if (receipt != null) {
    // Next sale: back to the walk-in customer (POS-15) and fresh prices (POS-18).
    ref.read(cartProvider.notifier).clearLines();
    ref.read(priceCacheProvider).clear();
    // Persist locally so it can be reprinted without re-posting (G-8), offline.
    final display = ref.read(customerDisplayProvider);
    await ref.read(receiptJournalProvider).add(receipt);
    display.paid(receipt);
    if (context.mounted) await showReceiptSheet(context, ref, receipt);
    display.saleEnded();
  }
}

/// What a restaurant payment settles (ERP ADR-0065 D-8): an open order on the
/// server, not the till's basket.
class RestaurantCheckout {
  const RestaurantCheckout({
    required this.order,
    required this.total,
    this.hasRestricted = false,
    this.charges,
    this.tips = false,
  });

  /// The order being paid. It lives on the server, so a payment that dies
  /// half-way cannot be lost or double-posted: the server locks the order and
  /// refuses to settle it twice, and Retry reuses the same key.
  final RestaurantOrder order;

  /// The bill total the customer was shown. Sent as `expectedTotal`, so a price
  /// that changed since is refused instead of charged.
  final double total;

  /// Whether the order holds age-restricted items (asks the age question).
  final bool hasRestricted;

  /// The service charge, delivery fee and booking deposit of the bill (ERP
  /// ADR-0085); null from an older server.
  final BillCharges? charges;

  /// Whether the server takes tips.
  final bool tips;
}

/// Opens the payment modal for a restaurant order. Returns the receipt once the
/// order has been paid (and shown), or null when the cashier backed out.
Future<Receipt?> openRestaurantPaymentSheet(
    BuildContext context, WidgetRef ref, RestaurantCheckout checkout) async {
  // Without internet the main till takes the payment itself (ERP ADR-0085 D).
  final line = ref.read(offlineControllerProvider);
  if (line.restaurantOffline) {
    return openOfflineRestaurantPayment(context, ref, checkout);
  }
  if (line.offline) {
    showToast(context, context.l10n.payRestaurantNeedsServer);
    return null;
  }
  // An unresolved supermarket sale from earlier still blocks the drawer.
  if (!await resolvePendingSale(context, ref)) return null;
  if (!context.mounted) return null;
  if (ref.read(cartProvider).customer == null) {
    showToast(context, context.l10n.payPickCustomerFirst);
    await showCustomerPicker(context, ref);
    if (!context.mounted || ref.read(cartProvider).customer == null) return null;
  }
  _offlineHandoffKey = null;
  final receipt = await showDialog<Receipt>(
    context: context,
    barrierDismissible: false,
    builder: (_) => _PaymentSheet(restaurant: checkout),
  );
  final handoff = _offlineHandoffKey;
  _offlineHandoffKey = null;
  if (receipt == null && handoff != null && context.mounted) {
    // The payment got no answer. The offline one goes under the same key, which
    // the queue remembers with the order, so it is never booked twice.
    if (!await switchToOffline(context, ref) || !context.mounted) return null;
    return openOfflineRestaurantPayment(context, ref, checkout);
  }
  if (receipt != null) {
    ref.read(priceCacheProvider).clear();
    final display = ref.read(customerDisplayProvider);
    await ref.read(receiptJournalProvider).add(receipt);
    display.paid(receipt);
    if (context.mounted) {
      await showReceiptSheet(context, ref, receipt,
          served: (
            waiter: checkout.order.waiterName,
            // G-64: printed on the receipt, so in the receipt language.
            where: checkout.order
                .whereIn(ref.read(tillLanguageProvider).receiptStrings),
            order: checkout.order.orderNumber,
          ));
    }
    display.saleEnded();
  }
  return receipt;
}

/// The cashier's answer to the age check.
enum _AgeDecision { verified, overridden, cancelled }

class _PaymentSheet extends ConsumerStatefulWidget {
  const _PaymentSheet({this.restaurant});

  /// Set when paying a restaurant order rather than the basket.
  final RestaurantCheckout? restaurant;
  @override
  ConsumerState<_PaymentSheet> createState() => _PaymentSheetState();
}

class _PaymentSheetState extends ConsumerState<_PaymentSheet> {
  /// Client transaction id for THIS logical sale — used as the Idempotency-Key
  /// and X-Request-Id, and reused verbatim on every retry (PRIN-4/PRIN-7) so an
  /// ambiguous attempt cannot double-post.
  ///
  /// It is written to device storage (see [PendingSaleStore]) BEFORE the POST,
  /// so it also survives the till being force-closed or losing power mid-sale —
  /// in memory alone it would be lost exactly when it matters most.
  ///
  /// On the restaurant's main till an order whose payment never got its answer
  /// keeps that payment's key, also in a new sheet or without internet.
  late final String _txnId = _rememberedKey ?? ApiClient.newTxnId();

  bool get _keepsPaymentKeys => ref.read(offlineControllerProvider).restaurantMain == true;

  String? get _rememberedKey {
    final order = widget.restaurant?.order;
    if (order == null || !_keepsPaymentKeys) return null;
    return ref.read(offlineQueueProvider).snapshot.paymentKeys[order.uid];
  }

  /// Keeps the key on the disk before the payment is sent; null forgets it once
  /// the server has said yes or no.
  Future<void> _rememberKey(String orderUid, String? key) async {
    if (!_keepsPaymentKeys) return;
    try {
      await ref.read(offlineQueueProvider).rememberPaymentKey(orderUid, key);
    } catch (_) {
      // The store cannot be opened, so nothing can be sold offline either.
    }
  }

  /// When this basket was taken to payment (K11). Sent as `capturedAt` so a
  /// basket that only reaches the server days later is refused as a stale
  /// replay instead of being quietly re-priced into the current period.
  final DateTime _capturedAt = DateTime.now();

  final List<PosTender> _tenders = [];
  TenderType _type = TenderType.cash;
  // The amount box is a real editable field: the hardware keyboard types into it
  // AND the on-screen keypad / quick-cash presets drive the same controller.
  final TextEditingController _amountCtrl = TextEditingController();
  final FocusNode _amountFocus = FocusNode();
  bool _busy = false;

  /// The outcome is genuinely unknown — retrying under the SAME key is the safe
  /// move and is what resolves it.
  bool _ambiguous = false;

  /// The server refused the sale outright. Nothing was written, so the till is
  /// free — but the sheet stays open with the basket intact so the cashier can
  /// fix what was wrong and try again.
  String? _rejection;

  /// Whatever the server said, on an outcome we could NOT classify as a definite
  /// refusal — kept as supporting detail beneath the ambiguous banner, never in
  /// place of it.
  ///
  /// This used to be discarded. A sale that fails a business rule the server has
  /// no definite verdict for (an unpriced line, most commonly) arrives as a plain
  /// 400, which [PosSaleFlowStatus.resolve] maps to `unknown` — so the till showed
  /// "no answer from the ERP, press Retry" while the response body carried an
  /// exact explanation. Retrying can never succeed, and nobody at the counter can
  /// see why. That cost a customer a morning of a dead till.
  ///
  /// The classification is deliberately left alone: only the server may claim
  /// nothing was written, and treating an unrecognised 4xx as definite is what
  /// once produced a second invoice. So the cashier still reads "press Retry — it
  /// is safe". This only stops the reason being invisible to whoever is called
  /// over to look at it.
  String? _serverDetail;

  /// True when a refusal COULD be about an unapproved discount, so offering the
  /// manager-approval path is worth doing. The threshold itself is the server's
  /// business (it is company policy and the till is never told what it is) —
  /// this is only ever about which button to show.
  bool _offerDiscountApproval = false;

  /// Restaurant order discount (a percent OR an amount) and the server's exact
  /// quote for it; the manager who approved it when the ceiling needs one.
  double? _discPercent;
  double? _discAmount;
  RestaurantQuote? _quote;
  String? _discAuthoriserUid;

  /// Tips keyed with this payment (ERP ADR-0085 A-5): never part of the bill.
  List<TipEntry> _tips = const [];

  /// Put the guests' booking deposit on this bill. On unless switched off: the
  /// printed bill already shows what is left to pay.
  bool _useDeposit = true;

  /// The manager who approved a complimentary settlement, once asked.
  String? _compAuthoriserUid;

  /// Who a complimentary settlement was given to, once asked. Printed on the
  /// receipt; travels as the tender's reference.
  String? _compGivenTo;

  /// G-44: the cashier chose to put what is not paid now on the customer's
  /// account. Online only, named credit-account customers only — the server
  /// re-checks both, and the credit limit and hold.
  bool _onAccount = false;

  /// The manager who approved going over the customer's credit limit, once
  /// asked (`SALES.CREDIT.OVERRIDE`).
  String? _creditAuthoriserUid;

  /// The server refused the sale as over the credit limit, so the manager
  /// approval path is worth offering.
  bool _offerCreditApproval = false;

  /// The lines a manager may approve after the server refused an expired batch
  /// (ERP ADR-0083); empty when that is not why, or not allowed.
  List<CartLine> _expiredLines = const [];

  /// The same for a restaurant bill, where the approval covers the whole bill.
  bool _offerExpiredBill = false;
  String? _expiredAuthoriserUid;

  /// Set when the server refused the sale over a medicine (ERP ADR-0087).
  String? _dispensingCode;

  /// The on-account amount the cashier last confirmed, so a retry after a
  /// manager's approval does not ask again for the same figure.
  double? _onAccountConfirmed;

  /// Mobile-money / card references already given, by tender slot, so a Retry
  /// of this sale does not ask again and sends the same body ('' = the card
  /// reference was skipped).
  final Map<String, String> _refAnswers = {};

  @override
  void dispose() {
    _amountCtrl.dispose();
    _amountFocus.dispose();
    super.dispose();
  }

  RestaurantCheckout? get _resto => widget.restaurant;

  /// The whole bill, before a booking deposit.
  double get _billTotal =>
      _resto != null ? (_quote?.grossTotal ?? _resto!.total) : ref.read(cartProvider).previewSubtotal;

  BillCharges? get _charges => _quote?.charges ?? _resto?.charges;

  /// The booking deposit put on this bill, never more than the bill.
  double get _deposit =>
      _useDeposit ? math.min(_charges?.depositAvailable ?? 0, _billTotal) : 0;

  /// What the guest pays now: every tender, split and change is against this.
  double get _gross =>
      _deposit > 0 ? ((_billTotal - _deposit) * 10000).round() / 10000 : _billTotal;

  /// A line without a preview price makes the basket total indeterminate. A
  /// restaurant total comes from the server's bill, so it is always known.
  bool get _hasUnpriced => _resto == null && ref.read(cartProvider).hasUnpricedLine;
  double get _paid => _tenders.fold(0, (s, t) => s + t.amount);
  double get _remaining => (_gross - _paid).clamp(0, double.infinity);

  double get _typed => parseAmount(_amountCtrl.text) ?? 0;

  /// What goes on the customer's account if the sale completes now: the total
  /// less the tenders (and the amount still in the box). 0 when not on account
  /// or the total is not known yet.
  double get _onAccountPreview {
    if (!_onAccount || _hasUnpriced) return 0;
    final paid = _paid + _typed;
    return (_gross - paid).clamp(0, double.infinity);
  }

  /// Sets the amount box (quick-cash presets) and keeps focus so the hardware
  /// keyboard can keep editing.
  void _setAmount(String amount) {
    final s = groupAmount(amount);
    _amountCtrl.value = TextEditingValue(
      text: s,
      selection: TextSelection.collapsed(offset: s.length),
    );
    _amountFocus.requestFocus();
    setState(() {});
  }

  // ---------------------------------------------------------------- tender ops

  void _addTender() {
    final amt = _typed > 0 ? _typed : _remaining;
    if (amt <= 0) return;
    setState(() => _tenders.add(PosTender(tenderType: _type, amount: amt)));
    // What is still to pay goes in the box, ready for the next payment type.
    final left = _hasUnpriced ? 0.0 : _remaining;
    _setAmount(left > 0
        ? left.toStringAsFixed(minorUnitsFor(ref.read(cartProvider).currency))
        : '');
  }

  Rewards? get _rewards =>
      ref.read(rewardsProvider(rewardsCustomerId(ref.read(cartProvider).customer,
              ref.read(appControllerProvider).defaultCustomer))).value;

  double _paidBy(TenderType type) =>
      _tenders.where((t) => t.tenderType == type).fold(0.0, (s, t) => s + t.amount);

  /// Puts a voucher on the payment: what is keyed, else all that is left to
  /// pay, but never more than either the voucher or the bill. The rest is paid
  /// another way, and what stays on the voucher is the customer's.
  Future<void> _addVoucher() async {
    final v = await askVoucher(context,
        currency: ref.read(cartProvider).currency,
        taken: {for (final t in _tenders) ?t.voucherCode});
    if (v == null || !mounted) return;
    final due = _remaining;
    final amount = math.min(v.check.balance, _typed > 0 ? math.min(_typed, due) : due);
    if (amount <= 0) return;
    setState(() {
      _tenders.add(PosTender(
          tenderType: TenderType.voucher,
          amount: amount,
          voucherCode: v.code,
          voucherLast4: v.check.last4,
          voucherLeft: v.check.balance - amount));
      _amountCtrl.clear();
    });
    showToast(
        context,
        context.l10n
            .vchAdded(formatAmount(amount), formatAmount(v.check.balance - amount)),
        ok: true);
  }

  Future<void> _addPoints(Rewards rewards) async {
    final points = await askPoints(context,
        rewards: rewards,
        due: _remaining + _paidBy(TenderType.points),
        currency: ref.read(cartProvider).currency);
    if (points == null || !mounted) return;
    setState(() {
      _tenders.removeWhere((t) => t.tenderType == TenderType.points);
      _tenders.add(PosTender(
          tenderType: TenderType.points,
          amount: roundMinor(points * rewards.pointValue,
              minorUnitsFor(ref.read(cartProvider).currency))));
      _amountCtrl.clear();
    });
  }

  /// Voucher and points (ERP ADR-0086). Nothing where the company has neither.
  Widget _rewardButtons() {
    final customer = ref.watch(cartProvider).customer;
    final counter = ref.watch(appControllerProvider.select((a) => a.defaultCustomer));
    final r = ref.watch(rewardsProvider(rewardsCustomerId(customer, counter))).value;
    if (r == null || !r.any) return const SizedBox.shrink();
    final t = context.l10n;
    final free = !_busy && !_ambiguous && !_hasUnpriced;
    final named = rewardsCustomerId(customer, counter).isNotEmpty;
    final usable = named &&
        r.canUsePoints &&
        r.pointsFor(_remaining + _paidBy(TenderType.points)) >= math.max(1, r.minPointsToUse);
    return Padding(
      padding: const EdgeInsets.only(top: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(children: [
            if (r.vouchersEnabled)
              Expanded(
                child: OrbixButton(
                    key: const Key('pay-voucher'),
                    label: TenderType.voucher.labelIn(t),
                    icon: tenderIcon(TenderType.voucher),
                    kind: BtnKind.ghost,
                    block: true,
                    onPressed: free && _remaining > 0 ? _addVoucher : null),
              ),
            if (r.vouchersEnabled && r.pointsEnabled) const SizedBox(width: 8),
            if (r.pointsEnabled)
              Expanded(
                child: OrbixButton(
                    key: const Key('pay-points'),
                    label: TenderType.points.labelIn(t),
                    icon: tenderIcon(TenderType.points),
                    kind: BtnKind.ghost,
                    block: true,
                    onPressed: free && usable ? () => _addPoints(r) : null),
              ),
          ]),
          if (r.pointsEnabled)
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: Text(
                  !named
                      ? t.ptsNeedCustomer
                      : r.points > 0 && r.points < r.minPointsToUse
                          ? t.ptsHasTooFew(r.points.round(), formatAmount(r.points, decimals: 0),
                              formatAmount(r.minPointsToUse, decimals: 0))
                          : t.ptsHas(r.points.round(), formatAmount(r.points, decimals: 0),
                              formatAmount(r.points * r.pointValue)),
                  style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
            ),
        ],
      ),
    );
  }

  void _removeTender(int i) => setState(() => _tenders.removeAt(i));

  /// On-screen keypad — edits the same controller the hardware keyboard types
  /// into, so both input methods stay in sync.
  void _key(String k) {
    final t = _amountCtrl.text.replaceAll(',', '');
    final String typed;
    if (k == 'C') {
      typed = '';
    } else if (k == '<') {
      typed = t.isNotEmpty ? t.substring(0, t.length - 1) : t;
    } else if (k == '.') {
      typed = t.contains('.') ? t : (t.isEmpty ? '0.' : '$t.');
    } else {
      typed = '$t$k';
    }
    final next = groupAmount(typed);
    _amountCtrl.value = TextEditingValue(
      text: next,
      selection: TextSelection.collapsed(offset: next.length),
    );
    _amountFocus.requestFocus();
    setState(() {});
  }

  // ---------------------------------------------------------------- complete

  /// Asks the cashier to confirm the customer's age.
  ///
  /// **Cancel always stops the sale.** Someone who holds the age override gets a
  /// third, explicit button for it. It used to be implied: for an override
  /// holder, Cancel fell through to "sell anyway", so the one button that reads
  /// as "stop" completed the sale.
  Future<_AgeDecision> _confirmAge({required bool canOverride}) async {
    final cart = ref.read(cartProvider);
    final kinds = _resto != null
        ? 'age-restricted'
        : cart.activeLines
            .map((l) => l.product.restrictedKind)
            .where((k) => k.isRestricted)
            .map((k) => k.ageLabel)
            .toSet()
            .join(', ');
    final decision = await showDialog<_AgeDecision>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Row(children: [
          const Icon(Icons.shield_outlined, color: AppColors.warn),
          const SizedBox(width: 10),
          Text(context.l10n.payAgeTitle),
        ]),
        content: Text(_resto != null
            ? context.l10n.payAgeConfirmOrder
            : context.l10n.payAgeConfirmBasket(kinds)),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, _AgeDecision.cancelled),
              child: Text(context.l10n.commonCancel)),
          if (canOverride)
            TextButton(
                onPressed: () => Navigator.pop(context, _AgeDecision.overridden),
                child: Text(context.l10n.payAgeOverride)),
          OrbixButton(
              label: context.l10n.payAgeVerified,
              onPressed: () => Navigator.pop(context, _AgeDecision.verified)),
        ],
      ),
    );
    return decision ?? _AgeDecision.cancelled;
  }

  Future<void> _complete() async {
    // Single entry point for a POST that takes money, so the guard lives here
    // rather than only on the buttons. The call sites await dialogs (age check,
    // manager approval) before reaching the request, and _busy is false across
    // those gaps — so two taps could otherwise queue two runs of this method.
    if (_busy) return;
    var cart = ref.read(cartProvider);
    final app = ref.read(appControllerProvider);
    final session = app.shift;
    if (session == null) return;

    // A split payment: the amount still in the box is the last part, with or
    // without Add tender (Tulia 2026-11-02: split "haifanyi kazi").
    if (_tenders.isNotEmpty && _typed > 0) {
      setState(() {
        _tenders.add(PosTender(tenderType: _type, amount: _typed));
        _amountCtrl.clear();
      });
    }

    // Neither ever gives change: the bill got smaller since they were added.
    if (!_ambiguous &&
        _paidBy(TenderType.voucher) + _paidBy(TenderType.points) > _gross + 0.0001) {
      _dropPayment();
      showToast(context, context.l10n.offerNewTotal(formatAmount(_gross)));
      return;
    }

    // A quote does not live for ever. A retry of an unanswered sale goes as it was.
    if (_resto == null && !_ambiguous && !await _reprice()) return;
    if (!mounted) return;
    cart = ref.read(cartProvider);

    final hasUnpriced = _hasUnpriced;
    final knownGross = !hasUnpriced && _gross > 0;

    // Tender-coverage guard — only when the total is KNOWN (a fully-priced
    // basket). When a line has no preview price the total is indeterminate, so
    // we let the server price it rather than gate on a 0/partial preview.
    // G-44: on account the tenders may fall short — the rest is the credit.
    if (_onAccount && ref.read(offlineControllerProvider).offline) {
      showToast(context, creditNeedsOnlineMessage);
      return;
    }
    if (!_onAccount && knownGross && _tenders.isNotEmpty && _paid + 0.0001 < _gross) {
      showToast(context,
          context.l10n.payTenderedShort(formatAmount(_paid), formatAmount(_gross)));
      return;
    }
    if (!_onAccount && knownGross && _tenders.isEmpty && _typed > 0 && _typed + 0.0001 < _gross) {
      showToast(context,
          context.l10n.payTenderedShortSplit(formatAmount(_typed), formatAmount(_gross)));
      return;
    }

    // Age gate (ADR-0044 D-3a). Verified, or an explicit override by someone who
    // holds it (the server re-checks that permission); Cancel always stops.
    var ageVerified = false;
    if (_resto?.hasRestricted ?? cart.hasRestricted) {
      final decision =
          await _confirmAge(canOverride: app.can(Perms.saleAgeOverride));
      if (!mounted) return;
      if (decision == _AgeDecision.cancelled) {
        showToast(context, context.l10n.payAgeStopped);
        return;
      }
      ageVerified = decision == _AgeDecision.verified;
    }

    // Resolve the tenders to post. The single-CASH fast path is used ONLY when
    // no explicit tenders were added AND Cash is the selected type; a non-cash
    // type chosen without "Add tender" is booked under THAT type, never silently
    // recorded as cash.
    List<PosTender>? tenders;
    double? tendered;
    var onAccount = false;
    if (_deposit > 0 && _gross <= 0) {
      tenders = <PosTender>[]; // the deposit covers the bill: nothing to take
    } else if (_onAccount) {
      // On account: whatever is tendered now (possibly nothing), the rest on
      // the customer's account. Never the single-exact-cash fast path.
      if (_tenders.isNotEmpty) {
        tenders = List.of(_tenders);
      } else if (_typed > 0) {
        tenders = [PosTender(tenderType: _type, amount: _typed)];
      } else {
        tenders = <PosTender>[];
      }
      final cash = tenders
          .where((t) => t.tenderType == TenderType.cash)
          .fold(0.0, (s, t) => s + t.amount);
      tendered = cash > 0 ? cash : null;
      final paidNow = tenders.fold(0.0, (s, t) => s + t.amount);
      // Paid in full after all: an ordinary sale, nothing goes on account.
      onAccount = !knownGross || paidNow + 0.0001 < _gross;
      if (onAccount) {
        final credit = knownGross ? _gross - paidNow : null;
        if (credit == null || _onAccountConfirmed != credit) {
          final ok = await _confirmOnAccount(credit, cart.customer?.displayName ?? '');
          if (!ok || !mounted) return;
          _onAccountConfirmed = credit;
        }
      }
    } else if (_tenders.isNotEmpty) {
      tenders = _tenders;
      tendered = _cashPortion();
    } else if (_type == TenderType.cash) {
      tenders = null; // server settles one exact CASH payment (+ change)
      tendered = _typed > 0 ? _typed : (knownGross ? _gross : null);
      // Beside a deposit the cash part is spelled out: it is not the whole bill.
      if (_deposit > 0) {
        tenders = [PosTender(tenderType: TenderType.cash, amount: tendered ?? _gross)];
      }
    } else {
      final amt = _typed > 0 ? _typed : (knownGross ? _gross : 0.0);
      if (amt <= 0) {
        showToast(context, context.l10n.payEnterTypeAmount(_type.labelIn(context.l10n)));
        return;
      }
      tenders = [PosTender(tenderType: _type, amount: amt)];
      tendered = null;
    }

    // POS-G02: a mobile-money tender carries its transaction reference (as the
    // offline path always required) and a card tender its approval number when
    // the cashier has it, so a fake "I've paid" SMS can be traced and the
    // wallet statement matched to the sale.
    if (tenders != null) {
      final withRefs = await _withReferences(tenders);
      if (!mounted) return;
      if (withRefs == null) {
        showToast(context, context.l10n.payNoReference);
        return;
      }
      tenders = withRefs;
    }

    // Complimentary names who it was given to, and needs a manager unless the
    // cashier may approve discounts.
    final comp = (tenders ?? const <PosTender>[])
        .where((t) => t.tenderType == TenderType.complimentary)
        .fold(0.0, (s, t) => s + t.amount);
    if (comp > 0) {
      if (_compGivenTo == null) {
        final who = await askComplimentaryGivenTo(context);
        if (who == null || !mounted) return;
        _compGivenTo = who;
      }
      if (!app.can(Perms.discountOverride) && _compAuthoriserUid == null) {
        final approval = await showManagerApproval(context, ref,
            action: GatedAction.complimentary,
            detail: context.l10n.payCompApprovalDetail(formatAmount(comp), _compGivenTo!),
            correlationId: _txnId);
        if (approval == null || !mounted) return;
        final uid = approval.authoriserUid?.trim() ?? '';
        if (uid.isEmpty) {
          showToast(context, context.l10n.payApprovalNotApplied);
          return;
        }
        _compAuthoriserUid = uid;
      }
      tenders = [
        for (final t in tenders!)
          t.tenderType == TenderType.complimentary
              ? PosTender(
                  tenderType: t.tenderType,
                  amount: t.amount,
                  reference: _compGivenTo,
                  authorisedByUid: _compAuthoriserUid)
              : t,
      ];
    }

    final resto = _resto;
    if (resto != null) {
      await _payRestaurantOrder(resto, session.uid,
          tenders: tenders,
          tendered: tendered,
          ageVerified: ageVerified,
          onAccount: onAccount);
      return;
    }

    final body = cart.buildRequest(
      session.uid,
      tenders: tenders,
      tenderedAmount: tendered,
      ageVerified: ageVerified,
      capturedAt: _capturedAt,
      onAccount: onAccount,
      creditAuthorisedByUid: onAccount ? _creditAuthoriserUid : null,
    );

    setState(() {
      _busy = true;
      _ambiguous = false;
      _rejection = null;
      _serverDetail = null;
      _offerDiscountApproval = false;
      _offerCreditApproval = false;
      _expiredLines = const [];
      _dispensingCode = null;
    });
    final pendingStore = ref.read(pendingSaleStoreProvider);
    try {
      // Persist the key + the exact body BEFORE the POST. If the till dies
      // between the server's commit and the response, the next launch replays
      // this under the same key instead of re-ringing a second invoice.
      await pendingStore.save(PendingSale(
        txnId: _txnId,
        sessionUid: session.uid,
        body: body,
        startedAt: _capturedAt,
        amount: _gross,
        currency: cart.currency,
        tenderedAmount: tendered,
      ));
      final sale = ref.read(saleServiceProvider);
      final invoice = await sale.ring(body,
          idempotencyKey: _txnId, xRequestId: _txnId);
      // The sale is COMMITTED from here on. The basket must not be re-ringable,
      // so the key stays in the durable slot until the receipt has actually been
      // handed to the register. Clearing it here (which is what this code used to
      // do) opened the double-charge window: any exit between this point and the
      // pop below left a committed sale with a live basket AND no key, so the next
      // Pay minted a fresh _txnId and the server had nothing to dedupe against —
      // the whole basket posted twice.
      Receipt receipt;
      try {
        receipt = await sale.loadReceipt(invoice.uid,
            clientTxnId: _txnId, tenderedAmount: tendered);
      } catch (_) {
        receipt = Receipt(
            invoice: invoice,
            lines: const [],
            payments: const [],
            clientTxnId: _txnId,
            tenderedAmount: tendered);
      }
      receipt = receipt.withVouchers(tenders ?? const [], tillChange: _tillChange(tenders));
      // Hand the receipt back BEFORE releasing the slot. If the sheet was disposed
      // while the POST was in flight there is no route to pop, so the slot is left
      // armed on purpose: the next launch replays under the SAME key, gets the same
      // invoice back, and the sale is reconciled instead of duplicated.
      if (!mounted) return;
      await pendingStore.clear();
      if (!mounted) return;
      Navigator.of(context).pop(receipt);
    } on ApiException catch (e) {
      await _handleRingFailure(e, pendingStore);
    }
  }

  /// Pays a restaurant order: the server turns it into a POS sale (ADR-0065 D-8).
  ///
  /// No pending-sale slot is armed. The order itself is the durable record: it
  /// stays on the server until it is paid, the server locks it and refuses a
  /// second settlement, and Retry reuses [_txnId] so an ambiguous attempt
  /// returns the same sale instead of a new one.
  Future<void> _payRestaurantOrder(
    RestaurantCheckout resto,
    String sessionUid, {
    required List<PosTender>? tenders,
    required double? tendered,
    required bool ageVerified,
    bool onAccount = false,
  }) async {
    final cart = ref.read(cartProvider);
    final body = <String, dynamic>{
      'sessionUid': sessionUid,
      'customerId': cart.customer?.id,
      'currency': cart.currency,
      if (onAccount || _deposit > 0)
        'tenders': (tenders ?? const <PosTender>[]).map((t) => t.toJson()).toList()
      else if (tenders != null && tenders.isNotEmpty)
        'tenders': tenders.map((t) => t.toJson()).toList(),
      // G-44: charge to the customer's account at bill payment.
      if (onAccount) 'onAccount': true,
      if (onAccount) 'creditAuthorisedByUid': ?_creditAuthoriserUid,
      'tenderedAmount': ?tendered,
      'expectedTotal': _quote?.grossTotal ?? resto.total,
      'ageVerified': ageVerified,
      'discountPercent': ?_discPercent,
      'discountAmount': ?_discAmount,
      'discountAuthorisedByUid': ?_discAuthoriserUid,
      'expiredAuthorisedByUid': ?_expiredAuthoriserUid,
      if (_deposit > 0) 'useDeposit': true,
      if (_tips.isNotEmpty) 'tips': [for (final t in _tips) t.toJson()],
    };
    setState(() {
      _offerExpiredBill = false;
      _busy = true;
      _ambiguous = false;
      _rejection = null;
      _serverDetail = null;
      _offerDiscountApproval = false;
      _offerCreditApproval = false;
    });
    try {
      await _rememberKey(resto.order.uid, _txnId);
      final paid = await ref
          .read(restaurantServiceProvider)
          .pay(resto.order.uid, body, idempotencyKey: _txnId);
      await _rememberKey(resto.order.uid, null);
      final sale = ref.read(saleServiceProvider);
      Receipt receipt;
      try {
        receipt = await sale.loadReceipt(paid.invoice.uid,
            clientTxnId: _txnId, tenderedAmount: tendered);
      } catch (_) {
        receipt = Receipt(
            invoice: paid.invoice,
            lines: const [],
            payments: const [],
            clientTxnId: _txnId,
            tenderedAmount: tendered);
      }
      if (!mounted) return;
      Navigator.of(context).pop(receipt.withVouchers(tenders ?? const [],
          tillChange: _tillChange(tenders), cashTip: cashTips(_tips)));
    } on ApiException catch (e) {
      await _handleRingFailure(e, null);
    }
  }

  /// Prices the basket again when its price is gone or old. False when there is
  /// no price, or the total moved: the payment taken was for another total.
  Future<bool> _reprice() async {
    final before = _gross;
    setState(() => _busy = true);
    final problem = await ref.read(basketOffersProvider.notifier).ensure();
    if (!mounted) return false;
    setState(() => _busy = false);
    if (problem != null) {
      showToast(context, problem);
      return false;
    }
    if ((_gross - before).abs() < 0.0001) return true;
    _dropPayment();
    showToast(context, context.l10n.offerNewTotal(formatAmount(_gross)));
    return false;
  }

  void _dropPayment() => setState(() {
        _tenders.clear();
        _amountCtrl.clear();
        _refAnswers.clear();
        _onAccountConfirmed = null;
      });

  /// Decides what the refusal means for the till.
  ///
  /// **This is the K11 defect.** The old rule was "409 = undecided, keep the
  /// pending slot" — and until K11 the server answered 409 for four different
  /// things, including a plain first-attempt business rejection. So a cashier
  /// who under-tendered, or hit an out-of-stock line, armed a durable "pending
  /// sale" for an attempt that had never been in flight at all: a ghost that
  /// then blocked the till on every subsequent Pay, forever, with nothing to
  /// find on the server.
  ///
  /// The slot is now armed for genuinely ambiguous outcomes ONLY:
  ///
  /// * no response at all (timeout / connection drop) — the request may or may
  ///   not have reached the server;
  /// * a 5xx, which can arrive after the row committed;
  /// * `IN_FLIGHT`, which means an attempt under this key really is running.
  ///
  /// `REJECTED` (nothing was written) and `STALE_REPLAY` (too old to complete)
  /// are definite: the slot is dropped and the basket stays on screen to be
  /// fixed. Branching is on the machine-readable code and the status — never on
  /// the message.
  Future<void> _handleRingFailure(
      ApiException e, PendingSaleStore? pendingStore) async {
    final status = PosSaleFlowStatus.resolve(e.code, e.statusCode);
    // "Nothing was written" is a claim only the SERVER may make, via an explicit
    // REJECTED or STALE_REPLAY verdict. Anything else — a proxy that rewrote a 502
    // into a 4xx, a 401 the refresh could not repair, a response we failed to parse
    // — is an unknown outcome that can sit on top of a commit. Treating those as
    // definite refusals cleared the key and told the cashier nothing was charged,
    // which is precisely the instruction that produced a second invoice.
    final declaredNoWrite = status == PosSaleFlowStatus.rejected ||
        status == PosSaleFlowStatus.staleReplay;
    final undecided = !declaredNoWrite ||
        e.isAmbiguousWrite ||
        status == PosSaleFlowStatus.inFlight;
    if (!undecided) {
      await pendingStore?.clear();
      final order = widget.restaurant?.order;
      if (order != null) await _rememberKey(order.uid, null);
    }
    if (!mounted) return;

    final expired = status == PosSaleFlowStatus.rejected && isExpiredRefusal(e.errorCode);
    final expiredLines = expired && _resto == null
        ? await linesNeedingExpiredApproval(ref, e.message)
        : const <CartLine>[];
    if (!mounted) return;

    // Offer the manager-approval path only for an explicit business REJECTED,
    // and only when there is in fact an unapproved discount it could be about.
    // Offering it after a 403 or a validation error would be a guess dressed up
    // as a remedy — the till does not know the ceiling and must not pretend to.
    // Never for a refusal the server pinned on another rule (an item not on this
    // branch's menu, ADR-0073): the server's own words are the whole answer.
    final canApprove = !expired && refusalOffersDiscountApproval(
      status: status,
      errorCode: e.errorCode,
      hasUnapprovedDiscount: _resto == null
          ? ref.read(cartProvider).linesNeedingDiscountApproval.isNotEmpty ||
              ref.read(cartProvider).billDiscountUnapproved
          : (_quote?.discountTotal ?? 0) > 0 && _discAuthoriserUid == null,
    );
    // A refused complimentary approval is asked for again on the next attempt.
    if (!undecided) _compAuthoriserUid = null;

    // G-44: credit refusals. Over the limit → a manager may approve it; an
    // approval that did not check out is dropped so another can be asked for;
    // a walk-in or an account on hold has no remedy at the till, so "On
    // account" is switched off and the balance re-read.
    if (soldOutCodeOf(e) != null) unawaited(ref.read(soldOutProvider.notifier).refresh());
    final code = e.errorCode;
    final canApproveCredit =
        !undecided && refusalOffersCreditApproval(status: status, errorCode: code);
    if (!undecided && code == kCreditApprovalRefused) _creditAuthoriserUid = null;
    if (!undecided && (code == kCreditOnHold || code == kCreditWalkIn)) {
      _onAccount = false;
      _onAccountConfirmed = null;
      final uid = ref.read(cartProvider).customer?.uid;
      if (uid != null) ref.invalidate(customerAccountProvider(uid));
    }

    // ERP ADR-0086: an offer began, ended or ran out since the price was shown.
    // Nothing was written: show the new total and take the payment again.
    String? moved;
    if (_resto == null && !undecided && (code == kPriceChanged || code == kOffersOff)) {
      final offers = ref.read(basketOffersProvider.notifier);
      if (code == kOffersOff) {
        ref.read(cartProvider.notifier).setBillDiscount(null);
        await offers.refresh(force: true);
      }
      offers.priceChanged();
      final problem = await offers.ensure();
      if (!mounted) return;
      _dropPayment();
      moved = problem ?? context.l10n.offerNewTotal(formatAmount(_gross));
    }

    // ERP ADR-0086: a refused voucher or points come off the payment, so the
    // cashier takes that part another way.
    if (!undecided && (isVoucherRefusal(code) || isPointsRefusal(code))) {
      final type = isVoucherRefusal(code) ? TenderType.voucher : TenderType.points;
      _tenders.removeWhere((t) => t.tenderType == type);
      ref.invalidate(
          rewardsProvider(rewardsCustomerId(ref.read(cartProvider).customer,
              ref.read(appControllerProvider).defaultCustomer)));
    }

    setState(() {
      _busy = false;
      _ambiguous = undecided;
      _rejection = undecided ? null : moved ?? e.message;
      // Keep the server's own words either way. When the outcome is undecided the
      // banner above still leads with "press Retry"; this only preserves the
      // explanation that used to be dropped on the floor.
      // With no answer at all the ERP said nothing, so do not quote it.
      _serverDetail = !undecided
          ? null
          : e.statusCode == null
              ? e.message
              : context.l10n.payServerSaid(e.message);
      _offerDiscountApproval = canApprove;
      _offerCreditApproval = canApproveCredit;
      _expiredLines = expiredLines;
      _dispensingCode = _resto == null && !undecided && isDispensingRefusal(e.errorCode)
          ? e.errorCode
          : null;
      _offerExpiredBill = _resto != null &&
          status == PosSaleFlowStatus.rejected &&
          e.errorCode == kExpiredStockApprovalRequired;
    });
    if (status == PosSaleFlowStatus.staleReplay) {
      showToast(context, context.l10n.payBasketTooOld);
      return;
    }
    if (!e.isAmbiguousWrite) showToast(context, moved ?? e.message);
  }

  /// Asks a manager to authorise the discounts the server would not take on the
  /// cashier's authority alone (K7), then retries under the SAME key.
  ///
  /// The approval is stamped on the specific lines named in the prompt, not on
  /// the sale: a basket may hold one heavily discounted item and nine ordinary
  /// ones, and a sale-level flag would let one approval wave the rest through.
  /// The server independently re-resolves the named manager and requires them
  /// to genuinely hold the override in this invoice's company, so what travels
  /// on the wire is a pointer to an approval, never the approval itself.
  Future<void> _approveDiscountsAndRetry() async {
    // The button is disabled on _busy, but _busy is false while this awaits the
    // manager prompt — so without this the cashier can stack two approval dialogs
    // and two retries. Hide the affordance for the rest of this attempt instead.
    if (_busy || !_offerDiscountApproval) return;
    setState(() => _offerDiscountApproval = false);
    if (_resto != null) {
      final approval = await showManagerApproval(context, ref,
          action: GatedAction.discountOverride,
          detail: context.l10n.payDiscountApprovalDetail(formatAmount(_quote?.discountTotal ?? 0)),
          correlationId: _txnId);
      if (approval == null || !mounted) return;
      final uid = approval.authoriserUid?.trim() ?? '';
      if (uid.isEmpty) {
        showToast(context, context.l10n.payApprovalNotApplied);
        return;
      }
      setState(() {
        _discAuthoriserUid = uid;
        _rejection = null;
        _serverDetail = null;
      });
      showToast(context, context.l10n.payApprovedBy(approval.approverLabel), ok: true);
      await _complete();
      return;
    }
    final cart = ref.read(cartProvider);
    final lines = cart.linesNeedingDiscountApproval;
    final bill = cart.billDiscountUnapproved ? cart.billDiscount : null;
    if (lines.isEmpty && bill == null) return;
    final detail = [
      for (final l in lines)
        context.l10n.payDiscountLineDetail(l.product.name, formatAmount(l.lineDiscountAmount)),
      if (bill != null)
        context.l10n.billDiscApproval(formatAmount(cart.quote?.billDiscountAmount ?? 0),
            bill.reason.labelIn(context.l10n)),
    ].join('\n');
    final approval = await showManagerApproval(
      context,
      ref,
      action: GatedAction.discountOverride,
      detail: detail,
      correlationId: _txnId,
    );
    if (approval == null || !mounted) return;
    final uid = approval.authoriserUid?.trim() ?? '';
    if (uid.isEmpty) {
      // Cannot happen against a correct server (an approval always names its
      // approver) — but stamping a blank uid would read to the server as "no
      // approval supplied", i.e. the same refusal with an extra round trip.
      showToast(context, context.l10n.payApprovalNotApplied);
      return;
    }
    final ctrl = ref.read(cartProvider.notifier);
    for (final l in lines) {
      ctrl.setDiscountAuthorisation(l.localId, uid, approval.approverLabel);
    }
    if (bill != null) ctrl.approveBillDiscount(uid);
    setState(() {
      _rejection = null;
      _serverDetail = null;
      _offerDiscountApproval = false;
    });
    showToast(context, context.l10n.payApprovedBy(approval.approverLabel), ok: true);
    await _complete();
  }

  /// Confirms the amount going on the customer's account. [credit] is null
  /// when the total is not known yet (an item has no preview price).
  Future<bool> _confirmOnAccount(double? credit, String customer) async {
    final cur = ref.read(cartProvider).currency;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.payOnAccountTitle),
        content: Text(credit == null
            ? context.l10n.payOnAccountBodyUnknown(
                customer.isEmpty ? context.l10n.payTheCustomer : customer)
            : context.l10n.payOnAccountBody(formatMoneyParts(credit, cur),
                customer.isEmpty ? context.l10n.payTheCustomer : customer)),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(context.l10n.commonCancel)),
          OrbixButton(
              label: context.l10n.payPutOnAccount,
              onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    return ok ?? false;
  }

  /// Asks a manager to approve putting this sale on account although it takes
  /// the customer over their credit limit (G-44), then retries under the SAME
  /// key. The server re-checks the named manager against
  /// `SALES.CREDIT.OVERRIDE` in this company; an account on hold has no
  /// approval path at all.
  Future<void> _approveCreditAndRetry() async {
    if (_busy || !_offerCreditApproval) return;
    setState(() => _offerCreditApproval = false);
    final cart = ref.read(cartProvider);
    final credit = _onAccountConfirmed;
    final approval = await showManagerApproval(context, ref,
        action: GatedAction.creditOverride,
        detail: context.l10n.payCreditApprovalDetail(
            cart.customer?.displayName ?? context.l10n.payCustomerFallback,
            credit == null
                ? context.l10n.payTheUnpaidRest
                : formatMoneyParts(credit, cart.currency)),
        correlationId: _txnId);
    if (approval == null || !mounted) return;
    final uid = approval.authoriserUid?.trim() ?? '';
    if (uid.isEmpty) {
      showToast(context, context.l10n.payApprovalNotApplied);
      return;
    }
    setState(() {
      _creditAuthoriserUid = uid;
      _rejection = null;
      _serverDetail = null;
    });
    showToast(context, context.l10n.payApprovedBy(approval.approverLabel), ok: true);
    await _complete();
  }

  /// Reopens the medicines after the server refused one, then retries under the
  /// SAME key: nothing was written.
  Future<void> _fixDispensingAndRetry() async {
    final code = _dispensingCode;
    if (_busy || code == null) return;
    setState(() => _dispensingCode = null);
    final before = ref.read(cartProvider).previewSubtotal;
    final again = await fixDispensing(context, ref, code);
    if (!mounted) return;
    if (!again) {
      setState(() => _dispensingCode = code);
      return;
    }
    // A prescription may have added medicines: the payment was for another total.
    if (ref.read(cartProvider).previewSubtotal != before) {
      setState(() {
        _tenders.clear();
        _amountCtrl.clear();
        _rejection = null;
        _serverDetail = null;
      });
      showToast(context, context.l10n.pharmTotalChanged);
      return;
    }
    setState(() {
      _rejection = null;
      _serverDetail = null;
    });
    await _complete();
  }

  /// Asks a manager to approve selling the expired lines, then retries under
  /// the SAME key. The server re-checks the manager.
  Future<void> _approveExpiredAndRetry() async {
    if (_busy) return;
    if (_offerExpiredBill) {
      setState(() => _offerExpiredBill = false);
      final approval = await showManagerApproval(context, ref,
          action: GatedAction.expiredStock,
          detail: _rejection ?? '',
          correlationId: _txnId);
      if (approval == null || !mounted) return;
      final uid = approval.authoriserUid?.trim() ?? '';
      if (uid.isEmpty) {
        showToast(context, context.l10n.payApprovalNotApplied);
        return;
      }
      setState(() {
        _expiredAuthoriserUid = uid;
        _rejection = null;
        _serverDetail = null;
      });
      showToast(context, context.l10n.payApprovedBy(approval.approverLabel), ok: true);
      await _complete();
      return;
    }
    if (_expiredLines.isEmpty) return;
    final lines = _expiredLines;
    setState(() => _expiredLines = const []);
    final approved = await approveExpiredLines(context, ref, lines, correlationId: _txnId);
    if (!approved || !mounted) return;
    setState(() {
      _rejection = null;
      _serverDetail = null;
    });
    await _complete();
  }

  /// [tenders] with a reference on each mobile-money (required) and card
  /// (optional) tender, asking for any not given yet. Null when the cashier
  /// cancelled a required one — nothing is posted then.
  Future<List<PosTender>?> _withReferences(List<PosTender> tenders) async {
    final out = <PosTender>[];
    for (var i = 0; i < tenders.length; i++) {
      final t = tenders[i];
      final required = tenderReferenceRequired(t.tenderType);
      if (required == null || tenderReferenceOf(t) != null) {
        out.add(t);
        continue;
      }
      final key = '${t.tenderType.wire}|${t.amount}|$i';
      var answer = _refAnswers[key];
      if (answer == null) {
        answer = await askTenderReference(context,
            type: t.tenderType,
            amount: t.amount,
            currency: ref.read(cartProvider).currency,
            required: required);
        if (answer == null || !mounted) return null;
        _refAnswers[key] = answer;
      }
      out.add(answer.isEmpty ? t : withTenderReference(t, answer));
    }
    return out;
  }

  double? _cashPortion() {
    final cash = _tenders
        .where((t) => t.tenderType == TenderType.cash)
        .fold(0.0, (s, t) => s + t.amount);
    return cash > 0 ? cash : null;
  }

  // ---------------------------------------------------------------- build

  @override
  Widget build(BuildContext context) {
    final change = _changePreview();
    // barrierDismissible:false stops a click-away, and the X button is disabled
    // while _busy — but neither blocks the Esc key, which pops a Flutter dialog by
    // default on desktop. Esc pressed during a slow POST disposed this State mid
    // sale, which is one of the ways a committed sale used to lose its sheet. The
    // route stays put until the request settles.
    final screen = MediaQuery.sizeOf(context);
    // A phone: one column that scrolls. A phone held sideways: both sides, each
    // scrolling. A till or a tablet: the sheet as it always was.
    final narrow = screen.width < 760;
    // A small shop monitor (1024x600 less the title bar): both sides, nothing hidden.
    final tight = screen.width >= 960 && screen.height < 720;
    final short = screen.height < 600 && !tight;
    final Widget body;
    if (tight) {
      body = Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(
              child: _withNotice(SingleChildScrollView(child: _left(change, compact: true)))),
          SizedBox(width: 440, child: _tightRight()),
        ],
      );
    } else if (narrow) {
      // Complete sale stays pinned under the scrolling part, never below the fold.
      body = Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Flexible(
            child: SingleChildScrollView(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  _left(change, compact: true),
                  _right(compact: true, below: true, actions: false),
                ],
              ),
            ),
          ),
          ..._pinnedNotice(math.max(180, screen.height * .4)),
          Container(
            padding: const EdgeInsets.fromLTRB(14, 10, 14, 14),
            decoration: const BoxDecoration(
                border: Border(top: BorderSide(color: AppColors.line))),
            child: _actions(),
          ),
        ],
      );
    } else if (short) {
      body = Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(
              child: _withNotice(SingleChildScrollView(child: _left(change, compact: true)))),
          SizedBox(
            width: 320,
            child: Column(
              children: [
                Expanded(
                    child: SingleChildScrollView(child: _right(compact: true, actions: false))),
                Container(
                  padding: const EdgeInsets.fromLTRB(14, 8, 14, 12),
                  decoration: const BoxDecoration(
                      border: Border(
                          left: BorderSide(color: AppColors.line),
                          top: BorderSide(color: AppColors.line))),
                  child: _actions(),
                ),
              ],
            ),
          ),
        ],
      );
    } else {
      // A named customer's balance strip plus a refusal or an "unsure" banner (with the
      // manager-approval button under it) can be taller than the 620 sheet: the column then
      // scrolls, with the tender list at its natural height, so no button falls off the bottom.
      final customer = ref.read(cartProvider).customer;
      final crowded = _rejection != null ||
          _ambiguous ||
          _hasExtras ||
          (_resto == null && ref.read(basketOffersProvider).enabled) ||
          (_rewards?.any ?? false) ||
          (customer != null && !customer.isWalkIn);
      body = Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(
              child: _withNotice(crowded
                  ? SingleChildScrollView(child: _left(change, shrinkList: true))
                  : _left(change))),
          SizedBox(width: 320, child: _right()),
        ],
      );
    }
    final sheet = PopScope(
      canPop: !_busy,
      child: Dialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        insetPadding: narrow || short || tight
            ? const EdgeInsets.all(8)
            : const EdgeInsets.symmetric(horizontal: 40, vertical: 24),
        child: ConstrainedBox(
          // A phone gets the whole height; elsewhere the sheet keeps its size.
          constraints: BoxConstraints(
              maxWidth: tight ? 980 : 840, maxHeight: narrow ? screen.height : 620),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              _header(tight: tight),
              Flexible(child: body),
            ],
          ),
        ),
      ),
    );
    return CustomerDisplayTotal(
        amount: _hasUnpriced ? null : _gross,
        currency: ref.read(cartProvider).currency,
        child: sheet);
  }

  /// The change on [tenders], spelled-out payments only: one plain cash payment
  /// is worked out from the receipt itself.
  double? _tillChange(List<PosTender>? tenders) => tenders == null || _hasUnpriced
      ? null
      : math.max(0, tenders.fold(0.0, (s, t) => s + t.amount) - _gross);

  double _changePreview() {
    // Total is indeterminate while a line has no preview price — don't show a
    // change figure computed against a 0/partial total.
    if (_hasUnpriced) return 0;
    if (_tenders.isEmpty) {
      return (_typed - _gross).clamp(0, double.infinity);
    }
    return (_paid - _gross).clamp(0, double.infinity);
  }

  /// Why the sale did not go through, or that nobody knows yet. Always in sight,
  /// under the scrolling part: "nothing was charged" must never be below the fold.
  List<Widget> _pinnedNotice(double maxHeight) {
    if (!_ambiguous && _rejection == null) return const [];
    return [
      Container(
        key: const Key('pay-notice'),
        constraints: BoxConstraints(maxHeight: maxHeight),
        decoration:
            const BoxDecoration(border: Border(top: BorderSide(color: AppColors.line))),
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(14, 10, 14, 10),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (_ambiguous) ...[
                _ambiguousBanner(),
                if (_serverDetail != null && _serverDetail!.trim().isNotEmpty) ...[
                  const SizedBox(height: 6),
                  _serverDetailNote(_serverDetail!),
                ],
                _finishOfflineOffer(),
              ],
              if (_rejection != null) _rejectedBanner(_rejection!),
            ],
          ),
        ),
      ),
    ];
  }

  Widget _withNotice(Widget left) => LayoutBuilder(
        builder: (context, box) => Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Expanded(child: left),
            ..._pinnedNotice(math.max(math.min(180, box.maxHeight * .7), box.maxHeight * .5)),
          ],
        ),
      );

  Widget _header({bool tight = false}) {
    return Container(
      padding: EdgeInsets.symmetric(horizontal: 20, vertical: tight ? 0 : 16),
      decoration: const BoxDecoration(
          border: Border(bottom: BorderSide(color: AppColors.line))),
      child: Row(
        children: [
          Expanded(
            child: Text(
              _resto == null
                  ? context.l10n.payTitle
                  : _resto!.order.waiterName.isEmpty
                      ? context.l10n.payTitleOrder(_resto!.order.whereIn(context.l10n), _resto!.order.orderNumber)
                      : context.l10n.payTitleOrderWaiter(_resto!.order.whereIn(context.l10n),
                          _resto!.order.orderNumber, _resto!.order.waiterName),
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
          ),
          IconButton(
            onPressed: _busy ? null : () => Navigator.pop(context),
            icon: const Icon(Icons.close),
          ),
        ],
      ),
    );
  }

  /// [compact]: the sheet scrolls, so nothing in it may claim the leftover height.
  Widget _left(double change, {bool compact = false, bool shrinkList = false}) {
    final cart = ref.watch(cartProvider);
    return Padding(
      padding: EdgeInsets.all(compact ? 14 : 20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Container(
            padding: const EdgeInsets.all(16),
            decoration: BoxDecoration(
                color: AppColors.brandSoft, borderRadius: AppRadii.brLg),
            child: Column(
              children: [
                Text(context.l10n.payAmountDue(cart.currency),
                    style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: AppColors.brandD)),
                NumText(formatAmount(_gross),
                    alignment: Alignment.center,
                    style: const TextStyle(
                        fontSize: 32,
                        fontWeight: FontWeight.w800,
                        color: AppColors.brandD,
                        fontFeatures: kTabular)),
              ],
            ),
          ),
          const SizedBox(height: 16),
          _tenderTypes(),
          _rewardButtons(),
          const SizedBox(height: 14),
          if (compact || shrinkList)
            _tenderList(shrink: true)
          else
            Expanded(child: _tenderList()),
          _accountSection(cart.customer),
          const Divider(),
          ..._chargeRows(),
          _summaryRow(context.l10n.payTotal, _billTotal, bold: true),
          if (_resto == null && (cart.quote?.offerSaving ?? 0) > 0)
            _summaryRow(context.l10n.offerYouSaved, cart.quote!.offerSaving, accent: true),
          ..._depositRows(),
          _summaryRow(context.l10n.payPaid, _paid),
          if (_onAccount && _onAccountPreview > 0)
            _summaryRow(context.l10n.payOnAccount, _onAccountPreview, bold: true)
          else if (_tenders.isNotEmpty && !_hasUnpriced && _remaining > 0)
            _summaryRow(context.l10n.payRemaining, _remaining, bold: true),
          if (change > 0) _summaryRow(context.l10n.payChange, change, accent: true),
          ..._tipRows(change),
        ],
      ),
    );
  }

  bool get _hasExtras {
    final c = _charges;
    return (_resto?.tips ?? false) ||
        (c != null && (c.serviceAmount > 0 || c.deliveryFee > 0 || c.depositAvailable > 0));
  }

  /// What the bill carries on top of the food. The total includes it.
  List<Widget> _chargeRows() {
    final c = _charges;
    if (c == null) return const [];
    return [
      if (c.serviceAmount > 0)
        _summaryRow(
            context.l10n.payServiceCharge(
                formatAmount(c.servicePercent, decimals: c.servicePercent % 1 == 0 ? 0 : 2)),
            c.serviceAmount),
      if (c.deliveryFee > 0) _summaryRow(context.l10n.payDeliveryFee, c.deliveryFee),
    ];
  }

  /// The guests' booking deposit, and what is left to pay after it.
  List<Widget> _depositRows() {
    final held = _charges?.depositAvailable ?? 0;
    if (held <= 0) return const [];
    return [
      SwitchListTile(
        key: const Key('pay-use-deposit'),
        dense: true,
        contentPadding: EdgeInsets.zero,
        value: _useDeposit,
        onChanged: _busy || _ambiguous
            ? null
            : (v) => setState(() {
                  _useDeposit = v;
                  // The amount to pay changed: what was keyed is dropped.
                  _tenders.clear();
                  _amountCtrl.clear();
                }),
        title: Text(context.l10n.payUseDeposit(formatAmount(held)),
            style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600)),
      ),
      if (_deposit > 0) ...[
        _summaryRow(context.l10n.payDepositUsed, -_deposit),
        _summaryRow(context.l10n.payLeftToPay, _gross, bold: true),
      ],
    ];
  }

  /// The tip, beside the bill and never in it. The change is worked out first;
  /// a cash tip then comes out of it, or is collected on top.
  List<Widget> _tipRows(double change) {
    if (!(_resto?.tips ?? false)) return const [];
    final t = context.l10n;
    final cash = cashTips(_tips);
    return [
      Row(children: [
        Expanded(
          child: Text(
              _tips.isEmpty ? t.tipTitle : t.payTipAmount(formatAmount(tipTotal(_tips))),
              style: const TextStyle(
                  fontSize: 14, fontWeight: FontWeight.w600, color: AppColors.ink2)),
        ),
        TextButton.icon(
          key: const Key('pay-tip'),
          onPressed: _busy || _ambiguous ? null : _askTip,
          icon: const Icon(Icons.volunteer_activism_outlined, size: 16),
          label: Text(_tips.isEmpty ? t.commonAdd : t.payDiscountChange),
        ),
      ]),
      if (cash > 0)
        change >= cash
            ? _summaryRow(t.payChangeAfterTip, change - cash, accent: true)
            : _summaryRow(t.payCollectTip, cash - change),
    ];
  }

  Future<void> _askTip() async {
    final tips = await askTips(context,
        total: _billTotal, currency: ref.read(cartProvider).currency, initial: _tips);
    if (tips != null && mounted) setState(() => _tips = tips);
  }

  /// G-44: the named customer's balance and the "On account" switch. Nothing
  /// for the walk-in; a plain note when credit is not possible.
  Widget _accountSection(Customer? customer) {
    if (customer == null || customer.isWalkIn) return const SizedBox.shrink();
    final offline = ref.watch(offlineControllerProvider).offline;
    final account = (offline || customer.uid.isEmpty)
        ? null
        : ref.watch(customerAccountProvider(customer.uid)).value;
    final verdict = onAccountAvailability(
        offline: offline, customerKind: customer.customerKind, account: account);
    // An option that disappeared (went offline, account put on hold) is off.
    if (!verdict.available && _onAccount) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) setState(() => _onAccount = false);
      });
    }
    return Padding(
      padding: const EdgeInsets.only(top: 6),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          CustomerAccountStrip(customer: customer, allowPayment: false),
          if (verdict.available)
            SwitchListTile(
              key: const Key('pay-on-account'),
              dense: true,
              contentPadding: EdgeInsets.zero,
              value: _onAccount,
              onChanged: _busy
                  ? null
                  : (v) => setState(() {
                        _onAccount = v;
                        _onAccountConfirmed = null;
                        _offerCreditApproval = false;
                      }),
              title: Text(context.l10n.payOnAccountSwitch,
                  style: const TextStyle(fontSize: 13.5, fontWeight: FontWeight.w600)),
              subtitle: Text(context.l10n.payOnAccountSwitchHint,
                  style: const TextStyle(fontSize: 11.5)),
            )
          else if (verdict.note != null)
            Padding(
              padding: const EdgeInsets.only(top: 6),
              child: Text(verdict.note!,
                  key: const Key('pay-on-account-note'),
                  style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
            ),
        ],
      ),
    );
  }

  Widget _tenderTypes() {
    return Row(
      children: TenderType.selectable.map((t) {
        final active = _type == t;
        final icon = tenderIcon(t);
        return Expanded(
          child: Padding(
            padding: const EdgeInsets.only(right: 8),
            child: InkWell(
              borderRadius: AppRadii.brSm,
              onTap: () => setState(() => _type = t),
              child: Container(
                padding: const EdgeInsets.symmetric(vertical: 12),
                decoration: BoxDecoration(
                  color: active ? AppColors.brandSoft : AppColors.panel,
                  borderRadius: AppRadii.brSm,
                  border: Border.all(
                      color: active ? AppColors.brand : AppColors.line2,
                      width: 1.5),
                ),
                child: Column(
                  children: [
                    Icon(icon,
                        size: 18,
                        color: active ? AppColors.brandD : AppColors.ink2),
                    const SizedBox(height: 4),
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(t.labelIn(context.l10n),
                          style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w600,
                              color: active ? AppColors.brandD : AppColors.ink2)),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
      }).toList(),
    );
  }

  Widget _tenderList({bool shrink = false}) {
    if (_tenders.isEmpty) {
      return Center(
        child: Padding(
          padding: EdgeInsets.symmetric(vertical: shrink ? 6 : 0),
          child: Text(shrink ? context.l10n.payNoTenders : context.l10n.payNoTendersArrow,
              style: const TextStyle(color: AppColors.ink3)),
        ),
      );
    }
    return ListView.builder(
      shrinkWrap: shrink,
      physics: shrink ? const NeverScrollableScrollPhysics() : null,
      itemCount: _tenders.length,
      itemBuilder: (context, i) {
        final t = _tenders[i];
        return Container(
          margin: const EdgeInsets.only(bottom: 8),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(
            color: AppColors.panel2,
            borderRadius: AppRadii.brSm,
            border: Border.all(color: AppColors.line),
          ),
          child: Row(
            children: [
              Text(
                  t.voucherLast4 == null
                      ? t.tenderType.labelIn(context.l10n)
                      : '${t.tenderType.labelIn(context.l10n)} ··${t.voucherLast4}',
                  style: const TextStyle(
                      color: AppColors.ink2, fontWeight: FontWeight.w600)),
              const SizedBox(width: 10),
              Expanded(
                child: NumText(formatAmount(t.amount),
                    style: numStyle(weight: FontWeight.w700)),
              ),
              const SizedBox(width: 10),
              InkWell(
                onTap: () => _removeTender(i),
                child: const Icon(Icons.close, size: 16, color: AppColors.ink3),
              ),
            ],
          ),
        );
      },
    );
  }

  Widget _summaryRow(String label, double value,
      {bool bold = false, bool accent = false}) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 3),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Text(label,
              style: TextStyle(
                  color: accent ? AppColors.payD : AppColors.ink2,
                  fontWeight: bold ? FontWeight.w800 : FontWeight.w600,
                  fontSize: bold ? 18 : 14)),
          const SizedBox(width: 8),
          Flexible(
            child: NumText(formatAmount(value),
                style: numStyle(
                    size: bold ? 18 : 14,
                    weight: bold ? FontWeight.w800 : FontWeight.w700,
                    color: accent ? AppColors.payD : AppColors.ink)),
          ),
        ],
      ),
    );
  }

  Widget _ambiguousBanner() {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: AppColors.warnSoft,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: const Color(0xFFFDE68A)),
      ),
      // Read by a cashier mid-sale, with a customer waiting: say what to do, not what
      // went wrong internally. The reassurance is the important part — retrying looks
      // like the risky choice and is in fact the safe one.
      child: Text(
        context.l10n.payAmbiguous,
        style: const TextStyle(
            color: AppColors.warn, fontSize: 12.5, fontWeight: FontWeight.w600),
      ),
    );
  }

  /// ERP ADR-0068: the connection died under this sale and the probe confirmed
  /// the server is gone. On a till allowed offline the cashier may finish the
  /// sale offline, under the SAME key — so if the attempt did reach the server,
  /// the sync answers ALREADY_POSTED instead of charging twice.
  Widget _finishOfflineOffer() {
    final s = ref.watch(offlineControllerProvider);
    if ((_resto != null && s.restaurantMain != true) ||
        !s.serverDown ||
        !s.tillAllowed ||
        _busy) {
      return const SizedBox.shrink();
    }
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: OrbixButton(
        label: context.l10n.payFinishOffline,
        icon: Icons.cloud_off,
        kind: BtnKind.ghost,
        block: true,
        onPressed: () {
          _offlineHandoffKey = _txnId;
          Navigator.of(context).pop();
        },
      ),
    );
  }

  /// The server's own words, under the ambiguous banner — supporting detail, in a
  /// quieter voice, never the headline.
  ///
  /// Deliberately NOT styled as an error and deliberately second. The cashier's
  /// instruction is still "press Retry", because the outcome really is unknown and
  /// retrying under the same key is still the safe move. This line is for the
  /// person called over when retrying keeps failing: without it they see only
  /// "no answer from the ERP" and start looking at the network, when the response
  /// said something as specific as "this product has no price yet".
  Widget _serverDetailNote(String message) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Padding(
          padding: EdgeInsets.only(top: 1, right: 6),
          child: Icon(Icons.info_outline, size: 13, color: AppColors.ink2),
        ),
        Expanded(
          child: Text(
            message,
            style: const TextStyle(
                color: AppColors.ink2, fontSize: 11.5, height: 1.35),
          ),
        ),
      ],
    );
  }

  /// Shown when the ERP definitely refused the sale. The wording leads with the
  /// reassurance that matters at a till with a customer waiting — nothing was
  /// charged — because a refusal that looks ambiguous is what makes a cashier
  /// ring it a second time "to be sure".
  Widget _rejectedBanner(String message) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: AppColors.dangerSoft,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: const Color(0xFFFECACA)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(message,
              style: const TextStyle(
                  color: AppColors.danger,
                  fontSize: 12.5,
                  fontWeight: FontWeight.w600)),
          const SizedBox(height: 4),
          // Only promise "nothing was charged" for a refusal the server declared.
          // This banner is now reached only on REJECTED/STALE_REPLAY; every other
          // failure routes to the ambiguous banner, which says to press Retry.
          Text(context.l10n.payNothingCharged,
              style: const TextStyle(color: AppColors.ink2, fontSize: 11.5)),
          if (_dispensingCode != null) ...[
            const SizedBox(height: 8),
            Text(dispensingHint(context.l10n, _dispensingCode!),
                style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600)),
            const SizedBox(height: 8),
            OrbixButton(
              key: const Key('pay-check-medicines'),
              label: context.l10n.pharmCheckMedicines,
              icon: Icons.medication_outlined,
              kind: BtnKind.ghost,
              block: true,
              onPressed: _busy ? null : _fixDispensingAndRetry,
            ),
          ],
          if (_offerCreditApproval) ...[
            const SizedBox(height: 10),
            OrbixButton(
              label: context.l10n.payApproveCreditLimit,
              icon: Icons.verified_user_outlined,
              kind: BtnKind.ghost,
              block: true,
              onPressed: _busy ? null : _approveCreditAndRetry,
            ),
          ],
          if (_expiredLines.isNotEmpty || _offerExpiredBill) ...[
            const SizedBox(height: 10),
            OrbixButton(
              label: context.l10n.payApproveExpired,
              icon: Icons.verified_user_outlined,
              kind: BtnKind.ghost,
              block: true,
              onPressed: _busy ? null : _approveExpiredAndRetry,
            ),
          ],
          if (_offerDiscountApproval) ...[
            const SizedBox(height: 10),
            OrbixButton(
              label: context.l10n.payApproveDiscount,
              icon: Icons.verified_user_outlined,
              kind: BtnKind.ghost,
              block: true,
              onPressed: _busy ? null : _approveDiscountsAndRetry,
            ),
          ],
        ],
      ),
    );
  }

  /// The right side on a small shop monitor: everything at once, with the
  /// number keys taking what is left. Should even that be too little, the part
  /// above Complete sale scrolls.
  Widget _tightRight() {
    return Container(
      decoration:
          const BoxDecoration(border: Border(left: BorderSide(color: AppColors.line))),
      child: Column(
        children: [
          Expanded(
            child: LayoutBuilder(
              builder: (context, box) => SingleChildScrollView(
                child: ConstrainedBox(
                  constraints: BoxConstraints(minHeight: box.maxHeight),
                  child: IntrinsicHeight(
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(14, 8, 14, 8),
                      child: Column(children: _amountPart(tight: true)),
                    ),
                  ),
                ),
              ),
            ),
          ),
          Container(
            padding: const EdgeInsets.fromLTRB(14, 8, 14, 10),
            decoration:
                const BoxDecoration(border: Border(top: BorderSide(color: AppColors.line))),
            child: _actions(oneRow: true),
          ),
        ],
      ),
    );
  }

  /// [below]: under the amounts on a phone rather than beside them.
  /// [actions]: false when the sheet pins Add tender / Complete sale itself.
  Widget _right({bool compact = false, bool below = false, bool actions = true}) {
    return Container(
      padding: EdgeInsets.all(compact ? 14 : 20),
      decoration: BoxDecoration(
          border: below
              ? const Border(top: BorderSide(color: AppColors.line))
              : const Border(left: BorderSide(color: AppColors.line))),
      child: Column(
        children: [
          ..._amountPart(compact: compact),
          if (actions) ...[
            const SizedBox(height: 12),
            _actions(),
          ],
        ],
      ),
    );
  }

  /// The amount box, the shortcuts and the number keys.
  List<Widget> _amountPart({bool compact = false, bool tight = false}) => [
          Container(
            width: double.infinity,
            padding: EdgeInsets.symmetric(horizontal: 18, vertical: tight ? 5 : 14),
            decoration: BoxDecoration(
                color: AppColors.ink, borderRadius: AppRadii.brSm),
            child: TextField(
              controller: _amountCtrl,
              focusNode: _amountFocus,
              // On Android the sheet's own keypad does the typing; the system
              // keyboard would cover half the sheet.
              autofocus: true,
              textAlign: TextAlign.right,
              keyboardType: defaultTargetPlatform == TargetPlatform.android
                  ? TextInputType.none
                  : const TextInputType.numberWithOptions(decimal: true),
              inputFormatters: [amountInputFormatter],
              cursorColor: Colors.white,
              onChanged: (_) => setState(() {}),
              onSubmitted: (_) => _busy ? null : _complete(),
              style: const TextStyle(
                  color: Colors.white,
                  fontSize: 28,
                  fontWeight: FontWeight.w800,
                  fontFeatures: kTabular),
              decoration: const InputDecoration(
                // The global inputDecorationTheme is `filled: true` with a WHITE fillColor
                // (AppColors.panel). This field paints white text at 28pt on a dark box, so
                // inheriting that fill covers the box in white and the cashier's typed tender
                // amount becomes invisible. Opting out is the whole fix.
                filled: false,
                fillColor: Colors.transparent,
                isDense: true,
                contentPadding: EdgeInsets.zero,
                border: InputBorder.none,
                enabledBorder: InputBorder.none,
                focusedBorder: InputBorder.none,
                hintText: '0',
                hintStyle: TextStyle(color: Color(0x66FFFFFF)),
              ),
            ),
          ),
          SizedBox(height: tight ? 6 : 12),
          if (_resto != null || ref.watch(basketOffersProvider).enabled) ...[
            _discountRow(),
            SizedBox(height: tight ? 0 : 4),
          ],
          _splitRow(),
          SizedBox(height: tight ? 6 : 8),
          _quickCash(oneRow: tight),
          SizedBox(height: tight ? 8 : 12),
          if (compact)
            SizedBox(height: 216, child: _keypad())
          else
            Expanded(
                child: ConstrainedBox(
                    constraints: BoxConstraints(minHeight: tight ? 176 : 0), child: _keypad())),
        ];

  /// [oneRow]: Add tender beside Complete sale, on a short screen.
  Widget _actions({bool oneRow = false}) {
    final add = OrbixButton(
        label: context.l10n.payAddTender,
        icon: Icons.add,
        kind: BtnKind.ghost,
        block: true,
        onPressed: _busy ? null : _addTender);
    final complete = PayButton(
      label: _busy
          ? context.l10n.payRecording
          : _ambiguous
              ? context.l10n.payRetrySale
              : context.l10n.payCompleteSale,
      amount: formatAmount(_gross),
      busy: _busy,
      onPressed: _busy ? null : _complete,
    );
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        SlowWaitHint(active: _busy),
        if (oneRow)
          Row(children: [
            Expanded(flex: 2, child: add),
            const SizedBox(width: 8),
            Expanded(flex: 3, child: complete),
          ])
        else ...[
          add,
          const SizedBox(height: 8),
          SizedBox(width: double.infinity, child: complete),
        ],
      ],
    );
  }

  /// Restaurant order discount: a percent or an amount, priced exactly by the
  /// server (quote) before anything is paid.
  Widget _discountRow() {
    final basket = _resto == null ? ref.watch(cartProvider) : null;
    final off = basket != null
        ? basket.quote?.billDiscountAmount ?? 0
        : _quote?.discountTotal ?? 0;
    final percent = basket != null ? basket.billDiscount?.percent : _discPercent;
    return Row(
      children: [
        Expanded(
          child: Wrap(
            spacing: 8,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              Text(basket != null ? context.l10n.billDiscTitle : context.l10n.payDiscount,
                  style: const TextStyle(color: AppColors.ink2, fontSize: 12.5)),
              if (off > 0)
                Text(
                    '− ${formatAmount(off)}${percent != null ? ' (${formatAmount(percent, decimals: 0)}%)' : ''}',
                    overflow: TextOverflow.ellipsis,
                    style: numStyle(size: 13, weight: FontWeight.w700, color: AppColors.payD)),
            ],
          ),
        ),
        if (off > 0)
          IconButton(
            tooltip: context.l10n.payRemoveDiscount,
            visualDensity: VisualDensity.compact,
            onPressed: _busy || _ambiguous
                ? null
                : basket != null
                    ? () => _setBillDiscount(null)
                    : _clearDiscount,
            icon: const Icon(Icons.close, size: 18),
          ),
        TextButton.icon(
          key: const Key('pay-bill-discount'),
          onPressed: _busy || _ambiguous
              ? null
              : basket != null
                  ? _askBillDiscount
                  : _askDiscount,
          icon: const Icon(Icons.percent, size: 16),
          label: Text(off > 0 ? context.l10n.payDiscountChange : context.l10n.commonAdd),
        ),
      ],
    );
  }

  Future<void> _askBillDiscount() async {
    final answer =
        await askBillDiscount(context, currency: ref.read(cartProvider).currency);
    if (answer != null && mounted) await _setBillDiscount(answer);
  }

  /// Puts [discount] on the bill, or takes it off, and shows the new total. A
  /// discount the server will not price is not kept.
  Future<void> _setBillDiscount(BillDiscount? discount) async {
    final cart = ref.read(cartProvider.notifier);
    final before = ref.read(cartProvider).billDiscount;
    cart.setBillDiscount(discount);
    setState(() => _busy = true);
    final offers = ref.read(basketOffersProvider.notifier);
    final problem = await offers.ensure();
    if (!mounted) return;
    if (problem != null) {
      cart.setBillDiscount(before);
      await offers.ensure();
      if (!mounted) return;
    }
    setState(() {
      _busy = false;
      _rejection = null;
      _offerDiscountApproval = false;
    });
    _dropPayment();
    showToast(context, problem ?? context.l10n.payDiscountApplied(formatAmount(_gross)),
        ok: problem == null);
  }

  void _clearDiscount() => setState(() {
        _discPercent = null;
        _discAmount = null;
        _quote = null;
        _discAuthoriserUid = null;
        _tenders.clear();
      });

  Future<void> _askDiscount() async {
    final resto = _resto;
    if (resto == null) return;
    final cart = ref.read(cartProvider);
    final answer = await askOrderDiscount(context, currency: cart.currency);
    if (answer == null || !mounted) return;
    setState(() => _busy = true);
    try {
      final q = await ref.read(restaurantServiceProvider).quote(resto.order.uid,
          customerId: cart.customer?.id,
          currency: cart.currency,
          percent: answer.percent,
          amount: answer.amount);
      if (!mounted) return;
      setState(() {
        _discPercent = answer.percent;
        _discAmount = answer.amount;
        _quote = q;
        _discAuthoriserUid = null;
        // The amount due changed: tenders keyed against the old total are dropped.
        _tenders.clear();
        _amountCtrl.clear();
      });
      showToast(context, context.l10n.payDiscountApplied(formatAmount(q.grossTotal)), ok: true);
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Split bill, and on a restaurant order the even-share buttons beside it.
  /// "Split evenly" used to be a plain label here, and a cashier tapping it got
  /// nothing (Tulia 2026-11-03).
  ///
  /// Splitting a bill evenly (ADR-0066 D-2): one sale, several payments. Each
  /// ÷ button keys in one share of what is still to pay, rounded UP to the
  /// currency's smallest unit so the last guest never comes up short; the
  /// cashier then picks the tender and taps Add tender for each guest.
  Widget _splitRow() {
    final minor = minorUnitsFor(ref.read(cartProvider).currency);
    final factor = 1.0 * _pow10(minor);
    return Row(
      children: [
        Expanded(child: SizedBox(height: 34, child: _splitBillBtn())),
        if (_resto != null)
          for (final n in const [2, 3, 4])
            Padding(
              padding: const EdgeInsets.only(left: 6),
              child: _quickBtnSized('÷$n', () {
                final share = (_remaining / n * factor).ceil() / factor;
                _setAmount(share.toStringAsFixed(minor));
              }),
            ),
      ],
    );
  }

  Widget _splitBillBtn() {
    return Material(
      color: AppColors.brandSoft,
      borderRadius: AppRadii.brSm,
      child: InkWell(
        borderRadius: AppRadii.brSm,
        onTap: _busy ? null : _splitBill,
        child: Container(
          alignment: Alignment.center,
          padding: const EdgeInsets.symmetric(horizontal: 8),
          decoration: BoxDecoration(
            borderRadius: AppRadii.brSm,
            border: Border.all(color: AppColors.brand),
          ),
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                const Icon(Icons.call_split, size: 16, color: AppColors.brandD),
                const SizedBox(width: 6),
                Text(context.l10n.paySplitBill,
                    style: const TextStyle(
                        fontWeight: FontWeight.w700, fontSize: 13, color: AppColors.brandD)),
              ],
            ),
          ),
        ),
      ),
    );
  }

  /// Breaks the bill across payment types — e.g. 35,000 as 10,000 cash +
  /// 15,000 card + 10,000 mobile — and completes the sale once every shilling
  /// is covered, so the receipt comes straight up for printing.
  Future<void> _splitBill() async {
    if (_hasUnpriced) {
      showToast(context, context.l10n.payUnpricedNoSplit);
      return;
    }
    final parts = await showSplitBill(context,
        due: _gross, currency: ref.read(cartProvider).currency, initial: _tenders);
    if (parts == null || !mounted) return;
    setState(() {
      _tenders
        ..clear()
        ..addAll(parts);
      _amountCtrl.clear();
    });
    await _complete();
  }

  static int _pow10(int n) {
    var v = 1;
    for (var i = 0; i < n; i++) {
      v *= 10;
    }
    return v;
  }

  Widget _quickBtnSized(String label, VoidCallback onTap) =>
      SizedBox(width: 46, height: 34, child: _quickBtn(label, onTap));

  Widget _quickCash({bool oneRow = false}) {
    // What is still to pay: part may be on points, a voucher or another tender.
    final due = _remaining > 0 ? _remaining : _gross;
    final presets = _presets(due);
    final labels = [
      for (final p in presets) p == due ? context.l10n.payExact : formatAmount(p, decimals: 0),
    ];
    // Ten million and more: fewer in a row, so the whole amount stays readable.
    final columns = oneRow
        ? presets.length
        : labels.any((l) => l.length > 9)
            ? 3
            : 4;
    return Column(
      children: [
        for (var i = 0; i < presets.length; i += columns) ...[
          if (i > 0) const SizedBox(height: 6),
          Row(
            children: [
              for (var c = i; c < i + columns; c++) ...[
                if (c > i) const SizedBox(width: 6),
                Expanded(
                  child: c < presets.length
                      ? SizedBox(
                          height: 34,
                          child: _quickBtn(
                              labels[c], () => _setAmount(presets[c].toStringAsFixed(2))))
                      : const SizedBox(),
                ),
              ],
            ],
          ),
        ],
      ],
    );
  }

  List<double> _presets(double gross) {
    final out = <double>{gross};
    for (final step in [1000, 2000, 5000, 10000, 20000]) {
      out.add((gross / step).ceil() * step.toDouble());
    }
    final list = out.toList()..sort();
    return list.take(8).toList();
  }

  Widget _quickBtn(String label, VoidCallback onTap) {
    return Material(
      color: AppColors.panel,
      borderRadius: AppRadii.brSm,
      child: InkWell(
        borderRadius: AppRadii.brSm,
        onTap: onTap,
        child: Container(
          alignment: Alignment.center,
          decoration: BoxDecoration(
            borderRadius: AppRadii.brSm,
            border: Border.all(color: AppColors.line2),
          ),
          padding: const EdgeInsets.symmetric(horizontal: 4),
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(label,
                maxLines: 1,
                style: const TextStyle(
                    fontWeight: FontWeight.w700,
                    fontSize: 13,
                    color: AppColors.ink2)),
          ),
        ),
      ),
    );
  }

  /// The number pad. Four rows that always share the height they are given, so
  /// the bottom row (C 0 ⌫) never falls off the screen. A fixed key shape did
  /// exactly that once the restaurant's Split evenly row took its space (J COB
  /// 2026-10-30: "0 is missing").
  Widget _keypad() {
    const rows = [
      ['7', '8', '9'],
      ['4', '5', '6'],
      ['1', '2', '3'],
      ['C', '0', '<'],
    ];
    return Column(
      children: [
        for (var r = 0; r < rows.length; r++) ...[
          if (r > 0) const SizedBox(height: 8),
          Expanded(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                for (var c = 0; c < 3; c++) ...[
                  if (c > 0) const SizedBox(width: 8),
                  Expanded(child: _keypadKey(rows[r][c])),
                ],
              ],
            ),
          ),
        ],
      ],
    );
  }

  Widget _keypadKey(String k) {
    return Material(
      color: AppColors.panel,
      borderRadius: AppRadii.brSm,
      child: InkWell(
        borderRadius: AppRadii.brSm,
        onTap: () => _key(k),
        child: Container(
          alignment: Alignment.center,
          decoration: BoxDecoration(
            borderRadius: AppRadii.brSm,
            border: Border.all(color: AppColors.line2),
          ),
          child: k == '<'
              ? const Icon(Icons.backspace_outlined, size: 18)
              : Text(k,
                  style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700)),
        ),
      ),
    );
  }
}


/// The order discount a cashier keys: a percent or an amount, never both.
Future<({double? percent, double? amount})?> askOrderDiscount(BuildContext context,
    {required String currency}) async {
  final a = await _askDiscountOf(context, currency: currency, forBill: false);
  return a == null ? null : (percent: a.percent, amount: a.amount);
}

/// The discount on a shop's bill, which also says why (ERP ADR-0086).
Future<BillDiscount?> askBillDiscount(BuildContext context, {required String currency}) async {
  final a = await _askDiscountOf(context, currency: currency, forBill: true);
  return a == null ? null : BillDiscount(percent: a.percent, amount: a.amount, reason: a.reason!);
}

Future<({double? percent, double? amount, BillDiscountReason? reason})?> _askDiscountOf(
    BuildContext context,
    {required String currency, required bool forBill}) {
  final ctrl = TextEditingController();
  BillDiscountReason? reason;
  var byPercent = true;
  return showDialog<({double? percent, double? amount, BillDiscountReason? reason})>(
    context: context,
    builder: (context) => StatefulBuilder(
      builder: (context, setState) {
        final value = parseAmount(ctrl.text) ?? 0;
        final valid =
            value > 0 && (!byPercent || value <= 100) && (!forBill || reason != null);
        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(forBill ? context.l10n.billDiscTitle : context.l10n.payDiscount),
          scrollable: true,
          content: SizedBox(
            width: 360,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                SegmentedButton<bool>(
                  showSelectedIcon: false,
                  segments: [
                    ButtonSegment(value: true, label: Text(context.l10n.payPercentOption)),
                    ButtonSegment(
                        value: false, label: Text(context.l10n.payAmountOption(currency))),
                  ],
                  selected: {byPercent},
                  onSelectionChanged: (v) => setState(() => byPercent = v.first),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: ctrl,
                  autofocus: true,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  inputFormatters: [amountInputFormatter],
                  decoration: InputDecoration(
                    labelText:
                        byPercent ? context.l10n.payPercentOff : context.l10n.payAmountOff,
                    suffixText: byPercent ? '%' : currency,
                  ),
                  onChanged: (_) => setState(() {}),
                ),
                if (byPercent && value > 100)
                  Padding(
                    padding: const EdgeInsets.only(top: 6),
                    child: Text(context.l10n.payMax100,
                        style: const TextStyle(color: AppColors.danger, fontSize: 12)),
                  ),
                if (forBill) ...[
                  const SizedBox(height: 14),
                  Text(context.l10n.billDiscReason,
                      style: const TextStyle(fontSize: 12.5, color: AppColors.ink2)),
                  const SizedBox(height: 6),
                  Wrap(
                    spacing: 6,
                    runSpacing: 6,
                    children: [
                      for (final r in BillDiscountReason.values)
                        ChoiceChip(
                          key: ValueKey('bill-reason-${r.wire}'),
                          label: Text(r.labelIn(context.l10n)),
                          selected: reason == r,
                          onSelected: (_) => setState(() => reason = r),
                        ),
                    ],
                  ),
                ],
              ],
            ),
          ),
          actions: [
            TextButton(
                onPressed: () => Navigator.pop(context),
                child: Text(context.l10n.commonCancel)),
            OrbixButton(
              label: context.l10n.commonApply,
              onPressed: valid
                  ? () => Navigator.pop(
                      context,
                      (
                        percent: byPercent ? value : null,
                        amount: byPercent ? null : value,
                        reason: reason,
                      ))
                  : null,
            ),
          ],
        );
      },
    ),
  );
}

/// Who a complimentary settlement was given to (Tulia 2026-11-02), printed on
/// the receipt. Null when cancelled.
Future<String?> askComplimentaryGivenTo(BuildContext context) {
  final name = TextEditingController();
  return showDialog<String>(
    context: context,
    builder: (context) => StatefulBuilder(
      builder: (context, setState) {
        final value = name.text.trim();
        void done() => Navigator.pop(context, value);
        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(context.l10n.payCompGivenToTitle),
          content: SizedBox(
            width: 340,
            child: TextField(
              controller: name,
              autofocus: true,
              maxLength: 60,
              textCapitalization: TextCapitalization.words,
              decoration: InputDecoration(
                labelText: context.l10n.payCompName,
                hintText: context.l10n.payCompHint,
              ),
              onChanged: (_) => setState(() {}),
              onSubmitted: (_) => value.isEmpty ? null : done(),
            ),
          ),
          actions: [
            TextButton(
                onPressed: () => Navigator.pop(context),
                child: Text(context.l10n.commonCancel)),
            OrbixButton(
                label: context.l10n.commonContinue, onPressed: value.isEmpty ? null : done),
          ],
        );
      },
    ),
  );
}

/// Whether a tender of type [t] takes a transaction reference at the till
/// (POS-G02): true = required (mobile money — the offline path already insists
/// on it), false = asked for but optional (card approval number), null = none.
bool? tenderReferenceRequired(TenderType t) => switch (t) {
      TenderType.mobileMoney => true,
      TenderType.card => false,
      _ => null,
    };

/// The reference already on [t], or null when it has none.
String? tenderReferenceOf(PosTender t) {
  final r = switch (t.tenderType) {
    TenderType.mobileMoney => t.mobileMoneyRef,
    TenderType.card => t.cardRef,
    _ => null,
  };
  return (r == null || r.trim().isEmpty) ? null : r;
}

/// [t] with [reference] in its own field — `mobileMoneyRef` or `cardRef`, the
/// structured columns the ERP stores per payment (80 characters at most).
PosTender withTenderReference(PosTender t, String reference) {
  final r = reference.trim();
  final v = r.length > kTenderReferenceMax ? r.substring(0, kTenderReferenceMax) : r;
  return PosTender(
    tenderType: t.tenderType,
    amount: t.amount,
    reference: t.reference,
    cashBankAccountId: t.cashBankAccountId,
    chequeId: t.chequeId,
    mobileMoneyRef: t.tenderType == TenderType.mobileMoney ? v : t.mobileMoneyRef,
    cardRef: t.tenderType == TenderType.card ? v : t.cardRef,
    authorisedByUid: t.authorisedByUid,
  );
}

/// The ERP's column width for a tender reference.
const int kTenderReferenceMax = 80;

/// Saved as the reference when the cashier says there is none, so a payment
/// without a number can be told from one nobody was asked about.
const String kNoReference = 'NA';

/// Asks for a tender's transaction reference. Returns the trimmed text,
/// [kNoReference] when a required one is not available, '' when an optional one
/// was skipped, or null when the cashier cancelled.
Future<String?> askTenderReference(
  BuildContext context, {
  required TenderType type,
  required double amount,
  required String currency,
  required bool required,
}) {
  final ctrl = TextEditingController();
  final mobile = type == TenderType.mobileMoney;
  return showDialog<String>(
    context: context,
    barrierDismissible: false,
    builder: (context) => StatefulBuilder(
      builder: (context, setState) {
        // Read the box at the moment of Enter, not at the last rebuild: a fast
        // Enter can land before the frame that follows the last keystroke.
        bool blank() => ctrl.text.trim().isEmpty;
        void done() {
          if (required && blank()) return;
          Navigator.pop(context, ctrl.text.trim());
        }
        return AlertDialog(
          scrollable: true,
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(
              mobile ? context.l10n.payMobileRefTitle : context.l10n.payCardApprovalTitle),
          content: SizedBox(
            width: 360,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                    mobile
                        ? context.l10n
                            .payMobileRefBody(type.labelIn(context.l10n), formatMoneyParts(amount, currency))
                        : context.l10n
                            .payCardRefBody(type.labelIn(context.l10n), formatMoneyParts(amount, currency)),
                    style: const TextStyle(color: AppColors.ink2, fontSize: 13)),
                const SizedBox(height: 10),
                TextField(
                  key: const Key('tender-reference'),
                  controller: ctrl,
                  autofocus: true,
                  textCapitalization: TextCapitalization.characters,
                  inputFormatters: [
                    LengthLimitingTextInputFormatter(kTenderReferenceMax),
                  ],
                  decoration: InputDecoration(
                    labelText: mobile
                        ? context.l10n.payTxnRef
                        : context.l10n.payApprovalOptional,
                  ),
                  onChanged: (_) => setState(() {}),
                  onSubmitted: (_) => done(),
                ),
              ],
            ),
          ),
          actions: [
            TextButton(
                onPressed: () => Navigator.pop(context),
                child: Text(context.l10n.commonCancel)),
            if (!required)
              TextButton(
                  onPressed: () => Navigator.pop(context, ''),
                  child: Text(context.l10n.paySkip))
            else
              TextButton(
                  key: const Key('tender-reference-none'),
                  onPressed: () => Navigator.pop(context, kNoReference),
                  child: Text(context.l10n.payRefNotAvailable)),
            OrbixButton(
                label: context.l10n.commonContinue,
                onPressed: (required && blank()) ? null : done),
          ],
        );
      },
    ),
  );
}

IconData tenderIcon(TenderType t) => switch (t) {
      TenderType.cash => Icons.payments_outlined,
      TenderType.card => Icons.credit_card,
      TenderType.mobileMoney => Icons.smartphone,
      TenderType.cheque => Icons.receipt_long_outlined,
      TenderType.complimentary => Icons.card_giftcard,
      TenderType.deposit => Icons.event_available_outlined,
      TenderType.voucher => Icons.redeem_outlined,
      TenderType.points => Icons.stars_outlined,
    };

/// What stops a split from completing, or null when it covers the bill. Only
/// cash gives change, so the other types may not add up to more than is due.
String? splitBillProblem(double due, Map<TenderType, double> parts) {
  final total = parts.values.fold(0.0, (s, v) => s + v);
  final nonCash = parts.entries
      .where((e) => e.key != TenderType.cash)
      .fold(0.0, (s, e) => s + e.value);
  if (total <= 0) return L10n.ui.paySplitEnterAmounts;
  if (nonCash > due + 0.0001) {
    return L10n.ui.paySplitOnlyCashChange(formatAmount(due));
  }
  if (total + 0.0001 < due) return L10n.ui.paySplitStillToPay(formatAmount(due - total));
  return null;
}

/// Split bill (Tulia 2026-11-03): one amount per payment type. Null when
/// cancelled; otherwise the parts, in the order the types are listed.
Future<List<PosTender>?> showSplitBill(BuildContext context,
    {required double due, required String currency, List<PosTender> initial = const []}) {
  final minor = minorUnitsFor(currency);
  final ctrls = {
    for (final t in TenderType.selectable)
      t: TextEditingController(text: () {
        final v = initial
            .where((p) => p.tenderType == t)
            .fold(0.0, (s, p) => s + p.amount);
        return v > 0 ? groupAmount(v.toStringAsFixed(minor)) : '';
      }()),
  };
  return showDialog<List<PosTender>>(
    context: context,
    builder: (context) => StatefulBuilder(
      builder: (context, setState) {
        final parts = {
          for (final e in ctrls.entries) e.key: parseAmount(e.value.text) ?? 0.0,
        };
        final total = parts.values.fold(0.0, (s, v) => s + v);
        final problem = splitBillProblem(due, parts);
        final change = problem == null ? total - due : 0.0;

        void fillRest(TenderType t) {
          final others = total - parts[t]!;
          final rest = due - others;
          if (rest <= 0) return;
          final s = groupAmount(rest.toStringAsFixed(minor));
          ctrls[t]!.value =
              TextEditingValue(text: s, selection: TextSelection.collapsed(offset: s.length));
          setState(() {});
        }

        void done() => Navigator.pop(context, [
              for (final t in TenderType.selectable)
                if (parts[t]! > 0) PosTender(tenderType: t, amount: parts[t]!),
            ]);

        Widget row(TenderType t) => Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Row(
                children: [
                  Icon(tenderIcon(t), size: 20, color: AppColors.ink2),
                  const SizedBox(width: 10),
                  SizedBox(
                      width: 110,
                      child: Text(t.labelIn(context.l10n), style: const TextStyle(fontWeight: FontWeight.w600))),
                  Expanded(
                    child: TextField(
                      key: ValueKey('split-${t.wire}'),
                      controller: ctrls[t],
                      textAlign: TextAlign.right,
                      keyboardType: const TextInputType.numberWithOptions(decimal: true),
                      inputFormatters: [amountInputFormatter],
                      decoration: const InputDecoration(isDense: true, hintText: '0'),
                      onChanged: (_) => setState(() {}),
                    ),
                  ),
                  const SizedBox(width: 6),
                  TextButton(
                    key: ValueKey('split-rest-${t.wire}'),
                    onPressed: total + 0.0001 < due ? () => fillRest(t) : null,
                    child: Text(context.l10n.paySplitRest),
                  ),
                ],
              ),
            );

        Widget sum(String label, double v, {Color? color}) => Padding(
              padding: const EdgeInsets.symmetric(vertical: 2),
              child: Row(
                children: [
                  Expanded(
                    child: Text(label,
                        style: TextStyle(fontWeight: FontWeight.w700, color: color ?? AppColors.ink2)),
                  ),
                  const SizedBox(width: 8),
                  Text(formatAmount(v),
                      style: numStyle(weight: FontWeight.w800, color: color ?? AppColors.ink)),
                ],
              ),
            );

        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(context.l10n.paySplitTitle),
          content: SizedBox(
            width: 420,
            child: SingleChildScrollView(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  sum(context.l10n.paySplitAmountDue(currency), due),
                  const SizedBox(height: 12),
                  for (final t in TenderType.selectable) row(t),
                  const Divider(),
                  sum(context.l10n.paySplitEntered, total),
                  if (total + 0.0001 < due)
                    sum(context.l10n.payRemaining, due - total, color: AppColors.danger)
                  else if (change > 0.0001)
                    sum(context.l10n.payChangeCash, change, color: AppColors.payD),
                  if (problem != null && total > 0 && total + 0.0001 >= due) ...[
                    const SizedBox(height: 6),
                    Text(problem, style: const TextStyle(color: AppColors.danger, fontSize: 12.5)),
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
                label: context.l10n.payCompleteSale,
                icon: Icons.check,
                onPressed: problem == null ? done : null),
          ],
        );
      },
    ),
  );
}
