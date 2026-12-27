/// Pure receipt rendering: turns a finalised [Receipt] into a monospaced,
/// column-fixed text block and encodes it to printer bytes. Deliberately free of
/// Flutter / Riverpod / dart:ffi so it can be unit-tested in isolation and reused
/// by both the thermal (ESC/POS) and plain-text paths.
///
/// Two widths are supported: **32 columns** (58 mm paper) and **48 columns**
/// (80 mm paper). Every emitted content line is `<= width` characters, so the
/// printer never soft-wraps a total out of alignment.
///
/// G-64: every printed word comes from the strings passed as `strings`
/// (the till's receipt language); omitted, the receipt prints in English.
library;

import 'package:intl/intl.dart';

import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/enums.dart';
import '../../models/sale.dart';
import '../../models/stock_batch.dart';

/// Standard column counts for the two supported paper widths.
const int kCols58mm = 32;
const int kCols80mm = 48;

// --------------------------------------------------------------------------
// ESC/POS control sequences
// --------------------------------------------------------------------------

/// `ESC @` — initialise printer (clear buffer, reset modes). `0x1B 0x40`.
const List<int> escInit = [0x1B, 0x40];

/// `GS V 66 0` — feed and **partial cut**. `0x1D 0x56 0x42 0x00`.
const List<int> escPartialCut = [0x1D, 0x56, 0x42, 0x00];

/// `ESC p 0 25 250` — cash-drawer kick on pin 2. `0x1B 0x70 0x00 0x19 0xFA`.
const List<int> escDrawerKick = [0x1B, 0x70, 0x00, 0x19, 0xFA];

/// Line feed.
const int _lf = 0x0A;

/// Form feed (plain-text mode page eject).
const int _ff = 0x0C;

// --------------------------------------------------------------------------
// Layout helpers (exposed for unit testing)
// --------------------------------------------------------------------------

/// Centres [text] within [width] by left-padding with spaces. If [text] is at
/// least [width] long it is returned unchanged (the printer soft-wraps it) so a
/// long company name is never silently truncated.
String centered(String text, int width) {
  if (text.length >= width) return text;
  final pad = (width - text.length) ~/ 2;
  return (' ' * pad) + text;
}

/// Renders [left] flush-left and [right] flush-right on a single [width]-wide
/// line. [right] is preserved (truncated only if it alone exceeds [width]);
/// [left] is truncated to whatever space remains. The result is exactly [width]
/// characters wide.
String leftRight(String left, String right, int width) {
  var r = right.length > width ? right.substring(0, width) : right;
  final maxLeft = width - r.length;
  final l = left.length > maxLeft ? left.substring(0, maxLeft) : left;
  final gap = width - l.length - r.length;
  return l + (' ' * gap) + r;
}

/// A full-width horizontal rule of dashes.
String rule(int width) => '-' * width;

/// A full-width section divider of equals signs.
String doubleRule(int width) => '=' * width;

/// A `LABEL: value` field line. Kept on one line, value flush-right, while
/// both fit; otherwise the label gets its own line and the value is wrapped
/// flush-right beneath it, so a long customer name is never cut short.
List<String> labelValue(String label, String value, int width) {
  if (label.length + 1 + value.length <= width) {
    return [leftRight(label, value, width)];
  }
  return [
    label,
    for (final part in wrapText(value, width)) part.padLeft(width),
  ];
}

/// Word-wraps [text] to lines no wider than [width]. Words longer than [width]
/// are hard-split. Always returns at least one (possibly empty) line.
List<String> wrapText(String text, int width) {
  final words = text.split(RegExp(r'\s+')).where((w) => w.isNotEmpty).toList();
  if (words.isEmpty) return [''];
  final lines = <String>[];
  var cur = '';
  for (var w in words) {
    while (w.length > width) {
      if (cur.isNotEmpty) {
        lines.add(cur);
        cur = '';
      }
      lines.add(w.substring(0, width));
      w = w.substring(width);
    }
    if (cur.isEmpty) {
      cur = w;
    } else if (cur.length + 1 + w.length <= width) {
      cur = '$cur $w';
    } else {
      lines.add(cur);
      cur = w;
    }
  }
  if (cur.isNotEmpty) lines.add(cur);
  return lines;
}

// --------------------------------------------------------------------------
// Receipt text
// --------------------------------------------------------------------------

int _max(int a, int b) => a > b ? a : b;

String _qty(double q) =>
    formatAmount(q, decimals: q % 1 == 0 ? 0 : 3);

