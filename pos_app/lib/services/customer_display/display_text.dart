/// What the customer display shows, and the exact bytes for each kind of
/// display (POS-G37, ERP ADR-0081). Pure: no port, no state.
library;

import 'dart:typed_data';

import '../../core/money.dart';
import 'display_settings.dart';

const int kDisplayCols = 20;
const int kDisplayDigits = 8;

/// One thing to show. [decimals] is the sale currency's decimal places.
sealed class DisplayMessage {
  const DisplayMessage({this.decimals = 0});
  final int decimals;
}

/// Between sales: [text] (the shop) and [welcome]; a numbers display shows 0.
class DisplayIdle extends DisplayMessage {
  const DisplayIdle({this.text = '', this.welcome = '', super.decimals});
  final String text;
  final String welcome;
}

/// An item was added or changed. Prices are null while the till has none.
class DisplayItem extends DisplayMessage {
  const DisplayItem({
    required this.name,
    required this.quantity,
    required this.unitPrice,
    required this.lineTotal,
    required this.runningTotal,
    super.decimals,
  });
  final String name;
  final double quantity;
  final double? unitPrice;
  final double? lineTotal;

  /// The basket so far — what a numbers display shows. Null when a line has no
  /// price yet: a total that is short is a wrong amount.
  final double? runningTotal;
}

/// The amount to pay; null when the till does not know it yet.
class DisplayTotal extends DisplayMessage {
  const DisplayTotal({required this.label, required this.amount, super.decimals});
  final String label;
  final double? amount;
}

class DisplayPaid extends DisplayMessage {
  const DisplayPaid({
    required this.paidLabel,
    required this.paid,
    required this.changeLabel,
    required this.change,
    super.decimals,
  });
  final String paidLabel;
  final double paid;
  final String changeLabel;
  final double change;
}

/// The Setup test. Both decimals and digits show, so a wrong speed is obvious.
class DisplayTest extends DisplayMessage {
  const DisplayTest() : super(decimals: 2);
  static const double amount = 12345.67;
}

// ------------------------------------------------------------------ amounts

/// [value] at the currency's decimals — or at 2, should it carry cents the
/// currency does not have. Never rounded to a different amount.
String _fixed(double value, int decimals) {
  final whole = value.toStringAsFixed(decimals);
  if (decimals >= 2 || (double.parse(whole) - value).abs() < 0.005) return whole;
  return value.toStringAsFixed(2);
}

/// [value] for the digits display: digits, `.` and `-` only. A trailing `.00`
/// goes when the amount needs the room. Null when it still does not fit — the
/// display is then left blank, never given part of an amount.
String? ledNumber(double value, {int decimals = 0}) {
  if (!value.isFinite) return null;
  var s = _fixed(value, decimals);
  if (double.parse(s) == 0 && s.startsWith('-')) s = s.substring(1);
  // The point shares a digit's cell; the minus sign takes one of its own.
  bool fits(String t) => t.replaceAll('.', '').length <= kDisplayDigits;
  if (fits(s)) return s;
  final cut = s.replaceFirst(RegExp(r'\.0+$'), '');
  return fits(cut) ? cut : null;
}

String _grouped(double value, int decimals) =>
    formatAmount(value, decimals: _fixed(value, decimals).split('.').skip(1).join().length);

/// `label      1,500` across [cols]. The label gives way, the amount never
/// does: grouping goes first, then a trailing `.00`, and an amount wider than
/// the display is left off altogether.
String amountLine(String label, double? value, int decimals, {int cols = kDisplayCols}) {
  final l = toAscii(label);
  if (value == null || !value.isFinite) return _cut(l, cols);
  final plain = _fixed(value, decimals);
  final options = [
    _grouped(value, decimals),
    plain,
    plain.replaceFirst(RegExp(r'\.0+$'), ''),
  ];
  for (final a in options) {
    if (l.length + 1 + a.length <= cols) return l + a.padLeft(cols - l.length);
  }
  for (final a in options) {
    if (a.length <= cols) {
      final room = cols - a.length - 1;
      return (room > 0 ? '${_cut(l, room).trimRight()} ' : '').padRight(cols - a.length) + a;
    }
  }
  return ''.padRight(cols);
}

