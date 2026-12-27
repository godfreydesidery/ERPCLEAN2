import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/config/app_config.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/auth.dart';
import '../../models/restaurant.dart';
import '../../services/receipt_printer.dart';
import '../../state/app_controller.dart';
import '../../state/providers.dart';
import '../../widgets/on_screen_keyboard.dart';
import '../../widgets/pin_pad.dart';
import '../../widgets/ui.dart';
import 'bookings.dart';
import 'restaurant_printing.dart';
import 'slip_text.dart';
import 'waiter_tiles.dart';

/// Dialogs for the restaurant register (ERP ADR-0065). Each returns the
/// cashier's answer; none of them talks to the server.

// ---------------------------------------------------------------- guests

/// How many guests at the table, and optionally whose table it is (a person
/// or a company, printed on the bill). Returns null when backed out;
/// guests 0 = skip. The name is trimmed; '' = none given.
Future<({int guests, String name})?> askGuestCount(BuildContext context, String tableName) {
  return showDialog<({int guests, String name})>(
    context: context,
    builder: (context) => _NameKeys(
      builder: (nameField, name) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.restDlgGuestsTitle(tableName)),
        content: SizedBox(
          width: 360,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                nameField,
                const SizedBox(height: 12),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    for (var n = 1; n <= 12; n++)
                      SizedBox(
                        width: 72,
                        height: 52,
                        child: OutlinedButton(
                          onPressed: () =>
                              Navigator.pop(context, (guests: n, name: name.text.trim())),
                          child: Text('$n',
                              style: const TextStyle(
                                  fontSize: 18, fontWeight: FontWeight.w700)),
                        ),
                      ),
                  ],
                ),
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(context.l10n.commonCancel)),
          TextButton(
              onPressed: () => Navigator.pop(context, (guests: 0, name: name.text.trim())),
              child: Text(context.l10n.restDlgSkip)),
        ],
      ),
    ),
  );
}

/// Whose table it is — a person or a company — printed on the bill. Returns
/// the trimmed name ('' removes it), or null when backed out.
Future<String?> askCustomerName(BuildContext context, RestaurantOrder order) {
  return showDialog<String>(
    context: context,
    builder: (context) => _NameKeys(
      initial: order.customerName ?? '',
      autofocus: true,
      onEnter: (name) => Navigator.pop(context, name.trim()),
      builder: (nameField, name) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.restDlgCustomerNameTitle(order.whereIn(context.l10n))),
        content: SizedBox(width: 400, child: SingleChildScrollView(child: nameField)),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonCancel)),
          if ((order.customerName ?? '').isNotEmpty)
            TextButton(
                onPressed: () => Navigator.pop(context, ''), child: Text(context.l10n.commonRemove)),
          OrbixButton(
              label: context.l10n.commonSave, onPressed: () => Navigator.pop(context, name.text.trim())),
        ],
      ),
    ),
  );
}

/// The customer-name field, with on-screen keys behind its keyboard button for
/// a touch till with no keyboard. Off by default, so a tablet's own keyboard
/// is not covered by a second one. Owns its controller: it outlives the
/// dialog's closing animation.
class _NameKeys extends StatefulWidget {
  const _NameKeys({
    required this.builder,
    this.initial = '',
    this.autofocus = false,
    this.onEnter,
  });

  final Widget Function(Widget nameField, TextEditingController name) builder;
  final String initial;
  final bool autofocus;
  final void Function(String name)? onEnter;

  @override
  State<_NameKeys> createState() => _NameKeysState();
}

class _NameKeysState extends State<_NameKeys> {
  late final TextEditingController _name = TextEditingController(text: widget.initial);
  bool _keys = false;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  void _enter() {
    final onEnter = widget.onEnter;
    if (onEnter != null) {
      onEnter(_name.text);
    } else {
      setState(() => _keys = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return widget.builder(
      Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          TextField(
            key: const ValueKey('customer-name'),
            controller: _name,
            autofocus: widget.autofocus,
            maxLength: 120,
            textCapitalization: TextCapitalization.words,
            decoration: InputDecoration(
              labelText: context.l10n.restDlgCustomerNameLabel,
              hintText: context.l10n.restDlgCustomerNameHint,
              prefixIcon: const Icon(Icons.person_outline),
              suffixIcon: IconButton(
                tooltip: _keys ? context.l10n.restDlgHideKeys : context.l10n.restDlgShowKeys,
                icon: Icon(_keys ? Icons.keyboard_hide_outlined : Icons.keyboard_outlined),
                onPressed: () => setState(() => _keys = !_keys),
              ),
            ),
            onSubmitted: (_) => _enter(),
          ),
          if (_keys)
            OnScreenKeyboard(
              controller: _name,
              keyHeight: 40,
              enterLabel: widget.onEnter == null ? context.l10n.commonDone : context.l10n.commonSave,
              onEnter: _enter,
            ),
        ],
      ),
      _name,
    );
  }
}

// ---------------------------------------------------------------- busy table

/// A table with more than one party: pick one, or start a new order there.
/// Returns the chosen order, a null-order result for "new", or null on cancel.
Future<({RestaurantOrder? order})?> pickOrderAtTable(
    BuildContext context, String tableName, List<RestaurantOrder> orders) {
  return showDialog<({RestaurantOrder? order})>(
    context: context,
    builder: (_) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgTableTitle(tableName)),
      content: SizedBox(
        width: 380,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            for (final o in orders)
              ListTile(
                leading: const Icon(Icons.receipt_long_outlined),
                title: Text([
                  o.orderNumber,
                  if ((o.customerName ?? '').isNotEmpty) o.customerName!,
                ].join(' · ')),
                subtitle: Text(o.status == OrderStatus.billed
                    ? context.l10n.restDlgOrderAtTableSubBilled(
                        o.waiterName, '${o.activeLines.length}')
                    : context.l10n.restDlgOrderAtTableSub(
                        o.waiterName, '${o.activeLines.length}')),
                onTap: () => Navigator.pop(context, (order: o)),
              ),
          ],
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
        OrbixButton(
            label: context.l10n.restDlgNewOrderAtTable,
            icon: Icons.add,
            onPressed: () => Navigator.pop(context, (order: null))),
      ],
    ),
  );
}

