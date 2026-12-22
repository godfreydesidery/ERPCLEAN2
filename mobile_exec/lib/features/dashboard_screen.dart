import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/scope.dart';
import '../services/approvals_service.dart';
import '../services/notifications_service.dart';
import 'sales_by_branch_screen.dart' show kSalesByBranchPermission;
import '../services/sales_service.dart';
import '../services/stock_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// What the dashboard needs, loaded in one pass.
class _Overview {
  const _Overview({
    required this.today,
    required this.month,
    required this.stock,
    required this.valuation,
    this.stockByBranchOnly = false,
    this.pendingApprovals,
    this.unreadNotifications,
  });

  final SalesReport? today;
  final SalesReport? month;
  final List<StockRow> stock;
  final ValuationResult? valuation;

  /// All-branches view: stock on hand exists per branch only on the server,
  /// so the low-stock list (and, without valuation, the item count) is shown
  /// as not available rather than guessed.
  final bool stockByBranchOnly;

  /// Requests waiting for this user's approval; null when the user does not
  /// approve, or the count could not be read.
  final int? pendingApprovals;

  /// Unread in-app notifications; null without NOTIFICATION.VIEW or when the
  /// count could not be read.
  final int? unreadNotifications;

  /// Products with stock, counted from the same report as the stock value
  /// beside it so the two always describe the same shelf (one branch, or every
  /// branch). Without valuation access, counted from stock on hand — by
  /// product, not by row: a product in two locations is one item.
  int? get itemsOnHand {
    final v = valuation;
    if (v != null) {
      return v.rows
          .where((r) => r.quantity > 0)
          .map((r) => r.code.isNotEmpty ? r.code : r.label)
          .toSet()
          .length;
    }
    if (stockByBranchOnly) return null;
    return stock
        .where((r) => r.quantity > 0)
        .map((r) => r.productCode.isNotEmpty ? r.productCode : r.uid)
        .toSet()
        .length;
  }

  List<StockRow> get needsAttention {
    final rows = stock.where((r) => r.low || r.negative).toList()
      ..sort((a, b) => a.quantity.compareTo(b.quantity));
    return rows.take(5).toList();
  }
}

class DashboardScreen extends StatelessWidget {
  const DashboardScreen({super.key, required this.onNavigate});

  final void Function(String route) onNavigate;

  Future<_Overview> _load(BuildContext context) async {
    final scope = AppScope.of(context);
    final session = scope.session;
    final now = DateTime.now();

    SalesReport? today;
    SalesReport? month;
    if (session.can('SALES.INVOICE.VIEW')) {
      today = await scope.sales.today();
      month = await scope.sales.report(
        from: DateTime(now.year, now.month, 1),
        to: DateTime(now.year, now.month, now.day),
      );
    }

    var stock = <StockRow>[];
    final byBranchOnly = session.allBranches;
    if (session.can('STOCK.VIEW') && !byBranchOnly) {
      stock = await scope.stock.onHand();
    }

    ValuationResult? valuation;
    if (session.can('INVENTORY.VALUATION.VIEW')) {
      try {
        valuation = await scope.stock.valuation();
      } catch (_) {
        valuation = null; // a valuation failure must not blank the dashboard
      }
    }

    int? pendingApprovals;
    if (session.can(kApprovalsDecide)) {
      try {
        pendingApprovals = await scope.approvals.pendingCount();
      } catch (_) {
        pendingApprovals = null; // the badge is a hint; never blank the page
      }
    }

    int? unreadNotifications;
    if (session.can(kNotificationView)) {
      try {
        unreadNotifications = await scope.notifications.unreadCount();
      } catch (_) {
        unreadNotifications = null;
      }
    }

    return _Overview(
      pendingApprovals: pendingApprovals,
      unreadNotifications: unreadNotifications,
      today: today,
      month: month,
      stock: stock,
      valuation: valuation,
      stockByBranchOnly: byBranchOnly,
    );
  }

