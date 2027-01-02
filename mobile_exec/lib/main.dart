import 'package:flutter/material.dart';

import 'app/app_scope.dart';
import 'app/brand.dart';
import 'app/theme.dart';
import 'core/session.dart';
import 'features/approvals_screen.dart';
import 'features/cash_position_screen.dart';
import 'features/change_password_screen.dart';
import 'features/expense_screen.dart';
import 'features/expiry_screen.dart';
import 'features/find_serial_screen.dart';
import 'features/lock/lock_gate.dart';
import 'features/lock/pin_setup_screen.dart';
import 'features/sales_breakdown_screen.dart';
import 'features/create_item_screen.dart';
import 'features/create_supplier_screen.dart';
import 'features/pack_sizes.dart';
import 'features/products_screen.dart';
import 'features/quick_sale_screen.dart';
import 'features/dashboard_screen.dart';
import 'features/notifications_screen.dart';
import 'features/operations_screen.dart';
import 'features/receive_goods_screen.dart';
import 'features/reorder_screen.dart';
import 'features/reports_screen.dart';
import 'features/sales_by_branch_screen.dart';
import 'features/sales_report_screen.dart';
import 'features/settings_screen.dart';
import 'features/sign_in_screen.dart';
import 'features/stock_adjustment_screen.dart';
import 'features/stock_report_screen.dart';
import 'features/stock_valuation_screen.dart';
import 'features/restaurant_dashboard_screen.dart';
import 'features/restaurant_reports_screen.dart';
import 'features/till_report_screen.dart';
import 'widgets/branch_picker.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final session = await Session.create();
  runApp(OrbixHqApp(session: session));
}

class OrbixHqApp extends StatelessWidget {
  const OrbixHqApp({super.key, required this.session});

  final Session session;

  @override
  Widget build(BuildContext context) {
    return AppScope(
      session: session,
      child: MaterialApp(
        title: Brand.appName,
        debugShowCheckedModeBanner: false,
        theme: buildHqTheme(),
        navigatorKey: hqNavigatorKey,
        // The app lock sits above the Navigator, so it covers every page
        // and dialog, not just the home screen (G-33).
        builder: (context, child) => LockGate(
          session: session,
          navigatorKey: hqNavigatorKey,
          child: child ?? const SizedBox(),
        ),
        home: const _Root(),
      ),
    );
  }
}

/// The app's root Navigator: signing out (or the lock signing the user out)
/// closes every page that was open over the home screen.
final hqNavigatorKey = GlobalKey<NavigatorState>();

class _Root extends StatefulWidget {
  const _Root();

  @override
  State<_Root> createState() => _RootState();
}

class _RootState extends State<_Root> {
  bool _checking = true;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_checking) _restore();
  }

  Future<void> _restore() async {
    await AppScope.of(context).session.restore();
    if (mounted) setState(() => _checking = false);
  }

  @override
  Widget build(BuildContext context) {
    if (_checking) {
      return const Scaffold(
        body: DecoratedBox(
          decoration: BoxDecoration(gradient: HqSurfaces.heroGradient),
          child: Center(child: CircularProgressIndicator(color: Colors.white)),
        ),
      );
    }
    final session = AppScope.of(context).session;
    // Signed-in state comes from the session itself: the lock can sign the
    // user out (too many wrong PINs) without going through this widget.
    if (!session.signedIn) {
      _fullApp = false;
      return SignInScreen(onSignedIn: () => setState(() {}));
    }
    return ListenableBuilder(
      listenable: session.lock,
      builder: (context, _) => _signedIn(session),
    );
  }

  Widget _signedIn(Session session) {
    Future<void> signOut() => session.signOut();

    // A temporary password from an administrator: replace it first (HQ-G24).
    if (session.mustChangePassword) {
      return ChangePasswordScreen(forced: true, onSignOut: signOut);
    }
    // No app PIN on this phone yet: choose one before anything shows (G-33).
    if (session.lock.needsPin) {
      return PinSetupScreen(
        key: ValueKey('pin|${session.userUid}'),
        session: session,
        onSignOut: signOut,
      );
    }
    return _home(session, signOut);
  }

  Widget _home(Session session, Future<void> Function() signOut) {
    // An attendant's phone is a till: it opens on Quick sale (ADR-0074 D-6).
    if (!_fullApp && opensOnQuickSale(session.can)) {
      return QuickSaleScreen(
        key: ValueKey('qs|${session.scopeKey}'),
        home: true,
        onSignOut: signOut,
        onOpenFullApp: () => setState(() => _fullApp = true),
      );
    }
    return _Shell(onSignOut: signOut);
  }

  /// Set when an attendant opens the full app from Quick sale's menu.
  bool _fullApp = false;
}

