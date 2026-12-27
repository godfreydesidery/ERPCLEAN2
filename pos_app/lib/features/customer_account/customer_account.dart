/// G-44 — a named customer's account at the till: their balance, and taking a
/// payment against what they owe. Both need the server; offline the panel says
/// so and nothing can be submitted (ERP ADR-0068 keeps offline to cash, mobile
/// money and card for the walk-in customer).
library;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/customer_account.dart';
import '../../models/enums.dart';
import '../../models/parties.dart';
import '../../offline/offline_controller.dart';
import '../../services/receipt_printer.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../receipt/debt_payment_text.dart';
import '../receipt/receipt_view.dart' show companyReceiptLines;
import '../register/pickers.dart';

/// The account of the customer with this uid, or null when it cannot be read
/// (offline, no `AR.VIEW`, the walk-in, or the server did not answer). Never
/// throws: a missing balance must not stop a sale — the server still checks
/// every credit rule itself.
final customerAccountProvider =
    FutureProvider.autoDispose.family<CustomerAccount?, String>((ref, uid) async {
  if (uid.isEmpty || ref.watch(offlineControllerProvider).offline) return null;
  try {
    return await ref.read(partyServiceProvider).customerAccount(uid);
  } on ApiException {
    return null;
  }
});

/// Whether [customer]'s balance is worth asking for at all.
bool showsAccount(Customer? customer) =>
    customer != null && !customer.isWalkIn && customer.uid.isNotEmpty;

/// A compact line of a named customer's balance — owes, overdue, available —
/// with a hold badge and a "Take payment" button. Renders nothing for the
/// walk-in, and one quiet line offline.
class CustomerAccountStrip extends ConsumerWidget {
  const CustomerAccountStrip({super.key, required this.customer, this.allowPayment = true});

  final Customer? customer;

  /// False inside the payment sheet: a debt payment is its own transaction and
  /// is not taken in the middle of a sale.
  final bool allowPayment;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final c = customer;
    if (!showsAccount(c)) return const SizedBox.shrink();
    if (ref.watch(offlineControllerProvider).offline) {
      return _StripShell(
        child: Text(creditNeedsOnlineMessage,
            style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
      );
    }
    final app = ref.watch(appControllerProvider);
    if (!app.can(Perms.arView)) return const SizedBox.shrink();
    final async = ref.watch(customerAccountProvider(c!.uid));
    final account = async.value;
    if (account == null) {
      return async.isLoading
          ? _StripShell(
              child: Text(context.l10n.acctLoadingBalance,
                  style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)))
          : const SizedBox.shrink();
    }
    final canPay = allowPayment &&
        app.can(Perms.arReceiptRecord) &&
        (app.shift?.status.isOpen ?? false);
    return _StripShell(
      child: Row(
        children: [
          Expanded(child: CustomerAccountFigures(account: account, dense: true)),
          if (canPay) ...[
            const SizedBox(width: 6),
            TextButton(
              key: const Key('account-take-payment'),
              onPressed: () => showDebtPaymentDialog(context, ref, account),
              child: Text(context.l10n.acctTakePayment),
            ),
          ],
        ],
      ),
    );
  }
}

class _StripShell extends StatelessWidget {
  const _StripShell({required this.child});
  final Widget child;

  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(top: 6),
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        decoration: BoxDecoration(
          color: AppColors.panel2,
          borderRadius: AppRadii.brSm,
          border: Border.all(color: AppColors.line),
        ),
        child: child,
      );
}

/// The balance figures of [account]: owes, overdue, limit, available, and the
/// hold state. [dense] wraps them on one or two short lines for a phone.
class CustomerAccountFigures extends StatelessWidget {
  const CustomerAccountFigures({super.key, required this.account, this.dense = false});

  final CustomerAccount account;
  final bool dense;

  @override
  Widget build(BuildContext context) {
    final size = dense ? 11.5 : 13.0;
    Widget fig(String label, String value, {Color? color}) => Text.rich(
          TextSpan(children: [
            TextSpan(text: '$label ', style: const TextStyle(color: AppColors.ink3)),
            TextSpan(
                text: value,
                style: TextStyle(fontWeight: FontWeight.w700, color: color ?? AppColors.ink)),
          ]),
          style: TextStyle(fontSize: size),
        );
    final limit = account.creditLimit;
    final available = account.available;
    return Wrap(
      spacing: 10,
      runSpacing: 2,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        fig(context.l10n.acctOwes, formatAmount(account.outstanding)),
        if (account.overdue > 0)
          fig(context.l10n.acctOverdue, formatAmount(account.overdue), color: AppColors.danger),
        if (account.isCreditAccount)
          fig(context.l10n.acctLimit,
              limit == null ? context.l10n.acctNoneSet : formatAmount(limit)),
        if (available != null)
          fig(context.l10n.acctAvailable, formatAmount(available),
              color: available <= 0 ? AppColors.danger : AppColors.ok),
        if (account.onHold)
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
            decoration: BoxDecoration(
                color: AppColors.dangerSoft, borderRadius: AppRadii.brSm),
            child: Text(context.l10n.acctOnHoldBadge,
                style: TextStyle(
                    fontSize: size - 1, fontWeight: FontWeight.w800, color: AppColors.danger)),
          ),
        if (!dense && account.currency.isNotEmpty)
          Text('(${account.currency})',
              style: TextStyle(fontSize: size, color: AppColors.ink3)),
      ],
    );
  }
}

