import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../app/format.dart';
import '../core/export/report_doc.dart';
import 'quick_sale_service.dart';

/// Quick sale receipts: the slip text, its ESC/POS bytes, the Bluetooth
/// printer it goes to, and the shareable copy.
///
/// A phone receipt is **not a fiscal receipt** (ERP ADR-0074): it carries no
/// fiscal block, because fiscal details only ever come from real
/// fiscalisation, and the slip says so in plain words.

const String kNotFiscalLine = 'Not a fiscal receipt';

/// The receipt as plain text, [width] characters wide (32 on a 58 mm roll, 48
/// on 80 mm).
String receiptText(QsReceipt r, {int width = 32}) {
  final out = StringBuffer();
  final rule = '-' * width;

  void center(String s) {
    for (final part in _wrap(s, width)) {
      final pad = ((width - part.length) / 2).floor();
      out.writeln('${' ' * (pad < 0 ? 0 : pad)}$part');
    }
  }

  void pair(String left, String right) {
    final space = width - left.length - right.length;
    if (space >= 1) {
      out.writeln('$left${' ' * space}$right');
    } else {
      out.writeln(left);
      out.writeln(right.padLeft(width));
    }
  }

  if ((r.companyName ?? '').isNotEmpty) center(r.companyName!);
  if ((r.branchName ?? '').isNotEmpty) center(r.branchName!);
  out.writeln(rule);
  pair('Receipt', r.invoiceNumber);
  pair('Date', _stamp(r.at));
  if ((r.tillName ?? '').isNotEmpty) pair('Till', _cut(r.tillName!, width - 6));
  if ((r.servedBy ?? '').isNotEmpty) {
    pair('Served by', _cut(r.servedBy!, width - 11));
  }
  pair('Customer', _cut(r.customerName, width - 10));
  out.writeln(rule);
  for (final l in r.lines) {
    for (final part in _wrap(l.name, width)) {
      out.writeln(part);
    }
    pair('  ${qty(l.quantity)} ${l.unitCode}', _money(l.amount));
    for (final s in l.serialText) {
      for (final part in _wrap(s, width - 2)) {
        out.writeln('  $part');
      }
    }
    if (l.discount > 0) pair('  less discount', _money(l.discount));
    if (l.offer case final offer?) {
      final saving = _money(offer.saving);
      pair('  ${_cut(offer.name, width - saving.length - 3)}', saving);
    }
  }
  out.writeln(rule);
  pair('TOTAL ${r.currency}', _money(r.total));
  if (r.vat > 0) pair('VAT included', _money(r.vat));
  if (r.discountTotal > 0) pair('You saved', _money(r.discountTotal));
  pair(r.tender.label, _money(r.tendered));
  if (r.change > 0) pair('Change', _money(r.change));
  out.writeln(rule);
  center(kNotFiscalLine);
  center('Thank you');
  return out.toString();
}

/// [text] as an ESC/POS print job: reset, the text in printable ASCII, a few
/// feeds and a partial cut.
List<int> escPosBytes(String text) {
  const lf = 0x0A;
  final out = <int>[0x1B, 0x40];
  for (final u in text.codeUnits) {
    if (u == lf) {
      out.add(lf);
    } else if (u >= 0x20 && u <= 0x7E) {
      out.add(u);
    } else {
      out.add(_ascii[u] ?? 0x3F);
    }
  }
  out.addAll(const [lf, lf, lf, lf]);
  out.addAll(const [0x1D, 0x56, 0x42, 0x00]);
  return out;
}

/// Close-enough ASCII for the characters names and dashes most often carry.
const Map<int, int> _ascii = {
  0x2014: 0x2D, // em dash
  0x2013: 0x2D, // en dash
  0x2019: 0x27, // right single quote
  0x2018: 0x27,
  0x201C: 0x22,
  0x201D: 0x22,
  0x00A0: 0x20, // no-break space
  0x00B7: 0x2E, // middle dot
};

/// The receipt as a document the share sheet can send as a PDF or text.
ExportDoc receiptDoc(QsReceipt r) => ExportDoc(
      title: 'Receipt ${r.invoiceNumber}',
      subtitle: [r.companyName, r.branchName]
          .whereType<String>()
          .where((s) => s.isNotEmpty)
          .join(' · '),
      meta: [
        'Date: ${_stamp(r.at)}',
        'Customer: ${r.customerName}',
        if ((r.servedBy ?? '').isNotEmpty) 'Served by: ${r.servedBy}',
      ],
      columns: const ['Item', 'Qty', 'Amount'],
      rows: [
        for (final l in r.lines)
          [
            Cell.text([l.name, ...l.serialText].join('\n')),
            Cell.text('${qty(l.quantity)} ${l.unitCode}'),
            Cell.money(l.amount, currency: r.currency),
          ],
      ],
      totals: [
        DocTotal('Total', Cell.money(r.total, currency: r.currency)),
        if (r.vat > 0)
          DocTotal('VAT included', Cell.money(r.vat, currency: r.currency)),
        DocTotal(r.tender.label, Cell.money(r.tendered, currency: r.currency)),
        if (r.change > 0)
          DocTotal('Change', Cell.money(r.change, currency: r.currency)),
      ],
      footnote: '$kNotFiscalLine. Sold from a phone till.',
    );

