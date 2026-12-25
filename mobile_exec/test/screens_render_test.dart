// Every screen must render on a phone-sized surface without throwing and
// without a layout overflow, on a normal handset and on a small one.
//
// The screens now load from the network. These tests mount them inside an
// AppScope holding a signed-out session, so each one paints its permission or
// error state — which is exactly the state a user sees when the server is
// unreachable, and the state most likely to be laid out carelessly.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/features/approvals_screen.dart';
import 'package:orbix_hq/features/cash_position_screen.dart';
import 'package:orbix_hq/features/change_password_screen.dart';
import 'package:orbix_hq/features/expiry_screen.dart';
import 'package:orbix_hq/features/sales_breakdown_screen.dart';
import 'package:orbix_hq/features/close_till_screen.dart';
import 'package:orbix_hq/features/create_item_screen.dart';
import 'package:orbix_hq/features/create_supplier_screen.dart';
import 'package:orbix_hq/features/dashboard_screen.dart';
import 'package:orbix_hq/features/edit_item_screen.dart';
import 'package:orbix_hq/features/notifications_screen.dart';
import 'package:orbix_hq/features/operations_screen.dart';
import 'package:orbix_hq/features/pack_sizes.dart';
import 'package:orbix_hq/features/products_screen.dart';
import 'package:orbix_hq/features/quick_sale_screen.dart';
import 'package:orbix_hq/features/receive_goods_screen.dart';
import 'package:orbix_hq/features/reorder_screen.dart';
import 'package:orbix_hq/features/restaurant_dashboard_screen.dart';
import 'package:orbix_hq/features/restaurant_reports_screen.dart';
import 'package:orbix_hq/features/reports_screen.dart';
import 'package:orbix_hq/features/sales_by_branch_screen.dart';
import 'package:orbix_hq/features/sales_report_screen.dart';
import 'package:orbix_hq/features/settings_screen.dart';
import 'package:orbix_hq/features/sign_in_screen.dart';
import 'package:orbix_hq/features/stock_adjustment_screen.dart';
import 'package:orbix_hq/features/stock_report_screen.dart';
import 'package:orbix_hq/features/stock_valuation_screen.dart';
import 'package:orbix_hq/features/till_history_screen.dart';
import 'package:orbix_hq/features/till_report_screen.dart';
import 'package:orbix_hq/services/approvals_service.dart';
import 'package:orbix_hq/services/operations_service.dart';
import 'package:orbix_hq/services/quick_sale_service.dart';

Map<String, Widget> buildScreens() => <String, Widget>{
      'sign in': SignInScreen(onSignedIn: () {}),
      'dashboard': DashboardScreen(onNavigate: (_) {}),
      'reports': ReportsScreen(onNavigate: (_) {}),
      'operations': OperationsScreen(onNavigate: (_) {}),
      'sales report': const SalesReportScreen(),
      'stock report': const StockReportScreen(),
      'stock valuation': const StockValuationScreen(),
      'receive goods': const ReceiveGoodsScreen(),
      'stock adjustment': const StockAdjustmentScreen(),
      'create item': const CreateItemScreen(),
      'create supplier': const CreateSupplierScreen(),
      'pack sizes': const PackSizesScreen(),
      'products': const ProductsScreen(),
      'tills': const TillReportScreen(),
      'closed tills': const TillHistoryScreen(),
      'close till': CloseTillScreen(session: _session, read: _read),
      'edit item': const EditItemScreen(productUid: 'P1'),
      'restaurant dashboard': const RestaurantDashboardScreen(),
      'restaurant reports': const RestaurantReportsScreen(),
      'settings': SettingsScreen(onSignOut: () {}),
      'quick sale': const QuickSaleScreen(),
      'quick sale (attendant home)':
          QuickSaleScreen(home: true, onSignOut: () {}, onOpenFullApp: () {}),
      'quick sale receipt': QuickSaleReceiptScreen(receipt: _receipt),
      'receipt printer': const ReceiptPrinterScreen(),
      'approvals': const ApprovalsScreen(),
      'approval detail': ApprovalDetailScreen(request: _approval),
      'notifications': const NotificationsScreen(),
      'sales by branch': const SalesByBranchScreen(),
      'reorder list': const ReorderScreen(),
      'cash and bank': const CashPositionScreen(),
      'sales breakdown by hour': const SalesBreakdownScreen(),
      'sales breakdown by cashier': const SalesBreakdownScreen(initialView: 1),
      'sales breakdown payments': const SalesBreakdownScreen(initialView: 2),
      'expiring stock': const ExpiryScreen(),
      'change password': const ChangePasswordScreen(),
      'change password (forced)':
          ChangePasswordScreen(forced: true, onSignOut: () {}),
    };

