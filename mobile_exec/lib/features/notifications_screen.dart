import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../services/notifications_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import 'till_z.dart' show when;

/// The in-app notifications the server keeps for this user (HQ-G05, in part):
/// low stock, approvals waiting, invoices overdue. Unread first. Nothing is
/// pushed to the phone — the list is read when the screen opens.
class NotificationsScreen extends StatefulWidget {
  const NotificationsScreen({super.key});

  @override
  State<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends State<NotificationsScreen> {
  final _view = GlobalKey<AsyncViewState<List<HqNotification>>>();

  /// Marked read on this screen since it loaded, so the list updates at once
  /// without asking the server again.
  final Set<String> _readHere = {};

  bool _isRead(HqNotification n) => n.read || _readHere.contains(n.uid);

  Future<void> _markRead(HqNotification n) async {
    if (_isRead(n)) return;
    setState(() => _readHere.add(n.uid));
    try {
      await AppScope.of(context).notifications.markRead(n.uid);
    } catch (_) {
      // It stays unread on the server; the next load shows it as unread.
      if (mounted) setState(() => _readHere.remove(n.uid));
    }
  }

  Future<void> _markAllRead() async {
    final items = _view.currentState?.data ?? const <HqNotification>[];
    final unread = items.where((n) => !_isRead(n)).map((n) => n.uid).toSet();
    if (unread.isEmpty) return;
    setState(() => _readHere.addAll(unread));
    try {
      await AppScope.of(context).notifications.markAllRead();
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _readHere.removeAll(unread));
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        behavior: SnackBarBehavior.floating,
        backgroundColor: HqColors.bad,
        content: Text(e.message),
      ));
    }
  }

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    final allowed = session.can(kNotificationView);
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Notifications', style: HqText.title),
        actions: [
          if (allowed)
            TextButton(
              onPressed: _markAllRead,
              child: const Text('Mark all read'),
            ),
        ],
      ),
      body: !allowed
          ? const NoPermission(code: kNotificationView)
          : AsyncView<List<HqNotification>>(
              key: _view,
              load: () {
                _readHere.clear();
                return scope.notifications.recent();
              },
              isEmpty: (d) => d.isEmpty,
              emptyIcon: Icons.notifications_none_rounded,
              emptyTitle: 'No notifications',
              emptyDetail: 'Alerts such as low stock and approvals '
                  'waiting appear here.',
              builder: (context, items) {
                final unread = items.where((n) => !_isRead(n)).length;
                return ListView(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
                  children: [
                    SectionLabel(
                      text: 'LATEST',
                      trailing: unread == 0 ? 'ALL READ' : '$unread UNREAD',
                    ),
                    for (final n in items) ...[
                      _NotificationTile(
                        n: n,
                        read: _isRead(n),
                        onTap: () => _markRead(n),
                      ),
                      const SizedBox(height: 10),
                    ],
                    const SizedBox(height: 8),
                    AsOfLine(
                      asOf: 'Tap one to mark it read',
                      coverage: session.companyName ?? 'This company',
                    ),
                  ],
                );
              },
            ),
    );
  }
}

class _NotificationTile extends StatelessWidget {
  const _NotificationTile({
    required this.n,
    required this.read,
    required this.onTap,
  });

  final HqNotification n;
  final bool read;
  final VoidCallback onTap;

  Color get _tint => switch (n.severity) {
        'CRITICAL' => HqColors.bad,
        'WARNING' => HqColors.warn,
        _ => HqColors.brand,
      };

  @override
  Widget build(BuildContext context) {
    return HqCard(
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(top: 5),
            child: Container(
              width: 9,
              height: 9,
              decoration: BoxDecoration(
                color: read ? HqColors.line2 : _tint,
                shape: BoxShape.circle,
              ),
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  n.title.isEmpty ? 'Notification' : n.title,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontSize: 14.5,
                    fontWeight: read ? FontWeight.w500 : FontWeight.w700,
                    color: HqColors.ink,
                  ),
                ),
                if (n.body.isNotEmpty) ...[
                  const SizedBox(height: 3),
                  Text(n.body,
                      maxLines: 4,
                      overflow: TextOverflow.ellipsis,
                      style: HqText.body),
                ],
                const SizedBox(height: 4),
                Text(when(n.createdAt), style: HqText.tiny),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
