// Record expense (ERP ADR-0093).
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/features/expense_screen.dart';

import 'support/fake_erp.dart';

const _rent = {
  'uid': 'T1',
  'kind': 'RENT',
  'what': 'Rent',
  'amount': 300000,
  'currency': 'TZS',
  'paidOn': '2026-12-01',
  'cashBankAccountUid': 'CB2',
  'note': 'December',
};

Object? _answer(Call c) => switch ((c.method, c.path)) {
      (_, '/cash/expenses/kinds') => [
          {'kind': 'RENT', 'label': 'Rent'},
          {'kind': 'TRANSPORT', 'label': 'Transport'},
        ],
      (_, '/cash/accounts/options') => [
          {'uid': 'CB2', 'name': 'Bank', 'accountType': 'BANK', 'isDefault': true},
          {
            'uid': 'CB1',
            'name': 'Shop cash',
            'accountType': 'CASH',
            'inCurrentBranch': true,
          },
        ],
      ('POST', '/cash/expenses') => _rent,
      ('GET', '/cash/expenses') => [
          _rent,
          {..._rent, 'kind': null, 'what': 'Bank charges'},
        ],
      _ => null,
    };

void main() {
  testWidgets('repeat fills the form in; only the button records it',
      (tester) async {
    tester.phone(const Size(360, 2000));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
          permissions: const ['CASH.ENTRY.RECORD', 'CASH.VIEW'],
          answer: _answer);
      await tester.open(erp, const ExpenseScreen());
      await tester.until(find.text('Choose what it was for.'));
      await tester.until(find.text('Repeat'));
      // An expense on another account cannot be repeated here.
      expect(find.text('Repeat'), findsOneWidget);
      await tester.tap(find.text('Repeat'));
      await tester.pump();
      expect(
          erp.calls.where((c) =>
              c.method == 'POST' && c.path == '/cash/expenses'),
          isEmpty);

      final button = find.widgetWithText(FilledButton, 'Record expense');
      await tester.tap(button);
      await tester.until(find.text('Expense recorded'));
      final sent = erp.calls
          .singleWhere(
              (c) => c.method == 'POST' && c.path == '/cash/expenses')
          .body as Map;
      expect(sent['kind'], 'RENT');
      expect(sent['amount'], 300000);
      expect(sent['cashBankAccountUid'], 'CB2');
      expect(sent['note'], 'December');
    });
  });
}
