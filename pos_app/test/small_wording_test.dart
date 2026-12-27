import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/app/theme.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/l10n/l10n.dart';

/// Small wording, figure and colour faults (issue #563: T24, T25, T27).
void main() {
  test('nothing paid out reads 0.00, never -0.00', () {
    expect(formatAmount(-0.0), '0.00');
    expect(formatAmount(-0.0, decimals: 0), '0');
    expect(formatAmount(-1500), '-1,500.00');
    expect(formatAmount(0), '0.00');
  });

  test('one of something is not plural', () {
    final t = lookupAppLocalizations(const Locale('en'));
    expect([t.dashDaySales(1), t.dashDaySales(2)], ['1 sale', '2 sales']);
    expect([t.dashDeptItems(1), t.dashDeptItems(0)], ['1 item', '0 items']);
    expect(t.regPayLines(1), endsWith('1 line'));
    expect(t.regPayLines(3), endsWith('3 lines'));
    expect(t.sessionInvoiceCount(1), '1 invoice');
    expect(t.sessionPaidSales(1), '1 paid sale');
    expect(t.sessionWaiterGuests(1), '1 guest');
    expect(t.restRegGuestCount(1), '1 guest');
    expect(t.restRegItemCount(1), '1 item');
    expect(t.restDlgOrderAtTableSub('Asha', 1), 'Asha · 1 item');
    expect(t.restDlgOrderAtTableSubBilled('Asha', 1), 'Asha · 1 item · bill printed');
    expect(t.restDlgMergeSub(1, 'Asha'), '1 item · Asha');
    expect(t.rwdReturnConfirm(1, '500'), startsWith('Take back 1 item worth'));
    expect(t.vchReturnConfirm(2, '500'), startsWith('Take back 2 items and'));
    expect(t.regItemsNotRestored(1), startsWith('1 item could'));
    expect(t.ptsHas(1, '1', '10.00'), 'Customer has 1 point, worth 10.00.');
    expect(t.ptsHas(1200, '1,200', '10.00'), startsWith('Customer has 1,200 points'));
    expect(t.ptsAtLeast(1, '1'), 'Use at least 1 point.');
  });

  test('the small grey notes can be read on every light background', () {
    for (final on in const [AppColors.panel, AppColors.panel2, AppColors.bg]) {
      final l = AppColors.ink3.computeLuminance(), b = on.computeLuminance();
      expect((b + .05) / (l + .05), greaterThanOrEqualTo(4.5), reason: '$on');
    }
  });
}