// ---------------------------------------------------------------- void / cancel

/// Reason (and how many, for a line of several) for voiding a SENT item.
/// Returns null when backed out.
Future<({String reason, double quantity})?> askVoid(
    BuildContext context, RestaurantOrderLine line) {
  return showDialog<({String reason, double quantity})>(
    context: context,
    builder: (_) => _VoidDialog(line: line),
  );
}

class _VoidDialog extends StatefulWidget {
  const _VoidDialog({required this.line});
  final RestaurantOrderLine line;
  @override
  State<_VoidDialog> createState() => _VoidDialogState();
}

class _VoidDialogState extends State<_VoidDialog> {
  List<String> get _quick => [
        context.l10n.restDlgVoidReasonChangedMind,
        context.l10n.restDlgVoidReasonWrongItem,
        context.l10n.restDlgVoidReasonOutOfStock,
      ];
  final _reason = TextEditingController();
  late double _qty = widget.line.quantity;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l = widget.line;
    final whole = l.quantity;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgVoidTitle(l.productName)),
      content: SizedBox(
        width: 400,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
                l.prepStationName == null
                    ? context.l10n.restDlgVoidSentKitchen
                    : context.l10n.restDlgVoidSentTo(l.prepStationName!),
                style: const TextStyle(color: AppColors.ink2)),
            if (whole > 1) ...[
              const SizedBox(height: 14),
              Row(
                children: [
                  Text(context.l10n.restDlgHowMany),
                  const Spacer(),
                  IconButton(
                      onPressed: _qty > 1 ? () => setState(() => _qty -= 1) : null,
                      icon: const Icon(Icons.remove_circle_outline)),
                  Text(formatAmount(_qty, decimals: 0),
                      style: const TextStyle(
                          fontSize: 18, fontWeight: FontWeight.w700)),
                  IconButton(
                      onPressed: _qty < whole ? () => setState(() => _qty += 1) : null,
                      icon: const Icon(Icons.add_circle_outline)),
                  Text(context.l10n.restDlgOfTotal(formatAmount(whole, decimals: 0))),
                ],
              ),
            ],
            const SizedBox(height: 14),
            Wrap(
              spacing: 6,
              children: [
                for (final q in _quick)
                  ActionChip(
                      label: Text(q),
                      onPressed: () => setState(() => _reason.text = q)),
              ],
            ),
            const SizedBox(height: 8),
            TextField(
              controller: _reason,
              maxLength: 255,
              decoration: InputDecoration(labelText: context.l10n.restDlgReason),
              onChanged: (_) => setState(() {}),
            ),
          ],
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.restDlgKeepIt)),
        OrbixButton(
          label: context.l10n.restDlgVoid,
          kind: BtnKind.danger,
          onPressed: _reason.text.trim().isEmpty
              ? null
              : () => Navigator.pop(
                  context, (reason: _reason.text.trim(), quantity: _qty)),
        ),
      ],
    );
  }
}

/// Confirms cancelling a whole order. A reason is required when anything was
/// already sent. Returns the reason ('' when none was needed), or null.
Future<String?> askCancelOrder(
    BuildContext context, RestaurantOrder order, {required bool anySent}) {
  // Not disposed here: the dialog still draws the field while it closes, and the
  // next question opens over it.
  final reason = TextEditingController();
  return showDialog<String>(
    context: context,
    builder: (_) => StatefulBuilder(
      builder: (context, setState) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.restDlgCancelOrderTitle(order.orderNumber)),
        content: SizedBox(
          width: 400,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(anySent
                  ? context.l10n.restDlgCancelSomeSent
                  : context.l10n.restDlgCancelNothingSent),
              if (anySent) ...[
                const SizedBox(height: 10),
                TextField(
                  controller: reason,
                  maxLength: 255,
                  decoration: InputDecoration(labelText: context.l10n.restDlgReason),
                  onChanged: (_) => setState(() {}),
                ),
              ],
            ],
          ),
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text(context.l10n.restDlgKeepOrder)),
          OrbixButton(
            label: context.l10n.restDlgCancelOrder,
            kind: BtnKind.danger,
            onPressed: anySent && reason.text.trim().isEmpty
                ? null
                : () => Navigator.pop(context, reason.text.trim()),
          ),
        ],
      ),
    ),
  );
}

/// Whether the voided food was already made (ADR-0085 B-2): it is then counted
/// as wasted. Null = backed out.
Future<VoidOutcome?> askWasCooked(BuildContext context) => showDialog<VoidOutcome>(
      context: context,
      builder: (context) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        title: Text(context.l10n.cookedTitle),
        content: Text(context.l10n.cookedBody),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonBack)),
          OrbixButton(
              label: context.l10n.cookedNo,
              kind: BtnKind.ghost,
              onPressed: () => Navigator.pop(context, VoidOutcome.notMade)),
          OrbixButton(
              label: context.l10n.cookedYes,
              onPressed: () => Navigator.pop(context, VoidOutcome.made)),
        ],
      ),
    );

