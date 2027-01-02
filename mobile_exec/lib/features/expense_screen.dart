import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../services/expense_service.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// Record expense: what for, how much, from which account, when.
///
/// Repeat copies an earlier expense into the form. Nothing is recorded until
/// the button is pressed.
class ExpenseScreen extends StatefulWidget {
  const ExpenseScreen({super.key});

  @override
  State<ExpenseScreen> createState() => _ExpenseScreenState();
}

class _ExpenseScreenState extends State<ExpenseScreen> {
  final _amount = TextEditingController();
  final _note = TextEditingController();
  late final _dateText = TextEditingController(text: _date(_paidOn));
  List<Choice>? _kinds;
  List<Choice> _accounts = const [];
  List<Expense> _recent = const [];
  String? _loadError;
  String? _kind;
  String? _account;
  DateTime _paidOn = DateTime.now();
  bool _busy = false;
  bool _asked = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_asked) return;
    _asked = true;
    _load();
  }

  @override
  void dispose() {
    _amount.dispose();
    _note.dispose();
    _dateText.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final expenses = AppScope.of(context).expenses;
    setState(() => _loadError = null);
    try {
      final (kinds, accounts) =
          await (expenses.kinds(), expenses.accounts()).wait;
      if (!mounted) return;
      setState(() {
        _kinds = kinds;
        _accounts = accounts;
        _account = accounts.where((a) => a.usual).firstOrNull?.id;
      });
    } catch (_) {
      if (mounted) {
        setState(() => _loadError = 'Could not load this page. '
            'Check the connection, and that the server is up to date.');
      }
      return;
    }
    await _loadRecent();
  }

  /// Beside the form, never in its way.
  Future<void> _loadRecent() async {
    final scope = AppScope.of(context);
    if (!scope.session.can('CASH.VIEW')) return;
    try {
      final rows = await scope.expenses.recent();
      if (mounted) setState(() => _recent = rows);
    } catch (_) {
      // The form works without the list.
    }
  }

  double? get _value =>
      double.tryParse(_amount.text.trim().replaceAll(',', ''));

  String? get _missing => _kind == null
      ? 'Choose what it was for.'
      : (_value ?? 0) <= 0
          ? 'Type how much was paid.'
          : _account == null
              ? 'Choose where it was paid from.'
              : null;

  String _date(DateTime d) => '${d.day.toString().padLeft(2, '0')}/'
      '${d.month.toString().padLeft(2, '0')}/${d.year}';

  Future<void> _pickDate() async {
    final now = DateTime.now();
    final d = await showDatePicker(
      context: context,
      initialDate: _paidOn,
      firstDate: DateTime(now.year - 1),
      lastDate: now,
    );
    if (d != null && mounted) setState(() => _setDate(d));
  }

  void _repeat(Expense e) => setState(() {
        _kind = e.kind;
        _amount.text = e.amount == e.amount.roundToDouble()
            ? e.amount.toStringAsFixed(0)
            : e.amount.toStringAsFixed(2);
        _note.text = e.note;
        if (_accounts.any((a) => a.id == e.accountUid)) _account = e.accountUid;
        _setDate(DateTime.now());
      });

  void _setDate(DateTime d) {
    _paidOn = d;
    _dateText.text = _date(d);
  }

  Future<void> _submit() async {
    setState(() => _busy = true);
    try {
      final e = await AppScope.of(context).expenses.record(
            kind: _kind!,
            amount: _value!,
            paidOn: _paidOn,
            accountUid: _account!,
            note: _note.text.trim(),
          );
      if (!mounted) return;
      await showDoneSheet(context,
          title: 'Expense recorded', detail: '${e.what} · ${tzs(e.amount)}');
      if (mounted) Navigator.of(context).pop();
    } on ApiException catch (e) {
      _showError(e.message);
    } catch (_) {
      _showError('The expense could not be recorded. Check Recent expenses '
          'before trying again.');
      if (mounted) await _loadRecent();
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _showError(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
      behavior: SnackBarBehavior.floating,
      backgroundColor: HqColors.bad,
      content: Text(message),
    ));
  }

  Widget _chips(List<Choice> choices, String? chosen, ValueChanged<String> on) =>
      Wrap(
        spacing: 8,
        runSpacing: 4,
        children: [
          for (final c in choices)
            ChoiceChip(
              label: Text(c.label),
              selected: c.id == chosen,
              onSelected: _busy ? null : (_) => on(c.id),
            ),
        ],
      );

  @override
  Widget build(BuildContext context) {
    final kinds = _kinds;
    final missing = _missing;
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(title: const Text('Record expense', style: HqText.title)),
      body: _loadError != null
          ? Center(
              child: Padding(
                padding: const EdgeInsets.all(28),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(_loadError!,
                        style: HqText.body, textAlign: TextAlign.center),
                    const SizedBox(height: 14),
                    FilledButton(
                        onPressed: _load, child: const Text('Try again')),
                  ],
                ),
              ),
            )
          : kinds == null
              ? const Center(child: CircularProgressIndicator())
              : ListView(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
                  children: [
                    const SectionLabel(text: 'WHAT WAS IT FOR?'),
                    const SizedBox(height: 8),
                    _chips(kinds, _kind, (v) => setState(() => _kind = v)),
                    const SizedBox(height: 18),
                    HqField(
                      label: 'How much was paid?',
                      required: true,
                      controller: _amount,
                      keyboardType:
                          const TextInputType.numberWithOptions(decimal: true),
                      suffixText: 'TZS',
                      onChanged: (_) => setState(() {}),
                    ),
                    const SizedBox(height: 18),
                    const SectionLabel(text: 'PAID FROM'),
                    const SizedBox(height: 8),
                    _chips(
                        _accounts, _account, (v) => setState(() => _account = v)),
                    const SizedBox(height: 18),
                    HqField(
                      label: 'Date paid',
                      controller: _dateText,
                      readOnly: true,
                      prefix: Icons.calendar_today_outlined,
                      onTap: _busy ? null : _pickDate,
                    ),
                    const SizedBox(height: 18),
                    HqField(
                      label: 'Note',
                      controller: _note,
                      hint: 'Optional, e.g. January, receipt 1204',
                    ),
                    const SizedBox(height: 10),
                    Text(
                      'Paid from the till during a shift? Record it on the '
                      'till instead, so the drawer still balances.',
                      style: HqText.tiny,
                    ),
                    const SizedBox(height: 18),
                    FilledButton(
                      onPressed: _busy || missing != null ? null : _submit,
                      child: _busy
                          ? const SizedBox(
                              width: 20,
                              height: 20,
                              child: CircularProgressIndicator(
                                  strokeWidth: 2.2, color: Colors.white),
                            )
                          : const Text('Record expense'),
                    ),
                    if (missing != null) ...[
                      const SizedBox(height: 8),
                      Text(missing,
                          style: HqText.tiny, textAlign: TextAlign.center),
                    ],
                    if (_recent.isNotEmpty) ...[
                      const SizedBox(height: 26),
                      const SectionLabel(text: 'RECENT EXPENSES'),
                      const SizedBox(height: 10),
                      for (final e in _recent)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: HqCard(
                            child: Row(
                              children: [
                                Expanded(
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Text('${e.what} · ${tzs(e.amount)}',
                                          style: HqText.body),
                                      Text(
                                        [e.paidOn, if (e.note.isNotEmpty) e.note]
                                            .join(' · '),
                                        style: HqText.tiny,
                                      ),
                                    ],
                                  ),
                                ),
                                if (e.kind != null)
                                  TextButton(
                                    onPressed: _busy ? null : () => _repeat(e),
                                    child: const Text('Repeat'),
                                  ),
                              ],
                            ),
                          ),
                        ),
                    ],
                  ],
                ),
    );
  }
}
