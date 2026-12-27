import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/json.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/sale.dart';
import '../../models/sale_exchange.dart';
import '../../models/pharmacy.dart';
import '../../models/offers.dart';
import '../../models/sale_return.dart';
import '../../services/receipt_printer.dart';
import '../../state/app_controller.dart';
import '../../state/basket_offers.dart';
import '../../state/cart_controller.dart';
import '../../state/pending_sale_store.dart';
import '../../state/price_cache.dart';
import '../../state/providers.dart';
import '../../state/receipt_journal.dart';
import '../../widgets/ui.dart';
import '../pharmacy/dispensing.dart';
import '../rewards/rewards.dart';
import '../auth/approval_dialog.dart';
import '../payment/pending_sale_recovery.dart';
import '../register/batch_entry.dart';
import 'exchange_payment_dialog.dart';
import 'receipt_view.dart' show companyReceiptLines, showReceiptSheet;
import 'refund_slip_text.dart';

/// The cashier-facing text for a failed return call.
///
/// The server's `errors[]` are user-safe sentences (ERP ADR-0072 §1b.5) and are
/// what the cashier needs to read — "Only 2 of Widget can still be returned.",
/// "This refund needs a supervisor's approval…". [ApiException.message] already
/// carries them for 400/404/409; for a 403 it deliberately shows a generic line,
/// which here would hide the one thing to do next (fetch a supervisor), so the
/// server's sentence is preferred when it sent one.
String returnErrorText(ApiException e) {
  if (e.isForbidden) {
    for (final err in e.errors) {
      final m = err.message.trim();
      if (m.isNotEmpty) return m;
    }
  }
  return e.message;
}

/// A quantity as the cashier types it: whole numbers bare, fractions to at
/// most three places with trailing zeros dropped.
String formatReturnQty(double q) {
  if (q % 1 == 0) return q.toInt().toString();
  return q
      .toStringAsFixed(kReturnQtyDecimals)
      .replaceFirst(RegExp(r'0+$'), '')
      .replaceFirst(RegExp(r'\.$'), '');
}

/// The till's own open shift when [inv] was rung on ANOTHER one, else null (own
/// shift, or a sale from before the session was recorded). Only then is the
/// shift named to the server, so a same-shift return is sent as it always was.
String? otherShiftUid(SalesInvoice inv, AppData app) {
  final shift = app.shift;
  return inv.posSessionId == null || shift == null || inv.posSessionId == shift.id
      ? null
      : shift.uid;
}

/// Opens **Return items** for [invoice]. Resolves to the completed return, or
/// null when nothing was returned (cancelled, refused, or left unresolved).
Future<PosSaleReturn?> showReturnItemsDialog(
    BuildContext context, WidgetRef ref, {required SalesInvoice invoice}) {
  return showDialog<PosSaleReturn>(
    context: context,
    barrierDismissible: false,
    builder: (_) => ReturnItemsDialog(invoice: invoice),
  );
}

/// Prints the refund slip for [ret] on the till's receipt printer — the same
/// single print path ([ReceiptPrinter.printRaw]) the receipt uses, on Windows
/// and on Android Bluetooth alike. Never opens the drawer. Returns true when the
/// slip reached the printer.
Future<bool> printRefundSlip(BuildContext context, WidgetRef ref, PosSaleReturn ret,
    {bool copy = false, PosExchange? exchange}) async {
  final cfg = await AppConfig.load();
  final printer = cfg.receiptPrinterName;
  if (printer == null || printer.isEmpty) {
    if (context.mounted) {
      showToast(context, context.l10n.receiptViewNoPrinter);
    }
    return false;
  }
  final app = ref.read(appControllerProvider);
  final company = app.context?.company;
  final bytes = buildRefundSlipBytes(
    ret: ret,
    exchange: exchange,
    companyName: company?.name ?? 'OrbixPOS',
    branchName: app.context?.branch.name ?? '',
    width: cfg.receiptWidthCols,
    mode: cfg.printMode,
    copy: copy,
    companyDetailLines: company == null ? const [] : companyReceiptLines(company),
    strings: cfg.language.receiptStrings,
  );
  try {
    await const ReceiptPrinter().printRaw(printer, bytes);
    if (context.mounted) showToast(context, context.l10n.returnSlipPrinted, ok: true);
    return true;
  } on ReceiptPrinterException catch (e) {
    if (context.mounted) showToast(context, e.message);
  } catch (_) {
    if (context.mounted) showToast(context, context.l10n.returnCouldNotPrintSlip);
  }
  return false;
}

/// The "Return items" dialog (ERP ADR-0072): pick lines and quantities, give a
/// reason, get a manager's approval, and refund the cash.
class ReturnItemsDialog extends ConsumerStatefulWidget {
  const ReturnItemsDialog({super.key, required this.invoice});
  final SalesInvoice invoice;

