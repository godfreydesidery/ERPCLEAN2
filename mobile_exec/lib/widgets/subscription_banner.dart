import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/theme.dart';

/// Subscription due, overdue or read-only, above a dashboard. Takes no room
/// when there is nothing to say.
class SubscriptionBanner extends StatelessWidget {
  const SubscriptionBanner({super.key});

  @override
  Widget build(BuildContext context) {
    final sub = AppScope.of(context).session.subscription;
    final message = sub?.message();
    if (sub == null || message == null) return const SizedBox.shrink();
    final color = sub.readOnly ? HqColors.bad : HqColors.warn;
    return Container(
      margin: const EdgeInsets.only(top: 14),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: sub.readOnly ? HqColors.badSoft : HqColors.warnSoft,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: color.withValues(alpha: 0.35)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(Icons.info_outline_rounded, size: 20, color: color),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              message,
              style: TextStyle(
                fontSize: 13.5,
                height: 1.35,
                fontWeight: FontWeight.w600,
                color: color,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
