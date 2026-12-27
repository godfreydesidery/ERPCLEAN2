/// Pure X/Z-read rendering: turns a drawer report into a monospaced,
/// column-fixed text block for a thermal printer.
///
/// Deliberately free of Flutter / Riverpod / dart:ffi so it can be unit-tested
/// in isolation, and it reuses the receipt's layout primitives ([centered],
/// [leftRight], [rule], [wrapText]) and byte encoders so a report and a receipt
/// come off the same roll looking like the same document.
///
/// Every emitted line is `<= width` characters, so the printer never soft-wraps
/// a figure out of alignment.
///
/// G-64: the words come from `strings` (the till's receipt language); omitted,
/// the report prints in English. A label that no longer fits beside its figure
/// (a longer Swahili label at 58 mm) gets its own line, the figure under it.
library;

import 'package:intl/intl.dart';

import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/pos.dart';
import '../../models/session_report.dart';
import 'receipt_text.dart';

/// Everything about the till that a drawer report prints but the X/Z DTO does
/// not carry — gathered once by the caller so the renderer stays pure.
class ReportContext {
  const ReportContext({
    required this.companyName,
    required this.branchName,
    required this.cashierName,
    required this.sessionNumber,
    required this.currency,
    this.companyDetailLines = const [],
  });

  final String companyName;
  final String branchName;
  final String cashierName;
  final String sessionNumber;
  final String currency;
  final List<String> companyDetailLines;
}

final DateFormat _stamp = DateFormat('yyyy-MM-dd HH:mm');

