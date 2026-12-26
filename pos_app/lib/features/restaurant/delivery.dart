import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/json.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/enums.dart';
import '../../models/restaurant.dart';
import '../../services/restaurant_service.dart';
import '../../state/app_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/pending_money_store.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import 'money_entry.dart';
import 'tips.dart';

/// Delivery orders, riders and the money they bring back (ERP ADR-0085 C-3, C-4).

String deliveryStatusName(DeliveryStatus s, AppLocalizations t) => switch (s) {
      DeliveryStatus.preparing => t.dlvPreparing,
      DeliveryStatus.out => t.dlvOut,
      DeliveryStatus.delivered => t.dlvDelivered,
      DeliveryStatus.returned => t.dlvReturned,
    };

/// Who, where, how much for the trip and who carries it. With [order], changes
/// that delivery (the name is changed on the order itself). Null = backed out.
Future<({String name, DeliveryInfo info})?> askDelivery(BuildContext context,
        {required List<Rider> riders, required String currency, double usualFee = 0,
        RestaurantOrder? order}) =>
    showDialog<({String name, DeliveryInfo info})>(
      context: context,
      builder: (_) => _DeliveryForm(
          riders: riders, currency: currency, usualFee: usualFee, order: order),
    );

class _DeliveryForm extends StatefulWidget {
  const _DeliveryForm(
      {required this.riders, required this.currency, required this.usualFee, this.order});
  final List<Rider> riders;
  final String currency;
  final double usualFee;
  final RestaurantOrder? order;
  @override
  State<_DeliveryForm> createState() => _DeliveryFormState();
}

String _plain(double v) => v.toStringAsFixed(v % 1 == 0 ? 0 : 2);

class _DeliveryFormState extends State<_DeliveryForm> {
  DeliveryInfo? get _was => widget.order?.delivery;
  final _name = TextEditingController();
  late final _phone = TextEditingController(text: _was?.phone);
  late final _address = TextEditingController(text: _was?.address);
  late final _fee = TextEditingController(text: _plain(_was?.feeAmount ?? widget.usualFee));
  late String? _rider = _was?.riderUid;
  String? _problem;

  @override
  void dispose() {
    for (final c in [_name, _phone, _address, _fee]) {
      c.dispose();
    }
    super.dispose();
  }

  void _save() {
    final t = context.l10n;
    final name = _name.text.trim();
    if (widget.order == null && name.isEmpty) return setState(() => _problem = t.dlvNameNeeded);
    if (_phone.text.trim().isEmpty) return setState(() => _problem = t.dlvPhoneNeeded);
    if (_address.text.trim().isEmpty) return setState(() => _problem = t.dlvAddressNeeded);
    Navigator.pop(context, (
      name: name,
      info: DeliveryInfo(
          phone: _phone.text,
          address: _address.text,
          feeAmount: double.tryParse(_fee.text.trim()) ?? 0,
          riderUid: _rider),
    ));
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final riders = widget.riders.where((r) => r.active || r.uid == _rider).toList();
    // A rider taken off the list since stays shown on this order.
    if (_rider != null && !riders.any((r) => r.uid == _rider)) {
      riders.add(Rider(uid: _rider!, name: _was?.riderName ?? ''));
    }
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(widget.order == null ? t.dlvNew : t.dlvChange),
      content: SizedBox(
        width: 440,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (widget.order == null) ...[
                OrbixField(
                    label: t.dlvCustomerName,
                    controller: _name,
                    autofocus: true,
                    inputFormatters: [LengthLimitingTextInputFormatter(120)]),
                const SizedBox(height: 10),
              ],
              OrbixField(
                  label: t.bookPhone,
                  controller: _phone,
                  keyboardType: TextInputType.phone,
                  inputFormatters: [LengthLimitingTextInputFormatter(30)]),
              const SizedBox(height: 10),
              OrbixField(
                  label: t.dlvAddress,
                  controller: _address,
                  inputFormatters: [LengthLimitingTextInputFormatter(500)]),
              const SizedBox(height: 10),
              OrbixField(
                  label: t.dlvFee(widget.currency),
                  controller: _fee,
                  keyboardType: const TextInputType.numberWithOptions(decimal: true),
                  inputFormatters: [decimalInputFormatter]),
              const SizedBox(height: 12),
              DropdownButtonFormField<String?>(
                initialValue: _rider,
                isExpanded: true,
                decoration: InputDecoration(labelText: t.dlvRider),
                items: [
                  DropdownMenuItem<String?>(value: null, child: Text(t.dlvRiderLater)),
                  for (final r in riders)
                    DropdownMenuItem<String?>(
                        value: r.uid, child: Text(r.name, overflow: TextOverflow.ellipsis)),
                ],
                onChanged: (v) => _rider = v,
              ),
              if (_problem != null) ...[
                const SizedBox(height: 10),
                MoneyNotice(_problem!, refused: true),
              ],
            ],
          ),
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
        OrbixButton(
            label: widget.order == null ? t.dlvStart : t.commonSave, onPressed: _save),
      ],
    );
  }
}

