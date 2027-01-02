// ERP ADR-0084 section A at the till: safe drops, float top-ups, counting a
// shift by payment type and by note and coin, a reason for a cash difference,
// and the X/Z lines. The same till must work against an older server, which
// knows none of it.
import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/config/step_up_policy.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/receipt/report_text.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/step_up.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/services/step_up_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

typedef _Call = ({String path, Map<String, dynamic> body, String? key});

/// The server, at the wire.
class _Server implements ApiClient {
  _Server(this.session);

  /// What a read of the session returns.
  Map<String, dynamic> session;
  final List<_Call> posts = [];

  /// Thrown by the next posts, one each.
  final List<ApiException> failures = [];

  Map<String, dynamic> Function(_Call call)? reply;

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) async {
    gets.add(path);
    if (path.contains('restaurant') && orders != null) return orders!.future;
    await hold?.future;
    return session;
  }

  final List<String> gets = [];

  /// While set, a read of the session waits for it: a slow line.
  Completer<void>? hold;

  /// While set, the open restaurant orders wait for it.
  Completer<List<dynamic>>? orders;

  @override
  Future<dynamic> post(String path,
      {Object? body,
      Map<String, dynamic>? query,
      String? idempotencyKey,
      String? xRequestId,
      bool noAuth = false}) async {
    final call = (
      path: path,
      body: Map<String, dynamic>.from(body! as Map),
      key: idempotencyKey
    );
    posts.add(call);
    if (failures.isNotEmpty) throw failures.removeAt(0);
    return reply?.call(call) ?? {'uid': 'X1', 'amount': call.body['amount']};
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

/// Answers the count check with [warnings]; everything else as [_Server].
class _ListServer extends _Server {
  _ListServer(super.session, this.warnings);
  final List<Map<String, dynamic>> warnings;
  @override
  Future<dynamic> post(String path,
      {Object? body,
      Map<String, dynamic>? query,
      String? idempotencyKey,
      String? xRequestId,
      bool noAuth = false}) async {
    final answer = await super.post(path,
        body: body, query: query, idempotencyKey: idempotencyKey);
    return path.endsWith('/count-check') ? warnings : answer;
  }
}

class _StepUp implements StepUpService {
  int asked = 0;
  @override
  Future<AuthorityVerification> verify(
      {required String username,
      required String password,
      required String permissionCode,
      String? correlationId}) async {
    asked++;
    expect(permissionCode, 'POS.SESSION.RECONCILE');
    return AuthorityVerification(
        authorised: true,
        permissionCode: permissionCode,
        message: 'Approved.',
        authoriserUid: 'MGR1',
        authoriserName: 'Grace');
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

class _App extends AppController {
  _App(this._data);
  final AppData _data;
  @override
  AppData build() => _data;
}

class _Offline extends OfflineController {
  @override
  OfflineState build() => const OfflineState(offline: true);
}

/// An older server's session: none of the ADR-0084 keys.
Map<String, dynamic> _old({String status = 'OPEN'}) => {
      'id': '55',
      'uid': 'S1',
      'posTillId': '9',
      'cashierId': '7',
      'sessionNumber': 'POS-0007',
      'status': status,
      'openedAt': '2026-12-26T06:15:00Z',
      'openingFloatAmount': 20000,
    };

Map<String, dynamic> _new(
        {String status = 'OPEN',
        String? safe = 'Shop safe',
        bool byNote = false,
        Map<String, dynamic> more = const {}}) =>
    {
      ..._old(status: status),
      'safeAccountName': safe,
      'countByDenomination': byNote,
      'counts': null,
      ...more,
    };

const _cashier = {Perms.saleCreate, Perms.sessionOpen, Perms.sessionClose};
const _supervisor = {..._cashier, Perms.sessionReconcile};

Future<_StepUp> _open(WidgetTester t, _Server server,
    {Set<String> perms = _cashier,
    bool offline = false,
    Size size = const Size(1200, 900),
    String userId = '7'}) async {
  t.view.physicalSize = size;
  t.view.devicePixelRatio = 1;
  addTearDown(t.view.reset);
  final stepUp = _StepUp();
  await t.pumpWidget(ProviderScope(
    overrides: [
      appControllerProvider.overrideWith(() => _App(AppData(
            phase: AppPhase.register,
            cashierId: userId,
            me: Me(
                uid: 'U1',
                username: 'neema',
                displayName: 'Neema',
                isRoot: false,
                activeCompanyUid: 'CO1',
                activeBranchUid: 'BR1',
                permissions: perms),
            shift: PosSession.fromJson(server.session),
          ))),
      apiClientProvider.overrideWithValue(server),
      stepUpServiceProvider.overrideWithValue(stepUp),
      if (offline) offlineControllerProvider.overrideWith(_Offline.new),
    ],
    child: MaterialApp(
      home: Consumer(
        builder: (context, ref, _) => Scaffold(
          body: TextButton(
              onPressed: () => openSessionMenu(context, ref),
              child: const Text('menu')),
        ),
      ),
    ),
  ));
  await t.tap(find.text('menu'));
  await t.pumpAndSettle();
  return stepUp;
}

Future<void> _tapRow(WidgetTester t, String title) async {
  await t.scrollUntilVisible(find.text(title), 80,
      scrollable: find.byType(Scrollable).last);
  await t.pumpAndSettle();
  await t.tap(find.text(title));
  await t.pumpAndSettle();
}

Future<void> _approve(WidgetTester t) async {
  final all = find.byType(TextField);
  final n = all.evaluate().length;
  await t.enterText(all.at(n - 2), 'grace');
  await t.enterText(all.at(n - 1), 'a long password');
  await t.tap(find.text('Approve'));
  await t.pumpAndSettle();
}

Finder _field(int i) => find
    .descendant(of: find.byType(AlertDialog), matching: find.byType(TextField))
    .at(i);

ApiException _http(int status, String sentence) => ApiException(
    statusCode: status,
    message: status == 403 ? L10n.en.apiErrForbidden : sentence,
    errors: [ApiError('', sentence)]);

final _timeout =
    ApiException(statusCode: null, isTimeout: true, message: 'No answer');

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  group('a slow line', () {
    testWidgets('Close session says it is working and takes one press', (t) async {
      final server = _Server(_new());
      await _open(t, server);
      server.hold = Completer<void>();
      server.gets.clear();
      await t.tap(find.text('Close session'));
      await t.pump(const Duration(milliseconds: 100));
      expect(find.text('Please wait…'), findsOneWidget);
      await t.tap(find.text('Please wait…'));
      await t.pump(const Duration(milliseconds: 100));
      expect(server.gets, hasLength(1), reason: 'the second press asks nothing');
      server.hold!.complete();
      await t.pumpAndSettle();
      expect(find.text('Counted cash (TZS)'), findsOneWidget);
    });

    testWidgets('restaurant orders that never answer do not hold up the close', (t) async {
      final server = _Server(_new())..orders = Completer();
      await _open(t, server, perms: {..._cashier, Perms.restaurantOrderManage});
      await t.tap(find.text('Close session'));
      await t.pump(const Duration(seconds: 2));
      expect(find.text('Please wait…'), findsOneWidget);
      await t.pump(const Duration(seconds: 3));
      await t.pumpAndSettle();
      expect(find.text('Counted cash (TZS)'), findsOneWidget);
    });

    testWidgets('Reconcile says it is working too', (t) async {
      final server = _Server(_new(status: 'CLOSED'));
      await _open(t, server, perms: _supervisor);
      server.hold = Completer<void>();
      await t.tap(find.text(L10n.en.sessionReconcileTitle).last);
      await t.pump(const Duration(milliseconds: 100));
      expect(find.text('Please wait…'), findsOneWidget);
      server.hold!.complete();
      await t.pumpAndSettle();
      expect(find.text('Please wait…'), findsNothing);
      expect(find.byType(AlertDialog), findsOneWidget);
    });
  });

  group('safe drop and add float', () {
    testWidgets('hidden on a till with no safe, and on an older server', (t) async {
      for (final session in [_new(safe: null), _old()]) {
        await _open(t, _Server(session), perms: _supervisor);
        expect(find.text('Cash payout'), findsOneWidget);
        expect(find.text('Safe drop'), findsNothing);
        expect(find.text('Add float'), findsNothing);
        await t.pumpWidget(const SizedBox());
      }
    });

    testWidgets('visible but disabled while offline', (t) async {
      final server = _Server(_new());
      await _open(t, server, offline: true);
      for (final row in ['Safe drop', 'Add float']) {
        await _tapRow(t, row);
        expect(find.byType(AlertDialog), findsNothing, reason: row);
      }
      expect(server.posts, isEmpty);
    });

    for (final (row, path) in [
      ('Safe drop', '/pos/sessions/uid/S1/safe-drops'),
      ('Add float', '/pos/sessions/uid/S1/top-ups'),
    ]) {
      testWidgets('$row: a manager approves, and a retry reuses the same key',
          (t) async {
        final server = _Server(_new())..failures.add(_timeout);
        // The first entry did reach the server: the retry is answered with it.
        server.reply = (_) => {'uid': 'X1', 'amount': 50000};
        final stepUp = await _open(t, server);
        await _tapRow(t, row);
        await t.enterText(_field(0), '50000');
        await t.enterText(_field(1), 'midday');
        await t.tap(find.text('Record'));
        await t.pumpAndSettle();
        await _approve(t);
        expect(find.byType(AlertDialog), findsOneWidget, reason: 'kept for a retry');

        await t.enterText(_field(0), '60000');
        await t.tap(find.text('Record'));
        await t.pumpAndSettle();
        await _approve(t);

        expect(stepUp.asked, 2);
        expect(server.posts.map((p) => p.path), [path, path]);
        expect(server.posts.first.key, isNotEmpty);
        expect(server.posts[1].key, server.posts[0].key);
        expect(server.posts.first.body,
            {'amount': 50000.0, 'note': 'midday', 'authorisedByUid': 'MGR1'});
        expect(find.byType(AlertDialog), findsNothing);
        expect(find.textContaining('TZS 50,000.00'), findsOneWidget,
            reason: 'what the server recorded, not what was retyped');

        // The next entry is a new one.
        await _tapRow(t, row);
        await t.enterText(_field(0), '1000');
        await t.tap(find.text('Record'));
        await t.pumpAndSettle();
        await _approve(t);
        expect(server.posts.last.key, isNot(server.posts.first.key));
        expect(server.posts.last.body.containsKey('note'), isFalse);
      });

      testWidgets('$row: a supervisor at the till is not asked for another',
          (t) async {
        final server = _Server(_new());
        final stepUp = await _open(t, server, perms: _supervisor);
        await _tapRow(t, row);
        await t.enterText(_field(0), '1000');
        await t.tap(find.text('Record'));
        await t.pumpAndSettle();
        expect(stepUp.asked, 0);
        expect(server.posts.single.body, {'amount': 1000.0});
      });
    }

    test('both take the code the server checks', () {
      for (final a in [GatedAction.safeDrop, GatedAction.topUp]) {
        expect(stepUpRuleFor(a).permissionCode, 'POS.SESSION.RECONCILE');
        expect(stepUpRuleFor(a).requiresApproval, isTrue);
      }
    });
  });

  group('close', () {
    testWidgets('an older server gets the old form and the old request', (t) async {
      final server = _Server(_old())
        ..reply = (_) => {..._old(status: 'CLOSED'), 'countedCashAmount': 5000};
      await _open(t, server);
      await _tapRow(t, 'Close session');
      expect(find.byType(TextField), findsOneWidget);
      await t.enterText(_field(0), '5000');
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      expect(server.posts.single.body, {'countedCashAmount': 5000.0, 'notes': null});
      expect(find.text('Session closed'), findsOneWidget);
    });

    testWidgets('one cash figure, and mobile money and card if counted', (t) async {
      final server = _Server(_new())
        ..reply = (_) => _new(status: 'CLOSED', more: {
              'countedCashAmount': 5000,
              'counts': [
                {'tenderType': 'CASH', 'amount': 5000, 'systemAmount': 6000},
                {'tenderType': 'MOBILE_MONEY', 'amount': 700, 'systemAmount': 987},
              ],
            });
      await _open(t, server);
      await _tapRow(t, 'Close session');
      await t.enterText(_field(0), '5000');
      await t.enterText(_field(1), '700');
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      expect(server.posts.single.body['counts'], [
        {'tenderType': 'CASH', 'amount': 5000.0},
        {'tenderType': 'MOBILE_MONEY', 'amount': 700.0},
      ]);
      // Blind: the count only, even if the server were to send more.
      expect(find.text('Counted 700.00'), findsOneWidget);
      expect(find.textContaining('987'), findsNothing);
      expect(find.textContaining('6,000'), findsNothing);
    });

    testWidgets('someone who may settle the till sees counted and system', (t) async {
      final server = _Server(_new())
        ..reply = (_) => _new(status: 'CLOSED', more: {
              'countedCashAmount': 5000,
              'expectedCashAmount': 6000,
              'varianceAmount': -1000,
              'counts': [
                {'tenderType': 'CARD', 'amount': 700, 'systemAmount': 987},
              ],
            });
      await _open(t, server, perms: _supervisor);
      await _tapRow(t, 'Close session');
      await t.enterText(_field(0), '5000');
      await t.enterText(_field(2), '700');
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      expect(find.text('Counted 700.00, system 987.00, difference -287.00'),
          findsOneWidget);
    });

    testWidgets('a count that looks wrong is questioned before it closes', (t) async {
      final warnings = <Map<String, dynamic>>[
        {
          'code': 'SAME_AS_OTHER_COUNT',
          'tenderTypes': ['MOBILE_MONEY'],
          'amount': 700,
          'message': 'server words'
        },
        {'code': 'SOMETHING_NEW', 'tenderTypes': [], 'message': 'A newer rule.'},
      ];
      final server = _ListServer(_new(more: {'countWarnings': null}), warnings)
        ..reply = (_) => _new(status: 'CLOSED', more: {'countedCashAmount': 700});
      await _open(t, server);
      await _tapRow(t, 'Close session');
      await t.enterText(_field(0), '700');
      await t.enterText(_field(1), '700');
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      expect(find.textContaining('The cash and mobile are the same amount'),
          findsOneWidget);
      expect(find.text('A newer rule.'), findsOneWidget);
      await t.tap(find.text('Go back and check'));
      await t.pumpAndSettle();
      expect(server.posts.where((p) => p.path.endsWith('/close')), isEmpty);
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      await t.tap(find.text('Close anyway'));
      await t.pumpAndSettle();
      expect(server.posts.where((p) => p.path.endsWith('/close')), hasLength(1));
      expect(find.text('Session closed'), findsOneWidget);
    });

    // A small till, a phone, and a phone with its keyboard up.
    for (final (size, keyboard) in [
      (const Size(1366, 640), 0.0),
      (const Size(1024, 544), 0.0),
      (const Size(360, 640), 0.0),
      (const Size(360, 640), 280.0),
    ]) {
      for (final lang in ['en', 'sw']) {
        testWidgets(
            'by note and coin at ${size.width.round()}x${size.height.round()} '
            '$lang${keyboard > 0 ? ' with the keyboard' : ''}', (t) async {
          L10n.setUiLanguage(lang);
          addTearDown(() => L10n.setUiLanguage('en'));
          final s = L10n.ui;
          final server = _Server(_new(byNote: true))
            ..reply = (_) => _new(status: 'CLOSED', more: {'countedCashAmount': 36650});
          await _open(t, server, size: size);
          await _tapRow(t, s.sessionCloseTitle);
          if (keyboard > 0) {
            t.view.viewInsets = FakeViewPadding(bottom: keyboard);
            await t.pumpAndSettle();
          }
          expect(t.takeException(), isNull);
          for (final (v, q) in [(10000, '3'), (5000, '1'), (500, '3'), (50, '3')]) {
            final f = find.byKey(ValueKey('count-$v'));
            await t.ensureVisible(f);
            await t.enterText(f, q);
            await t.pumpAndSettle();
          }
          expect(find.text('TZS 36,650.00').hitTestable(), findsOneWidget,
              reason: 'the running total is always in view');
          expect(t.takeException(), isNull);
          await t.tap(find.text(s.sessionCloseTitle).last);
          await t.pumpAndSettle();
          expect(server.posts.single.body['countedCashAmount'], 36650.0);
          expect(server.posts.single.body['counts'], [
            {
              'tenderType': 'CASH',
              'amount': 36650.0,
              'denominations': [
                {'value': 10000, 'quantity': 3},
                {'value': 5000, 'quantity': 1},
                {'value': 500, 'quantity': 3},
                {'value': 50, 'quantity': 3},
              ],
            },
          ]);
          expect(t.takeException(), isNull);
        });
      }
    }

    testWidgets('nothing counted is not an empty drawer; a typed 0 is', (t) async {
      final server = _Server(_new(byNote: true))
        ..reply = (_) => _new(status: 'CLOSED', more: {'countedCashAmount': 0});
      await _open(t, server);
      await _tapRow(t, 'Close session');
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      expect(server.posts, isEmpty);
      await t.enterText(find.byKey(const ValueKey('count-10000')), '0');
      await t.tap(find.text('Close session').last);
      await t.pumpAndSettle();
      expect(server.posts.single.body['counts'], [
        {'tenderType': 'CASH', 'amount': 0.0},
      ]);
    });

    testWidgets('the setting is read again before the count', (t) async {
      final server = _Server(_new());
      await _open(t, server);
      server.session = _new(byNote: true);
      await _tapRow(t, 'Close session');
      expect(find.byKey(const ValueKey('count-10000')), findsOneWidget);
    });
  });

  group('reconcile', () {
    final z = {
      'sessionUid': 'S1',
      'expectedCashAmount': 6000,
      'countedCashAmount': 1000,
      'varianceAmount': -5000,
    };

    testWidgets('a large difference needs a reason before anything is sent',
        (t) async {
      final server = _Server(_new(
          status: 'CLOSED',
          more: {'varianceAmount': -5000, 'needsVarianceReason': true}))
        ..reply = (_) => z;
      await _open(t, server, perms: _supervisor, userId: '8');
      await _tapRow(t, 'Reconcile (Z-read)');
      expect(find.text('Cash difference: TZS -5,000.00'), findsOneWidget);
      expect(find.text('Reason for the difference (required)'), findsOneWidget);
      await t.tap(find.text('Reconcile'));
      await t.pumpAndSettle();
      expect(server.posts, isEmpty);
      expect(find.text(L10n.en.sessionVarianceReasonMissing), findsOneWidget);
      await t.enterText(_field(0), 'Wrong change given');
      await t.tap(find.text('Reconcile'));
      await t.pumpAndSettle();
      expect(server.posts.single.body,
          {'notes': null, 'varianceReason': 'Wrong change given'});
      expect(find.text('Z-read'), findsOneWidget);
    });

    testWidgets('an older server gets no reason field and the old request',
        (t) async {
      final server = _Server(_old(status: 'CLOSED'))..reply = (_) => z;
      await _open(t, server, perms: _supervisor);
      await _tapRow(t, 'Reconcile (Z-read)');
      expect(find.byType(TextField), findsNothing);
      await t.tap(find.text('Reconcile'));
      await t.pumpAndSettle();
      expect(server.posts.single.body, {'notes': null});
    });

    testWidgets('a cashier refused their own shift is told who can do it',
        (t) async {
      final server = _Server(_new(status: 'CLOSED'))
        ..failures.addAll([
          _http(403, 'Refused.'),
          _http(409, 'You cannot reconcile your own shift. Ask another person.'),
        ]);
      await _open(t, server, perms: _supervisor);
      await _tapRow(t, 'Reconcile (Z-read)');
      await t.tap(find.text('Reconcile'));
      await t.pumpAndSettle();
      expect(find.text(L10n.en.sessionOwnShiftRefused), findsOneWidget);
      // The server's own sentence is shown as it is.
      await t.tap(find.text('Reconcile'));
      await t.pumpAndSettle();
      expect(find.text('You cannot reconcile your own shift. Ask another person.'),
          findsOneWidget);
      expect(find.text(L10n.en.sessionOwnShiftRefused), findsNothing);
    });
  });

  group('X/Z text', () {
    const ctx = ReportContext(
        companyName: 'Test Co',
        branchName: 'HQ',
        cashierName: 'Neema',
        sessionNumber: 'POS-0007',
        currency: 'TZS');
    final json = {
      'sessionUid': 'S1',
      'openingFloatAmount': 20000,
      'totalSalesAmount': 112000,
      'cashTenderAmount': 100000,
      'totalPayoutsNetAmount': 53000,
      'expectedCashAmount': 77000,
      'countedCashAmount': 76500,
      'varianceAmount': -500,
      'topUpTotal': 10000,
      'safeDropTotal': 50000,
      'invoiceCount': '4',
      'payoutSubtotals': [
        {'payoutType': 'PAID_OUT', 'amount': 3000, 'count': '1'},
        {'payoutType': 'SAFE_DROP', 'amount': 50000, 'count': '2'},
      ],
      'counts': [
        {'tenderType': 'CASH', 'amount': 76500, 'systemAmount': 77000},
        {'tenderType': 'MOBILE_MONEY', 'amount': 12500, 'systemAmount': 12000},
        {'tenderType': 'VOUCHER', 'amount': 1, 'systemAmount': 1},
      ],
    };
    String squash(String s) =>
        s.split('\n').map((l) => l.trim().replaceAll(RegExp(' +'), ' ')).join('\n');

    test('float added, payouts and safe drops each print once, and add up', () {
      final z = ZRead.fromJson(json);
      expect(z.otherPayoutsAmount, 3000);
      expect(
          z.openingFloatAmount + z.topUpTotal + z.cashTenderAmount -
              z.otherPayoutsAmount - z.safeDropTotal,
          z.expectedCashAmount);
      final text = squash(buildZReadText(z: z, ctx: ctx, width: kCols80mm));
      expect(
          text,
          contains('Float added +10,000.00\n'
              'Cash sales 100,000.00\n'
              'Payouts -3,000.00\n'
              'Paid out (1) -3,000.00\n'
              'Safe drops -50,000.00\n'));
      expect('50,000.00'.allMatches(text).length, 1);
      expect(
          text,
          contains('COUNTED AND SYSTEM\n'
              'Cash\nCounted 76,500.00\nSystem 77,000.00\nDifference -500.00\n'
              'Mobile\nCounted 12,500.00\nSystem 12,000.00\nDifference 500.00\n'));
      expect(squash(buildXReadText(x: XRead.fromJson(json), ctx: ctx, width: kCols80mm)),
          contains('Safe drops -50,000.00\n'));
    });

    test('a blind X-read prints the count and no system figure', () {
      final text = squash(buildXReadText(
          x: XRead.fromJson({...json, 'expectedCashAmount': null}),
          ctx: ctx,
          width: kCols80mm));
      expect(text, contains('Mobile\nCounted 12,500.00\n'));
      expect(text, isNot(contains('System')));
      expect(text, isNot(contains('77,000.00')));
    });

    test('tips and deposits in the drawer have their own line (ADR-0085)', () {
      final more = Map<String, dynamic>.from(json)
        ..['expectedCashAmount'] = (json['expectedCashAmount'] as num) + 4000
        ..['tips'] = [
          {'tenderType': 'CASH', 'amount': 1000},
          {'tenderType': 'CARD', 'amount': 500},
        ];
      expect(ZRead.fromJson(json).tipsTotal, 0);
      expect(ZRead.fromJson(json).depositCashTaken, 0);
      expect(ZRead.fromJson(more).cashTips, 1000);
      expect(ZRead.fromJson(more).depositCashTaken, 3000);
      final text = squash(buildZReadText(z: ZRead.fromJson(more), ctx: ctx, width: kCols80mm));
      expect(text, contains('Tips (cash) +1,000.00\nBooking deposits (cash) +3,000.00'));
      expect(text, contains('Tips (not in sales) 1,500.00\n'));
      expect(XRead.fromJson({...more, 'expectedCashAmount': null}).depositCashTaken, 0,
          reason: 'withheld');
      for (final lang in ['en', 'sw']) {
        for (final width in [kCols58mm, kCols80mm]) {
          final report = buildZReadText(
              z: ZRead.fromJson(more), ctx: ctx, width: width, strings: L10n.of(lang));
          for (final line in report.split('\n')) {
            expect(line.length, lessThanOrEqualTo(width), reason: '$lang "$line"');
          }
        }
      }
    });

    test('an older server prints as before', () {
      final old = Map<String, dynamic>.from(json)
        ..remove('topUpTotal')
        ..remove('safeDropTotal')
        ..remove('counts')
        ..['payoutSubtotals'] = [
          {'payoutType': 'PAID_OUT', 'amount': 53000, 'count': '1'}
        ];
      final text = squash(buildZReadText(z: ZRead.fromJson(old), ctx: ctx, width: kCols80mm));
      expect(text, contains('Cash sales 100,000.00\nPayouts -53,000.00\nPaid out (1) -53,000.00\n'));
      for (final word in ['Float added', 'Safe drops', 'COUNTED AND SYSTEM']) {
        expect(text, isNot(contains(word)));
      }
    });

    test('fits both papers in both languages', () {
      for (final lang in ['en', 'sw']) {
        for (final width in [kCols58mm, kCols80mm]) {
          for (final text in [
            buildZReadText(
                z: ZRead.fromJson(json), ctx: ctx, width: width, strings: L10n.of(lang)),
            buildXReadText(
                x: XRead.fromJson(json), ctx: ctx, width: width, strings: L10n.of(lang)),
          ]) {
            for (final line in text.split('\n')) {
              expect(line.length, lessThanOrEqualTo(width), reason: '$lang "$line"');
            }
          }
        }
      }
    });
  });
}
