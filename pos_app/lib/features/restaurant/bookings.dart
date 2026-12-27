import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/step_up_policy.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/enums.dart';
import '../../models/restaurant.dart';
import '../../services/restaurant_service.dart';
import '../../state/app_controller.dart';
import '../../state/pending_money_store.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import 'money_entry.dart';
import 'tips.dart';

/// Bookings and their deposits (ERP ADR-0085 C-1, C-2).

final DateFormat _hm = DateFormat('HH:mm');
final DateFormat _day = DateFormat('dd/MM/yyyy');

String bookingStatusName(ReservationStatus s, AppLocalizations t) => switch (s) {
      ReservationStatus.booked => t.bookStatusBooked,
      ReservationStatus.seated => t.bookStatusSeated,
      ReservationStatus.noShow => t.bookStatusNoShow,
      ReservationStatus.cancelled => t.bookStatusCancelled,
    };

/// "RESERVED 19:30 · Asha", on a table and in the warning.
String reservedLabel(NextReservation r, AppLocalizations t) =>
    r.from == null ? t.bookReserved : t.bookReservedAt(_hm.format(r.from!));

/// "19:30 Neema": short, so both still show on a phone's narrow tile.
String reservedFor(NextReservation r) =>
    [if (r.from != null) _hm.format(r.from!), r.guestName].join(' ');

/// Who is sitting down at a booked table: the guests it is kept for, or others.
enum ReservedAnswer { theirs, others }

/// The table is booked. A warning only: the till never refuses to seat guests.
/// Null = backed out. [moving]: an order is being moved here, so it is always
/// somebody else's.
Future<ReservedAnswer?> askReserved(BuildContext context, RestaurantTable table,
    {bool moving = false}) {
  final r = table.nextReservation!;
  final t = context.l10n;
  return showDialog<ReservedAnswer>(
    context: context,
    builder: (context) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.bookReservedTitle(table.name)),
      content: Text(t.bookReservedBody(
          r.guestName, r.partySize, r.from == null ? '' : _hm.format(r.from!))),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(t.commonBack)),
        TextButton(
            onPressed: () => Navigator.pop(context, ReservedAnswer.others),
            child: Text(t.bookSeatAnyway)),
        if (!moving)
          OrbixButton(
              label: t.bookArrived,
              onPressed: () => Navigator.pop(context, ReservedAnswer.theirs)),
      ],
    ),
  );
}

/// The day's bookings. Returns the order opened when guests were seated.
/// [waiterUid] is asked only then: it may need the waiter to sign in.
Future<RestaurantOrder?> showBookings(BuildContext context,
        {required List<RestaurantTable> tables, required String? Function() waiterUid}) =>
    showDialog<RestaurantOrder>(
      context: context,
      builder: (_) => _BookingsDialog(tables: tables, waiterUid: waiterUid),
    );

class _BookingsDialog extends ConsumerStatefulWidget {
  const _BookingsDialog({required this.tables, required this.waiterUid});
  final List<RestaurantTable> tables;
  final String? Function() waiterUid;
  @override
  ConsumerState<_BookingsDialog> createState() => _BookingsDialogState();
}

class _BookingsDialogState extends ConsumerState<_BookingsDialog> {
  DateTime _date = DateUtils.dateOnly(DateTime.now());
  List<Reservation>? _rows;
  String? _error;
  bool _busy = false;