  @override
  ConsumerState<ReturnItemsDialog> createState() => _ReturnItemsDialogState();
}

class _ReturnItemsDialogState extends ConsumerState<ReturnItemsDialog> {
  PosSaleReturns? _data;
  bool _loading = true;
  String? _loadError;

  /// Ticked lines and the quantity to return, by invoice-line uid. A ticked
  /// line may briefly hold 0 while the cashier retypes its quantity; only
  /// positive quantities are sent.
  final Map<String, double> _sel = {};
  final Map<String, TextEditingController> _qtyCtrls = {};

  /// ERP ADR-0078: the ticked units of a line sold by IMEI / serial number.
  final Map<String, Set<String>> _serials = {};
  final _reason = TextEditingController();

  /// Invoice-line uids whose goods came back damaged (ERP ADR-0080).
  final Set<String> _damaged = {};

  /// ERP ADR-0086: give the refund as a voucher, where the company allows it.
  bool _asVoucher = false;

  String? _formError;

  /// An exchange refused for an expired batch, and the basket lines a manager
  /// may approve (ERP ADR-0083). Nothing was written.
  ({Map<String, dynamic> body, List<CartLine> lines})? _expired;
  bool _busy = false;

  /// Why an exchange was refused over a medicine (ERP ADR-0087); the next try
  /// opens the medicines first.
  String? _dispensingCode;

  /// An attempt whose outcome is unknown (no answer, or a 5xx). It is resent
  /// EXACTLY as it was — same body, same Idempotency-Key — so if it did land the
  /// server answers with that return instead of refunding a second time.
  String? _pendingKey;
  Map<String, dynamic>? _pendingBody;

  /// Whether the held attempt is an exchange rather than a plain return.
  bool _pendingExchange = false;

  PosSaleReturn? _done;

  /// The finished exchange and its new receipt, when that is what [_done] was.
  PosExchange? _exchange;
  Receipt? _newReceipt;
  bool _printing = false;

