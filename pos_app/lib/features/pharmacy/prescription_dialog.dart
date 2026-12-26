import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/catalog.dart';
import '../../models/pharmacy.dart';
import '../../models/stock_batch.dart' show batchDate;
import '../../state/app_controller.dart';
import '../../state/basket_pricer.dart';
import '../../state/cart_controller.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../restaurant/sold_out.dart';
import 'medicine_widgets.dart';

/// Whether the signed-in user may work with prescriptions at all.
bool mayUsePrescriptions(WidgetRef ref) {
  final app = ref.read(appControllerProvider);
  return app.can(Perms.prescriptionView) || app.can(Perms.prescriptionRecord);
}

/// Find or record a prescription and supply the basket from it. True when the
/// basket now names one.
Future<bool> openPrescription(BuildContext context, WidgetRef ref) async =>
    await showDialog<bool>(
      context: context,
      barrierDismissible: false,
      builder: (_) => const _PrescriptionDialog(),
    ) ??
    false;

class _PrescriptionDialog extends ConsumerStatefulWidget {
  const _PrescriptionDialog();
  @override
  ConsumerState<_PrescriptionDialog> createState() => _PrescriptionDialogState();
}

class _PrescriptionDialogState extends ConsumerState<_PrescriptionDialog> {
  late final bool _canView = ref.read(appControllerProvider).can(Perms.prescriptionView);
  late final bool _canRecord = ref.read(appControllerProvider).can(Perms.prescriptionRecord);
  late bool _recording = !_canView;
  Prescription? _open;

  @override
  Widget build(BuildContext context) {
    final open = _open;
    if (open != null) {
      return _SupplyView(
        prescription: open,
        onBack: _canView ? () => setState(() => _open = null) : null,
      );
    }
    if (_recording) {
      return _RecordView(
        canSearchPatients: _canView,
        onBack: _canView ? () => setState(() => _recording = false) : null,
        onSaved: (p) => setState(() {
          _recording = false;
          _open = p;
        }),
      );
    }
    return _FindView(
      onOpen: (p) => setState(() => _open = p),
      onNew: _canRecord ? () => setState(() => _recording = true) : null,
    );
  }
}

String _refusal(ApiException e) => e.isUnreachable ? ApiException.unreachableMessage : e.message;

// ------------------------------------------------------------------ find

class _FindView extends ConsumerStatefulWidget {
  const _FindView({required this.onOpen, this.onNew});
  final ValueChanged<Prescription> onOpen;
  final VoidCallback? onNew;

  @override
  ConsumerState<_FindView> createState() => _FindViewState();
}

class _FindViewState extends ConsumerState<_FindView> {
  final _q = TextEditingController();
  List<Prescription>? _found;
  String? _error;
  bool _busy = false;
  int _run = 0;

  @override
  void dispose() {
    _q.dispose();
    super.dispose();
  }

  Future<void> _search() async {
    final q = _q.text.trim();
    if (q.isEmpty) return;
    final run = ++_run;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final rows = await ref
          .read(pharmacyServiceProvider)
          .prescriptions(ref.read(appControllerProvider).context!.companyId, q: q);
      if (mounted && run == _run) setState(() => _found = rows);
    } on ApiException catch (e) {
      if (mounted && run == _run) setState(() => _error = _refusal(e));
    } finally {
      if (mounted && run == _run) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final found = _found;
    return MedicineDialog(
      title: t.pharmPrescriptions,
      actions: widget.onNew == null
          ? null
          : OrbixButton(
              key: const Key('rx-new'),
              label: t.pharmRxNew,
              icon: Icons.add,
              kind: BtnKind.ghost,
              block: true,
              onPressed: widget.onNew),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 12),
        children: [
          Row(children: [
            Expanded(
              child: TextField(
                key: const Key('rx-search'),
                controller: _q,
                autofocus: true,
                textInputAction: TextInputAction.search,
                decoration: InputDecoration(hintText: t.pharmRxSearchHint),
                onSubmitted: (_) => _search(),
              ),
            ),
            IconButton(
                tooltip: t.commonSearch,
                onPressed: _busy ? null : _search,
                icon: const Icon(Icons.search)),
          ]),
          const SizedBox(height: 8),
          if (_busy) const LinearProgressIndicator(minHeight: 2),
          if (_error != null)
            Text(_error!, style: const TextStyle(color: AppColors.danger))
          else if (found != null && found.isEmpty)
            Padding(
                padding: const EdgeInsets.symmetric(vertical: 12),
                child: Text(t.pharmRxNone, style: const TextStyle(color: AppColors.ink3))),
          for (final p in found ?? const <Prescription>[]) _row(p),
        ],
      ),
    );
  }

  Widget _row(Prescription p) {
    final t = context.l10n;
    final valid = batchDate(p.validUntil);
    return InkWell(
      key: Key('rx-${p.uid}'),
      onTap: p.isActive ? () => widget.onOpen(p) : null,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 9),
        child: Row(children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(p.patientName,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                        fontWeight: FontWeight.w600,
                        color: p.isActive ? AppColors.ink : AppColors.ink3)),
                Text(
                    [
                      p.prescriptionNumber,
                      if ((p.paperNumber ?? '').isNotEmpty) t.pharmRxPaper(p.paperNumber!),
                      ?batchDate(p.prescribedOn),
                      if (valid != null) t.pharmRxValidUntil(valid),
                      if (!p.isActive) t.pharmRxCancelled,
                    ].join('  ·  '),
                    style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
                Text(p.lines.map((l) => l.productName).join(', '),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
              ],
            ),
          ),
          if (p.isActive) const Icon(Icons.chevron_right, color: AppColors.ink3),
        ]),
      ),
    );
  }
}