// ---------------------------------------------------------------- send first?

enum SendFirst { send, skip }

/// Items are still unsent when billing or paying: send them first?
/// Returns null when backed out.
Future<SendFirst?> askSendFirst(BuildContext context, int pending, String doing) {
  // [doing] is the caller's English action ('print the bill' / 'take payment'):
  // matched here to whole sentences so Swahili word order holds.
  final t = context.l10n;
  final body = switch (doing) {
    'print the bill' => t.restDlgSendFirstBodyBill,
    'take payment' => t.restDlgSendFirstBodyPay,
    _ => t.restDlgSendFirstBodyOther(doing),
  };
  final skip = switch (doing) {
    'print the bill' => t.restDlgSkipSendBill,
    'take payment' => t.restDlgSkipSendPay,
    _ => t.restDlgSkipSendOther('${doing[0].toUpperCase()}${doing.substring(1)}'),
  };
  return showDialog<SendFirst>(
    context: context,
    builder: (_) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.restDlgNotSentTitle(pending)),
      content: Text(body),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(t.commonBack)),
        TextButton(
            onPressed: () => Navigator.pop(context, SendFirst.skip),
            child: Text(skip)),
        OrbixButton(
            label: t.restDlgSendFirst,
            icon: Icons.soup_kitchen_outlined,
            onPressed: () => Navigator.pop(context, SendFirst.send)),
      ],
    ),
  );
}

// ---------------------------------------------------------------- printing

/// Station names as a list: "Kitchen", "Kitchen and Bar", "Kitchen, Grill and Bar".
String stationList(List<String> names, AppLocalizations t) => names.length < 2
    ? names.join()
    : '${names.sublist(0, names.length - 1).join(', ')}${t.restRegListAnd}${names.last}';

/// Without internet, [slips] print nowhere: no other device can fetch them.
/// Somebody has to tell the stations, so this stays until OK is pressed and
/// says what to tell them.
Future<void> showTellStations(BuildContext context, List<PrepSlip> slips) {
  final names = {for (final s in slips) s.stationName}.toList();
  return showDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (dialogContext) {
      final t = dialogContext.l10n;
      final first = slips.first;
      final where = first.takeaway ? t.msgOrderTakeaway : t.msgOrderTable(first.tableName ?? '').trim();
      return PopScope(
        canPop: false,
        child: AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
          title: Row(children: [
            const Icon(Icons.print_disabled_outlined, color: AppColors.warn),
            const SizedBox(width: 10),
            Expanded(child: Text(t.restOffTellTitle)),
          ]),
          content: SizedBox(
            width: 460,
            child: SingleChildScrollView(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(t.restOffStationNoPrinter(names.length, stationList(names, t)),
                      style: const TextStyle(color: AppColors.ink2)),
                  const SizedBox(height: 12),
                  Text('$where · ${first.orderNumber}',
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                  for (final s in slips)
                    Padding(
                      padding: const EdgeInsets.only(top: 10),
                      child: Text(spokenSlip(s),
                          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                    ),
                ],
              ),
            ),
          ),
          actions: [
            OrbixButton(label: t.commonOk, onPressed: () => Navigator.pop(dialogContext)),
          ],
        ),
      );
    },
  );
}

/// Slips that did not print. Each can be reprinted; the order is already sent.
/// [offline]: no other device prints them either, so it says what is on them and
/// stays until it is closed with its button.
Future<void> showSlipFailures(BuildContext context, List<SlipFailure> failures,
    Future<String?> Function(PrepSlip slip) reprint,
    {bool offline = false}) {
  final dialog = _SlipFailuresDialog(failures: failures, reprint: reprint, offline: offline);
  return showDialog<void>(
    context: context,
    barrierDismissible: !offline,
    builder: (_) => PopScope(canPop: !offline, child: dialog),
  );
}

class _SlipFailuresDialog extends StatefulWidget {
  const _SlipFailuresDialog(
      {required this.failures, required this.reprint, required this.offline});
  final bool offline;
  final List<SlipFailure> failures;
  final Future<String?> Function(PrepSlip slip) reprint;
  @override
  State<_SlipFailuresDialog> createState() => _SlipFailuresDialogState();
}

class _SlipFailuresDialogState extends State<_SlipFailuresDialog> {
  late final Map<SlipFailure, String?> _status = {
    for (final f in widget.failures) f: f.message,
  };
  SlipFailure? _busy;

  Future<void> _retry(SlipFailure f) async {
    setState(() => _busy = f);
    final err = await widget.reprint(f.slip);
    if (!mounted) return;
    setState(() {
      _busy = null;
      _status[f] = err;
    });
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Row(children: [
        const Icon(Icons.print_disabled_outlined, color: AppColors.warn),
        const SizedBox(width: 10),
        Expanded(child: Text(context.l10n.restDlgSlipsNotPrinted)),
      ]),
      content: SizedBox(
        width: 460,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(context.l10n.restDlgSlipsNotPrintedBody,
                  style: const TextStyle(color: AppColors.ink2)),
              const SizedBox(height: 12),
              for (final f in widget.failures)
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: Icon(
                      _status[f] == null ? Icons.check_circle : Icons.error_outline,
                      color: _status[f] == null ? AppColors.ok : AppColors.danger),
                  title: Text(widget.offline
                      ? spokenSlip(f.slip)
                      : '${f.slip.stationName}${f.slip.isVoid ? ' (VOID)' : ''}'),
                  subtitle: Text(_status[f] ?? context.l10n.restDlgPrinted),
                  trailing: _status[f] == null
                      ? null
                      : OrbixButton(
                          label: context.l10n.commonReprint,
                          kind: BtnKind.ghost,
                          busy: _busy == f,
                          onPressed: _busy == null ? () => _retry(f) : null),
                ),
            ],
          ),
        ),
      ),
      actions: [
        OrbixButton(label: context.l10n.commonDone, onPressed: () => Navigator.pop(context)),
      ],
    );
  }
}

