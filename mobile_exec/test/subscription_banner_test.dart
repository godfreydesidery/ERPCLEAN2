// The owner app warns about the subscription like the web and the till do
// (#455): seven days ahead, when payment is overdue, and once read-only.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/models/subscription.dart';
import 'package:orbix_hq/widgets/subscription_banner.dart';

void main() {
  final today = DateTime(2026, 12, 26, 15);
  String? say(Map<String, dynamic> j) =>
      SubscriptionSummary.fromJson(j)?.message(today: today);

  test('nothing to say: no plan, or due later than a week', () {
    expect(SubscriptionSummary.fromJson(null), isNull);
    expect(say({'stage': 'ACTIVE', 'dueDate': '2027-01-03'}), isNull);
    expect(say({'stage': 'UNRESTRICTED'}), isNull);
  });

  test('due within a week, with the open invoice', () {
    expect(
      say({
        'stage': 'ACTIVE',
        'dueDate': '2027-01-02',
        'openInvoiceNo': 'SUB-000001',
        'openInvoiceTotal': 118000,
        'openInvoiceCurrency': 'TZS',
      }),
      'Subscription due on 2 Jan 2027. '
      'Invoice SUB-000001 (TZS 118,000.00) is open.',
    );
  });

  test('overdue names the day selling stops', () {
    expect(say({'stage': 'GRACE', 'readOnlyFrom': '2026-12-30'}),
        'Payment overdue. The system becomes read-only on 30 Dec 2026.');
  });

  testWidgets('shown when read-only, takes no room otherwise', (tester) async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    final session = await Session.create();
    Future<void> pump() => tester.pumpWidget(AppScope(
          session: session,
          child: MaterialApp(
            theme: buildHqTheme(),
            home: Scaffold(
                body: Column(key: UniqueKey(), children: const [SubscriptionBanner()])),
          ),
        ));

    await pump();
    expect(tester.getSize(find.byType(SubscriptionBanner)).height, 0);

    session.subscription = const SubscriptionSummary(stage: 'READ_ONLY');
    await pump();
    expect(find.textContaining('read-only'), findsOneWidget);
  });
}