String _qty(double q) =>
    q.toStringAsFixed(3).replaceFirst(RegExp(r'\.?0+$'), '');

/// `2 x 1,500      3,000`; when that does not fit, `x2 … 3,000`.
String _itemLine(DisplayItem m) {
  final q = _qty(m.quantity);
  final total = m.lineTotal;
  final price = m.unitPrice;
  if (total == null || price == null) return _cut('x$q', kDisplayCols);
  final left = '$q x ${_grouped(price, m.decimals)}';
  if (left.length + 1 + _grouped(total, m.decimals).length <= kDisplayCols) {
    return amountLine(left, total, m.decimals);
  }
  // The amounts are never cut, so nor is the quantity: it is shown whole or not.
  if (q.length + 2 + _grouped(total, m.decimals).length <= kDisplayCols) {
    return amountLine('x$q', total, m.decimals);
  }
  return amountLine('', total, m.decimals);
}

// --------------------------------------------------------------------- text

String _cut(String s, int cols) =>
    (s.length > cols ? s.substring(0, cols) : s).padRight(cols);

String _centre(String s, int cols) {
  final t = s.length > cols ? s.substring(0, cols).trimRight() : s;
  return (' ' * ((cols - t.length) ~/ 2) + t).padRight(cols);
}

/// The two 20-character lines for a text display.
(String, String) displayLines(DisplayMessage m) {
  switch (m) {
    case DisplayIdle():
      final text = toAscii(m.text).trim();
      if (text.isEmpty) return (_centre(toAscii(m.welcome), kDisplayCols), ' ' * kDisplayCols);
      if (text.length <= kDisplayCols) {
        return (_centre(text, kDisplayCols), _centre(toAscii(m.welcome), kDisplayCols));
      }
      // Longer than a line: break at a space, and leave the greeting out.
      var at = text.lastIndexOf(' ', kDisplayCols);
      if (at <= 0) at = kDisplayCols;
      return (
        _centre(text.substring(0, at).trim(), kDisplayCols),
        _centre(text.substring(at).trim(), kDisplayCols),
      );
    case DisplayItem():
      return (_cut(toAscii(m.name).trim(), kDisplayCols), _itemLine(m));
    case DisplayTotal():
      return (amountLine(m.label, m.amount, m.decimals), ' ' * kDisplayCols);
    case DisplayPaid():
      return (
        amountLine(m.paidLabel, m.paid, m.decimals),
        amountLine(m.changeLabel, m.change, m.decimals),
      );
    case DisplayTest():
      return (_cut('TEST 1234567890', kDisplayCols), amountLine('ABC', DisplayTest.amount, 2));
  }
}

/// Folds [s] to printable ASCII: accents and typographic marks become their
/// plain form, anything else `?`, control characters a space — so product text
/// can never reach the display as a command.
String toAscii(String s) {
  final out = StringBuffer();
  for (final r in s.runes) {
    if (r >= 0x20 && r <= 0x7E) {
      out.writeCharCode(r);
    } else if (r < 0x20 || r == 0x7F || r == 0xA0) {
      out.write(' ');
    } else if (r >= 0x300 && r <= 0x36F) {
      // A combining accent: the letter before it is already out.
    } else {
      out.write(_folds[String.fromCharCode(r)] ?? '?');
    }
  }
  return out.toString();
}