  @override
  Widget build(BuildContext context) {
    final session = AppScope.of(context).session;

    return Scaffold(
      backgroundColor: HqColors.bg,
      body: SafeArea(
        bottom: false,
        child: AsyncView<_Overview>(
          load: () => _load(context),
          builder: (context, data) => ListView(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
            children: [
              _Greeting(
                name: session.displayName ?? session.username ?? 'there',
                branch: session.scopeLabel,
                unread: data.unreadNotifications,
                onBell: session.can(kNotificationView)
                    ? () => onNavigate('notifications')
                    : null,
              ),
              const SizedBox(height: 18),
              if (data.today == null)
                const _Locked(
                  text: 'You do not have permission to see sales figures.',
                )
              else
                _SalesHero(
                  today: data.today!,
                  month: data.month,
                  // Margin is cost data: shown only to users who may see
                  // cost, and only when the server did not withhold it.
                  showMargin: session.can('INVENTORY.VALUATION.VIEW'),
                ),
              // The all-branches view adds the branches into one total;
              // this opens them side by side.
              if (session.allBranches &&
                  data.today != null &&
                  session.can(kSalesByBranchPermission)) ...[
                const SizedBox(height: 14),
                ActionTile(
                  icon: Icons.storefront_outlined,
                  title: 'Sales by branch',
                  subtitle: 'Which branch sold what, side by side',
                  tint: const Color(0xFF0E9F6E),
                  onTap: () => onNavigate('sales-by-branch'),
                ),
              ],
              if (session.can(kApprovalsDecide)) ...[
                const SizedBox(height: 14),
                _ApprovalsCard(
                  count: data.pendingApprovals,
                  onTap: () => onNavigate('approvals'),
                ),
              ],
              const SizedBox(height: 22),
              const SectionLabel(text: 'STOCK'),
              const SizedBox(height: 10),
              _StockCard(
                valuation: data.valuation,
                itemCount: data.itemsOnHand,
                onTap: () => onNavigate('valuation'),
              ),
              if (data.stockByBranchOnly &&
                  session.can('STOCK.VIEW')) ...[
                const SizedBox(height: 22),
                const SectionLabel(text: 'NEEDS ATTENTION'),
                const SizedBox(height: 10),
                const _Locked(
                  text: '$kAllBranchesUnavailable. '
                      '$kAllBranchesUnavailableDetail',
                  icon: Icons.account_tree_outlined,
                ),
              ] else if (data.needsAttention.isNotEmpty) ...[
                const SizedBox(height: 22),
                SectionLabel(
                  text: 'NEEDS ATTENTION',
                  trailing: '${data.needsAttention.length} ITEMS',
                ),
                const SizedBox(height: 10),
                _LowStockCard(rows: data.needsAttention),
              ],
              const SizedBox(height: 22),
              const SectionLabel(text: 'QUICK ACTIONS'),
              const SizedBox(height: 10),
              _QuickActions(onNavigate: onNavigate),
              const SizedBox(height: 20),
              AsOfLine(
                asOf: 'Loaded ${_clock()}',
                coverage: session.scopeLabel,
              ),
            ],
          ),
        ),
      ),
    );
  }

  static String _clock() {
    final n = DateTime.now();
    return '${n.hour.toString().padLeft(2, '0')}:'
        '${n.minute.toString().padLeft(2, '0')}';
  }
}

class _Greeting extends StatelessWidget {
  const _Greeting({
    required this.name,
    required this.branch,
    this.unread,
    this.onBell,
  });

  final String name;
  final String branch;

  /// Unread notifications for the bell's badge.
  final int? unread;

  /// Opens the notifications; null hides the bell (no NOTIFICATION.VIEW).
  final VoidCallback? onBell;

  String get _initials {
    final parts = name.trim().split(RegExp(r'\s+'));
    if (parts.isEmpty || parts.first.isEmpty) return '?';
    if (parts.length == 1) return parts.first.substring(0, 1).toUpperCase();
    return (parts.first.substring(0, 1) + parts.last.substring(0, 1))
        .toUpperCase();
  }

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Container(
          width: 44,
          height: 44,
          decoration: const BoxDecoration(
            gradient: HqSurfaces.brandGradient,
            shape: BoxShape.circle,
          ),
          alignment: Alignment.center,
          child: Text(
            _initials,
            style: const TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.w700,
              fontSize: 15,
            ),
          ),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'Habari, $name',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  fontSize: 16.5,
                  fontWeight: FontWeight.w700,
                  color: HqColors.ink,
                ),
              ),
              const SizedBox(height: 2),
              Text(
                branch,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HqText.tiny,
              ),
            ],
          ),
        ),
        if (onBell != null)
          IconButton(
            tooltip: (unread ?? 0) > 0
                ? 'Notifications, $unread unread'
                : 'Notifications',
            onPressed: onBell,
            icon: Stack(
              clipBehavior: Clip.none,
              children: [
                const Icon(Icons.notifications_none_rounded,
                    color: HqColors.ink2),
                if ((unread ?? 0) > 0)
                  Positioned(
                    right: -8,
                    top: -6,
                    child: CountBadge(count: unread!),
                  ),
              ],
            ),
          ),
      ],
    );
  }
}