/// Mid-shift X-read: what is in the drawer right now.
///
/// Explicitly labelled non-resetting. A cashier who believes a report "closed"
/// the shift will stop counting, so the report has to say what it is.
String buildXReadText({
  required XRead x,
  required ReportContext ctx,
  required int width,
  DateTime? now,
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final lines = <String>[];
  _header(lines, ctx, width, 'X-READ', t.prtXReadSubtitle);
  _identity(lines, ctx, width, t,
      openedAt: x.openedAt, printedAt: now ?? DateTime.now());

  lines.add(rule(width));
  // Withheld with the expected cash: a dash, never 0.00.
  _row(lines, t.prtSalesAllTenders,
      x.takingsHidden ? '-' : formatAmount(x.totalSalesAmount), width);
  _tenderBreakdown(lines, x.tenderSubtotals, width, t);
  _tips(lines, x.tips, x.tipsTotal, width, t);

  lines.add(rule(width));
  _row(lines, t.prtOpeningFloat, formatAmount(x.openingFloatAmount), width);
  _floatAdded(lines, x.topUpTotal, width, t);
  if (!x.takingsHidden) {
    _row(lines, t.prtCashSales, formatAmount(x.cashTenderAmount), width);
  }
  _addedCash(lines, t.prtTipsCash, x.cashTips, width);
  _addedCash(lines, t.prtDepositsCash, x.depositCashTaken, width);
  _payouts(lines, x.otherPayoutsAmount, x.otherPayoutSubtotals, width, t);
  _safeDrops(lines, x.safeDropTotal, width, t);
  lines.add(rule(width));
  _row(
      lines,
      t.prtExpectedCashCurrency(ctx.currency),
      // POS-04: withheld for a reader who may not settle the till.
      x.expectedCashAmount == null ? '-' : formatAmount(x.expectedCashAmount!),
      width);
  _counts(lines, x.counts, x.expectedCashAmount, width, t);
  lines.add(rule(width));
  _row(lines, t.prtInvoices, '${x.invoiceCount}', width);

  lines.add('');
  lines.add(centered(t.prtXReadNoClose1, width));
  lines.add(centered(t.prtXReadNoClose2, width));
  lines.add('');
  lines.add(centered(t.prtNotFiscalBanner, width));
  return lines.join('\n');
}

/// End-of-shift Z-read: the shift's closing statement.
///
/// [reprint] stamps the copy as such. A Z-read is now re-readable after the
/// fact, so an unstamped second copy could be presented as the original — the
/// figures are identical by design, which is exactly why the paper has to say
/// which one it is.
String buildZReadText({
  required ZRead z,
  required ReportContext ctx,
  required int width,
  bool reprint = false,
  DateTime? now,
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final lines = <String>[];
  _header(lines, ctx, width, 'Z-READ', t.prtZReadSubtitle);
  _identity(lines, ctx, width, t,
      openedAt: z.openedAt,
      closedAt: z.closedAt,
      reconciledAt: z.reconciledAt,
      printedAt: now ?? DateTime.now());

  lines.add(rule(width));
  _row(lines, t.prtSalesAllTenders, formatAmount(z.totalSalesAmount), width);
  _tenderBreakdown(lines, z.tenderSubtotals, width, t);
  _tips(lines, z.tips, z.tipsTotal, width, t);

  lines.add(rule(width));
  _row(lines, t.prtOpeningFloat, formatAmount(z.openingFloatAmount), width);
  _floatAdded(lines, z.topUpTotal, width, t);
  _row(lines, t.prtCashSales, formatAmount(z.cashTenderAmount), width);
  _addedCash(lines, t.prtTipsCash, z.cashTips, width);
  _addedCash(lines, t.prtDepositsCash, z.depositCashTaken, width);
  _payouts(lines, z.otherPayoutsAmount, z.otherPayoutSubtotals, width, t);
  _safeDrops(lines, z.safeDropTotal, width, t);
  lines.add(rule(width));
  _row(lines, t.prtExpectedCash, formatAmount(z.expectedCashAmount), width);
  _row(lines, t.prtCountedCash, formatAmount(z.countedCashAmount), width);
  _row(lines, t.prtVarianceCurrency(ctx.currency),
      formatAmount(z.varianceAmount), width);
  // Spelled out: a bare signed number gets read the wrong way round at 2am.
  for (final w in wrapText(_varianceWord(z.varianceAmount, t), width)) {
    lines.add(centered(w, width));
  }
  _counts(lines, z.counts, z.expectedCashAmount, width, t);
  lines.add(rule(width));
  _row(lines, t.prtInvoices, '${z.invoiceCount}', width);

  // The sales sections (when the server sends them), after every figure the
  // Z-read already printed, so the drawer statement above reads as before.
  final b = z.breakdown;
  if (b != null) {
    lines.add('');
    lines.add(centered(t.prtSummary, width));
    _row(lines, t.prtGrossSales, formatAmount(b.gross), width);
    _row(lines, t.prtDiscounts, formatAmount(b.discount), width);
    _row(lines, t.prtNetSales, formatAmount(b.net), width);
    _row(lines, t.prtOfWhichVat, formatAmount(b.vat), width);
    _row(lines, t.prtTransactions, '${b.transactions}', width);
    // G-29: voids and returns, so a shift's reversals show on the slip.
    if (b.voids != null) {
      _row(lines, t.prtVoidedSales(b.voids!), formatAmount(b.voidAmount), width);
    }
    if (b.returns != null) {
      _row(lines, t.prtReturnsCount(b.returns!), formatAmount(b.returnAmount), width);
    }
    _named(lines, t.prtCategories, b.categories, width, withCount: false);
    _named(lines, t.prtDepartments, b.departments, width, withCount: false);
    _named(lines, t.prtTeamMembers, b.team, width, withCount: true);
    lines.add(rule(width));
  }

  lines.add('');
  if (reprint) {
    lines.add(centered(t.prtReprintBanner, width));
    lines.add(centered(t.prtSameFigures, width));
    lines.add('');
  }
  lines.add(centered(t.prtCashierSign, width));
  lines.add('');
  lines.add(centered(t.prtManagerSign, width));
  lines.add('');
  lines.add(centered(t.prtNotFiscalBanner, width));
  return lines.join('\n');
}

/// The items sold in one session, printed on its own (owner ruling 2026-12-02:
/// the Z-read slip keeps the summaries; the full item list is a separate print,
/// so the closing statement never runs to metres of paper).
///
/// One line per item — "qty x name" and the amount — net of the items returned
/// in the session, so the TOTAL equals the session's net sales. A session that
/// is not yet reconciled is labelled PROVISIONAL: more sales can still land in it.
String buildItemsSoldText({
  required SessionReport report,
  required ReportContext ctx,
  required int width,
  DateTime? now,
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final lines = <String>[];
  _header(lines, ctx, width, t.prtItemsSoldTitle,
      report.provisional ? t.prtProvisional : t.prtSessionReport);
  _identity(lines, ctx, width, t,
      openedAt: report.openedAt,
      closedAt: report.closedAt,
      printedAt: now ?? DateTime.now());
  if (report.tillName.isNotEmpty) {
    _row(lines, t.prtTill, report.tillName, width);
  }
  lines.add(rule(width));
  if (report.items.isEmpty) {
    lines.add(centered(t.prtNothingSold, width));
  }
  for (final i in report.items) {
    final unit = i.unit.isEmpty ? '' : ' ${i.unit}';
    lines.add(leftRight('${formatQty(i.quantity)}$unit x ${i.name}',
        ' ${formatAmount(i.amount)}', width));
  }
  lines.add(rule(width));
  _row(lines, t.prtTotalCurrency(ctx.currency), formatAmount(report.itemsTotal), width);
  _row(lines, t.prtLines, '${report.items.length}', width);
  lines.add('');
  for (final w in wrapText(t.prtNetOfReturns, width)) {
    lines.add(centered(w, width));
  }
  lines.add('');
  lines.add(centered(t.prtNotFiscalBanner, width));
  return lines.join('\n');
}

/// A quantity as counted: no trailing ".0", up to 3 decimals for weighed goods.
String formatQty(double q) {
  if (q == q.roundToDouble()) return q.toStringAsFixed(0);
  return q.toStringAsFixed(3).replaceFirst(RegExp(r'0+$'), '');
}

// --------------------------------------------------------------------------
// Shared sections
// --------------------------------------------------------------------------

/// A `label .... value` line; a label too long to sit beside its value gets
/// its own line with the value flush-right beneath it (never cut short).
void _row(List<String> lines, String label, String value, int width) {
  if (label.length + 1 + value.length <= width) {
    lines.add(leftRight(label, value, width));
  } else {
    lines.addAll(labelValue(label, value, width));
  }
}

/// A titled list of name → amount lines; nothing at all when [items] is empty.
/// The amount always fits; a long name is cut to the width that is left.
void _named(List<String> lines, String title, List<ZReadLine> items, int width,
    {required bool withCount}) {
  if (items.isEmpty) return;
  lines.add(rule(width));
  lines.add(centered(title, width));
  for (final i in items) {
    lines.add(leftRight(
        withCount ? '${i.name} (${i.count})' : i.name,
        ' ${formatAmount(i.amount)}',
        width));
  }
}

void _header(List<String> lines, ReportContext ctx, int width, String title,
    String subtitle) {
  lines.add(centered(
      ctx.companyName.isEmpty ? 'OrbixPOS' : ctx.companyName, width));
  for (final detail in ctx.companyDetailLines) {
    if (detail.isEmpty) continue;
    for (final wrapped in wrapText(detail, width)) {
      lines.add(centered(wrapped, width));
    }
  }
  if (ctx.branchName.isNotEmpty) lines.add(centered(ctx.branchName, width));
  lines.add('');
  lines.add(centered(title, width));
  for (final w in wrapText(subtitle, width)) {
    lines.add(centered(w, width));
  }
  lines.add('');
}

void _identity(
  List<String> lines,
  ReportContext ctx,
  int width,
  AppLocalizations t, {
  DateTime? openedAt,
  DateTime? closedAt,
  DateTime? reconciledAt,
  required DateTime printedAt,
}) {
  _row(lines, t.prtSession, ctx.sessionNumber, width);
  if (ctx.cashierName.isNotEmpty) {
    _row(lines, t.prtCashier, ctx.cashierName, width);
  }
  if (openedAt != null) {
    _row(lines, t.prtOpened, _stamp.format(openedAt.toLocal()), width);
  }
  if (closedAt != null) {
    _row(lines, t.prtClosed, _stamp.format(closedAt.toLocal()), width);
  }
  if (reconciledAt != null) {
    _row(lines, t.prtReconciled, _stamp.format(reconciledAt.toLocal()), width);
  }
  _row(lines, t.prtPrinted, _stamp.format(printedAt.toLocal()), width);
}

/// Per-tender turnover, indented under the sales line. Explains why gross sales
/// legitimately exceed the cash retained in the drawer.
void _tenderBreakdown(List<String> lines, List<TenderSubtotal> subtotals,
    int width, AppLocalizations t) {
  for (final s in subtotals) {
    lines.add(leftRight('  ${s.tenderType.labelIn(t)}', formatAmount(s.amount), width));
  }
}

/// Payouts, with the per-type breakdown when the server sends one.
///
/// The subtotals always sum to the net total, so the indented rows are a
/// decomposition of the line above them, never an extra deduction. Zero-filled
/// types are printed rather than skipped: a shift with no refunds should print
/// "Refund 0.00", so the reader can tell "none happened" from "the report
/// forgot to mention it".
void _payouts(List<String> lines, double totalNet,
    List<PayoutSubtotal> subtotals, int width, AppLocalizations t) {
  _row(lines, t.prtPayouts, formatAmount(-totalNet), width);
  for (final s in subtotals) {
    final name = s.payoutType.labelIn(t);
    final label = s.count == 0 ? '  $name' : '  $name (${s.count})';
    lines.add(leftRight(label, formatAmount(-s.amount), width));
  }
}

/// Cash moved from the safe to the drawer: it ADDS to what the drawer holds.
/// Nothing at all when there was none — most tills have no safe.
void _floatAdded(List<String> lines, double amount, int width, AppLocalizations t) {
  if (amount == 0) return;
  _row(lines, t.prtFloatAdded, '+${formatAmount(amount)}', width);
}

/// Tips and booking deposits taken in cash: in the drawer, but not sales.
void _addedCash(List<String> lines, String label, double amount, int width) {
  if (amount == 0) return;
  _row(lines, label, '+${formatAmount(amount)}', width);
}

/// The waiters' tips by payment type, which the sales above leave out.
void _tips(List<String> lines, List<TenderSubtotal> tips, double total, int width,
    AppLocalizations t) {
  if (total == 0) return;
  _row(lines, t.prtTipsNotSales, formatAmount(total), width);
  _tenderBreakdown(lines, tips, width, t);
}

/// Cash moved from the drawer to the safe. Printed here only; the payouts above
/// leave it out, so it is never deducted twice.
void _safeDrops(List<String> lines, double amount, int width, AppLocalizations t) {
  if (amount == 0) return;
  _row(lines, t.prtSafeDrops, formatAmount(-amount), width);
}

/// Counted beside the system's figure for each payment type (ERP ADR-0084 A-4).
///
/// The system figure for cash is the expected cash printed above it. When that
/// was withheld (POS-04 blind count) no system figure is printed for any type.
void _counts(List<String> lines, List<SessionCount> counts, double? expectedCash,
    int width, AppLocalizations t) {
  if (counts.isEmpty) return;
  lines.add(rule(width));
  for (final w in wrapText(t.prtCountedSystem, width)) {
    lines.add(centered(w, width));
  }
  for (final c in counts) {
    lines.add(c.tenderType.labelIn(t));
    _row(lines, '  ${t.prtCounted}', formatAmount(c.amount), width);
    final system = systemAmountOf(c, expectedCash);
    if (system == null) continue;
    _row(lines, '  ${t.prtSystem}', formatAmount(system), width);
    _row(lines, '  ${t.prtDifference}', formatAmount(c.amount - system), width);
  }
}

/// What the system had for [c], or null when it must not be shown.
double? systemAmountOf(SessionCount c, double? expectedCash) {
  if (expectedCash == null) return null;
  return c.tenderType == TenderType.cash ? expectedCash : c.systemAmount;
}

String _varianceWord(double variance, AppLocalizations t) {
  if (variance == 0) return t.prtDrawerExact;
  return variance > 0
      ? t.prtDrawerOver(formatAmount(variance))
      : t.prtDrawerShort(formatAmount(variance.abs()));
}

// --------------------------------------------------------------------------
// Bytes
// --------------------------------------------------------------------------

/// Encodes an already-rendered report for the printer. Never kicks the drawer —
/// a report is read, not paid out, and popping the till on a report is how a
/// cash-control document turns into a cash-control problem.
List<int> encodeReportBytes(String text, {required String mode}) =>
    mode == 'plain' ? encodePlainText(text) : encodeEscPos(text);