/// Asks who carries it. Null when backed out.
Future<String?> pickRider(BuildContext context, List<Rider> riders) => showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.dlvWhichRider),
        content: SizedBox(
          width: 340,
          child: SingleChildScrollView(
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              if (riders.isEmpty)
                Text(context.l10n.dlvNoRiders, style: const TextStyle(color: AppColors.ink2)),
              for (final r in riders)
                ListTile(
                  leading: const Icon(Icons.two_wheeler),
                  title: Text(r.name),
                  subtitle: (r.phone ?? '').isEmpty ? null : Text(r.phone!),
                  onTap: () => Navigator.pop(context, r.uid),
                ),
            ]),
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonCancel)),
        ],
      ),
    );

/// Every unpaid delivery and today's. Returns the order to open, if one was
/// chosen. [restricted] says whether an order holds age-restricted items.
Future<RestaurantOrder?> showDeliveries(BuildContext context,
        {required Future<bool> Function(RestaurantOrder) restricted}) =>
    showDialog<RestaurantOrder>(
        context: context, builder: (_) => _DeliveriesDialog(restricted: restricted));

class _DeliveriesDialog extends ConsumerStatefulWidget {
  const _DeliveriesDialog({required this.restricted});
  final Future<bool> Function(RestaurantOrder) restricted;
  @override
  ConsumerState<_DeliveriesDialog> createState() => _DeliveriesDialogState();
}

class _DeliveriesDialogState extends ConsumerState<_DeliveriesDialog> {
  List<RestaurantOrder>? _orders;
  List<Rider> _riders = const [];
  String? _error;
  bool _busy = false;

  RestaurantService get _svc => ref.read(restaurantServiceProvider);

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final orders = await _svc.listDeliveries();
      final riders = await _svc.listRiders();
      if (!mounted) return;
      setState(() {
        _orders = _sorted(orders ?? const []);
        _riders = riders ?? const [];
        _error = orders == null ? context.l10n.dlvNotOffered : null;
      });
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  /// Still to go out first, then on the road, then the finished ones.
  static List<RestaurantOrder> _sorted(List<RestaurantOrder> all) {
    int rank(RestaurantOrder o) {
      if (o.status == OrderStatus.paid || o.status == OrderStatus.cancelled) return 9;
      return o.delivery?.status.index ?? 0;
    }

    return [...all]..sort((a, b) {
        final r = rank(a) - rank(b);
        return r != 0 ? r : a.orderNumber.compareTo(b.orderNumber);
      });
  }