/// Session-menu entry: the basket's named customer's account, or pick one
/// first. Shows the balance and offers "Take payment".
Future<void> openCustomerAccount(BuildContext context, WidgetRef ref) async {
  if (ref.read(offlineControllerProvider).offline) {
    showToast(context, creditNeedsOnlineMessage);
    return;
  }
  var customer = ref.read(cartProvider).customer;
  if (!showsAccount(customer)) {
    await showCustomerPicker(context, ref);
    if (!context.mounted) return;
    customer = ref.read(cartProvider).customer;
    if (!showsAccount(customer)) {
      showToast(context, context.l10n.acctChooseNamed);
      return;
    }
  }
  final CustomerAccount account;
  try {
    account = await ref.read(partyServiceProvider).customerAccount(customer!.uid);
  } on ApiException catch (e) {
    if (context.mounted) showToast(context, e.message);
    return;
  }
  if (!context.mounted) return;
  final pay = await showDialog<bool>(
    context: context,
    builder: (context) {
      final app = ref.read(appControllerProvider);
      final canPay = app.can(Perms.arReceiptRecord) && (app.shift?.status.isOpen ?? false);
      return AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(account.customerName.isEmpty
            ? context.l10n.acctTitle
            : account.customerName),
        content: SizedBox(
          width: 380,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              CustomerAccountFigures(account: account),
              if (account.onHold && (account.holdReason ?? '').trim().isNotEmpty) ...[
                const SizedBox(height: 8),
                Text(context.l10n.acctOnHoldReason(account.holdReason!.trim()),
                    style: const TextStyle(color: AppColors.danger, fontSize: 12.5)),
              ],
              if ((account.message ?? '').trim().isNotEmpty) ...[
                const SizedBox(height: 8),
                Text(account.message!.trim(),
                    style: const TextStyle(color: AppColors.ink2, fontSize: 12.5)),
              ],
              if (!canPay) ...[
                const SizedBox(height: 8),
                Text(context.l10n.acctOpenShift,
                    style: const TextStyle(color: AppColors.ink3, fontSize: 12)),
              ],
            ],
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(context.l10n.commonClose)),
          if (canPay)
            OrbixButton(
                label: context.l10n.acctTakePayment,
                icon: Icons.payments_outlined,
                onPressed: () => Navigator.pop(context, true)),
        ],
      );
    },
  );
  if (pay == true && context.mounted) {
    await showDebtPaymentDialog(context, ref, account);
  }
}

/// Takes a payment against what [account]'s customer owes, prints the
/// receipt, and refreshes the balance. Resolves to the recorded payment, or
/// null when nothing was recorded.
Future<DebtPayment?> showDebtPaymentDialog(
    BuildContext context, WidgetRef ref, CustomerAccount account) async {
  if (ref.read(offlineControllerProvider).offline) {
    showToast(context, creditNeedsOnlineMessage);
    return null;
  }
  final paid = await showDialog<DebtPayment>(
    context: context,
    barrierDismissible: false,
    builder: (_) => _DebtPaymentDialog(account: account),
  );
  if (paid == null || !context.mounted) return paid;
  ref.invalidate(customerAccountProvider(account.customerUid));
  showToast(
      context,
      context.l10n.acctPaymentRecorded(
          paid.receiptNumber,
          paid.customerName.isEmpty ? context.l10n.acctTheCustomer : paid.customerName,
          formatMoneyParts(paid.balanceAfter, paid.currency)),
      ok: true);
  await printDebtPaymentReceipt(context, ref, paid);
  return paid;
}

/// Prints [payment]'s receipt on the till's receipt printer — the same single
/// print path the sales receipt uses. Returns true when it reached the printer.
Future<bool> printDebtPaymentReceipt(BuildContext context, WidgetRef ref, DebtPayment payment,
    {bool copy = false}) async {
  final cfg = await AppConfig.load();
  final printer = cfg.receiptPrinterName;
  if (printer == null || printer.isEmpty) {
    if (context.mounted) {
      showToast(context, context.l10n.acctNoPrinter);
    }
    return false;
  }
  final app = ref.read(appControllerProvider);
  final company = app.context?.company;
  final bytes = buildDebtPaymentBytes(
    payment: payment,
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
    return true;
  } on ReceiptPrinterException catch (e) {
    if (context.mounted) showToast(context, e.message);
  } catch (_) {
    if (context.mounted) showToast(context, context.l10n.acctPrintFailed);
  }
  return false;
}

