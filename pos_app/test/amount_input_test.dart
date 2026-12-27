import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/widgets/ui.dart';

/// Thousands marks while an amount is typed (issue #563, T14).
void main() {
  /// `12|34` : the caret is at the bar; `[12]34` : 12 is selected.
  TextEditingValue v(String s) {
    final text = s.replaceAll(RegExp(r'[|\[\]]'), '');
    if (s.contains('[')) {
      return TextEditingValue(
          text: text,
          selection:
              TextSelection(baseOffset: s.indexOf('['), extentOffset: s.indexOf(']') - 1));
    }
    return TextEditingValue(
        text: text, selection: TextSelection.collapsed(offset: s.indexOf('|')));
  }

  String show(TextEditingValue x) =>
      x.text.replaceRange(x.selection.end, x.selection.end, '|');

  /// What a text box makes of [t] typed or pasted at the caret of [from].
  String put(String from, String t) {
    final old = v(from);
    final s = old.selection;
    return show(amountInputFormatter.formatEditUpdate(
        old,
        TextEditingValue(
            text: old.text.replaceRange(s.start, s.end, t),
            selection: TextSelection.collapsed(offset: s.start + t.length))));
  }

  String backspace(String from) {
    final old = v(from);
    final at = old.selection.end;
    return show(amountInputFormatter.formatEditUpdate(
        old,
        TextEditingValue(
            text: old.text.replaceRange(at - 1, at, ''),
            selection: TextSelection.collapsed(offset: at - 1))));
  }

  String delete(String from) {
    final old = v(from);
    final at = old.selection.end;
    return show(amountInputFormatter.formatEditUpdate(
        old,
        TextEditingValue(
            text: old.text.replaceRange(at, at + 1, ''),
            selection: TextSelection.collapsed(offset: at))));
  }

  test('typing marks the thousands and keeps the caret at the end', () {
    var s = '|';
    final seen = <String>[];
    for (final k in '1234567.89'.split('')) {
      s = put(s, k);
      seen.add(s);
    }
    expect(seen, [
      '1|', '12|', '123|', '1,234|', '12,345|', '123,456|', '1,234,567|',
      '1,234,567.|', '1,234,567.8|', '1,234,567.89|',
    ]);
  });

  test('the caret stays behind the same digit in the middle', () {
    expect(put('1|,234', '5'), '15|,234');
    expect(put('12|,345', '9'), '129|,345');
    expect(put('123|,456', '9'), '1,239|,456');
    expect(put('|1,234', '9'), '9|1,234');
    expect(put('[1,234]', '5'), '5|');
    expect(put('1,[23]4', '5'), '15|4');
  });

  test('backspace and Delete take a digit, also across a mark', () {
    expect(backspace('1,234|'), '123|');
    expect(backspace('1,|234'), '|234');
    expect(backspace('12,|345'), '1|,345');
    expect(delete('1|,234'), '1|34');
    expect(delete('|1,234'), '|234');
    expect(backspace('5|'), '|');
  });

  test('a paste is taken only when it reads as one amount', () {
    expect(put('|', '1234567'), '1,234,567|');
    expect(put('|', '1,234,567.50'), '1,234,567.50|');
    expect(put('|', ' 1,234 '), '1,234|');
    expect(put('|', '1 234'), '1,234|');
    // "12,50" may be twelve and a half: never 1,250.
    for (final bad in ['12,50', '1234,50', '1,23', 'TZS 500', '-500', '1.2.3']) {
      expect(put('7|', bad), '7|', reason: bad);
    }
    expect(put('1.5|', '.'), '1.5|');
  });

  test('every amount reads back as the number typed', () {
    for (final raw in ['0', '5', '999', '1000', '20000', '1234567.89', '.5', '12.', '100000000']) {
      expect(parseAmount(groupAmount(raw)), double.parse(raw), reason: raw);
    }
    expect(parseAmount(''), isNull);
    expect(parseAmount(' 1,000 '), 1000);
    expect(parseAmount('.'), isNull);
    expect(groupAmount('abc'), 'abc');
  });

  testWidgets('the formatter works in a real box', (t) async {
    final c = TextEditingController();
    addTearDown(c.dispose);
    await t.pumpWidget(MaterialApp(
        home: Scaffold(
            body: TextField(
                autofocus: true, controller: c, inputFormatters: [amountInputFormatter]))));
    await t.enterText(find.byType(TextField), '20000');
    expect(c.text, '20,000');
    await t.enterText(find.byType(TextField), '1,234.5');
    expect(c.text, '1,234.5');
  });
}
