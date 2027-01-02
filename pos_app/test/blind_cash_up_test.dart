// A cashier who may not settle the till counts blind (POS-04): the server
// withholds the expected cash and the variance. Hidden is not zero, so the
// closing dialog must never show a short drawer as one that agrees.
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/shift/open_shift_screen.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/services/session_service.dart';
import 'package:pos_app/state/providers.dart';

class _Sessions implements SessionService {
  _Sessions(this.answer);
  final Map<String, dynamic> answer;

  @override
  Future<List<CountWarning>> checkCount(String uid, double countedCash,
          {List<SessionCount>? counts}) async =>
      const [];

  @override
  Future<PosSession> close(String uid, double countedCash,
          {String? notes, List<SessionCount>? counts}) async =>
      PosSession.fromJson(answer);

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

Future<void> _closeWith(WidgetTester t, Map<String, dynamic> answer) async {
  await t.pumpWidget(ProviderScope(
    overrides: [sessionServiceProvider.overrideWithValue(_Sessions(answer))],
    child: const MaterialApp(
        home: CashUpDialog(sessionUid: 'S1', tillName: 'Till 1', currency: 'TZS')),
  ));
  await t.enterText(find.byType(TextField), '2000');
  await t.tap(find.text('Close shift'));
  await t.pumpAndSettle();
}

void main() {
  testWidgets('withheld figures are left out, not shown as zero', (t) async {
    await _closeWith(t, const {
      'uid': 'S1',
      'status': 'CLOSED',
      'countedCashAmount': '2000.00',
      'expectedCashAmount': null,
      'varianceAmount': null,
    });
    expect(find.text('Expected'), findsNothing);
    expect(find.text('Variance'), findsNothing);
    expect(find.textContaining('2,000.00'), findsOneWidget);
    expect(find.textContaining('A supervisor will check the count'), findsOneWidget);
  });

  testWidgets('someone who may settle the till sees the shortage', (t) async {
    await _closeWith(t, const {
      'uid': 'S1',
      'status': 'CLOSED',
      'countedCashAmount': '2000.00',
      'expectedCashAmount': '13000.00',
      'varianceAmount': '-11000.00',
    });
    expect(find.text('Expected'), findsOneWidget);
    expect(find.textContaining('13,000.00'), findsOneWidget);
    expect(find.textContaining('11,000.00'), findsOneWidget);
  });
}