/// The tax-category letter printed beside a line, using the TRA letter codes:
/// A = standard rate, C = zero-rated, E = exempt. A line journalled before
/// [InvoiceLine.vatStatus] was carried falls back to its rate: taxed means A,
/// untaxed is left blank because zero-rated and exempt cannot be told apart.
String taxCodeFor(InvoiceLine l) => switch (l.vatStatus) {
      VatStatus.standard => 'A',
      VatStatus.zeroRated => 'C',
      VatStatus.exempt => 'E',
      VatStatus.unknown => l.vatRate > 0 ? 'A' : '',
    };

/// A tender's name as printed: the wire token spelled out in English
/// (MOBILE MONEY), or its name in the receipt language.
String tenderPrintName(TenderType type, AppLocalizations t) => switch (type) {
      TenderType.cash => t.prtTenderCash,
      TenderType.mobileMoney => t.prtTenderMobileMoney,
      TenderType.cheque => t.prtTenderCheque,
      TenderType.card => t.prtTenderCard,
      TenderType.complimentary => t.prtTenderComplimentary,
      TenderType.deposit => t.prtTenderDeposit,
      TenderType.voucher => t.prtTenderVoucher,
      TenderType.points => t.prtTenderPoints,
    };

/// A VAT rate as a percentage label. The API has sent both 18 and 0.18.
String _ratePercent(double rate) {
  final pct = rate <= 1 ? rate * 100 : rate;
  final rounded = (pct * 100).round() / 100;
  return rounded % 1 == 0
      ? '${rounded.toInt()}%'
      : '${rounded.toStringAsFixed(2).replaceFirst(RegExp(r'0$'), '')}%';
}

/// Who served a restaurant sale and where (J COB 2026-10-30): printed under the
/// cashier as WAITER and TABLE / ORDER. Known straight after the restaurant
/// payment; a later reprint from the sales list does not carry it.
typedef ServedBy = ({String waiter, String where, String order});

/// The units of a tracked line and their warranty (ERP ADR-0078), printed on a
/// gift receipt too: the warranty is claimed on the number. Nothing otherwise.
List<String> serialLines(InvoiceLine l, int width, AppLocalizations t) {
  final out = <String>[];
  for (var i = 0; i < l.serials.length; i++) {
    final s = l.serials[i];
    for (final part in wrapText('${t.prtSerial}: ${s.number}', width - 2)) {
      out.add('  $part');
    }
    // Units of one line share a warranty: said once, under the last of them.
    final until = DateTime.tryParse(s.warrantyUntil ?? '');
    final next = i + 1 < l.serials.length ? l.serials[i + 1].warrantyUntil : null;
    if (until != null && next != s.warrantyUntil) {
      out.add('  ${t.prtWarrantyUntil} ${DateFormat('dd-MM-yyyy').format(until)}');
    }
  }
  return out;
}

/// "Batch A12  Exp 31-12-2026" for each batch a line was sold from (ERP
/// ADR-0083); on two rows when the paper is too narrow for one.
List<String> batchLines(InvoiceLine l, int width, AppLocalizations t) {
  final out = <String>[];
  for (final b in l.batches) {
    final lot = b.lotNumber?.trim() ?? '';
    if (lot.isEmpty) continue;
    final date = batchDate(b.expiryDate);
    final batch = '${t.prtBatch} $lot';
    final expiry = date == null ? null : '${t.prtExpiry} $date';
    final row = expiry == null ? batch : '$batch  $expiry';
    if (row.length <= width - 2) {
      out.add('  $row');
    } else {
      out.addAll(wrapText(batch, width - 2).map((s) => '  $s'));
      if (expiry != null) out.add('  $expiry');
    }
  }
  return out;
}