  Future<void> _step(Future<RestaurantOrder> Function() action, String done) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await action();
      if (mounted) showToast(context, done, ok: true);
    } on ApiException catch (e) {
      if (mounted) showToast(context, serverSentence(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
    if (mounted) await _load();
  }

  Future<void> _out(RestaurantOrder o) async {
    String? rider;
    if (o.delivery?.riderUid == null) {
      rider = await pickRider(context, _riders.where((r) => r.active).toList());
      if (rider == null || !mounted) return;
    }
    await _step(() => _svc.deliveryOut(o.uid, riderUid: rider),
        context.l10n.dlvOutSaved(o.orderNumber));
  }

  Future<void> _returned(RestaurantOrder o) async {
    final t = context.l10n;
    final reason = await askMoneyReason(context,
        title: t.dlvReturnedTitle(o.orderNumber),
        action: t.dlvCameBack,
        hint: t.dlvReturnedHint);
    if (reason == null || !mounted) return;
    await _step(() => _svc.deliveryReturned(o.uid, reason), t.dlvReturnedSaved(o.orderNumber));
  }

  Future<void> _change(RestaurantOrder o) async {
    final answer = await askDelivery(context,
        riders: _riders, currency: ref.read(appControllerProvider).currency, order: o);
    if (answer == null || !mounted) return;
    await _step(() => _svc.changeDelivery(o.uid, answer.info), context.l10n.dlvSaved);
  }

  Future<void> _money() async {
    await takeRiderMoney(context, ref, restricted: widget.restricted);
    if (mounted) await _load();
  }

  Future<void> _editRiders() async {
    await showDialog<void>(context: context, builder: (_) => const _RidersDialog());
    if (mounted) await _load();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final app = ref.watch(appControllerProvider);
    final screen = MediaQuery.sizeOf(context);
    final phone = screen.width < 600;
    final orders = _orders;
    return Dialog(
      insetPadding: EdgeInsets.all(phone ? 8 : 32),
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: BoxConstraints(maxWidth: 760, maxHeight: screen.height),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(children: [
                Expanded(
                    child: Text(t.dlvTitle,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
                IconButton(
                    tooltip: t.commonRefresh,
                    onPressed: _busy ? null : _load,
                    icon: const Icon(Icons.refresh)),
                IconButton(
                    tooltip: t.commonClose,
                    onPressed: _busy ? null : () => Navigator.pop(context),
                    icon: const Icon(Icons.close)),
              ]),
              Wrap(spacing: 8, runSpacing: 8, children: [
                if (app.shift != null && app.can(Perms.saleCreate))
                  OrbixButton(
                      label: t.dlvMoneyFromRider,
                      icon: Icons.payments_outlined,
                      onPressed: _busy ? null : _money),
                if (app.can(Perms.restaurantSetupManage))
                  OrbixButton(
                      label: t.dlvRiders,
                      icon: Icons.two_wheeler,
                      kind: BtnKind.ghost,
                      onPressed: _busy ? null : _editRiders),
              ]),
              const SizedBox(height: 8),
              Expanded(
                child: _error != null
                    ? Center(
                        child: Column(mainAxisSize: MainAxisSize.min, children: [
                        Text(_error!, textAlign: TextAlign.center),
                        const SizedBox(height: 10),
                        OrbixButton(
                            label: t.commonTryAgain, kind: BtnKind.ghost, onPressed: _load),
                      ]))
                    : orders == null
                        ? const Center(child: CircularProgressIndicator())
                        : orders.isEmpty
                            ? Center(
                                child: Text(t.dlvNone,
                                    style: const TextStyle(color: AppColors.ink3)))
                            : ListView.separated(
                                itemCount: orders.length,
                                separatorBuilder: (_, _) => const Divider(height: 1),
                                itemBuilder: (_, i) => _row(orders[i])),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _row(RestaurantOrder o) {
    final t = context.l10n;
    final d = o.delivery ?? const DeliveryInfo();
    final paid = o.status == OrderStatus.paid;
    final cancelled = o.status == OrderStatus.cancelled;
    final live = !paid && !cancelled;
    final canGo = !cancelled &&
        (d.status == DeliveryStatus.preparing);
    final more = <(String, VoidCallback)>[
      if (live) (t.dlvOpenOrder, () => Navigator.pop(context, o)),
      if (live) (t.dlvChange, () => _change(o)),
      if (!cancelled && (d.status == DeliveryStatus.out))
        (t.dlvCameBack, () => _returned(o)),
    ];
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                    [
                      o.orderNumber,
                      if ((o.customerName ?? '').isNotEmpty) o.customerName!,
                    ].join(' · '),
                    style: const TextStyle(fontWeight: FontWeight.w700)),
                Text([d.phone, d.address].where((s) => s.isNotEmpty).join(' · '),
                    style: const TextStyle(fontSize: 12.5, color: AppColors.ink2)),
                Text(
                    [
                      cancelled
                          ? t.dlvCancelled
                          : deliveryStatusName(d.status, t),
                      if ((d.riderName ?? '').isNotEmpty) d.riderName!,
                      if (paid) t.dlvPaid,
                      if (live && o.billedTotal != null) formatAmount(o.billedTotal!),
                    ].join(' · '),
                    style: TextStyle(
                        fontSize: 12.5,
                        fontWeight: FontWeight.w700,
                        color: switch (d.status) {
                          DeliveryStatus.out => AppColors.warn,
                          DeliveryStatus.delivered => AppColors.ok,
                          DeliveryStatus.returned => AppColors.danger,
                          _ => AppColors.ink3,
                        })),
              ],
            ),
          ),
          if (canGo)
            OrbixButton(label: t.dlvSendOut, onPressed: _busy ? null : () => _out(o)),
          if (!cancelled && d.status == DeliveryStatus.out)
            OrbixButton(
                label: t.dlvDelivered,
                onPressed: _busy
                    ? null
                    : () => _step(() => _svc.deliveryDelivered(o.uid),
                        t.dlvDeliveredSaved(o.orderNumber))),
          if (more.isNotEmpty)
            PopupMenuButton<int>(
              tooltip: t.dlvMore,
              enabled: !_busy,
              onSelected: (i) => more[i].$2(),
              itemBuilder: (_) => [
                for (var i = 0; i < more.length; i++)
                  PopupMenuItem(value: i, child: Text(more[i].$1)),
              ],
            ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------- riders

/// The branch's riders, for someone who may set the restaurant up.
class _RidersDialog extends ConsumerStatefulWidget {
  const _RidersDialog();
  @override
  ConsumerState<_RidersDialog> createState() => _RidersDialogState();
}

class _RidersDialogState extends ConsumerState<_RidersDialog> {
  final _name = TextEditingController();
  final _phone = TextEditingController();
  List<Rider> _riders = const [];
  Rider? _editing;
  bool _busy = false;

  RestaurantService get _svc => ref.read(restaurantServiceProvider);

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _name.dispose();
    _phone.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final riders = await _svc.listRiders();
      if (mounted) setState(() => _riders = riders ?? const []);
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    }
  }

  Future<void> _save({Rider? toggle}) async {
    final name = toggle?.name ?? _name.text.trim();
    if (name.isEmpty) return showToast(context, context.l10n.dlvRiderNameNeeded);
    setState(() => _busy = true);
    try {
      await _svc.saveRider(
          uid: toggle?.uid ?? _editing?.uid,
          name: name,
          phone: toggle?.phone ?? _phone.text,
          active: toggle == null ? _editing?.active ?? true : !toggle.active);
      if (!mounted) return;
      if (toggle == null) {
        _name.clear();
        _phone.clear();
        _editing = null;
      }
      await _load();
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.dlvRiders),
      content: SizedBox(
        width: 420,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              for (final r in _riders)
                ListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(r.name),
                  subtitle: (r.phone ?? '').isEmpty ? null : Text(r.phone!),
                  trailing: Switch(
                      value: r.active, onChanged: _busy ? null : (_) => _save(toggle: r)),
                  onTap: () => setState(() {
                    _editing = r;
                    _name.text = r.name;
                    _phone.text = r.phone ?? '';
                  }),
                ),
              const SizedBox(height: 10),
              OrbixField(
                  label: t.dlvRiderName,
                  controller: _name,
                  inputFormatters: [LengthLimitingTextInputFormatter(120)]),
              const SizedBox(height: 8),
              OrbixField(
                  label: t.bookPhone,
                  controller: _phone,
                  keyboardType: TextInputType.phone,
                  inputFormatters: [LengthLimitingTextInputFormatter(30)]),
              const SizedBox(height: 10),
              OrbixButton(
                  label: _editing == null ? t.dlvAddRider : t.commonSave,
                  kind: BtnKind.ghost,
                  busy: _busy,
                  onPressed: _save),
            ],
          ),
        ),
      ),
      actions: [
        OrbixButton(label: t.commonDone, onPressed: () => Navigator.pop(context)),
      ],
    );
  }
}

