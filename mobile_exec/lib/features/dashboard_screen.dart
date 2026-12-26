import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../services/approvals_service.dart';
import '../services/money_service.dart';
import '../services/notifications_service.dart';
import 'sales_by_branch_screen.dart' show kSalesByBranchPermission;
import '../services/sales_service.dart';
import '../services/stock_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';
import '../widgets/subscription_banner.dart';

/// One line of "needs attention": an item at or below its reorder level, or
/// below zero.
class _Attention {
  const _Attention({
    required this.name,
    required this.quantity,
    required this.negative,
    this.where,
  });

  final String name;
  final double quantity;
  final bool negative;

  /// Branch (in the all-branches view) or location, when known.
  final String? where;
}

/// What the dashboard needs, loaded in one pass.
class _Overview {
  const _Overview({
    required this.today,
    required this.month,
    required this.valuation,
    this.reorder,
    this.onHand = const [],
    this.onHandTruncated = false,
    this.stockAlertsFailed = false,
    this.pendingApprovals,
    this.unreadNotifications,
    this.expiring,
  });

  /// Batches expired or expiring within [kDashboardExpiryDays] days; null
  /// without INVENTORY.EXPIRY.VIEW or when it could not be read.
  final ExpiryReport? expiring;

  final SalesReport? today;
  final SalesReport? month;
  final ValuationResult? valuation;

  /// Lines at or below their reorder level (`/reports/reorder`): one call,
  /// for one branch or every branch. Null without STOCK.VIEW or on failure.
  final ReorderReport? reorder;

  /// A capped read of stock on hand, made only when there is no valuation to
  /// count items from (one branch only — the server has no all-branches one).
  final List<StockRow> onHand;

  /// [onHand] stopped at its page cap: counts from it are "at least".
  final bool onHandTruncated;

  /// The low-stock list could not be read; the rest of the page still shows.
  final bool stockAlertsFailed;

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
    if (onHand.isEmpty) return null;
    return onHand
        .where((r) => r.quantity > 0)
        .map((r) => r.productCode.isNotEmpty ? r.productCode : r.uid)
        .toSet()
        .length;
  }

  /// Everything that needs attention: the reorder lines, plus anything below
  /// zero that has no reorder level (the reorder report cannot list those) —
  /// from stock on hand when it was read, else from the valuation's products.
  List<_Attention> get attention {
    final out = <_Attention>[];
    final seen = <String>{};
    for (final r in reorder?.rows ?? const <ReorderLine>[]) {
      seen.add(r.productCode);
      out.add(_Attention(
        name: r.productName,
        quantity: r.onHand,
        negative: r.negative,
        where: r.branchName != null && reorder?.branchName == null
            ? r.branchName
            : r.locationName,
      ));
    }
    if (onHand.isNotEmpty) {
      for (final r in onHand) {
        if (r.negative && !seen.contains(r.productCode)) {
          seen.add(r.productCode);
          out.add(_Attention(
            name: r.productName,
            quantity: r.quantity,
            negative: true,
            where: r.locationName,
          ));
        }
      }
    } else {
      for (final r in valuation?.rows ?? const <ValuationRowData>[]) {
        if (r.quantity < 0 && !seen.contains(r.code)) {
          seen.add(r.code);
          out.add(_Attention(name: r.label, quantity: r.quantity, negative: true));
        }
      }
    }
    out.sort((a, b) => a.quantity.compareTo(b.quantity));
    return out;
  }
}

/// A best-effort figure: a failure reads as "not available" instead of
/// blanking the whole dashboard.
Future<T?> _soft<T>(Future<T> f) async {
  try {
    return await f;
  } catch (_) {
    return null;
  }
}

/// The dashboard's expiry alert looks this many days ahead.
const kDashboardExpiryDays = 30;

/// How many stock-on-hand pages (of 200 lines) the dashboard reads, at most,
/// to count items when there is no valuation to count them from.
const _onHandPages = 5;

class DashboardScreen extends StatelessWidget {
  const DashboardScreen({super.key, required this.onNavigate});

  final void Function(String route) onNavigate;

