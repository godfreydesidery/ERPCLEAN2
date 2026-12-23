/// The receipt for a debt payment taken at the till (G-44), as monospaced text
/// and printer bytes. Pure — no Flutter — like `refund_slip_text.dart`, and it
/// reuses the receipt's layout helpers and encoders so it goes down exactly the
/// same print path as a sales receipt.
///
/// **Non-fiscal.** A debt payment is money received against invoices that were
/// already issued; it carries none of the fiscal markings.
library;

import 'package:intl/intl.dart';

import '../../core/money.dart';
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
}) {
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
  lines.add(centered(copy ? '*** PAYMENT RECEIPT - COPY ***' : '*** PAYMENT RECEIPT ***', width));
  lines.add(doubleRule(width));

  final customer = payment.customerName.trim();
  lines.addAll(labelValue('CUSTOMER NAME:', customer.isEmpty ? 'n/a' : customer, width));
  lines.addAll(labelValue('RECEIPT NO:', payment.receiptNumber, width));
  final day = payment.receiptDate ?? when;
  lines.addAll(labelValue('DATE:', DateFormat('dd-MM-yyyy').format(day), width));
  lines.addAll(labelValue('TIME:', DateFormat('HH:mm:ss').format(when), width));
  final cashier = payment.cashierName?.trim() ?? '';
  if (cashier.isNotEmpty) lines.addAll(labelValue('CASHIER:', cashier, width));
  lines.add(doubleRule(width));

  lines.addAll(labelValue(
      'AMOUNT PAID:', '${payment.currency} ${formatAmount(payment.amount)}', width));
  lines.addAll(labelValue(
      'PAID BY:', payment.tenderType.wire.replaceAll('_', ' '), width));
  final ref = payment.reference?.trim() ?? '';
  if (ref.isNotEmpty) lines.addAll(labelValue('REFERENCE:', ref, width));
  lines.add(doubleRule(width));

  if (payment.allocations.isNotEmpty) {
    lines.add('APPLIED TO:');
    for (final a in payment.allocations) {
      final doc = a.documentNumber?.trim() ?? '';
      lines.addAll(labelValue(doc.isEmpty ? 'Invoice' : doc, formatAmount(a.amount), width));
    }
  }
  if (payment.onAccount > 0.0001) {
    lines.addAll(labelValue('KEPT AS CREDIT:', formatAmount(payment.onAccount), width));
  }
  lines.add(rule(width));
  lines.addAll(labelValue('BALANCE NOW OWED:',
      '${payment.currency} ${formatAmount(payment.balanceAfter)}', width));
  lines.add(doubleRule(width));

  lines.add('');
  lines.add(centered('Thank you!', width));
  lines.add(centered('Not a fiscal receipt.', width));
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
}) {
  final text = buildDebtPaymentText(
    payment: payment,
    companyName: companyName,
    branchName: branchName,
    width: width,
    copy: copy,
    now: now,
    companyDetailLines: companyDetailLines,
  );
  return mode == 'plain'
      ? encodePlainText(text)
      : encodeEscPos(text, kickDrawer: !copy && payment.tenderType == TenderType.cash);
}
