// ERP ADR-0085 D: the restaurant on the main till without internet — the desk,
// its sealed queue and what goes to the server. The samples file is shared with
// the server's tests.
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_models.dart';
import 'package:pos_app/offline/offline_queue.dart';
import 'package:pos_app/offline/offline_restaurant.dart';
import 'package:pos_app/offline/offline_restaurant_service.dart';
import 'package:pos_app/offline/offline_sale.dart';

import 'support/offline_fixtures.dart';
import 'support/restaurant_offline_fixtures.dart';

Matcher refusal(String text) =>
    throwsA(isA<ApiException>().having((e) => e.message, 'message', text));

/// Holds what the till sends against a sample: every value the sample carries is
/// sent, with the same type and — where it is not a placeholder — the same
/// value, and nothing is sent that the sample does not know.
void expectLikeSample(dynamic mine, dynamic sample, [String at = '']) {
  const placeholders = {
    'tillUid', 'clientKey', 'orderUid', 'offlineNumber', 'tableUid', 'openedAt', 'waiterUid', //
    'billedAt', 'uid', 'addedAt', 'sentAt', 'sentByUid', 'idempotencyKey', 'soldAt', 'sessionUid',
    'rungByUid', 'waiterUnconfirmed', 'guestCount',
  };
  if (sample is Map) {
    expect(mine, isA<Map>(), reason: at);
    for (final k in (mine as Map).keys) {
      expect(sample.containsKey(k), isTrue, reason: '$at.$k is not in the contract');
    }
    for (final e in sample.entries) {
      if (e.value == null) continue;
      if (e.key == 'waiterUnconfirmed' || e.key == 'guestCount') continue;
      expect(mine.containsKey(e.key), isTrue, reason: '$at.${e.key} is missing');
      if (placeholders.contains(e.key)) {
        expect(mine[e.key], isA<String>(), reason: '$at.${e.key}');
      } else {
        expectLikeSample(mine[e.key], e.value, '$at.${e.key}');
      }
    }
  } else if (sample is List) {
    expect(mine, hasLength(sample.length), reason: at);
    for (var i = 0; i < sample.length; i++) {
      expectLikeSample((mine as List)[i], sample[i], '$at[$i]');
    }
  } else {
    expect(mine, sample, reason: at);
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  group('the samples (D-6)', () {
    test('an order opened, sent, billed and paid offline', () async {
      final sample = offlineSample('newOrderSentBilledPaidOffline');
      final totals = sample['totals'] as Map;
      final b = await DeskBench().start();
      final order = await b.desk.open(
          tableUid: 'T1', guestCount: 2, waiterUid: 'U9', waiterName: 'Baraka', waiterUnconfirmed: true);
      expect(order.orderNumber, matches(RegExp(r'^R-[A-Z0-9]{2}-000001$')));
      await b.add(order.uid, '101');
      await b.add(order.uid, '102');
      await b.desk.send(order.uid);

      final price = b.desk.price(order.uid);
      expect(price.food, totals['foodGross']);
      expect(price.charge, totals['serviceChargeAmount']);
      final bill = await b.desk.bill(order.uid);
      expect(bill.grossTotal, totals['gross']);
      expect(bill.netTotal, totals['net']);
      expect(bill.vatTotal, totals['vat']);
      expect(bill.charges!.serviceAmount, totals['serviceChargeAmount']);

      final tendered = [cash((totals['tendered'] as num).toDouble())];
      final sale = await b.desk.pay(order.uid,
          tendered: tendered,
          tips: const [TipEntry(tenderType: TenderType.cash, amount: 2000)]);
      expect(sale.grossTotal, totals['gross']);
      final receipt = offlineReceipt(sale, tendered: tendered, minorUnits: 0);
      expect(receipt.invoice.netTotalAmount, totals['net']);
      expect(receipt.invoice.vatTotalAmount, totals['vat']);
      expect(receipt.invoice.grossTotalAmount, totals['gross']);
      expect(receipt.payments.single.changeAmount, totals['change']);
      expect(receipt.lines.last.netAmount, totals['serviceChargeNet']);
      expect(receipt.lines.last.vatAmount, totals['serviceChargeVat']);
      expect(receipt.invoice.soldOffline, isTrue);

      final sent = b.wire();
      final want = jsonDecode(jsonEncode(sample['request'])) as Map;
      // The till sends the cash it kept, not the note it was handed (ADR-0068).
      want['sales'][0]['tenders'][0]['amount'] = totals['gross'];
      expectLikeSample(sent, want);
      final o = sent['restaurantOrders'][0] as Map;
      expect(o['waiterUnconfirmed'], isTrue);
      expect(o['clientKey'], startsWith('${o['offlineNumber']}|'));
      expect((o['clientKey'] as String).length, lessThanOrEqualTo(64));
      expect(sent['sales'][0]['restaurant']['clientKey'], o['clientKey']);
      expect([for (final l in sent['sales'][0]['restaurant']['lines']) l['uid']],
          [for (final l in o['lines']) l['uid']]);
      for (final l in o['lines'] as List) {
        expect(l['uid'], matches(RegExp(r'^[0-9A-Z]{26}$')));
      }

      final applied = await b.queue.applyAnswer(b.queue.nextBatch(branchUid: 'BR1')!,
          SyncAnswer.fromJson((await FloorServer.takeAll(sent)).cast<String, dynamic>()));
      expect(applied.posted, hasLength(1));
      expect(b.queue.snapshot.orders, isEmpty);
      expect(b.queue.snapshot.sales, isEmpty);
    });

    test('items added to an order from before, paid with cash and mobile money', () async {
      final sample = offlineSample('linesAddedToServerOrderPaidOffline');
      final totals = sample['totals'] as Map;
      final b = await DeskBench().start();
      await b.add('O1', '102', quantity: 2);
      await b.desk.send('O1');
      final bill = await b.desk.bill('O1');
      expect(bill.grossTotal, totals['gross']);
      expect(bill.netTotal, totals['net']);
      expect(bill.vatTotal, totals['vat']);
      expect(bill.orderNumber, 'ORD-0002', reason: 'an order from before keeps its number');
      await b.desk.pay('O1', tendered: const [
        OfflineTender(type: TenderType.cash, amount: 20000),
        OfflineTender(type: TenderType.mobileMoney, amount: 11152, reference: 'MM-000123'),
      ]);
      final sent = b.wire();
      final want = jsonDecode(jsonEncode(sample['request'])) as Map;
      // This order had a round before; the server numbers them again anyway.
      want['restaurantOrders'][0]['lines'][0]['round'] = 2;
      expectLikeSample(sent, want);
      expect(sent['restaurantOrders'][0]['orderUid'], 'O1');
      expect(sent['sales'][0]['restaurant']['orderUid'], 'O1');
      expect(sent['sales'][0]['restaurant']['lines'][0], {'uid': 'L10', 'quantity': 1});
    });
  });

  group('the saved floor (D-1)', () {
    test('survives a restart, sealed, and shows the orders of before', () async {
      final b = await DeskBench().start();
      final raw = await b.floorStore.read('floor');
      expect(utf8.decode(raw!, allowMalformed: true), isNot(contains('Baraka')));
      b.server.down = true;
      await b.restart();
      expect(b.desk.tables().map((t) => t.name), ['Table 1', 'Table 2']);
      expect(b.desk.liveOrders().single.orderNumber, 'ORD-0002');
      expect(b.desk.settings!.serviceChargePercent, 10);
      expect(b.desk.stations(), hasLength(2));
    });

    test('a refresh that fails keeps the last floor', () async {
      final b = await DeskBench().start();
      b.server.down = true;
      expect(await b.floor.refresh(b.server, branchUid: 'BR1', now: b.now), isFalse);
      expect(b.desk.liveOrders(), hasLength(1));
    });

    test('nothing saved: says so instead of an empty restaurant', () async {
      final b = await DeskBench().start(withFloor: false);
      expect(b.desk.tables, refusal(L10n.ui.restOffNoFloor));
      expect(b.desk.liveOrders, refusal(L10n.ui.restOffNoFloor));
    });

    test('an online answer reaches the saved floor at once; a paid one leaves', () async {
      final b = await DeskBench().start();
      await b.floor.noteOrder(serverOrder(more: {'customerName': 'Neema'}), branchUid: 'BR1');
      await b.restart();
      expect(b.desk.get('O1').customerName, 'Neema');
      await b.floor.noteOrder(serverOrder(more: {'status': 'PAID'}), branchUid: 'BR1');
      expect(b.desk.liveOrders(), isEmpty);
      expect(() => b.desk.get('O1'), refusal(L10n.ui.restOffOrderNotHere));
    });
  });

  group('restart (one write)', () {
    test('mid-order: every item is there once', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101');
      await b.add(o.uid, '101');
      await b.add('O1', '102');
      await b.restart();
      expect(b.desk.get(o.uid).activeLines.single.quantity, 2);
      expect(b.desk.get('O1').activeLines, hasLength(2));
      expect(b.desk.liveOrders(), hasLength(2), reason: 'the server order is not listed twice');
      // A new order after the restart takes the next number.
      final next = await b.desk.open();
      expect(next.orderNumber, endsWith('000003'));
    });

    test('mid-payment: a write that fails leaves the order open and unpaid', () async {
      final store = _BreakingStore();
      final b = await DeskBench(queueStore: store).start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '102');
      store.broken = true;
      await expectLater(b.desk.pay(o.uid, tendered: [cash(7788)]), throwsA(anything));
      store.broken = false;
      await b.restart();
      expect(b.queue.snapshot.sales, isEmpty);
      expect(b.desk.get(o.uid).status, OrderStatus.open);
      await b.desk.pay(o.uid, tendered: [cash(7788)]);
      await b.restart();
      expect(b.queue.snapshot.sales, hasLength(1));
      expect(b.queue.snapshot.orders.single.paid, isTrue);
    });

    test('a paid order cannot be paid or opened again', () async {
      final b = await DeskBench().start();
      await b.desk.pay('O1', tendered: [cash(15576)]);
      expect(b.desk.liveOrders(), isEmpty);
      expect(b.desk.tables().last.state, TableState.free);
      await expectLater(b.desk.pay('O1', tendered: [cash(15576)]), refusal(L10n.ui.restOffAlreadyPaid));
      await expectLater(b.add('O1', '101'), refusal(L10n.ui.restOffAlreadyPaid));
      await b.restart();
      expect(() => b.desk.get('O1'), refusal(L10n.ui.restOffAlreadyPaid));
      expect(b.desk.paidHere().single.paidTotal, 15576);
      expect(b.queue.snapshot.sales, hasLength(1));
    });

    test('a payment that got no answer online is recorded under the same key', () async {
      final b = await DeskBench().start();
      await b.queue.rememberPaymentKey('O1', 'KEY-ONLINE');
      await b.restart();
      final sale = await b.desk.pay('O1', tendered: [cash(15576)]);
      expect(sale.idempotencyKey, 'KEY-ONLINE');
      expect(b.queue.snapshot.paymentKeys, isEmpty);
      final other = await b.desk.open();
      await b.add(other.uid, '102');
      expect((await b.desk.pay(other.uid, tendered: [cash(7080)])).idempotencyKey,
          isNot('KEY-ONLINE'));
    });
  });

  group('sending (D-2)', () {
    test('food to the kitchen, drinks to the bar, each item on one slip', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101', options: ['O-HOT', 'O-SAUCE']);
      await b.add(o.uid, '102');
      final first = await b.desk.send(o.uid);
      expect({for (final s in first.slips) s.stationName: s.lines.map((l) => l.productName).toList()}, {
        'Kitchen': ['Pilau', 'Extra sauce'],
        'Bar': ['Juice'],
      });
      expect(first.slips.first.lines.first.note, 'Hot');
      expect(first.slips.first.lines.last.addOn, isTrue);
      await expectLater(b.desk.send(o.uid), refusal(L10n.ui.restRegNothingSent));
      await b.add(o.uid, '102');
      final second = await b.desk.send(o.uid);
      expect(second.slips.single.stationName, 'Bar');
      expect(second.slips.single.round, 2);
      final again = b.desk.slips(o.uid);
      expect(again.single.reprint, isTrue);
      expect(again.single.lineUids, second.slips.single.lineUids,
          reason: 'the same ids, so this till never prints it twice by itself');
    });

    test('held items wait until they are fired', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open();
      await b.desk.addItem(o.uid, productId: '101', unitId: '11', course: 2, held: true);
      await expectLater(b.desk.send(o.uid), refusal(L10n.ui.restRegNothingSent));
      final fired = await b.desk.send(o.uid, fire: true, course: 2);
      expect(fired.slips.single.stationName, 'Kitchen');
      expect(b.wire()['restaurantOrders'][0]['lines'][0]['held'], isFalse);
    });

  });

  group('items keyed in online, cut off before Send', () {
    Future<DeskBench> cut(List<Map<String, dynamic>> unsent) async {
      final b = await DeskBench().start();
      await b.floor.noteOrder(orderWithUnsent(unsent), branchUid: 'BR1');
      return b;
    }

    test('go to their stations under the server uid, also after a restart', () async {
      final b = await cut([
        unsentLine('L11', '101', 'Pilau', quantity: 2, more: {'note': 'Hot'}),
        unsentLine('L12', '103', 'Extra sauce', quantity: 2, more: {'parentLineUid': 'L11'}),
        unsentLine('L13', '102', 'Juice'),
      ]);
      await b.restart();
      final res = await b.desk.send('O1', waiterUid: 'U9', waiterName: 'Baraka');
      expect({for (final s in res.slips) s.stationName: s.lineUids}, {
        'Kitchen': ['L11', 'L12'],
        'Bar': ['L13'],
      });
      expect(res.slips.first.round, 2);
      expect(res.slips.first.lines.first.note, 'Hot');
      expect(res.slips.first.lines.last.addOn, isTrue);
      expect(res.order.lines, hasLength(4), reason: 'each item is there once');
      expect(res.order.pendingLineCount, 0);

      await b.restart();
      await expectLater(b.desk.send('O1'), refusal(L10n.ui.restRegNothingSent));
      final lines = b.wire()['restaurantOrders'][0]['lines'] as List;
      expect([for (final l in lines) l['uid']], ['L11', 'L12', 'L13'],
          reason: 'only what was sent here goes, not the item sent before');
      for (final l in lines) {
        expect(l['sentAt'], b.now.toIso8601String());
        expect(l['round'], 2);
        expect(l['sentByUid'], 'U9');
      }
      expect(lines[0]['productId'], '101');
      expect(lines[0]['unitId'], '11');
      expect(lines[0]['quantity'], 2);
      expect(lines[1]['parentUid'], 'L11');
    });

    test('with items added here: one round, one slip per station', () async {
      final b = await cut([unsentLine('L13', '102', 'Juice')]);
      await b.add('O1', '102');
      expect(b.desk.get('O1').lines, hasLength(3), reason: 'the server line does not grow');
      final res = await b.desk.send('O1');
      expect(res.slips.single.lineUids, hasLength(2));
      expect(res.slips.single.lineUids.first, 'L13');
    });

    test('are on the bill and count once, sent or not', () async {
      final b = await cut([unsentLine('L13', '102', 'Juice')]);
      // 14,160 + 7,080 of food and 10% charge.
      expect(b.desk.price('O1').total, 23364);
      await b.desk.send('O1');
      expect(b.desk.price('O1').total, 23364);
      expect((await b.desk.bill('O1')).grossTotal, 23364);
      final sale = await b.desk.pay('O1', tendered: [cash(23364)]);
      expect(sale.restaurant!.lines, [(uid: 'L10', quantity: 1.0), (uid: 'L13', quantity: 1.0)]);
      expect(sale.lines.map((l) => l.quantity), [1, 1]);
    });

    test('may not be changed here, before or after Send', () async {
      final b = await cut([unsentLine('L13', '102', 'Juice')]);
      final later = refusal('This item can be changed when the internet is back.');
      await expectLater(b.desk.changeItem('O1', 'L13', quantity: 2), later);
      await expectLater(b.desk.removeItem('O1', 'L13'), later);
      await b.desk.send('O1');
      await expectLater(b.desk.changeItem('O1', 'L13', quantity: 2), later);
      await expectLater(b.desk.removeItem('O1', 'L13'), later);
    });

    test('held ones wait until staff release them', () async {
      final b = await cut([
        unsentLine('L13', '102', 'Juice'),
        unsentLine('L14', '101', 'Pilau', more: {'held': true, 'course': 2}),
      ]);
      final res = await b.desk.send('O1');
      expect(res.slips.single.lineUids, ['L13']);
      expect([for (final l in b.wire()['restaurantOrders'][0]['lines']) l['uid']], ['L13']);
      await expectLater(b.desk.send('O1'), refusal(L10n.ui.restRegNothingSent));
      final fired = await b.desk.send('O1', fire: true, course: 2);
      expect(fired.slips.single.lineUids, ['L14']);
      expect(fired.slips.single.round, 3);
      final line = (b.wire()['restaurantOrders'][0]['lines'] as List)
          .firstWhere((l) => l['uid'] == 'L14');
      expect(line['held'], isFalse);
    });

    test('are not counted twice against the sold-out list', () async {
      final b = await DeskBench().start(withFloor: false);
      b.server.answers['/restaurant/orders'] = [
        orderWithUnsent([unsentLine('L13', '102', 'Juice')])
      ];
      b.server.answers['/restaurant/sold-out'] = [
        {'productUid': 'P102', 'productId': '102', 'productName': 'Juice', 'limitQty': 2, 'remaining': 1},
      ];
      await b.floor.refresh(b.server, branchUid: 'BR1', now: b.now);
      await b.desk.send('O1');
      expect(b.desk.soldOut().single.remaining, 1);
    });

    test('a sync whose answer was lost, then Send: the time still reaches the server', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101');
      final uid = b.desk.get(o.uid).lines.single.uid;
      expect(b.wire()['restaurantOrders'][0]['lines'][0].containsKey('sentAt'), isFalse);
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.markOffered(sent);
      await b.restart(); // no answer; the line dropped again
      final res = await b.desk.send(o.uid);
      expect(res.slips.single.lineUids, [uid]);
      final again = b.wire()['restaurantOrders'][0]['lines'] as List;
      expect(again.single['uid'], uid);
      expect(again.single['sentAt'], isNotNull);
    });

    test('Send while the answer of a sync was on its way: still goes to the server', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101');
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.markOffered(sent);
      await b.desk.send(o.uid);
      await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(await FloorServer.takeAll(
              (jsonDecode(jsonEncode(sent.toWire())) as Map).cast<String, dynamic>())));
      final again = b.wire()['restaurantOrders'][0];
      expect(again['orderUid'], 'SRV-O1');
      expect(again['lines'].single['sentAt'], isNotNull);
      final all = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.applyAnswer(
          all,
          SyncAnswer.fromJson(await FloorServer.takeAll(
              (jsonDecode(jsonEncode(all.toWire())) as Map).cast<String, dynamic>())));
      expect(b.queue.snapshot.orders, isEmpty);
    });
  });

  group('an item added online whose answer never came', () {
    late DeskBench b;
    late LineServer server;
    var offline = false;
    OfflineAwareRestaurantService svc() => OfflineAwareRestaurantService(b.server,
        desk: b.desk,
        isOffline: () => offline,
        keepsFloorFor: () => offline ? null : 'BR1',
        waiterName: (_) async => '');
    Future<RestaurantOrder> tap(String id, {List<String> options = const []}) =>
        svc().addItem('O1', productId: id, unitId: '11', optionUids: options);
    final noAnswer = throwsA(isA<ApiException>().having((e) => e.isAmbiguous, 'no answer', isTrue));

    Future<void> setUpWith({required bool keepsUids}) async {
      offline = false;
      b = await DeskBench().start();
      server = LineServer(b.server, keepsUids: keepsUids);
      // The till has added an item here before, and knows this server.
      await tap('103');
      server.lines.removeLast();
      await b.floor.noteOrder(server.order, branchUid: 'BR1');
      expect(b.queue.snapshot.adds, isEmpty);
      expect(b.queue.snapshot.keepsLineUids, keepsUids);
    }

    Future<void> goOffline() async {
      await b.desk.takeUpUnanswered();
      offline = true;
    }

    Future<void> sync() async {
      final batch = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.markOffered(batch);
      await b.queue.applyAnswer(
          batch, SyncAnswer.fromJson(await b.server.onSync(b.wire())));
      offline = false;
    }

    test('the same tap again is the same item, and a later tap a new one', () async {
      await setUpWith(keepsUids: true);
      server.loseAnswer = true;
      await expectLater(tap('102'), noAnswer);
      final kept = b.queue.snapshot.adds.single.uid;
      await b.restart();
      server.loseAnswer = false;
      final o = await tap('102');
      expect(server.of('102'), [(kept, 'PENDING', 1)]);
      expect(o.lines, hasLength(2));
      expect(b.queue.snapshot.adds, isEmpty);
      await tap('102');
      expect(server.of('102'), hasLength(2));
    });

    test('another item in between is not taken for the retry', () async {
      await setUpWith(keepsUids: true);
      server.loseRequest = true;
      await expectLater(tap('102'), noAnswer);
      server.loseRequest = false;
      await tap('101');
      expect(server.of('102'), isEmpty);
      await tap('102');
      expect(server.of('102'), hasLength(1));
    });

    for (final arrived in [true, false]) {
      test('offline: on the order once, sent, billed, paid and synced '
          '(${arrived ? 'the server had it' : 'it never arrived'})', () async {
        await setUpWith(keepsUids: true);
        server
          ..loseAnswer = arrived
          ..loseRequest = !arrived;
        await expectLater(tap('102'), noAnswer);
        final uid = b.queue.snapshot.adds.single.uid;
        await b.restart(); // the till stops before anything else
        await goOffline();
        await b.restart();
        expect(b.queue.snapshot.adds, isEmpty);
        expect((await svc().listLiveOrders()).single.lines, hasLength(2));
        expect((await svc().get('O1')).pendingLineCount, 1);
        await expectLater(svc().removeItem('O1', uid), refusal(L10n.ui.restOffItemLater));

        final sent = await svc().send('O1');
        expect(sent.slips.single.lineUids, [uid]);
        expect((await svc().bill('O1', currency: 'TZS')).grossTotal, 23364);
        final sale = await b.desk.pay('O1', tendered: [cash(23364)]);
        expect(sale.restaurant!.lines, contains((uid: uid, quantity: 1.0)));
        await b.restart();
        await sync();
        expect(server.of('102'), [(uid, 'SENT', 1)]);
        expect(b.queue.snapshot.orders, isEmpty);
        expect(b.queue.snapshot.sales, isEmpty);
      });
    }

    test('nothing done with it offline: still one line afterwards', () async {
      await setUpWith(keepsUids: true);
      server.loseRequest = true;
      await expectLater(tap('102'), noAnswer);
      await goOffline();
      await sync();
      expect(server.of('102'), hasLength(1));
      expect(server.of('102').single.$2, 'PENDING');
    });

    test('add-ons keep their uids too', () async {
      await setUpWith(keepsUids: true);
      server.loseAnswer = true;
      await expectLater(tap('101', options: ['O-HOT', 'O-SAUCE']), noAnswer);
      final body = b.server.calls.last.body;
      expect((body['addOnUids'] as Map).keys, ['O-SAUCE']);
      await goOffline();
      final slip = (await svc().send('O1')).slips.single;
      expect(slip.lines.map((l) => l.productName), ['Pilau', 'Extra sauce']);
      expect(slip.lines.first.note, 'Hot');
      expect(slip.lineUids, [body['uid'], body['addOnUids']['O-SAUCE']]);
      await sync();
      expect(server.of('103'), hasLength(1));
      expect(server.of('101'), hasLength(2), reason: 'the one of before and this one');
    });

    test('an older server makes its own uid: not put on the order offline', () async {
      await setUpWith(keepsUids: false);
      server.loseAnswer = true;
      await expectLater(tap('102'), noAnswer);
      await goOffline();
      expect((await svc().get('O1')).lines, hasLength(1));
      expect(b.queue.snapshot.adds, isEmpty);
      expect(b.queue.snapshot.orders, isEmpty);
    });

    test('an older server that answers: the item is there under the server uid', () async {
      await setUpWith(keepsUids: false);
      final o = await tap('102');
      expect(o.lines.last.uid, startsWith('SRV-'));
      await goOffline();
      final sent = await svc().send('O1');
      expect(sent.slips.single.lineUids, [o.lines.last.uid]);
      expect(sent.order.lines, hasLength(2));
    });

    test('the server shows the order without it: gone, but a retry keeps its uid', () async {
      await setUpWith(keepsUids: true);
      server.loseRequest = true;
      await expectLater(tap('102'), noAnswer);
      final uid = b.queue.snapshot.adds.single.uid;
      final asked = b.desk.openAdds;
      await b.floor.refresh(b.server, branchUid: 'BR1', now: b.now);
      await b.desk.settleAdds(asked);
      expect(b.queue.snapshot.adds.single.settled, isTrue);
      server.loseRequest = false;
      await tap('102');
      expect(server.of('102').single.$1, uid);
      expect(b.queue.snapshot.adds, isEmpty);
    });

    test('the server shows it on the order: the next tap is a new one', () async {
      await setUpWith(keepsUids: true);
      server.loseAnswer = true;
      await expectLater(tap('102'), noAnswer);
      server.loseAnswer = false;
      final asked = b.desk.openAdds;
      await b.floor.refresh(b.server, branchUid: 'BR1', now: b.now);
      await b.desk.settleAdds(asked);
      expect(b.queue.snapshot.adds, isEmpty);
      await tap('102');
      expect(server.of('102'), hasLength(2));
    });

    test('a refusal is an answer: nothing is kept', () async {
      await setUpWith(keepsUids: true);
      b.server.onPost = (_, _) => ApiException(statusCode: 409, message: 'Sold out.');
      await expectLater(tap('102'), refusal('Sold out.'));
      expect(b.queue.snapshot.adds, isEmpty);
    });

    test('a device that is not the main till sends no uid', () async {
      await setUpWith(keepsUids: true);
      final other = OfflineAwareRestaurantService(b.server,
          desk: b.desk,
          isOffline: () => false,
          keepsFloorFor: () => null,
          waiterName: (_) async => '');
      await other.addItem('O1', productId: '102', unitId: '11');
      expect(b.server.calls.last.body.keys, ['productId', 'unitId']);
    });
  });

  group('refused (D-2)', () {
    late DeskBench b;
    late OfflineAwareRestaurantService svc;
    setUp(() async {
      b = await DeskBench().start();
      svc = OfflineAwareRestaurantService(b.server,
          desk: b.desk,
          isOffline: () => true,
          keepsFloorFor: () => null,
          waiterName: (_) async => 'Baraka');
      b.server.calls.clear();
    });
    tearDown(() => expect(b.server.calls, isEmpty, reason: 'nothing goes to the server'));

    test('what needs a manager', () async {
      final m = refusal('This needs a manager and the internet.');
      await expectLater(svc.voidItem('O1', 'L10', reason: 'x'), m);
      await expectLater(svc.cancel('O1'), m);
      await expectLater(svc.removeServiceCharge('O1', reason: 'x'), m);
      await expectLater(svc.restoreServiceCharge('O1'), m);
      await expectLater(svc.quote('O1', currency: 'TZS', percent: 10), m);
      // Sent here: the same rule.
      final o = await svc.open();
      await b.add(o.uid, '101');
      final sent = await svc.send(o.uid);
      await expectLater(svc.removeItem(o.uid, sent.order.lines.single.uid), m);
    });

    test('an item from before the outage', () async {
      final m = refusal('This item can be changed when the internet is back.');
      await expectLater(svc.changeItem('O1', 'L10', quantity: 2), m);
      await expectLater(svc.removeItem('O1', 'L10'), m);
    });

    test('what is not possible, and what needs the internet', () async {
      final no = refusal('Not possible without internet.');
      await expectLater(svc.split('O1', {'L10': 1}), no);
      await expectLater(svc.merge('O1', 'O2'), no);
      await expectLater(svc.transfer('O1', toWaiterUid: 'U2'), no);
      await expectLater(svc.moveTo('O1', 'T1'), no);
      final net = refusal('This needs the internet.');
      await expectLater(svc.listDeliveries(), net);
      await expectLater(svc.listReservations(b.now), net);
      await expectLater(svc.tipBalances('S1'), net);
      await expectLater(svc.markSoldOut('P101', 0), net);
      await expectLater(svc.clearSoldOut('P101'), net);
    });

    test('an item without a saved price, the charge itself, an unknown choice', () async {
      await expectLater(b.add('O1', '104'), refusal(L10n.ui.offCtlNoSavedPrice('Unpriced soup')));
      await expectLater(b.add('O1', '900'), refusal(L10n.ui.restOffAddedByItself('Service charge')));
      await expectLater(b.add('O1', '101', options: ['O-GONE']), refusal(L10n.ui.restOffChoiceNotHere));
      expect(b.desk.get('O1').lines, hasLength(1));
    });

    test('24 hours unsent, no shift, a named customer, a held payment', () async {
      b.problem = L10n.ui.offCtlCapReached;
      await expectLater(b.desk.open(), refusal(L10n.ui.offCtlCapReached));
      await expectLater(b.add('O1', '101'), refusal(L10n.ui.offCtlCapReached));
      b.problem = null;
      b.hasShift = false;
      await expectLater(b.desk.pay('O1', tendered: [cash(15576)]),
          refusal(L10n.ui.offCtlOpenShiftFirst));
      b.hasShift = true;
      await b.floor.noteOrder(serverOrder(more: {'customerId': '55'}), branchUid: 'BR1');
      await expectLater(b.desk.bill('O1'), refusal(L10n.ui.offCtlWalkInOnly));
      await b.floor.noteOrder(serverOrder(more: {'offlinePaymentHeld': true}), branchUid: 'BR1');
      await expectLater(b.desk.pay('O1', tendered: [cash(15576)]),
          refusal('Payment for this order is waiting for a manager.'));
      expect(b.queue.snapshot.sales, isEmpty);
    });

    test('too little money, and mobile money without its reference', () async {
      await expectLater(b.desk.pay('O1', tendered: [cash(15575)]),
          refusal(L10n.ui.offCtlStillToPay('1.00')));
      await expectLater(
          b.desk.pay('O1', tendered: const [OfflineTender(type: TenderType.mobileMoney, amount: 15576)]),
          refusal(L10n.ui.offCtlEnterMobileRef));
      expect(b.queue.snapshot.sales, isEmpty);
      expect(b.desk.liveOrders().single.status, OrderStatus.open);
    });
  });

  test('a sold-out count goes down here, and only on the same day', () async {
    final b = await DeskBench().start(withFloor: false);
    b.server.answers['/restaurant/sold-out'] = [
      {'productUid': 'P101', 'productId': '101', 'productName': 'Pilau', 'limitQty': 2, 'remaining': 2},
      {'productUid': 'P102', 'productId': '102', 'productName': 'Juice', 'limitQty': 0, 'remaining': 0},
    ];
    await b.floor.refresh(b.server, branchUid: 'BR1', now: b.now);
    await expectLater(b.add('O1', '102'), refusal(L10n.ui.soldOutRefused('Juice')));
    await b.add('O1', '101');
    expect(b.desk.soldOut().first.remaining, 1);
    await expectLater(b.add('O1', '101', quantity: 2), refusal(L10n.ui.soldOutOnlyLeft('Pilau', '1')));
    await b.add('O1', '101');
    await expectLater(b.add('O1', '101'), refusal(L10n.ui.soldOutRefused('Pilau')));
    b.now = b.now.add(const Duration(days: 1));
    expect(b.desk.soldOut(), isEmpty);
    await b.add('O1', '102');
  });

  group('the answer (D-4, D-7)', () {
    Future<DeskBench> withOrders() async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101');
      await b.add('O1', '102');
      return b;
    }

    Map<String, dynamic> answer(SyncBatch sent, List<Map<String, dynamic>> orders,
            {List<Map<String, dynamic>> sales = const []}) =>
        {'sessions': const [], 'sales': sales, 'periodsRecorded': 0, 'restaurantOrders': orders};

    test('part of it: what was not answered goes again on the same key', () async {
      final b = await withOrders();
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      final keys = [for (final o in sent.orders) o.clientKey];
      await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            {'clientKey': keys.first, 'orderUid': 'SRV1', 'orderNumber': 'ORD-9', 'status': 'SAVED'}
          ])));
      await b.restart();
      expect([for (final o in b.queue.nextBatch(branchUid: 'BR1')!.orders) o.clientKey], [keys.last]);
    });

    test('order saved, sale not answered: the sale stays and names the server order', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101');
      final sale = await b.desk.pay(o.uid, tendered: [cash(15576)]);
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            {
              'clientKey': sent.orders.single.clientKey,
              'orderUid': 'SRV1',
              'orderNumber': 'ORD-9',
              'status': 'SAVED'
            }
          ])));
      final again = b.wire();
      expect(again.containsKey('restaurantOrders'), isFalse);
      expect(again['sales'][0]['idempotencyKey'], sale.idempotencyKey);
      expect(again['sales'][0]['restaurant']['orderUid'], 'SRV1');
    });

    test('refused: stays with its reason until dismissed, and is not sent again', () async {
      final b = await withOrders();
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            {
              'clientKey': sent.orders.first.clientKey,
              'status': 'REFUSED',
              'message': 'The table of this order was not found.'
            },
            {'clientKey': sent.orders.last.clientKey, 'orderUid': 'O1', 'status': 'SAVED'},
          ])));
      await b.restart();
      final left = b.queue.snapshot.orders.single;
      expect(left.refusal, 'The table of this order was not found.');
      expect(b.queue.snapshot.openOrders, isEmpty);
      expect(b.queue.nextBatch(branchUid: 'BR1'), isNull);
      await b.queue.dismissRefusedOrder(left.clientKey);
      await b.restart();
      expect(b.queue.snapshot.orders, isEmpty);
    });

    test('deferred: kept and sent again', () async {
      final b = await withOrders();
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      final applied = await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            for (final o in sent.orders)
              {'clientKey': o.clientKey, 'status': 'DEFERRED', 'message': 'Pay the subscription.'}
          ])));
      expect(applied.deferredKeys, hasLength(2));
      expect(b.queue.nextBatch(branchUid: 'BR1')!.orders, hasLength(2));
    });

    test('a follow-on order in the answer settles the paid one', () async {
      final b = await DeskBench().start();
      await b.desk.pay('O1', tendered: [cash(15576)]);
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      final applied = await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            {
              'clientKey': sent.orders.single.clientKey,
              'orderUid': 'O1',
              'status': 'SAVED',
              'followOnOrderUid': 'O-NEXT'
            }
          ], sales: [
            FloorServer.posted(sent.sales.single.toWire())
          ])));
      expect(applied.orders.single.result.followOnOrderUid, 'O-NEXT');
      expect(b.queue.snapshot.orders, isEmpty);
      expect(b.queue.snapshot.sales, isEmpty);
    });

    test('the shift was closed before the sync: held for a manager, nothing left behind', () async {
      final b = await DeskBench().start();
      await b.desk.pay('O1', tendered: [cash(15576)]);
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      final s = sent.sales.single;
      await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            {'clientKey': sent.orders.single.clientKey, 'orderUid': 'O1', 'status': 'SAVED'}
          ], sales: [
            {
              'offlineNumber': s.offlineNumber,
              'idempotencyKey': s.idempotencyKey,
              'status': 'HELD',
              'message': 'The shift was closed.'
            }
          ])));
      expect(b.queue.snapshot.held.single.message, 'The shift was closed.');
      expect(b.queue.snapshot.sales, isEmpty);
      expect(b.queue.snapshot.orders, isEmpty);
    });

    test('items added while the answer was on its way still go', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open(tableUid: 'T1');
      await b.add(o.uid, '101');
      final sent = b.queue.nextBatch(branchUid: 'BR1')!;
      await b.queue.markOffered(sent);
      await b.add(o.uid, '102'); // the line dropped again
      await b.queue.applyAnswer(
          sent,
          SyncAnswer.fromJson(answer(sent, [
            {'clientKey': o.uid, 'orderUid': 'SRV1', 'orderNumber': 'ORD-9', 'status': 'SAVED'}
          ])));
      expect(b.desk.get(o.uid).activeLines, hasLength(2), reason: 'still open on screen');
      final again = b.wire()['restaurantOrders'][0];
      expect(again['orderUid'], 'SRV1');
      expect(again['lines'], hasLength(2), reason: 'the server skips the one it has');
    });

    test('an item offered to the server may not change here any more', () async {
      final b = await DeskBench().start();
      final o = await b.desk.open();
      await b.add(o.uid, '101');
      final line = b.desk.get(o.uid).lines.single.uid;
      await b.desk.changeItem(o.uid, line, quantity: 3);
      await b.queue.markOffered(b.queue.nextBatch(branchUid: 'BR1')!);
      await expectLater(b.desk.changeItem(o.uid, line, quantity: 1), refusal(L10n.ui.restOffItemLater));
      await b.add(o.uid, '101');
      expect(b.desk.get(o.uid).lines, hasLength(2), reason: 'a new line, not a changed one');
    });
  });

  test('a shop till sends exactly what it always sent', () async {
    final q = OfflineQueue(MemoryBlobStore(), TestCipher());
    await q.load();
    await q.addSale(tillCode: 'T2', tillUid: 'TILL1', build: (n) => sampleSale(n));
    final wire = q.nextBatch(branchUid: 'BR1')!.toWire();
    expect(wire.keys, isNot(contains('restaurantOrders')));
    expect((wire['sales'] as List).single.keys, isNot(contains('restaurant')));
  });

  test('a till from an older server knows no main till', () {
    final j = till().toJson()..remove('restaurantOfflineMain');
    expect(PosTill.fromJson(j).restaurantOfflineMain, isNull);
    expect(PosTill.fromJson({...j, 'restaurantOfflineMain': true}).restaurantOfflineMain, isTrue);
  });

  test('no walk-in customer saved: the bill says so', () async {
    final b = await DeskBench().start();
    b.walkIn = null as Customer?;
    await expectLater(b.desk.bill('O1'), refusal(L10n.ui.offCtlNoWalkIn));
  });

  test('a takeaway carries no charge when only dine-in does', () async {
    final b = await DeskBench().start();
    final o = await b.desk.open();
    await b.add(o.uid, '101');
    expect(b.desk.price(o.uid).total, 14160);
    expect(o.takeaway, isTrue);
  });

  test('the refusal is shown like one of the server', () {
    expect(RestaurantOfflineRefusal('x').isNetwork, isFalse);
  });
}

class _BreakingStore extends MemoryBlobStore {
  bool broken = false;
  @override
  Future<void> write(String key, bytes) async {
    if (broken) throw StateError('disk full');
    return super.write(key, bytes);
  }
}
