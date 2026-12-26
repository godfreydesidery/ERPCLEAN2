part of 'session_menu.dart';

// ============================================================ till cash
//
// ERP ADR-0084 section A: safe drops, float top-ups, and counting a shift by
// payment type (and by note and coin when the company asks for it). Everything
// here is offered only when the session itself says the server knows it.

enum _SafeMove { drop, topUp }

/// Records cash moved between the drawer and the till's safe.
class _SafeMoveDialog extends ConsumerStatefulWidget {
  const _SafeMoveDialog({
    required this.move,
    required this.sessionUid,
    required this.safeName,
    required this.currency,
  });
  final _SafeMove move;
  final String sessionUid;
  final String safeName;
  final String currency;
  @override
  ConsumerState<_SafeMoveDialog> createState() => _SafeMoveDialogState();
}

class _SafeMoveDialogState extends ConsumerState<_SafeMoveDialog> {
  final _amount = TextEditingController();
  final _note = TextEditingController();
  bool _busy = false;

  /// One key for this entry, made once when the form opens and reused on every
  /// retry, so a lost response never moves the same cash twice.
  final String _entryId = ApiClient.newTxnId();

  bool get _drop => widget.move == _SafeMove.drop;

  @override
  void dispose() {
    _amount.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final amt = double.tryParse(_amount.text.trim()) ?? 0;
    if (amt <= 0) {
      showToast(context, context.l10n.sessionEnterAmount);
      return;
    }
    final t = context.l10n;
    final money = formatMoneyParts(amt, widget.currency);
    final approver = await _managerApproval(context, ref,
        action: _drop ? GatedAction.safeDrop : GatedAction.topUp,
        detail: _drop
            ? t.sessionSafeDropDetail(money, widget.safeName)
            : t.sessionTopUpDetail(money, widget.safeName));
    if (approver == _declined || !mounted) return;
    setState(() => _busy = true);
    final sessions = ref.read(sessionServiceProvider);
    final send = _drop ? sessions.safeDrop : sessions.topUp;
    final note = _note.text.trim();
    try {
      final done = await send(widget.sessionUid,
          amount: amt,
          entryId: _entryId,
          note: note.isEmpty ? null : note,
          authorisedByUid: approver);
      if (!mounted) return;
      Navigator.pop(context);
      // The server's amount: a retry is answered with the first entry.
      final recorded = formatMoneyParts(done.amount ?? amt, widget.currency);
      showToast(
          context,
          _drop
              ? t.sessionSafeDropRecorded(recorded)
              : t.sessionTopUpRecorded(recorded),
          ok: true);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _busy = false);
      showToast(context, _serverSentence(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(_drop ? t.sessionSafeDropTitle : t.sessionTopUpTitle),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 420),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                  _drop
                      ? t.sessionSafeDropHint(widget.safeName)
                      : t.sessionTopUpHint(widget.safeName),
                  style: const TextStyle(color: AppColors.ink2)),
              const SizedBox(height: 14),
              OrbixField(
                  label: t.sessionAmountLabel(widget.currency),
                  controller: _amount,
                  autofocus: true,
                  keyboardType:
                      const TextInputType.numberWithOptions(decimal: true),
                  inputFormatters: [
                    FilteringTextInputFormatter.allow(RegExp(r'[0-9.]'))
                  ],
                  big: true),
              const SizedBox(height: 12),
              OrbixField(
                  label: t.sessionNoteOptional,
                  controller: _note,
                  inputFormatters: [LengthLimitingTextInputFormatter(255)]),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(t.commonCancel)),
        OrbixButton(label: t.sessionRecord, busy: _busy, onPressed: _submit),
      ],
    );
  }
}

// ============================================================ notes and coins

/// Tanzanian notes and coins. 500 is both a note and a coin; the count is per
/// value, so it is asked for once.
const List<int> _tzsNotes = [10000, 5000, 2000, 1000, 500];
const List<int> _tzsCoins = [200, 100, 50];

/// How many of each note and coin, one field per value.
class _CashCounter {
  final Map<int, TextEditingController> fields = {
    for (final v in [..._tzsNotes, ..._tzsCoins]) v: TextEditingController(),
  };

