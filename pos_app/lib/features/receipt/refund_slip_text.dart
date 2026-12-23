/// The refund slip for an item return (ERP ADR-0072), as monospaced text and
/// printer bytes. Pure — no Flutter — like `receipt_text.dart`, whose layout
/// helpers and encoders it reuses so the slip goes down exactly the same print
/// path as a receipt.
///
/// **Non-fiscal.** A refund slip carries none of the fiscal markings (no
/// legal-receipt banner, serial, Z number, verification code or QR): it is the
/// till's record that cash left the drawer against an earlier receipt.
///
/// G-64: words come from `strings` (the till's receipt language; English when
/// omitted).
library;

import 'package:intl/intl.dart';

import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/sale_return.dart';
import 'receipt_text.dart';

/// The refund tender as printed: a known tender by its printed name, an
/// unknown token as sent; none means cash.
String _tenderName(String wire, AppLocalizations t) {
  if (wire.isEmpty) return t.prtTenderCash;
  final known = TenderType.values.where((v) => v.wire == wire);
  return known.isEmpty ? wire : tenderPrintName(known.first, t);
}

String _qty(double q) => formatAmount(q, decimals: q % 1 == 0 ? 0 : 3);

/// Builds the refund slip for [ret] at [width] columns.
///
/// [copy] marks a reprint (`REFUND - COPY`), so a second slip can never pass as
/// a second refund.
String buildRefundSlipText({
  required PosSaleReturn ret,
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
  final when = (ret.createdAt ?? now ?? DateTime.now()).toLocal();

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
  lines.add(centered(copy ? t.prtRefundCopy : t.prtRefund, width));
  lines.add(doubleRule(width));

  lines.addAll(labelValue(t.prtRefundNo, ret.returnNo, width));
  lines.addAll(labelValue(t.prtOriginalReceipt, ret.invoiceNumber, width));
  lines.addAll(labelValue(t.prtDateLabel, DateFormat('dd-MM-yyyy').format(when), width));
  lines.addAll(labelValue(t.prtTimeLabel, DateFormat('HH:mm:ss').format(when), width));
  final cashier = ret.createdByName?.trim() ?? '';
  if (cashier.isNotEmpty) lines.addAll(labelValue(t.prtCashierLabel, cashier, width));
  // A supervisor acting on their own authority leaves authorisedBy null — they
  // ARE the approver, so they are named rather than leaving the line blank.
  final approver = (ret.authorisedBy?.trim().isNotEmpty ?? false)
      ? ret.authorisedBy!.trim()
      : cashier;
  if (approver.isNotEmpty) lines.addAll(labelValue(t.prtApprovedByLabel, approver, width));
  lines.add(doubleRule(width));

  // Items: Description / Qty / Amount, columns sized to the widest value.
  if (ret.lines.isEmpty) {
    lines.add(centered(t.prtNoItems, width));
  } else {
    // Headings in the receipt language; a column is never narrower than its
    // heading (English: Qty 4, Amount 7 — as before).
    final hDesc = t.prtColDescription;
    final hQty = t.prtColQty;
    final hAmt = t.prtColAmount;
    int widest(int a, int b) => a > b ? a : b;
    final qtyW = ret.lines
        .map((l) => _qty(l.qtyReturned).length + 1)
        .fold<int>(widest(4, hQty.length + 1), widest);
    final amtW = ret.lines
        .map((l) => formatAmount(l.grossAmount).length + 1)
        .fold<int>(widest(7, hAmt.length + 1), widest);
    final numbersW = qtyW + amtW;
    final stacked = width - numbersW < widest(12, hDesc.length + 1);
    final nameW = stacked ? width : width - numbersW;
    String numbers(String q, String a) => q.padLeft(qtyW) + a.padLeft(amtW);

    lines.add(stacked
        ? leftRight(hDesc, numbers(hQty, hAmt), width)
        : hDesc.padRight(nameW) + numbers(hQty, hAmt));
    for (final l in ret.lines) {
      final nameLines = wrapText(l.productName, nameW);
      final row = numbers(_qty(l.qtyReturned), formatAmount(l.grossAmount));
      if (stacked) {
        lines.addAll(nameLines);
        lines.add(row.padLeft(width));
      } else {
        lines.add(nameLines.first.padRight(nameW) + row);
        lines.addAll(nameLines.skip(1));
      }
    }
  }
  lines.add(doubleRule(width));

  lines.addAll(labelValue(t.prtTotalExclTax, formatAmount(ret.netAmount), width));
  lines.addAll(labelValue(t.prtTotalTax, formatAmount(ret.vatAmount), width));
  lines.addAll(labelValue(t.prtTotalRefunded,
      '${ret.currency} ${formatAmount(ret.grossAmount)}', width));
  lines.addAll(labelValue(
      t.prtRefundedIn, _tenderName(ret.refundTender, t), width));
  lines.add(doubleRule(width));

  final reason = ret.reason.trim();
  if (reason.isNotEmpty) {
    lines.add(t.prtReasonLabel);
    lines.addAll(wrapText(reason, width));
    lines.add('');
  }
  lines.add(t.prtCustomerSignature);
  lines.add('');
  lines.add(rule(width));
  lines.add('');
  lines.add(centered(t.prtNotFiscal, width));
  return lines.join('\n');
}

/// Builds the refund slip and encodes it for [mode] (`'escpos'` or `'plain'`).
/// Never kicks the drawer: like a reversal, a refund is money going OUT, and
/// the till has never popped the drawer for that on its own.
List<int> buildRefundSlipBytes({
  required PosSaleReturn ret,
  required String companyName,
  required String branchName,
  required int width,
  required String mode,
  bool copy = false,
  DateTime? now,
  List<String> companyDetailLines = const [],
  AppLocalizations? strings,
}) {
  final text = buildRefundSlipText(
    ret: ret,
    companyName: companyName,
    branchName: branchName,
    width: width,
    copy: copy,
    now: now,
    companyDetailLines: companyDetailLines,
    strings: strings,
  );
  return mode == 'plain' ? encodePlainText(text) : encodeEscPos(text);
}