/// The bill as printed (or as it would have printed), with a reprint action.
Future<void> showBillPreview(BuildContext context,
    {required String text, String? printError, VoidCallback? onPrintAgain}) {
  return showDialog<void>(
    context: context,
    builder: (_) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgBill),
      content: SizedBox(
        width: 420,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (printError != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: Text(context.l10n.restDlgNotPrinted(printError),
                    style: const TextStyle(
                        color: AppColors.danger, fontWeight: FontWeight.w600)),
              ),
            Flexible(
              child: SingleChildScrollView(
                child: Container(
                  color: Colors.white,
                  padding: const EdgeInsets.all(10),
                  child: Text(text,
                      style: const TextStyle(
                          fontFamily: 'Consolas',
                          fontSize: 12.5,
                          height: 1.3,
                          color: Color(0xFF1E293B))),
                ),
              ),
            ),
          ],
        ),
      ),
      actions: [
        if (onPrintAgain != null)
          TextButton(
              onPressed: () {
                Navigator.pop(context);
                onPrintAgain();
              },
              child: Text(context.l10n.restDlgPrintAgain)),
        OrbixButton(label: context.l10n.commonDone, onPressed: () => Navigator.pop(context)),
      ],
    ),
  );
}

// ---------------------------------------------------------------- waiter sign-in (ADR-0066 D-8)

/// A waiter signing in on a shared till: their own username and password,
/// checked by the ERP for RESTAURANT.ORDER.MANAGE. The till stays signed in as
/// the cashier — nothing is issued; the waiter is only named on what they open
/// and send, and the server re-verifies that on every request.
/// Returns (uid, name), or null when backed out.
///
/// [include] is put first among the tiles — on "ask every time" the signed-in
/// cashier confirms with their own password too (ADR-0067 D-4).
Future<({String uid, String name})?> askWaiterSignIn(BuildContext context, WidgetRef ref,
    {RestaurantWaiter? include}) {
  return showDialog<({String uid, String name})>(
    context: context,
    builder: (_) => _WaiterSignInDialog(include: include),
  );
}

class _WaiterSignInDialog extends ConsumerStatefulWidget {
  const _WaiterSignInDialog({this.include});
  final RestaurantWaiter? include;
  @override
  ConsumerState<_WaiterSignInDialog> createState() => _WaiterSignInDialogState();
}

class _WaiterSignInDialogState extends ConsumerState<_WaiterSignInDialog> {
  final _user = TextEditingController();
  final _pass = TextEditingController();
  final _search = TextEditingController();
  final _userFocus = FocusNode();
  final _passFocus = FocusNode();
  final _searchFocus = FocusNode();
  bool _busy = false;
  String? _error;

  /// The branch's waiters as tiles (J COB 2026-10-30), from this till's list.
  List<RestaurantWaiter> _waiters = const [];

  /// The field the on-screen keyboard types into: 'user', 'pass' or 'search'.
  String _active = 'user';

  /// Past this many tiles a search box is shown (a restaurant may have 50 waiters).
  static const _searchFrom = 6;

  /// The keys show once a name is picked or a field is tapped; a long list is
  /// browsed with the whole dialog.
  bool _keys = false;

  @override
  void initState() {
    super.initState();
    // Focus only says which field the keys type into; a tap brings them up.
    void track(FocusNode n, String field) => n.addListener(() {
          if (n.hasFocus && _active != field) setState(() => _active = field);
        });
    track(_userFocus, 'user');
    track(_passFocus, 'pass');
    track(_searchFocus, 'search');
    _search.addListener(() => setState(() {}));
    AppConfig.load().then((cfg) {
      if (!mounted) return;
      final first = widget.include;
      setState(() {
        _waiters = [
          ?first,
          ...cfg.waiters.where((w) => w.uid != first?.uid),
        ];
        _keys = false;  // up once a name is picked or a field is tapped
      });
      if (_waiters.isEmpty) _userFocus.requestFocus();
    });
  }

  @override
  void dispose() {
    _user.dispose();
    _pass.dispose();
    _search.dispose();
    _userFocus.dispose();
    _passFocus.dispose();
    _searchFocus.dispose();
    super.dispose();
  }

  Future<void> _pick(RestaurantWaiter w) async {
    if (w.hasPin) {
      ({String uid, String name})? who;
      final t = context.l10n;
      final outcome = await showPinPad(context, name: w.name, onPin: (pin) async {
        try {
          final v = await ref
              .read(stepUpServiceProvider)
              .verifyWaiterPin(username: w.username, pin: pin);
          final uid = v.authoriserUid?.trim() ?? '';
          if (!v.authorised || uid.isEmpty) {
            return v.message.isEmpty ? t.waiterPinNotAccepted : v.message;
          }
          who = (uid: uid, name: v.approverLabel);
          return null;
        } on ApiException catch (e) {
          return e.message;
        }
      });
      if (!mounted) return;
      if (outcome == PinPadOutcome.done && who != null) {
        Navigator.pop(context, who);
        return;
      }
      if (outcome != PinPadOutcome.usePassword) return;
    }
    setState(() {
      _user.text = w.username;
      _pass.clear();
      _active = 'pass';
      _keys = true;
      _error = null;
    });
    _passFocus.requestFocus();
  }