/// Whether the app opens on Quick sale instead of the dashboard: the user can
/// sell, but neither reconciles tills nor sees stock valuation — the marks of
/// a manager. Everyone else finds Quick sale under Operations.
bool opensOnQuickSale(bool Function(String code) can) =>
    can('POS.SALE.CREATE') &&
    !can('POS.SESSION.RECONCILE') &&
    !can('INVENTORY.VALUATION.VIEW');

/// Four tabs: what happened, what it is worth, what to do, and who I am.
class _Shell extends StatefulWidget {
  const _Shell({required this.onSignOut});

  final VoidCallback onSignOut;

  @override
  State<_Shell> createState() => _ShellState();
}

class _ShellState extends State<_Shell> {
  int _tab = 0;

  /// Actions that change stock at one branch. In the all-branches view they
  /// ask which branch first, rather than acting at whichever branch happens
  /// to anchor the session.
  static const _atOneBranch = {
    'receive': 'Receive goods',
    'adjust': 'Stock adjustment',
    'expense': 'Record expense',
    'quicksale': 'Quick sale',
  };

  Future<void> _navigate(String route) async {
    final session = AppScope.of(context).session;
    final action = _atOneBranch[route];
    if (action != null && session.allBranches) {
      final picked = await showBranchPicker(context, session, forAction: action);
      if (!picked || !mounted || session.allBranches) return;
    }
    if (!mounted) return;
    final screen = switch (route) {
      'sales' => const SalesReportScreen(),
      'stock' => const StockReportScreen(),
      'valuation' => const StockValuationScreen(),
      'receive' => const ReceiveGoodsScreen(),
      'adjust' => const StockAdjustmentScreen(),
      'expense' => const ExpenseScreen(),
      'item' => const CreateItemScreen(),
      'supplier' => const CreateSupplierScreen(),
      'packs' => const PackSizesScreen(),
      'products' => const ProductsScreen(),
      'till' => const TillReportScreen(),
      'approvals' => const ApprovalsScreen(),
      'notifications' => const NotificationsScreen(),
      'sales-by-branch' => const SalesByBranchScreen(),
      'reorder' => const ReorderScreen(),
      'cash' => const CashPositionScreen(),
      'breakdown' => const SalesBreakdownScreen(),
      'expiry' => const ExpiryScreen(),
      'imei' => const FindSerialScreen(),
      'quicksale' => const QuickSaleScreen(),
      'restaurant' => RestaurantDashboardScreen(
          onOpenReports: () => _navigate('restaurant-reports')),
      'restaurant-reports' => const RestaurantReportsScreen(),
      _ => const StockValuationScreen(),
    };
    Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => screen));
  }

  @override
  Widget build(BuildContext context) {
    // Keyed on the company + branch: the tabs live in an IndexedStack, so
    // without this a branch switch left the dashboard showing the old branch's
    // figures under the new branch's name until the user pulled to refresh.
    final scope = AppScope.of(context).session.scopeKey;
    final pages = <Widget>[
      DashboardScreen(key: ValueKey('dash|$scope'), onNavigate: _navigate),
      ReportsScreen(key: ValueKey('reports|$scope'), onNavigate: _navigate),
      OperationsScreen(key: ValueKey('ops|$scope'), onNavigate: _navigate),
      SettingsScreen(onSignOut: widget.onSignOut),
    ];

    return Scaffold(
      body: IndexedStack(index: _tab, children: pages),
      bottomNavigationBar: DecoratedBox(
        decoration: const BoxDecoration(
          color: HqColors.panel,
          border: Border(top: BorderSide(color: HqColors.line)),
        ),
        child: NavigationBar(
          selectedIndex: _tab,
          onDestinationSelected: (i) => setState(() => _tab = i),
          backgroundColor: HqColors.panel,
          surfaceTintColor: Colors.transparent,
          indicatorColor: HqColors.brandSoft,
          height: 66,
          labelBehavior: NavigationDestinationLabelBehavior.alwaysShow,
          destinations: const [
            NavigationDestination(
              icon: Icon(Icons.space_dashboard_outlined),
              selectedIcon: Icon(Icons.space_dashboard, color: HqColors.brand),
              label: 'Dashboard',
            ),
            NavigationDestination(
              icon: Icon(Icons.assessment_outlined),
              selectedIcon: Icon(Icons.assessment, color: HqColors.brand),
              label: 'Reports',
            ),
            NavigationDestination(
              icon: Icon(Icons.bolt_outlined),
              selectedIcon: Icon(Icons.bolt, color: HqColors.brand),
              label: 'Operations',
            ),
            NavigationDestination(
              icon: Icon(Icons.person_outline),
              selectedIcon: Icon(Icons.person, color: HqColors.brand),
              label: 'You',
            ),
          ],
        ),
      ),
    );
  }
}
