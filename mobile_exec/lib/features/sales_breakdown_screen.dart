import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/export/report_doc.dart';
import '../services/money_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';
import 'cash_position_screen.dart' show moneyIn;

/// When the money comes in, who takes it, and how it is paid (G-42 /
/// HQ-G09): sales by hour of the day, sales per cashier, and the payment
/// mix with each cashier's takings by tender. Read-only.
class SalesBreakdownScreen extends StatefulWidget {
  const SalesBreakdownScreen({super.key, this.initialView = 0});

  /// 0 by hour, 1 by cashier, 2 payments.
  final int initialView;

  @override
  State<SalesBreakdownScreen> createState() => _SalesBreakdownScreenState();
}

class _SalesBreakdownScreenState extends State<SalesBreakdownScreen> {
  static const _periods = ['Today', 'Yesterday', 'Last 7 days', 'This month'];
  static const _views = ['By hour', 'By cashier', 'Payments'];

  late int _viewIndex = widget.initialView;
  int _period = 0;

  final _hours = GlobalKey<AsyncViewState<SalesByHour>>();
  final _cashiers = GlobalKey<AsyncViewState<CashierReport>>();
  final _payments = GlobalKey<AsyncViewState<PaymentMix>>();

  DateTimeRange get _range {
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    return switch (_period) {
      1 => DateTimeRange(
          start: today.subtract(const Duration(days: 1)),
          end: today.subtract(const Duration(days: 1))),
      2 => DateTimeRange(
          start: today.subtract(const Duration(days: 6)), end: today),
      3 => DateTimeRange(start: DateTime(now.year, now.month, 1), end: today),
      _ => DateTimeRange(start: today, end: today),
    };
  }

  String get _rangeLabel => formatRange(_range);

  ExportDoc? _doc(String scope) {
    final meta = ['Period: $_rangeLabel', scope];
    switch (_viewIndex) {
      case 0:
        final d = _hours.currentState?.data;
        if (d == null) return null;
        return ExportDoc(
          title: 'Sales by hour',
          meta: [...meta, 'Till receipts, VAT included.'],
          columns: const ['Hour', 'Receipts', 'Sales', 'Average per day'],
          rows: [
            for (final h in d.activeHours)
              [
                Cell.text(h.label),
                Cell.number(h.receipts.toDouble()),
                Cell.money(h.sales, currency: d.currency),
                Cell.money(h.averagePerDay, currency: d.currency),
              ],
          ],
          totals: [
            DocTotal('Receipts', Cell.number(d.receipts.toDouble())),
            DocTotal('Sales', Cell.money(d.total, currency: d.currency)),
          ],
        );
      case 1:
        final d = _cashiers.currentState?.data;
        if (d == null) return null;
        return ExportDoc(
          title: 'Sales by cashier',
          meta: [...meta, 'Finalised invoices, VAT included.'],
          columns: const ['Cashier', 'Invoices', 'Sales', 'Share'],
          rows: [
            for (final r in d.rows)
              [
                Cell.text(r.name),
                Cell.number(r.invoices.toDouble()),
                Cell.money(r.gross, currency: d.currency),
                Cell.text(pct(d.shareOf(r) * 100)),
              ],
          ],
          totals: [
            DocTotal('Invoices', Cell.number(d.invoices.toDouble())),
            DocTotal('Sales', Cell.money(d.total, currency: d.currency)),
          ],
        );
      default:
        final d = _payments.currentState?.data;
        final base = d?.base;
        if (d == null || base == null) return null;
        final c = base.currency;
        return ExportDoc(
          title: 'Payments by type',
          meta: [...meta, 'Payments on finalised sales, net of change given.'],
          columns: const ['Cashier', 'Cash', 'Mobile money', 'Card', 'Cheque', 'Total'],
          rows: [
            for (final t in d.cashiers)
              [
                Cell.text(t.name),
                Cell.money(t.cash, currency: c),
                Cell.money(t.mobileMoney, currency: c),
                Cell.money(t.card, currency: c),
                Cell.money(t.cheque, currency: c),
                Cell.money(t.total, currency: c),
              ],
          ],
          totals: [
            for (final t in base.tenders)
              DocTotal(t.label, Cell.money(t.amount, currency: c)),
            DocTotal('Total', Cell.money(base.total, currency: c)),
          ],
        );
    }
  }

  void _reload() {
    _hours.currentState?.reload();
    _cashiers.currentState?.reload();
    _payments.currentState?.reload();
  }

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    final canSales = session.can(kSalesView);
    final canPayments = session.can(kCashUpView);

