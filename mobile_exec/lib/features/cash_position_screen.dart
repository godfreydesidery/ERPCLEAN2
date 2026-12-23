import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/export/report_doc.dart';
import '../core/money.dart';
import '../services/money_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// An amount in its own currency: "TZS 1,250,000", "USD 1,250.00".
String moneyIn(double v, String currency) =>
    currency.toUpperCase() == 'TZS' ? tzs(v) : formatMoneyParts(v, currency);

/// How much cash and money in the bank the business has (G-42 / HQ-G08):
/// every cash box, till float account and bank account, with its book
/// balance. Read-only.
class CashPositionScreen extends StatefulWidget {
  const CashPositionScreen({super.key});

  @override
  State<CashPositionScreen> createState() => _CashPositionScreenState();
}

class _CashPositionScreenState extends State<CashPositionScreen> {
  final _view = GlobalKey<AsyncViewState<CashPosition>>();

  ExportDoc _doc(CashPosition d, String scope) => ExportDoc(
        title: 'Cash and bank',
        subtitle: scope,
        meta: const ['Book balances: every money-in and money-out recorded.'],
        columns: const ['Account', 'Type', 'Branch', 'Currency', 'Balance'],
        rows: [
          for (final a in d.accounts)
            [
              Cell.text(a.code.isEmpty ? a.name : '${a.code} · ${a.name}'),
              Cell.text(a.isBank ? 'Bank' : 'Cash'),
              Cell.text(a.branchId == null ? 'Company' : (a.branchName ?? '')),
              Cell.text(a.currency),
              Cell.money(a.balance, currency: a.currency),
            ],
        ],
        totals: [
          for (final e in d.totals.entries)
            DocTotal('Total ${e.key}', Cell.money(e.value, currency: e.key)),
        ],
      );

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    final allowed = session.can(kCashView);

    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Cash and bank', style: HqText.title),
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
          ? const NoPermission(code: kCashView)
          : AsyncView<CashPosition>(
              key: _view,
              load: scope.money.cashPosition,
              isEmpty: (d) => d.accounts.isEmpty,
              emptyIcon: Icons.account_balance_outlined,
              emptyTitle: 'No cash or bank accounts',
              emptyDetail: 'None are set up for this branch yet. They are '
                  'added in the web app, under Cash and bank.',
              builder: (context, d) => ListView(
                padding: const EdgeInsets.fromLTRB(20, 4, 20, 28),
                children: [
                  _TotalsCard(totals: d.totals),
                  if (!d.scopeNarrowed) ...[
                    const SizedBox(height: 12),
                    const HqCard(
                      child: Text(
                        'Showing every account of the company: this '
                        'branch could not be identified.',
                        style: HqText.tiny,
                      ),
                    ),
                  ],
                  for (final group in [
                    ('CASH', d.cash),
                    ('BANK', d.bank),
                  ])
                    if (group.$2.isNotEmpty) ...[
                      const SizedBox(height: 20),
                      SectionLabel(
                        text: group.$1,
                        trailing: d
                            .totalsOf(group.$2)
                            .entries
                            .map((e) => moneyIn(e.value, e.key))
                            .join(' · '),
                      ),
                      HqCard(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 16, vertical: 4),
                        child: Column(
                          children: [
                            for (var i = 0; i < group.$2.length; i++) ...[
                              if (i > 0) const Divider(height: 1),
                              _AccountRow(
                                account: group.$2[i],
                                showBranch: session.allBranches,
                              ),
                            ],
                          ],
                        ),
                      ),
                    ],
                  const SizedBox(height: 18),
                  AsOfLine(
                    asOf: 'Book balances, live from the server',
                    coverage: session.allBranches
                        ? session.scopeLabel
                        : '${session.scopeLabel} and company accounts',
                  ),
                ],
              ),
            ),
    );
  }
}

class _TotalsCard extends StatelessWidget {
  const _TotalsCard({required this.totals});

  final Map<String, double> totals;

  @override
  Widget build(BuildContext context) {
    return HqCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('CASH AND BANK TOGETHER', style: HqText.section),
          const SizedBox(height: 6),
          for (final e in totals.entries)
            Amount(
              moneyIn(e.value, e.key),
              style: TextStyle(
                fontSize: 26,
                fontWeight: FontWeight.w700,
                color: e.value < 0 ? HqColors.bad : HqColors.ink,
              ),
            ),
          if (totals.length > 1) ...[
            const SizedBox(height: 4),
            const Text('Each currency is shown on its own.',
                style: HqText.tiny),
          ],
        ],
      ),
    );
  }
}

class _AccountRow extends StatelessWidget {
  const _AccountRow({required this.account, required this.showBranch});

  final CashAccountLine account;
  final bool showBranch;

  @override
  Widget build(BuildContext context) {
    final a = account;
    final where = a.branchId == null
        ? 'Company account'
        : (showBranch ? (a.branchName ?? 'Another branch') : null);
    final detail = [
      if (a.code.isNotEmpty) a.code,
      if (a.isBank && (a.bankName ?? '').isNotEmpty) a.bankName!,
      ?where,
    ].join(' · ');
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 12),
      child: Row(
        children: [
          Icon(
            a.isBank
                ? Icons.account_balance_outlined
                : Icons.payments_outlined,
            size: 20,
            color: HqColors.ink3,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(a.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w600,
                        color: HqColors.ink)),
                if (detail.isNotEmpty)
                  Text(detail,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: HqText.tiny),
              ],
            ),
          ),
          const SizedBox(width: 10),
          Flexible(
            child: Amount(
              moneyIn(a.balance, a.currency),
              alignment: Alignment.centerRight,
              style: TextStyle(
                fontSize: 14,
                fontWeight: FontWeight.w700,
                color: a.balance < 0 ? HqColors.bad : HqColors.ink,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