  int quantity(int value) => int.tryParse(fields[value]!.text) ?? 0;

  double get total =>
      fields.keys.fold(0, (sum, v) => sum + v * quantity(v)).toDouble();

  /// Something was typed — an empty drawer is counted by typing a 0.
  bool get touched => fields.values.any((c) => c.text.isNotEmpty);

  List<CashDenomination> get denominations => [
        for (final v in fields.keys)
          if (quantity(v) > 0) (value: v, quantity: quantity(v)),
      ];

  void dispose() {
    for (final c in fields.values) {
      c.dispose();
    }
  }
}

/// The note and coin fields: two columns on a wide screen, so the whole count
/// is in view on a small till, one column on a phone.
class _CashCountFields extends StatelessWidget {
  const _CashCountFields(
      {required this.counter, required this.wide, required this.onChanged});
  final _CashCounter counter;
  final bool wide;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final notes = _column(t, t.sessionCountNotes, _tzsNotes);
    final coins = _column(t, t.sessionCountCoins, _tzsCoins);
    if (!wide) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [notes, const SizedBox(height: 8), coins],
      );
    }
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(child: notes),
        const SizedBox(width: 24),
        Expanded(child: coins),
      ],
    );
  }

  Widget _column(AppLocalizations t, String title, List<int> values) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
          for (final v in values) _row(t, v),
        ],
      );

  Widget _row(AppLocalizations t, int value) {
    final name = formatAmount(value, decimals: 0);
    return Padding(
      padding: const EdgeInsets.only(top: 4),
      child: Row(
        children: [
          Expanded(
            child: Text(value == 500 ? t.sessionCountNoteOrCoin(name) : name,
                style: const TextStyle(color: AppColors.ink2)),
          ),
          const SizedBox(width: 8),
          SizedBox(
            width: 68,
            child: Semantics(
              label: t.sessionCountHowMany(name),
              child: TextField(
                key: ValueKey('count-$value'),
                controller: counter.fields[value],
                autofocus: value == _tzsNotes.first,
                textAlign: TextAlign.right,
                keyboardType: TextInputType.number,
                textInputAction: TextInputAction.next,
                inputFormatters: [
                  FilteringTextInputFormatter.digitsOnly,
                  LengthLimitingTextInputFormatter(6),
                ],
                onChanged: (_) => onChanged(),
                decoration: const InputDecoration(
                    isDense: true,
                    contentPadding:
                        EdgeInsets.symmetric(horizontal: 10, vertical: 9)),
              ),
            ),
          ),
          const SizedBox(width: 8),
          SizedBox(
            width: 92,
            child: NumText(formatAmount(value * counter.quantity(value), decimals: 0),
                style: numStyle(size: 13.5)),
          ),
        ],
      ),
    );
  }
}

// ============================================================ counted / system

/// Counted beside the system's figure per payment type. [expectedCash] null
/// means the reader may not see system figures: only the count is shown.
class _CountList extends StatelessWidget {
  const _CountList({required this.counts, this.expectedCash});
  final List<SessionCount> counts;
  final double? expectedCash;

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final c in counts)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 3),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(c.tenderType.labelIn(t),
                    style: const TextStyle(fontWeight: FontWeight.w600)),
                Text(_line(t, c),
                    style: const TextStyle(
                        fontSize: 12.5, color: AppColors.ink2)),
              ],
            ),
          ),
      ],
    );
  }

  String _line(AppLocalizations t, SessionCount c) {
    final system = systemAmountOf(c, expectedCash);
    final counted = formatAmount(c.amount);
    return system == null
        ? t.sessionCountLine(counted)
        : t.sessionCountSystemLine(
            counted, formatAmount(system), formatAmount(c.amount - system));
  }
}

/// The server's refusal, kept on the form until the next try.
class _RefusalBox extends StatelessWidget {
  const _RefusalBox(this.text);
  final String text;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration: BoxDecoration(
          color: AppColors.dangerSoft,
          borderRadius: AppRadii.brSm,
          border: Border.all(color: const Color(0xFFFECACA)),
        ),
        child: Text(text,
            style: const TextStyle(
                color: AppColors.danger,
                fontSize: 13,
                fontWeight: FontWeight.w600)),
      );
}
