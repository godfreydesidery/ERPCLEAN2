import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/export/report_doc.dart';
import '../services/sales_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// The permission behind `/bi/sales-by-branch`.
const kSalesByBranchPermission = 'BI.FINANCE.VIEW';

/// Which branch sold what (HQ-G09): every branch of the active company that
/// the user may see, side by side, for a chosen period.
///
/// It always covers all branches — it is the comparison the all-branches view
/// cannot give, since that view adds them into one total.
class SalesByBranchScreen extends StatefulWidget {
  const SalesByBranchScreen({super.key});

  @override
  State<SalesByBranchScreen> createState() => _SalesByBranchScreenState();
}

class _SalesByBranchScreenState extends State<SalesByBranchScreen> {
  static const _periods = ['Today', 'Yesterday', 'This month', 'Last month'];

  final _view = GlobalKey<AsyncViewState<BranchSales>>();
  int _period = 0;

  DateTimeRange get _range {
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    return switch (_period) {
      1 => DateTimeRange(
          start: today.subtract(const Duration(days: 1)),
          end: today.subtract(const Duration(days: 1))),
      2 => DateTimeRange(start: DateTime(now.year, now.month, 1), end: today),
      3 => DateTimeRange(
          start: DateTime(now.year, now.month - 1, 1),
          end: DateTime(now.year, now.month, 0)),
      _ => DateTimeRange(start: today, end: today),
    };
  }

  ExportDoc _doc(BranchSales d, String company) => ExportDoc(
        title: 'Sales by branch',
        subtitle: company.isEmpty ? null : company,
        meta: [
          'Period: ${formatRange(_range)}',
          'Finalised invoices, VAT included, net of returns.',
        ],
        columns: const ['Branch', 'Code', 'Invoices', 'Sales', 'Share'],
        rows: [
          for (final r in d.rows)
            [
              Cell.text(r.branchName),
              Cell.text(r.branchCode),
              Cell.number(r.count.toDouble()),
              Cell.money(r.total, currency: d.currency),
              Cell.text(pct(d.shareOf(r) * 100)),
            ],
        ],
        totals: [
          DocTotal('Invoices', Cell.number(d.invoiceCount.toDouble())),
          DocTotal('Total', Cell.money(d.total, currency: d.currency)),
        ],
      );

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    final company = session.companyName ?? '';
    final allowed = session.can(kSalesByBranchPermission);

    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Sales by branch', style: HqText.title),
        actions: [
          if (allowed)
            shareAction(context, () {
              final d = _view.currentState?.data;
              return d == null ? null : _doc(d, company);
            }),
          const SizedBox(width: 6),
        ],
      ),
      body: !allowed
          ? const NoPermission(code: kSalesByBranchPermission)
          : Column(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(20, 4, 20, 12),
                  child: FilterChipsRow(
                    options: _periods,
                    selected: _period,
                    onSelected: (i) {
                      if (i == _period) return;
                      setState(() => _period = i);
                      _view.currentState?.reload();
                    },
                  ),
                ),
                Expanded(
                  child: AsyncView<BranchSales>(
                    key: _view,
                    load: () {
                      final r = _range;
                      return scope.sales.byBranch(from: r.start, to: r.end);
                    },
                    isEmpty: (d) => d.rows.isEmpty,
                    emptyIcon: Icons.storefront_outlined,
                    emptyTitle: 'No sales in this period',
                    emptyDetail: 'No branch has a finalised sale yet.',
                    builder: (context, d) => ListView(
                      padding: const EdgeInsets.fromLTRB(20, 0, 20, 28),
                      children: [
                        HqCard(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text('TOTAL · ${formatRange(_range)}'.toUpperCase(),
                                  style: HqText.section),
                              const SizedBox(height: 6),
                              Amount(
                                tzs(d.total),
                                style: const TextStyle(
                                  fontSize: 26,
                                  fontWeight: FontWeight.w700,
                                  color: HqColors.ink,
                                ),
                              ),
                              const SizedBox(height: 2),
                              Text(
                                '${d.invoiceCount} invoices · '
                                '${d.rows.length} branches',
                                style: HqText.tiny,
                              ),
                            ],
                          ),
                        ),
                        const SizedBox(height: 20),
                        const SectionLabel(text: 'BY BRANCH'),
                        HqCard(
                          padding: const EdgeInsets.symmetric(
                              horizontal: 16, vertical: 6),
                          child: Column(
                            children: [
                              for (var i = 0; i < d.rows.length; i++) ...[
                                if (i > 0) const Divider(height: 1),
                                _BranchRow(row: d.rows[i], share: d.shareOf(d.rows[i])),
                              ],
                            ],
                          ),
                        ),
                        const SizedBox(height: 18),
                        AsOfLine(
                          asOf: 'Finalised invoices, VAT included, net of '
                              'returns in the period',
                          coverage: company.isEmpty
                              ? 'Every branch you can see'
                              : '$company · every branch you can see',
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
    );
  }
}

class _BranchRow extends StatelessWidget {
  const _BranchRow({required this.row, required this.share});

  final BranchSalesRow row;

  /// 0..1 of the total.
  final double share;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  row.branchName,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w600,
                    color: HqColors.ink,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Flexible(
                child: Amount(
                  tzs(row.total),
                  alignment: Alignment.centerRight,
                  style: const TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w700,
                    color: HqColors.ink,
                  ),
                ),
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
              color: HqColors.brand,
              semanticsLabel: '${row.branchName} share of sales',
              semanticsValue: shareSemantics(share),
            ),
          ),
          const SizedBox(height: 4),
          Text('${row.count} invoices · ${pct(share * 100)}',
              style: HqText.tiny),
        ],
      ),
    );
  }
}