// Long names on purpose: the approval must not overflow on a small phone.
final _approval = ApprovalRequest.fromJson(const {
  'uid': 'A1',
  'requestNumber': 'APR-2026-000123456',
  'documentType': 'PURCHASE_ORDER',
  'amount': 123456789.5,
  'currency': 'TZS',
  'status': 'PENDING',
  'summary': 'Maziwa fresh full cream milk and assorted dairy for the Mbezi '
      'branch, December restock before the holidays',
  'submittedByName': 'Neema Kileo-Mwakalukwa',
  'submittedAt': '2026-12-20T06:15:00Z',
  'branchName': 'Mbezi Beach Shoppers Plaza',
  'steps': [
    {'sequence': '2', 'approverRoleName': 'General Manager', 'status': 'PENDING'},
    {'sequence': '1', 'approverRoleName': 'Procurement Manager', 'status': 'APPROVED'},
  ],
});

// Long names on purpose: the receipt must not overflow on a small phone.
final _receipt = QsReceipt(
  invoiceUid: 'I1',
  invoiceNumber: 'INV-2026-000123456',
  currency: 'TZS',
  total: 1234567,
  vat: 188323,
  lines: const [
    QsReceiptLine(
        name: 'Maziwa fresh full cream milk 500ml pouch',
        quantity: 12,
        unitCode: 'PCS',
        amount: 1200000,
        discount: 1000),
    QsReceiptLine(name: 'Sugar', quantity: 1.25, unitCode: 'KG', amount: 34567),
  ],
  tender: QsTender.cash,
  tendered: 1300000,
  customerName: 'Walk-in customer with a rather long display name',
  at: DateTime.utc(2026, 12, 9, 8, 30),
  companyName: 'Tembo Group',
  branchName: 'Mbezi',
  tillName: 'Mobile — Neema Kileo-Mwakalukwa',
  servedBy: 'Neema Kileo-Mwakalukwa',
);

// A long till and cashier name on purpose: the close form must not overflow.
final _session = SessionRow.fromJson(const {
  'uid': 'S1',
  'tillName': 'Main counter till number two',
  'cashierName': 'Neema Kileo-Mwakalukwa',
  'openedAt': '2026-11-12T05:30:00Z',
  'status': 'OPEN',
  'openingFloatAmount': 50000,
});

final _read = TillRead.fromJson(const {
  'sessionUid': 'S1',
  'tillName': 'Main counter till number two',
  'cashierName': 'Neema Kileo-Mwakalukwa',
  'openedAt': '2026-11-12T05:30:00Z',
  'openingFloatAmount': 50000,
  'totalSalesAmount': 12345678,
  'cashTenderAmount': 9876543,
  'totalPayoutsNetAmount': 20000,
  'expectedCashAmount': 9906543,
  'invoiceCount': 312,
  'tenderSubtotals': [],
});

void main() {
  const sizes = <String, Size>{
    '412x915': Size(412, 915),
    '360x640': Size(360, 640),
  };

  late Session session;

  setUpAll(() async {
    TestWidgetsFlutterBinding.ensureInitialized();
    SharedPreferences.setMockInitialValues(<String, Object>{});
    session = await Session.create();
  });

  sizes.forEach((sizeName, size) {
    group('at $sizeName', () {
      buildScreens().forEach((name, screen) {
        testWidgets('$name renders clean', (tester) async {
          tester.view.physicalSize = size;
          tester.view.devicePixelRatio = 1.0;
          addTearDown(tester.view.reset);
          // Semantics on, as with a screen reader: catches invalid
          // semantics values (e.g. a progress bar given "100.0%").
          final semantics = tester.ensureSemantics();

          await tester.pumpWidget(
            AppScope(
              session: session,
              child: MaterialApp(theme: buildHqTheme(), home: screen),
            ),
          );
          await tester.pump(const Duration(milliseconds: 50));

          final thrown = tester.takeException();
          semantics.dispose();
          expect(thrown, isNull, reason: '$name threw at $sizeName');
        });
      });
    });
  });
}