  RestaurantService get _svc => ref.read(restaurantServiceProvider);

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final day = _date;
    try {
      final rows = await _svc.listReservations(day);
      if (!mounted || day != _date) return;
      setState(() {
        // Guests still to come first: by evening most of the day's list is done.
        _rows = [
          ...?rows?.where((r) => r.isBooked),
          ...?rows?.where((r) => !r.isBooked),
        ];
        _error = rows == null ? context.l10n.bookNotOffered : null;
      });
    } on ApiException catch (e) {
      if (mounted && day == _date) setState(() => _error = e.message);
    }
  }

  void _goTo(DateTime day) {
    setState(() {
      _date = DateUtils.dateOnly(day);
      _rows = null;
      _error = null;
    });
    _load();
  }

  Future<void> _pickDay() async {
    final day = await showDatePicker(
        context: context,
        initialDate: _date,
        firstDate: DateTime.now().subtract(const Duration(days: 365)),
        lastDate: DateTime.now().add(const Duration(days: 365)));
    if (day != null && mounted) _goTo(day);
  }

  /// One change on a booking, then the list again.
  Future<bool> _do(Future<void> Function() action, String done) async {
    if (_busy) return false;
    setState(() => _busy = true);
    try {
      await action();
      if (!mounted) return true;
      showToast(context, done, ok: true);
      await _load();
      return true;
    } on ApiException catch (e) {
      if (mounted) showToast(context, serverSentence(e));
      return false;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _edit([Reservation? r]) async {
    final saved = await showDialog<Reservation>(
      context: context,
      builder: (_) => _BookingForm(tables: widget.tables, day: _date, booking: r),
    );
    if (saved == null || !mounted) return;
    showToast(context, context.l10n.bookSaved(saved.guestName), ok: true);
    final day = saved.from;
    day == null ? await _load() : _goTo(day);
  }

  /// The guests are here: the order opens at their table.
  Future<void> _seat(Reservation r) async {
    String? tableUid;
    if (r.tables.length != 1) {
      tableUid = await _askTable(r);
      if (tableUid == null || !mounted) return;
    }
    if (_busy) return;
    final waiter = widget.waiterUid();
    setState(() => _busy = true);
    try {
      final order =
          await _svc.seatReservation(r.uid, tableUid: tableUid, waiterUid: waiter);
      if (mounted) Navigator.pop(context, order);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _busy = false);
      showToast(context, serverSentence(e));
      unawaited(_load());
    }
  }

  Future<String?> _askTable(Reservation r) {
    final booked = r.tables.map((t) => t.uid).toSet();
    final choices = booked.isEmpty
        ? widget.tables
        : widget.tables.where((t) => booked.contains(t.uid)).toList();
    return showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.bookWhichTable),
        content: SizedBox(
          width: 420,
          child: SingleChildScrollView(
            child: Wrap(spacing: 8, runSpacing: 8, children: [
              for (final t in choices)
                OutlinedButton(
                    onPressed: () => Navigator.pop(context, t.uid), child: Text(t.name)),
            ]),
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(context.l10n.commonCancel)),
        ],
      ),
    );
  }

  Future<void> _cancel(Reservation r) async {
    final t = context.l10n;
    if (r.depositHeld > 0) return showToast(context, t.bookGiveBackFirst);
    final reason = await askMoneyReason(context,
        title: t.bookCancelTitle(r.guestName), action: t.bookCancel);
    if (reason == null || !mounted) return;
    await _do(() => _svc.cancelReservation(r.uid, reason), t.bookCancelled);
  }

  Future<void> _noShow(Reservation r) async {
    final t = context.l10n;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(t.bookNoShowTitle(r.guestName)),
        content: r.depositHeld > 0 ? Text(t.bookNoShowDeposit) : null,
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context, false), child: Text(t.commonBack)),
          OrbixButton(label: t.bookNoShow, onPressed: () => Navigator.pop(context, true)),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    await _do(() => _svc.noShowReservation(r.uid), t.bookNoShowSaved);
  }

  Future<void> _deposit(Reservation r, _DepositMove move) async {
    final app = ref.read(appControllerProvider);
    final session = app.shift?.uid;
    // Keeping a deposit moves no cash, so it needs no open shift.
    if (session == null && move != _DepositMove.keep) {
      return showToast(context, context.l10n.bookNeedsShift);
    }
    final path = _depositPath(r.uid, move);
    if (!await resolvePendingMoney(context, ref, path: path) || !mounted) {
      if (mounted) unawaited(_load());
      return;
    }
    final done = await showDialog<_DepositDone>(
      context: context,
      builder: (_) =>
          _DepositDialog(booking: r, move: move, path: path, sessionUid: session ?? ''),
    );
    if (!mounted) return;
    unawaited(_load());
    if (done == null) return;
    final t = context.l10n;
    final money = formatMoneyParts(done.amount, app.currency);
    showToast(
        context,
        switch (move) {
          _DepositMove.take => t.bookDepositTaken(money),
          _DepositMove.giveBack => t.bookDepositGivenBack(money),
          _DepositMove.keep => t.bookDepositKept(money),
        },
        ok: true);
    if (move == _DepositMove.keep) return;
    await printMoneySlip(context, ref,
        title: (p) => move == _DepositMove.take ? p.prtDepositTaken : p.prtDepositGivenBack,
        rows: (p) => [
              (p.prtDepositBooking, r.number),
              (p.prtDepositGuest, r.guestName),
              (p.prtDepositPhone, r.guestPhone ?? ''),
              if (r.from != null)
                (p.prtDepositFor, '${_day.format(r.from!)} ${_hm.format(r.from!)}'),
              (p.prtDepositTable, r.tableNames),
              (p.prtMoneyAmount, money),
              (p.prtDepositPaidBy, done.tender.labelIn(p)),
              (p.prtDepositReference, done.reference),
              (p.prtDepositReason, done.reason),
            ],
        signature:
            move == _DepositMove.giveBack ? (p) => p.prtCustomerSignature : null);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final screen = MediaQuery.sizeOf(context);
    final phone = screen.width < 600;
    final rows = _rows;
    return Dialog(
      insetPadding: EdgeInsets.all(phone ? 8 : 32),
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: BoxConstraints(maxWidth: 720, maxHeight: screen.height),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(children: [
                Expanded(
                    child: Text(t.bookTitle,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700))),
                IconButton(
                    tooltip: t.commonClose,
                    onPressed: _busy ? null : () => Navigator.pop(context),
                    icon: const Icon(Icons.close)),
              ]),
              Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 8,
                children: [
                  Row(mainAxisSize: MainAxisSize.min, children: [
                    IconButton(
                        tooltip: t.bookDayBefore,
                        onPressed: () => _goTo(DateUtils.addDaysToDate(_date, -1)),
                        icon: const Icon(Icons.chevron_left)),
                    Flexible(
                      child: TextButton(
                          onPressed: _pickDay,
                          child: Text(
                              DateUtils.isSameDay(_date, DateTime.now())
                                  ? t.bookToday(_day.format(_date))
                                  : _day.format(_date),
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis)),
                    ),
                    IconButton(
                        tooltip: t.bookDayAfter,
                        onPressed: () => _goTo(DateUtils.addDaysToDate(_date, 1)),
                        icon: const Icon(Icons.chevron_right)),
                  ]),
                  OrbixButton(
                      label: t.bookNew, icon: Icons.add, onPressed: _busy ? null : _edit),
                ],
              ),
              const SizedBox(height: 8),
              Expanded(
                child: _error != null
                    ? Center(
                        child: Column(mainAxisSize: MainAxisSize.min, children: [
                        Text(_error!, textAlign: TextAlign.center),
                        const SizedBox(height: 10),
                        OrbixButton(
                            label: t.commonTryAgain,
                            kind: BtnKind.ghost,
                            onPressed: () => _goTo(_date)),
                      ]))
                    : rows == null
                        ? const Center(child: CircularProgressIndicator())
                        : rows.isEmpty
                            ? Center(
                                child: Text(t.bookNone,
                                    style: const TextStyle(color: AppColors.ink3)))
                            : ListView.separated(
                                itemCount: rows.length,
                                separatorBuilder: (_, _) => const Divider(height: 1),
                                itemBuilder: (_, i) => _row(rows[i], phone)),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _row(Reservation r, bool phone) {
    final t = context.l10n;
    final currency = ref.read(appControllerProvider).currency;
    final actions = <(String, VoidCallback)>[
      if (r.isBooked) (t.commonEdit, () => _edit(r)),
      if (r.isBooked) (t.bookTakeDeposit, () => _deposit(r, _DepositMove.take)),
      if (r.depositHeld > 0) (t.bookGiveBack, () => _deposit(r, _DepositMove.giveBack)),
      if (r.depositHeld > 0 && r.status == ReservationStatus.noShow)
        (t.bookKeepDeposit, () => _deposit(r, _DepositMove.keep)),
      if (r.isBooked) (t.bookNoShow, () => _noShow(r)),
      if (r.isBooked) (t.bookCancel, () => _cancel(r)),
    ];
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        children: [
          SizedBox(
            width: 52,
            child: Text(r.from == null ? '' : _hm.format(r.from!),
                style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
          ),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('${r.guestName} · ${t.restRegGuestCount(r.partySize)}',
                    style: const TextStyle(fontWeight: FontWeight.w700)),
                Text(
                    [
                      if (r.tableNames.isNotEmpty) r.tableNames,
                      if ((r.guestPhone ?? '').isNotEmpty) r.guestPhone!,
                      if ((r.note ?? '').isNotEmpty) r.note!,
                    ].join(' · '),
                    style: const TextStyle(fontSize: 12.5, color: AppColors.ink2)),
                if (!r.isBooked)
                  Text(bookingStatusName(r.status, t),
                      style: const TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.w700,
                          color: AppColors.ink3)),
                if (r.depositHeld > 0)
                  Text(t.bookDepositHeld(formatMoneyParts(r.depositHeld, r.currency ?? currency)),
                      style: const TextStyle(
                          fontSize: 12.5, fontWeight: FontWeight.w700, color: AppColors.ok)),
              ],
            ),
          ),
          if (r.isBooked)
            phone
                ? IconButton(
                    tooltip: t.bookArrived,
                    onPressed: _busy ? null : () => _seat(r),
                    icon: const Icon(Icons.how_to_reg_outlined, color: AppColors.brand))
                : OrbixButton(
                    label: t.bookArrived, onPressed: _busy ? null : () => _seat(r)),
          if (actions.isNotEmpty)
            PopupMenuButton<int>(
              tooltip: t.dlvMore,
              enabled: !_busy,
              onSelected: (i) => actions[i].$2(),
              itemBuilder: (_) => [
                for (var i = 0; i < actions.length; i++)
                  PopupMenuItem(value: i, child: Text(actions[i].$1)),
              ],
            ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------- add / change

class _BookingForm extends ConsumerStatefulWidget {
  const _BookingForm({required this.tables, required this.day, this.booking});
  final List<RestaurantTable> tables;
  final DateTime day;
  final Reservation? booking;
  @override
  ConsumerState<_BookingForm> createState() => _BookingFormState();
}

class _BookingFormState extends ConsumerState<_BookingForm> {
  late final _name = TextEditingController(text: widget.booking?.guestName);
  late final _phone = TextEditingController(text: widget.booking?.guestPhone);
  late final _party = TextEditingController(text: '${widget.booking?.partySize ?? 2}');
  late final _note = TextEditingController(text: widget.booking?.note);
  late DateTime _date = DateUtils.dateOnly(widget.booking?.from ?? widget.day);
  late TimeOfDay _time = TimeOfDay.fromDateTime(widget.booking?.from ?? _nextHour());
  late int _minutes = _lengthOf(widget.booking);
  late final Set<String> _tables = {for (final t in widget.booking?.tables ?? const []) t.uid};
  bool _busy = false;
  String? _problem;

  static DateTime _nextHour() => DateTime.now().add(const Duration(hours: 1));

  static const _lengths = [60, 90, 120, 180, 240];

  static int _lengthOf(Reservation? r) {
    final from = r?.from, until = r?.until;
    return from == null || until == null ? 120 : until.difference(from).inMinutes;
  }

  @override
  void dispose() {
    for (final c in [_name, _phone, _party, _note]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _save() async {
    final t = context.l10n;
    final party = int.tryParse(_party.text.trim()) ?? 0;
    if (_name.text.trim().isEmpty) return setState(() => _problem = t.bookNameNeeded);
    if (party < 1) return setState(() => _problem = t.bookPartyNeeded);
    final from = DateTime(_date.year, _date.month, _date.day, _time.hour, _time.minute);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final saved = await ref.read(restaurantServiceProvider).saveReservation(
          uid: widget.booking?.uid,
          guestName: _name.text,
          guestPhone: _phone.text,
          partySize: party,
          from: from,
          until: from.add(Duration(minutes: _minutes)),
          tableUids: _tables.toList(),
          note: _note.text);
      if (mounted) Navigator.pop(context, saved);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _problem = serverSentence(e);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final lengths = {..._lengths, _minutes}.toList()..sort();
    return PopScope(
      canPop: !_busy,
      child: AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(widget.booking == null ? t.bookNew : t.bookEdit),
        content: SizedBox(
          width: 460,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                OrbixField(
                    label: t.bookGuestName,
                    controller: _name,
                    autofocus: true,
                    inputFormatters: [LengthLimitingTextInputFormatter(120)]),
                const SizedBox(height: 10),
                Row(
                  children: [
                    Expanded(
                      flex: 3,
                      child: OrbixField(
                          label: t.bookPhone,
                          controller: _phone,
                          keyboardType: TextInputType.phone,
                          inputFormatters: [LengthLimitingTextInputFormatter(30)]),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      flex: 2,
                      child: OrbixField(
                          label: t.bookPeople,
                          controller: _party,
                          keyboardType: TextInputType.number,
                          inputFormatters: [
                            FilteringTextInputFormatter.digitsOnly,
                            LengthLimitingTextInputFormatter(3)
                          ]),
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    OutlinedButton.icon(
                      icon: const Icon(Icons.event_outlined, size: 18),
                      label: Text(_day.format(_date)),
                      onPressed: () async {
                        final d = await showDatePicker(
                            context: context,
                            initialDate: _date,
                            firstDate: _date.isBefore(DateTime.now())
                                ? _date
                                : DateUtils.dateOnly(DateTime.now()),
                            lastDate: DateTime.now().add(const Duration(days: 365)));
                        if (d != null && mounted) setState(() => _date = d);
                      },
                    ),
                    OutlinedButton.icon(
                      icon: const Icon(Icons.schedule, size: 18),
                      label: Text(
                          '${_time.hour.toString().padLeft(2, '0')}:${_time.minute.toString().padLeft(2, '0')}'),
                      onPressed: () async {
                        final h = await showTimePicker(context: context, initialTime: _time);
                        if (h != null && mounted) setState(() => _time = h);
                      },
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                DropdownButtonFormField<int>(
                  initialValue: _minutes,
                  isExpanded: true,
                  decoration: InputDecoration(labelText: t.bookHowLong),
                  items: [
                    for (final m in lengths)
                      DropdownMenuItem(
                          value: m,
                          child: Text(t.bookHours(formatAmount(m / 60,
                              decimals: m % 60 == 0 ? 0 : (m % 30 == 0 ? 1 : 2))))),
                  ],
                  onChanged: (v) => _minutes = v ?? _minutes,
                ),
                const SizedBox(height: 12),
                Text(t.bookTables, style: const TextStyle(fontWeight: FontWeight.w600)),
                const SizedBox(height: 6),
                Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final table in widget.tables)
                      FilterChip(
                        label: Text('${table.name} (${table.seats})'),
                        selected: _tables.contains(table.uid),
                        onSelected: (on) => setState(() =>
                            on ? _tables.add(table.uid) : _tables.remove(table.uid)),
                      ),
                  ],
                ),
                const SizedBox(height: 10),
                OrbixField(
                    label: t.bookNote,
                    controller: _note,
                    inputFormatters: [LengthLimitingTextInputFormatter(255)]),
                if (_problem != null) ...[
                  const SizedBox(height: 10),
                  MoneyNotice(_problem!, refused: true),
                ],
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
              onPressed: _busy ? null : () => Navigator.pop(context),
              child: Text(t.commonCancel)),
          OrbixButton(label: t.commonSave, busy: _busy, onPressed: _save),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------- deposits

enum _DepositMove { take, giveBack, keep }

typedef _DepositDone = ({double amount, TenderType tender, String reference, String reason});

String _depositPath(String uid, _DepositMove move) =>
    RestaurantService.depositsPath(uid) +
    switch (move) {
      _DepositMove.take => '',
      _DepositMove.giveBack => '/refund',
      _DepositMove.keep => '/keep',
    };

class _DepositDialog extends ConsumerStatefulWidget {
  const _DepositDialog(
      {required this.booking,
      required this.move,
      required this.path,
      required this.sessionUid});
  final Reservation booking;
  final _DepositMove move;
  final String path;
  final String sessionUid;
  @override
  ConsumerState<_DepositDialog> createState() => _DepositDialogState();
}

class _DepositDialogState extends ConsumerState<_DepositDialog>
    with MoneyFormMixin<_DepositDialog> {
  late final _amount = TextEditingController(
      text: _taking ? '' : groupAmount(_held.toStringAsFixed(_held % 1 == 0 ? 0 : 2)));
  final _reference = TextEditingController();
  final _reason = TextEditingController();
  TenderType _type = TenderType.cash;

  double get _held => widget.booking.depositHeld;
  bool get _taking => widget.move == _DepositMove.take;
  String get _currency => ref.read(appControllerProvider).currency;

  @override
  void dispose() {
    _amount.dispose();
    _reference.dispose();
    _reason.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final t = context.l10n;
    final move = widget.move;
    final keeping = move == _DepositMove.keep;
    final amount = keeping ? _held : parseAmount(_amount.text) ?? 0;
    final reference = _type == TenderType.cash ? '' : _reference.text.trim();
    final reason = _reason.text.trim();
    String? approver;
    if (!waiting) {
      if (amount <= 0) return showToast(context, t.sessionEnterAmount);
      if (_taking) {
        if (_type == TenderType.mobileMoney && reference.isEmpty) {
          return showToast(context, t.moneyMobileRefNeeded);
        }
      } else {
        if (amount > _held + 0.004) {
          return showToast(
              context, t.bookOnlyHeld(formatMoneyParts(_held, _currency)));
        }
        if (reason.length < 3) return showToast(context, t.sessionReasonTooShort);
        final money = formatMoneyParts(amount, _currency);
        final auth = await managerOrSelf(context, ref,
            action: keeping ? GatedAction.depositKeep : GatedAction.depositRefund,
            detail: '${widget.booking.guestName} · $money — $reason');
        if (!auth.ok || !mounted) return;
        approver = auth.uid;
      }
    }
    final done = await submit(() => PendingMoney(
          kind: switch (move) {
            _DepositMove.take => MoneyKind.deposit,
            _DepositMove.giveBack => MoneyKind.depositRefund,
            _DepositMove.keep => MoneyKind.depositKeep,
          },
          key: entryKey,
          path: widget.path,
          body: {
            if (!keeping) 'sessionUid': widget.sessionUid,
            if (_taking) 'tenderType': _type.wire,
            if (!keeping) 'amount': amount,
            if (_taking && reference.isNotEmpty) 'reference': reference,
            if (!_taking) 'reason': reason,
            'authorisedByUid': ?approver,
            if (!keeping) 'idempotencyKey': entryKey,
          },
          what: '${widget.booking.number} ${widget.booking.guestName}'.trim(),
          amount: amount,
          currency: _currency,
          startedAt: DateTime.now(),
        ));
    if (done && mounted) {
      Navigator.pop(context,
          (amount: amount, tender: _type, reference: reference, reason: reason));
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final move = widget.move;
    return moneyDialog(
      title: switch (move) {
        _DepositMove.take => t.bookTakeDeposit,
        _DepositMove.giveBack => t.bookGiveBack,
        _DepositMove.keep => t.bookKeepDeposit,
      },
      action: t.sessionRecord,
      onSubmit: _save,
      fields: [
        Text(widget.booking.guestName, style: const TextStyle(fontWeight: FontWeight.w700)),
        Text(
            switch (move) {
              _DepositMove.take => t.bookTakeDepositHint,
              _DepositMove.giveBack => t.bookGiveBackHint,
              _DepositMove.keep => t.bookKeepDepositHint(formatMoneyParts(_held, _currency)),
            },
            style: const TextStyle(color: AppColors.ink2)),
        const SizedBox(height: 12),
        if (_taking) ...[
          MoneyTenderField(value: _type, onChanged: (v) => setState(() => _type = v)),
          const SizedBox(height: 12),
        ],
        if (move != _DepositMove.keep)
          OrbixField(
              label: t.sessionAmountLabel(_currency),
              controller: _amount,
              autofocus: true,
              big: true,
              keyboardType: const TextInputType.numberWithOptions(decimal: true),
              inputFormatters: [amountInputFormatter]),
        if (_taking && _type != TenderType.cash) ...[
          const SizedBox(height: 12),
          OrbixField(
              label: _type == TenderType.mobileMoney
                  ? t.moneyReference
                  : t.moneyReferenceOptional,
              controller: _reference,
              inputFormatters: [LengthLimitingTextInputFormatter(80)]),
        ],
        if (!_taking) ...[
          const SizedBox(height: 12),
          OrbixField(
              label: t.restDlgReason,
              controller: _reason,
              inputFormatters: [LengthLimitingTextInputFormatter(255)]),
        ],
      ],
    );
  }
}

/// Whether this sign-in may take bookings at all.
bool canUseBookings(AppData app) => app.can(Perms.restaurantOrderManage);