// ---------------------------------------------------------------- supply

/// One prescription line as it will be supplied now.
class _Pick {
  _Pick(this.line, this.inBasket)
      : qty = TextEditingController(text: _plain(line.availableNowQty)),
        on = inBasket != null || line.availableNowQty > 0;

  final PrescriptionLine line;

  /// The basket's product for this line: the same one, or an equal medicine
  /// the prescription allows.
  final CartLine? inBasket;
  final TextEditingController qty;
  bool on;

  static String _plain(double q) => q % 1 == 0 ? q.toStringAsFixed(0) : '$q';
}

class _SupplyView extends ConsumerStatefulWidget {
  const _SupplyView({required this.prescription, this.onBack});
  final Prescription prescription;
  final VoidCallback? onBack;

  @override
  ConsumerState<_SupplyView> createState() => _SupplyViewState();
}

class _SupplyViewState extends ConsumerState<_SupplyView> {
  late final List<_Pick> _picks = _match();
  bool _busy = false;

  List<_Pick> _match() {
    final basket = ref.read(cartProvider).activeLines;
    final used = <String>{};
    CartLine? find(bool Function(CartLine) test) {
      for (final l in basket) {
        if (!used.contains(l.product.id) && test(l)) {
          used.add(l.product.id);
          return l;
        }
      }
      return null;
    }

    final own = {
      for (final l in widget.prescription.lines)
        l.uid: find((b) => b.product.uid == l.productUid)
    };
    return [
      for (final l in widget.prescription.lines)
        _Pick(
            l,
            own[l.uid] ??
                (l.allowEqual
                    ? find((b) =>
                        b.product.medicine?.sameAs(l.genericName, l.strength, l.dosageForm) ??
                        false)
                    : null)),
    ];
  }

  @override
  void dispose() {
    for (final p in _picks) {
      p.qty.dispose();
    }
    super.dispose();
  }

  double _basketQty(CartLine l) => ref
      .read(cartProvider)
      .activeLines
      .where((x) => x.product.id == l.product.id)
      .fold(0.0, (s, x) => s + x.baseQuantity);

  /// Why this line cannot be supplied as entered, or null.
  String? _problem(_Pick p) {
    if (!p.on) return null;
    final q = p.inBasket == null ? double.tryParse(p.qty.text.trim()) ?? 0 : _basketQty(p.inBasket!);
    if (q <= 0) return context.l10n.pharmRxNeedQty;
    if (q > p.line.availableNowQty + 0.000001) {
      return context.l10n.pharmRxTooMuch(medicineQty(p.line.availableNowQty));
    }
    return null;
  }

