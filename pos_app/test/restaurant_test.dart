import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/config/app_config.dart';
import 'package:pos_app/features/register/restaurant_register.dart';
import 'package:pos_app/features/restaurant/restaurant_printing.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/restaurant/slip_text.dart';
import 'package:pos_app/features/restaurant/station_print_agent.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/services/bt_printer_android.dart';
import 'package:pos_app/services/network_printer.dart';
import 'package:pos_app/services/receipt_printer.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Restaurant orders on the till (ERP ADR-0065): the server's JSON, the kitchen
/// and bar slips, the bill, and where each slip is sent.

PrepSlip _slip({
  bool isVoid = false,
  String station = 'Bar',
  String? host = '192.168.1.51',
  String uid = 'S2',
}) =>
    PrepSlip(
      isVoid: isVoid,
      stationUid: uid,
      stationName: station,
      printerHost: host,
      printerPort: 9100,
      orderNumber: 'ORD-0007',
      takeaway: false,
      tableName: 'T4',
      guestCount: 3,
      round: 2,
      reprint: false,
      byName: 'Asha Waiter',
      at: DateTime(2026, 10, 24, 12, 40),
      lines: [
        PrepSlipLine(productName: 'Pumpkin Spice Latte Iced Extra Large', quantity: 2, note: 'no sugar'),
        PrepSlipLine(productName: 'Mango smoothie', quantity: 1, voidReason: isVoid ? 'Wrong item' : null),
      ],
    );

RestaurantBill _bill({int printCount = 1}) => RestaurantBill(
      orderUid: 'O1',
      orderNumber: 'ORD-0007',
      takeaway: false,
      tableName: 'T4',
      guestCount: 3,
      serverName: 'Asha Waiter',
      billedAt: DateTime(2026, 10, 24, 13, 5),
      printCount: printCount,
      currency: 'TZS',
      lines: [
        BillLine(productName: 'Grilled Chicken Tacos', quantity: 1, unitPrice: 12000, amount: 12000),
        BillLine(productName: 'Pumpkin Spice Latte', quantity: 2, unitPrice: 6000, amount: 12000),
      ],
      netTotal: 20339,
      vatTotal: 3661,
      grossTotal: 24000,
      unsentLineCount: 0,
    );

class _FakeNetwork implements NetworkPrinter {
  final sent = <String>[];
  bool fail = false;
  @override
  bool get supported => true;
  @override
  Future<void> send(String host, int port, List<int> bytes) async {
    if (fail) throw ReceiptPrinterException('Could not reach the printer at $host:$port.');
    sent.add('$host:$port');
  }
}

class _FakeSpooler implements ReceiptPrinter {
  final printed = <String>[];
  @override
  bool get supported => true;
  @override
  List<String> listPrinters() => const ['USB Kitchen'];
  @override
  Future<void> refresh() async {}
  @override
  Future<void> printRaw(String printerName, List<int> bytes) async => printed.add(printerName);
}

/// A Bluetooth printer that takes its time: each job finishes only when the
/// test releases it.
class _SlowSpooler extends _FakeSpooler {
  final pending = <Completer<void>>[];
  @override
  Future<void> printRaw(String printerName, List<int> bytes) async {
    final c = Completer<void>();
    pending.add(c);
    await c.future;
    printed.add(printerName);
  }
}

class _FailingOnceSpooler extends _FakeSpooler {
  bool _failed = false;
  @override
  Future<void> printRaw(String printerName, List<int> bytes) async {
    if (!_failed) {
      _failed = true;
      throw ReceiptPrinterException('Printer out of paper.');
    }
    await super.printRaw(printerName, bytes);
  }
}

