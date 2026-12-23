// G-42: the owner's money views — cash and bank, sales by hour and cashier,
// the payment mix, and expiring stock — read existing endpoints and keep to
// the app's branch scope.
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/services/money_service.dart';

void main() {
  group('parsing', () {
    test('sales by hour: only hours with sales, and the busiest one', () {
      final d = SalesByHour.fromJson(const {
        'currency': 'TZS',
        'hours': [
          {'label': '07:00-08:00', 'receipts': 0, 'sales': 0, 'averagePerDay': 0},
          {'label': '08:00-09:00', 'receipts': 4, 'sales': '40000', 'averagePerDay': 40000},
          {'label': '12:00-13:00', 'receipts': 9, 'sales': 125000.5, 'averagePerDay': 125000.5},
        ],
        'weekdays': [],
        'totals': {'label': 'Total', 'receipts': 13, 'sales': '165000.5'},
      });
      expect(d.activeHours.map((h) => h.label), ['08:00-09:00', '12:00-13:00']);
      expect(d.peak?.label, '12:00-13:00');
      expect(d.total, 165000.5);
      expect(d.receipts, 13);
    });

    test('cashiers: biggest first, with shares', () {
      final d = CashierReport.fromJson(const {
        'currency': 'TZS',
        'rows': [
          {'groupLabel': 'Neema', 'invoiceCount': 2, 'grossAmount': 10000, 'margin': null},
          {'groupLabel': 'Juma', 'invoiceCount': 6, 'grossAmount': '30000', 'margin': 4000},
        ],
        'totals': {'invoiceCount': 8, 'grossAmount': 40000},
      });
      expect(d.rows.map((r) => r.name), ['Juma', 'Neema']);
      expect(d.shareOf(d.rows.first), 0.75);
      expect(d.rows.last.margin, isNull);
      expect(d.rows.first.averageSale, 5000);
    });

    test('payment mix: tenders biggest first, cashiers summed over days, '
        'other currencies kept apart', () {
      final d = PaymentMix.fromJson(const {
        'baseCurrency': 'TZS',
        'rows': [
          {'date': '2026-12-22', 'cashierUid': 'C1', 'cashierName': 'Neema', 'currency': 'TZS', 'cash': 1000, 'mobileMoney': 500, 'card': 0, 'cheque': 0, 'total': 1500, 'payments': 3},
          {'date': '2026-12-23', 'cashierUid': 'C1', 'cashierName': 'Neema', 'currency': 'TZS', 'cash': 2000, 'mobileMoney': 0, 'card': 0, 'cheque': 0, 'total': 2000, 'payments': 1},
          {'date': '2026-12-23', 'cashierUid': 'C2', 'cashierName': 'Juma', 'currency': 'TZS', 'cash': 0, 'mobileMoney': 4000, 'card': 0, 'cheque': 0, 'total': 4000, 'payments': 2},
          {'date': '2026-12-23', 'cashierUid': 'C2', 'cashierName': 'Juma', 'currency': 'USD', 'cash': 50, 'mobileMoney': 0, 'card': 0, 'cheque': 0, 'total': 50, 'payments': 1},
        ],
        'totals': [
          {'currency': 'TZS', 'cash': 3000, 'mobileMoney': 4500, 'card': 0, 'cheque': 0, 'total': 7500, 'payments': 6},
          {'currency': 'USD', 'cash': 50, 'mobileMoney': 0, 'card': 0, 'cheque': 0, 'total': 50, 'payments': 1},
        ],
      });
      final base = d.base!;
      expect(base.tenders.map((t) => t.label), ['Mobile money', 'Cash']);
      expect(base.shareOf(base.tenders.first), 0.6);
      expect(d.cashiers.map((c) => c.name), ['Juma', 'Neema']);
      expect(d.cashiers.first.total, 4000, reason: 'USD not added in');
      expect(d.cashiers.last.total, 3500);
      expect(d.cashiers.last.payments, 4);
      expect(d.totals.last.currency, 'USD');
    });

    test('cash totals are per currency', () {
      const p = CashPosition(accounts: [
        CashAccountLine(uid: 'a', code: 'C1', name: 'Till', isBank: false, currency: 'TZS', balance: 100),
        CashAccountLine(uid: 'b', code: 'B1', name: 'CRDB', isBank: true, currency: 'TZS', balance: 900),
        CashAccountLine(uid: 'c', code: 'B2', name: 'USD account', isBank: true, currency: 'USD', balance: 40),
      ]);
      expect(p.totals, {'TZS': 1000, 'USD': 40});
      expect(p.cash, hasLength(1));
      expect(p.totalsOf(p.bank), {'TZS': 900, 'USD': 40});
    });

    test('days left to expiry', () {
      final b = ExpiringBatch(
          productId: '1', lot: 'L', expiry: DateTime(2026, 12, 30),
          quantity: 1, expired: false);
      expect(b.daysLeft(DateTime(2026, 12, 23, 18)), 7);
      expect(b.daysLeft(DateTime(2027, 1, 2)), -3);
    });
  });

  group('branch scope', () {
    const accounts = [
      CashAccountLine(uid: 'a', code: 'A', name: 'Mbezi till', isBank: false, currency: 'TZS', balance: 1, branchId: '5'),
      CashAccountLine(uid: 'b', code: 'B', name: 'Kariakoo till', isBank: false, currency: 'TZS', balance: 1, branchId: '6'),
      CashAccountLine(uid: 'c', code: 'C', name: 'Company bank', isBank: true, currency: 'TZS', balance: 1),
    ];

    test('one branch: its own accounts and the shared company ones', () {
      final got = scopeCashAccounts(accounts,
          allBranches: false, activeBranchId: '5');
      expect(got.map((a) => a.uid), ['a', 'c']);
    });

    test('all branches: every account', () {
      expect(scopeCashAccounts(accounts, allBranches: true, activeBranchId: null),
          hasLength(3));
    });

    final batches = [
      const ExpiringBatch(productId: '1', lot: 'A', expiry: null, quantity: 1, expired: false, branchId: '5'),
      const ExpiringBatch(productId: '2', lot: 'B', expiry: null, quantity: 1, expired: false, branchId: '6'),
      const ExpiringBatch(productId: '3', lot: 'C', expiry: null, quantity: 1, expired: false, branchId: '9'),
    ];

    test('expiring batches: one branch shows only that branch', () {
      expect(
          scopeBatches(batches,
                  allBranches: false, activeBranchId: '6', branchIds: null)
              .map((b) => b.lot),
          ['B']);
    });

    test('expiring batches: all branches = the user\'s branches', () {
      expect(
          scopeBatches(batches,
                  allBranches: true, activeBranchId: null, branchIds: {'5', '6'})
              .map((b) => b.lot),
          ['A', 'B']);
    });
  });

  group('against a stand-in ERP', () {
    setUp(() => HttpOverrides.global = null);

    Future<(HttpServer, List<Uri>)> fakeErp() async {
      final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
      final seen = <Uri>[];
      server.listen((req) async {
        seen.add(req.uri);
        final path = req.uri.path.replaceFirst('/api/v1', '');
        Object? data;
        Object? meta;
        var status = 200;
        switch (path) {
          case '/auth/me':
            data = {'uid': 'U1', 'username': 'owner', 'activeCompanyUid': 'C1', 'permissions': []};
          case '/auth/my-branches':
            data = [
              {'branchUid': 'B1', 'branchName': 'Mbezi', 'companyUid': 'C1', 'isDefault': true},
              {'branchUid': 'B2', 'branchName': 'Kariakoo', 'companyUid': 'C1', 'isDefault': false},
            ];
          case '/branches/uid/B1':
            data = {'id': '5', 'companyId': '1'};
          case '/branches/uid/B2':
            data = {'id': '6', 'companyId': '1'};
          case '/cash/statements/balances':
            data = [
              {'cashBankAccountUid': 'a', 'accountCode': 'T1', 'accountName': 'Mbezi till', 'bookBalance': '150000', 'currency': 'TZS'},
              {'cashBankAccountUid': 'b', 'accountCode': 'T2', 'accountName': 'Kariakoo till', 'bookBalance': 90000, 'currency': 'TZS'},
              {'cashBankAccountUid': 'c', 'accountCode': 'BK', 'accountName': 'CRDB', 'bookBalance': 2500000, 'currency': 'TZS'},
              {'cashBankAccountUid': 'd', 'accountCode': 'OLD', 'accountName': 'Closed', 'bookBalance': 0, 'currency': 'TZS'},
            ];
          case '/cash/accounts':
            data = [
              {'uid': 'a', 'branchId': '5', 'accountType': 'CASH', 'active': true},
              {'uid': 'b', 'branchId': '6', 'accountType': 'CASH', 'active': true},
              {'uid': 'c', 'branchId': null, 'accountType': 'BANK', 'bankName': 'CRDB', 'active': true},
              {'uid': 'd', 'branchId': '5', 'accountType': 'CASH', 'active': false},
            ];
          case '/stock-batches/expiring':
            data = [
              {'productId': '11', 'branchId': '5', 'lotNumber': 'L1', 'expiryDate': '2026-12-20', 'qtyOnHand': 3, 'expired': true},
              {'productId': '12', 'branchId': '6', 'lotNumber': 'L2', 'expiryDate': '2026-12-28', 'qtyOnHand': 5, 'expired': false},
            ];
            meta = {'hasNext': false};
          case '/products':
            data = [
              {'id': '11', 'code': 'MILK', 'name': 'Milk 500ml'},
              {'id': '12', 'code': 'YOG', 'name': 'Yoghurt'},
            ];
            meta = {'hasNext': false};
          default:
            status = 404;
        }
        req.response.statusCode = status;
        req.response.headers.contentType = ContentType.json;
        req.response.write(jsonEncode({'data': data, 'errors': [], 'meta': ?meta}));
        await req.response.close();
      });
      return (server, seen);
    }

    Future<Session> signedIn(HttpServer server) async {
      SharedPreferences.setMockInitialValues(<String, Object>{
        'hq.base_host': 'http://127.0.0.1:${server.port}',
        'hq.access_token': 'access-1',
        'hq.access_expires': DateTime.now()
            .toUtc()
            .add(const Duration(minutes: 10))
            .toIso8601String(),
        'hq.refresh_token': 'refresh-1',
        'hq.auth_user': jsonEncode({'uid': 'U1', 'username': 'owner'}),
      });
      final session = await Session.create();
      expect(await session.restore(), isTrue);
      return session;
    }

    test('cash position at one branch: its till and the company bank, '
        'no closed accounts', () async {
      final (server, _) = await fakeErp();
      addTearDown(() => server.close(force: true));
      final session = await signedIn(server);

      final p = await MoneyService(session).cashPosition();
      expect(p.accounts.map((a) => a.name), ['CRDB', 'Mbezi till']);
      expect(p.bank.single.bankName, 'CRDB');
      expect(p.totals, {'TZS': 2650000});
      expect(p.scopeNarrowed, isTrue);
    });

    test('cash position for all branches names each branch', () async {
      final (server, _) = await fakeErp();
      addTearDown(() => server.close(force: true));
      final session = await signedIn(server);
      await session.showAllBranches('C1');

      final p = await MoneyService(session).cashPosition();
      expect(p.accounts, hasLength(3));
      expect(p.accounts.firstWhere((a) => a.uid == 'b').branchName, 'Kariakoo');
    });

    test('expiring stock is named and kept to the branch', () async {
      final (server, seen) = await fakeErp();
      addTearDown(() => server.close(force: true));
      final session = await signedIn(server);

      final r = await MoneyService(session).expiring(days: 30);
      expect(r.batches.single.productName, 'Milk 500ml');
      expect(r.batches.single.productCode, 'MILK');
      expect(r.expiredCount, 1);
      final call =
          seen.firstWhere((u) => u.path.endsWith('/stock-batches/expiring'));
      expect(call.queryParameters['companyId'], '1');
      expect(call.queryParameters['horizon'], isNotNull);

      await session.showAllBranches('C1');
      final all = await MoneyService(session).expiring(days: 30);
      expect(all.batches.map((b) => b.lot), ['L1', 'L2']);
      expect(all.batches.last.branchName, 'Kariakoo');
    });
  });
}
