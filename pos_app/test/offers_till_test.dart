import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/features/offline/offline_payment_sheet.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/register/pharmacy_register.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/features/restaurant/slip_text.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/offers.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/step_up.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/offline/offline_models.dart';
import 'package:pos_app/offline/offline_sale.dart';
import 'package:pos_app/services/offer_service.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/services/step_up_service.dart';
import 'package:pos_app/state/basket_offers.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/parked_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// Offers, quantity prices and the bill discount at the till (ERP ADR-0086).

Product _item(String id, [String? name]) => Product.fromJson({
      'id': id, 'uid': 'P$id', 'code': 'C$id', 'name': name ?? 'Item $id',
      'baseUnitUid': 'U-PCS', 'baseUnitName': 'Piece',
    });

final _litre = Unit(
    id: '9', uid: 'U-L', code: 'L', name: 'Litre', symbol: null, decimalPlaces: 3, fractional: true,
    dimensionType: 'VOLUME');

TillOffer _offer(String effect, double value,
        {String uid = 'O1',
        int priority = 0,
        Set<String> products = const {'1'},
        bool all = false,
        String? unitId,
        bool anyUnit = false,
        String from = '2026-01-01',
        String to = '2027-12-31',
        int runDays = 127,
        String? start,
        String? end}) =>
    TillOffer(
        uid: uid, name: 'Offer $uid', effect: effect, effectValue: value, priority: priority,
        productIds: products, allProducts: all, unitId: unitId, anyUnit: anyUnit,
        effectiveFrom: from, effectiveTo: to, runDays: runDays, startTime: start, endTime: end);

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  OfflineFixture fixture({_Offers? offers, _Sales? sales, _StepUp? stepUp, OfflineCatalog? cache}) {
    final f = OfflineFixture(reachable: true, cache: cache, extra: [
      offerServiceProvider.overrideWithValue(offers ?? _Offers()),
      if (sales != null) saleServiceProvider.overrideWithValue(sales),
      if (stepUp != null) stepUpServiceProvider.overrideWithValue(stepUp),
    ]);
    addTearDown(f.dispose);
    f.container.read(cartProvider.notifier).start(customer: walkIn, currency: 'TZS');
    return f;
  }

  CartController cartOf(OfflineFixture f) => f.container.read(cartProvider.notifier);
  CartState state(OfflineFixture f) => f.container.read(cartProvider);
  BasketOffers offersOf(OfflineFixture f) => f.container.read(basketOffersProvider.notifier);

  void price(OfflineFixture f, double p, {bool inclusive = true}) =>
      cartOf(f).setLinePricing(state(f).selectedId!,
          amount: p, vatInclusive: inclusive, vatFraction: 0.18, minorUnits: 0);

  void ring(OfflineFixture f, Product p, {double qty = 1, double at = 1000, bool inclusive = true}) {
    cartOf(f).addProduct(p, piece, quantity: qty);
    price(f, at, inclusive: inclusive);
  }

  Future<void> show(WidgetTester t, OfflineFixture f, Widget child,
      {Size size = const Size(1024, 768)}) async {
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container, child: MaterialApp(home: Scaffold(body: child))));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Future<void> openPay(WidgetTester t, OfflineFixture f,
      {Size size = const Size(1024, 768), bool offline = false}) async {
    await show(
        t,
        f,
        Consumer(
            builder: (c, ref, _) => ElevatedButton(
                onPressed: () =>
                    offline ? openOfflinePaymentSheet(c, ref) : openPaymentSheet(c, ref),
                child: const Text('Go'))),
        size: size);
    await t.tap(find.text('Go'));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Future<void> tapOn(WidgetTester t, Finder f) async {
    await t.ensureVisible(f);
    await t.pumpAndSettle();
    await t.tap(f);
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Future<void> complete(WidgetTester t) => tapOn(t, find.text('Complete sale'));

  group('the quote', () {
    test('prices the basket and is sent with the sale', () async {
      final offers = _Offers();
      final f = fixture(offers: offers);
      ring(f, _item('1'), qty: 3);
      expect(await offersOf(f).ensure(), isNull);
      final asked = offers.asked.single;
      expect(asked['customerId'], '7');
      expect(asked['currency'], 'TZS');
      expect(asked['lines'], [
        {'productId': '1', 'unitId': '2', 'quantity': 3.0}
      ]);
      expect(state(f).previewSubtotal, 2700);
      expect(state(f).lines.single.previewGross, 2700);
      expect(state(f).lines.single.quoted!.offerSaving, 300);
      final body = state(f).buildRequest('SESS1');
      expect(body['offersVersion'], 1);
      expect(body['expectedTotal'], 2700);
      expect(body['pricedAt'], '2026-12-28T10:00:00.123456Z', reason: 'sent back untouched');
    });

    test('any change to the basket drops it; an approval does not', () async {
      final f = fixture();
      ring(f, _item('1'), qty: 3);
      Future<void> again() async {
        expect(await offersOf(f).ensure(), isNull);
        expect(state(f).quote, isNotNull);
      }

      final id = state(f).lines.single.localId;
      final changes = <void Function()>[
        () => cartOf(f).setQuantity(id, 4),
        () => cartOf(f).addQuantity(id, 1),
        () => cartOf(f).setDiscount(id, 50),
        () => ring(f, _item('2')),
        () => cartOf(f).toggleVoid(state(f).lines.last.localId),
        () => cartOf(f).setBillDiscount(
            const BillDiscount(percent: 5, reason: BillDiscountReason.other)),
      ];
      for (final (i, change) in changes.indexed) {
        await again();
        change();
        expect(state(f).quote, isNull, reason: 'change $i');
        expect(state(f).lines.every((l) => l.quoted == null), isTrue);
        expect(state(f).buildRequest('S').containsKey('offersVersion'), isFalse);
      }
      await again();
      cartOf(f).select(id);
      expect(state(f).quote, isNotNull);
    });

    testWidgets('asked once after a burst of changes, never when nothing changed', (t) async {
      final offers = _Offers();
      final f = fixture(offers: offers);
      await offersOf(f).refresh();
      for (var i = 0; i < 5; i++) {
        ring(f, _item('$i'));
      }
      await t.pump(const Duration(seconds: 1));
      expect(offers.asked, hasLength(1));
      expect(state(f).quote, isNotNull);
      await t.pump(const Duration(seconds: 5));
      expect(offers.asked, hasLength(1));
      cartOf(f).clearLines();
      await t.pump(const Duration(seconds: 1));
      expect(offers.asked, hasLength(1));
    });

    testWidgets('a refused basket is not asked about for ever', (t) async {
      final offers = _Offers()
        ..fail = ApiException(statusCode: 422, code: 'REJECTED', message: 'Not on the menu');
      final f = fixture(offers: offers);
      await offersOf(f).refresh();
      ring(f, _item('1'));
      await t.pump(const Duration(seconds: 1));
      await t.pump(const Duration(seconds: 5));
      expect(offers.asked, hasLength(1));
      expect(f.container.read(basketOffersProvider).problem, 'Not on the menu');
    });

    test('an answer for an earlier basket is not used', () async {
      final offers = _Offers();
      final f = fixture(offers: offers);
      await offersOf(f).refresh();
      ring(f, _item('1'));
      offers.whileAsking = () {
        offers.whileAsking = null;
        cartOf(f).setQuantity(state(f).lines.single.localId, 9);
      };
      await offersOf(f).ensure();
      expect(state(f).quote?.gross, isNot(900));
      expect(await offersOf(f).ensure(), isNull);
      expect(state(f).previewSubtotal, 8100);
    });

    test('an older server, or offers off: exactly as before', () async {
      for (final offers in [_Offers()..known = null, _Offers()..known = const TillOffers()]) {
        final f = fixture(offers: offers);
        ring(f, _item('1'), qty: 3);
        final before = jsonEncode(state(f).buildRequest('S'));
        expect(await offersOf(f).ensure(), isNull);
        expect(offers.asked, isEmpty);
        expect(jsonEncode(state(f).buildRequest('S')), before);
        expect(state(f).previewSubtotal, 3000);
      }
    });

    test('more goods for the same money, and a price for buying many', () async {
      final f = fixture(
          offers: _Offers()
            ..answer = (_) => _quoteOf([
                  {'quantity': 0.555556, 'unitPrice': 1000, 'priceInclusive': true, 'gross': 500,
                    'offerName': 'Off', 'offerDiscount': 56},
                  {'quantity': 6, 'unitPrice': 900, 'priceInclusive': false, 'priceSource': 'TIER',
                    'net': 5400, 'vat': 972, 'gross': 6372},
                ]));
      cartOf(f).addProduct(sugar, _litre);
      price(f, 1000);
      expect(cartOf(f).setSaleAmount(state(f).selectedId!, 500), isNull);
      ring(f, _item('2'), qty: 6, inclusive: false);
      expect(await offersOf(f).ensure(), isNull);
      expect(state(f).lines[0].shownQuantity, 0.555556);
      expect(state(f).lines[0].quantity, 0.5, reason: 'the server works out the rest');
      expect(state(f).lines[1].shownUnitPrice, closeTo(1062, 0.001));
    });

    test('an exclusive price shows the saving with VAT', () {
      final q = QuotedLine.fromJson({
        'unitPrice': 1000, 'priceInclusive': false, 'quantity': 3, 'offerName': 'x',
        'offerDiscount': 300, 'net': 2700, 'vat': 486, 'gross': 3186,
      });
      expect(q.offerSaving, closeTo(354, 0.001));
    });
  });

  group('on the screen', () {
    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      for (final pharmacy in [false, true]) {
        testWidgets(
            'each saving and the total saved, ${size.width.toInt()} '
            '${pharmacy ? 'pharmacy' : 'supermarket'}', (t) async {
          final f = fixture();
          await offersOf(f).refresh();
          ring(f, _item('1', 'Cooking oil with a very long name 5 litres'), qty: 3);
          ring(f, _item('2'));
          await show(t, f, pharmacy ? const PharmacyRegister() : const SupermarketRegister(),
              size: size);
          await t.pump(const Duration(seconds: 1));
          await t.pumpAndSettle();
          expect(t.takeException(), isNull);
          expect(find.textContaining('Ten percent off'), findsNWidgets(2));
          expect(find.textContaining('300.00'), findsWidgets);
          expect(find.textContaining('You saved'), findsOneWidget);
          expect(find.textContaining('400.00'), findsWidgets);
          await t.pumpWidget(const SizedBox());
          await t.pump(const Duration(seconds: 5));
        });
      }
    }
  });

  group('paying', () {
    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      testWidgets('at the quoted total, ${size.width.toInt()}', (t) async {
        final sales = _Sales();
        final f = fixture(sales: sales);
        ring(f, _item('1'), qty: 3);
        await openPay(t, f, size: size);
        expect(find.textContaining('You saved'), findsOneWidget);
        await complete(t);
        expect(sales.rung.single['expectedTotal'], 2700);
        await t.pump(const Duration(seconds: 5));
      });
    }

    testWidgets('no price, no payment', (t) async {
      final offers = _Offers();
      final f = fixture(offers: offers, sales: _Sales());
      await offersOf(f).refresh();
      offers.fail = ApiException(statusCode: null, isNetwork: true, message: 'down');
      ring(f, _item('1'));
      await openPay(t, f);
      expect(find.text('Complete sale'), findsNothing);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('the price changed: new total, payment taken again, same key', (t) async {
      final offers = _Offers();
      final sales = _Sales(refuse: ['PRICE_CHANGED']);
      final f = fixture(offers: offers, sales: sales);
      ring(f, _item('1'), qty: 3);
      await openPay(t, f, size: const Size(360, 700));
      sales.onRefuse = () => offers.percent = 0; // happy hour is over
      await complete(t);
      expect(find.textContaining('3,000'), findsWidgets);
      await complete(t);
      expect(sales.rung.map((b) => b['expectedTotal']), [2700, 3000]);
      expect(sales.keys.toSet(), hasLength(1));
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('no answer: the retry goes under the same key with the same total', (t) async {
      final offers = _Offers();
      final sales = _Sales(lose: 1);
      final f = fixture(offers: offers, sales: sales);
      ring(f, _item('1'), qty: 3);
      await openPay(t, f);
      await complete(t);
      final asked = offers.asked.length;
      offers.percent = 0;
      await tapOn(t, find.text('Retry this sale'));
      expect(offers.asked, hasLength(asked), reason: 'the first attempt may have been booked');
      expect(sales.keys.toSet(), hasLength(1));
      expect(jsonEncode(sales.rung[1]), jsonEncode(sales.rung[0]));
      await t.pump(const Duration(seconds: 5));
    });

    for (final size in const [Size(360, 700), Size(1024, 768)]) {
      testWidgets('bill discount with a reason and approval, ${size.width.toInt()}', (t) async {
        final sales = _Sales(refuse: ['DISCOUNT_APPROVAL_REQUIRED']);
        final stepUp = _StepUp();
        final f = fixture(sales: sales, stepUp: stepUp);
        ring(f, _item('1'), qty: 3);
        await openPay(t, f, size: size);
        await tapOn(t, find.byKey(const Key('pay-bill-discount')));
        final dialog = find.byType(AlertDialog);
        await t.enterText(find.descendant(of: dialog, matching: find.byType(TextField)), '10');
        await t.pump();
        await tapOn(t, find.byKey(const Key('bill-reason-LOYAL_CUSTOMER')));
        await tapOn(t, find.text('Apply'));
        expect(state(f).previewSubtotal, 2430);
        await complete(t);
        expect(sales.rung.first['billDiscount'], {'percent': 10.0, 'reason': 'LOYAL_CUSTOMER'});
        if (dialog.evaluate().isEmpty) {
          await tapOn(t, find.byIcon(Icons.verified_user_outlined));
        }
        final fields = find.descendant(of: dialog, matching: find.byType(EditableText));
        await t.enterText(fields.first, 'jane');
        await t.enterText(fields.last, 'secret');
        await tapOn(t, find.descendant(of: dialog, matching: find.text('Approve')));
        if (sales.rung.length == 1) await complete(t);
        expect(stepUp.permission, 'SALES.DISCOUNT.OVERRIDE');
        expect(sales.rung.last['billDiscount'],
            {'percent': 10.0, 'reason': 'LOYAL_CUSTOMER', 'authorisedByUid': 'MGR-1'});
        expect(sales.rung.last['expectedTotal'], 2430);
        expect(sales.keys.toSet(), hasLength(1));
        await t.pump(const Duration(seconds: 5));
      });
    }

    testWidgets('a bill discount the server will not price is not kept', (t) async {
      final offers = _Offers();
      final f = fixture(offers: offers, sales: _Sales());
      ring(f, _item('1'), qty: 3);
      await openPay(t, f);
      await tapOn(t, find.byKey(const Key('pay-bill-discount')));
      await t.enterText(
          find.descendant(of: find.byType(AlertDialog), matching: find.byType(TextField)), '99');
      await t.pump();
      await tapOn(t, find.byKey(const Key('bill-reason-OTHER')));
      offers.failOnce =
          ApiException(statusCode: 400, message: 'The discount is larger than the bill.');
      await tapOn(t, find.text('Apply'));
      expect(find.text('The discount is larger than the bill.'), findsWidgets);
      expect(state(f).billDiscount, isNull);
      expect(state(f).previewSubtotal, 2700);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('with offers off there is no bill discount', (t) async {
      final f = fixture(offers: _Offers()..known = null, sales: _Sales());
      ring(f, _item('1'));
      await openPay(t, f);
      expect(find.byKey(const Key('pay-bill-discount')), findsNothing);
      await complete(t);
      await t.pump(const Duration(seconds: 5));
    });

    test('an approval of the bill discount is for that basket only', () async {
      final f = fixture();
      ring(f, _item('1'), qty: 3);
      cartOf(f).setBillDiscount(
          const BillDiscount(amount: 200, reason: BillDiscountReason.damaged));
      await offersOf(f).ensure();
      cartOf(f).approveBillDiscount('M1');
      Object? sent() => (state(f).buildRequest('S')['billDiscount'] as Map)['authorisedByUid'];
      expect(sent(), 'M1');
      expect(state(f).billDiscountUnapproved, isFalse);
      cartOf(f).setQuantity(state(f).lines.single.localId, 9);
      await offersOf(f).ensure();
      expect(sent(), isNull);
      expect(state(f).billDiscountUnapproved, isTrue);
      final parked = ParkedSale.fromJson((jsonDecode(jsonEncode(ParkedSale.fromCart(state(f),
              id: 'x', sessionUid: 'S', now: DateTime.now())
          .toJson())) as Map).cast<String, dynamic>());
      expect(parked.billDiscount!.amount, 200);
      expect(parked.billDiscount!.reason, BillDiscountReason.damaged);
      expect(parked.billDiscount!.authorisedByUid, isNull);
      cartOf(f).removeLine(state(f).lines.single.localId);
      expect(state(f).billDiscount, isNull);
    });
  });

  group('without internet', () {
    final samples =
        jsonDecode(File('../docs/decisions/0086-offer-samples.json').readAsStringSync()) as Map;
    const single = {'PERCENT_DISCOUNT', 'AMOUNT_DISCOUNT', 'OVERRIDE_PRICE'};
    final rules = (samples['offers'] as Map).cast<String, dynamic>();
    final prices = {for (final p in samples['products'] as List) p['id'].toString(): p['price']};
    var ran = 0;
    for (final s in (samples['samples'] as List).cast<Map>()) {
      final names = (s['offers'] as List).cast<String>();
      // What a till may do itself: single-item price-offs only.
      if (s['billDiscount'] != null ||
          s['quantityPrices'] != null ||
          names.any((n) =>
              !single.contains(rules[n]['effect']) || rules[n]['minThreshold'] != null)) {
        continue;
      }
      ran++;
      test('sample: ${s['name']}', () {
        final f = fixture();
        for (final l in (s['lines'] as List).cast<Map>()) {
          ring(f, _item('${l['productId']}'),
              qty: (l['quantity'] as num).toDouble(),
              at: (prices['${l['productId']}'] as num).toDouble(),
              inclusive: s['priceInclusive'] as bool);
        }
        final q = offlineQuote(
            state(f),
            TillOffers(enabled: true, currency: 'TZS', offers: [
              for (final n in names)
                TillOffer.fromJson({...(rules[n] as Map).cast<String, dynamic>(), 'uid': n, 'name': n})
            ]),
            DateTime.parse(s['at'] as String));
        final want = s['expected'] as Map;
        expect(q.gross, want['gross']);
        expect(q.offerSaving, want['offerSaving']);
        cartOf(f).applyQuote(q, state(f).basketKey);
        final lines = offlineLinesFrom(state(f));
        for (var i = 0; i < lines.length; i++) {
          final w = (want['lines'] as List)[i] as Map;
          final a = lines[i].amounts(0);
          expect([a.net, a.vat, a.gross], [w['net'], w['vat'], w['gross']]);
          expect(lines[i].offerDiscount, w['offerDiscount']);
          expect(lines[i].unitPrice, w['unitPrice']);
        }
      });
    }
    test('some samples ran', () => expect(ran, greaterThan(0)));

    BasketQuote quote(OfflineFixture f, List<TillOffer> offers, {String at = '2026-12-28 10:00'}) =>
        offlineQuote(state(f), TillOffers(enabled: true, currency: 'TZS', offers: offers),
            DateTime.parse(at));

    test('the cheapest one wins; then priority; then the lowest uid', () {
      final f = fixture();
      ring(f, _item('1'), qty: 2);
      String? win(List<TillOffer> o) => quote(f, o).lines.single.offerUid;
      expect(
          win([
            _offer('PERCENT_DISCOUNT', 10, uid: 'A', priority: 9),
            _offer('OVERRIDE_PRICE', 850, uid: 'B'),
            _offer('AMOUNT_DISCOUNT', 100, uid: 'C'),
          ]),
          'B');
      expect(
          win([
            _offer('PERCENT_DISCOUNT', 10, uid: 'A'),
            _offer('AMOUNT_DISCOUNT', 100, uid: 'C', priority: 1),
          ]),
          'C');
      expect(
          win([
            _offer('PERCENT_DISCOUNT', 10, uid: 'B'),
            _offer('PERCENT_DISCOUNT', 10, uid: 'A'),
          ]),
          'A');
      expect(win([_offer('OVERRIDE_PRICE', 1200)]), isNull, reason: 'never dearer');
      expect(win([_offer('BUY_X_GET_Y', 100)]), isNull, reason: 'needs internet');
      expect(quote(f, [_offer('AMOUNT_DISCOUNT', 5000)]).gross, 0, reason: 'never below zero');
    });

    test('only its items, units, dates and currency', () {
      final f = fixture();
      ring(f, _item('1'));
      double off(TillOffer o, {String at = '2026-12-28 10:00'}) =>
          quote(f, [o], at: at).offerSaving;
      expect(off(_offer('PERCENT_DISCOUNT', 10, products: {'2'})), 0);
      expect(off(_offer('PERCENT_DISCOUNT', 10, products: {}, all: true)), 100);
      expect(off(_offer('PERCENT_DISCOUNT', 10, unitId: '99')), 0);
      expect(off(_offer('PERCENT_DISCOUNT', 10, unitId: '2')), 100);
      expect(off(_offer('PERCENT_DISCOUNT', 10, from: '2026-12-29')), 0);
      expect(off(_offer('PERCENT_DISCOUNT', 10, to: '2026-12-28')), 100);
      expect(off(_offer('PERCENT_DISCOUNT', 10, runDays: 2)), 0, reason: 'a Monday');
      expect(
          offlineQuote(state(f),
                  TillOffers(enabled: true, currency: 'USD', offers: [_offer('PERCENT_DISCOUNT', 10)]),
                  DateTime(2026, 12, 28))
              .offerSaving,
          0);
    });

    test('sold for an amount: the same money, more goods', () {
      for (final inclusive in [true, false]) {
        final f = fixture();
        cartOf(f).addProduct(_item('1'), _litre);
        price(f, 1000, inclusive: inclusive);
        expect(cartOf(f).setSaleAmount(state(f).selectedId!, 590), isNull);
        final q = quote(f, [_offer('PERCENT_DISCOUNT', 10, anyUnit: true)]);
        expect(q.gross, 590);
        expect(q.lines.single.quantity,
            closeTo(state(f).lines.single.quantity / 0.9, 0.0002));
        cartOf(f).applyQuote(q, state(f).basketKey);
        final line = offlineLinesFrom(state(f)).single;
        expect(line.amounts(0).gross, 590);
        expect(line.quantity, q.lines.single.quantity);
      }
    });

    Future<OfflineFixture> offline(List<TillOffer> offers) async {
      final cache = OfflineCatalog(MemoryBlobStore());
      await cache.save(CatalogSnapshot(
          companyId: '10',
          branchUid: 'BR1',
          products: {for (final p in [_item('1'), _item('2')]) p.uid: p},
          walkIn: walkIn,
          units: {piece.uid: piece},
          offers: TillOffers(enabled: true, currency: 'TZS', offers: offers)));
      final f = fixture(cache: cache);
      f.reachable = false;
      final ctrl = f.container.read(offlineControllerProvider.notifier)..markSignedInForTest();
      await ctrl.switchOffline();
      return f;
    }

    for (final size in const [Size(360, 700), Size(1024, 768)]) {
      testWidgets('the till applies it itself and says what it cannot, ${size.width.toInt()}',
          (t) async {
        final f = await offline([_offer('PERCENT_DISCOUNT', 10, start: '08:00', end: '19:00')]);
        final ctrl = f.container.read(offlineControllerProvider.notifier);
        ctrl.clock = () => DateTime(2026, 12, 28, 18, 59);
        ring(f, _item('1'), qty: 3);
        await openPay(t, f, size: size, offline: true);
        expect(state(f).previewSubtotal, 2700);
        expect(find.textContaining('simple price offers'), findsOneWidget);
        expect(find.textContaining('You saved'), findsOneWidget);
        final sale = await ctrl.recordSale(
            cart: state(f), tendered: [cash(2700)], ageVerified: false);
        expect(sale.grossTotal, 2700);
        final wire = (sale.toWire()['lines'] as List).single as Map;
        expect(wire['offerUid'], 'O1');
        expect(wire['offerDiscount'], 300);
        expect(wire['unitPrice'], 1000);
        final back = OfflineSale.fromJson(
            (jsonDecode(jsonEncode(sale.toJson())) as Map).cast<String, dynamic>());
        expect(back.lines.single.offerName, 'Offer O1');
        final text = buildReceiptText(
            receipt: offlineReceipt(back, tendered: [cash(2700)], minorUnits: 0),
            companyName: 'Duka', branchName: '', cashierName: '', width: 32, gift: false);
        expect(text, contains('Offer O1'));
        expect(text, matches(RegExp(r'YOU SAVED: +300\.00')));
        // At 19:00 it is over.
        ctrl.clock = () => DateTime(2026, 12, 28, 19);
        await offersOf(f).ensure();
        expect(state(f).previewSubtotal, 3000);
        await t.pumpWidget(const SizedBox());
        await ctrl.signedOut();
        await t.pump(const Duration(seconds: 1));
      });
    }

    test('a till price is never sent as a server price, nor the other way', () async {
      final f = await offline([_offer('PERCENT_DISCOUNT', 10)]);
      ring(f, _item('1'));
      await offersOf(f).ensure();
      expect(state(f).quote!.local, isTrue);
      expect(state(f).buildRequest('S').containsKey('expectedTotal'), isFalse);
      cartOf(f).setBillDiscount(
          const BillDiscount(percent: 5, reason: BillDiscountReason.other));
      expect(offlineBasketProblem(state(f)), isNotNull);
      await f.container.read(offlineControllerProvider.notifier).signedOut();

      final on = fixture();
      ring(on, _item('1'));
      await offersOf(on).ensure();
      expect(state(on).quote!.local, isFalse);
      expect(offlineLinesFrom(state(on)).single.offerDiscount, 0);
    });

    test('offers are kept with the saved prices', () {
      final snap = CatalogSnapshot(
          offers: TillOffers(enabled: true, currency: 'TZS', offers: [
        _offer('PERCENT_DISCOUNT', 10, start: '17:00:00', end: '19:00:00', runDays: 16)
      ]));
      final back = CatalogSnapshot.fromJson(
          (jsonDecode(jsonEncode(snap.toJson())) as Map).cast<String, dynamic>());
      expect(back.offers!.toJson(), snap.offers!.toJson());
      expect(CatalogSnapshot.fromJson(const {}).offers, isNull);
    });
  });

  group('receipts', () {
    test('names the offer, and splits it from other discounts', () {
      final inv = SalesInvoice.fromJson(
          {..._invoiceJson, 'offerSavingAmount': 1000, 'billDiscountAmount': 200});
      final line = InvoiceLine.fromJson({
        'lineNo': 1, 'productName': 'Soap', 'quantity': 3, 'unitPriceAmount': 1000,
        'lineDiscountAmount': 1200, 'promotionName': 'Buy two and get one free this week only',
        'promotionDiscountAmount': 1000, 'grossAmount': 1800,
      });
      final receipt = Receipt(
          invoice: inv, lines: [line], payments: const [], clientTxnId: 'x', tenderedAmount: null);
      final kept = Receipt.fromJson(
          (jsonDecode(jsonEncode(receipt.toJson())) as Map).cast<String, dynamic>());
      for (final width in [32, 42, 48]) {
        String text({bool gift = false}) => buildReceiptText(
            receipt: kept, companyName: 'Duka', branchName: '', cashierName: '', width: width,
            gift: gift);
        expect(text(), contains('Buy two and get'));
        expect(text(), contains('-1,000.00'));
        expect(text(), contains('YOU SAVED:'));
        expect(text(), contains('INCL. BILL DISCOUNT:'));
        expect(text().split('\n').every((l) => l.length <= width), isTrue);
        expect(text(gift: true), isNot(contains('1,000.00')));
        expect(text(), isNot(contains('FISCAL')));
      }
    });

    test('an ordinary receipt is unchanged', () {
      final inv = SalesInvoice.fromJson(_invoiceJson);
      expect(inv.toJson().keys, isNot(contains('offerSavingAmount')));
      expect(inv.toJson().keys, isNot(contains('pointsBalance')));
    });

    test('a restaurant bill shows what the server took off', () {
      final bill = RestaurantBill.fromJson({
        'orderUid': 'O', 'orderNumber': 'R-1', 'currency': 'TZS', 'grossTotal': 1200,
        'offerSaving': 300,
        'lines': [
          {'productName': 'Juice', 'quantity': 1, 'unitPrice': 1200, 'amount': 1200,
            'offerName': 'Happy hour', 'offerSaving': 300}
        ],
      });
      final text =
          buildBillText(bill, companyName: 'X', branchName: '', width: 32);
      expect(text, contains('Happy hour'));
      expect(text, matches(RegExp(r'YOU SAVED: +300\.00')));
    });
  });
}

const _invoiceJson = {
  'id': '1', 'uid': 'INV1', 'invoiceNumber': 'SI-1', 'status': 'FINALISED', 'customerId': '7',
  'currency': 'TZS', 'netTotalAmount': 1000, 'vatTotalAmount': 0, 'grossTotalAmount': 1000,
  'finalisedAt': '2026-12-26T10:00:00Z',
};

BasketQuote _quoteOf(List<Map<String, dynamic>> lines, {double saving = 0, double bill = 0}) =>
    BasketQuote.fromJson({
      'offersEnabled': true,
      'pricedAt': '2026-12-28T10:00:00.123456Z',
      'lines': lines,
      'offerSaving': saving,
      'billDiscountAmount': bill,
      'gross': lines.fold<num>(0, (s, l) => s + (l['gross'] as num)),
    }, receivedAt: DateTime.now());

/// Every item costs 1,000 VAT included, less [percent].
class _Offers implements OfferService {
  TillOffers? known = const TillOffers(enabled: true, currency: 'TZS');
  double percent = 10;
  ApiException? fail;
  ApiException? failOnce;
  void Function()? whileAsking;
  BasketQuote Function(Map<String, dynamic>)? answer;
  final asked = <Map<String, dynamic>>[];

  @override
  Future<TillOffers?> offers(String companyId) async => known;

  @override
  Future<BasketQuote?> quote(Map<String, dynamic> basket) async {
    asked.add(basket);
    whileAsking?.call();
    final e = failOnce ?? fail;
    failOnce = null;
    if (e != null) throw e;
    if (answer != null) return answer!(basket);
    final disc = basket['billDiscount'] as Map?;
    final keep = 1 - ((disc?['percent'] as num?) ?? 0) / 100;
    var saving = 0.0, bill = 0.0;
    final lines = <Map<String, dynamic>>[];
    for (final l in basket['lines'] as List) {
      final value = (l['quantity'] as num) * 1000.0;
      final off = value * percent / 100;
      saving += off;
      bill += (value - off) * (1 - keep);
      lines.add({
        'quantity': l['quantity'], 'unitPrice': 1000, 'priceInclusive': true,
        'priceSource': 'LIST_PRICE',
        if (off > 0) ...{'offerId': '11', 'offerName': 'Ten percent off', 'offerDiscount': off},
        'gross': (value - off) * keep,
      });
    }
    return _quoteOf(lines, saving: saving, bill: bill);
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

class _StepUp implements StepUpService {
  String? permission;
  @override
  Future<AuthorityVerification> verify(
      {required String username,
      required String password,
      required String permissionCode,
      String? correlationId}) async {
    permission = permissionCode;
    return AuthorityVerification(
        authorised: true, permissionCode: permissionCode, message: '',
        authoriserUid: 'MGR-1', authoriserName: 'Jane');
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

class _Sales implements SaleService {
  _Sales({List<String> refuse = const [], this.lose = 0}) : _refuse = [...refuse];
  final List<String> _refuse;
  int lose;
  void Function()? onRefuse;
  final rung = <Map<String, dynamic>>[];
  final keys = <String>[];

  @override
  Future<SalesInvoice> ring(Map<String, dynamic> body,
      {required String idempotencyKey, required String xRequestId}) async {
    rung.add(body);
    keys.add(idempotencyKey);
    if (lose-- > 0) throw ApiException(statusCode: null, isNetwork: true, message: 'down');
    if (_refuse.isNotEmpty) {
      onRefuse?.call();
      final code = _refuse.removeAt(0);
      throw ApiException(
          statusCode: 422, code: 'REJECTED', errorCode: code, message: 'Refused $code');
    }
    return SalesInvoice.fromJson(_invoiceJson);
  }

  @override
  Future<Receipt> loadReceipt(String invoiceUid,
          {required String clientTxnId, double? tenderedAmount}) async =>
      Receipt(
          invoice: SalesInvoice.fromJson(_invoiceJson), lines: const [], payments: const [],
          clientTxnId: clientTxnId, tenderedAmount: tenderedAmount);

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}
