import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/config/step_up_policy.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/pharmacy.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/pending_sale_store.dart';
import '../../state/pharmacy_policy.dart';
import '../../widgets/ui.dart';
import '../auth/approval_dialog.dart';
import 'medicine_widgets.dart';
import 'prescription_dialog.dart';

// ERP ADR-0087: what a basket with medicines still needs before it is paid.
// Inert for a basket without prescription or controlled medicines.

const int _reasonMax = 255;
const int _collectorMax = 200;
const int _idMax = 60;

/// What stops [cart] from being paid under [policy], or null. [isPharmacist]:
/// the signed-in user may allow a sale without a prescription.
String? dispensingProblem(CartState cart, PharmacyPolicy? policy, {required bool isPharmacist}) {
  final t = L10n.ui;
  if (cart.restrictedMedicines.isEmpty) return null;
  if (policy == null) return null;
  final links = cart.dispensing.links;
  final without = cart.medicinesWithoutPrescription;
  final reason = cart.dispensing.reason?.trim() ?? '';
  if (policy.action == PrescriptionAction.require) {
    for (final l in cart.controlledMedicines) {
      if (!links.containsKey(l.product.id)) return t.pharmControlledNeedsRx(l.product.name);
    }
    if (without.isNotEmpty && reason.isEmpty) {
      return t.pharmNeedsRx(without.first.product.name);
    }
  }
  if (policy.action != PrescriptionAction.off &&
      without.isNotEmpty &&
      reason.isNotEmpty &&
      !isPharmacist &&
      cart.validOverride == null) {
    return t.pharmNeedsPharmacist;
  }
  // Its own switch: asked for even while prescriptions are not.
  if (policy.controlledSecondPerson &&
      cart.controlledMedicines.isNotEmpty &&
      cart.validWitness == null) {
    return t.pharmSecondPersonNeeded;
  }
  return null;
}

/// Makes sure the basket's medicines may be paid for, asking for what is
/// missing. True when the sale may go on. No network and no question for a
/// basket without such medicines.
Future<bool> completeDispensing(BuildContext context, WidgetRef ref) async {
  if (ref.read(cartProvider).restrictedMedicines.isEmpty) return true;
  final policy = await ref.read(pharmacyPolicyProvider).read();
  if (!context.mounted) return false;
  final isPharmacist = ref.read(appControllerProvider).can(Perms.prescriptionOverride);
  if (dispensingProblem(ref.read(cartProvider), policy, isPharmacist: isPharmacist) == null) {
    return true;
  }
  return showDispensingSheet(context, ref, policy: policy);
}

/// Opens the medicines of the basket after the server refused the sale with
/// [code], asking for exactly that even when this till's copy of the rule was
/// older. True when the cashier wants to try again.
Future<bool> fixDispensing(BuildContext context, WidgetRef ref, String code) async {
  final reader = ref.read(pharmacyPolicyProvider)..forget();
  var policy = await reader.read();
  if (!context.mounted) return false;
  final cart = ref.read(cartProvider.notifier);
  final d = ref.read(cartProvider).dispensing;
  policy = PharmacyPolicy(
    action: code == kPrescriptionRequired || code == kControlledPrescriptionRequired
        ? PrescriptionAction.require
        : (policy == null || policy.action == PrescriptionAction.off)
            ? PrescriptionAction.record
            : policy.action,
    controlledSecondPerson: code == kWitnessRequired || (policy?.controlledSecondPerson ?? false),
  );
  if (code == kWitnessRequired) cart.setDispensing(d.copyWith(clearWitness: true));
  if (code == kOverrideNotAccepted) cart.setDispensing(d.copyWith(clearOverride: true));
  return showDispensingSheet(context, ref, policy: policy);
}