  void _showKeys() {
    if (!_keys) setState(() => _keys = true);
  }

  TextEditingController get _activeController =>
      _active == 'pass' ? _pass : _active == 'search' ? _search : _user;

  void _enter() {
    switch (_active) {
      case 'pass':
        _go();
      case 'search':
        final hits = _waiters.where((w) => w.matches(_search.text)).toList();
        if (hits.length == 1) _pick(hits.first);
      default:
        _passFocus.requestFocus();
    }
  }

  Future<void> _go() async {
    if (_user.text.trim().isEmpty || _pass.text.isEmpty || _busy) return;
    final t = context.l10n;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      // The person signed in on this till confirms themselves with their own
      // password: an approval check would refuse them as self-approval.
      final me = ref.read(appControllerProvider).me;
      if (me != null && _user.text.trim().toLowerCase() == me.username.toLowerCase()) {
        await ref.read(authServiceProvider).confirmOwnPassword(_pass.text);
        if (mounted) Navigator.pop(context, (uid: me.uid, name: me.displayName));
        return;
      }
      final v = await ref.read(stepUpServiceProvider).verify(
          username: _user.text.trim(),
          password: _pass.text,
          permissionCode: Perms.restaurantOrderManage);
      if (!mounted) return;
      final uid = v.authoriserUid?.trim() ?? '';
      if (!v.authorised || uid.isEmpty) {
        setState(() {
          _busy = false;
          _error = v.message.isEmpty ? t.waiterSignInNotAccepted : v.message;
        });
        return;
      }
      Navigator.pop(context, (uid: uid, name: v.approverLabel));
    } on ApiException catch (e) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = e.message;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.waiterSignInTitle),
      content: SizedBox(
        width: _waiters.isEmpty ? 360 : 640,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                  _waiters.isEmpty
                      ? context.l10n.waiterSignInHelpTyped
                      : context.l10n.waiterSignInHelpTiles,
                  style: const TextStyle(color: AppColors.ink2)),
              const SizedBox(height: 10),
              if (_waiters.length > _searchFrom) ...[
                TextField(
                  controller: _search,
                  focusNode: _searchFocus,
                  onTap: _showKeys,
                  decoration: InputDecoration(
                      labelText: context.l10n.waiterSearch, prefixIcon: const Icon(Icons.search)),
                  onSubmitted: (_) => _enter(),
                ),
                const SizedBox(height: 8),
              ],
              if (_waiters.isNotEmpty) ...[
                ConstrainedBox(
                  constraints: BoxConstraints(maxHeight: _keys ? 200 : 380),
                  child: SingleChildScrollView(
                    // A gutter for the scrollbar, which draws over the right edge.
                    padding: const EdgeInsets.only(right: 16),
                    child: WaiterTiles(
                        waiters: _waiters,
                        query: _search.text,
                        selected: _user.text.trim(),
                        onPick: _pick),
                  ),
                ),
                const SizedBox(height: 8),
              ],
              TextField(
                controller: _user,
                focusNode: _userFocus,
                onTap: _showKeys,
                decoration: InputDecoration(labelText: context.l10n.waiterUsername),
                onSubmitted: (_) => _passFocus.requestFocus(),
              ),
              TextField(
                controller: _pass,
                focusNode: _passFocus,
                onTap: _showKeys,
                obscureText: true,
                decoration: InputDecoration(labelText: context.l10n.waiterPassword),
                onSubmitted: (_) => _go(),
              ),
              if (_error != null) ...[
                const SizedBox(height: 8),
                Text(_error!, style: const TextStyle(color: AppColors.danger)),
              ],
              if (_waiters.isNotEmpty && _keys) ...[
                const SizedBox(height: 10),
                OnScreenKeyboard(
                  controller: _activeController,
                  keyHeight: 40,
                  enterLabel: _active == 'pass' ? context.l10n.waiterSignIn : context.l10n.waiterNext,
                  onEnter: _enter,
                ),
              ],
            ],
          ),
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonCancel)),
        OrbixButton(label: context.l10n.waiterSignIn, busy: _busy, onPressed: _busy ? null : _go),
      ],
    );
  }
}

// ---------------------------------------------------------------- move to another waiter (ADR-0067)

/// Which waiter takes the table over. Returns null when backed out.
Future<RestaurantWaiter?> pickWaiter(
    BuildContext context, String title, List<RestaurantWaiter> waiters) {
  return showDialog<RestaurantWaiter>(
    context: context,
    builder: (context) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(title),
      content: SizedBox(
        width: 560,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxHeight: 420),
          child: SingleChildScrollView(
            padding: const EdgeInsets.only(right: 16),
            child: WaiterTiles(waiters: waiters, onPick: (w) => Navigator.pop(context, w)),
          ),
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: Text(context.l10n.commonCancel)),
      ],
    ),
  );
}

// ---------------------------------------------------------------- item choices (ADR-0066)

/// What the waiter chose for an item.
typedef ItemChoice = ({List<String> optionUids, int course, bool held, String? note});

/// The item dialog: its choices ([groups], each with its rule), the course, a
/// hold, and a free note. Returns null when backed out.
Future<ItemChoice?> askItemChoices(
    BuildContext context, String productName, List<ModifierGroup> groups) {
  return showDialog<ItemChoice>(
    context: context,
    builder: (_) => _ItemChoicesDialog(productName: productName, groups: groups),
  );
}

class _ItemChoicesDialog extends StatefulWidget {
  const _ItemChoicesDialog({required this.productName, required this.groups});
  final String productName;
  final List<ModifierGroup> groups;
  @override
  State<_ItemChoicesDialog> createState() => _ItemChoicesDialogState();
}