// ---------------------------------------------------------------- money from a rider

typedef _Due = ({RestaurantOrder order, double amount});

/// A rider hands in the money of the orders they took out, several at once.
Future<void> takeRiderMoney(BuildContext context, WidgetRef ref,
    {required Future<bool> Function(RestaurantOrder) restricted}) async {
  final session = ref.read(appControllerProvider).shift?.uid;
  final customer = ref.read(cartProvider).customer?.id;
  final svc = ref.read(restaurantServiceProvider);
  final t = context.l10n;
  if (session == null) return showToast(context, t.bookNeedsShift);
  if (customer == null) return showToast(context, t.dlvNoCustomer);
  final currency = ref.read(cartProvider).currency;

  final List<RiderOwing>? owing;
  try {
    owing = await svc.ridersOwing();
  } on ApiException catch (e) {
    if (context.mounted) showToast(context, e.message);
    return;
  }
  if (!context.mounted) return;
  if (owing == null) return showToast(context, t.dlvNotOffered);
  if (owing.isEmpty) return showToast(context, t.dlvNothingOwed);
  final rider = owing.length == 1 ? owing.single : await _pickOwing(context, owing, currency);
  if (rider == null || !context.mounted) return;
  if (!await resolvePendingMoney(context, ref,
      path: RestaurantService.settlePath(rider.riderUid))) {
    return;
  }

  final dues = <_Due>[];
  try {
    for (final o in await svc.listDeliveries() ?? const <RestaurantOrder>[]) {
      final d = o.delivery;
      final open = o.status == OrderStatus.open || o.status == OrderStatus.billed;
      if (d == null || d.riderUid != rider.riderUid || !open || o.activeLines.isEmpty) continue;
      if (d.status != DeliveryStatus.out && d.status != DeliveryStatus.delivered) continue;
      final amount = o.status == OrderStatus.billed && o.billedTotal != null
          ? o.billedTotal!
          : (await svc.quote(o.uid, customerId: o.customerId ?? customer, currency: currency))
              .grossTotal;
      dues.add((order: o, amount: amount));
    }
  } on ApiException catch (e) {
    if (context.mounted) showToast(context, e.message);
    return;
  }
  if (!context.mounted) return;
  if (dues.isEmpty) return showToast(context, t.dlvNothingOwed);

  final done = await showDialog<({double amount, List<_Due> paid, TenderType tender})>(
    context: context,
    builder: (_) => _SettleDialog(
        rider: rider,
        dues: dues,
        sessionUid: session,
        customerId: customer,
        currency: currency,
        restricted: restricted),
  );
  if (done == null || !context.mounted) return;
  final money = formatMoneyParts(done.amount, currency);
  showToast(context, context.l10n.dlvMoneyTaken(money, rider.riderName), ok: true);
  await printMoneySlip(context, ref,
      title: (p) => p.prtRiderMoney,
      rows: (p) => [
            (p.prtRider, rider.riderName),
            for (final d in done.paid) (d.order.orderNumber, formatAmount(d.amount)),
            (p.prtDepositPaidBy, done.tender.labelIn(p)),
            (p.prtMoneyAmount, money),
          ],
      signature: (p) => p.prtRiderSignature);
}

