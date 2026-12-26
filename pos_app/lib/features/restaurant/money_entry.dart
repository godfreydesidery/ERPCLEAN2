import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/restaurant_extras.dart';
import '../../services/receipt_printer.dart';
import '../../services/restaurant_service.dart';
import '../../state/app_controller.dart';
import '../../state/pending_money_store.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import '../rewards/rewards.dart' show handOverSoldVoucher;
import '../receipt/receipt_view.dart' show companyReceiptLines;
import '../receipt/report_text.dart';
import 'money_slip_text.dart';

/// Booking money outside a sale: tips, deposits, rider money (ERP ADR-0085).
///
/// The same safety as the sale path. The entry and its key are kept on the
/// device before it is sent; a lost reply leaves it there, and it goes again
/// under the SAME key, so the ERP never books it twice.

enum MoneyOutcome { done, refused, unanswered }

/// [reply] is the server's answer once the money is booked.
typedef MoneyResult = ({MoneyOutcome outcome, String? message, dynamic reply});

/// Sends [entry], or sends it again.
Future<MoneyResult> sendMoneyEntry(WidgetRef ref, PendingMoney entry) async {
  final store = ref.read(pendingMoneyStoreProvider);
  final svc = ref.read(restaurantServiceProvider);
  final again = (await store.read()).any((e) => e.key == entry.key);
  if (!again) await store.save(entry);
  if (again && entry.kind == MoneyKind.tip) {
    // The contract names no key for a tip on a paid bill, so look before
    // sending again: a tip that was not there before is this one.
    try {
      if (await _tipIsThere(svc, entry)) {
        await store.remove(entry.key);
        return (outcome: MoneyOutcome.done, message: null, reply: null);
      }
    } catch (_) {
      return (outcome: MoneyOutcome.unanswered, message: null, reply: null);
    }
  }
  try {
    final reply = await svc.sendMoney(entry);
    // A sold voucher stays until its code is in the customer's hands.
    if (entry.kind != MoneyKind.voucher) await store.remove(entry.key);
    return (outcome: MoneyOutcome.done, message: null, reply: reply);
  } on ApiException catch (e) {
    if (!_refused(e)) return (outcome: MoneyOutcome.unanswered, message: null, reply: null);
    // On a second try a conflict can also mean "the first one is still being
    // recorded", and the ERP does not say which: keep the entry.
    if (again && e.statusCode == 409) {
      return (outcome: MoneyOutcome.unanswered, message: serverSentence(e), reply: null);
    }
    await store.remove(entry.key);
    final said = serverSentence(e);
    // Refused only on the second try: the first one may have been booked.
    return (
      outcome: MoneyOutcome.refused,
      message: again ? L10n.ui.moneyMaybeRecorded(said) : said,
      reply: null,
    );
  }
}

/// A plain refusal: nothing was booked. Anything else is "no answer yet".
bool _refused(ApiException e) =>
    const {400, 403, 404, 405, 409, 410, 422}.contains(e.statusCode) &&
    e.code != PosSaleFlowStatus.inFlight.wire;

Future<bool> _tipIsThere(RestaurantService svc, PendingMoney entry) async {
  final known = entry.knownUids;
  if (known == null) return false;
  final now = await svc.listTips(entry.path.split('/')[4]);
  return (now ?? const <RestaurantTip>[]).any((t) =>
      !known.contains(t.uid) &&
      t.tenderType.wire == entry.body['tenderType'] &&
      (t.amount - entry.amount).abs() < 0.005);
}

/// The server's own sentence, also for a 403: there it says the approval did
/// not check out, which the general "no permission" text would hide.
String serverSentence(ApiException e) {
  if (!e.isForbidden) return e.message;
  final said =
      e.errors.map((x) => x.message.trim()).where((m) => m.isNotEmpty).join('; ');
  return said.isEmpty ? e.message : said;
}

String moneyKindName(MoneyKind kind, AppLocalizations t) => switch (kind) {
      MoneyKind.tip => t.tipTitle,
      MoneyKind.tipPayout => t.tipPayTitle,
      MoneyKind.deposit => t.bookTakeDeposit,
      MoneyKind.depositRefund => t.bookGiveBack,
      MoneyKind.depositKeep => t.bookKeepDeposit,
      MoneyKind.riderSettle => t.dlvMoneyFromRider,
      MoneyKind.voucher => t.vchSellTitle,
    };