/// What the cashier can do about a refusal with [code], under the server's words.
String dispensingHint(AppLocalizations t, String code) => switch (code) {
      kPrescriptionRequired => t.pharmHintRequired,
      kControlledPrescriptionRequired => t.pharmHintControlled,
      kOverrideNotAccepted => t.pharmHintOverride,
      kWitnessRequired => t.pharmHintWitness,
      kPrescriptionQuantity => t.pharmHintQuantity,
      kRepeatTooSoon => t.pharmHintTooSoon,
      _ => t.pharmHintNotValid,
    };

/// The medicines of the basket and how each is supplied.
Future<bool> showDispensingSheet(BuildContext context, WidgetRef ref,
        {required PharmacyPolicy? policy}) async =>
    await showDialog<bool>(
      context: context,
      barrierDismissible: false,
      builder: (_) => _DispensingSheet(policy: policy),
    ) ??
    false;

class _DispensingSheet extends ConsumerStatefulWidget {
  const _DispensingSheet({required this.policy});
  final PharmacyPolicy? policy;
  @override
  ConsumerState<_DispensingSheet> createState() => _DispensingSheetState();
}

class _DispensingSheetState extends ConsumerState<_DispensingSheet> {
  late final TextEditingController _reason;
  late final TextEditingController _collector;
  late final TextEditingController _collectorId;

  @override
  void initState() {
    super.initState();
    final d = ref.read(cartProvider).dispensing;
    _reason = TextEditingController(text: d.reason ?? '');
    _collector = TextEditingController(text: d.collectedByName ?? '');
    _collectorId = TextEditingController(text: d.collectedByIdNo ?? '');
  }

  @override
  void dispose() {
    _reason.dispose();
    _collector.dispose();
    _collectorId.dispose();
    super.dispose();
  }

  bool get _isPharmacist => ref.read(appControllerProvider).can(Perms.prescriptionOverride);

  void _keepTyped() {
    final cart = ref.read(cartProvider.notifier);
    cart.setDispensing(ref.read(cartProvider).dispensing.copyWith(
        reason: _reason.text.trim(),
        collectedByName: _collector.text.trim(),
        collectedByIdNo: _collectorId.text.trim()));
  }

  Future<void> _approve(GatedAction action) async {
    _keepTyped();
    final cart = ref.read(cartProvider);
    final witness = action == GatedAction.controlledWitness;
    final lines = witness ? cart.controlledMedicines : cart.medicinesWithoutPrescription;
    final covers = CartState.coverageOf(lines);
    final approval = await showManagerApproval(context, ref,
        action: action,
        detail: [
          for (final l in lines)
            '${l.product.name} × ${medicineQty(l.quantity)} ${l.unit.name}',
          if (!witness) _reason.text.trim(),
        ].join('\n'));
    if (approval == null || !mounted) return;
    final uid = approval.authoriserUid?.trim() ?? '';
    if (uid.isEmpty) {
      showToast(context, context.l10n.payApprovalNotApplied);
      return;
    }
    final stamp = DispensingApproval(uid: uid, name: approval.approverLabel, covers: covers);
    final d = ref.read(cartProvider).dispensing;
    ref
        .read(cartProvider.notifier)
        .setDispensing(witness ? d.copyWith(witness: stamp) : d.copyWith(override: stamp));
  }

  Future<void> _prescription() async {
    _keepTyped();
    await openPrescription(context, ref);
  }