Future<RiderOwing?> _pickOwing(BuildContext context, List<RiderOwing> owing, String currency) =>
    showDialog<RiderOwing>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.dlvMoneyFromRider),
        content: SizedBox(
          width: 380,
          child: SingleChildScrollView(
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              for (final o in owing)
                ListTile(
                  leading: const Icon(Icons.two_wheeler),
                  title: Text(o.riderName),
                  subtitle: Text(context.l10n.dlvOrders(o.orders)),
                  trailing: Text(formatMoneyParts(o.amount, currency),
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                  onTap: () => Navigator.pop(context, o),
                ),
            ]),
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonCancel)),
        ],
      ),
    );

class _SettleDialog extends ConsumerStatefulWidget {
  const _SettleDialog(
      {required this.rider,
      required this.dues,
      required this.sessionUid,
      required this.customerId,
      required this.currency,
      required this.restricted});
  final RiderOwing rider;
  final List<_Due> dues;
  final String sessionUid;
  final String customerId;
  final String currency;
  final Future<bool> Function(RestaurantOrder) restricted;
  @override
  ConsumerState<_SettleDialog> createState() => _SettleDialogState();
}

class _SettleDialogState extends ConsumerState<_SettleDialog>
    with MoneyFormMixin<_SettleDialog> {
  late final Set<String> _picked = {for (final d in widget.dues) d.order.uid};
  final _reference = TextEditingController();
  TenderType _type = TenderType.cash;

  List<_Due> get _paid => [
        for (final d in widget.dues)
          if (_picked.contains(d.order.uid)) d,
      ];
  double get _total => _paid.fold(0, (s, d) => s + d.amount);

  @override
  void dispose() {
    _reference.dispose();
    super.dispose();
  }

  /// True when age was checked, false when nothing needs it, null = stopped.
  Future<bool?> _askAge() async {
    var any = false;
    for (final d in _paid) {
      if (await widget.restricted(d.order)) {
        any = true;
        break;
      }
    }
    if (!any) return false;
    if (!mounted) return null;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.payAgeTitle),
        content: Text(context.l10n.payAgeConfirmOrder),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonCancel)),
          OrbixButton(
              label: context.l10n.payAgeVerified, onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    return ok;
  }

  Future<void> _save() async {
    final t = context.l10n;
    final reference = _type == TenderType.cash ? '' : _reference.text.trim();
    final paid = _paid;
    final total = _total;
    var age = false;
    if (!waiting) {
      if (paid.isEmpty) return showToast(context, t.dlvPickOrders);
      if (_type == TenderType.mobileMoney && reference.isEmpty) {
        return showToast(context, t.moneyMobileRefNeeded);
      }
      final checked = await _askAge();
      if (checked == null || !mounted) return;
      age = checked;
    }
    final done = await submit(() => PendingMoney(
          kind: MoneyKind.riderSettle,
          key: entryKey,
          path: RestaurantService.settlePath(widget.rider.riderUid),
          body: {
            'sessionUid': widget.sessionUid,
            'orderUids': [for (final d in paid) d.order.uid],
            'tenderType': _type.wire,
            if (reference.isNotEmpty) 'reference': reference,
            'customerId': widget.customerId,
            'currency': widget.currency,
            if (age) 'ageVerified': true,
            'idempotencyKey': entryKey,
          },
          what: '${widget.rider.riderName} · '
              '${[for (final d in paid) d.order.orderNumber].join(', ')}',
          amount: total,
          currency: widget.currency,
          startedAt: DateTime.now(),
        ));
    if (!done || !mounted) return;
    // What the ERP booked, should a price have moved since the list was read.
    final booked = reply is Map ? asNum(asMap(reply)['total']) : null;
    Navigator.pop(context, (amount: booked ?? total, paid: paid, tender: _type));
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return moneyDialog(
      title: t.dlvMoneyFromRiderName(widget.rider.riderName),
      action: t.sessionRecord,
      onSubmit: _save,
      fields: [
        for (final d in widget.dues)
          CheckboxListTile(
            dense: true,
            contentPadding: EdgeInsets.zero,
            controlAffinity: ListTileControlAffinity.leading,
            value: _picked.contains(d.order.uid),
            onChanged: (on) => setState(() => on ?? false
                ? _picked.add(d.order.uid)
                : _picked.remove(d.order.uid)),
            title: Text(
                [
                  d.order.orderNumber,
                  if ((d.order.customerName ?? '').isNotEmpty) d.order.customerName!,
                ].join(' · '),
                style: const TextStyle(fontWeight: FontWeight.w600)),
            secondary: Text(formatAmount(d.amount),
                style: const TextStyle(fontWeight: FontWeight.w700)),
          ),
        const Divider(),
        Row(children: [
          Expanded(
              child: Text(t.dlvToCollect,
                  style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16))),
          Text(formatMoneyParts(_total, widget.currency),
              style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
        ]),
        const SizedBox(height: 12),
        MoneyTenderField(value: _type, onChanged: (v) => setState(() => _type = v)),
        if (_type != TenderType.cash) ...[
          const SizedBox(height: 12),
          OrbixField(
              label: _type == TenderType.mobileMoney
                  ? t.moneyReference
                  : t.moneyReferenceOptional,
              controller: _reference,
              inputFormatters: [LengthLimitingTextInputFormatter(80)]),
        ],
      ],
    );
  }
}