    Widget body() {
      switch (_viewIndex) {
        case 0:
          if (!canSales) return const NoPermission(code: kSalesView);
          return AsyncView<SalesByHour>(
            key: _hours,
            load: () {
              final r = _range;
              return scope.money.salesByHour(from: r.start, to: r.end);
            },
            isEmpty: (d) => d.activeHours.isEmpty,
            emptyIcon: Icons.schedule_rounded,
            emptyTitle: 'No till sales in this period',
            builder: (context, d) => _HoursView(
                data: d, range: _rangeLabel, scope: session.scopeLabel),
          );
        case 1:
          if (!canSales) return const NoPermission(code: kSalesView);
          return AsyncView<CashierReport>(
            key: _cashiers,
            load: () {
              final r = _range;
              return scope.money.cashiers(from: r.start, to: r.end);
            },
            isEmpty: (d) => d.rows.isEmpty,
            emptyIcon: Icons.badge_outlined,
            emptyTitle: 'No sales in this period',
            builder: (context, d) => _CashiersView(
                data: d, range: _rangeLabel, scope: session.scopeLabel),
          );
        default:
          if (!canPayments) return const NoPermission(code: kCashUpView);
          return AsyncView<PaymentMix>(
            key: _payments,
            load: () {
              final r = _range;
              return scope.money.paymentMix(from: r.start, to: r.end);
            },
            isEmpty: (d) => d.base == null || d.base!.total == 0,
            emptyIcon: Icons.payments_outlined,
            emptyTitle: 'No payments in this period',
            builder: (context, d) => _PaymentsView(
                data: d, range: _rangeLabel, scope: session.scopeLabel),
          );
      }
    }

    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Sales breakdown', style: HqText.title),
        actions: [
          shareAction(context, () => _doc(session.scopeLabel)),
          const SizedBox(width: 6),
        ],
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 4, 20, 8),
            child: SizedBox(
              width: double.infinity,
              child: SegmentedButton<int>(
                segments: [
                  for (var i = 0; i < _views.length; i++)
                    ButtonSegment(value: i, label: Text(_views[i])),
                ],
                selected: {_viewIndex},
                showSelectedIcon: false,
                onSelectionChanged: (s) => setState(() => _viewIndex = s.first),
              ),
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 4, 20, 12),
            child: FilterChipsRow(
              options: _periods,
              selected: _period,
              onSelected: (i) {
                if (i == _period) return;
                setState(() => _period = i);
                _reload();
              },
            ),
          ),
          Expanded(
            child: KeyedSubtree(
              // A fresh load whenever the view or the period changes.
              key: ValueKey('$_viewIndex|$_period'),
              child: body(),
            ),
          ),
        ],
      ),
    );
  }
}

class _Bar extends StatelessWidget {
  const _Bar({
    required this.label,
    required this.amount,
    required this.share,
    required this.detail,
    this.highlight = false,
  });

  final String label;
  final String amount;

  /// 0..1, the bar's length.
  final double share;
  final String detail;
  final bool highlight;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(label,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        fontSize: 14,
                        fontWeight: highlight ? FontWeight.w700 : FontWeight.w600,
                        color: HqColors.ink)),
              ),
              const SizedBox(width: 10),
              Flexible(
                child: Amount(amount,
                    alignment: Alignment.centerRight,
                    style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w700,
                        color: HqColors.ink)),
              ),
            ],
          ),
          const SizedBox(height: 6),
          ClipRRect(
            borderRadius: BorderRadius.circular(3),
            child: LinearProgressIndicator(
              value: share.clamp(0, 1).toDouble(),
              minHeight: 5,
              backgroundColor: HqColors.line,
              color: highlight ? HqColors.warn : HqColors.brand,
              semanticsLabel: label,
              semanticsValue: shareSemantics(share),
            ),
          ),
          const SizedBox(height: 4),
          Text(detail, style: HqText.tiny),
        ],
      ),
    );
  }
}

class _Headline extends StatelessWidget {
  const _Headline({required this.label, required this.amount, required this.detail});

  final String label;
  final String amount;
  final String detail;

  @override
  Widget build(BuildContext context) {
    return HqCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(label.toUpperCase(), style: HqText.section),
          const SizedBox(height: 6),
          Amount(amount,
              style: const TextStyle(
                  fontSize: 26, fontWeight: FontWeight.w700, color: HqColors.ink)),
          const SizedBox(height: 2),
          Text(detail, style: HqText.tiny),
        ],
      ),
    );
  }
}

class _HoursView extends StatelessWidget {
  const _HoursView({required this.data, required this.range, required this.scope});

  final SalesByHour data;
  final String range;
  final String scope;

