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
import '../../models/sale_exchange.dart';
import '../../models/sale_return.dart';
import 'receipt_text.dart';

/// The refund tender as printed: a known tender by its printed name, an
/// unknown token as sent; none means cash.
String _tenderName(String wire, AppLocalizations t) {
  if (wire.isEmpty) return t.prtTenderCash;
  final known = TenderType.values.where((v) => v.wire == wire);
  return known.isEmpty ? wire : tenderPrintName(known.first, t);
}

String _day(String? iso) {
  final d = DateTime.tryParse(iso ?? '');
  return d == null ? '' : DateFormat('dd/MM/yyyy').format(d);
}

String _qty(double q) => formatAmount(q, decimals: q % 1 == 0 ? 0 : 3);

/// Builds the refund slip for [ret] at [width] columns.
///
/// [copy] marks a reprint (`REFUND - COPY`), so a second slip can never pass as
/// a second refund.
///
/// [exchange] adds the new receipt and the cash that changed hands (ERP
/// ADR-0080). A reprint, which has only the return, still says *Exchange*
/// instead of naming cash that was never handed over.
String buildRefundSlipText({
  required PosSaleReturn ret,
  PosExchange? exchange,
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
      if (l.damaged) lines.add(t.prtDamaged);
    }
  }
  lines.add(doubleRule(width));

  lines.addAll(labelValue(t.prtTotalExclTax, formatAmount(ret.netAmount), width));
  lines.addAll(labelValue(t.prtTotalTax, formatAmount(ret.vatAmount), width));
  lines.addAll(labelValue(t.prtTotalRefunded,
      '${ret.currency} ${formatAmount(ret.grossAmount)}', width));
  if (ret.splitRefund && !ret.isExchange) {
    // ERP ADR-0086: only this much left the drawer.
    lines.addAll(labelValue(t.prtCashGiven, formatAmount(ret.cashRefund), width));
  } else {
    lines.addAll(labelValue(
        t.prtRefundedIn,
        ret.isExchange ? t.prtExchange : _tenderName(ret.refundTender, t),
        width));
  }
  if (ret.voucherRefund > 0) {
    lines.addAll(labelValue(t.prtRefundVoucher, formatAmount(ret.voucherRefund), width));
  }
  if (ret.pointsRefund > 0) {
    lines.addAll(labelValue(t.prtRefundPoints, formatAmount(ret.pointsRefund), width));
  }
  if (ret.pointsTakenBack > 0) {
    lines.addAll(labelValue(
        t.prtPointsTakenBack, formatAmount(ret.pointsTakenBack, decimals: 0), width));
  }
  if ((ret.voucherCode ?? '').isNotEmpty) {
    lines.addAll(labelValue(t.prtVoucherCode, ret.voucherCode!, width));
    lines.addAll(labelValue(t.prtVoucherUntil, _day(ret.voucherExpiresOn), width));
  }
  if (exchange != null) {
    lines.addAll(labelValue(t.prtNewReceipt, exchange.sale.invoiceNumber, width));
    lines.addAll(labelValue(t.prtNewTotal,
        '${ret.currency} ${formatAmount(exchange.newSaleTotal)}', width));
    lines.addAll(labelValue(t.prtCashGiven,
        '${ret.currency} ${formatAmount(exchange.cashToHand)}', width));
  }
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
  PosExchange? exchange,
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
    exchange: exchange,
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
