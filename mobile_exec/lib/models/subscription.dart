import 'package:intl/intl.dart';

import '../core/json.dart';

/// The slice of the company's subscription every user sees (`/auth/me`).
class SubscriptionSummary {
  const SubscriptionSummary({
    required this.stage,
    this.dueDate,
    this.readOnlyFrom,
    this.openInvoiceNo,
    this.openInvoiceTotal,
    this.openInvoiceCurrency,
  });

  /// TRIAL, ACTIVE, GRACE, READ_ONLY, SUSPENDED.
  final String stage;
  final DateTime? dueDate;
  final DateTime? readOnlyFrom;
  final String? openInvoiceNo;
  final num? openInvoiceTotal;
  final String? openInvoiceCurrency;

  bool get readOnly => stage == 'READ_ONLY' || stage == 'SUSPENDED';

  /// Null when the server sends none: an older server, or a company without a
  /// plan (its own server, not the shared one).
  static SubscriptionSummary? fromJson(dynamic j) {
    if (j is! Map) return null;
    DateTime? date(dynamic v) => DateTime.tryParse(asStrOr(v));
    return SubscriptionSummary(
      stage: asStrOr(j['stage']),
      dueDate: date(j['dueDate']),
      readOnlyFrom: date(j['readOnlyFrom']),
      openInvoiceNo: asStr(j['openInvoiceNo']),
      openInvoiceTotal: num.tryParse(asStrOr(j['openInvoiceTotal'])),
      openInvoiceCurrency: asStr(j['openInvoiceCurrency']),
    );
  }

  /// What to say, or null when there is nothing to say. Same wording and 7-day
  /// lead as the web and the till (ERP ADR-0069 D-6).
  String? message({DateTime? today}) {
    final now = today ?? DateTime.now();
    final day = DateTime(now.year, now.month, now.day);
    final text = switch (stage) {
      'TRIAL' || 'ACTIVE' =>
        dueDate == null || dueDate!.difference(day).inDays > 7
            ? null
            : stage == 'TRIAL'
                ? 'Trial ends on ${_day(dueDate!)}.'
                : 'Subscription due on ${_day(dueDate!)}.',
      'GRACE' => readOnlyFrom == null
          ? 'Payment overdue. The system will become read-only soon.'
          : 'Payment overdue. The system becomes read-only on '
              '${_day(readOnlyFrom!)}.',
      'READ_ONLY' || 'SUSPENDED' =>
        'Your subscription is overdue, so the system is read-only. '
            'Payment restores full access.',
      _ => null,
    };
    return text == null ? null : '$text$_invoice';
  }

  String get _invoice {
    if (openInvoiceNo == null) return '';
    final total = openInvoiceTotal == null
        ? ''
        : ' (${openInvoiceCurrency ?? ''} '
            '${NumberFormat('#,##0.00', 'en_US').format(openInvoiceTotal)})';
    return ' Invoice $openInvoiceNo$total is open.';
  }

  static String _day(DateTime d) => DateFormat('d MMM y').format(d);
}
