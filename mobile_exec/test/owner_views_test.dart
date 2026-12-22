// Owner views over existing endpoints: margin withheld vs unknown, sales by
// branch, and the reorder list.
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/services/sales_service.dart';
import 'package:orbix_hq/services/stock_service.dart';

void main() {
  group('sales report cost visibility', () {
    test('an older server sends no flag: cost counts as visible', () {
      final r = SalesReport.fromJson(const {'rows': []});
      expect(r.costVisible, isTrue);
    });

    test('a withheld margin is flagged, not shown as zero', () {
      final r = SalesReport.fromJson(const {
        'costVisible': false,
        'rows': [
          {'productCode': 'A', 'amount': 1000, 'margin': null},
        ],
        'totals': {'amount': 1000, 'margin': null, 'marginRowsUnknown': 1},
      });
      expect(r.costVisible, isFalse);
      expect(r.marginUnknown, isTrue);
    });
  });

  group('sales by branch', () {
    test('rows biggest first, shares of the total', () {
      final d = BranchSales.fromJson(const {
        'currency': 'TZS',
        'grandTotal': '400000',
        'invoiceCount': 12,
        'rows': [
          {'branchId': '2', 'branchCode': 'B', 'branchName': 'Mbezi', 'total': 100000, 'count': 3},
          {'branchId': '1', 'branchCode': 'A', 'branchName': 'Kariakoo', 'total': '300000', 'count': 9},
        ],
      });
      expect(d.rows.map((r) => r.branchName), ['Kariakoo', 'Mbezi']);
      expect(d.total, 400000);
      expect(d.shareOf(d.rows.first), 0.75);
    });

    test('no positive total: no shares', () {
      final d = BranchSales.fromJson(const {
        'rows': [
          {'branchName': 'Mbezi', 'total': -500, 'count': 0},
        ],
      });
      expect(d.total, -500);
      expect(d.shareOf(d.rows.first), 0);
    });
  });

  test('reorder report reads lines and hides withheld cost', () {
    final d = ReorderReport.fromJson(const {
      'costVisible': false,
      'currency': 'TZS',
      'rows': [
        {
          'productCode': 'MILK',
          'productName': 'Milk 500ml',
          'branchName': 'Mbezi',
          'locationName': 'Shop',
          'onHand': '-2',
          'reorderLevel': '10',
          'shortfall': '12',
          'suggestedOrderQty': '24',
          'lastCost': null,
        },
      ],
      'itemCount': 1,
      'estimatedOrderValue': null,
    });
    expect(d.costVisible, isFalse);
    expect(d.orderValue, isNull);
    final line = d.rows.single;
    expect(line.negative, isTrue);
    expect(line.suggestedQty, 24);
    expect(line.lastCost, isNull);
  });
}