  void _unlink(String productId) {
    final d = ref.read(cartProvider).dispensing;
    ref
        .read(cartProvider.notifier)
        .setDispensing(d.copyWith(links: {...d.links}..remove(productId)));
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final cart = ref.watch(cartProvider);
    final d = cart.dispensing;
    final problem = dispensingProblem(cart, widget.policy, isPharmacist: _isPharmacist);
    final without = widget.policy?.action == PrescriptionAction.off
        ? const <CartLine>[]
        : cart.medicinesWithoutPrescription;
    final controlled = cart.controlledMedicines;
    final override = cart.validOverride;
    final witness = cart.validWitness;
    final canRx = mayUsePrescriptions(ref);
    final seen = <String>{};
    return MedicineDialog(
      title: t.pharmDispTitle,
      actions: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (problem != null)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Text(problem,
                  key: const Key('disp-problem'),
                  style: const TextStyle(
                      color: AppColors.danger, fontSize: 12.5, fontWeight: FontWeight.w600)),
            ),
          OrbixButton(
            key: const Key('disp-continue'),
            label: t.commonContinue,
            block: true,
            onPressed: problem != null
                ? null
                : () {
                    _keepTyped();
                    Navigator.pop(context, true);
                  },
          ),
        ],
      ),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 12),
        children: [
          for (final l in cart.restrictedMedicines)
            if (seen.add(l.product.id))
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 6),
                child: Row(children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(l.product.name, style: const TextStyle(fontWeight: FontWeight.w600)),
                        const SizedBox(height: 3),
                        Wrap(spacing: 8, runSpacing: 4, children: [
                          MedicineBadge(l.product.medicineClass),
                          if (d.links[l.product.id] case final link?)
                            Text(t.pharmRxLinked(link.number ?? '✓'),
                                style: const TextStyle(
                                    fontSize: 12,
                                    fontWeight: FontWeight.w700,
                                    color: AppColors.payD)),
                        ]),
                      ],
                    ),
                  ),
                  if (d.links.containsKey(l.product.id))
                    IconButton(
                        key: Key('disp-unlink-${l.product.uid}'),
                        tooltip: t.commonRemove,
                        onPressed: () => _unlink(l.product.id),
                        icon: const Icon(Icons.link_off, size: 18, color: AppColors.ink3)),
                ]),
              ),
          const SizedBox(height: 6),
          if (canRx)
            OrbixButton(
                key: const Key('disp-prescription'),
                label: t.pharmPrescription,
                icon: Icons.description_outlined,
                kind: BtnKind.ghost,
                block: true,
                onPressed: _prescription)
          else
            Text(t.pharmNoRxAccess, style: const TextStyle(fontSize: 12.5, color: AppColors.ink3)),
          if (without.isNotEmpty) ...[
            const Divider(height: 24),
            SectionLabel(t.pharmNoReason),
            const SizedBox(height: 6),
            TextField(
              key: const Key('disp-reason'),
              controller: _reason,
              minLines: 1,
              maxLines: 3,
              inputFormatters: [LengthLimitingTextInputFormatter(_reasonMax)],
              decoration:
                  InputDecoration(labelText: t.pharmReasonLabel, hintText: t.pharmReasonHint),
              onChanged: (_) {
                // The pharmacist approved another reason.
                final now = ref.read(cartProvider).dispensing;
                ref.read(cartProvider.notifier).setDispensing(now
                    .copyWith(clearOverride: true)
                    .copyWith(reason: _reason.text.trim()));
              },
            ),
            if (!_isPharmacist) ...[
              const SizedBox(height: 8),
              if (override != null)
                _Approved(t.payApprovedBy(override.name))
              else
                OrbixButton(
                    key: const Key('disp-pharmacist'),
                    label: t.pharmPharmacistApprove,
                    icon: Icons.verified_user_outlined,
                    kind: BtnKind.ghost,
                    block: true,
                    onPressed: (d.reason ?? '').isEmpty
                        ? null
                        : () => _approve(GatedAction.prescriptionOverride)),
            ],
          ],
          if (controlled.isNotEmpty) ...[
            const Divider(height: 24),
            if (widget.policy?.controlledSecondPerson ?? false) ...[
              SectionLabel(t.pharmSecondPerson),
              const SizedBox(height: 6),
              if (witness != null)
                _Approved(t.payApprovedBy(witness.name))
              else
                OrbixButton(
                    key: const Key('disp-witness'),
                    label: t.pharmSecondPerson,
                    icon: Icons.group_outlined,
                    kind: BtnKind.ghost,
                    block: true,
                    onPressed: () => _approve(GatedAction.controlledWitness)),
              const SizedBox(height: 12),
            ],
            TextField(
                key: const Key('disp-collector'),
                controller: _collector,
                textCapitalization: TextCapitalization.words,
                inputFormatters: [LengthLimitingTextInputFormatter(_collectorMax)],
                decoration: InputDecoration(labelText: t.pharmCollectedBy)),
            const SizedBox(height: 10),
            TextField(
                key: const Key('disp-collector-id'),
                controller: _collectorId,
                inputFormatters: [LengthLimitingTextInputFormatter(_idMax)],
                decoration: InputDecoration(labelText: t.pharmCollectedId)),
          ],
        ],
      ),
    );
  }
}