  SalesInvoice get inv => widget.invoice;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    for (final c in _qtyCtrls.values) {
      c.dispose();
    }
    _reason.dispose();
    super.dispose();
  }

  TextEditingController _ctrl(ReturnableLine l) =>
      _qtyCtrls.putIfAbsent(l.invoiceLineUid, TextEditingController.new);

  Future<void> _load() async {
    setState(() {
      _loading = _data == null;
      _loadError = null;
    });
    try {
      final sales = ref.read(saleServiceProvider);
      final shiftUid = otherShiftUid(inv, ref.read(appControllerProvider));
      final d = shiftUid == null
          ? await sales.getReturns(inv.uid)
          : await sales.getReturnsForShift(inv.uid, sessionUid: shiftUid);
      if (!mounted) return;
      setState(() {
        _data = d;
        _loading = false;
        // Keep what the cashier picked, trimmed to what can still go back.
        final byUid = {for (final l in d.lines) l.invoiceLineUid: l};
        _sel.removeWhere((k, _) => byUid[k] == null || byUid[k]!.fullyReturned);
        for (final e in _sel.entries.toList()) {
          final l = byUid[e.key]!;
          if (l.serialNumbers.isNotEmpty) {
            final picked = _serials[e.key] ?? {};
            picked.removeWhere((n) => !l.serialNumbers.contains(n));
            _sel[e.key] = l.qtyForSerials(picked.length);
            continue;
          }
          final q = clampReturnQty(l, e.value);
          _sel[e.key] = q;
          _ctrl(l).text = formatReturnQty(q);
        }
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _loading = false;
        _loadError = returnErrorText(e);
      });
    }
  }

  void _toggle(ReturnableLine l, bool on) {
    setState(() {
      _formError = null;
      _serials.remove(l.invoiceLineUid);
      if (on && l.serialNumbers.length > 1) {
        _sel[l.invoiceLineUid] = 0; // the units are ticked one by one
      } else if (on) {
        if (l.serialNumbers.isNotEmpty) {
          _serials[l.invoiceLineUid] = {l.serialNumbers.single};
        }
        final q = clampReturnQty(l, l.qtyRemaining);
        _sel[l.invoiceLineUid] = q;
        _ctrl(l).text = formatReturnQty(q);
      } else {
        _sel.remove(l.invoiceLineUid);
        _damaged.remove(l.invoiceLineUid);
      }
    });
  }

  void _tickSerial(ReturnableLine l, String number, bool on) {
    setState(() {
      _formError = null;
      final picked = _serials.putIfAbsent(l.invoiceLineUid, () => {});
      on ? picked.add(number) : picked.remove(number);
      _sel[l.invoiceLineUid] = l.qtyForSerials(picked.length);
    });
  }

  /// One tick box per unit, in place of the quantity.
  Widget _serialPicks(ReturnableLine l) => Padding(
        padding: const EdgeInsets.only(left: 40),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(context.l10n.serialReturnTick,
                style: const TextStyle(fontSize: 13, color: AppColors.ink2)),
            for (final n in l.serialNumbers)
              CheckboxListTile(
                key: Key('return-serial-$n'),
                dense: true,
                contentPadding: EdgeInsets.zero,
                controlAffinity: ListTileControlAffinity.leading,
                value: _serials[l.invoiceLineUid]?.contains(n) ?? false,
                onChanged: _busy ? null : (v) => _tickSerial(l, n, v ?? false),
                title: Text(n),
              ),
          ],
        ),
      );

  void _step(ReturnableLine l, double delta) {
    final cur = _sel[l.invoiceLineUid] ?? 0;
    final next = clampReturnQty(l, cur + delta);
    // The minus button stops at the smallest quantity; untick to return none.
    if (next <= 0) return;
    setState(() {
      _formError = null;
      _sel[l.invoiceLineUid] = next;
      _ctrl(l).text = formatReturnQty(next);
    });
  }

  void _typed(ReturnableLine l, String text) {
    final v = double.tryParse(text.trim()) ?? 0;
    final q = clampReturnQty(l, v);
    setState(() {
      _formError = null;
      _sel[l.invoiceLineUid] = q;
      if (v > l.qtyRemaining) {
        // More than can go back: snap to the most that can.
        final c = _ctrl(l);
        c.text = formatReturnQty(q);
        c.selection = TextSelection.collapsed(offset: c.text.length);
      }
    });
  }

  void _toggleDamaged(ReturnableLine l, bool on) {
    if (on && _data?.damagedAllowed != true) {
      setState(() => _formError = context.l10n.returnDamagedNoPlace);
      return;
    }
    setState(() {
      _formError = null;
      on ? _damaged.add(l.invoiceLineUid) : _damaged.remove(l.invoiceLineUid);
    });
  }

  /// The basket can replace the returned items only when the refund and the new
  /// sale fall on this till's own shift; an older server names no shift at all.
  bool _canExchange(PosSaleReturns d) {
    final app = ref.read(appControllerProvider);
    return d.refundSessionUid != null &&
        d.refundSessionUid == app.shift?.uid &&
        app.can(Perms.saleCreate);
  }

  /// [exchange] swaps the ticked items for the basket instead of refunding them.
  Future<void> _submit({bool exchange = false}) async {
    final d = _data;
    if (d == null || _busy) return;
    final reason = _reason.text.trim();
    final chosen =
        d.lines.where((l) => (_sel[l.invoiceLineUid] ?? 0) > 0).toList();
    if (chosen.isEmpty) {
      setState(() => _formError = context.l10n.returnTickItems);
      return;
    }
    if (reason.length < 3) {
      setState(() => _formError = context.l10n.returnEnterReason);
      return;
    }
    if (reason.length > 255) {
      setState(() => _formError = context.l10n.returnReasonTooLong);
      return;
    }
    if (exchange) {
      final refused = _dispensingCode;
      final asked = refused == null
          ? completeDispensing(context, ref)
          : fixDispensing(context, ref, refused);
      if (!await asked || !mounted) return;
      _dispensingCode = null;
    }
    _expired = null;
    final estimate = estimateSelectionGross(d.lines, _sel);
    final amount = formatMoneyParts(estimate, inv.currency);

    ExchangePayment? payment;
    if (exchange) {
      // The till remembers one unfinished sale at a time: settle that one first.
      if (!await resolvePendingSale(context, ref) || !mounted) return;
      if (!await basketReadyForExchange(context, ref, inv.currency) || !mounted) {
        return;
      }
      payment = await showExchangePayment(context, ref, refund: estimate);
      if (payment == null || !mounted) return;
    }

    // A supervisor at the till IS the approval the step-up looks for (as on
    // Refund / reverse); the server reaches the same conclusion on its own.
    final selfAuthorised = ref
        .read(appControllerProvider)
        .can(stepUpRuleFor(GatedAction.saleReturn).permissionCode);
    String? approvedByUid;
    if (selfAuthorised) {
      // An exchange was confirmed on its own payment step.
      if (!exchange && await _confirm(chosen.length, amount) != true) return;
    } else {
      final outcome = await approveIfRequired(
        context,
        ref,
        action: GatedAction.saleReturn,
        detail: exchange
            ? context.l10n.returnExchangeApproval(
                inv.invoiceNumber,
                amount,
                formatMoneyParts(
                    ref.read(cartProvider).previewSubtotal, inv.currency))
            : context.l10n.returnApprovalDetail(chosen.length, inv.invoiceNumber, amount),
        correlationId: inv.uid,
      );
      if (!outcome.allowed) {
        if (mounted) showToast(context, context.l10n.returnNotApproved);
        return;
      }
      approvedByUid = outcome.approval?.authoriserUid;
    }
    if (!mounted) return;
    final app = ref.read(appControllerProvider);
    final body = buildReturnRequest(
        reason: reason,
        authorisedByUid: approvedByUid,
        lines: d.lines,
        selected: _sel,
        sessionUid: otherShiftUid(inv, app),
        damaged: _damaged,
        serials: _serials,
        asVoucher: _asVoucher && !exchange);
    if (payment == null) {
      await _send(body, ApiClient.newTxnId());
      return;
    }
    await _send({
      'items': body,
      'sale': ref.read(cartProvider).buildRequest(
            app.shift!.uid,
            tenders: payment.tenders,
            ageVerified: payment.ageVerified,
            capturedAt: DateTime.now(),
          ),
    }, ApiClient.newTxnId(), exchange: true);
  }

  /// Same exchange again, with a manager's approval on the expired lines.
  Future<void> _approveExpired() async {
    final held = _expired;
    if (held == null || _busy) return;
    setState(() => _expired = null);
    final key = ApiClient.newTxnId();
    if (!await approveExpiredLines(context, ref, held.lines, correlationId: key) || !mounted) {
      return;
    }
    final sale = asMap(held.body['sale']);
    final lines =
        ref.read(cartProvider).buildRequest(asStrOr(sale['sessionUid']))['lines'];
    await _send({
      ...held.body,
      'sale': {...sale, 'lines': lines},
    }, key, exchange: true);
  }

  /// Sends the exchange. Once it is saved the basket is sold, so it is emptied
  /// before anything else can happen to it.
  Future<PosSaleReturn> _postExchange(Map<String, dynamic> body, String key) async {
    final sales = ref.read(saleServiceProvider);
    final cart = ref.read(cartProvider.notifier);
    final prices = ref.read(priceCacheProvider);
    final journal = ref.read(receiptJournalProvider);
    final done = await sales.exchangeItems(inv.uid, body, idempotencyKey: key);
    cart.clearLines();
    prices.clear();
    Receipt receipt;
    try {
      receipt = await sales.loadReceipt(done.sale.uid, clientTxnId: key);
    } catch (_) {
      receipt = Receipt(
          invoice: done.sale,
          lines: const [],
          payments: const [],
          clientTxnId: key,
          tenderedAmount: null);
    }
    await journal.add(receipt);
    _exchange = done;
    _newReceipt = receipt;
    return done.itemReturn;
  }

  /// Opens the new sale's receipt, then finishes: the exchange is over.
  Future<void> _openNewReceipt() async {
    await showReceiptSheet(context, ref, _newReceipt!);
    if (mounted) _close();
  }

  Future<bool?> _confirm(int count, String amount) => showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Text(ctx.l10n.returnConfirmTitle),
          content: Text(_asVoucher
              ? ctx.l10n.vchReturnConfirm('$count', amount)
              : (ref.read(rewardsProvider('')).value?.any ?? false)
                  ? '${ctx.l10n.rwdReturnConfirm('$count', amount)}\n\n${ctx.l10n.rwdReturnNote}'
                  : ctx.l10n.returnConfirmBody(count, amount)),
          actions: [
            TextButton(
                onPressed: () => Navigator.pop(ctx, false),
                child: Text(ctx.l10n.commonCancel)),
            OrbixButton(
                label: ctx.l10n.returnAndRefund,
                onPressed: () => Navigator.pop(ctx, true)),
          ],
        ),
      );

  Future<void> _send(Map<String, dynamic> body, String key,
      {bool exchange = false}) async {
    final retry = _pendingKey == key;
    final unfinished = ref.read(pendingSaleStoreProvider);
    setState(() {
      _busy = true;
      _formError = null;
    });
    if (exchange && !retry) {
      // Kept on the till BEFORE it is sent, like any sale: if the answer is lost
      // and this window or the app is closed, Pay asks about it first, so the
      // same basket cannot be sold a second time.
      final cart = ref.read(cartProvider);
      await unfinished.save(PendingSale(
          txnId: key,
          sessionUid: ((body['sale'] as Map)['sessionUid'] ?? '').toString(),
          body: body,
          startedAt: DateTime.now(),
          amount: cart.previewSubtotal,
          currency: cart.currency,
          exchangeOf: inv.uid));
      if (!mounted) return;
    }
    try {
      final ret = exchange
          ? await _postExchange(body, key)
          : await ref
              .read(saleServiceProvider)
              .returnItems(inv.uid, body, idempotencyKey: key);
      if (exchange) await unfinished.clear();
      if (!mounted) return;
      setState(() {
        _busy = false;
        _pendingKey = null;
        _pendingBody = null;
        _done = ret;
      });
      unawaited(_printSlip(ret));
    } on ApiException catch (e) {
      if (!mounted) return;
      // No answer, or a server error after the write may have committed: the
      // refund may or may not exist. Hold the attempt and offer Retry with the
      // same key — never a fresh key, which could refund twice. A refusal while
      // retrying (e.g. "still in progress") keeps the hold too.
      if (e.isAmbiguousWrite || retry) {
        setState(() {
          _busy = false;
          _pendingKey = key;
          _pendingBody = body;
          _pendingExchange = exchange;
          _formError = e.isAmbiguousWrite ? null : returnErrorText(e);
        });
        return;
      }
      if (exchange) await unfinished.clear();
      if (!mounted) return;
      final message = returnErrorText(e);
      final expired = exchange && isExpiredRefusal(e.errorCode)
          ? await linesNeedingExpiredApproval(ref, message)
          : const <CartLine>[];
      if (!mounted) return;
      // ERP ADR-0086: the next try asks for the new total first.
      if (exchange && e.errorCode == kPriceChanged) {
        ref.read(basketOffersProvider.notifier).priceChanged();
      }
      setState(() {
        _busy = false;
        _dispensingCode = exchange && isDispensingRefusal(e.errorCode) ? e.errorCode : null;
        _formError = _dispensingCode == null
            ? message
            : '$message\n${dispensingHint(context.l10n, _dispensingCode!)}';
        _expired = expired.isEmpty ? null : (body: body, lines: expired);
      });
      // Someone else may have returned items meanwhile: show the fresh counts.
      if (e.isConflict) unawaited(_load());
    }
  }

  Future<void> _printSlip(PosSaleReturn ret, {bool copy = false}) async {
    if (_printing) return;
    setState(() => _printing = true);
    try {
      await printRefundSlip(context, ref, ret, copy: copy, exchange: _exchange);
    } finally {
      if (mounted) setState(() => _printing = false);
    }
  }

  void _close() => Navigator.pop(context, _done);

  // ------------------------------------------------------------------ build

  /// Back is ignored while a request is out: leaving would lose its answer.
  @override
  Widget build(BuildContext context) =>
      PopScope(canPop: !_busy, child: _dialog());

  Widget _dialog() {
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 520, maxHeight: 720),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 14, 8, 12),
              child: Row(
                children: [
                  const Icon(Icons.assignment_return_outlined,
                      color: AppColors.brand),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                            _done == null
                                ? context.l10n.returnItemsTitle
                                : _exchange != null
                                    ? context.l10n.returnExchangeDone
                                    : context.l10n.returnItemsReturned,
                            style: const TextStyle(
                                fontSize: 18, fontWeight: FontWeight.w700)),
                        Text(context.l10n.returnReceiptNo(inv.invoiceNumber),
                            style: const TextStyle(
                                fontSize: 13, color: AppColors.ink2)),
                      ],
                    ),
                  ),
                  IconButton(
                      tooltip: context.l10n.commonClose,
                      onPressed: _busy ? null : _close,
                      icon: const Icon(Icons.close)),
                ],
              ),
            ),
            const Divider(height: 1),
            Flexible(
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 12),
                child: _body(),
              ),
            ),
            const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.all(12),
              child: _footer(),
            ),
          ],
        ),
      ),
    );
  }

  Widget _body() {
    if (_done != null) return _donePanel(_done!);
    if (_pendingKey != null) return _pendingPanel();
    if (_loading) {
      return const Padding(
          padding: EdgeInsets.all(40),
          child: Center(child: CircularProgressIndicator()));
    }
    if (_loadError != null) return _message(Icons.error_outline, _loadError!);
    final d = _data!;
    if (!d.returnable) {
      return _message(
          Icons.info_outline,
          (d.returnBlockedReason?.trim().isNotEmpty ?? false)
              ? d.returnBlockedReason!.trim()
              : context.l10n.returnCannotReturn);
    }
    return _form(d);
  }

  Widget _message(IconData icon, String text) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 24, horizontal: 8),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(icon, color: AppColors.warn),
            const SizedBox(width: 10),
            Expanded(child: Text(text, style: const TextStyle(fontSize: 15))),
          ],
        ),
      );

  Widget _form(PosSaleReturns d) {
    final estimate = estimateSelectionGross(d.lines, _sel);
    final rewards = ref.watch(rewardsProvider('')).value?.any ?? false;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (d.hasReturns && d.returnedGross > 0)
          Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: Text(
                context.l10n.returnAlreadyReturned(
                    formatMoneyParts(d.returnedGross, inv.currency)),
                style: const TextStyle(fontSize: 13, color: AppColors.ink2)),
          ),
        Text(context.l10n.returnTickHowMany,
            style: const TextStyle(fontSize: 13, color: AppColors.ink2)),
        const SizedBox(height: 4),
        for (final l in d.lines) ...[
          _lineTile(l),
          const Divider(height: 1),
        ],
        const SizedBox(height: 12),
        OrbixField(
            label: context.l10n.receiptViewReason,
            hint: context.l10n.returnReasonHint,
            controller: _reason,
            enabled: !_busy,
            onChanged: (_) {
              if (_formError != null) setState(() => _formError = null);
            }),
        if (ref.watch(rewardsProvider('')).value case final r?
            when r.vouchersEnabled && r.refundToVoucher)
          SwitchListTile(
            key: const Key('return-as-voucher'),
            contentPadding: EdgeInsets.zero,
            value: _asVoucher,
            onChanged: _busy ? null : (v) => setState(() => _asVoucher = v),
            title: Text(context.l10n.vchReturnAs,
                style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
          ),
        const SizedBox(height: 14),
        Container(
          padding: const EdgeInsets.all(12),
          decoration: BoxDecoration(
            color: AppColors.panel2,
            borderRadius: AppRadii.brSm,
            border: Border.all(color: AppColors.line),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                        rewards ? context.l10n.rwdEstimatedRefund : context.l10n.returnEstimatedRefund,
                        style: const TextStyle(fontWeight: FontWeight.w600)),
                  ),
                  Flexible(
                    child: NumText(formatMoneyParts(estimate, inv.currency),
                        key: const Key('return-estimate'),
                        style: numStyle(size: 17, weight: FontWeight.w800)),
                  ),
                ],
              ),
              const SizedBox(height: 4),
              Text(
                  rewards
                      ? '${context.l10n.returnEstimateNote} ${context.l10n.rwdReturnNote}'
                      : context.l10n.returnEstimateNote,
                  style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
            ],
          ),
        ),
        if (_formError != null)
          Padding(
            padding: const EdgeInsets.only(top: 10),
            child: Text(_formError!,
                style: const TextStyle(
                    color: AppColors.danger, fontWeight: FontWeight.w600)),
          ),
        if (_formError != null && _expired != null)
          Padding(
            padding: const EdgeInsets.only(top: 10),
            child: OrbixButton(
                label: context.l10n.payApproveExpired,
                icon: Icons.verified_user_outlined,
                kind: BtnKind.ghost,
                onPressed: _busy ? null : _approveExpired),
          ),
      ],
    );
  }

  Widget _lineTile(ReturnableLine l) {
    final on = _sel.containsKey(l.invoiceLineUid);
    final q = _sel[l.invoiceLineUid] ?? 0;
    final unit = (l.unitName ?? '').trim();
    final stats = unit.isEmpty
        ? context.l10n.returnLineStats(formatReturnQty(l.qtySold),
            formatReturnQty(l.qtyReturned), formatReturnQty(l.qtyRemaining))
        : context.l10n.returnLineStatsUnit(formatReturnQty(l.qtySold), unit,
            formatReturnQty(l.qtyReturned), formatReturnQty(l.qtyRemaining));
    final full = l.fullyReturned;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Checkbox(
                key: Key('return-line-${l.invoiceLineUid}'),
                value: on,
                onChanged: full || _busy ? null : (v) => _toggle(l, v ?? false),
              ),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(l.productName,
                        style: TextStyle(
                            fontWeight: FontWeight.w600,
                            color: full ? AppColors.ink3 : AppColors.ink)),
                    Text(full ? context.l10n.returnFullyReturned : stats,
                        style: const TextStyle(
                            fontSize: 12.5, color: AppColors.ink2)),
                  ],
                ),
              ),
              if (on && q > 0) ...[
                const SizedBox(width: 8),
                Text(formatAmount(estimateReturnGross(l, q)),
                    style: numStyle()),
              ],
            ],
          ),
          if (on && l.serialNumbers.isNotEmpty) _serialPicks(l),
          if (on && l.serialNumbers.isEmpty)
            Row(
              mainAxisAlignment: MainAxisAlignment.end,
              children: [
                Text(context.l10n.returnReturnLabel,
                    style: const TextStyle(fontSize: 13, color: AppColors.ink2)),
                const SizedBox(width: 4),
                IconButton(
                  tooltip: context.l10n.returnOneLess,
                  visualDensity: VisualDensity.compact,
                  onPressed: _busy || q <= 1 ? null : () => _step(l, -1),
                  icon: const Icon(Icons.remove_circle_outline),
                ),
                SizedBox(
                  width: 72,
                  child: TextField(
                    key: Key('return-qty-${l.invoiceLineUid}'),
                    controller: _ctrl(l),
                    enabled: !_busy,
                    textAlign: TextAlign.center,
                    keyboardType: l.allowsDecimals
                        ? const TextInputType.numberWithOptions(decimal: true)
                        : TextInputType.number,
                    inputFormatters: [
                      l.allowsDecimals
                          ? decimalInputFormatter
                          : FilteringTextInputFormatter.digitsOnly,
                    ],
                    decoration: const InputDecoration(
                        isDense: true,
                        contentPadding:
                            EdgeInsets.symmetric(horizontal: 6, vertical: 10)),
                    onChanged: (t) => _typed(l, t),
                  ),
                ),
                IconButton(
                  tooltip: context.l10n.returnOneMore,
                  visualDensity: VisualDensity.compact,
                  onPressed:
                      _busy || q >= l.qtyRemaining ? null : () => _step(l, 1),
                  icon: const Icon(Icons.add_circle_outline),
                ),
              ],
            ),
          if (on && _data?.damagedAllowed != null)
            Align(
              alignment: Alignment.centerRight,
              child: FilterChip(
                key: Key('return-damaged-${l.invoiceLineUid}'),
                label: Text(context.l10n.returnDamaged),
                selected: _damaged.contains(l.invoiceLineUid),
                onSelected: _busy ? null : (v) => _toggleDamaged(l, v),
              ),
            ),
        ],
      ),
    );
  }

  Widget _pendingPanel() => Padding(
        padding: const EdgeInsets.symmetric(vertical: 16, horizontal: 4),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Icon(Icons.sync_problem, color: AppColors.warn),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                      _pendingExchange
                          ? context.l10n.returnExchangePending
                          : context.l10n.returnPendingBody,
                      style: const TextStyle(fontSize: 15)),
                ),
              ],
            ),
            if (_formError != null)
              Padding(
                padding: const EdgeInsets.only(top: 12),
                child: Text(_formError!,
                    style: const TextStyle(
                        color: AppColors.danger, fontWeight: FontWeight.w600)),
              ),
          ],
        ),
      );

  /// What the drawer owes the customer after an exchange, in words when it owes
  /// nothing.
  Widget _exchangeCash(PosExchange ex) {
    final l10n = context.l10n;
    const strong = TextStyle(fontSize: 16, fontWeight: FontWeight.w600);
    return Column(
      children: [
        if (ex.cashToHand > 0) ...[
          Text(l10n.returnGiveCustomer, style: strong),
          const SizedBox(height: 4),
          NumText(formatMoneyParts(ex.cashToHand, ex.sale.currency),
              key: const Key('exchange-cash-due'),
              alignment: Alignment.center,
              style: numStyle(
                  size: 32, weight: FontWeight.w800, color: AppColors.ok)),
          Text(l10n.returnInCashFromDrawer, style: strong),
        ] else
          Text(ex.difference > 0 ? l10n.returnExchangePaid : l10n.returnExchangeEven,
              textAlign: TextAlign.center, style: strong),
        const SizedBox(height: 8),
        Text(
            '${l10n.returnExchangeBack}: ${formatMoneyParts(ex.refundAmount, ex.sale.currency)}\n'
            '${l10n.returnExchangeNew}: ${formatMoneyParts(ex.newSaleTotal, ex.sale.currency)}',
            textAlign: TextAlign.center),
      ],
    );
  }

  /// What went back to a voucher or to points instead of the customer's hand.
  List<Widget> _otherRefunds(PosSaleReturn ret) {
    final t = context.l10n;
    final code = ret.voucherCode ?? '';
    Widget row(String label, String value) => Padding(
          padding: const EdgeInsets.only(top: 6),
          child: Row(children: [
            Expanded(child: Text(label)),
            const SizedBox(width: 8),
            Text(value, style: numStyle(weight: FontWeight.w700)),
          ]),
        );
    return [
      if (ret.voucherRefund > 0)
        row(t.vchReturned, formatMoneyParts(ret.voucherRefund, ret.currency)),
      if (ret.pointsRefund > 0)
        row(t.ptsReturned, formatMoneyParts(ret.pointsRefund, ret.currency)),
      if (ret.pointsTakenBack > 0)
        row(t.ptsTakenBack, formatAmount(ret.pointsTakenBack, decimals: 0)),
      if (code.isNotEmpty) ...[
        const SizedBox(height: 10),
        Container(
          padding: const EdgeInsets.all(12),
          decoration:
              BoxDecoration(color: AppColors.brandSoft, borderRadius: AppRadii.brSm),
          child: Column(children: [
            Text(t.vchNewTitle, style: const TextStyle(fontWeight: FontWeight.w600)),
            SelectableText(code,
                key: const Key('return-voucher-code'),
                textAlign: TextAlign.center,
                style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
            if ((ret.voucherExpiresOn ?? '').isNotEmpty)
              Text(t.vchValidUntil(formatDay(ret.voucherExpiresOn))),
          ]),
        ),
        const SizedBox(height: 6),
        Text(t.vchShownOnce,
            style: const TextStyle(
                color: AppColors.warn, fontSize: 13, fontWeight: FontWeight.w600)),
      ],
    ];
  }

  Widget _donePanel(PosSaleReturn ret) {
    final approver = ret.authorisedBy?.trim() ?? '';
    final exchange = _exchange;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Container(
          padding: const EdgeInsets.symmetric(vertical: 18, horizontal: 12),
          decoration: BoxDecoration(
            color: AppColors.okSoft,
            borderRadius: AppRadii.brLg,
            border: Border.all(color: const Color(0xFFBBF7D0)),
          ),
          child: exchange != null
              ? _exchangeCash(exchange)
              : Column(
            children: [
              const Icon(Icons.payments_outlined, color: AppColors.ok, size: 34),
              const SizedBox(height: 6),
              if (ret.cashRefund <= 0)
                Text(context.l10n.rwdNoCashBack,
                    key: const Key('return-no-cash'),
                    textAlign: TextAlign.center,
                    style: numStyle(size: 22, weight: FontWeight.w800, color: AppColors.ok))
              else ...[
                Text(context.l10n.returnGiveCustomer,
                    style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                const SizedBox(height: 4),
                NumText(formatMoneyParts(ret.cashRefund, ret.currency),
                    key: const Key('return-cash-due'),
                    alignment: Alignment.center,
                    style: numStyle(
                        size: 32, weight: FontWeight.w800, color: AppColors.ok)),
                Text(context.l10n.returnInCashFromDrawer,
                    style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
              ],
            ],
          ),
        ),
        ..._otherRefunds(ret),
        const SizedBox(height: 12),
        Text(
            approver.isEmpty
                ? context.l10n.returnRefundNo(ret.returnNo)
                : context.l10n.returnRefundNoApproved(ret.returnNo, approver),
            style: const TextStyle(fontWeight: FontWeight.w600)),
        const SizedBox(height: 6),
        for (final l in ret.lines)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 2),
            child: Row(
              children: [
                Expanded(
                    child: Text(
                        '${formatReturnQty(l.qtyReturned)} × ${l.productName}')),
                Text(formatAmount(l.grossAmount), style: numStyle()),
              ],
            ),
          ),
      ],
    );
  }

  Widget _footer() {
    if (_done != null) {
      return Row(
        children: [
          Expanded(
            child: OrbixButton(
                label: context.l10n.returnPrintSlip,
                icon: Icons.print_outlined,
                kind: BtnKind.ghost,
                busy: _printing,
                onPressed: () => _printSlip(_done!, copy: true)),
          ),
          const SizedBox(width: 8),
          Expanded(
              child: _newReceipt != null
                  ? OrbixButton(
                      label: context.l10n.returnExchangeReceipt,
                      icon: Icons.receipt_long_outlined,
                      onPressed: _openNewReceipt)
                  : OrbixButton(label: context.l10n.commonDone, onPressed: _close)),
        ],
      );
    }
    if (_pendingKey != null) {
      return Row(
        children: [
          Expanded(
            child: OrbixButton(
                label: context.l10n.commonClose,
                kind: BtnKind.ghost,
                onPressed: _busy ? null : _close),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: OrbixButton(
                label: context.l10n.commonRetry,
                icon: Icons.refresh,
                busy: _busy,
                onPressed: () => _send(_pendingBody!, _pendingKey!,
                    exchange: _pendingExchange)),
          ),
        ],
      );
    }
    final d = _data;
    final canSubmit = d != null &&
        d.returnable &&
        _loadError == null &&
        _sel.values.any((q) => q > 0);
    final buttons = Row(
      children: [
        Expanded(
          child: OrbixButton(
              label: context.l10n.commonCancel,
              kind: BtnKind.ghost,
              onPressed: _busy ? null : _close),
        ),
        if (d != null && d.returnable) ...[
          const SizedBox(width: 8),
          Expanded(
            child: OrbixButton(
                label: context.l10n.returnAndRefund,
                icon: Icons.assignment_return_outlined,
                kind: BtnKind.danger,
                busy: _busy,
                onPressed: canSubmit ? _submit : null),
          ),
        ],
      ],
    );
    if (d == null || !d.returnable || !_canExchange(d)) return buttons;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        OrbixButton(
            label: context.l10n.returnExchange,
            icon: Icons.swap_horiz,
            kind: BtnKind.ghost,
            onPressed:
                canSubmit && !_busy ? () => _submit(exchange: true) : null),
        const SizedBox(height: 8),
        buttons,
      ],
    );
  }
}
