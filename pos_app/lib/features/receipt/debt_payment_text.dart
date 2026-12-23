/// The receipt for a debt payment taken at the till (G-44), as monospaced text
/// and printer bytes. Pure — no Flutter — like `refund_slip_text.dart`, and it
/// reuses the receipt's layout helpers and encoders so it goes down exactly the
/// same print path as a sales receipt.
///
/// **Non-fiscal.** A debt payment is money received against invoices that were
/// already issued; it carries none of the fiscal markings.
///
/// G-64: words come from `strings` (the till's receipt language; English when
/// omitted).
library;

import 'package:intl/intl.dart';

import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/customer_account.dart';
import '../../models/enums.dart';
import 'receipt_text.dart';

/// Builds the payment receipt for [payment] at [width] columns.
///
/// [copy] marks a reprint (`PAYMENT RECEIPT - COPY`).
String buildDebtPaymentText({
  required DebtPayment payment,
  required String companyName,
  required String branchName,
  required int width,
  bool copy = false,
  DateTime? now,
  List<String> companyDetailLines = const [],
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final lines = <String>[];
  final when = (now ?? DateTime.now()).toLocal();

  final name = companyName.isEmpty ? 'OrbixPOS' : companyName.toUpperCase();
  for (final wrapped in wrapText(name, width)) {
    lines.add(centered(wrapped, width));
  }
  for (final detail in companyDetailLines) {
    if (detail.isEmpty) continue;
    for (final wrapped in wrapText(detail, width)) {
      lines.add(centered(wrapped, width));
    }
  }
  if (branchName.isNotEmpty) lines.add(centered(branchName, width));

  lines.add(doubleRule(width));
  lines.add(centered(copy ? t.prtPaymentReceiptCopy : t.prtPaymentReceipt, width));
  lines.add(doubleRule(width));

  final customer = payment.customerName.trim();
  lines.addAll(labelValue(t.prtCustomerName, customer.isEmpty ? t.prtNotApplicable : customer, width));
  lines.addAll(labelValue(t.prtReceiptNo, payment.receiptNumber, width));
  final day = payment.receiptDate ?? when;
  lines.addAll(labelValue(t.prtDateLabel, DateFormat('dd-MM-yyyy').format(day), width));
  lines.addAll(labelValue(t.prtTimeLabel, DateFormat('HH:mm:ss').format(when), width));
  final cashier = payment.cashierName?.trim() ?? '';
  if (cashier.isNotEmpty) lines.addAll(labelValue(t.prtCashierLabel, cashier, width));
  lines.add(doubleRule(width));

  lines.addAll(labelValue(
      t.prtAmountPaid, '${payment.currency} ${formatAmount(payment.amount)}', width));
  lines.addAll(labelValue(
      t.prtPaidBy, tenderPrintName(payment.tenderType, t), width));
  final ref = payment.reference?.trim() ?? '';
  if (ref.isNotEmpty) lines.addAll(labelValue(t.prtReference, ref, width));
  lines.add(doubleRule(width));

  if (payment.allocations.isNotEmpty) {
    lines.add(t.prtAppliedTo);
    for (final a in payment.allocations) {
      final doc = a.documentNumber?.trim() ?? '';
      lines.addAll(labelValue(doc.isEmpty ? t.prtInvoice : doc, formatAmount(a.amount), width));
    }
  }
  if (payment.onAccount > 0.0001) {
    lines.addAll(labelValue(t.prtKeptAsCredit, formatAmount(payment.onAccount), width));
  }
  lines.add(rule(width));
  lines.addAll(labelValue(t.prtBalanceOwed,
      '${payment.currency} ${formatAmount(payment.balanceAfter)}', width));
  lines.add(doubleRule(width));

  lines.add('');
  lines.add(centered(t.prtThankYou, width));
  lines.add(centered(t.prtNotFiscal, width));
  return lines.join('\n');
}

/// Builds the payment receipt and encodes it for [mode] (`'escpos'` or
/// `'plain'`). A CASH payment opens the drawer (on its first print only): the
/// cashier has notes in hand that belong in it.
List<int> buildDebtPaymentBytes({
  required DebtPayment payment,
  required String companyName,
  required String branchName,
  required int width,
  required String mode,
  bool copy = false,
  DateTime? now,
  List<String> companyDetailLines = const [],
  AppLocalizations? strings,
}) {
  final text = buildDebtPaymentText(
    payment: payment,
    companyName: companyName,
    branchName: branchName,
    width: width,
    copy: copy,
    now: now,
    companyDetailLines: companyDetailLines,
    strings: strings,
  );
  return mode == 'plain'
      ? encodePlainText(text)
      : encodeEscPos(text, kickDrawer: !copy && payment.tenderType == TenderType.cash);
}