/// Entries that never got an answer, one by one. With [path], only those on the
/// same till, booking or rider: returns false while one of them is still open,
/// so the same money is not keyed a second time as a new entry.
Future<bool> resolvePendingMoney(BuildContext context, WidgetRef ref, {String? path}) async {
  final store = ref.read(pendingMoneyStoreProvider);
  final open = [
    for (final e in await store.read())
      if (path == null || e.path == path) e,
  ];
  var clear = true;
  for (final e in open) {
    if (!context.mounted) return false;
    final settled = await showDialog<bool>(
      context: context,
      barrierDismissible: false,
      builder: (_) => _PendingMoneyDialog(entry: e),
    );
    if (settled != true) clear = false;
  }
  return clear;
}

class _PendingMoneyDialog extends ConsumerStatefulWidget {
  const _PendingMoneyDialog({required this.entry});
  final PendingMoney entry;
  @override
  ConsumerState<_PendingMoneyDialog> createState() => _PendingMoneyDialogState();
}

class _PendingMoneyDialogState extends ConsumerState<_PendingMoneyDialog> {
  bool _busy = false;
  String? _problem;

  /// Refused now: there is nothing left to send, only something to read.
  bool _over = false;

  Future<void> _send() async {
    setState(() => _busy = true);
    final r = await sendMoneyEntry(ref, widget.entry);
    if (!mounted) return;
    if (r.outcome == MoneyOutcome.done) {
      if (widget.entry.kind == MoneyKind.voucher) {
        setState(() => _busy = false);
        await handOverSoldVoucher(context, ref, widget.entry, r.reply);
        if (!mounted) return;
      }
      Navigator.pop(context, true);
      showToast(context, context.l10n.moneyNowRecorded, ok: true);
      return;
    }
    setState(() {
      _busy = false;
      _over = r.outcome == MoneyOutcome.refused;
      _problem = r.message ?? context.l10n.moneyNoAnswer;
    });
  }

  /// Giving up on an entry nobody can say the outcome of takes a manager, as
  /// it does for an unfinished sale.
  Future<void> _drop() async {
    final e = widget.entry;
    final ok = await approveIfRequired(context, ref,
        action: GatedAction.abandonMoneyEntry,
        detail: '${moneyKindName(e.kind, context.l10n)} · ${e.what} · '
            '${formatMoneyParts(e.amount, e.currency)}');
    if (!ok.allowed || !mounted) return;
    await ref.read(pendingMoneyStoreProvider).remove(e.key);
    if (mounted) Navigator.pop(context, true);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final e = widget.entry;
    return PopScope(
      canPop: !_busy,
      child: AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(t.moneyUnfinishedTitle),
        content: SizedBox(
          width: 400,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text('${moneyKindName(e.kind, t)} · ${e.what}',
                    style: const TextStyle(fontWeight: FontWeight.w700)),
                Text(
                    '${formatMoneyParts(e.amount, e.currency)} · '
                    '${DateFormat('dd/MM HH:mm').format(e.startedAt)}',
                    style: const TextStyle(color: AppColors.ink2)),
                const SizedBox(height: 10),
                Text(t.moneyUnfinishedBody),
                if (_problem != null) ...[
                  const SizedBox(height: 10),
                  MoneyNotice(_problem!, refused: _over),
                ],
              ],
            ),
          ),
        ),
        actions: _over
            ? [
                OrbixButton(
                    label: t.commonClose, onPressed: () => Navigator.pop(context, true)),
              ]
            : [
                if (_problem != null)
                  TextButton(
                      onPressed: _busy ? null : _drop, child: Text(t.moneyRemoveEntry)),
                TextButton(
                    onPressed: _busy ? null : () => Navigator.pop(context, false),
                    child: Text(t.moneyLater)),
                OrbixButton(label: t.moneySendAgain, busy: _busy, onPressed: _send),
              ],
      ),
    );
  }
}

/// Red for a refusal (nothing was booked), amber for "no answer yet".
class MoneyNotice extends StatelessWidget {
  const MoneyNotice(this.text, {super.key, required this.refused});
  final String text;
  final bool refused;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration: BoxDecoration(
          color: refused ? AppColors.dangerSoft : AppColors.warnSoft,
          borderRadius: AppRadii.brSm,
          border: Border.all(
              color: refused ? const Color(0xFFFECACA) : const Color(0xFFFDE68A)),
        ),
        child: Text(text,
            style: TextStyle(
                color: refused ? AppColors.danger : AppColors.warn,
                fontSize: 13,
                fontWeight: FontWeight.w600)),
      );
}