class _ItemChoicesDialogState extends State<_ItemChoicesDialog> {
  final Map<String, Set<String>> _chosen = {};
  final _note = TextEditingController();
  int _course = 1;
  bool _held = false;

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  Set<String> _of(ModifierGroup g) => _chosen.putIfAbsent(g.uid, () => <String>{});

  void _toggle(ModifierGroup g, ModifierOption o) {
    setState(() {
      final set = _of(g);
      if (set.contains(o.uid)) {
        set.remove(o.uid);
      } else if (g.single) {
        set
          ..clear()
          ..add(o.uid);
      } else if (g.maxSelect == null || set.length < g.maxSelect!) {
        set.add(o.uid);
      }
    });
  }

  /// The first group whose minimum is not met yet, for the button hint.
  ModifierGroup? get _missing =>
      widget.groups.where((g) => _of(g).length < g.minSelect).firstOrNull;

  @override
  Widget build(BuildContext context) {
    final missing = _missing;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(widget.productName),
      content: SizedBox(
        width: 480,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              for (final g in widget.groups) ...[
                Row(
                  children: [
                    Text(g.name, style: const TextStyle(fontWeight: FontWeight.w700)),
                    const SizedBox(width: 8),
                    Text(g.rule, style: const TextStyle(color: AppColors.ink2, fontSize: 12)),
                  ],
                ),
                const SizedBox(height: 6),
                Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final o in g.options)
                      FilterChip(
                        label: Text(o.priced ? '${o.label} (+)' : o.label),
                        selected: _of(g).contains(o.uid),
                        onSelected: (_) => _toggle(g, o),
                      ),
                  ],
                ),
                const SizedBox(height: 14),
              ],
              Text(context.l10n.restDlgCourse, style: const TextStyle(fontWeight: FontWeight.w700)),
              const SizedBox(height: 6),
              SegmentedButton<int>(
                segments: [
                  ButtonSegment(value: 1, label: Text(context.l10n.restDlgCourseStarters)),
                  ButtonSegment(value: 2, label: Text(context.l10n.restDlgCourseMains)),
                  ButtonSegment(value: 3, label: Text(context.l10n.restDlgCourseDessert)),
                ],
                selected: {_course},
                onSelectionChanged: (s) => setState(() => _course = s.first),
              ),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(context.l10n.restDlgHold),
                value: _held,
                onChanged: (v) => setState(() => _held = v),
              ),
              TextField(
                controller: _note,
                maxLength: 200,
                decoration: InputDecoration(labelText: context.l10n.restDlgKitchenNote),
              ),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
        OrbixButton(
          label: missing == null
              ? context.l10n.commonAdd
              : context.l10n.restDlgChooseGroup(missing.name),
          onPressed: missing != null
              ? null
              : () {
                  final uids = <String>[
                    for (final g in widget.groups)
                      for (final o in g.options)
                        if (_of(g).contains(o.uid)) o.uid,
                  ];
                  final note = _note.text.trim();
                  Navigator.pop(context, (
                    optionUids: uids,
                    course: _course,
                    held: _held,
                    note: note.isEmpty ? null : note,
                  ));
                },
        ),
      ],
    );
  }
}

/// Which held course to fire. Returns null when backed out.
Future<int?> askFireCourse(BuildContext context, List<int> courses) {
  return showDialog<int>(
    context: context,
    builder: (_) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgFireWhichCourse),
      content: Wrap(
        spacing: 8,
        children: [
          for (final c in courses)
            OrbixButton(
                label: context.l10n.restDlgCourseN('$c'), onPressed: () => Navigator.pop(context, c)),
        ],
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
      ],
    ),
  );
}

// ---------------------------------------------------------------- split / merge

/// Chooses what moves to a new check: line uid → quantity. Returns null when
/// backed out or nothing was chosen.
Future<Map<String, double>?> askSplit(BuildContext context, RestaurantOrder order) {
  return showDialog<Map<String, double>>(
    context: context,
    builder: (_) => _SplitDialog(order: order),
  );
}

class _SplitDialog extends StatefulWidget {
  const _SplitDialog({required this.order});
  final RestaurantOrder order;
  @override
  State<_SplitDialog> createState() => _SplitDialogState();
}

class _SplitDialogState extends State<_SplitDialog> {
  final Map<String, double> _move = {};

  @override
  Widget build(BuildContext context) {
    // Add-ons move with their item, so only items are offered.
    final lines = widget.order.activeLines.where((l) => !l.isAddOn).toList();
    final chosen = _move.values.fold<double>(0, (s, q) => s + q);
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgSplitTitle),
      content: SizedBox(
        width: 460,
        child: ListView(
          shrinkWrap: true,
          children: [
            for (final l in lines)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Row(
                  children: [
                    Expanded(
                      child: Text(
                          '${l.productName}${l.note != null ? ' (${l.note})' : ''}',
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis),
                    ),
                    IconButton(
                        onPressed: (_move[l.uid] ?? 0) > 0
                            ? () => setState(() {
                                  final q = (_move[l.uid] ?? 0) - 1;
                                  if (q <= 0) {
                                    _move.remove(l.uid);
                                  } else {
                                    _move[l.uid] = q;
                                  }
                                })
                            : null,
                        icon: const Icon(Icons.remove_circle_outline)),
                    SizedBox(
                      width: 70,
                      child: Text(
                          '${formatAmount(_move[l.uid] ?? 0, decimals: 0)} / '
                          '${formatAmount(l.quantity, decimals: 0)}',
                          textAlign: TextAlign.center),
                    ),
                    IconButton(
                        onPressed: (_move[l.uid] ?? 0) + 1 <= l.quantity
                            ? () => setState(() => _move[l.uid] = (_move[l.uid] ?? 0) + 1)
                            : null,
                        icon: const Icon(Icons.add_circle_outline)),
                  ],
                ),
              ),
          ],
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
        OrbixButton(
            label: context.l10n.restDlgSplitMove(formatAmount(chosen, decimals: 0)),
            onPressed: chosen > 0 ? () => Navigator.pop(context, Map.of(_move)) : null),
      ],
    );
  }
}

