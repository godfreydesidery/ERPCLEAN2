// Live check of session reports against a real ERP (2026-12-02+): every session
// in the window is read through the till's own service, parsed by its models
// and rendered by its print builders. Skipped unless POS_LIVE_HOST is set.
//
//   POS_LIVE_HOST=http://localhost:8081 POS_LIVE_USER=... POS_LIVE_PASS=...
//   POS_LIVE_FROM=2026-11-01 POS_LIVE_TO=2026-11-30
//   flutter test test/live_session_reports_test.dart
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/token_manager.dart';
import 'package:pos_app/core/storage/secure_store.dart';
import 'package:pos_app/features/receipt/report_text.dart';
import 'package:pos_app/services/auth_service.dart';
import 'package:pos_app/services/context_service.dart';
import 'package:pos_app/services/session_service.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  final host = Platform.environment['POS_LIVE_HOST'];
  final user = Platform.environment['POS_LIVE_USER'] ?? 'rootadmin';
  final pass = Platform.environment['POS_LIVE_PASS'] ?? 'RootPass12345';
  final from = DateTime.tryParse(Platform.environment['POS_LIVE_FROM'] ?? '') ??
      DateTime.now().subtract(const Duration(days: 29));
  final to = DateTime.tryParse(Platform.environment['POS_LIVE_TO'] ?? '') ?? DateTime.now();

  if (host == null || host.isEmpty) {
    test('live session reports (skipped — set POS_LIVE_HOST to run)', () {}, skip: true);
    return;
  }
  final base = '${host.endsWith('/') ? host.substring(0, host.length - 1) : host}/api/v1';

  test('every session: report parses, items and waiters tie to the Z total, prints fit',
      () async {
    TestWidgetsFlutterBinding.ensureInitialized();
    HttpOverrides.global = null;
    SharedPreferences.setMockInitialValues({});
    final tokens = TokenManager(apiBase: base, store: SecureStore());
    final api = ApiClient(apiBase: base, tokens: tokens);
    final auth = AuthService(api, tokens);
    final sessions = SessionService(api);

    await auth.login(user, pass);
    final me = await auth.me();
    final context = await ContextService(api).resolve(me);
    api.branchUidOverride = context.branchUid;

    final rows = await sessions.search(from: from, to: to, size: 100);
    expect(rows, isNotEmpty, reason: 'no session in the window');
    var checked = 0;
    for (final row in rows) {
      final r = await sessions.report(row.uid);
      final total = r.zRead.totalSalesAmount;
      expect(r.sessionNumber, row.sessionNumber);
      expect((total - row.salesAmount!).abs() < 0.01, isTrue, reason: '${r.sessionNumber} row');
      expect((r.itemsTotal - total).abs() < 0.01, isTrue, reason: '${r.sessionNumber} items');
      final waiters = r.waiters.fold(0.0, (s, w) => s + w.amount);
      expect((waiters - total).abs() < 0.01, isTrue, reason: '${r.sessionNumber} waiters');
      expect(r.provisional, !r.status.isReconciled, reason: '${r.sessionNumber} provisional');

      final ctx = ReportContext(
        companyName: context.company.name,
        branchName: r.branchName,
        cashierName: r.cashierName,
        sessionNumber: r.sessionNumber,
        currency: 'TZS',
      );
      for (final width in [32, 48]) {
        final items = buildItemsSoldText(report: r, ctx: ctx, width: width);
        expect(items.split('\n').every((l) => l.length <= width), isTrue,
            reason: '${r.sessionNumber} items @$width');
        if (r.status.isReconciled) {
          final z = buildZReadText(z: r.zRead, ctx: ctx, width: width, reprint: true);
          expect(z.split('\n').every((l) => l.length <= width), isTrue);
          expect(z, contains(r.sessionNumber));
          expect(z, contains('REPRINT'));
        }
      }
      checked++;
    }
    // ignore: avoid_print
    print('live session reports: $checked sessions checked');
  }, timeout: const Timeout(Duration(minutes: 5)));
}
