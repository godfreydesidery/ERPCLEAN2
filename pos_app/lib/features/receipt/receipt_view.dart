import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/config/till_language.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/context.dart';
import '../../models/enums.dart';
import '../../models/sale.dart';
import '../../models/sale_return.dart';
import '../../offline/offline_controller.dart';
import '../../services/receipt_printer.dart';
import '../../state/app_controller.dart';
import '../../state/providers.dart';
import '../../state/receipt_journal.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import 'receipt_text.dart';
import 'return_items_dialog.dart';

/// Shows a printed-style receipt built from the finalised invoice (the receipt
/// of record, AS-8). Reprint/gift never re-post (G-8); reverse is gated.
///
/// [reprint] is true when the receipt is opened again from Today's sales or
/// Recent receipts rather than straight after the sale. A reprint never opens
/// the cash drawer: the drawer opens to take the money for a sale, and a till
/// that pops it on every reprint is an open drawer on request.
///
/// [justCompleted] is false for a sale found to have gone through earlier: the
/// drawer and the automatic print belong to the moment of sale (issue #600).
Future<void> showReceiptSheet(
    BuildContext context, WidgetRef ref, Receipt receipt,
    {bool reprint = false, bool justCompleted = true, ServedBy? served}) {
  return showDialog(
    context: context,
    builder: (_) => _ReceiptDialog(
        receipt: receipt,
        reprint: reprint,
        justCompleted: justCompleted && !reprint,
        served: served),
  );
}

/// The printer a completed sale signals. Overridden in tests.
final receiptPrinterProvider =
    Provider<ReceiptPrinter>((_) => const ReceiptPrinter());

/// Whether the customer paid any of [r] in cash. A receipt whose payments could
/// not be read back still knows whether cash was handed over.
bool paidInCash(Receipt r) => r.payments.isEmpty
    ? r.tenderedAmount != null
    : r.payments.any((p) => p.tenderType == TenderType.cash && p.amount > 0);

/// Whether this sale should open the cash drawer: once, for the sale itself,
/// when the till is set to open it and cash was paid (or [everySale]). Never a
/// reprint, a gift receipt, a reversed sale, or a second copy — each of those
/// would be an open drawer with no money going in.
bool shouldKickDrawer({
  required bool configured,
  required bool cash,
  bool everySale = false,
  required bool reprint,
  required bool gift,
  required bool reversed,
  required bool alreadyOpened,
}) =>
    configured && (cash || everySale) && !reprint && !gift && !reversed && !alreadyOpened;

/// Builds the fiscal-header detail lines (address, Tel, Email, TIN, VRN) for
/// [company], in printed-receipt order. Omits any field that is null/empty so
/// the header stays clean for companies that haven't backfilled these yet.
List<String> companyReceiptLines(Company company) {
  final lines = <String>[];
  void addIfPresent(String? value, [String prefix = '']) {
    final v = value?.trim() ?? '';
    if (v.isEmpty) return;
    lines.add('$prefix$v');
  }

  addIfPresent(company.addressLine1);
  addIfPresent(company.addressLine2);
  final cityRegion = [company.city, company.region]
      .where((s) => (s ?? '').trim().isNotEmpty)
      .join(', ');
  addIfPresent(cityRegion.isEmpty ? null : cityRegion);
  addIfPresent(company.country);
  addIfPresent(company.contactPhone, 'Tel: ');
  addIfPresent(company.contactEmail, 'Email: ');
  addIfPresent(company.taxId, 'TIN: ');
  addIfPresent(company.vrn, 'VRN: ');
  return lines;
}

class _ReceiptDialog extends ConsumerStatefulWidget {
  const _ReceiptDialog(
      {required this.receipt,
      this.reprint = false,
      this.justCompleted = false,
      this.served});
  final Receipt receipt;
  final bool reprint;
  final bool justCompleted;

  /// The waiter and table of a restaurant sale, printed under the cashier.
  final ServedBy? served;
  @override
  ConsumerState<_ReceiptDialog> createState() => _ReceiptDialogState();
}