/// Picks another live order to merge into this one.
Future<RestaurantOrder?> pickOrderToMerge(
    BuildContext context, List<RestaurantOrder> others) {
  return showDialog<RestaurantOrder>(
    context: context,
    builder: (_) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgMergeTitle),
      content: SizedBox(
        width: 420,
        child: others.isEmpty
            ? Text(context.l10n.restDlgMergeNone)
            : ListView(
                shrinkWrap: true,
                children: [
                  for (final o in others)
                    ListTile(
                      leading: const Icon(Icons.call_merge),
                      title: Text('${o.whereIn(context.l10n)} · ${o.orderNumber}'),
                      subtitle: Text(context.l10n
                          .restDlgMergeSub('${o.activeLines.length}', o.waiterName)),
                      onTap: () => Navigator.pop(context, o),
                    ),
                ],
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

// ---------------------------------------------------------------- move table

/// Picks a free (or any other) table to move an order to.
Future<RestaurantTable?> pickTable(BuildContext context,
    List<RestaurantTable> tables, {String? exceptUid}) {
  final choices = tables.where((t) => t.active && t.uid != exceptUid).toList();
  return showDialog<RestaurantTable>(
    context: context,
    builder: (_) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgMoveToTable),
      content: SizedBox(
        width: 420,
        child: SingleChildScrollView(
            child: Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            for (final t in choices)
              SizedBox(
                width: 92,
                height: 56,
                child: OutlinedButton(
                  onPressed: () => Navigator.pop(context, t),
                  style: OutlinedButton.styleFrom(padding: const EdgeInsets.symmetric(horizontal: 6)),
                  child: FittedBox(
                    fit: BoxFit.scaleDown,
                    child: Column(mainAxisSize: MainAxisSize.min, children: [
                      Text(t.name + (t.state == TableState.free ? '' : ' •')),
                      if (t.nextReservation != null) ...[
                        Text(reservedLabel(t.nextReservation!, context.l10n),
                            style: const TextStyle(
                                fontSize: 10,
                                fontWeight: FontWeight.w800,
                                color: AppColors.danger)),
                        Text(t.nextReservation!.guestName, style: const TextStyle(fontSize: 10)),
                      ],
                    ]),
                  ),
                ),
              ),
          ],
        )),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(context.l10n.commonCancel)),
      ],
    ),
  );
}

// ---------------------------------------------------------------- restaurant settings (this device)

/// This device's restaurant settings (ADR-0065 D-4, ADR-0066 D-6/D-8): for each
/// kitchen/bar station, where its slips print FROM THIS DEVICE and on what paper
/// width, and whether this device prints that station's slips for every till (a
/// kitchen PC with a USB printer). Plus: ask which waiter is serving on a shared
/// till. Device-specific, so stored here, not on the server.
///
/// [allowWaiterSetting] is false where waiter sign-in makes no sense (a kitchen
/// printer login).
Future<void> showStationPrinters(BuildContext context, List<PrepStation> stations,
    {bool allowWaiterSetting = true, bool allowRestaurantOnly = false}) async {
  // Android: the paired Bluetooth printers, read before the picker builds.
  await const ReceiptPrinter().refresh();
  if (!context.mounted) return;
  return showDialog<void>(
    context: context,
    builder: (_) => _StationPrintersDialog(
        stations: stations,
        allowWaiterSetting: allowWaiterSetting,
        allowRestaurantOnly: allowRestaurantOnly),
  );
}

class _StationPrintersDialog extends StatefulWidget {
  const _StationPrintersDialog(
      {required this.stations, required this.allowWaiterSetting, this.allowRestaurantOnly = false});
  final List<PrepStation> stations;
  final bool allowWaiterSetting;

  /// A manager (RESTAURANT.SETUP.MANAGE) may make this a restaurant-only till.
  final bool allowRestaurantOnly;
  @override
  State<_StationPrintersDialog> createState() => _StationPrintersDialogState();
}

class _StationPrintersDialogState extends State<_StationPrintersDialog> {
  AppConfig? _cfg;
  final List<String> _local = const ReceiptPrinter().listPrinters();
  String? _testing;

  @override
  void initState() {
    super.initState();
    AppConfig.load().then((c) {
      if (mounted) setState(() => _cfg = c);
    });
  }

  Future<void> _change(void Function(AppConfig cfg) edit) async {
    final cfg = _cfg;
    if (cfg == null) return;
    setState(() => edit(cfg));
    await cfg.save();
  }

  void _setPrinter(String stationUid, String? printer) => _change((cfg) {
        if (printer == null) {
          cfg.stationPrinters.remove(stationUid);
          // Printing for every till needs a printer on this device.
          cfg.agentStations.remove(stationUid);
        } else {
          cfg.stationPrinters[stationUid] = printer;
        }
      });

  Future<void> _test(PrepStation s) async {
    setState(() => _testing = s.uid);
    final err = await const RestaurantPrinting().testStation(s);
    if (!mounted) return;
    setState(() => _testing = null);
    showToast(context, err ?? context.l10n.restDlgTestSent(s.name), ok: err == null);
  }

