import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/export/report_doc.dart';
import '../services/stock_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// What to order (HQ-G11): every item at or below its reorder level, how far
/// short it is, how much to order and from whom — the server's Reorder Report.
///
/// Works in the all-branches view too, each line naming its branch. Buying
/// prices appear only when the server sends them (INVENTORY.VALUATION.VIEW).
class ReorderScreen extends StatefulWidget {
  const ReorderScreen({super.key});

  @override
  State<ReorderScreen> createState() => _ReorderScreenState();
}

class _ReorderScreenState extends State<ReorderScreen> {
  final _view = GlobalKey<AsyncViewState<ReorderReport>>();

  static String _q(double v) => qty(v);

  ExportDoc _doc(ReorderReport d, String scope) {
    final cost = d.costVisible;
    return ExportDoc(
      title: 'Reorder list',
      subtitle: scope,
      meta: const ['Items at or below their reorder level.'],
      columns: [
        'Item',
        'Code',
        'Branch / location',
        'On hand',
        'Reorder level',
        'Order',
        'Supplier',
        if (cost) 'Last cost',
        if (cost) 'Order value',
      ],
      rows: [
        for (final r in d.rows)
          [
            Cell.text(r.productName),
            Cell.text(r.productCode),
            Cell.text(_where(r)),
            Cell.number(r.onHand, decimals: r.onHand % 1 == 0 ? 0 : 2),
            Cell.number(r.reorderLevel,
                decimals: r.reorderLevel % 1 == 0 ? 0 : 2),
            Cell.number(r.suggestedQty,
                decimals: r.suggestedQty % 1 == 0 ? 0 : 2),
            Cell.text(r.supplierName ?? ''),
            if (cost)
              r.lastCost == null
                  ? const Cell.unknown()
                  : Cell.money(r.lastCost!, currency: d.currency),
            if (cost)
              r.orderValue == null
                  ? const Cell.unknown()
                  : Cell.money(r.orderValue!, currency: d.currency),
          ],
      ],
      totals: [
        DocTotal('Items', Cell.number(d.rows.length.toDouble())),
        if (cost && d.orderValue != null)
          DocTotal('Order value', Cell.money(d.orderValue!, currency: d.currency)),
      ],
      footnote: cost && d.rowsWithoutCost > 0
          ? '${countOf(d.rowsWithoutCost, 'item')} never received, so not in the order value.'
          : null,
    );
  }

  static String _where(ReorderLine r) => [
        if (r.branchName != null && r.branchName!.isNotEmpty) r.branchName!,
        if (r.locationName != null && r.locationName!.isNotEmpty)
          r.locationName!,
      ].join(' / ');

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    final allowed = session.can('STOCK.VIEW');

    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Reorder list', style: HqText.title),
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
          ? const NoPermission(code: 'STOCK.VIEW')
          : AsyncView<ReorderReport>(
              key: _view,
              load: () => scope.stock.reorder(),
              isEmpty: (d) => d.rows.isEmpty,
              emptyIcon: Icons.inventory_2_outlined,
              emptyTitle: 'Nothing to reorder',
              emptyDetail: 'No item is at or below its reorder level. Items '
                  'without a reorder level are never listed.',
              builder: (context, d) {
                final rows = [...d.rows]
                  ..sort((a, b) => b.shortfall.compareTo(a.shortfall));
                return ListView(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: StatTile(
                            label: 'To reorder',
                            value: '${rows.length}',
                          ),
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: StatTile(
                            label: 'Below zero',
                            value: '${rows.where((r) => r.negative).length}',
                          ),
                        ),
                      ],
                    ),
                    if (d.costVisible && d.orderValue != null) ...[
                      const SizedBox(height: 12),
                      HqCard(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text('Estimated order value', style: HqText.label),
                            const SizedBox(height: 4),
                            Amount(
                              tzs(d.orderValue!),
                              style: const TextStyle(
                                fontSize: 21,
                                fontWeight: FontWeight.w700,
                                color: HqColors.ink,
                              ),
                            ),
                            if (d.rowsWithoutCost > 0) ...[
                              const SizedBox(height: 4),
                              Text(
                                '${countOf(d.rowsWithoutCost, 'item')} never received '
                                '${d.rowsWithoutCost == 1 ? 'is' : 'are'} left '
                                'out: there is no last cost.',
                                style: HqText.tiny,
                              ),
                            ],
                          ],
                        ),
                      ),
                    ],
                    const SizedBox(height: 20),
                    const SectionLabel(text: 'MOST SHORT FIRST'),
                    HqCard(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 16, vertical: 6),
                      child: Column(
                        children: [
                          for (var i = 0; i < rows.length; i++) ...[
                            if (i > 0) const Divider(height: 1),
                            _ReorderRow(
                              line: rows[i],
                              where: _where(rows[i]),
                              cost: d.costVisible,
                            ),
                          ],
                        ],
                      ),
                    ),
                    const SizedBox(height: 18),
                    AsOfLine(
                      asOf: 'Stock as it stands now',
                      coverage: session.scopeLabel,
                    ),
                  ],
                );
              },
            ),
    );
  }
}

class _ReorderRow extends StatelessWidget {
  const _ReorderRow({
    required this.line,
    required this.where,
    required this.cost,
  });

  final ReorderLine line;
  final String where;
  final bool cost;

  @override
  Widget build(BuildContext context) {
    final r = line;
    final unit = (r.unitName ?? '').isEmpty ? '' : ' ${r.unitName}';
    final detail = [
      'On hand ${_ReorderScreenState._q(r.onHand)}'
          ' of ${_ReorderScreenState._q(r.reorderLevel)}',
      if (where.isNotEmpty) where,
      if ((r.supplierName ?? '').isNotEmpty) r.supplierName!,
      if (cost && r.orderValue != null) tzs(r.orderValue!),
    ].join(' · ');
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 12),
      child: Row(
        children: [
          Container(
            width: 8,
            height: 8,
            decoration: BoxDecoration(
              color: r.negative ? HqColors.bad : HqColors.warn,
              shape: BoxShape.circle,
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  r.productName,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w600,
                    color: HqColors.ink,
                  ),
                ),
                const SizedBox(height: 2),
                Text(detail,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: HqText.tiny),
              ],
            ),
          ),
          const SizedBox(width: 10),
          Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              if (r.suggestedQty <= 0)
                const Text('At reorder level', style: HqText.tiny)
              else ...[
                const Text('Order', style: HqText.tiny),
                Text(
                  '${_ReorderScreenState._q(r.suggestedQty)}$unit',
                  style: const TextStyle(
                    fontSize: 13.5,
                    fontWeight: FontWeight.w700,
                    color: HqColors.ink,
                  ),
                ),
              ],
            ],
          ),
        ],
      ),
    );
  }
}
