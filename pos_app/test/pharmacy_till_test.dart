import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/config/step_up_policy.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/payment/pending_sale_recovery.dart';
import 'package:pos_app/features/pharmacy/dispensing.dart';
import 'package:pos_app/features/pharmacy/medicine_widgets.dart';
import 'package:pos_app/features/pharmacy/prescription_dialog.dart';
import 'package:pos_app/features/register/pharmacy_register.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pharmacy.dart';
import 'package:pos_app/models/pos_scan.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/step_up.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/offline/offline_models.dart';
import 'package:pos_app/offline/offline_sale.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/services/pharmacy_service.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/services/step_up_service.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/parked_sale_store.dart';
import 'package:pos_app/state/pending_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// Medicines at the till (ERP ADR-0087): search by generic name, equal
/// medicines, prescriptions, the pharmacist and the second person, and no
/// patient detail outside memory and the sealed queue.

Product _medicine(String id, String name, String cls,
        {String generic = 'Amoxicillin', String strength = '500 mg'}) =>
    Product.fromJson({
      'id': id, 'uid': 'P$id', 'code': 'M$id', 'name': name,
      'baseUnitUid': 'U-PCS', 'baseUnitName': 'Capsule',
      'medicine': {
        'genericName': generic, 'strength': strength, 'dosageForm': 'Capsule', 'medicineClass': cls,
      },
    });

final amox = _medicine('20', 'Amoxil', 'PRESCRIPTION');
final amoxB = _medicine('21', 'Ospamox', 'PRESCRIPTION');
final morphine = _medicine('30', 'Morphine 10', 'CONTROLLED', generic: 'Morphine', strength: '10 mg');
final panadol = _medicine('40', 'Panadol', 'GENERAL', generic: 'Paracetamol');

final syrupA = Product.fromJson(const {
  'id': '50', 'uid': 'P50', 'code': 'M50', 'name': 'Cough syrup, adult',
  'baseUnitUid': 'U-PCS', 'baseUnitName': 'Piece',
});
final syrupB = Product.fromJson(const {
  'id': '51', 'uid': 'P51', 'code': 'M51', 'name': 'Cough syrup, child',
  'baseUnitUid': 'U-PCS', 'baseUnitName': 'Piece',
});

const _require = PharmacyPolicy(action: PrescriptionAction.require);

Map<String, dynamic> _rx({
  num allowed = 60, num given = 20, num now = 10, String? next, bool allowEqual = false,
}) => {
      'uid': 'RX1', 'prescriptionNumber': 'RX-0001', 'paperNumber': '77', 'status': 'ACTIVE',
      'patientUid': 'PT1', 'patientName': 'Sara Mfano', 'prescriberName': 'Dr Mfano',
      'prescribedOn': '2026-12-20',
      'lines': [
        {
          'uid': 'RXL1', 'productId': '20', 'productUid': 'P20', 'productName': 'Amoxil',
          'genericName': 'Amoxicillin', 'strength': '500 mg', 'dosageForm': 'Capsule',
          'baseUnitName': 'Capsule', 'allowEqual': allowEqual, 'allowedQty': allowed,
          'dispensedQty': given, 'remainingQty': allowed - given, 'availableNowQty': now,
          'nextSupplyFrom': next,
        }
      ],
    };

