// P9, P10, P16: pop-up buttons side by side, amounts at the right edge, and
// small print that can be read.
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/features/till_z.dart';
import 'package:orbix_hq/services/operations_service.dart';
import 'package:orbix_hq/widgets/common.dart';
import 'package:orbix_hq/widgets/kit.dart';

double _contrast(Color a, Color b) {
  final l = [a.computeLuminance(), b.computeLuminance()]..sort();
  return (l[1] + 0.05) / (l[0] + 0.05);
}

Future<void> _pump(WidgetTester tester, Widget child,
    {double width = 360}) async {
  tester.view.physicalSize = Size(width, 720);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(MaterialApp(
    theme: buildHqTheme(),
    home: Scaffold(body: ListView(children: [child])),
  ));
  await tester.pump();
}

void main() {
  test('small print is readable on every surface it sits on', () {
    for (final style in [HqText.tiny, HqText.section]) {
      for (final surface in [HqColors.panel, HqColors.bg, HqColors.panel2]) {
        expect(_contrast(style.color!, surface), greaterThanOrEqualTo(4.5));
      }
    }
    expect(_contrast(HqColors.estimated, HqColors.bg),
        greaterThanOrEqualTo(4.5));
  });

  testWidgets('a pop-up keeps Cancel beside the main button', (tester) async {
    await _pump(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () => showDialog<void>(
            context: context,
            builder: (_) => AlertDialog(
              title: const Text('Close the till?'),
              actions: [
                TextButton(onPressed: () {}, child: const Text('Cancel')),
                FilledButton(
                  style: hqInlineButton,
                  onPressed: () {},
                  child: const Text('Save'),
                ),
              ],
            ),
          ),
          child: const Text('open'),
        ),
      ),
    );
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    final cancel = tester.getRect(find.widgetWithText(TextButton, 'Cancel'));
    final main =
        tester.getRect(find.widgetWithText(FilledButton, 'Save'));
    expect(max(cancel.top, main.top), lessThan(min(cancel.bottom, main.bottom)),
        reason: 'one row');
    expect(cancel.right, lessThanOrEqualTo(main.left));
  });

  testWidgets('amounts line up on the right edge', (tester) async {
    await _pump(
      tester,
      const Column(
        children: [
          FigureRow(label: 'Paid out', value: 'TZS 0'),
          SectionLabel(text: 'Cash', trailing: 'TZS 1,000'),
        ],
      ),
    );
    expect(tester.getRect(find.text('TZS 0')).right, closeTo(360, 0.5));
    expect(tester.getRect(find.text('TZS 1,000')).right, closeTo(360, 0.5));
  });

  testWidgets('the Z read header is as wide as the screen (P20)',
      (tester) async {
    await _pump(
      tester,
      ZReadView(
        z: ZRead.fromJson(const {
          'tillName': 'T1',
          'cashierName': 'A',
          'totalSalesAmount': 5,
        }),
      ),
    );
    final header = find
        .ancestor(
            of: find.textContaining('A · 0 sales'),
            matching: find.byType(Container))
        .first;
    expect(tester.getSize(header).width, 360);
  });
}