  Future<void> _use() async {
    if (_busy) return;
    setState(() => _busy = true);
    final cart = ref.read(cartProvider.notifier);
    final app = ref.read(appControllerProvider);
    try {
      // Read every medicine first, so a failure leaves the basket untouched.
      final adds = <({Product product, Unit unit, double qty, _Pick pick})>[];
      for (final p in _picks.where((p) => p.on && p.inBasket == null)) {
        final product = await ref.read(catalogServiceProvider).getProduct(p.line.productUid);
        if (!mounted) return;
        final unit = app.unitsByUid[product.baseUnitUid];
        final qty = double.parse(p.qty.text.trim());
        final problem = unit == null
            ? context.l10n.pharmNoUsableUnit(product.name)
            : quantityProblem(unit, qty);
        if (problem != null) {
          showToast(context, problem);
          return;
        }
        if (stoppedBySoldOut(context, ref, product)) return;
        adds.add((product: product, unit: unit!, qty: qty, pick: p));
      }
      PrescriptionLink link(PrescriptionLine l) => PrescriptionLink(
          prescriptionUid: widget.prescription.uid,
          lineUid: l.uid,
          number: widget.prescription.prescriptionNumber,
          allowEqual: l.allowEqual);
      final links = <String, PrescriptionLink>{
        for (final p in _picks)
          if (p.on && p.inBasket != null) p.inBasket!.product.id: link(p.line)
      };
      final added = <String>[];
      for (final a in adds) {
        cart.addProduct(a.product, a.unit, quantity: a.qty);
        final id = ref.read(cartProvider).selectedId;
        if (id != null) added.add(id);
        links[a.product.id] = link(a.pick.line);
      }
      final d = ref.read(cartProvider).dispensing;
      cart.setDispensing(d.copyWith(
          links: {...d.links, ...links}, typed: OfflinePrescription.of(widget.prescription)));
      if (added.isNotEmpty) await ref.read(basketPricerProvider).price(lineIds: added);
      if (mounted) Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (mounted) showToast(context, _refusal(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final p = widget.prescription;
    final ready = _picks.any((x) => x.on) && _picks.every((x) => _problem(x) == null);
    final valid = batchDate(p.validUntil);
    return MedicineDialog(
      title: t.pharmRxLinked(p.prescriptionNumber),
      actions: Row(children: [
        if (widget.onBack != null) ...[
          OrbixButton(
              label: t.commonBack, kind: BtnKind.ghost, onPressed: _busy ? null : widget.onBack),
          const SizedBox(width: 10),
        ],
        Expanded(
          child: OrbixButton(
              key: const Key('rx-use'),
              label: t.pharmRxUse,
              block: true,
              busy: _busy,
              onPressed: ready && !_busy ? _use : null),
        ),
      ]),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 12),
        children: [
          Text(p.patientName, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
          Text(
              [
                p.prescriberName,
                if ((p.facilityName ?? '').isNotEmpty) p.facilityName!,
                ?batchDate(p.prescribedOn),
                if (valid != null) t.pharmRxValidUntil(valid),
              ].join('  ·  '),
              style: const TextStyle(fontSize: 12.5, color: AppColors.ink3)),
          const Divider(height: 20),
          for (final x in _picks) _line(x),
        ],
      ),
    );
  }

  Widget _line(_Pick x) {
    final t = context.l10n;
    final l = x.line;
    final unit = l.baseUnitName ?? '';
    final can = l.availableNowQty > 0;
    final next = batchDate(l.nextSupplyFrom);
    final problem = _problem(x);
    final medicine = describeMedicine(l.genericName, l.strength, l.dosageForm);
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Checkbox(
            key: Key('rx-line-${l.uid}'),
            value: x.on,
            onChanged: _busy || (!can && !x.on) ? null : (v) => setState(() => x.on = v ?? false),
          ),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l.productName, style: const TextStyle(fontWeight: FontWeight.w600)),
                if (medicine.isNotEmpty)
                  Text(medicine, style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
                if ((l.directions ?? '').isNotEmpty)
                  Text(l.directions!, style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
                Text(
                    t.pharmRxQty(medicineQty(l.allowedQty), medicineQty(l.dispensedQty),
                        medicineQty(l.remainingQty)),
                    style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
                Text(
                    next != null && !can
                        ? t.pharmRxNext(next)
                        : t.pharmRxNow('${medicineQty(l.availableNowQty)} $unit'.trim()),
                    style: TextStyle(
                        fontSize: 12.5,
                        fontWeight: FontWeight.w700,
                        color: can ? AppColors.payD : AppColors.warn)),
                if (x.inBasket != null)
                  Text(
                      t.pharmRxInBasket(
                          '${x.inBasket!.product.name}, ${medicineQty(_basketQty(x.inBasket!))} $unit'
                              .trim()),
                      style: const TextStyle(fontSize: 12.5, color: AppColors.brandD))
                else if (x.on)
                  Padding(
                    padding: const EdgeInsets.only(top: 6),
                    child: SizedBox(
                      width: 150,
                      child: TextField(
                        key: Key('rx-qty-${l.uid}'),
                        controller: x.qty,
                        enabled: !_busy,
                        keyboardType: const TextInputType.numberWithOptions(decimal: true),
                        inputFormatters: [decimalInputFormatter],
                        decoration: InputDecoration(
                            isDense: true, labelText: t.pharmRxGive, suffixText: unit),
                        onChanged: (_) => setState(() {}),
                      ),
                    ),
                  ),
                if (problem != null)
                  Text(problem, style: const TextStyle(fontSize: 12, color: AppColors.danger)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------- record

class _NewLine {
  _NewLine(this.product, {double qty = 0})
      : qty = TextEditingController(text: qty > 0 ? _Pick._plain(qty) : '');
  final Product product;
  final TextEditingController qty;
  final directions = TextEditingController();
  bool allowEqual = false;

  void dispose() {
    qty.dispose();
    directions.dispose();
  }
}

class _RecordView extends ConsumerStatefulWidget {
  const _RecordView({required this.canSearchPatients, required this.onSaved, this.onBack});
  final bool canSearchPatients;
  final ValueChanged<Prescription> onSaved;
  final VoidCallback? onBack;

  @override
  ConsumerState<_RecordView> createState() => _RecordViewState();
}

class _RecordViewState extends ConsumerState<_RecordView> {
  Patient? _patient;
  final _prescriber = TextEditingController();
  final _regNo = TextEditingController();
  final _facility = TextEditingController();
  final _paper = TextEditingController();
  final _repeats = TextEditingController(text: '0');
  final _interval = TextEditingController();
  DateTime _date = DateTime.now();
  DateTime? _valid;
  late final List<_NewLine> _lines = _fromBasket();
  bool _busy = false;
  String? _error;

  List<_NewLine> _fromBasket() {
    final cart = ref.read(cartProvider);
    final qty = <String, double>{};
    final products = <String, Product>{};
    for (final l in cart.activeLines) {
      if (l.product.medicine == null || cart.dispensing.links.containsKey(l.product.id)) continue;
      products[l.product.id] = l.product;
      qty.update(l.product.id, (q) => q + l.baseQuantity, ifAbsent: () => l.baseQuantity);
    }
    return [for (final p in products.values) _NewLine(p, qty: qty[p.id]!)];
  }

  @override
  void dispose() {
    for (final c in [_prescriber, _regNo, _facility, _paper, _repeats, _interval]) {
      c.dispose();
    }
    for (final l in _lines) {
      l.dispose();
    }
    super.dispose();
  }

  static String _iso(DateTime d) =>
      '${d.year}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  Future<void> _save() async {
    if (_busy) return;
    final t = context.l10n;
    final lines = [
      for (final l in _lines)
        if ((double.tryParse(l.qty.text.trim()) ?? 0) > 0) l
    ];
    final problem = _patient == null
        ? t.pharmRxNeedPatient
        : _prescriber.text.trim().isEmpty
            ? t.pharmRxNeedPrescriber
            : lines.isEmpty || lines.length != _lines.length
                ? t.pharmRxNeedLines
                : null;
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }
    String? opt(TextEditingController c) => c.text.trim().isEmpty ? null : c.text.trim();
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final saved = await ref.read(pharmacyServiceProvider).createPrescription({
        'companyId': ref.read(appControllerProvider).context!.companyId,
        'patientUid': _patient!.uid,
        'paperNumber': ?opt(_paper),
        'prescriberName': _prescriber.text.trim(),
        'prescriberRegNo': ?opt(_regNo),
        'facilityName': ?opt(_facility),
        'prescribedOn': _iso(_date),
        if (_valid != null) 'validUntil': _iso(_valid!),
        'repeatsAllowed': int.tryParse(_repeats.text.trim()) ?? 0,
        'repeatIntervalDays': ?int.tryParse(_interval.text.trim()),
        'lines': [
          for (final l in lines)
            {
              'productUid': l.product.uid,
              'directions': ?opt(l.directions),
              'qtyInBase': double.parse(l.qty.text.trim()),
              'allowEqual': l.allowEqual,
            }
        ],
      });
      if (mounted) widget.onSaved(saved);
    } on ApiException catch (e) {
      if (mounted) {
        // It may have been saved: look before saving a second one.
        setState(() => _error = e.isAmbiguousWrite ? t.pharmRxUnknownOutcome : e.message);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pickPatient() async {
    final p = await showDialog<Patient>(
        context: context, builder: (_) => _PatientDialog(canSearch: widget.canSearchPatients));
    if (p != null && mounted) setState(() => _patient = p);
  }

  Future<void> _addMedicine() async {
    final p = await showDialog<Product>(context: context, builder: (_) => const _FindMedicine());
    if (p == null || !mounted || _lines.any((l) => l.product.uid == p.uid)) return;
    setState(() => _lines.add(_NewLine(p)));
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return MedicineDialog(
      title: t.pharmRxNewTitle,
      maxWidth: 640,
      actions: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Text(_error!,
                  key: const Key('rx-error'),
                  style: const TextStyle(color: AppColors.danger, fontSize: 12.5)),
            ),
          Row(children: [
            if (widget.onBack != null) ...[
              OrbixButton(
                  label: t.commonBack,
                  kind: BtnKind.ghost,
                  onPressed: _busy ? null : widget.onBack),
              const SizedBox(width: 10),
            ],
            Expanded(
              child: OrbixButton(
                  key: const Key('rx-save'),
                  label: t.commonSave,
                  block: true,
                  busy: _busy,
                  onPressed: _busy ? null : _save),
            ),
          ]),
        ],
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            OutlinedButton.icon(
              key: const Key('rx-patient'),
              onPressed: _busy ? null : _pickPatient,
              icon: const Icon(Icons.personal_injury_outlined, size: 18),
              label: Text(
                  _patient == null ? t.pharmPatientFind : '${t.pharmPatient}: ${_patient!.fullName}',
                  overflow: TextOverflow.ellipsis),
            ),
            const SizedBox(height: 10),
            _text('rx-prescriber', _prescriber, t.pharmPrescriber, 200),
            _pair(_text('rx-reg', _regNo, t.pharmRegNo, 60),
                _text('rx-facility', _facility, t.pharmFacility, 200)),
            _pair(_text('rx-paper', _paper, t.pharmPaperNo, 60),
                DateBox(label: t.pharmRxDate, value: _date, onPicked: (d) => setState(() => _date = d ?? _date))),
            _pair(
                DateBox(
                    label: t.pharmRxValid,
                    value: _valid,
                    future: true,
                    onPicked: (d) => setState(() => _valid = d)),
                _text('rx-repeats', _repeats, t.pharmRxRepeats, 2, digits: true)),
            _text('rx-interval', _interval, t.pharmRxInterval, 3, digits: true),
            const SizedBox(height: 4),
            SectionLabel(t.pharmRxMedicines),
            for (final l in _lines) _medicine(l),
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton.icon(
                  key: const Key('rx-add-medicine'),
                  onPressed: _busy ? null : _addMedicine,
                  icon: const Icon(Icons.add, size: 18),
                  label: Text(t.pharmRxAddMedicine)),
            ),
          ],
        ),
      ),
    );
  }

  Widget _pair(Widget a, Widget b) => LayoutBuilder(
      builder: (context, box) => box.maxWidth < 440
          ? Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [a, b])
          : Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Expanded(child: a),
              const SizedBox(width: 12),
              Expanded(child: b),
            ]));

  Widget _text(String key, TextEditingController c, String label, int max, {bool digits = false}) =>
      Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: TextField(
          key: Key(key),
          controller: c,
          enabled: !_busy,
          keyboardType: digits ? TextInputType.number : null,
          inputFormatters: [
            LengthLimitingTextInputFormatter(max),
            if (digits) FilteringTextInputFormatter.digitsOnly,
          ],
          decoration: InputDecoration(labelText: label, isDense: true),
        ),
      );

  Widget _medicine(_NewLine l) {
    final t = context.l10n;
    return Container(
      margin: const EdgeInsets.only(top: 8),
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
          color: AppColors.panel2,
          borderRadius: AppRadii.brSm,
          border: Border.all(color: AppColors.line)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(children: [
            Expanded(
                child: Text(l.product.name, style: const TextStyle(fontWeight: FontWeight.w600))),
            IconButton(
              tooltip: t.commonRemove,
              visualDensity: VisualDensity.compact,
              onPressed: _busy ? null : () => setState(() => _lines.remove(l)),
              icon: const Icon(Icons.close, size: 16),
            ),
          ]),
          _pair(
              _text('rx-new-qty-${l.product.uid}', l.qty,
                  t.pharmRxQtyUnit(l.product.baseUnitName ?? ''), 9),
              _text('rx-new-dir-${l.product.uid}', l.directions, t.pharmRxDirections, 255)),
          CheckboxListTile(
            dense: true,
            contentPadding: EdgeInsets.zero,
            controlAffinity: ListTileControlAffinity.leading,
            value: l.allowEqual,
            onChanged: _busy ? null : (v) => setState(() => l.allowEqual = v ?? false),
            title: Text(t.pharmRxAllowEqual),
          ),
        ],
      ),
    );
  }
}

