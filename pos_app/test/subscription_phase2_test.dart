import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_models.dart';
import 'package:pos_app/offline/offline_queue.dart';

import 'support/offline_fixtures.dart';

/// ERP ADR-0075 on the till: the subscription banner, and sales the server
/// DEFERRED while the tenant is read-only.
void main() {
  group('subscription banner', () {
    final today = DateTime(2026, 12, 10);

    SubscriptionSummary sub(String stage,
            {String? due, String? readOnlyFrom, String? invoice, num? total}) =>
        SubscriptionSummary.fromJson({
          'planName': 'Basic',
          'stage': stage,
          'dueDate': due,
          'readOnlyFrom': readOnlyFrom,
          'openInvoiceNo': invoice,
          'openInvoiceTotal': total,
          'openInvoiceCurrency': invoice == null ? null : 'TZS',
        });

    test('silent while the due date is more than 7 days away', () {
      expect(sub('ACTIVE', due: '2026-12-30').bannerMessage(today: today), isNull);
    });

    test('names the due date and the open invoice within 7 days', () {
      final m = sub('ACTIVE', due: '2026-12-13', invoice: 'SUB-000012', total: 82600)
          .bannerMessage(today: today);
      expect(m, 'Subscription due on 13 Dec 2026. Invoice SUB-000012 (TZS 82,600.00) is open.');
    });

    test('overdue and read-only', () {
      expect(sub('GRACE', due: '2026-12-08', readOnlyFrom: '2026-12-16').bannerMessage(today: today),
          'Payment overdue. The system becomes read-only on 16 Dec 2026.');
      final ro = sub('READ_ONLY');
      expect(ro.readOnly, isTrue);
      expect(ro.bannerMessage(today: today), contains('you can still close the shift'));
    });

    test('Me without a subscription (older server, or no plan)', () {
      final me = Me.fromJson({'uid': 'U', 'username': 'a', 'displayName': 'A', 'permissions': []});
      expect(me.subscription, isNull);
    });
  });

  group('DEFERRED offline sales (read-only tenant)', () {
    test('stay queued, are counted, and are not settled', () async {
      final q = OfflineQueue(MemoryBlobStore(), TestCipher());
      final s1 = await q.addSale(tillCode: 'T2', tillUid: 'TILL1', build: sampleSale);
      final batch = q.nextBatch(branchUid: 'BR1')!;
      final applied = await q.applyAnswer(
          batch,
          SyncAnswer(sales: [
            SyncSaleResult(
                offlineNumber: s1.offlineNumber,
                idempotencyKey: s1.idempotencyKey,
                status: 'DEFERRED',
                message: 'Sold after the system became read-only.'),
          ]));
      expect(applied.deferred, 1);
      expect(applied.posted, isEmpty);
      expect(applied.held, isEmpty);
      expect(q.snapshot.sales.map((s) => s.idempotencyKey), [s1.idempotencyKey]);
      expect(q.snapshot.held, isEmpty);
    });
  });
}