class _Approved extends StatelessWidget {
  const _Approved(this.text);
  final String text;
  @override
  Widget build(BuildContext context) => Row(children: [
        const Icon(Icons.check_circle, size: 18, color: AppColors.payD),
        const SizedBox(width: 8),
        Expanded(
            child: Text(text,
                style: const TextStyle(fontWeight: FontWeight.w600, color: AppColors.payD))),
      ]);
}

// --------------------------------------------------------------- offline

/// Asks for the prescription details of an offline sale (ERP ADR-0087). True
/// when the sale may go on. What is typed stays in memory until the sale is
/// sealed in the queue.
Future<bool> completeOfflinePrescription(BuildContext context, WidgetRef ref) async {
  if (ref.read(cartProvider).restrictedMedicines.isEmpty) return true;
  final policy = await ref.read(pharmacyPolicyProvider).read();
  if (!context.mounted) return false;
  if (policy == null || policy.action == PrescriptionAction.off) return true;
  return typeOfflinePrescription(context, ref,
      required: policy.action == PrescriptionAction.require);
}

Future<bool> typeOfflinePrescription(BuildContext context, WidgetRef ref,
    {required bool required}) async {
  final typed = await showDialog<OfflinePrescription>(
    context: context,
    barrierDismissible: false,
    builder: (_) => _OfflinePrescriptionDialog(
        initial: ref.read(cartProvider).dispensing.typed ?? const OfflinePrescription(),
        required: required),
  );
  if (typed == null) return false;
  final cart = ref.read(cartProvider.notifier);
  cart.setDispensing(ref.read(cartProvider).dispensing.copyWith(typed: typed));
  return true;
}

class _OfflinePrescriptionDialog extends StatefulWidget {
  const _OfflinePrescriptionDialog({required this.initial, required this.required});
  final OfflinePrescription initial;
  final bool required;
  @override
  State<_OfflinePrescriptionDialog> createState() => _OfflinePrescriptionDialogState();
}

class _OfflinePrescriptionDialogState extends State<_OfflinePrescriptionDialog> {
  late final Map<String, TextEditingController> _c = {
    for (final k in _fields) k: TextEditingController(text: '${widget.initial.toJson()[k] ?? ''}'),
  };
  late DateTime? _date = DateTime.tryParse(widget.initial.prescribedOn ?? '');
  String? _error;

  static const _fields = [
    'patientName',
    'patientPhone',
    'prescriberName',
    'prescriberRegNo',
    'facilityName',
    'paperNumber',
    'collectedByName',
    'collectedByIdNo',
  ];

  @override
  void dispose() {
    for (final c in _c.values) {
      c.dispose();
    }
    super.dispose();
  }