/// Builds the full receipt as a newline-joined string for [width] columns.
///
/// Laid out after the TRA-style supermarket receipt: centred company header
/// (name, address/contacts/TIN/VRN, branch), a customer block, the receipt
/// number/date/time/cashier block, an item table (Description / Qty / Amount
/// plus the tax letter), the tax totals, the tenders and change, then a
/// thank-you footer. This is an ordinary sales receipt: it carries none of the
/// fiscal markings (legal-receipt banners, serial/UIN, Z number, verification
/// code, QR) — those may only be printed from a real TRA fiscalisation.
///
/// When [gift] is true all prices are hidden (line amounts, unit prices and the
/// totals block) — only item names and quantities remain, as a returns slip.
/// When [reversed] is true a `*** REVERSED ***` banner is appended, followed by
/// the approver when [reversedBy] is given.
///
/// [copy] marks a reprint (`*** COPY ***` under the header), so a second
/// receipt can never pass as a second sale for a return or an expense claim
/// (POS-G19). The first print of a sale is unchanged.
String buildReceiptText({
  required Receipt receipt,
  required String companyName,
  required String branchName,
  required String cashierName,
  required int width,
  required bool gift,
  bool copy = false,
  bool reversed = false,
  String? reversedBy,
  DateTime? now,
  List<String> companyDetailLines = const [],
  ServedBy? served,
  AppLocalizations? strings,
}) {
  final t = strings ?? L10n.en;
  final inv = receipt.invoice;
  final lines = <String>[];
  final when = (inv.finalisedAt ?? now ?? DateTime.now()).toLocal();

  // Header: company name, then the detail block (address/contacts/TIN/VRN,
  // each centred and wrapped to width), then the branch name.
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

  // ERP ADR-0068: a sale rung while the till was offline is marked as such on
  // every print — the first one and every reprint, before and after sync.
  if (inv.soldOffline) {
    lines.add(doubleRule(width));
    lines.add(centered(t.prtOfflineSale, width));
  }

  if (copy) {
    lines.add(doubleRule(width));
    lines.add(centered(t.prtCopy, width));
  }

  // Customer block
  lines.add(doubleRule(width));
  final customer = (inv.customerName ?? '').trim();
  lines.addAll(labelValue(
      t.prtCustomerName, customer.isEmpty ? t.prtNotApplicable : customer, width));

  // Receipt block
  lines.add(doubleRule(width));
  lines.addAll(labelValue(t.prtReceiptNo, inv.invoiceNumber, width));
  final offNo = inv.offlineNumber?.trim() ?? '';
  if (inv.soldOffline && offNo.isNotEmpty && offNo != inv.invoiceNumber) {
    lines.addAll(labelValue(t.prtOfflineNo, offNo, width));
  }
  lines.addAll(labelValue(
      t.prtReceiptDate, DateFormat('dd-MM-yyyy').format(when), width));
  lines.addAll(labelValue(
      t.prtReceiptTime, DateFormat('HH:mm:ss').format(when), width));
  if (cashierName.isNotEmpty) {
    lines.addAll(labelValue(t.prtCashierLabel, cashierName, width));
  }
  if (served != null) {
    if (served.waiter.trim().isNotEmpty) {
      lines.addAll(labelValue(t.prtWaiterLabel, served.waiter.trim(), width));
    }
    final where = [served.where.trim(), served.order.trim()].where((s) => s.isNotEmpty).join(' / ');
    if (where.isNotEmpty) lines.addAll(labelValue(t.prtTableOrderLabel, where, width));
  }
  lines.add(doubleRule(width));

  // Item table. Qty and Amount columns are sized to the widest value on this
  // receipt so a large total never pushes a row past the paper edge.
  if (receipt.lines.isEmpty) {
    lines.add(centered(t.prtLinesNotLoaded, width));
  } else {
    // Column headings in the receipt language; a column is never narrower
    // than its heading (English: Qty 4, Amount 7 — as before).
    final hDesc = t.prtColDescription;
    final hQty = t.prtColQty;
    final hAmt = t.prtColAmount;
    final qtyW = receipt.lines
        .map((l) => _qty(l.quantity).length + 1)
        .fold<int>(_max(4, hQty.length + 1), (a, b) => a > b ? a : b);
    final amtW = gift
        ? 0
        : receipt.lines
            .map((l) => formatAmount(l.grossAmount).length + 1)
            .fold<int>(_max(7, hAmt.length + 1), (a, b) => a > b ? a : b);
    final codeW = gift ? 0 : 2;
    final numbersW = qtyW + amtW + codeW;
    // Too little room left for a readable name (a huge amount on 58 mm paper):
    // stack instead — the name on its own full-width line(s), the numbers
    // flush-right beneath it.
    // 12 = the 'Description' heading plus a space.
    final stacked = width - numbersW < _max(12, hDesc.length + 1);
    final nameW = stacked ? width : width - numbersW;
    String numbers(String qty, String amt, String code) =>
        qty.padLeft(qtyW) +
        (gift ? '' : amt.padLeft(amtW) + code.padLeft(codeW));

    lines.add(stacked
        ? leftRight(hDesc, numbers(hQty, hAmt, ''), width)
        : hDesc.padRight(nameW) + numbers(hQty, hAmt, ''));
    for (final l in receipt.lines) {
      final nameLines = wrapText(l.productName, nameW);
      final row = numbers(_qty(l.quantity), formatAmount(l.grossAmount),
          gift ? '' : taxCodeFor(l));
      if (stacked) {
        lines.addAll(nameLines);
        lines.add(row.padLeft(width));
      } else {
        lines.add(nameLines.first.padRight(nameW) + row);
        lines.addAll(nameLines.skip(1));
      }
      if (!gift) {
        if (l.quantity != 1) {
          lines.add('  @ ${formatAmount(l.unitPriceAmount)}');
        }
        if (l.offerDiscount > 0) {
          final off = '-${formatAmount(l.offerDiscount)}';
          final named = wrapText(l.offerName ?? '', _max(8, width - off.length - 3));
          for (final part in named.take(named.length - 1)) {
            lines.add('  $part');
          }
          lines.add(leftRight('  ${named.last}', off, width));
        }
        final rest = l.lineDiscountAmount - l.offerDiscount;
        if (rest > 0.0001) lines.add(t.prtLessDiscount(formatAmount(rest)));
      }
      lines.addAll(serialLines(l, width, t));
      lines.addAll(batchLines(l, width, t));
    }
  }
  lines.add(doubleRule(width));

  // Totals + tenders (hidden on a gift receipt)
  if (gift) {
    lines.add(centered(t.prtGiftPricesHidden, width));
  } else {
    // labelValue, not leftRight: at 58 mm a multi-million total leaves no room
    // beside its label, and leftRight would cut the label short.
    lines.addAll(labelValue(
        t.prtTotalExclTax, formatAmount(inv.netTotalAmount), width));
    // One line per standard rate on the receipt, in first-seen order.
    final byRate = <String, double>{};
    for (final l in receipt.lines) {
      if (taxCodeFor(l) != 'A') continue;
      final key = _ratePercent(l.vatRate);
      byRate[key] = (byRate[key] ?? 0) + l.vatAmount;
    }
    for (final e in byRate.entries) {
      lines.addAll(labelValue(t.prtTaxRate(e.key), formatAmount(e.value), width));
    }
    lines.addAll(
        labelValue(t.prtTotalTax, formatAmount(inv.vatTotalAmount), width));
    lines.addAll(labelValue(t.prtTotalInclTax,
        '${inv.currency} ${formatAmount(inv.grossTotalAmount)}', width));
    if (inv.billDiscount > 0) {
      lines.addAll(labelValue(t.prtBillDiscount, formatAmount(inv.billDiscount), width));
    }
    if (inv.offerSaving > 0) {
      lines.addAll(labelValue(t.prtYouSaved, formatAmount(inv.offerSaving), width));
    }
    lines.add(doubleRule(width));
    for (final p in receipt.payments) {
      if (p.goodsReturned > 0) {
        lines.addAll(labelValue(
            t.prtGoodsReturned, formatAmount(p.goodsReturned), width));
        // Nothing but the goods: no money came in on this payment.
        if (receipt.printedAmount(p) < 0.005) continue;
      }
      // The wire token spelled out (MOBILE MONEY), not the till's short label.
      lines.addAll(labelValue(tenderPrintName(p.tenderType, t),
          formatAmount(receipt.printedAmount(p)), width));
      final givenTo = p.reference?.trim() ?? '';
      if (p.tenderType == TenderType.complimentary && givenTo.isNotEmpty) {
        lines.addAll(wrapText(t.prtGivenTo(givenTo), width));
      }
    }
    if (receipt.changeDue > 0) {
      lines.addAll(
          labelValue(t.prtChange, formatAmount(receipt.changeDue), width));
    }
    // ERP ADR-0086: what is left on a voucher, and the customer's points.
    for (final v in receipt.vouchers) {
      lines.addAll(labelValue(t.prtVoucherLeft(v.last4), formatAmount(v.balance), width));
    }
    if (inv.pointsEarned > 0) {
      lines.addAll(
          labelValue(t.prtPointsEarned, formatAmount(inv.pointsEarned, decimals: 0), width));
    }
    if (inv.pointsBalance != null) {
      lines.addAll(
          labelValue(t.prtPointsBalance, formatAmount(inv.pointsBalance!, decimals: 0), width));
    }
    // G-44: a sale put on the customer's account — what they still owe for it,
    // and a line for them to sign that they took the goods on credit.
    final owed = receipt.onAccountAmount;
    if (owed > 0) {
      lines.addAll(labelValue(t.prtOnAccount, formatAmount(owed), width));
      lines.add('');
      lines.add(t.prtCustomerSignature);
      lines.add('');
      lines.add(rule(width));
    }
  }

  // Footer
  lines.add('');
  lines.add(centered(t.prtThankYou, width));
  if (inv.awaitingSync) {
    lines.add('');
    for (final wrapped in wrapText(t.prtSoldOfflineNote, width)) {
      lines.add(centered(wrapped, width));
    }
  }
  if (reversed) {
    lines.add('');
    lines.add(centered(t.prtReversed, width));
    if (reversedBy != null && reversedBy.isNotEmpty) {
      for (final wrapped in wrapText(t.prtApprovedByName(reversedBy), width)) {
        lines.add(centered(wrapped, width));
      }
    }
  }

  return lines.join('\n');
}

