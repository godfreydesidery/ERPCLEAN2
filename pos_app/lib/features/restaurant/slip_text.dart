/// Pure text layouts for the restaurant's printouts (ERP ADR-0065): the kitchen
/// and bar slips, and the bill. Free of Flutter so they unit-test in isolation,
/// and built on the receipt's column helpers so every line fits the paper.
///
/// G-64: words come from `strings` (the till's receipt language; English when
/// omitted). Product names, notes and reasons print as entered.
library;

import 'dart:math' as math;

import 'package:intl/intl.dart';

import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/restaurant.dart';
import '../receipt/receipt_text.dart';

String _qty(double q) => formatAmount(q, decimals: q % 1 == 0 ? 0 : 3);

String _time(DateTime? at) =>
    DateFormat('dd/MM/yyyy HH:mm').format((at ?? DateTime.now()).toLocal());

/// [text] wrapped to fit, every line indented by [by] spaces. ([wrapText] drops
/// leading spaces, so the indent is added after wrapping.)
List<String> _indented(String text, int by, int width) =>
    [for (final l in wrapText(text, width - by)) '${' ' * by}$l'];

/// One printed line of a slip. A [big] line prints at double width and double
/// height, so it is laid out at half the paper's columns.
class SlipLine {
  const SlipLine(this.text, {this.big = false});
  final String text;
  final bool big;
}

/// The items as the cook reads them: equal plain items are one line with their
/// total, where the first of them stood ("2 x Juice" for two taps, each of them
/// an order line of its own since ADR-0085 D). An item with add-ons, and
/// everything on a VOID slip, stays as it is. Only the print changes: the slip
/// keeps the uid of every line, so each is known to be printed.
List<PrepSlipLine> printedItems(PrepSlip slip) {
  if (slip.isVoid) return slip.lines;
  final all = slip.lines;
  final out = <PrepSlipLine>[];
  final at = <Object, int>{};
  for (var i = 0; i < all.length; i++) {
    final l = all[i];
    if (l.addOn || (i + 1 < all.length && all[i + 1].addOn)) {
      out.add(l);
      continue;
    }
    final key = (l.productName, l.unitName, l.note?.trim() ?? '', l.course);
    final first = at[key];
    if (first == null) {
      at[key] = out.length;
      out.add(l);
    } else {
      out[first] = PrepSlipLine(
        productName: l.productName,
        unitName: l.unitName,
        quantity: out[first].quantity + l.quantity,
        note: l.note,
        course: l.course,
      );
    }
  }
  return out;
}

/// What a slip says, to be read out to a station that gets no paper:
/// "KITCHEN: 2 x Burger", then one line per further item, with its add-ons and
/// note.
String spokenSlip(PrepSlip slip) {
  final lines = <String>[];
  for (final l in printedItems(slip)) {
    final note = l.note?.trim() ?? '';
    lines.add('${l.addOn ? '+ ' : ''}${_qty(l.quantity)} x ${l.productName}'
        '${note.isEmpty ? '' : ' ($note)'}');
  }
  return '${slip.stationName}: ${lines.join('\n')}';
}

/// A slip for one prep station. Says WHAT to make (or stop making) and for
/// WHOM — never a price. A VOID slip leads with the cancellation so a cook
/// glancing at the rail cannot mistake it for a new order.
///
/// The station, the table and the items print LARGE, readable from across a
/// kitchen; the order number, time and who sent it stay normal size (Cafe
/// Tulia 2026-11-01: "order zitoke na font kubwa"). Bills and receipts are not
/// slips and keep the normal size.
List<SlipLine> buildSlipLines(PrepSlip slip,
    {required int width, AppLocalizations? strings}) {
  final t = strings ?? L10n.en;
  final big = width ~/ 2;
  List<SlipLine> large(List<String> lines) => [for (final l in lines) SlipLine(l, big: true)];
  List<SlipLine> normal(List<String> lines) => [for (final l in lines) SlipLine(l)];
  List<SlipLine> largeCentered(String text) =>
      large([for (final l in wrapText(text, big)) centered(l, big)]);

  final delivery = slip.delivery;
  final where = delivery != null
      ? t.prtSlipDelivery
      : slip.takeaway
          ? t.prtSlipTakeaway
          : t.prtSlipTable(slip.tableName ?? '').trim();
  final lines = <SlipLine>[
    ...largeCentered(slip.stationName.toUpperCase()),
    if (slip.isVoid) ...largeCentered(t.prtSlipVoid),
    if (slip.reprint) SlipLine(centered(t.prtSlipReprint, width)),
    SlipLine(doubleRule(width)),
    ...largeCentered(where),
    SlipLine(leftRight(slip.orderNumber, _time(slip.at), width)),
    SlipLine(leftRight(slip.isVoid ? t.prtSlipVoided : t.prtSlipRound(slip.round),
        slip.guestCount == null ? '' : t.prtSlipGuests(slip.guestCount!), width)),
    ...normal(labelValue(t.prtSlipBy, slip.byName, width)),
    if (delivery != null) ...normal(_goesTo(delivery, slip.customerName, width, t)),
    SlipLine(rule(width)),
  ];
  // Course headings only when the slip spans more than one course.
  final items = printedItems(slip);
  final courses = items.where((l) => !l.addOn).map((l) => l.course).toSet();
  int? course;
  for (final l in items) {
    if (l.addOn) {
      // An add-on belongs to the item above it: indented, never a line of its own.
      lines.addAll(large(_indented('+ ${_qty(l.quantity)} ${l.productName}', 2, big)));
      continue;
    }
    if (courses.length > 1 && l.course != course) {
      course = l.course;
      lines.add(SlipLine(centered(t.prtSlipCourse(l.course), width)));
    }
    lines.addAll(large(wrapText('${_qty(l.quantity)} x ${l.productName}', big)));
    if (l.note != null && l.note!.trim().isNotEmpty) {
      lines.addAll(large(_indented('>> ${l.note!.trim()}', 2, big)));
    }
    if (slip.isVoid && l.voidReason != null && l.voidReason!.trim().isNotEmpty) {
      lines.addAll(normal(_indented(t.prtSlipReason(l.voidReason!.trim()), 2, width)));
    }
  }
  lines.add(SlipLine(rule(width)));
  return lines;
}

