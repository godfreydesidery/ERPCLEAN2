import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/export/report_doc.dart';
import '../services/money_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// Stock about to expire, or already expired and still on the shelf (G-42 /
/// HQ-G11): batches with a lot and an expiry date, soonest first.
class ExpiryScreen extends StatefulWidget {
  const ExpiryScreen({super.key});

  @override
  State<ExpiryScreen> createState() => _ExpiryScreenState();
}

class _ExpiryScreenState extends State<ExpiryScreen> {
  static const _horizons = [30, 60, 90];

  final _view = GlobalKey<AsyncViewState<ExpiryReport>>();
  int _horizon = 0;

  static String _date(DateTime? d) => d == null
      ? '—'
      : '${d.day.toString().padLeft(2, '0')}/'
          '${d.month.toString().padLeft(2, '0')}/${d.year}';

  ExportDoc _doc(ExpiryReport d, String scope) => ExportDoc(
        title: 'Expiring stock',
        subtitle: scope,
        meta: ['Expiring by ${_date(d.horizon)}, or already expired.'],
        columns: const ['Item', 'Lot', 'Expires', 'Quantity', 'Branch'],
        rows: [
          for (final b in d.batches)
            [
              Cell.text(b.productName ?? 'Item ${b.productId}'),
              Cell.text(b.lot),
              Cell.text(_date(b.expiry)),
              Cell.number(b.quantity, decimals: 2),
              Cell.text(b.branchName ?? ''),
            ],
        ],
        footnote: d.truncated
            ? 'Only the first batches are listed; more expire in this period.'
            : null,
      );

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    final allowed = session.can(kExpiryView);
    final days = _horizons[_horizon];

    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Expiring stock', style: HqText.title),
        actions: [
          if (allowed)
            shareAction(context, () {
              final d = _view.currentState?.data;
              return d == null ? null : _doc(d, session.scopeLabel);
            }),
          const SizedBox(width: 6),
        ],
      ),
      body: !allowed
          ? const NoPermission(code: kExpiryView)
          : Column(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(20, 4, 20, 12),
                  child: FilterChipsRow(
                    options: [for (final h in _horizons) 'Next $h days'],
                    selected: _horizon,
                    onSelected: (i) {
                      if (i == _horizon) return;
                      setState(() => _horizon = i);
                      _view.currentState?.reload();
                    },
                  ),
                ),
                Expanded(
                  child: AsyncView<ExpiryReport>(
                    key: _view,
                    load: () => scope.money.expiring(days: days),
                    isEmpty: (d) => d.batches.isEmpty,
                    emptyIcon: Icons.event_available_outlined,
                    emptyTitle: 'Nothing expires in the next $days days',
                    emptyDetail: 'Only items received with a lot and an '
                        'expiry date are checked.',
                    builder: (context, d) {
                      final today = DateTime.now();
                      return ListView(
                        padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
                        children: [
                          HqCard(
                            child: Row(
                              children: [
                                _Count(
                                  value: d.expiredCount,
                                  label: 'Expired, still on hand',
                                  color: HqColors.bad,
                                ),
                                const SizedBox(width: 12),
                                _Count(
                                  value: d.batches.length - d.expiredCount,
                                  label: 'Expire within $days days',
                                  color: HqColors.warn,
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 20),
                          SectionLabel(
                            text: 'SOONEST FIRST',
                            trailing: d.truncated
                                ? 'FIRST ${d.batches.length}'
                                : countOf(d.batches.length, 'BATCH', 'BATCHES'),
                          ),
                          HqCard(
                            padding: const EdgeInsets.symmetric(
                                horizontal: 16, vertical: 4),
                            child: Column(
                              children: [
                                for (var i = 0; i < d.batches.length; i++) ...[
                                  if (i > 0) const Divider(height: 1),
                                  _BatchRow(
                                    batch: d.batches[i],
                                    daysLeft: d.batches[i].daysLeft(today),
                                    showBranch: session.allBranches,
                                    date: _date(d.batches[i].expiry),
                                  ),
                                ],
                              ],
                            ),
                          ),
                          const SizedBox(height: 18),
                          AsOfLine(
                            asOf: 'Batches with stock on hand, live from the '
                                'server',
                            coverage: session.scopeLabel,
                          ),
                        ],
                      );
                    },
                  ),
                ),
              ],
            ),
    );
  }
}

class _Count extends StatelessWidget {
  const _Count({required this.value, required this.label, required this.color});

  final int value;
  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('$value',
              style: TextStyle(
                  fontSize: 26,
                  fontWeight: FontWeight.w700,
                  color: value == 0 ? HqColors.ink3 : color)),
          Text(label, style: HqText.tiny),
        ],
      ),
    );
  }
}

class _BatchRow extends StatelessWidget {
  const _BatchRow({
    required this.batch,
    required this.daysLeft,
    required this.showBranch,
    required this.date,
  });

  final ExpiringBatch batch;
  final int? daysLeft;
  final bool showBranch;
  final String date;

  String get _when {
    final n = daysLeft;
    if (n == null) return 'No date';
    if (n < 0) return n == -1 ? 'Expired yesterday' : 'Expired ${-n} days ago';
    if (n == 0) return 'Expires today';
    if (n == 1) return 'Expires tomorrow';
    return 'In $n days';
  }

  @override
  Widget build(BuildContext context) {
    final b = batch;
    final late = b.expired || (daysLeft ?? 1) < 0;
    final soon = !late && (daysLeft ?? 99) <= 7;
    final detail = [
      if ((b.productCode ?? '').isNotEmpty) b.productCode!,
      if (b.lot.isNotEmpty) 'Lot ${b.lot}',
      'Qty ${qty(b.quantity)}',
      if (showBranch && b.branchName != null) b.branchName!,
    ].join(' · ');
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 11),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(b.productName ?? 'Item ${b.productId}',
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w600,
                        color: HqColors.ink)),
                Text(detail, style: HqText.tiny),
              ],
            ),
          ),
          const SizedBox(width: 10),
          Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Text(_when,
                  style: TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w700,
                      color: late
                          ? HqColors.bad
                          : (soon ? HqColors.warn : HqColors.ink2))),
              Text(date, style: HqText.tiny),
            ],
          ),
        ],
      ),
    );
  }
}
