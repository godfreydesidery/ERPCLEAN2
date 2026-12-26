/// The slips for restaurant money outside a sale (ERP ADR-0085): a booking
/// deposit taken or given back, tips paid to a waiter, and money a rider brought.
/// Pure text on the receipt's column helpers.
///
/// **Non-fiscal.** Like the refund slip it says so, and carries no fiscal block.
library;

import 'package:intl/intl.dart';

import '../../l10n/l10n.dart';
import '../receipt/receipt_text.dart';
import '../receipt/report_text.dart';

String buildMoneySlipText({
  required String title,
  required ReportContext ctx,
  required List<(String label, String value)> rows,
  required int width,
  DateTime? now,

  /// Who signs for the money, or null when nobody does.
  String? signature,
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final when = now ?? DateTime.now();
  final lines = <String>[];
  void middle(String text) {
    for (final l in wrapText(text, width)) {
      lines.add(centered(l, width));
    }
  }

  middle(ctx.companyName.isEmpty ? 'OrbixPOS' : ctx.companyName.toUpperCase());
  for (final d in ctx.companyDetailLines) {
    if (d.isNotEmpty) middle(d);
  }
  if (ctx.branchName.isNotEmpty) middle(ctx.branchName);
  lines.add(doubleRule(width));
  middle(title);
  lines.add(doubleRule(width));
  for (final (label, value) in rows) {
    if (value.trim().isNotEmpty) lines.addAll(labelValue(label, value.trim(), width));
  }
  lines.add(rule(width));
  lines.addAll(labelValue(t.prtDate, DateFormat('dd/MM/yyyy HH:mm').format(when), width));
  if (ctx.sessionNumber.isNotEmpty) {
    lines.addAll(labelValue(t.prtMoneyShift, ctx.sessionNumber, width));
  }
  if (ctx.cashierName.isNotEmpty) {
    lines.addAll(labelValue(t.prtCashier, ctx.cashierName, width));
  }
  if (signature != null) {
    lines.addAll(['', signature, '', rule(width)]);
  }
  lines.add('');
  middle(t.prtNotFiscal);
  return lines.join('\n');
}