  /// How this station prints, in one sentence, for the person setting it up.
  String _summary(AppConfig cfg, PrepStation s) {
    final t = context.l10n;
    final local = cfg.stationPrinters[s.uid];
    if (local != null && cfg.agentStations.contains(s.uid)) {
      return t.restDlgSummaryAgent(s.name, local);
    }
    if (local != null) return t.restDlgSummaryLocal(local);
    if (s.address.isNotEmpty) return t.restDlgSummaryNetwork(s.address);
    return t.restDlgSummaryNone(s.name);
  }

  @override
  Widget build(BuildContext context) {
    final cfg = _cfg;
    final stations = widget.stations.where((s) => s.active).toList();
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.restDlgSettingsTitle),
      content: SizedBox(
        width: 620,
        child: cfg == null
            ? const SizedBox(height: 80, child: Center(child: CircularProgressIndicator()))
            : SingleChildScrollView(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (widget.allowWaiterSetting) ...[
                      SectionLabel(context.l10n.waiterSignInTitle),
                      RadioGroup<WaiterPrompt>(
                        groupValue: cfg.waiterPrompt,
                        onChanged: (v) => _change((c) => c.waiterPrompt = v ?? WaiterPrompt.off),
                        child: Column(
                          children: [
                            for (final (value, title, detail) in [
                              (WaiterPrompt.off, context.l10n.restDlgPromptOff,
                                  context.l10n.restDlgPromptOffDetail),
                              (WaiterPrompt.newOrder, context.l10n.restDlgPromptNewOrder,
                                  context.l10n.restDlgPromptNewOrderDetail),
                              (WaiterPrompt.everyTable, context.l10n.restDlgPromptEveryTable,
                                  context.l10n.restDlgPromptEveryTableDetail),
                            ])
                              RadioListTile<WaiterPrompt>(
                                contentPadding: EdgeInsets.zero,
                                value: value,
                                title: Text(title),
                                subtitle: Text(detail),
                              ),
                          ],
                        ),
                      ),
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(context.l10n.restDlgTeamService),
                        subtitle: Text(context.l10n.restDlgTeamServiceDetail),
                        value: cfg.teamService,
                        onChanged: (v) => _change((c) => c.teamService = v),
                      ),
                      const Divider(),
                    ],
                    if (widget.allowRestaurantOnly) ...[
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(context.l10n.restDlgRestaurantOnly),
                        subtitle: Text(context.l10n.restDlgRestaurantOnlyDetail),
                        value: cfg.restaurantOnly,
                        onChanged: (v) => _change((c) => c.restaurantOnly = v),
                      ),
                      const Divider(),
                    ],
                    SectionLabel(context.l10n.restDlgPrintersSection),
                    const SizedBox(height: 6),
                    if (stations.isEmpty)
                      Text(context.l10n.restDlgNoStations)
                    else
                      for (final s in stations) _stationCard(cfg, s),
                  ],
                ),
              ),
      ),
      actions: [
        OrbixButton(label: context.l10n.commonDone, onPressed: () => Navigator.pop(context)),
      ],
    );
  }

  Widget _stationCard(AppConfig cfg, PrepStation s) {
    final local = cfg.stationPrinters[s.uid];
    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
          borderRadius: AppRadii.brSm, border: Border.all(color: AppColors.line2)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(s.name, style: const TextStyle(fontWeight: FontWeight.w700)),
              ),
              OrbixButton(
                label: context.l10n.restDlgTest,
                kind: BtnKind.ghost,
                busy: _testing == s.uid,
                onPressed: _testing == null ? () => _test(s) : null,
              ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                flex: 3,
                child: DropdownButtonFormField<String?>(
                  initialValue: local,
                  isExpanded: true,
                  decoration: InputDecoration(isDense: true, labelText: context.l10n.restDlgPrinter),
                  items: [
                    DropdownMenuItem<String?>(
                      value: null,
                      child: Text(s.address.isEmpty
                          ? context.l10n.restDlgNoneOnDevice
                          : context.l10n.restDlgNetworkPrinter(s.address)),
                    ),
                    for (final p in {..._local, ?local})
                      DropdownMenuItem<String?>(
                          value: p, child: Text(context.l10n.restDlgThisDevicePrinter(p))),
                  ],
                  onChanged: (v) => _setPrinter(s.uid, v),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                flex: 2,
                child: DropdownButtonFormField<int>(
                  initialValue: cfg.widthFor(s.uid),
                  isExpanded: true,
                  decoration: InputDecoration(isDense: true, labelText: context.l10n.restDlgPaper),
                  items: const [
                    DropdownMenuItem(value: 32, child: Text('58 mm')),
                    DropdownMenuItem(value: 48, child: Text('80 mm')),
                  ],
                  onChanged: (v) => _change((c) {
                    if (v != null) c.stationWidths[s.uid] = v;
                  }),
                ),
              ),
            ],
          ),
          CheckboxListTile(
            contentPadding: EdgeInsets.zero,
            controlAffinity: ListTileControlAffinity.leading,
            title: Text(context.l10n.restDlgPrintAllHere(s.name)),
            subtitle: Text(context.l10n.restDlgPrintAllHereDetail),
            value: cfg.agentStations.contains(s.uid),
            onChanged: local == null
                ? null
                : (v) => _change((c) {
                      if (v == true) {
                        c.agentStations.add(s.uid);
                      } else {
                        c.agentStations.remove(s.uid);
                      }
                    }),
          ),
          Text(_summary(cfg, s), style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
        ],
      ),
    );
  }
}
