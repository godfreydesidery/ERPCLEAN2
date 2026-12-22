import '../core/json.dart';
import '../core/session.dart';

/// The permission behind the in-app inbox — the web's bell uses the same one.
const kNotificationView = 'NOTIFICATION.VIEW';

/// One in-app notification (`NotificationDto`): low stock, an approval
/// waiting, an invoice overdue, and the like.
class HqNotification {
  const HqNotification({
    required this.uid,
    required this.title,
    required this.body,
    required this.severity,
    required this.read,
    this.createdAt,
  });

  factory HqNotification.fromJson(Map<String, dynamic> j) => HqNotification(
        uid: asStrOr(j['uid']),
        title: asStrOr(j['title']),
        body: asStrOr(j['body']),
        severity: asStrOr(j['severity'], 'INFO'),
        read: asBool(j['read']),
        createdAt: asStr(j['createdAt']),
      );

  final String uid;
  final String title;
  final String body;

  /// INFO, WARNING or CRITICAL.
  final String severity;
  final bool read;

  /// ISO instant.
  final String? createdAt;

  HqNotification markedRead() => HqNotification(
        uid: uid,
        title: title,
        body: body,
        severity: severity,
        read: true,
        createdAt: createdAt,
      );
}

/// Unread first, then newest first — what needs reading is at the top.
List<HqNotification> unreadFirst(List<HqNotification> items) {
  final out = [...items];
  out.sort((a, b) {
    if (a.read != b.read) return a.read ? 1 : -1;
    return (b.createdAt ?? '').compareTo(a.createdAt ?? '');
  });
  return out;
}

/// The signed-in user's in-app notifications in the active company
/// (`/notifications`). Read-only on the phone apart from marking read; there
/// is no push — the list is what the server has when the screen opens.
class NotificationsService {
  NotificationsService(this.session);

  final Session session;

  /// The most recent notifications (the server sends newest first).
  Future<List<HqNotification>> recent({int size = 50}) async {
    final res = await session.api.get('/notifications', query: {
      'page': 0,
      'size': size,
    });
    return unreadFirst(asList(res, HqNotification.fromJson));
  }

  Future<int> unreadCount() async {
    final res = await session.api.get('/notifications/unread-count');
    return asIntOr(asMap(res)['count']);
  }

  Future<void> markRead(String uid) =>
      session.api.post('/notifications/uid/$uid/read');

  Future<void> markAllRead() => session.api.post('/notifications/read-all');
}
