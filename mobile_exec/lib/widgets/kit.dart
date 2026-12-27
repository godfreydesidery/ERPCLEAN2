import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../app/format.dart';
import '../app/theme.dart';
import 'common.dart';
import '../core/export/report_doc.dart';
import '../core/export/report_share.dart';
import 'report_preview.dart';

/// Operational UI kit — the pieces the data-entry and report screens need.

// ---------------------------------------------------------------------------
// Text input
// ---------------------------------------------------------------------------

class HqField extends StatelessWidget {
  const HqField({
    super.key,
    required this.label,
    this.hint,
    this.controller,
    this.keyboardType,
    this.prefix,
    this.suffixText,
    this.helper,
    this.maxLines = 1,
    this.readOnly = false,
    this.onTap,
    this.onChanged,
    this.inputFormatters,
    this.required = false,
  });

  final ValueChanged<String>? onChanged;

  /// Replaces the digits-only rule a number keyboard gets by itself.
  final List<TextInputFormatter>? inputFormatters;
  final String label;
  final String? hint;
  final TextEditingController? controller;
  final TextInputType? keyboardType;
  final IconData? prefix;
  final String? suffixText;
  final String? helper;
  final int maxLines;
  final bool readOnly;
  final VoidCallback? onTap;
  final bool required;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _FieldLabel(label: label, required: required),
        const SizedBox(height: 7),
        TextField(
          controller: controller,
          keyboardType: keyboardType,
          maxLines: maxLines,
          readOnly: readOnly,
          onTap: onTap,
          onChanged: onChanged,
          style: const TextStyle(
            fontSize: 15,
            color: HqColors.ink,
            fontWeight: FontWeight.w500,
          ),
          inputFormatters: inputFormatters ??
              (keyboardType == TextInputType.number
                  ? <TextInputFormatter>[FilteringTextInputFormatter.digitsOnly]
                  : null),
          decoration: InputDecoration(
            hintText: hint,
            hintStyle: const TextStyle(color: HqColors.ink3, fontSize: 15),
            prefixIcon: prefix == null
                ? null
                : Icon(prefix, size: 19, color: HqColors.ink3),
            suffixText: suffixText,
            suffixStyle: const TextStyle(
              color: HqColors.ink2,
              fontSize: 13,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        if (helper != null) ...[
          const SizedBox(height: 6),
          Text(helper!, style: HqText.tiny),
        ],
      ],
    );
  }
}

class _FieldLabel extends StatelessWidget {
  const _FieldLabel({required this.label, this.required = false});