  void _done() {
    final d = _date;
    final typed = OfflinePrescription.fromJson({
      for (final e in _c.entries) e.key: e.value.text.trim(),
      if (d != null) 'prescribedOn': d.toIso8601String().substring(0, 10),
    });
    if (!typed.complete) {
      setState(() => _error = context.l10n.pharmOffNeedNames);
      return;
    }
    Navigator.pop(context, typed);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    Widget field(String key, String label, int max) => Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: TextField(
            key: Key('off-rx-$key'),
            controller: _c[key],
            keyboardType: key == 'patientPhone' ? TextInputType.phone : null,
            inputFormatters: [LengthLimitingTextInputFormatter(max)],
            decoration: InputDecoration(labelText: label, isDense: true),
          ),
        );
    return MedicineDialog(
      title: t.pharmOffTitle,
      actions: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (_error != null)
            Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: Text(_error!, style: const TextStyle(color: AppColors.danger))),
          OrbixButton(
              key: const Key('off-rx-done'),
              label: t.commonContinue,
              block: true,
              onPressed: _done),
          if (!widget.required)
            TextButton(
                key: const Key('off-rx-skip'),
                onPressed: () => Navigator.pop(context, const OfflinePrescription()),
                child: Text(t.pharmOffSkip)),
        ],
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(t.pharmOffBody, style: const TextStyle(fontSize: 12.5, color: AppColors.ink2)),
            const SizedBox(height: 12),
            field('patientName', t.pharmPatientName, 200),
            field('patientPhone', t.pharmPatientPhone, 40),
            field('prescriberName', t.pharmPrescriber, 200),
            field('prescriberRegNo', t.pharmRegNo, 60),
            field('facilityName', t.pharmFacility, 200),
            field('paperNumber', t.pharmPaperNo, 60),
            DateBox(
                label: t.pharmRxDate, value: _date, onPicked: (d) => setState(() => _date = d)),
            field('collectedByName', t.pharmCollectedBy, 200),
            field('collectedByIdNo', t.pharmCollectedId, 60),
          ],
        ),
      ),
    );
  }
}

// --------------------------------------------------------------- pending

/// The body of an unfinished sale, ready to send. After a restart the reason
/// and the collector's name are gone (they are never kept on the till), so they
/// are asked for again. Null when the cashier backed out.
Future<Map<String, dynamic>?> completePendingBody(
    BuildContext context, Map<String, dynamic> body) async {
  final missing = dispensingLeftOut(body);
  if (!missing.reason && !missing.collector) return body;
  final typed = await showDialog<({String reason, String name, String id})>(
    context: context,
    barrierDismissible: false,
    builder: (_) => _PendingDetails(reason: missing.reason, collector: missing.collector),
  );
  if (typed == null) return null;
  String? some(String s) => s.isEmpty ? null : s;
  return withDispensingDetails(body,
      reason: some(typed.reason),
      collectedByName: some(typed.name),
      collectedByIdNo: some(typed.id));
}

class _PendingDetails extends StatefulWidget {
  const _PendingDetails({required this.reason, required this.collector});
  final bool reason;
  final bool collector;
  @override
  State<_PendingDetails> createState() => _PendingDetailsState();
}

class _PendingDetailsState extends State<_PendingDetails> {
  final _reason = TextEditingController();
  final _name = TextEditingController();
  final _id = TextEditingController();

  @override
  void dispose() {
    _reason.dispose();
    _name.dispose();
    _id.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final ready = !widget.reason || _reason.text.trim().isNotEmpty;
    return MedicineDialog(
      title: t.pharmPendingTitle,
      maxWidth: 440,
      actions: OrbixButton(
          key: const Key('pending-details-done'),
          label: t.commonContinue,
          block: true,
          onPressed: ready
              ? () => Navigator.pop(context, (
                    reason: _reason.text.trim(),
                    name: _name.text.trim(),
                    id: _id.text.trim(),
                  ))
              : null),
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 12),
        children: [
          if (widget.reason)
            TextField(
                key: const Key('pending-reason'),
                controller: _reason,
                inputFormatters: [LengthLimitingTextInputFormatter(_reasonMax)],
                decoration:
                    InputDecoration(labelText: t.pharmReasonLabel, hintText: t.pharmReasonHint),
                onChanged: (_) => setState(() {})),
          if (widget.collector) ...[
            const SizedBox(height: 10),
            TextField(
                controller: _name,
                inputFormatters: [LengthLimitingTextInputFormatter(_collectorMax)],
                decoration: InputDecoration(labelText: t.pharmCollectedBy)),
            const SizedBox(height: 10),
            TextField(
                controller: _id,
                inputFormatters: [LengthLimitingTextInputFormatter(_idMax)],
                decoration: InputDecoration(labelText: t.pharmCollectedId)),
          ],
        ],
      ),
    );
  }
}