final Map<String, String> _folds = {
  for (final e in const {
    'A': 'ÀÁÂÃÄÅĀĂĄ', 'a': 'àáâãäåāăą', 'C': 'ÇĆČ', 'c': 'çćč', 'D': 'ĎĐ', 'd': 'ďđ',
    'E': 'ÈÉÊËĒĖĘĚ', 'e': 'èéêëēėęě', 'G': 'Ğ', 'g': 'ğ', 'I': 'ÌÍÎÏĪİ', 'i': 'ìíîïīı',
    'L': 'Ł', 'l': 'ł', 'N': 'ÑŃŇ', 'n': 'ñńň', 'O': 'ÒÓÔÕÖØŌŐ', 'o': 'òóôõöøōő',
    'R': 'Ř', 'r': 'ř', 'S': 'ŚŞŠ', 's': 'śşš', 'T': 'ŢŤ', 't': 'ţť',
    'U': 'ÙÚÛÜŪŮŰ', 'u': 'ùúûüūůű', 'Y': 'ÝŸ', 'y': 'ýÿ', 'Z': 'ŹŻŽ', 'z': 'źżž',
    'x': '×', "'": '‘’‚ʼ´', '"': '“”„', '-': '–—‐‑−', ' ': '\u2009\u202F', '.': '·•',
  }.entries)
    for (final r in e.value.runes) String.fromCharCode(r): e.key,
  'ß': 'ss', 'Æ': 'AE', 'æ': 'ae', 'Œ': 'OE', 'œ': 'oe', '…': '...', '€': 'EUR', '£': 'GBP',
  '½': '1/2', '¼': '1/4', '¾': '3/4', '²': '2', '³': '3', '°': 'deg', '™': 'TM', '®': '(R)', '©': '(C)',
};

// -------------------------------------------------------------------- bytes

const int _esc = 0x1B, _us = 0x1F, _clr = 0x0C, _cr = 0x0D;

/// Sent once each time the port is opened. It starts with CLR, which also ends
/// a half-sent string on a display that lost its cable mid-message.
Uint8List displayInit(DisplayKind kind) => Uint8List.fromList(switch (kind) {
      DisplayKind.textPlain => const [_clr],
      // Overwrite mode, cursor off.
      DisplayKind.textEscPos => const [_clr, _esc, 0x40, _us, 0x01, _us, 0x43, 0x00],
      DisplayKind.textCd5220 => const [_clr, _esc, 0x40, _esc, 0x11, _esc, 0x5F, 0x00],
      DisplayKind.numbers => const [_clr, _esc, 0x40],
    });

/// The bytes that show [m] on a display of [kind], replacing what was there.
Uint8List displayBytes(DisplayKind kind, DisplayMessage m, {bool lights = true}) {
  if (kind == DisplayKind.numbers) return _ledBytes(m, lights);
  final (upper, lower) = displayLines(m);
  final a = upper.codeUnits, b = lower.codeUnits;
  return Uint8List.fromList(switch (kind) {
    // US $ x y — move to column x of line y, then overwrite the line.
    DisplayKind.textEscPos => [_us, 0x24, 1, 1, ...a, _us, 0x24, 1, 2, ...b],
    // ESC Q A / ESC Q B … CR — write the upper / lower line.
    DisplayKind.textCd5220 => [_esc, 0x51, 0x41, ...a, _cr, _esc, 0x51, 0x42, ...b, _cr],
    // Clear, then 40 characters: the 21st falls on the lower line by itself.
    _ => [_clr, ...a, ...b],
  });
}

/// Blanks the display, lights included: what it is left with when the till stops
/// using it.
Uint8List displayClear(DisplayKind kind, {bool lights = true}) => Uint8List.fromList([
      if (kind == DisplayKind.numbers && lights) ...[_esc, 0x73, 0x30],
      _clr,
    ]);

/// `ESC s n` lights the caption (0 none, 2 total, 4 change) and
/// `ESC Q A digits CR` shows the number.
Uint8List _ledBytes(DisplayMessage m, bool lights) {
  final (double? value, int light) = switch (m) {
    DisplayIdle() => (0.0, 0),
    DisplayItem() => (m.runningTotal, 2),
    DisplayTotal() => (m.amount, 2),
    DisplayPaid() => (m.change, 4),
    DisplayTest() => (DisplayTest.amount, 2),
  };
  final digits = value == null ? null : ledNumber(value, decimals: m.decimals);
  return Uint8List.fromList([
    if (lights) ...[_esc, 0x73, 0x30 + (digits == null ? 0 : light)],
    if (digits == null) _clr else ...[_esc, 0x51, 0x41, ...digits.codeUnits, _cr],
  ]);
}