const _all = {
  'PHARMACY.PRESCRIPTION.VIEW',
  'PHARMACY.PRESCRIPTION.RECORD',
};

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  OfflineFixture fixture({
    _Catalog? catalog, _Pharmacy? pharmacy, _Sales? sales, _StepUp? stepUp,
    Set<String> also = _all, OfflineCatalog? cache,
  }) {
    final f = OfflineFixture(reachable: true, app: registerApp(also: also), cache: cache, extra: [
      catalogServiceProvider.overrideWithValue(catalog ?? _Catalog()),
      pharmacyServiceProvider.overrideWithValue(pharmacy ?? _Pharmacy()),
      if (sales != null) saleServiceProvider.overrideWithValue(sales),
      if (stepUp != null) stepUpServiceProvider.overrideWithValue(stepUp),
    ]);
    addTearDown(f.dispose);
    f.container.read(cartProvider.notifier).start(customer: walkIn, currency: 'TZS');
    return f;
  }

  CartController cartOf(OfflineFixture f) => f.container.read(cartProvider.notifier);
  CartState state(OfflineFixture f) => f.container.read(cartProvider);

  void ring(OfflineFixture f, Product p, {double qty = 1}) {
    cartOf(f).addProduct(p, piece, quantity: qty);
    cartOf(f).setLinePrice(state(f).selectedId!, 1000);
  }

  Future<void> show(WidgetTester t, OfflineFixture f, Widget child,
      {Size size = const Size(1024, 768), Locale? locale}) async {
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container,
        child: MaterialApp(
            locale: locale,
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            home: Scaffold(body: child))));
    await t.pumpAndSettle();
  }

  Widget button(Future<void> Function(BuildContext, WidgetRef) run) => Consumer(
      builder: (c, ref, _) =>
          ElevatedButton(onPressed: () => run(c, ref), child: const Text('Go')));

  Future<void> tapKey(WidgetTester t, String key) async {
    final f = find.byKey(Key(key));
    await t.ensureVisible(f);
    await t.pumpAndSettle();
    await t.tap(f);
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Future<void> signAs(WidgetTester t, String who) async {
    final dialog = find.byType(AlertDialog);
    final fields = find.descendant(of: dialog, matching: find.byType(EditableText));
    await t.enterText(fields.first, who);
    await t.enterText(fields.last, 'secret');
    await t.tap(find.descendant(of: dialog, matching: find.text('Approve')));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Map<String, dynamic>? dispensing(OfflineFixture f) =>
      state(f).buildRequest('S')['dispensing'] as Map<String, dynamic>?;

  const link = PrescriptionLink(prescriptionUid: 'RX1', lineUid: 'RXL1', number: 'RX-0001');

  group('what the sale says', () {
    test('nothing without prescription medicines', () {
      final f = fixture();
      ring(f, sugar);
      ring(f, panadol);
      expect(state(f).buildRequest('S').containsKey('dispensing'), isFalse);
    });

    test('one entry per product: the prescription line, or the reason', () {
      final f = fixture();
      ring(f, amox);
      ring(f, amoxB, qty: 2);
      ring(f, sugar);
      final covers = CartState.coverageOf([state(f).lines[1]]);
      cartOf(f).setDispensing(Dispensing(
          links: {'20': link},
          reason: ' Known patient ',
          override: DispensingApproval(uid: 'PH1', name: 'P', covers: covers)));
      expect(dispensing(f), {
        'lines': [
          {'productId': '20', 'prescriptionLineUid': 'RXL1'},
          {'productId': '21', 'noPrescriptionReason': 'Known patient'},
        ],
        'authorisedByUid': 'PH1',
      });
      expect(jsonEncode(state(f).buildRequest('S')), isNot(contains('RX-0001')));
    });

    for (final sw in [false, true]) {
      for (final size in const [Size(360, 700), Size(1024, 768)]) {
        testWidgets('the quantity is typed, ${size.width.toInt()} ${sw ? 'sw' : 'en'}', (t) async {
          final f = fixture();
          ring(f, amoxB);
          final id = state(f).lines.single.localId;
          cartOf(f).setDispensing(Dispensing(
              reason: 'x',
              override: DispensingApproval(
                  uid: 'PH1', name: '', covers: CartState.coverageOf(state(f).lines))));
          expect(dispensing(f)!['authorisedByUid'], 'PH1');
          await show(t, f, const PharmacyRegister(), size: size, locale: Locale(sw ? 'sw' : 'en'));
          final cancel = sw ? 'Ghairi' : 'Cancel';
          await tapKey(t, 'qty-$id');
          expect(find.text(cancel), findsOneWidget);
          // A fraction, nothing, zero and a barcode are refused; the box stays.
          for (final bad in ['1.5', '', '0', '-2', '1,5', '6001234567']) {
            await t.enterText(find.byKey(const Key('qty-box')), bad);
            await t.testTextInput.receiveAction(TextInputAction.done);
            await t.pumpAndSettle();
            expect(t.takeException(), isNull);
            expect(find.byType(AlertDialog), findsOneWidget, reason: bad);
            expect(state(f).lines.single.quantity, 1, reason: bad);
          }
          expect(dispensing(f)!['authorisedByUid'], 'PH1');
          await t.enterText(find.byKey(const Key('qty-box')), '21');
          await t.testTextInput.receiveAction(TextInputAction.done);
          await t.pumpAndSettle();
          expect(find.byType(AlertDialog), findsNothing);
          expect(state(f).lines.single.quantity, 21);
          expect(dispensing(f)!.containsKey('authorisedByUid'), isFalse,
              reason: 'the approval was for one');
          await t.tap(find.byIcon(Icons.add).last);
          await t.pumpAndSettle();
          expect(state(f).lines.single.quantity, 22);
          await tapKey(t, 'qty-$id');
          await t.tap(find.text(cancel));
          await t.pumpAndSettle();
          expect(state(f).lines.single.quantity, 22);
          expect(t.takeException(), isNull);
        });
      }
    }

    testWidgets('a fractional unit takes a fraction; a tracked item asks for its numbers',
        (t) async {
      final f = fixture();
      cartOf(f).addProduct(amoxB, Unit(
          id: '9', uid: 'U-L', code: 'L', name: 'Litre', symbol: null, decimalPlaces: 3,
          fractional: true));
      cartOf(f).setLinePrice(state(f).selectedId!, 1000);
      ring(f, Product.fromJson(const {
        'id': '30', 'uid': 'P30', 'code': 'M30', 'name': 'Glucose meter',
        'baseUnitUid': 'U-PCS', 'baseUnitName': 'Piece', 'serialTracked': true, 'stockable': true,
      }));
      final [liquid, meter] = [for (final l in state(f).lines) l.localId];
      expect(state(f).lines.last.product.needsSerials, isTrue);
      await show(t, f, const PharmacyRegister(), size: const Size(360, 700));
      await tapKey(t, 'qty-$liquid');
      await t.enterText(find.byKey(const Key('qty-box')), '0.25');
      await t.tap(find.text('Apply'));
      await t.pumpAndSettle();
      expect(state(f).lines.first.quantity, 0.25);
      await tapKey(t, 'qty-$meter');
      await t.enterText(find.byKey(const Key('qty-box')), '2');
      await t.tap(find.text('Apply'));
      await t.pumpAndSettle();
      expect(state(f).lines.last.quantity, 2);
      expect(find.byKey(const Key('qty-box')), findsNothing);
      expect(find.byType(Dialog), findsOneWidget, reason: 'the serial numbers');
      expect(t.takeException(), isNull);
    });

    test('an approval ends when the medicines change', () {
      final f = fixture();
      ring(f, amoxB);
      ring(f, morphine);
      cartOf(f).setDispensing(Dispensing(
          reason: 'x',
          override: DispensingApproval(
              uid: 'PH1', name: '', covers: CartState.coverageOf([state(f).lines[0]])),
          witness: DispensingApproval(
              uid: 'W1', name: '', covers: CartState.coverageOf([state(f).lines[1]]))));
      expect(dispensing(f)!['authorisedByUid'], 'PH1');
      expect(dispensing(f)!['witnessUid'], 'W1');
      cartOf(f).setQuantity(state(f).lines[0].localId, 3);
      expect(dispensing(f)!.containsKey('authorisedByUid'), isFalse);
      expect(dispensing(f)!['witnessUid'], 'W1');
      cartOf(f).setQuantity(state(f).lines[1].localId, 2);
      expect(dispensing(f)!.containsKey('witnessUid'), isFalse);
    });

    test('the prescription leaves with its medicine, and with the customer', () {
      final f = fixture();
      ring(f, amox);
      ring(f, sugar);
      cartOf(f).setDispensing(const Dispensing(links: {'20': link}, collectedByName: 'A'));
      cartOf(f).removeLine(state(f).lines[0].localId);
      expect(state(f).dispensing.links, isEmpty);
      cartOf(f).removeLine(state(f).lines[0].localId);
      expect(state(f).dispensing.collectedByName, isNull);
      ring(f, amox);
      cartOf(f).setDispensing(const Dispensing(links: {'20': link}));
      cartOf(f).clearLines();
      ring(f, amox);
      expect(dispensing(f), isNull);
    });
  });

  group('what is still needed', () {
    String? problem(OfflineFixture f, PharmacyPolicy? p, {bool pharmacist = false}) =>
        dispensingProblem(state(f), p, isPharmacist: pharmacist);

    test('nothing when off, unknown, or only recording', () {
      final f = fixture();
      ring(f, amox);
      ring(f, morphine);
      expect(problem(f, null), isNull);
      expect(problem(f, const PharmacyPolicy()), isNull);
      expect(problem(f, const PharmacyPolicy(action: PrescriptionAction.record)), isNull);
    });

    test('required: a prescription, or a reason a pharmacist accepts', () {
      final f = fixture();
      ring(f, amox);
      expect(problem(f, _require), contains('Amoxil needs a prescription'));
      cartOf(f).setDispensing(const Dispensing(reason: 'Lost paper'));
      expect(problem(f, _require), 'A pharmacist must accept the reason.');
      expect(problem(f, _require, pharmacist: true), isNull);
      cartOf(f).setDispensing(const Dispensing(links: {'20': link}));
      expect(problem(f, _require), isNull);
    });

    test('controlled: no reason helps; a second person only when asked for', () {
      final f = fixture();
      ring(f, morphine);
      cartOf(f).setDispensing(const Dispensing(reason: 'x'));
      expect(problem(f, _require, pharmacist: true), contains('Morphine 10 is a controlled'));
      cartOf(f).setDispensing(const Dispensing(links: {'30': link}));
      expect(problem(f, _require), isNull);
      expect(
          problem(
              f,
              const PharmacyPolicy(
                  action: PrescriptionAction.record, controlledSecondPerson: true)),
          contains('second person'));
    });
  });

  group('search', () {
    test('a generic match, or an unexplained medicine, needs a choice', () {
      expect(medicinesNeedChoice([amox], 'amoxicillin'), isTrue);
      expect(medicinesNeedChoice([amox, sugar], 'amoxic'), isTrue);
      expect(medicinesNeedChoice([panadol], 'panadol'), isFalse);
      expect(medicinesNeedChoice([sugar], 'sugar'), isFalse);
    });

    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      testWidgets('one generic match still asks at ${size.width.toInt()}', (t) async {
        final catalog = _Catalog(hits: [amox]);
        final f = fixture(catalog: catalog);
        await show(t, f, const PharmacyRegister(), size: size);
        await t.enterText(find.byType(TextField).first, 'amoxicillin');
        await t.testTextInput.receiveAction(TextInputAction.done);
        await t.pumpAndSettle();
        expect(t.takeException(), isNull);
        expect(state(f).lines, isEmpty, reason: 'Enter never adds a generic match');
        expect(find.text('Amoxicillin · 500 mg · Capsule'), findsOneWidget);
        expect(find.text('Needs prescription'), findsOneWidget);
        expect(find.text('12 Capsule in stock'), findsOneWidget);
        await tapKey(t, 'medicine-P20');
        expect(state(f).lines.single.product.uid, 'P20');
        expect(find.text('Equal medicines'), findsOneWidget);
        await t.pump(const Duration(seconds: 1));
      });
    }

    // T10: the first of several used to be added at once.
    for (final typed in ['syrup', 'SYR-9']) {
      testWidgets('several matches for "$typed" are never picked by Enter', (t) async {
        final f = fixture(catalog: _Catalog(hits: [syrupA, syrupB]));
        await show(t, f, const PharmacyRegister(), size: const Size(1024, 529));
        await t.enterText(find.byType(TextField).first, typed);
        await t.testTextInput.receiveAction(TextInputAction.done);
        await t.pumpAndSettle();
        expect(state(f).lines, isEmpty);
        expect(find.byKey(const Key('medicine-P50')), findsOneWidget);
        await tapKey(t, 'medicine-P51');
        expect(state(f).lines.single.product.uid, 'P51');
        await t.pump(const Duration(seconds: 1));
      });
    }

    testWidgets('the exact code among several matches is added at once', (t) async {
      final f = fixture(catalog: _Catalog(hits: [syrupA, syrupB]));
      await show(t, f, const PharmacyRegister());
      await t.enterText(find.byType(TextField).first, syrupB.code);
      await t.testTextInput.receiveAction(TextInputAction.done);
      await t.pumpAndSettle();
      expect(state(f).lines.single.product.uid, 'P51');
      await t.pump(const Duration(seconds: 1));
    });

    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 529)]) {
      testWidgets('the keys on a line fit a finger at ${size.width.toInt()} (T16)', (t) async {
        final f = fixture();
        ring(f, amox);
        await show(t, f, const PharmacyRegister(), size: size);
        final id = state(f).lines.single.localId;
        for (final k in [
          find.ancestor(of: find.byIcon(Icons.remove), matching: find.byType(InkWell)).first,
          find.ancestor(of: find.byIcon(Icons.add).last, matching: find.byType(InkWell)).first,
          find.byKey(Key('qty-$id')),
          find.byKey(Key('unit-$id')),
          find.byKey(const Key('equal-of-P20')),
        ]) {
          expect(t.getSize(k).height, greaterThanOrEqualTo(40));
          expect(t.getSize(k).width, greaterThanOrEqualTo(40));
        }
        expect(t.takeException(), isNull);
        await t.pump(const Duration(seconds: 1));
      });
    }

    testWidgets('a brand name or a full code is added at once', (t) async {
      final f = fixture(catalog: _Catalog(hits: [amox]));
      await show(t, f, const PharmacyRegister());
      for (final typed in ['amoxil', 'm20']) {
        await t.enterText(find.byType(TextField).first, typed);
        await t.testTextInput.receiveAction(TextInputAction.done);
        await t.pumpAndSettle();
      }
      // "amoxil" is not part of "Amoxicillin", so the brand explains the hit.
      expect(state(f).lines.single.quantity, 2);
      await t.pump(const Duration(seconds: 1));
    });

    test('the offline catalogue finds by generic only when asked, and keeps class and rule', () async {
      final snap = CatalogSnapshot(
          companyId: '10',
          branchUid: 'BR1',
          products: {amox.uid: amox, sugar.uid: sugar},
          pharmacyPolicy: _require);
      final again = CatalogSnapshot.fromJson(
          (jsonDecode(jsonEncode(snap.toJson())) as Map).cast<String, dynamic>());
      expect(again.pharmacyPolicy!.action, PrescriptionAction.require);
      expect(again.products['P20']!.medicineClass, MedicineClass.prescription);
      expect(sugar.toJson().containsKey('medicine'), isFalse);
      final c = OfflineCatalog(MemoryBlobStore());
      await c.save(again);
      expect(c.search(q: 'amoxicillin'), isEmpty);
      expect(c.search(q: 'amoxicillin', includeGeneric: true).single.uid, 'P20');
    });
  });

  group('equal medicines', () {
    Future<void> open(WidgetTester t, OfflineFixture f, {Size size = const Size(360, 700)}) async {
      await show(t, f, const PharmacyRegister(), size: size);
      await tapKey(t, 'equal-of-P20');
    }

    testWidgets('shown with in-date stock and price; the choice replaces the line', (t) async {
      final f = fixture();
      ring(f, amox, qty: 3);
      await open(t, f);
      expect(find.text('Ospamox'), findsOneWidget);
      expect(find.text('7 Capsule in stock'), findsOneWidget);
      expect(find.text('1,180.00'), findsOneWidget, reason: 'the price with VAT');
      expect(state(f).lines.single.product.uid, 'P20', reason: 'nothing swaps by itself');
      await tapKey(t, 'equal-P21');
      expect(state(f).lines.single.product.uid, 'P21');
      expect(state(f).lines.single.quantity, 3);
      await t.pump(const Duration(seconds: 5));
    });

    for (final allowed in [true, false]) {
      testWidgets('the prescription ${allowed ? 'follows' : 'does not follow'}', (t) async {
        final f = fixture();
        ring(f, amox);
        cartOf(f).setDispensing(Dispensing(links: {
          '20': PrescriptionLink(prescriptionUid: 'RX1', lineUid: 'RXL1', allowEqual: allowed)
        }));
        await open(t, f);
        await tapKey(t, 'equal-P21');
        expect(state(f).dispensing.links.keys, allowed ? ['21'] : isEmpty);
        await t.pump(const Duration(seconds: 5));
      });
    }
  });

  group('prescription', () {
    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      testWidgets('found by patient, given in part at ${size.width.toInt()}', (t) async {
        final f = fixture();
        await show(t, f, const PharmacyRegister(), size: size);
        await tapKey(t, 'pharm-prescription');
        await t.enterText(find.byKey(const Key('rx-search')), 'sara');
        await t.testTextInput.receiveAction(TextInputAction.search);
        await t.pumpAndSettle();
        await tapKey(t, 'rx-RX1');
        expect(find.text('Allowed 60 · Given 20 · Left 40'), findsOneWidget);
        expect(find.text('Can give now: 10 Capsule'), findsOneWidget);
        await t.enterText(find.byKey(const Key('rx-qty-RXL1')), '11');
        await t.pump();
        expect(find.text('Only 10 can be given now.'), findsOneWidget);
        await t.enterText(find.byKey(const Key('rx-qty-RXL1')), '4');
        await t.pump();
        await tapKey(t, 'rx-use');
        expect(state(f).lines.single.quantity, 4);
        expect(dispensing(f)!['lines'], [
          {'productId': '20', 'prescriptionLineUid': 'RXL1'}
        ]);
        expect(state(f).notes, isNull);
        expect(find.textContaining('Sara'), findsNothing);
        await t.pump(const Duration(seconds: 1));
      });
    }

    testWidgets('covers what is in the basket already, an equal one only if allowed', (t) async {
      for (final allow in [true, false]) {
        final f = fixture(pharmacy: _Pharmacy(rx: _rx(allowEqual: allow)));
        ring(f, amoxB, qty: 2);
        await show(t, f, button((c, ref) => openPrescription(c, ref)));
        await t.tap(find.text('Go'));
        await t.pumpAndSettle();
        await t.enterText(find.byKey(const Key('rx-search')), 'x');
        await t.testTextInput.receiveAction(TextInputAction.search);
        await t.pumpAndSettle();
        await tapKey(t, 'rx-RX1');
        expect(find.textContaining('In the basket: Ospamox, 2'), allow ? findsOneWidget : findsNothing);
        if (allow) {
          await tapKey(t, 'rx-use');
          expect(state(f).lines, hasLength(1));
          expect(state(f).dispensing.links['21']!.lineUid, 'RXL1');
        }
        await t.pumpWidget(const SizedBox());
      }
    });

    testWidgets('a repeat that is not due shows the date and cannot be used', (t) async {
      final f = fixture(pharmacy: _Pharmacy(rx: _rx(now: 0, next: '2027-01-15')));
      await show(t, f, button((c, ref) => openPrescription(c, ref)));
      await t.tap(find.text('Go'));
      await t.pumpAndSettle();
      await t.enterText(find.byKey(const Key('rx-search')), 'x');
      await t.testTextInput.receiveAction(TextInputAction.search);
      await t.pumpAndSettle();
      await tapKey(t, 'rx-RX1');
      expect(find.text('Next supply from 15-01-2027'), findsOneWidget);
      await tapKey(t, 'rx-use');
      expect(state(f).lines, isEmpty);
    });

    for (final size in const [Size(360, 700), Size(1024, 768)]) {
      testWidgets('recorded with a new patient at ${size.width.toInt()}', (t) async {
        final pharmacy = _Pharmacy();
        final f = fixture(pharmacy: pharmacy);
        ring(f, amox, qty: 5);
        await show(t, f, button((c, ref) => openPrescription(c, ref)), size: size);
        await t.tap(find.text('Go'));
        await t.pumpAndSettle();
        await tapKey(t, 'rx-new');
        await tapKey(t, 'rx-save');
        expect(find.text('Choose or add the patient.'), findsOneWidget);
        await tapKey(t, 'rx-patient');
        await tapKey(t, 'patient-new');
        await t.enterText(find.byKey(const Key('patient-name')), 'Sara Mfano');
        await tapKey(t, 'patient-save');
        await t.ensureVisible(find.byKey(const Key('rx-prescriber')));
        await t.enterText(find.byKey(const Key('rx-prescriber')), 'Dr Mfano');
        await t.ensureVisible(find.byKey(const Key('rx-repeats')));
        await t.enterText(find.byKey(const Key('rx-repeats')), '2');
        await tapKey(t, 'rx-save');
        final body = pharmacy.saved.single;
        expect(body['companyId'], '10');
        expect(body['patientUid'], 'PT-NEW');
        expect(body['repeatsAllowed'], 2);
        expect(body['prescribedOn'], matches(r'^\d{4}-\d{2}-\d{2}$'));
        expect(body['lines'], [
          {'productUid': 'P20', 'qtyInBase': 5.0, 'allowEqual': false}
        ]);
        // Straight on to supplying from it.
        await tapKey(t, 'rx-use');
        expect(state(f).dispensing.links['20']!.lineUid, 'RXL1');
      });
    }

    testWidgets('no answer while saving: search first, nothing is sent twice by itself', (t) async {
      final pharmacy = _Pharmacy()..down = true;
      final f = fixture(pharmacy: pharmacy, also: const {'PHARMACY.PRESCRIPTION.RECORD'});
      ring(f, amox);
      await show(t, f, button((c, ref) => openPrescription(c, ref)));
      await t.tap(find.text('Go'));
      await t.pumpAndSettle();
      await tapKey(t, 'rx-patient');
      expect(find.byKey(const Key('patient-search')), findsNothing, reason: 'may not look up');
      await t.enterText(find.byKey(const Key('patient-name')), 'Sara');
      await tapKey(t, 'patient-save');
      expect(find.textContaining('Search for the patient before'), findsOneWidget);
      expect(pharmacy.patientsSent, 1);
    });

    testWidgets('an older server, or no permission: no prescription button', (t) async {
      for (final f in [
        fixture(pharmacy: _Pharmacy(policy: null)),
        fixture(also: const {}),
      ]) {
        await show(t, f, const PharmacyRegister());
        expect(find.byKey(const Key('pharm-prescription')), findsNothing);
        await t.pumpWidget(const SizedBox());
      }
    });
  });

  group('paying', () {
    Future<void> openPay(WidgetTester t, OfflineFixture f,
        {Size size = const Size(1024, 768)}) async {
      await show(t, f, button((c, ref) => openPaymentSheet(c, ref)), size: size);
      await t.tap(find.text('Go'));
      await t.pumpAndSettle();
      expect(t.takeException(), isNull);
    }

    Future<void> complete(WidgetTester t) async {
      await t.ensureVisible(find.text('Complete sale'));
      await t.tap(find.text('Complete sale'));
      await t.pumpAndSettle();
      expect(t.takeException(), isNull);
    }

    testWidgets('no medicines: the rule is not even read', (t) async {
      final pharmacy = _Pharmacy();
      final f = fixture(pharmacy: pharmacy, sales: _Sales());
      ring(f, sugar);
      await openPay(t, f);
      expect(find.text('Complete sale'), findsOneWidget);
      expect(pharmacy.policyReads, 0);
    });

    testWidgets('an older server is paid as before', (t) async {
      final sales = _Sales();
      final f = fixture(pharmacy: _Pharmacy(policy: null), sales: sales);
      ring(f, amox);
      await openPay(t, f);
      await complete(t);
      expect(sales.rung.single.containsKey('dispensing'), isFalse);
      await t.pump(const Duration(seconds: 5));
    });

    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      testWidgets('a reason needs a pharmacist at ${size.width.toInt()}', (t) async {
        final sales = _Sales();
        final stepUp = _StepUp();
        final f = fixture(sales: sales, stepUp: stepUp);
        ring(f, amox);
        await openPay(t, f, size: size);
        expect(find.text('Medicines in this sale'), findsOneWidget);
        expect(find.text('Complete sale'), findsNothing);
        await t.enterText(find.byKey(const Key('disp-reason')), 'Paper lost');
        await t.pump();
        expect(find.text('A pharmacist must accept the reason.'), findsOneWidget);
        await tapKey(t, 'disp-pharmacist');
        await signAs(t, 'jane');
        expect(stepUp.permission, 'PHARMACY.PRESCRIPTION.OVERRIDE');
        await tapKey(t, 'disp-continue');
        await complete(t);
        expect(sales.rung.single['dispensing'], {
          'lines': [
            {'productId': '20', 'noPrescriptionReason': 'Paper lost'}
          ],
          'authorisedByUid': 'MGR-1',
        });
        await t.pump(const Duration(seconds: 5));
      });
    }

    testWidgets('a pharmacist at the till only gives the reason', (t) async {
      final sales = _Sales();
      final f = fixture(sales: sales, also: const {..._all, 'PHARMACY.PRESCRIPTION.OVERRIDE'});
      ring(f, amox);
      await openPay(t, f);
      expect(find.byKey(const Key('disp-pharmacist')), findsNothing);
      await t.enterText(find.byKey(const Key('disp-reason')), 'Paper lost');
      await t.pump();
      await tapKey(t, 'disp-continue');
      await complete(t);
      final d = sales.rung.single['dispensing'] as Map;
      expect(d.containsKey('authorisedByUid'), isFalse);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('controlled: prescription, second person, and who collected it', (t) async {
      final sales = _Sales();
      final stepUp = _StepUp();
      final f = fixture(
          sales: sales,
          stepUp: stepUp,
          pharmacy: _Pharmacy(
              policy: const PharmacyPolicy(
                  action: PrescriptionAction.require, controlledSecondPerson: true)));
      ring(f, morphine);
      cartOf(f).setDispensing(const Dispensing(links: {'30': link}));
      await openPay(t, f, size: const Size(360, 700));
      expect(find.byKey(const Key('disp-reason')), findsNothing, reason: 'no way round it');
      await tapKey(t, 'disp-witness');
      await signAs(t, 'jane');
      expect(stepUp.permission, 'PHARMACY.CONTROLLED.WITNESS');
      await t.ensureVisible(find.byKey(const Key('disp-collector')));
      await t.enterText(find.byKey(const Key('disp-collector')), 'Ali');
      await tapKey(t, 'disp-continue');
      await complete(t);
      expect(sales.rung.single['dispensing'], {
        'lines': [
          {'productId': '30', 'prescriptionLineUid': 'RXL1'}
        ],
        'witnessUid': 'MGR-1',
        'collectedByName': 'Ali',
      });
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('the second person is asked for even with the rule off', (t) async {
      final sales = _Sales();
      final f = fixture(
          sales: sales,
          stepUp: _StepUp(),
          pharmacy: _Pharmacy(policy: const PharmacyPolicy(controlledSecondPerson: true)));
      ring(f, amox);
      ring(f, morphine);
      await openPay(t, f, size: const Size(360, 700));
      expect(find.byKey(const Key('disp-reason')), findsNothing);
      await tapKey(t, 'disp-witness');
      await signAs(t, 'jane');
      await tapKey(t, 'disp-continue');
      await complete(t);
      expect((sales.rung.single['dispensing'] as Map)['witnessUid'], 'MGR-1');
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('refused by the server: said clearly, fixed, sent again under the same key',
        (t) async {
      final sales = _Sales(refuse: ['PRESCRIPTION_REQUIRED']);
      // This till still thinks the rule is off.
      final f = fixture(
          sales: sales,
          also: const {..._all, 'PHARMACY.PRESCRIPTION.OVERRIDE'},
          pharmacy: _Pharmacy(policy: const PharmacyPolicy()));
      ring(f, amox);
      await openPay(t, f, size: const Size(360, 700));
      await complete(t);
      expect(find.text('Refused PRESCRIPTION_REQUIRED'), findsWidgets);
      expect(find.textContaining('Choose the prescription, or give a reason'), findsOneWidget);
      await tapKey(t, 'pay-check-medicines');
      await t.enterText(find.byKey(const Key('disp-reason')), 'Paper lost');
      await t.pump();
      await tapKey(t, 'disp-continue');
      expect(sales.rung, hasLength(2));
      expect(sales.keys.toSet(), hasLength(1));
      expect(sales.rung.last['dispensing'], isNotNull);
      expect(state(f).isEmpty, isTrue);
      await t.pump(const Duration(seconds: 5));
    });

    test('a refusal over a medicine never offers a discount approval', () {
      for (final c in ['PRESCRIPTION_REQUIRED', 'REPEAT_TOO_SOON', 'WITNESS_REQUIRED']) {
        expect(isDispensingRefusal(c), isTrue);
        expect(
            refusalOffersDiscountApproval(
                status: PosSaleFlowStatus.rejected, errorCode: c, hasUnapprovedDiscount: true),
            isFalse);
      }
    });

    test('the approvals ask for the codes the server checks', () {
      expect(kStepUpPolicy[GatedAction.prescriptionOverride]!.permissionCode,
          'PHARMACY.PRESCRIPTION.OVERRIDE');
      expect(kStepUpPolicy[GatedAction.controlledWitness]!.permissionCode,
          'PHARMACY.CONTROLLED.WITNESS');
    });
  });

  group('kept on the till', () {
    const secrets = ['Sara', 'Dr Mfano', 'Paper lost', 'Ali', 'ID-9', 'RX-0001'];
    const full = Dispensing(
      links: {'20': link},
      reason: 'Paper lost',
      collectedByName: 'Ali',
      collectedByIdNo: 'ID-9',
      typed: OfflinePrescription(patientName: 'Sara', prescriberName: 'Dr Mfano'),
    );

    test('a sale on hold keeps the prescription by uid only', () {
      final f = fixture();
      ring(f, amox);
      ring(f, amoxB);
      cartOf(f).setDispensing(full);
      final raw = jsonEncode(ParkedSale.fromCart(state(f),
              id: 'x', sessionUid: 'S', now: DateTime(2026, 12, 26))
          .toJson());
      for (final s in secrets) {
        expect(raw, isNot(contains(s)));
      }
      final back = ParkedSale.fromJson((jsonDecode(raw) as Map).cast<String, dynamic>());
      expect(back.prescriptions['20']!.lineUid, 'RXL1');
      expect(ParkedSale.fromJson(const {'lines': []}).prescriptions, isEmpty);
    });

    PendingSale pending(Map<String, dynamic> body, {String? exchangeOf}) => PendingSale(
        txnId: 'K1', sessionUid: 'SESS1', body: body, startedAt: DateTime.now(),
        amount: 1000, currency: 'TZS', exchangeOf: exchangeOf);

    test('an unfinished sale, or exchange, is stored without them but sent whole', () async {
      final f = fixture();
      ring(f, amox);
      ring(f, amoxB);
      cartOf(f).setDispensing(full);
      final sale = state(f).buildRequest('SESS1');
      for (final body in [sale, <String, dynamic>{'items': <String, dynamic>{}, 'sale': sale}]) {
        final store = PendingSaleStore();
        await store.save(pending(body));
        final raw = (await SharedPreferences.getInstance()).getString('pos.pending_sale')!;
        for (final s in secrets) {
          expect(raw, isNot(contains(s)));
        }
        expect(raw, contains('RXL1'));
        expect((await store.read())!.body, body, reason: 'this run still has it');
        final cold = (await PendingSaleStore().read())!.body;
        expect(dispensingLeftOut(cold), (reason: true, collector: true));
        final again = withDispensingDetails(cold,
            reason: 'Paper lost', collectedByName: 'Ali', collectedByIdNo: 'ID-9');
        expect(jsonDecode(jsonEncode(again)), jsonDecode(jsonEncode(body)));
        await store.clear();
        expect(await store.read(), isNull);
      }
      expect(withoutPrivateDispensing(const {'lines': []}), const {'lines': []});
    });

    testWidgets('after a restart the reason is asked for again before it is sent', (t) async {
      final sales = _Sales();
      final f = fixture(sales: sales);
      ring(f, amoxB);
      cartOf(f).setDispensing(full);
      await PendingSaleStore().save(pending(state(f).buildRequest('SESS1')));
      cartOf(f).clearLines();
      await show(t, f, button((c, ref) => resolvePendingSale(c, ref)));
      await t.tap(find.text('Go'));
      await t.pumpAndSettle();
      await t.tap(find.text('Check sale').last);
      await t.pumpAndSettle();
      await t.tap(find.text('Complete the sale'));
      await t.pumpAndSettle();
      expect(sales.rung, isEmpty);
      await t.enterText(find.byKey(const Key('pending-reason')), 'Lost');
      await t.pump();
      await tapKey(t, 'pending-details-done');
      expect(sales.keys, ['K1']);
      expect(jsonEncode(sales.rung.single), isNot(contains('LeftOut')));
      expect((sales.rung.single['dispensing'] as Map)['lines'], [
        {'productId': '21', 'noPrescriptionReason': 'Lost'}
      ]);
      await t.pump(const Duration(seconds: 5));
    });
  });

  group('without internet', () {
    Future<OfflineFixture> offline({PharmacyPolicy? policy = _require}) async {
      final cache = OfflineCatalog(MemoryBlobStore());
      await cache.save(CatalogSnapshot(
          companyId: '10',
          branchUid: 'BR1',
          products: {amox.uid: amox, morphine.uid: morphine, sugar.uid: sugar},
          walkIn: walkIn,
          units: {piece.uid: piece},
          pharmacyPolicy: policy));
      final f = fixture(cache: cache);
      f.reachable = false;
      final ctrl = f.container.read(offlineControllerProvider.notifier)..markSignedInForTest();
      await ctrl.switchOffline();
      expect(f.container.read(offlineControllerProvider).offline, isTrue);
      return f;
    }

    test('a controlled medicine is refused with a message, whatever the rule', () async {
      final f = await offline(policy: null);
      ring(f, morphine);
      expect(offlineBasketProblem(state(f)),
          'Morphine 10 is a controlled medicine. It cannot be sold without internet.');
      await f.container.read(offlineControllerProvider.notifier).signedOut();
    });

    for (final size in const [Size(360, 700), Size(1024, 768)]) {
      testWidgets('details are typed, sealed and sent at ${size.width.toInt()}', (t) async {
        final f = await offline();
        ring(f, amox);
        await show(t, f, button((c, ref) => openPaymentSheet(c, ref)), size: size);
        await t.tap(find.text('Go'));
        await t.pumpAndSettle();
        expect(find.text('Prescription details'), findsOneWidget);
        expect(find.byKey(const Key('off-rx-skip')), findsNothing);
        await tapKey(t, 'off-rx-done');
        expect(find.text('Enter the patient and the prescriber.'), findsOneWidget);
        await t.ensureVisible(find.byKey(const Key('off-rx-patientName')));
        await t.enterText(find.byKey(const Key('off-rx-patientName')), 'Sara Mfano');
        await t.ensureVisible(find.byKey(const Key('off-rx-prescriberName')));
        await t.enterText(find.byKey(const Key('off-rx-prescriberName')), 'Dr Mfano');
        await tapKey(t, 'off-rx-done');
        expect(state(f).dispensing.typed!.patientName, 'Sara Mfano');

        final sale = await f.container.read(offlineControllerProvider.notifier).recordSale(
            cart: state(f), tendered: [cash(1000)], ageVerified: false);
        expect(sale.toWire()['prescription'],
            {'patientName': 'Sara Mfano', 'prescriberName': 'Dr Mfano'});
        final back = OfflineSale.fromJson(
            (jsonDecode(jsonEncode(sale.toJson())) as Map).cast<String, dynamic>());
        expect(back.copyWith(sessionUid: 'S2').prescription!.prescriberName, 'Dr Mfano');
        expect(jsonEncode(offlineReceipt(sale, tendered: [cash(1000)], minorUnits: 0).toJson()),
            isNot(contains('Mfano')));
        await t.pumpWidget(const SizedBox());
        await f.container.read(offlineControllerProvider.notifier).signedOut();
      });
    }

    testWidgets('when only recording, the details can be skipped; never asked when off', (t) async {
      for (final (policy, asks) in [
        (const PharmacyPolicy(action: PrescriptionAction.record), true),
        (const PharmacyPolicy(), false),
        (null, false),
      ]) {
        final f = await offline(policy: policy);
        ring(f, amox);
        bool? went;
        await show(t, f,
            button((c, ref) async => went = await completeOfflinePrescription(c, ref)));
        await t.tap(find.text('Go'));
        await t.pumpAndSettle();
        if (asks) await tapKey(t, 'off-rx-skip');
        expect(went, isTrue);
        await t.pumpWidget(const SizedBox());
        await f.container.read(offlineControllerProvider.notifier).signedOut();
      }
    });

    test('an ordinary offline sale carries no prescription', () async {
      final f = await offline();
      ring(f, sugar);
      cartOf(f).setDispensing(
          const Dispensing(typed: OfflinePrescription(patientName: 'A', prescriberName: 'B')));
      final sale = await f.container.read(offlineControllerProvider.notifier).recordSale(
          cart: state(f), tendered: [cash(1000)], ageVerified: false);
      expect(sale.toWire().containsKey('prescription'), isFalse);
      await f.container.read(offlineControllerProvider.notifier).signedOut();
    });
  });
}

const _invoiceJson = {
  'id': '1', 'uid': 'INV1', 'invoiceNumber': 'SI-1', 'status': 'FINALISED', 'customerId': '7',
  'currency': 'TZS', 'netTotalAmount': 1000, 'vatTotalAmount': 0, 'grossTotalAmount': 1000,
  'finalisedAt': '2026-12-26T10:00:00Z',
};

class _Catalog implements CatalogService {
  _Catalog({this.hits = const []});
  final List<Product> hits;

  @override
  Future<List<Product>> searchMedicines(String companyId, {required String q, int size = 50}) async =>
      hits;
  @override
  Future<PosScanResult?> scan(String companyId, String code,
          {String? customerUid, String? currency}) async =>
      null;
  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async =>
      throw ApiException(statusCode: 404, message: 'none');
  @override
  Future<Product> getProduct(String uid) async =>
      [amox, amoxB, morphine, panadol].firstWhere((p) => p.uid == uid);
  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      q == 'M20' ? {'20': const StockLevel(quantity: 12)} : const {};
  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      [
        for (final u in productUids)
          ResolvedUnitPrice(
              productUid: u, unitUid: 'U-PCS', status: UnitPriceStatus.resolved,
              amount: 1000, currency: 'TZS', vatInclusive: false)
      ];
  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}

class _Pharmacy implements PharmacyService {
  _Pharmacy({PharmacyPolicy? policy = _require, Map<String, dynamic>? rx})
      : answer = policy,
        rx = rx ?? _rx();
  final PharmacyPolicy? answer;
  final Map<String, dynamic> rx;
  final saved = <Map<String, dynamic>>[];
  int policyReads = 0;
  int patientsSent = 0;
  bool down = false;

  @override
  Future<PharmacyPolicy?> policy(String companyId) async {
    policyReads++;
    return answer;
  }

  @override
  Future<List<EqualMedicine>> equals(String productUid) async => const [
        EqualMedicine(
            productId: '21', productUid: 'P21', code: 'M21', name: 'Ospamox',
            baseUnitName: 'Capsule', inDateQty: 7),
      ];
  @override
  Future<List<Prescription>> prescriptions(String companyId, {String? q}) async =>
      [Prescription.fromJson(rx)];
  @override
  Future<Patient> createPatient(Map<String, dynamic> body) async {
    patientsSent++;
    if (down) throw ApiException(statusCode: null, isNetwork: true, message: 'down');
    return Patient(uid: 'PT-NEW', fullName: body['fullName'] as String);
  }

  @override
  Future<Prescription> createPrescription(Map<String, dynamic> body) async {
    saved.add(body);
    return Prescription.fromJson(rx);
  }

  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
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
  _Sales({List<String> refuse = const []}) : _refuse = [...refuse];
  final List<String> _refuse;
  final rung = <Map<String, dynamic>>[];
  final keys = <String>[];

  @override
  Future<SalesInvoice> ring(Map<String, dynamic> body,
      {required String idempotencyKey, required String xRequestId}) async {
    rung.add(body);
    keys.add(idempotencyKey);
    if (_refuse.isNotEmpty) {
      final code = _refuse.removeAt(0);
      throw ApiException(
          statusCode: 422, code: 'REJECTED', errorCode: code, message: 'Refused $code');
    }
    return SalesInvoice.fromJson(_invoiceJson);
  }

  @override
  Future<PosSaleLookup> lookupByIdempotencyKey(String key) async =>
      PosSaleLookup.fromJson({'idempotencyKey': key, 'verdict': 'NEVER_POSTED'});

  @override
  Future<Receipt> loadReceipt(String invoiceUid,
          {required String clientTxnId, double? tenderedAmount}) async =>
      Receipt(
          invoice: SalesInvoice.fromJson(_invoiceJson), lines: const [], payments: const [],
          clientTxnId: clientTxnId, tenderedAmount: tenderedAmount);

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}