class _SalesHero extends StatelessWidget {
  const _SalesHero({
    required this.today,
    this.month,
    this.showMargin = false,
  });

  final SalesReport today;
  final SalesReport? month;
  final bool showMargin;

  /// "TZS 120,000", or a dash when no sold item has a recorded cost.
  static String _margin(SalesReport r) => r.marginUnknown ? '—' : tzs(r.margin);

  @override
  Widget build(BuildContext context) {
    final m = month;
    final margin = showMargin && today.costVisible && (m?.costVisible ?? true);
    final partial =
        margin && (today.marginIsPartial || (m?.marginIsPartial ?? false));
    return _hero(
      margin: margin
          ? [
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(
                    child: _HeroFigure(
                      label: 'Gross margin today',
                      value: _margin(today),
                    ),
                  ),
                  Container(width: 1, height: 30, color: HqOnDark.hairline),
                  Expanded(
                    child: _HeroFigure(
                      label: 'Gross margin this month',
                      value: m == null ? '—' : _margin(m),
                    ),
                  ),
                ],
              ),
              if (partial) ...[
                const SizedBox(height: 8),
                const Text(
                  'Partial: sales of items with no recorded cost are left '
                  'out of the margin.',
                  style: TextStyle(fontSize: 10.5, color: HqOnDark.tertiary),
                ),
              ],
            ]
          : const [],
    );
  }

  Widget _hero({required List<Widget> margin}) {
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        gradient: HqSurfaces.heroGradient,
        borderRadius: BorderRadius.circular(20),
        boxShadow: HqSurfaces.hero,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            "TODAY'S SALES",
            style: TextStyle(
              fontSize: 10.5,
              fontWeight: FontWeight.w700,
              color: HqOnDark.tertiary,
              letterSpacing: 0.8,
            ),
          ),
          const SizedBox(height: 10),
          Amount(
            tzs(today.total),
            style: const TextStyle(
              fontSize: 38,
              fontWeight: FontWeight.w700,
              color: Colors.white,
              height: 1.05,
              letterSpacing: -1,
            ),
          ),
          const SizedBox(height: 16),
          const Divider(height: 1, color: HqOnDark.hairline),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: _HeroFigure(
                  label: 'This month',
                  value: month == null ? '—' : tzs(month!.total),
                ),
              ),
              Container(width: 1, height: 30, color: HqOnDark.hairline),
              Expanded(
                child: _HeroFigure(
                  label: 'Items sold today',
                  value: today.qtySold.toStringAsFixed(0),
                ),
              ),
              Container(width: 1, height: 30, color: HqOnDark.hairline),
              Expanded(
                child: _HeroFigure(
                  label: 'VAT today',
                  value: tzs(today.vat),
                ),
              ),
            ],
          ),
          ...margin,
        ],
      ),
    );
  }
}

class _HeroFigure extends StatelessWidget {
  const _HeroFigure({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 6),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 10.5, color: HqOnDark.tertiary),
          ),
          const SizedBox(height: 3),
          Amount(
            value,
            style: const TextStyle(
              fontSize: 14,
              fontWeight: FontWeight.w700,
              color: Colors.white,
            ),
          ),
        ],
      ),
    );
  }
}

class _StockCard extends StatelessWidget {
  const _StockCard({
    required this.valuation,
    required this.itemCount,
    required this.onTap,
  });

  /// Null when the user may not see valuation, or it failed to load.
  final ValuationResult? valuation;
  /// Null when it cannot be counted in this view.
  final int? itemCount;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final v = valuation;
    return HqCard(
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (v == null) ...[
                  Text('Stock value', style: HqText.label),
                  const SizedBox(height: 4),
                  const Text(
                    'Not available',
                    style: TextStyle(
                      fontSize: 17,
                      fontWeight: FontWeight.w700,
                      color: HqColors.ink3,
                    ),
                  ),
                ] else
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                        child: _StockFigure(
                          label: 'Stock value (cost)',
                          value: tzs(v.total),
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: _StockFigure(
                          label: 'Sales value',
                          value: v.saleTotal == null
                              ? 'Not priced'
                              : tzs(v.saleTotal!),
                          muted: v.saleTotal == null,
                        ),
                      ),
                    ],
                  ),
                const SizedBox(height: 6),
                Text(
                  _footer(v),
                  style: HqText.tiny,
                ),
              ],
            ),
          ),
          const Icon(Icons.chevron_right, color: HqColors.ink3),
        ],
      ),
    );
  }

  String _footer(ValuationResult? v) {
    final parts = <String>[
      if (itemCount != null) '$itemCount items on hand',
    ];
    final profit = v?.potentialProfit;
    if (profit != null) parts.add('profit on shelf ${tzs(profit)}');
    if (v != null && v.unpricedCount > 0) {
      parts.add('${v.unpricedCount} without a selling price');
    }
    return parts.join(' · ');
  }
}