class _ReceiptDialogState extends ConsumerState<_ReceiptDialog> {
  bool _gift = false;
  bool _reversed = false;
  bool _printing = false;

  /// The drawer opens at most once per sale: as the sale completes or, if that
  /// signal did not get through, with the first print that does.
  bool _drawerOpened = false;

  /// The receipt has printed once. Every later print — and every print of a
  /// receipt reopened from Today's sales or Recent receipts — is a COPY
  /// (POS-G19), so a duplicate cannot back a second return or expense claim.
  bool _printedOnce = false;

  bool get _copy => widget.reprint || _printedOnce;

  /// Who approved the reversal, for the on-screen stamp. Display only — the
  /// authoritative record is the server's audit row.
  String? _reversedBy;

  /// ERP ADR-0072: items of this sale have been returned. Seeded from the
  /// invoice and set again by a return made from this dialog. Once true the
  /// whole-sale *Refund / reverse* is hidden — the server refuses it.
  late bool _hasReturns = r.invoice.hasReturns;
  late double _returnedGross = r.invoice.returnedGross;

  /// The sale's returns, for the list with *Reprint slip*. Loaded only when the
  /// sale has returns; null until then (or when the read failed).
  List<PosSaleReturn>? _returns;
  String? _reprintingUid;

  /// ERP ADR-0080: this sale is from another shift and the server would refund
  /// it from this till's own. False until the server has said so.
  bool _laterShiftReturn = false;

  Receipt get r => widget.receipt;

  @override
  void initState() {
    super.initState();
    if (widget.justCompleted) {
      WidgetsBinding.instance.addPostFrameCallback((_) => _saleCompleted());
    }
    if (r.invoice.awaitingSync) return;
    if (_hasReturns || _askAboutLaterShift) _loadReturns();
  }

  /// Whether to ask the server about a sale rung on another shift: only for
  /// someone who could return it, on a till that is open and online.
  bool get _askAboutLaterShift {
    final app = ref.read(appControllerProvider);
    return otherShiftUid(r.invoice, app) != null &&
        (app.shift?.status.isOpen ?? false) &&
        (app.can(Perms.saleVoid) ||
            app.can(stepUpRuleFor(GatedAction.saleReturn).permissionCode)) &&
        !r.invoice.status.isVoid &&
        !ref.read(offlineControllerProvider).offline;
  }

  /// Refreshes the returns summary from the server. Advisory display only: a
  /// failure (offline, an older server) keeps whatever the dialog already shows.
  Future<void> _loadReturns() async {
    try {
      final sales = ref.read(saleServiceProvider);
      final app = ref.read(appControllerProvider);
      final shiftUid = otherShiftUid(r.invoice, app);
      final d = shiftUid == null
          ? await sales.getReturns(r.invoice.uid)
          : await sales.getReturnsForShift(r.invoice.uid, sessionUid: shiftUid);
      if (!mounted) return;
      setState(() {
        _returns = d.returns;
        _laterShiftReturn = shiftUid != null &&
            d.returnable &&
            d.refundSessionUid == shiftUid;
        if (d.hasReturns) {
          _hasReturns = true;
          _returnedGross = d.returnedGross;
        }
      });
    } catch (_) {
      // Leave the stamp as it is; the server re-checks every action anyway.
    }
  }

  /// The CASHIER line: whoever rang the sale. Straight after a sale that is the
  /// signed-in user; on a reprint it is only ever the name the server recorded,
  /// and is left off rather than guessed when an old receipt does not carry it —
  /// printing the reprinting user's name would put the wrong person on the slip.
  String _cashierName(AppData app) {
    final rang = r.invoice.createdByName?.trim() ?? '';
    if (rang.isNotEmpty) return rang;
    return widget.reprint ? '' : (app.me?.displayName ?? '');
  }