  final String label;
  final bool required;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Flexible(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              fontSize: 12.5,
              fontWeight: FontWeight.w700,
              color: HqColors.ink2,
            ),
          ),
        ),
        if (required)
          const Text(
            ' *',
            style: TextStyle(
              fontSize: 12.5,
              fontWeight: FontWeight.w700,
              color: HqColors.bad,
            ),
          ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Dropdown
// ---------------------------------------------------------------------------

class HqDropdown extends StatelessWidget {
  const HqDropdown({
    super.key,
    required this.label,
    required this.items,
    required this.value,
    required this.onChanged,
    this.hint,
    this.required = false,
  });

  final String label;
  final List<String> items;
  final String? value;
  final ValueChanged<String?> onChanged;
  final String? hint;
  final bool required;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _FieldLabel(label: label, required: required),
        const SizedBox(height: 7),
        DropdownButtonFormField<String>(
          initialValue: value,
          isExpanded: true,
          hint: Text(
            hint ?? 'Select',
            style: const TextStyle(color: HqColors.ink3, fontSize: 15),
          ),
          icon: const Icon(Icons.expand_more_rounded, color: HqColors.ink3),
          style: const TextStyle(
            fontSize: 15,
            color: HqColors.ink,
            fontWeight: FontWeight.w500,
          ),
          items: [
            for (final i in items)
              DropdownMenuItem<String>(
                value: i,
                child: Text(i, overflow: TextOverflow.ellipsis),
              ),
          ],
          onChanged: onChanged,
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------------------
// Quantity stepper
// ---------------------------------------------------------------------------

/// A quantity between a minus and a plus button. The number itself can be
/// tapped and typed over.
class QtyStepper extends StatefulWidget {
  const QtyStepper({
    super.key,
    required this.value,
    required this.onChanged,
    this.allowNegative = false,
    this.allowDecimals = false,
    this.unit,
  });

  final double value;
  final ValueChanged<double> onChanged;
  final bool allowNegative;

  /// Up to three decimals, for units measured rather than counted.
  final bool allowDecimals;
  final String? unit;

  @override
  State<QtyStepper> createState() => _QtyStepperState();
}

class _QtyStepperState extends State<QtyStepper> {
  late final _text = TextEditingController(text: plainNumber(widget.value));
  final _focus = FocusNode();

  @override
  void initState() {
    super.initState();
    _focus.addListener(_onFocus);
  }

  @override
  void didUpdateWidget(QtyStepper old) {
    super.didUpdateWidget(old);
    // Only when the number changed from outside: rewriting on every keystroke
    // would turn a half-typed "1." back into "1".
    if (_typed != widget.value) _show(widget.value);
  }

  @override
  void dispose() {
    _focus.dispose();
    _text.dispose();
    super.dispose();
  }

  /// What the box holds; an empty box or a lone minus counts as 0.
  double get _typed => double.tryParse(_text.text.replaceAll(',', '.')) ?? 0;

  void _show(double value) {
    final s = plainNumber(value);
    _text.value = TextEditingValue(
      text: s,
      selection: TextSelection.collapsed(offset: s.length),
    );
  }

  void _onFocus() {
    if (_focus.hasFocus) {
      // Typing replaces the number instead of adding to it.
      _text.selection =
          TextSelection(baseOffset: 0, extentOffset: _text.text.length);
    } else {
      _show(widget.value);
    }
  }

  void _step(int by) {
    var next = double.parse((_typed + by).toStringAsFixed(3));
    if (next < 0 && !widget.allowNegative) next = 0;
    if (next != _typed) widget.onChanged(next);
  }

  @override
  Widget build(BuildContext context) {
    final value = widget.value;
    final unit = widget.unit;
    final pattern = RegExp('^${widget.allowNegative ? '-?' : ''}'
        r'\d{0,9}'
        '${widget.allowDecimals ? r'([.,]\d{0,3})?' : ''}\$');
    return Container(
      decoration: BoxDecoration(
        color: HqColors.panel,
        borderRadius: BorderRadius.circular(HqRadii.sm),
        border: Border.all(color: HqColors.line2),
      ),
      child: Row(
        children: [
          _StepButton(
            icon: Icons.remove_rounded,
            onTap: () => _step(-1),
          ),
          Expanded(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Semantics(
                  label: 'Quantity',
                  child: TextField(
                    controller: _text,
                    focusNode: _focus,
                    textAlign: TextAlign.center,
                    keyboardType: TextInputType.numberWithOptions(
                      signed: widget.allowNegative,
                      decimal: widget.allowDecimals,
                    ),
                    textInputAction: TextInputAction.done,
                    inputFormatters: [
                      TextInputFormatter.withFunction((old, next) =>
                          pattern.hasMatch(next.text) ? next : old),
                    ],
                    onChanged: (_) => widget.onChanged(_typed),
                    style: TextStyle(
                      fontSize: 22,
                      height: 1.2,
                      fontWeight: FontWeight.w700,
                      color: value < 0 ? HqColors.bad : HqColors.ink,
                    ),
                    // The line under the number shows it can be typed in.
                    decoration: const InputDecoration(
                      isDense: true,
                      filled: false,
                      contentPadding: EdgeInsets.symmetric(vertical: 4),
                      border: UnderlineInputBorder(
                          borderSide: BorderSide(color: HqColors.line2)),
                      enabledBorder: UnderlineInputBorder(
                          borderSide: BorderSide(color: HqColors.line2)),
                      focusedBorder: UnderlineInputBorder(
                          borderSide: BorderSide(color: HqColors.brand)),
                    ),
                  ),
                ),
                if (unit != null)
                  Text(unit, style: HqText.tiny, maxLines: 1),
              ],
            ),
          ),
          _StepButton(
            icon: Icons.add_rounded,
            onTap: () => _step(1),
          ),
        ],
      ),
    );
  }
}

class _StepButton extends StatelessWidget {
  const _StepButton({required this.icon, required this.onTap});

  final IconData icon;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: Colors.transparent,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(HqRadii.sm),
        child: SizedBox(
          width: 54,
          height: 60,
          child: Icon(icon, size: 22, color: HqColors.brand),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Action tile — the operations hub
// ---------------------------------------------------------------------------

class ActionTile extends StatelessWidget {
  const ActionTile({
    super.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.tint,
    this.onTap,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final Color tint;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: HqColors.panel,
      borderRadius: BorderRadius.circular(16),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(16),
        child: Container(
          padding: const EdgeInsets.all(16),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: HqColors.line),
          ),
          child: Row(
            children: [
              Container(
                width: 44,
                height: 44,
                decoration: BoxDecoration(
                  color: tint.withValues(alpha: 0.10),
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Icon(icon, color: tint, size: 22),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      title,
                      style: const TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w600,
                        color: HqColors.ink,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      subtitle,
                      style: HqText.tiny,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              const Icon(Icons.chevron_right, color: HqColors.ink3, size: 20),
            ],
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Search field
// ---------------------------------------------------------------------------

class HqSearchField extends StatelessWidget {
  const HqSearchField({
    super.key,
    required this.hint,
    this.onChanged,
    this.controller,
  });

  final String hint;
  final ValueChanged<String>? onChanged;
  final TextEditingController? controller;

  @override
  Widget build(BuildContext context) {
    return TextField(
      controller: controller,
      onChanged: onChanged,
      style: const TextStyle(fontSize: 15, color: HqColors.ink),
      decoration: InputDecoration(
        hintText: hint,
        hintStyle: const TextStyle(color: HqColors.ink3, fontSize: 15),
        prefixIcon: const Icon(Icons.search_rounded,
            size: 20, color: HqColors.ink3),
        contentPadding: const EdgeInsets.symmetric(vertical: 14),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Filter chips row
// ---------------------------------------------------------------------------

class FilterChipsRow extends StatelessWidget {
  const FilterChipsRow({
    super.key,
    required this.options,
    required this.selected,
    required this.onSelected,
  });

  final List<String> options;
  final int selected;
  final ValueChanged<int> onSelected;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 36,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        itemCount: options.length,
        separatorBuilder: (_, __) => const SizedBox(width: 8),
        itemBuilder: (context, i) {
          final on = i == selected;
          return GestureDetector(
            onTap: () => onSelected(i),
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 140),
              padding: const EdgeInsets.symmetric(horizontal: 15),
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: on ? HqColors.brand : HqColors.panel,
                borderRadius: BorderRadius.circular(20),
                border: Border.all(color: on ? HqColors.brand : HqColors.line2),
              ),
              child: Text(
                options[i],
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w600,
                  color: on ? Colors.white : HqColors.ink2,
                ),
              ),
            ),
          );
        },
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Share / export sheet
// ---------------------------------------------------------------------------

/// Previews a report, then sends it off the phone.
///
/// The owner picks a format, checks it on screen, and taps Send; the phone's
/// own share sheet opens with WhatsApp, email, Drive and Files on it. This app
/// deliberately does not target one chat app itself — the system sheet already
/// lists every app the owner has, and an app-specific button would break the
/// day WhatsApp is not installed.
Future<void> showShareSheet(BuildContext context, ExportDoc doc) {
  return showModalBottomSheet<void>(
    context: context,
    backgroundColor: Colors.transparent,
    isScrollControlled: true,
    builder: (context) => _ShareSheet(doc: doc),
  );
}

/// The app-bar share button.
///
/// [doc] is read at tap time, not at build time, so the sheet always carries
/// what is on screen. Before the report has loaded there is nothing to send,
/// and the button says so instead of doing nothing.
Widget shareAction(BuildContext context, ExportDoc? Function() doc) {
  return IconButton(
    tooltip: 'Share',
    icon: const Icon(Icons.ios_share_rounded),
    onPressed: () {
      final ready = doc();
      if (ready == null) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            behavior: SnackBarBehavior.floating,
            backgroundColor: HqColors.ink,
            content: Text('The report is still loading.'),
          ),
        );
        return;
      }
      showShareSheet(context, ready);
    },
  );
}

class _ShareSheet extends StatefulWidget {
  const _ShareSheet({required this.doc});

  final ExportDoc doc;

  @override
  State<_ShareSheet> createState() => _ShareSheetState();
}

class _ShareSheetState extends State<_ShareSheet> {
  ExportFormat _format = ExportFormat.pdf;
  bool _busy = false;

  /// Anchors the share popover on a tablet. Ignored on a phone.
  Rect? get _origin {
    final box = context.findRenderObject() as RenderBox?;
    if (box == null || !box.hasSize) return null;
    return box.localToGlobal(Offset.zero) & box.size;
  }

  Future<void> _send() async {
    if (_busy) return;
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    try {
      await shareDoc(widget.doc, _format, origin: _origin);
      if (mounted) navigator.pop();
    } catch (_) {
      if (mounted) navigator.pop();
      messenger.showSnackBar(
        const SnackBar(
          behavior: SnackBarBehavior.floating,
          backgroundColor: HqColors.bad,
          content: Text('The report could not be prepared for sending.'),
        ),
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _preview() async {
    final navigator = Navigator.of(context);
    final doc = widget.doc;
    final format = _format;
    navigator.pop();
    await openReportPreview(navigator.context, doc, format);
  }

  Future<void> _copy() async {
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    await Clipboard.setData(ClipboardData(text: widget.doc.toPlainText()));
    if (mounted) navigator.pop();
    messenger.showSnackBar(
      const SnackBar(
        behavior: SnackBarBehavior.floating,
        backgroundColor: HqColors.ink,
        content: Text('Copied. Paste it into any chat.'),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final doc = widget.doc;
    final lines = doc.rows.length;

    return Container(
      decoration: const BoxDecoration(
        color: HqColors.panel,
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      padding: const EdgeInsets.fromLTRB(20, 12, 20, 8),
      child: SafeArea(
        top: false,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Center(
              child: Container(
                width: 38,
                height: 4,
                decoration: BoxDecoration(
                  color: HqColors.line2,
                  borderRadius: BorderRadius.circular(2),
                ),
              ),
            ),
            const SizedBox(height: 18),
            const Text('Share report', style: HqText.title),
            const SizedBox(height: 3),
            Text(
              doc.subtitle == null ? doc.title : '${doc.title} — ${doc.subtitle}',
              style: HqText.body,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
            ),
            const SizedBox(height: 3),
            Text(
              lines == 1 ? '1 line' : '$lines lines',
              style: HqText.tiny,
            ),
            const SizedBox(height: 18),
            const Text(
              'FORMAT',
              style: TextStyle(
                fontSize: 11,
                fontWeight: FontWeight.w700,
                color: HqColors.ink3,
                letterSpacing: 0.7,
              ),
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                for (var i = 0; i < ExportFormat.values.length; i++) ...[
                  Expanded(
                    child: GestureDetector(
                      onTap: () => setState(
                          () => _format = ExportFormat.values[i]),
                      child: Container(
                        padding: const EdgeInsets.symmetric(vertical: 11),
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: ExportFormat.values[i] == _format
                              ? HqColors.brandSoft
                              : HqColors.panel,
                          borderRadius: BorderRadius.circular(HqRadii.sm),
                          border: Border.all(
                            color: ExportFormat.values[i] == _format
                                ? HqColors.brand
                                : HqColors.line2,
                            width: ExportFormat.values[i] == _format ? 1.6 : 1,
                          ),
                        ),
                        child: Text(
                          ExportFormat.values[i].label,
                          style: TextStyle(
                            fontSize: 13.5,
                            fontWeight: FontWeight.w700,
                            color: ExportFormat.values[i] == _format
                                ? HqColors.brand
                                : HqColors.ink2,
                          ),
                        ),
                      ),
                    ),
                  ),
                  if (i != ExportFormat.values.length - 1)
                    const SizedBox(width: 10),
                ],
              ],
            ),
            const SizedBox(height: 7),
            Text(_format.hint, style: HqText.tiny),
            const SizedBox(height: 20),
            _ShareRow(
              icon: Icons.visibility_outlined,
              tint: HqColors.brand,
              title: 'Preview',
              subtitle: 'See it before anyone else does',
              onTap: _busy ? null : _preview,
            ),
            const SizedBox(height: 10),
            _ShareRow(
              icon: Icons.ios_share_rounded,
              tint: const Color(0xFF25D366),
              title: _busy ? 'Preparing…' : 'Send',
              subtitle: 'WhatsApp, email, or anywhere else',
              onTap: _busy ? null : _send,
            ),
            const SizedBox(height: 10),
            _ShareRow(
              icon: Icons.copy_rounded,
              tint: HqColors.ink2,
              title: 'Copy as text',
              subtitle: 'Paste it straight into a chat',
              onTap: _busy ? null : _copy,
            ),
            const SizedBox(height: 12),
          ],
        ),
      ),
    );
  }
}

class _ShareRow extends StatelessWidget {
  const _ShareRow({
    required this.icon,
    required this.tint,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final IconData icon;
  final Color tint;
  final String title;
  final String subtitle;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: Colors.transparent,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(HqRadii.sm),
        child: Opacity(
          opacity: onTap == null ? 0.55 : 1,
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(HqRadii.sm),
              border: Border.all(color: HqColors.line),
            ),
            child: Row(
              children: [
                Container(
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(
                    color: tint.withValues(alpha: 0.12),
                    borderRadius: BorderRadius.circular(10),
                  ),
                  child: Icon(icon, size: 20, color: tint),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        style: const TextStyle(
                          fontSize: 14.5,
                          fontWeight: FontWeight.w600,
                          color: HqColors.ink,
                        ),
                      ),
                      Text(subtitle, style: HqText.tiny, maxLines: 1),
                    ],
                  ),
                ),
                const Icon(Icons.chevron_right, size: 18, color: HqColors.ink3),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Success confirmation
// ---------------------------------------------------------------------------

Future<void> showDoneSheet(
  BuildContext context, {
  required String title,
  required String detail,
}) {
  return showModalBottomSheet<void>(
    context: context,
    backgroundColor: Colors.transparent,
    builder: (context) => Container(
      decoration: const BoxDecoration(
        color: HqColors.panel,
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      padding: const EdgeInsets.fromLTRB(24, 26, 24, 16),
      child: SafeArea(
        top: false,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 68,
              height: 68,
              decoration: const BoxDecoration(
                color: HqColors.goodSoft,
                shape: BoxShape.circle,
              ),
              child: const Icon(Icons.check_rounded,
                  size: 36, color: HqColors.good),
            ),
            const SizedBox(height: 18),
            Text(title, style: HqText.title, textAlign: TextAlign.center),
            const SizedBox(height: 6),
            Text(detail, style: HqText.body, textAlign: TextAlign.center),
            const SizedBox(height: 22),
            FilledButton(
              onPressed: () => Navigator.of(context).pop(),
              child: const Text('Done'),
            ),
            const SizedBox(height: 6),
          ],
        ),
      ),
    ),
  );
}

// ---------------------------------------------------------------------------
// A labelled figure, used across the report screens
// ---------------------------------------------------------------------------

class FigureRow extends StatelessWidget {
  const FigureRow({
    super.key,
    required this.label,
    required this.value,
    this.emphasise = false,
    this.valueColor,
  });

  final String label;
  final String value;
  final bool emphasise;
  final Color? valueColor;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 7),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(
            child: Text(
              label,
              style: TextStyle(
                fontSize: 14,
                color: emphasise ? HqColors.ink : HqColors.ink2,
                fontWeight: emphasise ? FontWeight.w700 : FontWeight.w400,
              ),
            ),
          ),
          const SizedBox(width: 12),
          // Shrinks rather than wrapping: a full amount is much wider than the
          // abbreviated one this row was sized for.
          Expanded(
            child: Amount(
              value,
              alignment: Alignment.centerRight,
              style: TextStyle(
                fontSize: emphasise ? 16 : 14.5,
                fontWeight: FontWeight.w700,
                color: valueColor ?? HqColors.ink,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// Date range
// ---------------------------------------------------------------------------

const _months = <String>[
  'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
  'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
];

String formatDay(DateTime d) => '${d.day} ${_months[d.month - 1]} ${d.year}';

/// "1 Aug – 19 Aug 2026", collapsing the year when both ends share it.
///
/// One day is a single date: "27 Dec 2026".
String formatRange(DateTimeRange r) {
  if (DateUtils.isSameDay(r.start, r.end)) return formatDay(r.end);
  final sameYear = r.start.year == r.end.year;
  final start = sameYear
      ? '${r.start.day} ${_months[r.start.month - 1]}'
      : formatDay(r.start);
  return '$start \u2013 ${formatDay(r.end)}';
}

/// Asks for a first and last day. Null when dismissed.
Future<DateTimeRange?> pickPeriod(BuildContext context, DateTimeRange range) =>
    showDateRangePicker(
      context: context,
      initialDateRange: range,
      firstDate: DateTime(2020),
      lastDate: DateTime(2030, 12, 31),
      helpText: 'Choose the period',
      saveText: 'Apply',
      builder: (context, child) => Theme(
        data: Theme.of(context).copyWith(
          colorScheme: Theme.of(context).colorScheme.copyWith(
                primary: HqColors.brand,
                onPrimary: Colors.white,
                surface: HqColors.panel,
                onSurface: HqColors.ink,
              ),
        ),
        child: child!,
      ),
    );

/// The periods every sales report offers, in this order.
enum ReportPeriod {
  today('Today'),
  yesterday('Yesterday'),
  thisWeek('This week'),
  last7Days('Last 7 days'),
  thisMonth('This month'),
  lastMonth('Last month'),
  thisYear('This year'),
  custom('Custom');

  const ReportPeriod(this.label);

  final String label;

  /// The days this period covers. [custom] has none of its own: today.
  DateTimeRange range([DateTime? now]) {
    final n = now ?? DateTime.now();
    final today = DateTime(n.year, n.month, n.day);
    DateTime back(int days) => DateTime(n.year, n.month, n.day - days);
    return switch (this) {
      yesterday => DateTimeRange(start: back(1), end: back(1)),
      thisWeek => DateTimeRange(start: back(n.weekday - 1), end: today),
      last7Days => DateTimeRange(start: back(6), end: today),
      thisMonth => DateTimeRange(start: DateTime(n.year, n.month), end: today),
      // Day 0 of this month is the last day of the previous one.
      lastMonth => DateTimeRange(
          start: DateTime(n.year, n.month - 1), end: DateTime(n.year, n.month, 0)),
      thisYear => DateTimeRange(start: DateTime(n.year), end: today),
      _ => DateTimeRange(start: today, end: today),
    };
  }
}

/// The period buttons and the dates they stand for. "Custom" asks for the
/// dates.
class PeriodBar extends StatelessWidget {
  const PeriodBar({
    super.key,
    required this.period,
    required this.range,
    required this.onChanged,
  });

  final ReportPeriod period;
  final DateTimeRange range;
  final void Function(ReportPeriod period, DateTimeRange range) onChanged;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        FilterChipsRow(
          options: [for (final p in ReportPeriod.values) p.label],
          selected: period.index,
          onSelected: (i) async {
            final p = ReportPeriod.values[i];
            if (p != ReportPeriod.custom) {
              onChanged(p, p.range());
              return;
            }
            final picked = await pickPeriod(context, range);
            if (picked != null) onChanged(p, picked);
          },
        ),
        const SizedBox(height: 10),
        DateRangeBar(
          range: range,
          onChanged: (r) => onChanged(ReportPeriod.custom, r),
        ),
      ],
    );
  }
}

/// The date-range bar the client asked for: shows the period in force and
/// opens a picker to change it. Mockup — changing it relabels the report.
class DateRangeBar extends StatelessWidget {
  const DateRangeBar({
    super.key,
    required this.range,
    required this.onChanged,
    this.label = 'Period',
  });

  final DateTimeRange range;
  final ValueChanged<DateTimeRange> onChanged;
  final String label;

  Future<void> _pick(BuildContext context) async {
    final picked = await pickPeriod(context, range);
    if (picked != null) onChanged(picked);
  }

  @override
  Widget build(BuildContext context) {
    final days = range.end.difference(range.start).inDays + 1;

    return Material(
      color: HqColors.panel,
      borderRadius: BorderRadius.circular(HqRadii.sm),
      child: InkWell(
        onTap: () => _pick(context),
        borderRadius: BorderRadius.circular(HqRadii.sm),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(HqRadii.sm),
            border: Border.all(color: HqColors.line2),
          ),
          child: Row(
            children: [
              const Icon(Icons.date_range_rounded,
                  size: 20, color: HqColors.brand),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      label.toUpperCase(),
                      style: const TextStyle(
                        fontSize: 9.5,
                        fontWeight: FontWeight.w700,
                        color: HqColors.ink3,
                        letterSpacing: 0.7,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      formatRange(range),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w600,
                        color: HqColors.ink,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Text('$days ${days == 1 ? 'day' : 'days'}',
                  style: HqText.tiny),
              const SizedBox(width: 6),
              const Icon(Icons.expand_more_rounded,
                  size: 20, color: HqColors.ink3),
            ],
          ),
        ),
      ),
    );
  }
}

/// A single "as at" date, for position reports like stock and valuation.
class AsAtBar extends StatelessWidget {
  const AsAtBar({super.key, required this.date, required this.onChanged});

  final DateTime date;
  final ValueChanged<DateTime> onChanged;

  Future<void> _pick(BuildContext context) async {
    final picked = await showDatePicker(
      context: context,
      initialDate: date,
      firstDate: DateTime(2020),
      lastDate: DateTime(2030, 12, 31),
      helpText: 'Stock as at',
      builder: (context, child) => Theme(
        data: Theme.of(context).copyWith(
          colorScheme: Theme.of(context).colorScheme.copyWith(
                primary: HqColors.brand,
                onPrimary: Colors.white,
                surface: HqColors.panel,
                onSurface: HqColors.ink,
              ),
        ),
        child: child!,
      ),
    );
    if (picked != null) onChanged(picked);
  }

  @override
  Widget build(BuildContext context) {
    return Material(
      color: HqColors.panel,
      borderRadius: BorderRadius.circular(HqRadii.sm),
      child: InkWell(
        onTap: () => _pick(context),
        borderRadius: BorderRadius.circular(HqRadii.sm),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(HqRadii.sm),
            border: Border.all(color: HqColors.line2),
          ),
          child: Row(
            children: [
              const Icon(Icons.event_rounded, size: 20, color: HqColors.brand),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'STOCK AS AT',
                      style: TextStyle(
                        fontSize: 9.5,
                        fontWeight: FontWeight.w700,
                        color: HqColors.ink3,
                        letterSpacing: 0.7,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      formatDay(date),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w600,
                        color: HqColors.ink,
                      ),
                    ),
                  ],
                ),
              ),
              const Icon(Icons.expand_more_rounded,
                  size: 20, color: HqColors.ink3),
            ],
          ),
        ),
      ),
    );
  }
}
