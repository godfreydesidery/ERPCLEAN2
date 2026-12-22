// Notifications are shown unread first, then newest first.
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/services/notifications_service.dart';

void main() {
  HqNotification n(String uid, String at, {bool read = false}) =>
      HqNotification.fromJson({
        'uid': uid,
        'title': uid,
        'body': '',
        'severity': 'INFO',
        'read': read,
        'createdAt': at,
      });

  test('unread first, then newest first', () {
    final sorted = unreadFirst([
      n('old-read', '2026-12-01T08:00:00Z', read: true),
      n('new-read', '2026-12-21T08:00:00Z', read: true),
      n('old-unread', '2026-12-02T08:00:00Z'),
      n('new-unread', '2026-12-20T08:00:00Z'),
    ]);
    expect(sorted.map((e) => e.uid),
        ['new-unread', 'old-unread', 'new-read', 'old-read']);
  });

  test('reads the DTO defensively', () {
    final x = HqNotification.fromJson(const {'uid': 'N1'});
    expect(x.severity, 'INFO');
    expect(x.read, isFalse);
    expect(x.markedRead().read, isTrue);
  });
}
