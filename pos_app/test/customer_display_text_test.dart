import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/services/customer_display/display_settings.dart';
import 'package:pos_app/services/customer_display/display_text.dart';

/// POS-G37 / ADR-0081: the exact bytes each kind of customer display is sent.
void main() {
  List<int> led(DisplayMessage m, {bool lights = true}) =>
      displayBytes(DisplayKind.numbers, m, lights: lights);
  List<int> shown(int light, String digits) =>
      [0x1B, 0x73, 0x30 + light, 0x1B, 0x51, 0x41, ...digits.codeUnits, 0x0D];
  DisplayTotal total(double? v, [int d = 0]) => DisplayTotal(label: 'TOTAL', amount: v, decimals: d);
  const item = DisplayItem(
      name: 'Sugar 1kg', quantity: 2, unitPrice: 1500, lineTotal: 3000, runningTotal: 8500);
  const paid = DisplayPaid(paidLabel: 'PAID', paid: 10000, changeLabel: 'CHANGE', change: 1500);

  group('numbers only (LED)', () {
    test('start-up: CLR, ESC @', () => expect(displayInit(DisplayKind.numbers), [0x0C, 0x1B, 0x40]));

    test('idle is 0 in the currency\'s decimals, lights off', () {
      expect(led(const DisplayIdle(text: 'Shop')), shown(0, '0'));
      expect(led(const DisplayIdle(decimals: 2)), shown(0, '0.00'));
    });

    test('an item shows the running total', () => expect(led(item), shown(2, '8500')));
    test('ready to pay shows the total', () => expect(led(total(25500)), shown(2, '25500')));
    test('after the sale shows the change', () => expect(led(paid), shown(4, '1500')));
    test('the test number', () => expect(led(const DisplayTest()), shown(2, '12345.67')));

    test('without the lights no ESC s is sent', () {
      expect(led(total(25500), lights: false), [0x1B, 0x51, 0x41, ...'25500'.codeUnits, 0x0D]);
      expect(led(total(null), lights: false), [0x0C]);
    });

    test('an amount that is unknown or does not fit clears the display', () {
      const blank = [0x1B, 0x73, 0x30, 0x0C];
      expect(led(total(null)), blank);
      expect(led(total(123456789)), blank);
      expect(led(total(1234567.89, 2)), blank);
      expect(led(total(double.nan)), blank);
    });

    test('ledNumber: decimals, overflow and negatives', () {
      expect(ledNumber(12.5, decimals: 2), '12.50');
      expect(ledNumber(999999.99, decimals: 2), '999999.99');
      expect(ledNumber(1250000, decimals: 2), '1250000', reason: '.00 goes when it does not fit');
      expect(ledNumber(99999999, decimals: 2), '99999999');
      expect(ledNumber(100000000), isNull);
      expect(ledNumber(1000000.5, decimals: 2), isNull, reason: 'cents are never dropped');
      expect(ledNumber(500.5), '500.50', reason: 'cents show even in a whole-number currency');
      expect(ledNumber(-1180), '-1180');
      expect(ledNumber(-1180, decimals: 2), '-1180.00');
      expect(ledNumber(-9999999), '-9999999');
      expect(ledNumber(-99999999), isNull, reason: 'the minus sign takes a digit');
      expect(ledNumber(-0.001, decimals: 2), '0.00');
    });

    test('only digits, point and minus are ever sent as data', () {
      for (final v in [0.0, 7.0, 1234.5, 7654321.0, 88888888.0, -45.25]) {
        for (final d in [0, 2]) {
          expect(ledNumber(v, decimals: d), matches(RegExp(r'^-?\d+(\.\d+)?$')));
          expect(double.parse(ledNumber(v, decimals: d)!), v, reason: 'never a different amount');
        }
      }
    });
  });

  test('leaving the display blank', () {
    expect(displayClear(DisplayKind.numbers), [0x1B, 0x73, 0x30, 0x0C]);
    expect(displayClear(DisplayKind.numbers, lights: false), [0x0C]);
    for (final k in DisplayKind.values.where((k) => k.isText)) {
      expect(displayClear(k), [0x0C]);
    }
  });

  group('text displays: bytes', () {
    const up = 'TOTAL          8,500';
    final blank = ' ' * 20;

    test('ESC/POS', () {
      expect(displayInit(DisplayKind.textEscPos),
          [0x0C, 0x1B, 0x40, 0x1F, 0x01, 0x1F, 0x43, 0x00]);
      expect(displayBytes(DisplayKind.textEscPos, total(8500)),
          [0x1F, 0x24, 1, 1, ...up.codeUnits, 0x1F, 0x24, 1, 2, ...blank.codeUnits]);
    });

    test('CD5220', () {
      expect(displayInit(DisplayKind.textCd5220),
          [0x0C, 0x1B, 0x40, 0x1B, 0x11, 0x1B, 0x5F, 0x00]);
      expect(displayBytes(DisplayKind.textCd5220, total(8500)),
          [0x1B, 0x51, 0x41, ...up.codeUnits, 0x0D, 0x1B, 0x51, 0x42, ...blank.codeUnits, 0x0D]);
    });

    test('plain text', () {
      expect(displayInit(DisplayKind.textPlain), [0x0C]);
      expect(displayBytes(DisplayKind.textPlain, total(8500)),
          [0x0C, ...up.codeUnits, ...blank.codeUnits]);
    });
  });

  group('text displays: lines', () {
    test('idle, item, total, paid', () {
      expect(displayLines(const DisplayIdle(text: 'Duka Letu', welcome: 'KARIBU')),
          ('     Duka Letu      ', '       KARIBU       '));
      expect(displayLines(const DisplayIdle(text: 'The Corner Supermarket Ltd', welcome: 'WELCOME')),
          ('     The Corner     ', '  Supermarket Ltd   '));
      expect(displayLines(item), ('Sugar 1kg           ', '2 x 1,500      3,000'));
      expect(displayLines(paid), ('PAID          10,000', 'CHANGE         1,500'));
      expect(displayLines(total(null)).$1, 'TOTAL               ');
    });

    test('an item line keeps the amounts whole', () {
      String second(double q, double? price, double? line, [int d = 0]) => displayLines(DisplayItem(
              name: 'x', quantity: q, unitPrice: price, lineTotal: line, runningTotal: line, decimals: d))
          .$2;
      expect(second(0.166667, 3000, 500), '0.167 x 3,000    500');
      expect(second(12, 1250000, 15000000), 'x12       15,000,000');
      expect(second(3, 9.99, 29.97, 2), '3 x 9.99       29.97');
      expect(second(3, null, null), 'x3                  ');
    });

    test('a long name is cut, an amount never is', () {
      final (name, _) = displayLines(const DisplayItem(
          name: 'Cooking oil sunflower 5 litres', quantity: 1, unitPrice: 1, lineTotal: 1, runningTotal: 1));
      expect(name, 'Cooking oil sunflowe');
      expect(amountLine('TOTAL', 123456789012, 2), 'TOTAL   123456789012');
      expect(amountLine('A VERY LONG LABEL', 8500, 0), 'A VERY LONG LA 8,500');
      expect(amountLine('TOTAL', 1e20, 2).trim(), isEmpty, reason: 'too wide: left off, not cut');
    });

    test('every line is 20 characters in both languages', () {
      for (final code in kTillLanguages) {
        final t = L10n.of(code);
        for (final v in [0.0, 8500.0, 12345678.9, 999999999999.0]) {
          for (final m in [
            DisplayIdle(text: 'Shop', welcome: t.poleWelcome),
            DisplayIdle(text: t.poleThanks),
            DisplayTotal(label: t.poleTotal, amount: v),
            DisplayPaid(paidLabel: t.polePaid, paid: v, changeLabel: t.poleChange, change: v),
          ]) {
            final (a, b) = displayLines(m);
            expect((a.length, b.length), (20, 20));
          }
        }
        for (final w in [t.poleWelcome, t.poleTotal, t.polePaid, t.poleChange, t.poleThanks]) {
          expect(w, matches(RegExp(r'^[A-Z ]{1,20}$')));
        }
      }
    });

    test('text is folded to plain ASCII and cannot carry a command', () {
      expect(toAscii('Café crème ½ “A–B” ñ'), 'Cafe creme 1/2 "A-B" n');
      expect(toAscii('Cafe\u0301'), 'Cafe');
      expect(toAscii('茶 \u{1F600}'), '? ?');
      expect(toAscii('a\x1B\x0C\r\nb'), 'a    b');
    });
  });
}