/// A short self-test receipt for the Setup "Test print" button, so the operator
/// can verify paper width and alignment before go-live.
String sampleReceiptText({required int width, AppLocalizations? strings}) {
  final t = strings ?? L10n.en;
  final lines = <String>[
    centered('OrbixPOS', width),
    centered(t.prtTestPrint, width),
    '',
    leftRight(t.prtWidth, t.prtWidthCols(width), width),
    leftRight(t.prtDate, DateFormat('yyyy-MM-dd HH:mm').format(DateTime.now()),
        width),
    rule(width),
    leftRight(t.prtSampleItemA, formatAmount(1000), width),
    leftRight(t.prtSampleItemB, formatAmount(2500), width),
    rule(width),
    leftRight(t.prtTotalCurrency('TZS'), formatAmount(3500), width),
    '',
    centered(t.prtAlignmentOk1, width),
    centered(t.prtAlignmentOk2, width),
  ];
  return lines.join('\n');
}

// --------------------------------------------------------------------------
// Byte encoders
// --------------------------------------------------------------------------

/// Maps a string to printable-ASCII bytes: keeps `0x20`–`0x7E` and line feeds,
/// replacing everything else (accents, tabs, control chars) with `?`. Thermal
/// heads reliably render the ASCII range on the default CP437 code page.
List<int> asciiBytes(String s) {
  final out = <int>[];
  for (final u in s.codeUnits) {
    if (u == _lf) {
      out.add(_lf);
    } else if (u >= 0x20 && u <= 0x7E) {
      out.add(u);
    } else {
      out.add(0x3F); // '?'
    }
  }
  return out;
}