void main() {
  group('kitchen PC printing for every till', () {
    setUp(() {
      SharedPreferences.setMockInitialValues({});
      PrintedSlips.instance.clear();
    });

    PrepSlip fired(String line) => PrepSlip(
          isVoid: false, stationUid: 'S1', stationName: 'Kitchen', printerPort: 9100,
          orderNumber: 'ORD-0001', takeaway: false, tableName: 'T1', round: 1, reprint: false,
          byName: 'Asha', lines: [PrepSlipLine(productName: 'Tacos', quantity: 1)],
          lineUids: [line]);

    StationPrintAgent agentWith(_FakeSpooler spool, List<List<PrepSlip>> answers,
        List<DateTime?> asked) {
      var call = 0;
      return StationPrintAgent(
        fetch: (station, since) async {
          asked.add(since);
          final slips = call < answers.length ? answers[call] : <PrepSlip>[];
          call++;
          return (until: DateTime.utc(2026, 10, 24, 12, 0, call), slips: slips);
        },
        printing: RestaurantPrinting(
            network: _FakeNetwork(), spooler: spool,
            loadConfig: () async => AppConfig(
                baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}, agentStations: {'S1'})),
        loadConfig: () async => AppConfig(
            baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}, agentStations: {'S1'}),
      );
    }

    test('prints each slip once though the overlapping asks return it twice', () async {
      final spool = _FakeSpooler();
      final asked = <DateTime?>[];
      final agent = agentWith(spool, [[], [fired('L1')], [fired('L1'), fired('L2')]], asked);
      await agent.tick();
      await agent.tick();
      await agent.tick();
      expect(spool.printed, ['USB Kitchen', 'USB Kitchen']);
      expect(asked.first, isNull, reason: 'the first ask starts the cursor: no history');
      expect(asked[1], DateTime.utc(2026, 10, 24, 12, 0, 1).subtract(StationPrintAgent.overlap));
      expect(agent.log.value, hasLength(2));
      agent.dispose();
    });

    test('a slip this device already printed directly is not printed again', () async {
      final spool = _FakeSpooler();
      PrintedSlips.instance.remember(fired('L7'));
      final agent = agentWith(spool, [[fired('L7')]], []);
      await agent.tick();
      expect(spool.printed, isEmpty);
      agent.dispose();
    });

    test('the feed on the same till does not print a slip that is still printing', () async {
      // Cafe Tulia 2026-11-01: Send printed the slip over Bluetooth while the
      // same till's "Print ALL slips here" feed fetched it, and printed it again.
      final spool = _SlowSpooler();
      final cfg = AppConfig(
          baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}, agentStations: {'S1'});
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      final direct = printing.printSlips([fired('L5')]);
      await Future<void>.delayed(Duration.zero);
      expect(spool.pending, hasLength(1), reason: 'the direct print is under way');

      final agent = StationPrintAgent(
          fetch: (station, since) async => (until: DateTime.now(), slips: [fired('L5')]),
          printing: printing,
          loadConfig: () async => cfg);
      await agent.tick();
      expect(spool.pending, hasLength(1), reason: 'the feed must not start a second print');

      spool.pending.single.complete();
      expect(await direct, isEmpty);
      await agent.tick();
      expect(spool.printed, ['USB Kitchen'], reason: 'printed exactly once');
      agent.dispose();
    });

    test('a direct print that fails is left for the feed to retry', () async {
      final spool = _FailingOnceSpooler();
      final cfg = AppConfig(
          baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}, agentStations: {'S1'});
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      expect(await printing.printSlips([fired('L6')]), hasLength(1));
      expect(PrintedSlips.instance.has(fired('L6')), isFalse);
      final agent = StationPrintAgent(
          fetch: (station, since) async => (until: DateTime.now(), slips: [fired('L6')]),
          printing: printing,
          loadConfig: () async => cfg);
      await agent.tick();
      expect(spool.printed, ['USB Kitchen']);
      agent.dispose();
    });

    test('a reprint still prints a slip printed before', () async {
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool,
          loadConfig: () async => AppConfig(baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}));
      await printing.printSlips([fired('L8')]);
      await printing.printSlips([fired('L8')], mode: SlipPrintMode.reprint);
      expect(spool.printed, ['USB Kitchen', 'USB Kitchen']);
    });

    test('sending the same slip again does not print it again', () async {
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool,
          loadConfig: () async => AppConfig(baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}));
      expect(await printing.printSlips([fired('L10')]), isEmpty);
      expect(await printing.printSlips([fired('L10')]), isEmpty);
      expect(spool.printed, ['USB Kitchen']);
    });

    test('a slip that fails to print is retried on the next round', () async {
      final spool = _FailingOnceSpooler();
      final agent = StationPrintAgent(
        fetch: (station, since) async =>
            (until: DateTime.now(), slips: since == null ? [fired('L9')] : <PrepSlip>[]),
        printing: RestaurantPrinting(
            network: _FakeNetwork(), spooler: spool,
            loadConfig: () async => AppConfig(
                baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}, agentStations: {'S1'})),
        loadConfig: () async => AppConfig(
            baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}, agentStations: {'S1'}),
      );
      await agent.tick();
      expect(spool.printed, isEmpty);
      expect(agent.log.value.first.failed, isTrue);
      await agent.tick();
      expect(spool.printed, ['USB Kitchen']);
      agent.dispose();
    });
  });

  // Cafe Tulia 2026-11-04: on the counter till, which prints its own Send AND
  // "Print ALL slips here" for the kitchen and the bar, both slips sometimes
  // came out twice. The first five tests here printed extra copies before the fix.
  group('one paper per slip on a till that also prints for every till', () {
    setUp(() {
      SharedPreferences.setMockInitialValues({});
      PrintedSlips.instance.clear();
    });

    PrepSlip slipFor(String station, String name, String line) => PrepSlip(
          isVoid: false, stationUid: station, stationName: name, printerPort: 9100,
          orderNumber: 'ORD-0042', takeaway: false, tableName: 'T4', round: 1, reprint: false,
          byName: 'Samwel', lines: [PrepSlipLine(productName: 'Item $line', quantity: 1)],
          lineUids: [line]);
    final kitchen = slipFor('S1', 'Kitchen', 'L1');
    final bar = slipFor('S2', 'Bar', 'L2');
    final cfg = AppConfig(
        baseHost: 'http://x',
        stationPrinters: {'S1': 'ZJ80 Kitchen', 'S2': 'ZJ80 Bar'},
        agentStations: {'S1', 'S2'});

    StationPrintAgent feedOf(RestaurantPrinting printing) => StationPrintAgent(
        fetch: (station, since) async =>
            (until: DateTime.now(), slips: [if (station == 'S1') kitchen else bar]),
        printing: printing,
        loadConfig: () async => cfg);

    /// Lets the slow printer finish its jobs one by one, as the Bluetooth
    /// queue does, until nothing is waiting.
    Future<void> printAll(_SlowSpooler spool) async {
      for (var i = 0; i < 50; i++) {
        await pumpEventQueue();
        final waiting = spool.pending.where((c) => !c.isCompleted).toList();
        if (waiting.isEmpty) return;
        waiting.first.complete();
      }
    }

    // ERP ADR-0085 D: a round sent without internet can come back from the
    // server's feed as a slip with only some of its items.
    test('items that came out on another slip of the station do not print again', () async {
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      PrepSlip slip(List<String> lines) => PrepSlip(
          isVoid: false, stationUid: 'S1', stationName: 'Kitchen', printerPort: 9100,
          orderNumber: 'ORD-0042', takeaway: false, round: 2, reprint: false, byName: 'Asha',
          lines: [for (final l in lines) PrepSlipLine(productName: l, quantity: 1)],
          lineUids: lines);
      await printing.printSlips([slip(['L1', 'L2'])]);
      await printing.printSlips([slip(['L1'])], mode: SlipPrintMode.feed);
      expect(spool.printed, hasLength(1));
      await printing.printSlips([slip(['L2', 'L3'])], mode: SlipPrintMode.feed);
      expect(spool.printed, hasLength(2), reason: 'L3 is new');
    });

    test('the feed starts first, then Send answers: each slip prints once', () async {
      final spool = _SlowSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      final agent = feedOf(printing);
      final feed = agent.tick();
      await pumpEventQueue();
      expect(spool.pending, hasLength(1), reason: 'the feed is printing the kitchen slip');

      final send = printing.printSlips([kitchen, bar]);
      await printAll(spool);
      expect(await send, isEmpty, reason: 'Send reports the slips the feed printed as printed');
      await feed;
      expect(spool.printed..sort(), ['ZJ80 Bar', 'ZJ80 Kitchen']);
      agent.dispose();
    });

    test('Send starts first, the feed asks mid-print: each slip prints once', () async {
      final spool = _SlowSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      final send = printing.printSlips([kitchen, bar]);
      await pumpEventQueue();
      expect(spool.pending, hasLength(1), reason: 'Send is printing the kitchen slip');

      final agent = feedOf(printing);
      await agent.tick();
      expect(spool.pending, hasLength(1),
          reason: 'the bar slip is claimed by Send though it has not started');
      await printAll(spool);
      expect(await send, isEmpty);
      expect(spool.printed, ['ZJ80 Kitchen', 'ZJ80 Bar']);
      expect(agent.log.value, isEmpty, reason: 'the feed printed nothing, so it logs nothing');
      agent.dispose();
    });

    test('a print the feed started and lost is reported to Send, and retried', () async {
      final spool = _SlowSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      final agent = feedOf(printing);
      final feed = agent.tick();
      await pumpEventQueue();
      final send = printing.printSlips([kitchen]);
      await pumpEventQueue();
      spool.pending.first
          .completeError(ReceiptPrinterException('The kitchen printer is out of paper.'));
      final failures = await send;
      expect(failures.single.message, 'The kitchen printer is out of paper.');
      await printAll(spool);
      await feed;
      expect(PrintedSlips.instance.has(kitchen), isFalse);
      final next = agent.tick(); // the next ask
      await printAll(spool);
      await next;
      expect(PrintedSlips.instance.has(kitchen), isTrue);
      expect(spool.printed, ['ZJ80 Bar', 'ZJ80 Kitchen']);
      agent.dispose();
    });

    test('Reprint in the "did not print" box after the feed retried: no extra copy', () async {
      final spool = _FailingOnceSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      expect(await printing.printSlips([kitchen]), hasLength(1), reason: 'Send failed');
      final agent = feedOf(printing);
      await agent.tick();
      expect(spool.printed, ['ZJ80 Kitchen', 'ZJ80 Bar'], reason: 'the feed retried it');
      expect(await printing.printSlips([kitchen]), isEmpty, reason: 'the box says Printed');
      expect(spool.printed, hasLength(2));
      agent.dispose();
    });

    test('after a restart the feed does not print the last minute again', () async {
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      await printing.printSlips([kitchen, bar]);
      await pumpEventQueue(); // saved on the device
      PrintedSlips.instance.clear(); // the app is closed and opened again

      final agent = feedOf(printing);
      await agent.tick();
      expect(spool.printed, ['ZJ80 Kitchen', 'ZJ80 Bar']);
      agent.dispose();
    });

    test('slips without line ids (an older server) still print every time on Send', () async {
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: spool, loadConfig: () async => cfg);
      final noIds = PrepSlip(
          isVoid: false, stationUid: 'S1', stationName: 'Kitchen', printerPort: 9100,
          orderNumber: 'ORD-0042', takeaway: false, round: 1, reprint: false,
          byName: 'Samwel', lines: [PrepSlipLine(productName: 'Chai', quantity: 1)]);
      await printing.printSlips([noIds]);
      await printing.printSlips([noIds]);
      expect(spool.printed, hasLength(2));
      expect(await printing.printSlips([noIds], mode: SlipPrintMode.feed), isEmpty);
      expect(spool.printed, hasLength(2), reason: 'the feed cannot tell repeats apart');
    });
  });

  group('waiter mode', () {
    Me me(List<String> perms, {bool root = false}) =>
        Me.fromJson({'uid': 'U', 'username': 'u', 'isRoot': root, 'permissions': perms});

    test('order-taker without a till is a waiter; a cashier and root are not', () {
      expect(AppData.isWaiterLogin(me(['RESTAURANT.ORDER.MANAGE', 'PRODUCT.VIEW'])), isTrue);
      expect(AppData.isWaiterLogin(me(['RESTAURANT.ORDER.MANAGE', 'POS.SESSION.OPEN'])), isFalse);
      expect(AppData.isWaiterLogin(me(['POS.SESSION.OPEN'])), isFalse);
      expect(AppData.isWaiterLogin(me(const [], root: true)), isFalse);
    });
  });

  group('server JSON', () {
    test('an order parses ids as strings, amounts as numbers and line states', () {
      final o = RestaurantOrder.fromJson({
        'uid': 'O1',
        'orderNumber': 'ORD-0001',
        'orderType': 'DINE_IN',
        'status': 'BILLED',
        'tableUid': 'T1',
        'tableName': 'T1',
        'guestCount': 2,
        'openedByName': 'Asha',
        'billedTotalAmount': 24000,
        'billPrintCount': 1,
        'pendingLineCount': 1,
        'lines': [
          {'uid': 'L1', 'productId': '147', 'productName': 'Tacos', 'unitId': '3',
           'quantity': 1, 'status': 'SENT', 'fireRound': 1, 'prepStationName': 'Kitchen'},
          {'uid': 'L2', 'productId': '159', 'productName': 'Latte', 'unitId': '3',
           'quantity': 2, 'status': 'PENDING', 'note': 'no sugar'},
          {'uid': 'L3', 'productId': '171', 'productName': 'Donut', 'unitId': '3',
           'quantity': 1, 'status': 'VOIDED', 'voidReason': 'Wrong item'},
        ],
      });
      expect(o.status, OrderStatus.billed);
      expect(o.where, 'Table T1');
      expect(o.billedTotal, 24000);
      expect(o.lines.map((l) => l.status),
          [OrderLineStatus.sent, OrderLineStatus.pending, OrderLineStatus.voided]);
      expect(o.activeLines, hasLength(2));
      expect(o.lines.first.productId, '147');
    });

    test('choices: only active groups with active options; rules read as words', () {
      final groups = ModifierGroup.activeFrom([
        {'uid': 'G1', 'name': 'Milk', 'minSelect': 1, 'maxSelect': 1, 'status': 'ACTIVE', 'options': [
          {'uid': 'O1', 'label': 'Oat', 'status': 'ACTIVE'},
          {'uid': 'O2', 'label': 'Soy', 'status': 'INACTIVE'},
        ]},
        {'uid': 'G2', 'name': 'Old', 'minSelect': 0, 'status': 'INACTIVE', 'options': [
          {'uid': 'O3', 'label': 'X', 'status': 'ACTIVE'},
        ]},
        {'uid': 'G3', 'name': 'Extras', 'minSelect': 0, 'maxSelect': null, 'status': 'ACTIVE', 'options': [
          {'uid': 'O4', 'label': 'Syrup', 'productUid': 'P9', 'status': 'ACTIVE'},
        ]},
      ]);
      expect(groups.map((g) => g.name), ['Milk', 'Extras']);
      expect(groups.first.options.map((o) => o.label), ['Oat']);
      expect(groups.first.rule, 'Choose 1');
      expect(groups.first.single, isTrue);
      expect(groups.last.rule, 'Optional');
      expect(groups.last.options.single.priced, isTrue);
    });

    test('an add-on line knows its item; held and ready parse', () {
      final l = RestaurantOrderLine.fromJson({
        'uid': 'L2', 'productId': '9', 'productName': 'Syrup', 'unitId': '1', 'quantity': 2,
        'status': 'SENT', 'parentLineUid': 'L1', 'course': 2, 'held': false,
        'readyAt': '2026-10-24T12:00:00Z',
      });
      expect(l.isAddOn, isTrue);
      expect(l.course, 2);
      expect(l.isReady, isTrue);
    });

    test('a takeaway says so, and a table state parses', () {
      expect(RestaurantOrder.fromJson({'orderType': 'TAKEAWAY'}).where, 'Takeaway');
      expect(RestaurantTable.fromJson({'state': 'BILLED', 'status': 'ACTIVE'}).state,
          TableState.billed);
    });
  });

  group('slip text', () {
    test('a kitchen/bar slip names the station, table and items — never a price', () {
      final text = buildSlipText(_slip(), width: 48);
      expect(text, contains('BAR'));
      expect(text, contains('TABLE T4'));
      expect(text, contains('ORD-0007'));
      expect(text, contains('2 x Pumpkin Spice Latte'));
      expect(text, contains('>> no sugar'));
      expect(text, contains('Guests 3'));
      expect(text, isNot(contains('6,000')));
      for (final line in text.split('\n')) {
        expect(line.length, lessThanOrEqualTo(48), reason: line);
      }
    });

    test('station, table and items print large; every large line fits half the paper', () {
      for (final width in [32, 48]) {
        final lines = buildSlipLines(_slip(), width: width);
        String sized(bool big) => lines.where((l) => l.big == big).map((l) => l.text).join('\n');
        expect(sized(true), allOf(contains('BAR'), contains('TABLE T4'), contains('2 x Pumpkin'),
            contains('>> no sugar'), contains('1 x Mango')));
        expect(sized(false), allOf(contains('ORD-0007'), contains('Asha Waiter')));
        expect(sized(false), isNot(contains('Pumpkin')));
        for (final l in lines) {
          expect(l.text.length, lessThanOrEqualTo(l.big ? width ~/ 2 : width), reason: l.text);
        }
      }
    });

    test('the printer gets large print switched on for large lines and off again', () {
      const on = [0x1D, 0x21, 0x11];
      const off = [0x1D, 0x21, 0x00];
      int at(List<int> b, List<int> seq, [int from = 0]) {
        for (var i = from; i + seq.length <= b.length; i++) {
          var match = true;
          for (var j = 0; j < seq.length; j++) {
            if (b[i + j] != seq[j]) {
              match = false;
              break;
            }
          }
          if (match) return i;
        }
        return -1;
      }

      final bytes = encodeSlip(const [
        SlipLine('KITCHEN', big: true),
        SlipLine('ORD-1 12:00'),
        SlipLine('1 x Soup', big: true),
      ]);
      final first = at(bytes, on);
      expect(first, greaterThanOrEqualTo(0));
      expect(at(bytes, off, first), lessThan(at(bytes, 'ORD-1'.codeUnits)));
      final second = at(bytes, on, first + 1);
      expect(second, greaterThan(at(bytes, 'ORD-1'.codeUnits)));
      expect(at(bytes, off, second), greaterThan(second), reason: 'large print is reset at the end');
      expect(bytes.sublist(bytes.length - 4), [0x1D, 0x56, 0x42, 0x00]);
    });

    test('a bill stays normal size', () {
      final text = buildBillText(_bill(), companyName: 'CAFE TULIA', branchName: '', width: 48);
      expect(encodeEscPos(text).toString(), isNot(contains('29, 33, 17')));
    });

    test('add-ons print indented under their item; courses get headings', () {
      final slip = PrepSlip(
        isVoid: false, stationUid: 'S1', stationName: 'Kitchen', printerPort: 9100,
        orderNumber: 'ORD-0009', takeaway: true, round: 1, reprint: false, byName: 'Asha',
        lines: [
          PrepSlipLine(productName: 'Soup', quantity: 1, course: 1),
          PrepSlipLine(productName: 'Burger', quantity: 2, course: 2),
          PrepSlipLine(productName: 'Extra cheese', quantity: 2, addOn: true, course: 2),
        ],
      );
      final text = buildSlipText(slip, width: 48).split('\n');
      final burger = text.indexWhere((l) => l.contains('2 x Burger'));
      expect(text[burger + 1], '  + 2 Extra cheese');
      expect(text.indexWhere((l) => l.contains('COURSE 2')), lessThan(burger));
      expect(text.where((l) => l.contains('COURSE')), hasLength(2));
    });

    PrepSlip slipOf(List<PrepSlipLine> lines, {bool isVoid = false, List<String> uids = const []}) =>
        PrepSlip(
            isVoid: isVoid, stationUid: 'S1', stationName: 'Bar', printerPort: 9100,
            orderNumber: 'ORD-0042', takeaway: false, tableName: 'T4', round: 1, reprint: false,
            byName: 'Asha', lines: lines, lineUids: uids);
    PrepSlipLine item(String name, double quantity,
            {String? note, String? unit = 'Glass', int course = 1, bool addOn = false}) =>
        PrepSlipLine(
            productName: name, unitName: unit, quantity: quantity, note: note, course: course,
            addOn: addOn);
    List<String> itemsOf(PrepSlip s) => [
          for (final l in buildSlipLines(s, width: 48))
            if (l.big && RegExp(r'\d x |^  [+>]').hasMatch(l.text)) l.text
        ];

    test('equal plain items read as one line, where the first one stood', () {
      expect(
          itemsOf(slipOf([
            item('Juice', 1),
            item('Beer', 1),
            item('Juice', 2),
            item('Juice', 1, note: 'cold'),
            item('Juice', 1, unit: 'Jug'),
            item('Juice', 1, note: 'cold'),
          ])),
          ['3 x Juice', '1 x Beer', '2 x Juice', '  >> cold', '1 x Juice']);
    });

    test('another course, add-ons and a VOID slip are not put together', () {
      expect(
          itemsOf(slipOf([
            item('Juice', 1),
            item('Juice', 1),
            item('Lemon', 1, addOn: true),
            item('Juice', 1),
            item('Juice', 1, course: 2),
          ])),
          ['2 x Juice', '1 x Juice', '  + 1 Lemon', '1 x Juice']);
      expect(itemsOf(slipOf([item('Juice', 1), item('Juice', 1)], isVoid: true)),
          ['1 x Juice', '1 x Juice']);
    });

    test('every line behind a grouped one counts as printed', () async {
      SharedPreferences.setMockInitialValues({});
      PrintedSlips.instance.clear();
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
          network: _FakeNetwork(),
          spooler: spool,
          loadConfig: () async =>
              AppConfig(baseHost: 'http://x', stationPrinters: {'S1': 'USB Bar'}));
      await printing.printSlips([slipOf([item('Juice', 1), item('Juice', 1)], uids: ['L1', 'L2'])]);
      for (final uid in ['L1', 'L2']) {
        await printing.printSlips([slipOf([item('Juice', 1)], uids: [uid])],
            mode: SlipPrintMode.feed);
      }
      expect(spool.printed, hasLength(1));
      // A third tap in the next round is new.
      await printing.printSlips([slipOf([item('Juice', 1)], uids: ['L3'])]);
      expect(spool.printed, hasLength(2));
    });

    test('a VOID slip leads with the cancellation and says why', () {
      final text = buildSlipText(_slip(isVoid: true), width: 48);
      expect(text.split('\n')[1], contains('VOID - DO NOT MAKE'));
      expect(buildSlipLines(_slip(isVoid: true), width: 48)[1].big, isTrue);
      expect(text, contains('Reason: Wrong item'));
    });
  });

  group('bill text', () {
    test('is plainly not a receipt and carries the server totals', () {
      final text = buildBillText(_bill(), companyName: 'CAFE TULIA', branchName: 'Main', width: 32);
      expect(text, contains('BILL - NOT A RECEIPT'));
      expect(text, isNot(contains('REPRINT')));
      expect(text, contains('24,000'));
      for (final line in text.split('\n')) {
        expect(line.length, lessThanOrEqualTo(32), reason: line);
      }
    });

    test('a second print says REPRINT', () {
      final text = buildBillText(_bill(printCount: 3), companyName: 'C', branchName: '', width: 48);
      expect(text, contains('REPRINT 2'));
    });
  });

  group('who is serving the order', () {
    String? acting(WaiterPrompt prompt,
            {bool waiterLogin = false,
            bool sharedTill = true,
            ({String uid, bool cashier})? confirmed,
            String? serving}) =>
        actingWaiterUid(
            prompt: prompt,
            waiterLogin: waiterLogin,
            sharedTill: sharedTill,
            meUid: 'CASHIER',
            confirmed: confirmed,
            servingUid: () => serving);

    test("Don't ask: a waiter signed in with Who's serving? serves the order", () {
      // Tulia Cafe: "Serving: samwel" on screen, yet the bill named the cashier.
      expect(acting(WaiterPrompt.off, serving: 'SAMWEL'), 'SAMWEL');
      expect(acting(WaiterPrompt.off), isNull, reason: 'nobody signed in: the cashier serves');
    });

    test('"Ask before a new order": the signed-in waiter serves', () {
      expect(acting(WaiterPrompt.newOrder, serving: 'SAMWEL'), 'SAMWEL');
    });

    test('"Ask every time": whoever confirmed, the cashier as themselves', () {
      expect(acting(WaiterPrompt.everyTable,
          confirmed: (uid: 'SAMWEL', cashier: false), serving: 'NEEMA'), 'SAMWEL');
      expect(acting(WaiterPrompt.everyTable, confirmed: (uid: 'CASHIER', cashier: true)), isNull);
      expect(acting(WaiterPrompt.everyTable, serving: 'NEEMA'), isNull,
          reason: "a Who's serving? sign-in does not stand in for the per-table confirm");
    });

    test('a waiter on their own device serves their orders', () {
      expect(acting(WaiterPrompt.off, waiterLogin: true, sharedTill: false), 'CASHIER');
    });
  });

  group('where slips go', () {
    setUp(() => SharedPreferences.setMockInitialValues({}));

    test('network address by default; a local override wins; no address is handed off', () async {
      final net = _FakeNetwork();
      final spool = _FakeSpooler();
      final printing = RestaurantPrinting(
        network: net,
        spooler: spool,
        loadConfig: () async => AppConfig(
            baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen'}),
      );
      final failures = await printing.printSlips([
        _slip(station: 'Bar', uid: 'S2', host: '192.168.1.51'),
        _slip(station: 'Kitchen', uid: 'S1', host: '192.168.1.50'),
        _slip(station: 'Grill', uid: 'S3', host: null),
      ]);
      expect(net.sent, ['192.168.1.51:9100']);
      expect(spool.printed, ['USB Kitchen']);
      expect(failures, isEmpty, reason: 'Grill prints from its own device or the Kitchen Display');
    });

    test('a printer that is off is reported per slip, not thrown', () async {
      final net = _FakeNetwork()..fail = true;
      final printing = RestaurantPrinting(
          network: net, spooler: _FakeSpooler(),
          loadConfig: () async => AppConfig(baseHost: 'http://x'));
      final failures = await printing.printSlips([_slip()]);
      expect(failures.single.message, contains('Could not reach the printer'));
    });

    test('a station with no printer anywhere is handed to its own device, not failed', () async {
      final printing = RestaurantPrinting(
          network: _FakeNetwork(), spooler: _FakeSpooler(),
          loadConfig: () async => AppConfig(baseHost: 'http://x'));
      expect(await printing.printSlips([_slip(station: 'Grill', uid: 'S3', host: null)]), isEmpty);
    });

    test('slips with no printer here and no address are reported as handed off', () async {
      final printing = RestaurantPrinting(
        network: _FakeNetwork(),
        spooler: _FakeSpooler(),
        loadConfig: () async => AppConfig(
            baseHost: 'http://x', stationPrinters: {'S1': 'ZJ80UB · 66:32:8A:3D:A6:FD'}),
      );
      final slips = [
        _slip(station: 'KITCHEN', uid: 'S1', host: null),
        _slip(station: 'BARISTA', uid: 'S2', host: null),
        _slip(station: 'BARISTA', uid: 'S2', host: null),
        _slip(station: 'Bar', uid: 'S3', host: '192.168.1.51'),
        _slip(station: 'Grill', uid: 'S4', host: '  '),
      ];
      expect(await printing.handedOff(slips), ['BARISTA', 'Grill']);
    });

    test('per-device settings survive a restart', () async {
      final cfg = AppConfig(baseHost: 'http://x', stationWidths: {'S1': 48, 'S2': 99},
          agentStations: {'S1'}, waiterPrompt: WaiterPrompt.everyTable, teamService: true);
      await cfg.save();
      final loaded = await AppConfig.load();
      expect(loaded.stationWidths, {'S1': 48});
      expect(loaded.widthFor('S1'), 48);
      expect(loaded.widthFor('S9'), AppConfig.defaultWidthCols);
      expect(loaded.agentStations, {'S1'});
      expect(loaded.waiterPrompt, WaiterPrompt.everyTable);
      expect(loaded.teamService, isTrue);
    });

    test('a till set to "ask who is serving" before 1.7.2 keeps asking before a new order',
        () async {
      SharedPreferences.setMockInitialValues({'cfg.askWaiter': true});
      expect((await AppConfig.load()).waiterPrompt, WaiterPrompt.newOrder);
      SharedPreferences.setMockInitialValues({});
      final fresh = await AppConfig.load();
      expect(fresh.waiterPrompt, WaiterPrompt.off);
      expect(fresh.teamService, isFalse, reason: 'ownership is the default');
    });

    test('station overrides survive a restart', () async {
      final cfg = AppConfig(baseHost: 'http://x', stationPrinters: {'S1': 'USB Kitchen', 'S2': ' '});
      await cfg.save();
      final loaded = await AppConfig.load();
      expect(loaded.stationPrinters, {'S1': 'USB Kitchen'});
    });
  });

  group('waiter tiles (J COB 2026-10-30)', () {
    setUp(() => SharedPreferences.setMockInitialValues({}));

    test('the till keeps the waiter list, so the tiles are there with nobody signed in', () async {
      final cfg = await AppConfig.load();
      expect(cfg.waiters, isEmpty);
      cfg.waiters = [
        const RestaurantWaiter(uid: 'U1', name: 'Baraka Juma', username: 'baraka'),
        const RestaurantWaiter(uid: 'U2', name: 'Neema Ali', username: 'neema'),
      ];
      cfg.restaurantOnly = true;
      await cfg.save();

      final loaded = await AppConfig.load();
      expect(loaded.waiters.map((w) => w.username), ['baraka', 'neema']);
      expect(loaded.restaurantOnly, isTrue);
    });

    test('a corrupt saved list means no tiles, never a crash', () async {
      SharedPreferences.setMockInitialValues({'cfg.waiters': 'not json'});
      expect((await AppConfig.load()).waiters, isEmpty);
    });

    test('search finds a waiter by name or username, in any case', () {
      const w = RestaurantWaiter(uid: 'U1', name: 'Baraka Juma', username: 'bjuma');
      expect(w.matches(''), isTrue);
      expect(w.matches('bara'), isTrue);
      expect(w.matches('BJU'), isTrue);
      expect(w.matches('neema'), isFalse);
    });

    test('server JSON', () {
      final w = RestaurantWaiter.fromJson({'uid': 'U1', 'name': 'Baraka', 'username': 'baraka'});
      expect(w.toJson(), {'uid': 'U1', 'name': 'Baraka', 'username': 'baraka', 'hasPin': false});
    });
  });

  group('the waiter holding an order (ADR-0067)', () {
    Map<String, dynamic> order(Map<String, dynamic> extra) => {
          'uid': 'O1', 'orderNumber': 'ORD-0001', 'orderType': 'DINE_IN', 'status': 'OPEN',
          'tableName': 'T1', 'openedByName': 'Baraka', 'billPrintCount': 0,
          'pendingLineCount': 0, 'lines': <dynamic>[], ...extra,
        };

    test('a moved table names the waiter now holding it', () {
      final o = RestaurantOrder.fromJson(order({'waiterUid': 'W2', 'waiterName': 'Neema'}));
      expect(o.waiterUid, 'W2');
      expect(o.waiterName, 'Neema');
      expect(o.openedByName, 'Baraka');
    });

    test('an older server (no waiter fields) still names the opener', () {
      final o = RestaurantOrder.fromJson(order({}));
      expect(o.waiterUid, isNull);
      expect(o.waiterName, 'Baraka');
    });
  });

  group('Android Bluetooth printer names', () {
    test('a picker name carries the address it prints to', () {
      expect(AndroidBtPrinters.addressOf('InnerPrinter · 00:11:22:33:44:55'), '00:11:22:33:44:55');
      expect(AndroidBtPrinters.addressOf('BlueTooth Printer · AA:BB:CC:dd:ee:ff'), 'AA:BB:CC:dd:ee:ff');
    });

    test('a Windows printer name, or a malformed one, carries none', () {
      expect(AndroidBtPrinters.addressOf('EPSON TM-T20II Receipt'), isNull);
      expect(AndroidBtPrinters.addressOf('Kitchen · not-an-address'), isNull);
    });
  });

  group('department routing (Tulia 2026-11-12)', () {
    final routes = [
      CategoryRoute.fromJson({
        'uid': 'R1',
        'category': 'Hot Drinks',
        'prepStationUid': 'BAR',
        'prepStationName': 'Barista',
      }),
      CategoryRoute.fromJson({'category': 'Food', 'prepStationUid': 'KIT', 'prepStationName': 'Kitchen'}),
    ];

    test('matches a department the way the server does: trimmed, spaces collapsed, any case', () {
      expect(CategoryRoute.find(routes, '  hot   DRINKS ')?.stationName, 'Barista');
      expect(CategoryRoute.find(routes, 'food')?.stationUid, 'KIT');
    });

    test('a new or blank department has no route, so it prints at the default station', () {
      expect(CategoryRoute.find(routes, 'Kitchen'), isNull,
          reason: 'naming a department "Kitchen" does not route it to the kitchen');
      expect(CategoryRoute.find(routes, '   '), isNull);
      expect(CategoryRoute.find(const [], 'Food'), isNull);
    });
  });
}