/// The sending half of a money form: one key for the form, one entry in the
/// air, and what came of it.
mixin MoneyFormMixin<T extends ConsumerStatefulWidget> on ConsumerState<T> {
  /// Made once when the form opens and used for every try.
  final String entryKey = ApiClient.newTxnId();
  bool busy = false;

  /// The server's answer to the entry just booked.
  dynamic reply;
  PendingMoney? _sent;
  String? _problem;

  /// No answer yet: the fields stay as they were sent, and only Try again (the
  /// very same entry) is offered.
  bool get waiting => _sent != null;

  /// True once the money is booked.
  Future<bool> submit(PendingMoney Function() make) async {
    if (busy) return false;
    final entry = _sent ?? make();
    setState(() {
      busy = true;
      _problem = null;
    });
    final r = await sendMoneyEntry(ref, entry);
    if (!mounted) return false;
    setState(() {
      busy = false;
      reply = r.reply;
      _sent = r.outcome == MoneyOutcome.unanswered ? entry : null;
      _problem = r.message ??
          (r.outcome == MoneyOutcome.unanswered ? context.l10n.moneyNoAnswer : null);
    });
    return r.outcome == MoneyOutcome.done;
  }

  Widget problemBox() => _problem == null
      ? const SizedBox.shrink()
      : Padding(
          padding: const EdgeInsets.only(top: 12),
          child: MoneyNotice(_problem!, refused: !waiting));

  /// The dialog around the form's [fields]. [onSubmit] null = not ready.
  Widget moneyDialog({
    required String title,
    required List<Widget> fields,
    required String action,
    required VoidCallback? onSubmit,
  }) {
    final t = context.l10n;
    return PopScope(
      canPop: !busy,
      child: AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(title),
        content: SizedBox(
          width: 420,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                AbsorbPointer(
                  absorbing: busy || waiting,
                  child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch, children: fields),
                ),
                problemBox(),
                SlowWaitHint(active: busy),
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
              onPressed: busy ? null : () => Navigator.pop(context),
              child: Text(waiting ? t.moneyLater : t.commonCancel)),
          OrbixButton(
              label: waiting ? t.commonTryAgain : action, busy: busy, onPressed: onSubmit),
        ],
      ),
    );
  }
}

/// Cash, mobile money or card.
class MoneyTenderField extends StatelessWidget {
  const MoneyTenderField({super.key, required this.value, required this.onChanged});
  final TenderType value;
  final ValueChanged<TenderType> onChanged;

  @override
  Widget build(BuildContext context) => DropdownButtonFormField<TenderType>(
        initialValue: value,
        isExpanded: true,
        decoration: InputDecoration(labelText: context.l10n.moneyPaidBy),
        items: [
          for (final v in kTipTenders)
            DropdownMenuItem(value: v, child: Text(v.labelIn(context.l10n))),
        ],
        onChanged: (v) => onChanged(v ?? value),
      );
}

/// The till identity printed on a slip or report.
ReportContext reportContextOf(AppData app) {
  final company = app.context?.company;
  return ReportContext(
    companyName: company?.name ?? 'OrbixPOS',
    branchName: app.context?.branch.name ?? '',
    cashierName: app.me?.displayName ?? '',
    sessionNumber: app.shift?.sessionNumber ?? '',
    currency: app.currency,
    companyDetailLines: company == null ? const [] : companyReceiptLines(company),
  );
}

/// Prints a money slip on the receipt printer, in the receipt language. A slip
/// that does not print never undoes the money: the cashier is told. True when
/// it reached the printer.
Future<bool> printMoneySlip(
  BuildContext context,
  WidgetRef ref, {
  required String Function(AppLocalizations t) title,
  required List<(String, String)> Function(AppLocalizations t) rows,
  String Function(AppLocalizations t)? signature,
}) async {
  final ctx = reportContextOf(ref.read(appControllerProvider));
  final cfg = await AppConfig.load();
  final printer = cfg.receiptPrinterName;
  String? error;
  if (printer == null || printer.isEmpty) {
    error = L10n.ui.moneySlipNoPrinter;
  } else {
    final t = cfg.language.receiptStrings;
    final text = buildMoneySlipText(
        title: title(t),
        ctx: ctx,
        rows: rows(t),
        width: cfg.receiptWidthCols,
        signature: signature?.call(t),
        strings: t);
    try {
      await const ReceiptPrinter()
          .printRaw(printer, encodeReportBytes(text, mode: cfg.printMode));
    } on ReceiptPrinterException catch (e) {
      error = L10n.ui.moneySlipNotPrinted(e.message);
    } catch (_) {
      error = L10n.ui.moneySlipNoPrinter;
    }
  }
  if (error != null && context.mounted) showToast(context, error);
  return error == null;
}