/// A date that is picked from a calendar.
class DateBox extends StatelessWidget {
  const DateBox(
      {super.key, required this.label, required this.value, required this.onPicked, this.future = false});
  final String label;
  final DateTime? value;
  final ValueChanged<DateTime?> onPicked;
  final bool future;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: InkWell(
          onTap: () async {
            final now = DateTime.now();
            final d = await showDatePicker(
              context: context,
              initialDate: value ?? now,
              firstDate: DateTime(now.year - 2),
              lastDate: future ? DateTime(now.year + 3) : now,
            );
            if (d != null) onPicked(d);
          },
          child: InputDecorator(
            isEmpty: value == null,
            decoration: InputDecoration(
                labelText: label, isDense: true, suffixIcon: const Icon(Icons.event, size: 18)),
            child: value == null ? null : Text(batchDate(value!.toIso8601String()) ?? ''),
          ),
        ),
      );
}

// --------------------------------------------------------------- patient

class _PatientDialog extends ConsumerStatefulWidget {
  const _PatientDialog({required this.canSearch});
  final bool canSearch;
  @override
  ConsumerState<_PatientDialog> createState() => _PatientDialogState();
}

class _PatientDialogState extends ConsumerState<_PatientDialog> {
  final _q = TextEditingController();
  final _name = TextEditingController();
  final _phone = TextEditingController();
  late bool _adding = !widget.canSearch;
  List<Patient>? _found;
  String? _error;
  bool _busy = false;