  @override
  Widget build(BuildContext context) {
    final app = ref.watch(appControllerProvider);
    final supervisor =
        app.can(stepUpRuleFor(GatedAction.saleReverse).permissionCode);
    // A cashier may reverse only sales rung on their own open shift; the server
    // refuses anything else, so offering the button on a colleague's sale only
    // led to a manager approving a refund that was then refused. Unknown
    // session (an older server) leaves the decision to the server, as before.
    final sessionId = r.invoice.posSessionId;
    final ownShift = sessionId == null || sessionId == app.shift?.id;
    // Mirror of the endpoint's gate: POS.SALE.VOID (a cashier, who then needs a
    // manager) OR SALES.INVOICE.VOID (a supervisor, who does not). Showing only
    // the first would hide the button from exactly the person the refund policy
    // sends the cashier to find.
    // ERP ADR-0068 D-3: no reversals or refunds offline, and none of a sale the
    // server has not posted yet — there is nothing on the server to reverse.
    final offline = ref.watch(offlineControllerProvider.select((s) => s.offline));
    // ERP ADR-0072: Return items follows exactly the reverse rules (same gate,
    // same own-shift rule, open shift, online, posted, not reversed)...
    final allowed = (app.can(Perms.saleVoid) || supervisor) &&
        (app.shift?.status.isOpen ?? false) &&
        !_reversed &&
        !r.invoice.status.isVoid &&
        !offline &&
        !r.invoice.awaitingSync;
    // ...plus, where the company allows it, a sale of an earlier shift that the
    // server has said it would refund from this one (ERP ADR-0080).
    final canReturn = allowed && (supervisor || ownShift || _laterShiftReturn);
    // Once any item has gone back, the whole-sale reverse is refused by the
    // server ("Return the remaining items with Return items"), so it goes.
    // A later shift takes back items, never the whole sale in one go.
    final canReverse = allowed && (supervisor || ownShift) && !_hasReturns;
    final voided = _reversed || r.invoice.status.isVoid;
    final change = widget.reprint || voided ? 0.0 : r.changeToGive;
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 400, maxHeight: 700),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 16, 8, 16),
              child: Row(
                children: [
                  Icon(voided ? Icons.cancel : Icons.check_circle,
                      color: voided ? AppColors.danger : AppColors.pay),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                        voided
                            ? context.l10n.receiptViewSaleReversed
                            : r.invoice.awaitingSync
                                ? context.l10n.receiptViewRecordedOffline
                                : widget.reprint
                                    ? context.l10n.receiptViewReceipt
                                    : context.l10n.receiptViewSaleComplete,
                        style: const TextStyle(
                            fontSize: 18, fontWeight: FontWeight.w700)),
                  ),
                  IconButton(
                      onPressed: () => Navigator.pop(context),
                      icon: const Icon(Icons.close)),
                ],
              ),
            ),
            const Divider(height: 1),
            if (change > 0) _changePanel(change),
            Flexible(
              child: SingleChildScrollView(
                padding: const EdgeInsets.all(8),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (_hasReturns && !voided) _returnsPanel(),
                    _receiptBody(app),
                  ],
                ),
              ),
            ),
            const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: OrbixButton(
                            label: context.l10n.commonPrint,
                            icon: Icons.print_outlined,
                            kind: BtnKind.ghost,
                            busy: _printing,
                            onPressed: _print),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: OrbixButton(
                            label: _gift ? context.l10n.receiptViewShowPrices : context.l10n.receiptViewGiftReceipt,
                            icon: Icons.card_giftcard_outlined,
                            kind: BtnKind.ghost,
                            onPressed: () => setState(() => _gift = !_gift)),
                      ),
                    ],
                  ),
                  if (canReturn) ...[
                    const SizedBox(height: 8),
                    Row(
                      children: [
                        Expanded(
                          child: OrbixButton(
                              label: context.l10n.returnItemsTitle,
                              icon: Icons.assignment_return_outlined,
                              kind: BtnKind.ghost,
                              onPressed: _returnItems),
                        ),
                        if (canReverse) ...[
                          const SizedBox(width: 8),
                          Expanded(
                            child: OrbixButton(
                                label: context.l10n.receiptViewRefundReverse,
                                icon: Icons.undo,
                                kind: BtnKind.danger,
                                onPressed: _reverse),
                          ),
                        ],
                      ],
                    ),
                  ],
                  const SizedBox(height: 8),
                  Row(
                    children: [
                      Expanded(
                        child: OrbixButton(
                            label: context.l10n.commonDone,
                            onPressed: () => Navigator.pop(context)),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// The money to hand back, large, until the cashier closes the receipt.
  Widget _changePanel(double change) {
    return Container(
      key: const Key('receipt-change'),
      padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
      color: AppColors.okSoft,
      child: Row(
        children: [
          Text(context.l10n.payChange,
              style: const TextStyle(
                  fontSize: 18, fontWeight: FontWeight.w700, color: AppColors.payD)),
          const SizedBox(width: 12),
          Expanded(
            child: NumText(formatMoneyParts(change, r.invoice.currency),
                style: numStyle(size: 32, weight: FontWeight.w800, color: AppColors.payD)),
          ),
        ],
      ),
    );
  }

  /// The "items returned" stamp above the receipt: how much has gone back in
  /// cash, and each return with a *Reprint slip* action.
  Widget _returnsPanel() {
    final cur = r.invoice.currency;
    final returns = _returns ?? const <PosSaleReturn>[];
    final tf = DateFormat('HH:mm');
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: const EdgeInsets.fromLTRB(12, 10, 4, 6),
      decoration: BoxDecoration(
        color: AppColors.warnSoft,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: const Color(0xFFFDE68A)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const Icon(Icons.assignment_return_outlined,
                  size: 18, color: AppColors.warn),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                    _returnedGross > 0
                        ? context.l10n.receiptViewReturned(formatMoneyParts(_returnedGross, cur))
                        : context.l10n.receiptViewItemsReturned,
                    key: const Key('receipt-returned'),
                    style: const TextStyle(
                        color: AppColors.warn, fontWeight: FontWeight.w700)),
              ),
            ],
          ),
          for (final ret in returns)
            Row(
              children: [
                const SizedBox(width: 26),
                Expanded(
                  child: Text(
                      [
                        ret.returnNo,
                        if (ret.createdAt != null)
                          tf.format(ret.createdAt!.toLocal()),
                        formatMoneyParts(ret.grossAmount,
                            ret.currency.isEmpty ? cur : ret.currency),
                      ].join('  ·  '),
                      style: const TextStyle(fontSize: 13)),
                ),
                if (_reprintingUid == ret.uid)
                  const Padding(
                      padding: EdgeInsets.all(12),
                      child: SizedBox(
                          width: 18,
                          height: 18,
                          child: CircularProgressIndicator(strokeWidth: 2)))
                else
                  IconButton(
                      tooltip: context.l10n.receiptViewReprintSlip,
                      visualDensity: VisualDensity.compact,
                      onPressed: _reprintingUid == null
                          ? () => _reprintSlip(ret.uid)
                          : null,
                      icon: const Icon(Icons.print_outlined, size: 20)),
              ],
            ),
        ],
      ),
    );
  }

  /// Reprints one return's refund slip, read fresh from the server, marked as a
  /// copy so it can never pass as a second refund.
  Future<void> _reprintSlip(String returnUid) async {
    setState(() => _reprintingUid = returnUid);
    try {
      final ret = await ref.read(saleServiceProvider).getReturn(returnUid);
      if (!mounted) return;
      await printRefundSlip(context, ref, ret, copy: true);
    } on ApiException catch (e) {
      if (mounted) showToast(context, returnErrorText(e));
    } finally {
      if (mounted) setState(() => _reprintingUid = null);
    }
  }

  /// Opens *Return items*. A completed return hides *Refund / reverse* at once,
  /// stamps the local journal, and refreshes the returns list from the server —
  /// also after a cancelled or unresolved attempt, which may have landed.
  Future<void> _returnItems() async {
    final ret = await showReturnItemsDialog(context, ref, invoice: r.invoice);
    if (!mounted) return;
    if (ret != null) {
      setState(() {
        _hasReturns = true;
        _returnedGross += ret.grossAmount;
        _returns = [...?_returns, ret];
      });
    }
    await _loadReturns();
    if (mounted && _hasReturns) {
      await ref
          .read(receiptJournalProvider)
          .markReturned(r.invoice.uid, _returnedGross);
    }
  }

  /// The on-screen receipt is the printed text itself, rendered monospaced at
  /// the 80 mm width, so the screen and the paper can never disagree.
  Widget _receiptBody(AppData app) {
    final ctx = app.context;
    final text = buildReceiptText(
      receipt: r,
      companyName: ctx?.company.name ?? 'OrbixPOS',
      branchName: ctx?.branch.name ?? '',
      cashierName: _cashierName(app),
      width: kCols80mm,
      gift: _gift,
      copy: _copy,
      reversed: _reversed || r.invoice.status.isVoid,
      reversedBy: _reversedBy,
      companyDetailLines:
          ctx == null ? const [] : companyReceiptLines(ctx.company),
      served: widget.served,
      // G-64: the preview is the paper, so it is in the receipt language.
      strings: ref.watch(tillLanguageProvider).receiptStrings,
    );
    return Container(
      color: Colors.white,
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 14),
      child: FittedBox(
        fit: BoxFit.scaleDown,
        alignment: Alignment.topCenter,
        child: Text(text,
            style: const TextStyle(
                fontFamily: 'Consolas',
                fontSize: 12.5,
                height: 1.3,
                color: Color(0xFF1E293B))),
      ),
    );
  }

  /// Opens the drawer, and prints when the till is set to, as the sale
  /// completes. The sale is already made: a fault here is only a message.
  Future<void> _saleCompleted() async {
    try {
      final cfg = await AppConfig.load();
      final printer = cfg.receiptPrinterName;
      if (!mounted || printer == null || printer.isEmpty) return;
      if (cfg.autoPrintReceipt) {
        await _print(); // the same job opens the drawer first
        return;
      }
      if (cfg.printMode != 'escpos' || !_kickFor(cfg)) return;
      _drawerOpened = true;
      try {
        await ref
            .read(receiptPrinterProvider)
            .printRaw(printer, const [...escInit, ...escDrawerKick]);
      } catch (_) {
        _drawerOpened = false;
        if (mounted) showToast(context, context.l10n.receiptViewDrawerFailed);
      }
    } catch (_) {
      // Settings could not be read: the Print button still works.
    }
  }

  bool _kickFor(AppConfig cfg) => shouldKickDrawer(
      configured: cfg.kickDrawer,
      cash: paidInCash(r),
      everySale: cfg.drawerEverySale,
      reprint: widget.reprint,
      gift: _gift,
      reversed: _reversed || r.invoice.status.isVoid,
      alreadyOpened: _drawerOpened);

  /// Builds the receipt bytes (respecting configured width/mode/gift flag) and
  /// sends them to the configured Windows printer. Falls back to a nudge toward
  /// Setup when no printer is configured; toasts any spooler error friendly.
  Future<void> _print() async {
    if (_printing) return;
    final cfg = await AppConfig.load();
    if (!mounted || _printing) return;
    final printer = cfg.receiptPrinterName;
    if (printer == null || printer.isEmpty) {
      showToast(context, context.l10n.receiptViewNoPrinter);
      return;
    }
    final app = ref.read(appControllerProvider);
    final company = app.context?.company;
    final reversed = _reversed || r.invoice.status.isVoid;
    final kick = _kickFor(cfg);
    final bytes = buildReceiptBytes(
      receipt: r,
      companyName: company?.name ?? 'OrbixPOS',
      branchName: app.context?.branch.name ?? '',
      cashierName: _cashierName(app),
      width: cfg.receiptWidthCols,
      mode: cfg.printMode,
      gift: _gift,
      copy: _copy,
      reversed: reversed,
      reversedBy: _reversedBy,
      kickDrawer: kick,
      companyDetailLines: company == null ? const [] : companyReceiptLines(company),
      served: widget.served,
      strings: cfg.language.receiptStrings,
    );
    setState(() => _printing = true);
    try {
      await ref.read(receiptPrinterProvider).printRaw(printer, bytes);
      if (kick) _drawerOpened = true;
      _printedOnce = true;
      if (mounted) showToast(context, context.l10n.receiptViewPrinted, ok: true);
    } on ReceiptPrinterException catch (e) {
      if (mounted) showToast(context, e.message);
    } catch (_) {
      if (mounted) showToast(context, context.l10n.receiptViewCouldNotPrint);
    } finally {
      if (mounted) setState(() => _printing = false);
    }
  }

  /// Reverses the sale: reason, then a **manager step-up**, then the call.
  ///
  /// A refund is money out of the drawer against a receipt that already exists,
  /// so it is the textbook shrinkage route and cannot rest on the cashier's own
  /// authority. The step-up asks for `SALES.INVOICE.VOID` specifically because
  /// the CASHIER bundle does NOT hold it — gating on `POS.SALE.VOID`, which
  /// cashiers do hold, would have let a cashier approve their own refund by
  /// retyping their own password, which is a control in appearance only.
  ///
  /// The verification issues no token: the till stays signed in as the cashier
  /// throughout, so the manager walks away and the queue keeps moving.
  ///
  /// **The approver's uid is sent with the reversal.** Without that, everything
  /// above was theatre: the password prompt lived entirely in this app, so curl,
  /// a script or a second client reached the same endpoint with no manager
  /// anywhere near it. The server re-resolves the uid and refuses the refund
  /// unless it names a real, active, DIFFERENT user who genuinely holds
  /// `SALES.INVOICE.VOID` in this invoice's company — so a fabricated uid buys
  /// nothing, and the name lands in the audit trail either way.
  ///
  /// A supervisor who is signed in at the till themselves is not asked to find a
  /// second supervisor: they already are the authority, and the server accepts
  /// the reversal with no `authorisedByUid` at all.
  Future<void> _reverse() async {
    final reasonCtrl = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (_) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.receiptViewReverseTitle),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(context.l10n.receiptViewReverseBody),
            const SizedBox(height: 12),
            OrbixField(
                label: context.l10n.receiptViewReason, controller: reasonCtrl, autofocus: true),
          ],
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(context.l10n.commonCancel)),
          OrbixButton(
              label: context.l10n.commonContinue,
              kind: BtnKind.danger,
              onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    if (ok != true) {
      reasonCtrl.dispose();
      return;
    }
    final reason = reasonCtrl.text.trim().isEmpty
        ? 'POS reversal'
        : reasonCtrl.text.trim();
    reasonCtrl.dispose();
    if (!mounted) return;

    // A supervisor signed in at the till IS the authority the step-up looks for.
    // Prompting them for a second manager's password would deadlock a one-manager
    // shop — and, since nobody may approve themselves, retyping their own
    // password now correctly fails. Skip straight to the reversal; the server
    // reaches the same conclusion independently.
    final selfAuthorised = ref
        .read(appControllerProvider)
        .can(stepUpRuleFor(GatedAction.saleReverse).permissionCode);

    String? approvedByUid;
    String? approverLabel;
    if (!selfAuthorised) {
      final outcome = await approveIfRequired(
        context,
        ref,
        action: GatedAction.saleReverse,
        detail: context.l10n.receiptViewReverseDetail(r.invoice.invoiceNumber,
            formatMoneyParts(r.invoice.grossTotalAmount, r.invoice.currency)),
        correlationId: r.invoice.uid,
      );
      if (!outcome.allowed) {
        if (mounted) showToast(context, context.l10n.receiptViewNotApproved);
        return;
      }
      approvedByUid = outcome.approval?.authoriserUid;
      approverLabel = outcome.approverLabel;
    }
    if (!mounted) return;

    try {
      await ref.read(saleServiceProvider).reverse(r.invoice.uid, reason,
          authorisedByUid: approvedByUid);
      // Reconcile the local journal so an offline reprint reflects the reversal.
      await ref.read(receiptJournalProvider).markReversed(r.invoice.uid);
      final by = approverLabel;
      setState(() {
        _reversed = true;
        _reversedBy = by;
      });
      if (mounted) {
        showToast(context,
            by == null
                ? context.l10n.receiptViewReversedToast
                : context.l10n.receiptViewReversedBy(by),
            ok: true);
      }
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    }
  }
}