  @override
  Widget build(BuildContext context) {
    final d = data;
    final peak = d.peak;
    final top = d.activeHours.fold<double>(0, (m, h) => h.sales > m ? h.sales : m);
    final weekTop = d.weekdays.fold<double>(0, (m, h) => h.sales > m ? h.sales : m);
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
      children: [
        _Headline(
          label: 'Till sales · $range',
          amount: moneyIn(d.total, d.currency),
          detail: peak == null
              ? '${d.receipts} receipts'
              : '${d.receipts} receipts · busiest ${peak.label}',
        ),
        const SizedBox(height: 20),
        const SectionLabel(text: 'BY HOUR OF THE DAY'),
        HqCard(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
          child: Column(
            children: [
              for (final h in d.activeHours)
                _Bar(
                  label: h.label,
                  amount: moneyIn(h.sales, d.currency),
                  share: top == 0 ? 0 : h.sales / top,
                  highlight: identical(h, peak),
                  detail: '${h.receipts} receipts',
                ),
            ],
          ),
        ),
        if (d.weekdays.where((w) => w.sales != 0).length > 1) ...[
          const SizedBox(height: 20),
          const SectionLabel(text: 'BY DAY OF THE WEEK'),
          HqCard(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
            child: Column(
              children: [
                for (final w in d.weekdays)
                  if (w.sales != 0)
                    _Bar(
                      label: w.label,
                      amount: moneyIn(w.sales, d.currency),
                      share: weekTop == 0 ? 0 : w.sales / weekTop,
                      detail: '${w.receipts} receipts · '
                          '${moneyIn(w.averagePerDay, d.currency)} a day on average',
                    ),
              ],
            ),
          ),
        ],
        const SizedBox(height: 18),
        AsOfLine(
          asOf: 'Till receipts, VAT included, net of returns',
          coverage: scope,
        ),
      ],
    );
  }
}

class _CashiersView extends StatelessWidget {
  const _CashiersView({required this.data, required this.range, required this.scope});

  final CashierReport data;
  final String range;
  final String scope;

  @override
  Widget build(BuildContext context) {
    final d = data;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
      children: [
        _Headline(
          label: 'Sales · $range',
          amount: moneyIn(d.total, d.currency),
          detail: '${d.invoices} sales · ${d.rows.length} cashiers',
        ),
        const SizedBox(height: 20),
        const SectionLabel(text: 'BY CASHIER'),
        HqCard(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
          child: Column(
            children: [
              for (final r in d.rows)
                _Bar(
                  label: r.name,
                  amount: moneyIn(r.gross, d.currency),
                  share: d.shareOf(r),
                  detail: '${r.invoices} sales · '
                      '${moneyIn(r.averageSale, d.currency)} average · '
                      '${pct(d.shareOf(r) * 100)}',
                ),
            ],
          ),
        ),
        const SizedBox(height: 18),
        AsOfLine(
          asOf: 'Finalised invoices, VAT included; the cashier is who rang '
              'the sale',
          coverage: scope,
        ),
      ],
    );
  }
}

class _PaymentsView extends StatelessWidget {
  const _PaymentsView({required this.data, required this.range, required this.scope});

  final PaymentMix data;
  final String range;
  final String scope;

  @override
  Widget build(BuildContext context) {
    final base = data.base!;
    final c = base.currency;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
      children: [
        _Headline(
          label: 'Money taken · $range',
          amount: moneyIn(base.total, c),
          detail: '${base.payments} payments',
        ),
        const SizedBox(height: 20),
        const SectionLabel(text: 'HOW CUSTOMERS PAID'),
        HqCard(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
          child: Column(
            children: [
              for (final t in base.tenders)
                _Bar(
                  label: t.label,
                  amount: moneyIn(t.amount, c),
                  share: base.shareOf(t),
                  detail: pct(base.shareOf(t) * 100),
                ),
            ],
          ),
        ),
        for (final other in data.totals.skip(1)) ...[
          const SizedBox(height: 12),
          HqCard(
            child: Text(
              'Also taken in ${other.currency}: '
              '${moneyIn(other.total, other.currency)} '
              '(${other.payments} payments), not added to the total above.',
              style: HqText.tiny,
            ),
          ),
        ],
        if (data.cashiers.isNotEmpty) ...[
          const SizedBox(height: 20),
          const SectionLabel(text: 'EACH CASHIER TOOK'),
          HqCard(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
            child: Column(
              children: [
                for (final t in data.cashiers)
                  _Bar(
                    label: t.name,
                    amount: moneyIn(t.total, c),
                    share: base.total == 0 ? 0 : t.total / base.total,
                    detail: [
                      if (t.cash != 0) 'Cash ${tzsBare(t.cash)}',
                      if (t.mobileMoney != 0)
                        'Mobile ${tzsBare(t.mobileMoney)}',
                      if (t.card != 0) 'Card ${tzsBare(t.card)}',
                      if (t.cheque != 0) 'Cheque ${tzsBare(t.cheque)}',
                    ].join(' · '),
                  ),
              ],
            ),
          ),
        ],
        const SizedBox(height: 18),
        AsOfLine(
          asOf: 'Payments on finalised sales, net of change given; not '
              'receivables receipts, payouts or the opening float',
          coverage: scope,
        ),
      ],
    );
  }
}