  @override
  void dispose() {
    _q.dispose();
    _name.dispose();
    _phone.dispose();
    super.dispose();
  }

  String get _company => ref.read(appControllerProvider).context!.companyId;

  Future<void> _run(Future<void> Function() work, {bool write = false}) async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
    } on ApiException catch (e) {
      if (mounted) {
        setState(() => _error = write && e.isAmbiguousWrite
            ? context.l10n.pharmPatientUnknownOutcome
            : _refusal(e));
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _search() {
    final q = _q.text.trim();
    if (q.isEmpty) return;
    _run(() async {
      final rows = await ref.read(pharmacyServiceProvider).patients(_company, q);
      if (mounted) setState(() => _found = rows.where((p) => p.isActive).toList());
    });
  }

  void _add() {
    final name = _name.text.trim();
    if (name.isEmpty) return;
    _run(() async {
      final p = await ref.read(pharmacyServiceProvider).createPatient({
        'companyId': _company,
        'fullName': name,
        if (_phone.text.trim().isNotEmpty) 'phone': _phone.text.trim(),
      });
      if (mounted) Navigator.pop(context, p);
    }, write: true);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final found = _found;
    return MedicineDialog(
      title: _adding ? t.pharmPatientNew : t.pharmPatientFind,
      maxWidth: 460,
      actions: _adding
          ? OrbixButton(
              key: const Key('patient-save'),
              label: t.commonSave,
              block: true,
              busy: _busy,
              onPressed: _busy ? null : _add)
          : OrbixButton(
              key: const Key('patient-new'),
              label: t.pharmPatientNew,
              icon: Icons.person_add_alt,
              kind: BtnKind.ghost,
              block: true,
              onPressed: () => setState(() {
                    _adding = true;
                    _name.text = _q.text.trim();
                  })),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(20, 4, 20, 12),
        children: [
          if (_adding) ...[
            TextField(
                key: const Key('patient-name'),
                controller: _name,
                autofocus: true,
                textCapitalization: TextCapitalization.words,
                inputFormatters: [LengthLimitingTextInputFormatter(200)],
                decoration: InputDecoration(labelText: t.pharmPatientName)),
            const SizedBox(height: 10),
            TextField(
                key: const Key('patient-phone'),
                controller: _phone,
                keyboardType: TextInputType.phone,
                inputFormatters: [LengthLimitingTextInputFormatter(40)],
                decoration: InputDecoration(labelText: t.pharmPatientPhone)),
          ] else ...[
            Row(children: [
              Expanded(
                child: TextField(
                  key: const Key('patient-search'),
                  controller: _q,
                  autofocus: true,
                  textInputAction: TextInputAction.search,
                  decoration: InputDecoration(hintText: t.pharmPatientSearchHint),
                  onSubmitted: (_) => _search(),
                ),
              ),
              IconButton(
                  tooltip: t.commonSearch,
                  onPressed: _busy ? null : _search,
                  icon: const Icon(Icons.search)),
            ]),
            if (found != null && found.isEmpty)
              Padding(
                  padding: const EdgeInsets.symmetric(vertical: 12),
                  child:
                      Text(t.pharmPatientNone, style: const TextStyle(color: AppColors.ink3))),
            for (final p in found ?? const <Patient>[])
              ListTile(
                key: Key('patient-${p.uid}'),
                contentPadding: EdgeInsets.zero,
                title: Text(p.fullName),
                subtitle: Text([
                  if ((p.phone ?? '').isNotEmpty) p.phone!,
                  ?batchDate(p.birthDate),
                ].join('  ·  ')),
                onTap: () => Navigator.pop(context, p),
              ),
          ],
          if (_busy)
            const Padding(
                padding: EdgeInsets.only(top: 8), child: LinearProgressIndicator(minHeight: 2)),
          if (_error != null)
            Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text(_error!, style: const TextStyle(color: AppColors.danger))),
        ],
      ),
    );
  }
}