/// Whose delivery it is and where it goes, for the slip and the bill.
List<String> _goesTo(DeliveryInfo d, String? customer, int width, AppLocalizations t) => [
      for (final (label, value) in [
        (t.prtBillCustomer, customer ?? ''),
        (t.prtDeliveryPhone, d.phone),
        (t.prtRider, d.riderName ?? ''),
      ])
        if (value.trim().isNotEmpty) ...labelValue(label, value.trim(), width),
      if (d.address.trim().isNotEmpty) ...[
        '${t.prtDeliveryAddress}:',
        ..._indented(d.address.trim(), 2, width),
      ],
    ];

/// The slip as plain text (one string, large lines included at their half
/// width) — for previews and tests; the printer gets [encodeSlip].
String buildSlipText(PrepSlip slip,
        {required int width, AppLocalizations? strings}) =>
    buildSlipLines(slip, width: width, strings: strings)
        .map((l) => l.text)
        .join('\n');

/// `GS ! 0x11` / `GS ! 0x00` — character size double width and height / normal.
const List<int> escLargeOn = [0x1D, 0x21, 0x11];
const List<int> escLargeOff = [0x1D, 0x21, 0x00];

/// Encodes a slip as an ESC/POS job, switching large print on and off around
/// the [SlipLine.big] lines; ends with feeds and a partial cut like a receipt.
List<int> encodeSlip(List<SlipLine> lines) {
  const lf = 0x0A;
  final out = <int>[...escInit];
  var large = false;
  for (final l in lines) {
    if (l.big != large) {
      out.addAll(l.big ? escLargeOn : escLargeOff);
      large = l.big;
    }
    out
      ..addAll(asciiBytes(l.text))
      ..add(lf);
  }
  if (large) out.addAll(escLargeOff);
  out
    ..addAll(const [lf, lf, lf])
    ..addAll(escPartialCut);
  return out;
}

/// The bill handed to the customer: itemised and priced by the server, and
/// plainly NOT a receipt. It is not fiscal — the fiscal receipt is the one
/// printed after payment.
String buildBillText(
  RestaurantBill bill, {
  required String companyName,
  required String branchName,
  required int width,
  List<String> companyDetailLines = const [],
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final delivery = bill.delivery;
  final where = delivery != null
      ? t.prtBillDelivery
      : bill.takeaway
          ? t.prtBillTakeaway
          : t.prtBillTable(bill.tableName ?? '').trim();
  final charges = bill.charges;
  final deposit = charges == null ? 0.0 : math.min(charges.depositAvailable, bill.grossTotal);
  final lines = <String>[
    centered(companyName, width),
    for (final d in companyDetailLines) centered(d, width),
    if (branchName.isNotEmpty) centered(branchName, width),
    '',
    centered(t.prtBillNotReceipt, width),
    if (bill.printCount > 1) centered(t.prtBillReprint(bill.printCount - 1), width),
    doubleRule(width),
    leftRight(where, bill.orderNumber, width),
    if (delivery != null)
      ..._goesTo(delivery, bill.customerName, width, t)
    else if ((bill.customerName ?? '').isNotEmpty)
      ...labelValue(t.prtBillCustomer, bill.customerName!, width),
    if (bill.guestCount != null) leftRight(t.prtBillGuests, '${bill.guestCount}', width),
    ...labelValue(t.prtBillServedBy, bill.serverName, width),
    leftRight(t.prtDate, _time(bill.billedAt), width),
    rule(width),
  ];
  for (final l in bill.lines) {
    lines.addAll(wrapText(l.productName, width));
    lines.add(leftRight('  ${_qty(l.quantity)} x ${formatAmount(l.unitPrice)}',
        formatAmount(l.amount), width));
    if (l.offerSaving > 0 && (l.offerName ?? '').isNotEmpty) {
      lines.addAll(wrapText(l.offerName!, width - 2).map((s) => '  $s'));
    }
  }
  lines.addAll([
    rule(width),
    // Worked out by the server on top of the food; the totals include them.
    if (charges != null && charges.serviceAmount > 0)
      leftRight(t.prtBillServiceCharge(_qty(charges.servicePercent)),
          formatAmount(charges.serviceAmount), width),
    if (charges != null && charges.deliveryFee > 0)
      leftRight(t.prtBillDeliveryFee, formatAmount(charges.deliveryFee), width),
    leftRight(t.prtBillNet, formatAmount(bill.netTotal), width),
    leftRight('VAT', formatAmount(bill.vatTotal), width),
    doubleRule(width),
    leftRight(t.prtTotalCurrency(bill.currency), formatAmount(bill.grossTotal), width),
    if (bill.offerSaving > 0)
      leftRight(t.prtYouSaved, formatAmount(bill.offerSaving), width),
    if (deposit > 0) ...[
      leftRight(t.prtBillDeposit, '-${formatAmount(deposit)}', width),
      leftRight(t.prtBillToPay(bill.currency),
          formatAmount(charges!.amountDue ?? bill.grossTotal - deposit), width),
    ],
    doubleRule(width),
    '',
    centered(t.prtBillPayAtCashier, width),
    centered(t.prtBillReceiptAfter1, width),
    centered(t.prtBillReceiptAfter2, width),
  ]);
  return lines.join('\n');
}