class _DebtPaymentDialog extends ConsumerStatefulWidget {
  const _DebtPaymentDialog({required this.account});
  final CustomerAccount account;

  @override
  ConsumerState<_DebtPaymentDialog> createState() => _DebtPaymentDialogState();
}

class _DebtPaymentDialogState extends ConsumerState<_DebtPaymentDialog> {
  late final TextEditingController _amount = TextEditingController(
      text: widget.account.outstanding > 0
          ? groupAmount(
              widget.account.outstanding.toStringAsFixed(minorUnitsFor(widget.account.currency)))
          : '');
  final TextEditingController _ref = TextEditingController();
  TenderType _type = TenderType.cash;
  bool _busy = false;
  String? _error;

  /// One key per logical payment, resent verbatim on Retry so an unanswered
  /// attempt can never be recorded twice. A new key only once the cashier
  /// changes what is being paid.
  String _key = ApiClient.newTxnId();
  String? _keyedFor;

  @override
  void dispose() {
    _amount.dispose();
    _ref.dispose();
    super.dispose();
  }

  double get _value => parseAmount(_amount.text) ?? 0;

  Future<void> _submit() async {
    if (_busy) return;
    final problem =
        debtPaymentProblem(amount: _value, tenderType: _type, reference: _ref.text);
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }
    final session = ref.read(appControllerProvider).shift;
    if (session == null || !session.status.isOpen) {
      setState(() => _error = context.l10n.acctOpenShift);
      return;
    }
    if (ref.read(offlineControllerProvider).offline) {
      setState(() => _error = creditNeedsOnlineMessage);
      return;
    }
    final body = buildDebtPaymentRequest(
        customerUid: widget.account.customerUid,
        amount: _value,
        tenderType: _type,
        reference: _type == TenderType.cash ? null : _ref.text);
    final fingerprint = body.toString();
    if (_keyedFor != null && _keyedFor != fingerprint) _key = ApiClient.newTxnId();
    _keyedFor = fingerprint;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final paid = await ref
          .read(partyServiceProvider)
          .takeDebtPayment(session.uid, body, idempotencyKey: _key);
      if (mounted) Navigator.pop(context, paid);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _error = e.isAmbiguousWrite
            ? context.l10n.acctAmbiguous
            : e.message;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final a = widget.account;
    return PopScope(
      canPop: !_busy,
      child: AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.acctDebtTitle),
        content: SizedBox(
          width: 400,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(a.customerName,
                    style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15)),
                const SizedBox(height: 4),
                CustomerAccountFigures(account: a, dense: true),
                const SizedBox(height: 12),
                TextField(
                  key: const Key('debt-amount'),
                  controller: _amount,
                  autofocus: true,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  inputFormatters: [amountInputFormatter],
                  decoration:
                      InputDecoration(labelText: context.l10n.acctAmountPaid(a.currency)),
                  onChanged: (_) => setState(() {}),
                ),
                const SizedBox(height: 12),
                SegmentedButton<TenderType>(
                  showSelectedIcon: false,
                  segments: [
                    for (final t in kDebtPaymentTenders)
                      ButtonSegment(value: t, label: Text(t.labelIn(context.l10n))),
                  ],
                  selected: {_type},
                  onSelectionChanged: _busy ? null : (v) => setState(() => _type = v.first),
                ),
                if (_type != TenderType.cash) ...[
                  const SizedBox(height: 10),
                  TextField(
                    key: const Key('debt-reference'),
                    controller: _ref,
                    textCapitalization: TextCapitalization.characters,
                    inputFormatters: [LengthLimitingTextInputFormatter(kDebtReferenceMax)],
                    decoration: InputDecoration(
                        labelText: _type == TenderType.mobileMoney
                            ? context.l10n.payTxnRefRequired
                            : context.l10n.payApprovalOptional),
                    onChanged: (_) => setState(() {}),
                  ),
                ],
                const SizedBox(height: 10),
                Text(context.l10n.acctClearsOldest,
                    style: const TextStyle(color: AppColors.ink3, fontSize: 11.5)),
                if (_error != null) ...[
                  const SizedBox(height: 10),
                  Text(_error!,
                      style: const TextStyle(
                          color: AppColors.danger, fontSize: 12.5, fontWeight: FontWeight.w600)),
                ],
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
              onPressed: _busy ? null : () => Navigator.pop(context),
              child: Text(context.l10n.commonCancel)),
          OrbixButton(
            label: context.l10n.acctTakePayment,
            icon: Icons.check,
            busy: _busy,
            onPressed: _busy ? null : _submit,
          ),
        ],
      ),
    );
  }
}