/// Finds one medicine to write on a prescription.
class _FindMedicine extends ConsumerStatefulWidget {
  const _FindMedicine();
  @override
  ConsumerState<_FindMedicine> createState() => _FindMedicineState();
}

class _FindMedicineState extends ConsumerState<_FindMedicine> {
  final _q = TextEditingController();
  List<Product>? _found;
  String? _error;
  bool _busy = false;

  @override
  void dispose() {
    _q.dispose();
    super.dispose();
  }

  Future<void> _search() async {
    final q = _q.text.trim();
    if (q.isEmpty || _busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final rows = await ref
          .read(catalogServiceProvider)
          .searchMedicines(ref.read(appControllerProvider).context!.companyId, q: q, size: 30);
      if (mounted) setState(() => _found = rows);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = _refusal(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final found = _found;
    return MedicineDialog(
      title: t.pharmRxAddMedicine,
      maxWidth: 460,
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.only(bottom: 12),
        children: [
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20),
            child: TextField(
              key: const Key('rx-medicine-search'),
              controller: _q,
              autofocus: true,
              textInputAction: TextInputAction.search,
              decoration: InputDecoration(
                  hintText: t.pharmMedicineSearchHint,
                  suffixIcon: IconButton(
                      tooltip: t.commonSearch,
                      onPressed: _search,
                      icon: const Icon(Icons.search))),
              onSubmitted: (_) => _search(),
            ),
          ),
          if (_busy) const LinearProgressIndicator(minHeight: 2),
          if (_error != null || (found?.isEmpty ?? false))
            Padding(
                padding: const EdgeInsets.fromLTRB(20, 12, 20, 0),
                child: Text(_error ?? t.regNoMatch(_q.text.trim()),
                    style:
                        TextStyle(color: _error == null ? AppColors.ink3 : AppColors.danger))),
          for (final p in found ?? const <Product>[])
            MedicineTile(
              key: Key('rx-medicine-${p.uid}'),
              name: p.name,
              detail: p.medicine?.describe ?? p.code,
              medicineClass: p.medicineClass,
              onTap: () => Navigator.pop(context, p),
            ),
        ],
      ),
    );
  }
}