String _money(double v) => groupDigits(v, decimals: v == v.roundToDouble() ? 0 : 2);

String _stamp(DateTime at) {
  final t = at.toLocal();
  String two(int n) => n.toString().padLeft(2, '0');
  return '${t.year}-${two(t.month)}-${two(t.day)} ${two(t.hour)}:${two(t.minute)}';
}

String _cut(String s, int max) =>
    max <= 1 || s.length <= max ? s : '${s.substring(0, max - 1)}.';

List<String> _wrap(String s, int width) {
  final words = s.trim().split(RegExp(r'\s+'));
  final lines = <String>[];
  var line = '';
  for (final w in words) {
    if (w.isEmpty) continue;
    final word = w.length > width ? w.substring(0, width) : w;
    if (line.isEmpty) {
      line = word;
    } else if (line.length + 1 + word.length <= width) {
      line = '$line $word';
    } else {
      lines.add(line);
      line = word;
    }
  }
  if (line.isNotEmpty) lines.add(line);
  return lines.isEmpty ? [''] : lines;
}

/// A paired Bluetooth printer, as the settings remember it.
class BtPrinter {
  const BtPrinter({required this.name, required this.address});

  final String name;
  final String address;
}

/// Printing to a paired Bluetooth ESC/POS printer through the small native
/// bridge in `MainActivity.kt` (channel `orbix/bt_printer`) — the same bridge
/// the Android POS uses. Android only: the iPhone PWA has no Bluetooth from
/// the browser, so it shares the receipt instead.
class ReceiptPrinter {
  ReceiptPrinter._();

  static const _channel = MethodChannel('orbix/bt_printer');
  static const _kName = 'hq.receipt_printer.name';
  static const _kAddress = 'hq.receipt_printer.address';
  static const _kWidth = 'hq.receipt_printer.width';

  /// Whether this build can print over Bluetooth at all.
  static bool get supported =>
      !kIsWeb && defaultTargetPlatform == TargetPlatform.android;

  /// The paired devices. The first call asks for the "Nearby devices"
  /// permission on Android 12 and later; until it is granted the list is empty.
  static Future<List<BtPrinter>> paired() async {
    if (!supported) return const [];
    try {
      final raw =
          await _channel.invokeListMethod<Map<dynamic, dynamic>>('bonded') ??
              const [];
      return [
        for (final d in raw)
          if (d['address'] != null)
            BtPrinter(
              name: (d['name'] ?? 'Printer').toString(),
              address: d['address'].toString(),
            ),
      ];
    } on PlatformException {
      return const [];
    } on MissingPluginException {
      return const [];
    }
  }

  static Future<BtPrinter?> saved() async {
    final prefs = await SharedPreferences.getInstance();
    final address = prefs.getString(_kAddress);
    if (address == null || address.isEmpty) return null;
    return BtPrinter(name: prefs.getString(_kName) ?? address, address: address);
  }

  static Future<void> save(BtPrinter? printer) async {
    final prefs = await SharedPreferences.getInstance();
    if (printer == null) {
      await prefs.remove(_kName);
      await prefs.remove(_kAddress);
    } else {
      await prefs.setString(_kName, printer.name);
      await prefs.setString(_kAddress, printer.address);
    }
  }

  /// Characters per line: 32 (58 mm roll, the usual phone printer) or 48.
  static Future<int> width() async {
    final prefs = await SharedPreferences.getInstance();
    return prefs.getInt(_kWidth) == 48 ? 48 : 32;
  }

  static Future<void> saveWidth(int width) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setInt(_kWidth, width == 48 ? 48 : 32);
  }

  /// Prints [r] on the saved printer. Throws a [StateError] with a sentence
  /// for the attendant when it cannot.
  static Future<void> print(QsReceipt r) async {
    final printer = await saved();
    if (printer == null) {
      throw StateError('Choose a receipt printer in You → Receipt printer.');
    }
    final bytes = escPosBytes(receiptText(r, width: await width()));
    try {
      await _channel.invokeMethod<void>('print', {
        'address': printer.address,
        'bytes': Uint8List.fromList(bytes),
      });
    } on PlatformException catch (e) {
      throw StateError(e.message ?? 'The receipt could not be printed.');
    } on MissingPluginException {
      throw StateError('This phone cannot print receipts.');
    }
  }
}