/// Encodes [text] as an ESC/POS job: `ESC @` init, optional cash-drawer kick,
/// the receipt body, a few feeds, then a partial cut.
List<int> encodeEscPos(String text, {bool kickDrawer = false}) {
  final out = <int>[];
  out.addAll(escInit);
  if (kickDrawer) out.addAll(escDrawerKick);
  out.addAll(asciiBytes(text));
  out.addAll(const [_lf, _lf, _lf, _lf]);
  out.addAll(escPartialCut);
  return out;
}

/// Encodes [text] as a plain-text job: the body then a form feed (page eject).
/// For printers driven as a generic/text device with no ESC/POS cutter.
List<int> encodePlainText(String text) {
  final out = <int>[];
  out.addAll(asciiBytes(text));
  out.addAll(const [_lf, _lf]);
  out.add(_ff);
  return out;
}

/// Convenience: build the receipt text for [mode] and encode it to bytes.
/// [mode] is `'escpos'` (default) or `'plain'`.
List<int> buildReceiptBytes({
  required Receipt receipt,
  required String companyName,
  required String branchName,
  required String cashierName,
  required int width,
  required String mode,
  required bool gift,
  bool copy = false,
  bool reversed = false,
  String? reversedBy,
  bool kickDrawer = false,
  DateTime? now,
  List<String> companyDetailLines = const [],
  ServedBy? served,
  AppLocalizations? strings,
}) {
  final text = buildReceiptText(
    receipt: receipt,
    companyName: companyName,
    branchName: branchName,
    cashierName: cashierName,
    width: width,
    gift: gift,
    copy: copy,
    reversed: reversed,
    reversedBy: reversedBy,
    now: now,
    companyDetailLines: companyDetailLines,
    served: served,
    strings: strings,
  );
  return mode == 'plain'
      ? encodePlainText(text)
      : encodeEscPos(text, kickDrawer: kickDrawer);
}