/// One labelled money figure on the stock card. FittedBox keeps a long
/// amount on one line on a narrow phone instead of wrapping mid-number.
class _StockFigure extends StatelessWidget {
  const _StockFigure({
    required this.label,
    required this.value,
    this.muted = false,
  });

  final String label;
  final String value;
  final bool muted;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: HqText.label),
        const SizedBox(height: 4),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: Text(
            value,
            maxLines: 1,
            style: TextStyle(
              fontSize: muted ? 17 : 21,
              fontWeight: FontWeight.w700,
              color: muted ? HqColors.ink3 : HqColors.ink,
              letterSpacing: -0.4,
            ),
          ),
        ),
      ],
    );
  }
}

class _LowStockCard extends StatelessWidget {
  const _LowStockCard({required this.rows});

  final List<StockRow> rows;

  @override
  Widget build(BuildContext context) {
    return HqCard(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
      child: Column(
        children: [
          for (var i = 0; i < rows.length; i++) ...[
            if (i > 0) const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Row(
                children: [
                  Container(
                    width: 8,
                    height: 8,
                    decoration: BoxDecoration(
                      color: rows[i].negative ? HqColors.bad : HqColors.warn,
                      shape: BoxShape.circle,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          rows[i].productName,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w600,
                            color: HqColors.ink,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          [
                            rows[i].negative
                                ? 'Below zero — needs a count'
                                : 'Below reorder level',
                          ].join(' · '),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: HqText.tiny,
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 10),
                  Text(
                    rows[i].quantity.toStringAsFixed(0),
                    style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w700,
                      color:
                          rows[i].negative ? HqColors.bad : HqColors.ink2,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _QuickActions extends StatelessWidget {
  const _QuickActions({required this.onNavigate});

  final void Function(String route) onNavigate;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        ActionTile(
          icon: Icons.local_shipping_outlined,
          title: 'Receive goods',
          subtitle: 'Take in stock without a purchase order',
          tint: const Color(0xFF2A78D6),
          onTap: () => onNavigate('receive'),
        ),
        const SizedBox(height: 10),
        ActionTile(
          icon: Icons.tune_rounded,
          title: 'Stock adjustment',
          subtitle: 'Correct a quantity',
          tint: const Color(0xFFEB6834),
          onTap: () => onNavigate('adjust'),
        ),
      ],
    );
  }
}

class _Locked extends StatelessWidget {
  const _Locked({required this.text, this.icon = Icons.lock_outline_rounded});

  final String text;
  final IconData icon;

  @override
  Widget build(BuildContext context) {
    return HqCard(
      child: Row(
        children: [
          Icon(icon, size: 20, color: HqColors.ink3),
          const SizedBox(width: 12),
          Expanded(child: Text(text, style: HqText.body)),
        ],
      ),
    );
  }
}

/// The approvals inbox on the dashboard, with how many wait for this user.
class _ApprovalsCard extends StatelessWidget {
  const _ApprovalsCard({required this.count, required this.onTap});

  /// Null when it could not be read: the card still opens the inbox.
  final int? count;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final n = count;
    final waiting = n != null && n > 0;
    return HqCard(
      onTap: onTap,
      child: Row(
        children: [
          Icon(
            Icons.fact_check_rounded,
            size: 22,
            color: waiting ? HqColors.warn : HqColors.ink3,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Approvals',
                  style: TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w700,
                    color: HqColors.ink,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  n == null
                      ? 'Open your inbox'
                      : waiting
                          ? '$n waiting for your decision'
                          : 'Nothing waiting for you',
                  style: HqText.tiny,
                ),
              ],
            ),
          ),
          if (waiting) CountBadge(count: n),
          const SizedBox(width: 6),
          const Icon(Icons.chevron_right, color: HqColors.ink3),
        ],
      ),
    );
  }
}