  /// Every figure is asked for at once: the calls do not depend on each
  /// other, so the page takes as long as the slowest one, not their sum.
  Future<_Overview> _load(BuildContext context) async {
    final scope = AppScope.of(context);
    final session = scope.session;
    final now = DateTime.now();
    final canSales = session.can('SALES.INVOICE.VIEW');
    final canStock = session.can('STOCK.VIEW');
    final canValue = session.can('INVENTORY.VALUATION.VIEW');

    final sales = canSales
        ? Future.wait([
            scope.sales.today(),
            scope.sales.report(
              from: DateTime(now.year, now.month, 1),
              to: DateTime(now.year, now.month, now.day),
            ),
          ])
        : null;
    // A valuation failure must not blank the dashboard; nor may the rest.
    final valuation = canValue ? _soft(scope.stock.valuation()) : null;
    final reorder = canStock ? _soft(scope.stock.reorder()) : null;
    final onHand = canStock && !canValue && !session.allBranches
        ? _soft(scope.stock.onHandCapped(maxPages: _onHandPages))
        : null;
    final approvals = session.can(kApprovalsDecide)
        ? _soft(scope.approvals.pendingCount())
        : null;
    final unread = session.can(kNotificationView)
        ? _soft(scope.notifications.unreadCount())
        : null;
    final expiring = session.can(kExpiryView)
        ? _soft(scope.money
            .expiring(
                days: kDashboardExpiryDays, withNames: false, maxPages: 2))
        : null;

    // Sales errors still surface as the page's error, as before. The other
    // calls are already running and never throw.
    final salesPair = sales == null ? null : await sales;
    final stockRead = await onHand;
    final reorderReport = await reorder;

    return _Overview(
      today: salesPair?[0],
      month: salesPair?[1],
      valuation: await valuation,
      reorder: reorderReport,
      onHand: stockRead?.rows ?? const [],
      onHandTruncated: stockRead?.truncated ?? false,
      stockAlertsFailed: canStock && reorderReport == null,
      pendingApprovals: await approvals,
      unreadNotifications: await unread,
      expiring: await expiring,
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
              const SubscriptionBanner(),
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
              if (session.can(kCashView) ||
                  session.can(kSalesView) ||
                  session.can(kCashUpView)) ...[
                const SizedBox(height: 22),
                const SectionLabel(text: 'MONEY'),
                const SizedBox(height: 10),
                if (session.can(kCashView)) ...[
                  ActionTile(
                    icon: Icons.account_balance_outlined,
                    title: 'Cash and bank',
                    subtitle: 'Balances of every cash box and bank account',
                    tint: const Color(0xFF15803D),
                    onTap: () => onNavigate('cash'),
                  ),
                  const SizedBox(height: 10),
                ],
                if (session.can(kSalesView) || session.can(kCashUpView))
                  ActionTile(
                    icon: Icons.schedule_rounded,
                    title: 'Sales breakdown',
                    subtitle: 'Busy hours, cashiers, cash or mobile money',
                    tint: const Color(0xFF0E7490),
                    onTap: () => onNavigate('breakdown'),
                  ),
              ],
              const SizedBox(height: 22),
              const SectionLabel(text: 'STOCK'),
              const SizedBox(height: 10),
              _StockCard(
                valuation: data.valuation,
                itemCount: data.itemsOnHand,
                itemCountPartial: data.valuation == null && data.onHandTruncated,
                onTap: () => onNavigate('valuation'),
              ),
              if ((data.expiring?.batches.length ?? 0) > 0) ...[
                const SizedBox(height: 14),
                ActionTile(
                  icon: Icons.event_busy_outlined,
                  title: _expiryTitle(data.expiring!),
                  subtitle: 'Expired, or expiring within '
                      '$kDashboardExpiryDays days — see which',
                  tint: HqColors.bad,
                  onTap: () => onNavigate('expiry'),
                ),
              ],
              if (data.stockAlertsFailed) ...[
                const SizedBox(height: 22),
                const SectionLabel(text: 'NEEDS ATTENTION'),
                const SizedBox(height: 10),
                const _Locked(
                  text: 'Low stock could not be loaded. Pull down to try '
                      'again.',
                  icon: Icons.cloud_off_rounded,
                ),
              ] else if (data.attention.isNotEmpty) ...[
                const SizedBox(height: 22),
                SectionLabel(
                  text: 'NEEDS ATTENTION',
                  trailing: data.onHandTruncated
                      ? 'AT LEAST ${data.attention.length} ITEMS'
                      : '${data.attention.length} ITEMS',
                ),
                const SizedBox(height: 10),
                _LowStockCard(
                  rows: data.attention.take(5).toList(),
                  more: data.attention.length - 5,
                  onTap: () => onNavigate('reorder'),
                ),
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

  static String _expiryTitle(ExpiryReport r) {
    final n = r.batches.length;
    final more = r.truncated ? '+' : '';
    return r.expiredCount > 0
        ? '$n$more batches expired or expiring'
        : '$n$more batches expiring soon';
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
    this.itemCountPartial = false,
  });

  /// The count stopped at the dashboard's read cap: shown as "N+".
  final bool itemCountPartial;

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
      if (itemCount != null)
        '${groupDigits(itemCount!)}${itemCountPartial ? '+' : ''} items on hand',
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
  const _LowStockCard({required this.rows, required this.more, this.onTap});

  final List<_Attention> rows;

  /// How many more there are beyond [rows]; 0 or less for none.
  final int more;

  /// Opens the full reorder list.
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return HqCard(
      onTap: onTap,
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
                          rows[i].name,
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
                            if ((rows[i].where ?? '').isNotEmpty)
                              rows[i].where!,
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
          if (more > 0) ...[
            const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Row(
                children: [
                  Expanded(
                    child: Text('$more more in the reorder list',
                        style: HqText.label),
                  ),
                  const Icon(Icons.chevron_right, color: HqColors.ink3),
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
