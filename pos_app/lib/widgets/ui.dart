import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../app/theme.dart';
import '../core/money.dart';
import '../l10n/l10n.dart';

/// Allows only a non-negative decimal (digits with at most one dot). Shared by the
/// POS numeric fields (tender / quantity / discount) so a hardware keyboard types
/// clean numbers into the same box the on-screen keypad drives.
final TextInputFormatter decimalInputFormatter =
    TextInputFormatter.withFunction((oldValue, newValue) {
  final text = newValue.text;
  if (text.isEmpty) return newValue;
  return RegExp(r'^\d*\.?\d*$').hasMatch(text) ? newValue : oldValue;
});

/// [decimalInputFormatter] for money: marks the thousands while typing, with the
/// caret kept behind the same digit. Read the box with [parseAmount].
final TextInputFormatter amountInputFormatter =
    TextInputFormatter.withFunction((oldValue, newValue) {
  final added = newValue.text.length - oldValue.text.length + _selected(oldValue);
  if (added > 1 && newValue.text.contains(',')) {
    // Pasted: "1,234.50" is a number; "12,50" may mean twelve and a half.
    final at = oldValue.selection.isValid ? oldValue.selection.start : 0;
    final pasted = at + added <= newValue.text.length
        ? newValue.text.substring(at, at + added)
        : newValue.text;
    if (pasted.contains(',') &&
        !RegExp(r'^\s*\d{1,3}(,\d{3})+(\.\d*)?\s*$').hasMatch(pasted)) {
      return oldValue;
    }
  }
  final caret = newValue.selection.isValid ? newValue.selection.end : newValue.text.length;
  var before = newValue.text.substring(0, caret).replaceAll(RegExp(r'[,\s]'), '');
  var after = newValue.text.substring(caret).replaceAll(RegExp(r'[,\s]'), '');
  // Backspace or Delete on a mark takes the digit beside it.
  if (added == -1 && before + after == oldValue.text.replaceAll(',', '')) {
    if (caret < oldValue.selection.end) {
      if (before.isNotEmpty) before = before.substring(0, before.length - 1);
    } else if (after.isNotEmpty) {
      after = after.substring(1);
    }
  }
  final raw = '$before$after';
  if (!RegExp(r'^\d*\.?\d*$').hasMatch(raw)) return oldValue;
  final text = groupAmount(raw);
  var offset = 0;
  for (var left = before.length; left > 0; offset++) {
    if (text[offset] != ',') left--;
  }
  return TextEditingValue(text: text, selection: TextSelection.collapsed(offset: offset));
});

int _selected(TextEditingValue v) =>
    v.selection.isValid ? v.selection.end - v.selection.start : 0;

/// The OrbixPOS wordmark: ◆ Orbix**POS** (prototype `.brand`).
class Brand extends StatelessWidget {
  const Brand({super.key, this.large = false, this.onDark = false});
  final bool large;
  final bool onDark;

  @override
  Widget build(BuildContext context) {
    final markSize = large ? 34.0 : 22.0;
    final nameSize = large ? 28.0 : 18.0;
    final mark = onDark ? Colors.white : AppColors.brand;
    final ink = onDark ? Colors.white : AppColors.ink;
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Text('◆',
            style: TextStyle(color: mark, fontSize: markSize, height: 1)),
        const SizedBox(width: 9),
        Text.rich(
          TextSpan(
            style: TextStyle(
                fontSize: nameSize,
                fontWeight: FontWeight.w600,
                letterSpacing: .2,
                color: ink),
            children: [
              const TextSpan(text: 'Orbix'),
              TextSpan(
                  text: 'POS',
                  style: TextStyle(
                      color: onDark ? Colors.white : AppColors.brand,
                      fontWeight: FontWeight.w800)),
            ],
          ),
        ),
      ],
    );
  }
}

enum BtnKind { primary, ghost, danger, clear }

/// A flat button matching the prototype `.btn` variants.
class OrbixButton extends StatelessWidget {
  const OrbixButton({
    super.key,
    required this.label,
    this.onPressed,
    this.icon,
    this.kind = BtnKind.primary,
    this.block = false,
    this.large = false,
    this.busy = false,
  });

  final String label;
  final VoidCallback? onPressed;
  final IconData? icon;
  final BtnKind kind;
  final bool block;
  final bool large;
  final bool busy;

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null && !busy;
    late Color bg, fg, border;
    switch (kind) {
      case BtnKind.primary:
        bg = AppColors.brand;
        fg = Colors.white;
        border = Colors.transparent;
        break;
      case BtnKind.ghost:
        bg = AppColors.panel;
        fg = AppColors.ink;
        border = AppColors.line2;
        break;
      case BtnKind.danger:
        bg = AppColors.dangerSoft;
        fg = AppColors.danger;
        border = const Color(0xFFFECACA);
        break;
      case BtnKind.clear:
        bg = AppColors.clear;
        fg = Colors.white;
        border = Colors.transparent;
        break;
    }
    final child = Row(
      mainAxisSize: block ? MainAxisSize.max : MainAxisSize.min,
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        if (busy)
          Padding(
            padding: const EdgeInsets.only(right: 8),
            child: SizedBox(
                width: 16,
                height: 16,
                child: CircularProgressIndicator(strokeWidth: 2, color: fg)),
          )
        else if (icon != null)
          Padding(padding: const EdgeInsets.only(right: 8), child: Icon(icon, size: 18)),
        Flexible(
          child: Text(label,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                  fontWeight: FontWeight.w600,
                  fontSize: large ? 16 : 14,
                  color: fg)),
        ),
      ],
    );
    return Opacity(
      opacity: enabled ? 1 : .45,
      child: Material(
        color: bg,
        borderRadius: AppRadii.brSm,
        child: InkWell(
          borderRadius: AppRadii.brSm,
          onTap: enabled ? onPressed : null,
          child: Container(
            padding: EdgeInsets.symmetric(
                horizontal: large ? 22 : 18, vertical: large ? 14 : 11),
            decoration: BoxDecoration(
              borderRadius: AppRadii.brSm,
              border: Border.all(color: border),
            ),
            child: child,
          ),
        ),
      ),
    );
  }
}

/// The green "Pay" call-to-action (`.btn--pay`) — small label above a big amount.
class PayButton extends StatelessWidget {
  const PayButton({
    super.key,
    required this.label,
    required this.amount,
    this.onPressed,
    this.icon = Icons.payments_outlined,
    this.busy = false,
  });
  final String label;
  final String amount;
  final VoidCallback? onPressed;
  final IconData icon;

  /// Waiting for the ERP: a spinner in place of the icon, the button stays
  /// bright (it is working, not unavailable) and ignores taps.
  final bool busy;

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null || busy;
    return Opacity(
      opacity: enabled ? 1 : .5,
      child: Material(
        color: AppColors.pay,
        borderRadius: AppRadii.brSm,
        child: InkWell(
          borderRadius: AppRadii.brSm,
          onTap: busy ? null : onPressed,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 12),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                if (busy)
                  const SizedBox(
                      width: 20,
                      height: 20,
                      child: CircularProgressIndicator(strokeWidth: 2.4, color: Colors.white))
                else
                  Icon(icon, color: Colors.white, size: 20),
                const SizedBox(width: 10),
                Flexible(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(label,
                          style: const TextStyle(
                              color: Colors.white70,
                              fontWeight: FontWeight.w600,
                              fontSize: 12,
                              height: 1.1)),
                      NumText(amount,
                          alignment: Alignment.centerLeft,
                          style: const TextStyle(
                              color: Colors.white,
                              fontWeight: FontWeight.w800,
                              fontSize: 18,
                              height: 1.1,
                              fontFeatures: kTabular)),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// "Slow connection — still waiting for the ERP…", shown once [active] has
/// lasted [after]. On a weak line a request can take up to ~45 s (15 s to
/// connect, 30 s to answer); without this a greyed-out button looks frozen and
/// staff tap again or restart the app.
class SlowWaitHint extends StatefulWidget {
  const SlowWaitHint({super.key, required this.active, this.after = const Duration(seconds: 5)});
  final bool active;
  final Duration after;

  @override
  State<SlowWaitHint> createState() => _SlowWaitHintState();
}

class _SlowWaitHintState extends State<SlowWaitHint> {
  Timer? _timer;
  bool _slow = false;

  @override
  void initState() {
    super.initState();
    if (widget.active) _arm();
  }

  @override
  void didUpdateWidget(SlowWaitHint old) {
    super.didUpdateWidget(old);
    if (widget.active && !old.active) _arm();
    if (!widget.active && old.active) {
      _timer?.cancel();
      _slow = false;
    }
  }

  void _arm() {
    _timer?.cancel();
    _slow = false;
    _timer = Timer(widget.after, () {
      if (mounted) setState(() => _slow = true);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (!widget.active || !_slow) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        children: [
          const Icon(Icons.network_check, size: 16, color: AppColors.warn),
          const SizedBox(width: 6),
          Expanded(
            child: Text(context.l10n.uiSlowConnection,
                style: const TextStyle(
                    color: AppColors.warn, fontSize: 12.5, fontWeight: FontWeight.w600)),
          ),
        ],
      ),
    );
  }
}

/// A labelled text field (`.field`).
class OrbixField extends StatelessWidget {
  const OrbixField({
    super.key,
    this.label,
    this.controller,
    this.hint,
    this.obscure = false,
    this.keyboardType,
    this.onSubmitted,
    this.onChanged,
    this.autofocus = false,
    this.big = false,
    this.focusNode,
    this.textInputAction,
    this.prefixIcon,
    this.inputFormatters,
    this.enabled = true,
  });

  final String? label;
  final TextEditingController? controller;
  final String? hint;
  final bool obscure;
  final TextInputType? keyboardType;
  final ValueChanged<String>? onSubmitted;
  final ValueChanged<String>? onChanged;
  final bool autofocus;
  final bool big;
  final FocusNode? focusNode;
  final TextInputAction? textInputAction;
  final IconData? prefixIcon;
  final List<TextInputFormatter>? inputFormatters;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        if (label != null)
          Padding(
            padding: const EdgeInsets.only(bottom: 6),
            child: Text(label!,
                style: const TextStyle(
                    fontSize: 12.5,
                    fontWeight: FontWeight.w600,
                    color: AppColors.ink2)),
          ),
        TextField(
          controller: controller,
          focusNode: focusNode,
          obscureText: obscure,
          keyboardType: keyboardType,
          textInputAction: textInputAction,
          autofocus: autofocus,
          enabled: enabled,
          onSubmitted: onSubmitted,
          onChanged: onChanged,
          inputFormatters: inputFormatters,
          style: TextStyle(
              fontSize: big ? 22 : 15,
              fontWeight: big ? FontWeight.w700 : FontWeight.w400),
          decoration: InputDecoration(
            hintText: hint,
            prefixIcon: prefixIcon != null
                ? Icon(prefixIcon, color: AppColors.ink3, size: 20)
                : null,
            contentPadding: EdgeInsets.symmetric(
                horizontal: 14, vertical: big ? 14 : 12),
          ),
        ),
      ],
    );
  }
}

/// A topbar info chip (`.chip`): muted label + bold value, optional ok styling.
class InfoChip extends StatelessWidget {
  const InfoChip(
      {super.key, this.icon, required this.label, this.value, this.ok = false});
  final IconData? icon;
  final String label;
  final String? value;
  final bool ok;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 6),
      decoration: BoxDecoration(
        color: ok ? AppColors.okSoft : AppColors.panel2,
        borderRadius: AppRadii.brPill,
        border: Border.all(color: ok ? const Color(0xFFBBF7D0) : AppColors.line),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (icon != null) ...[
            Icon(icon, size: 13, color: ok ? AppColors.ok : AppColors.ink3),
            const SizedBox(width: 7),
          ],
          Text(label,
              style: TextStyle(
                  fontSize: 13, color: ok ? AppColors.ok : AppColors.ink2)),
          if (value != null) ...[
            const SizedBox(width: 5),
            Text(value!,
                style: TextStyle(
                    fontSize: 13,
                    fontWeight: FontWeight.w700,
                    color: ok ? AppColors.ok : AppColors.ink)),
          ],
        ],
      ),
    );
  }
}

/// An uppercase section label (`.section-label`).
class SectionLabel extends StatelessWidget {
  const SectionLabel(this.text, {super.key});
  final String text;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 12, top: 8),
        child: Text(text.toUpperCase(),
            style: const TextStyle(
                fontSize: 13,
                letterSpacing: .5,
                fontWeight: FontWeight.w700,
                color: AppColors.ink2)),
      );
}

/// A white rounded card (`.panel` + shadow).
class Panel extends StatelessWidget {
  const Panel(
      {super.key,
      required this.child,
      this.padding = const EdgeInsets.all(16),
      this.color = AppColors.panel});
  final Widget child;
  final EdgeInsetsGeometry padding;
  final Color color;
  @override
  Widget build(BuildContext context) => Container(
        padding: padding,
        decoration: BoxDecoration(
          color: color,
          borderRadius: AppRadii.brLg,
          border: Border.all(color: AppColors.line),
          boxShadow: AppShadows.card,
        ),
        child: child,
      );
}

/// A round avatar with initials (`.avatar`).
class Avatar extends StatelessWidget {
  const Avatar(this.name, {super.key, this.size = 42});
  final String name;
  final double size;
  @override
  Widget build(BuildContext context) {
    final initials = name.trim().isEmpty
        ? '?'
        : name
            .trim()
            .split(RegExp(r'\s+'))
            .take(2)
            .map((w) => w[0].toUpperCase())
            .join();
    return Container(
      width: size,
      height: size,
      alignment: Alignment.center,
      decoration: const BoxDecoration(
          color: AppColors.brand, shape: BoxShape.circle),
      child: Text(initials,
          style: TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.w700,
              fontSize: size * 0.33)),
    );
  }
}

/// A toast at the bottom (`.toast`) — dark pill, optional ok (green) tint.
/// [duration]: longer for a message the reader has to act on.
void showToast(BuildContext context, String message,
    {bool ok = false, Duration duration = const Duration(seconds: 3)}) {
  final messenger = ScaffoldMessenger.of(context);
  messenger.clearSnackBars();
  messenger.showSnackBar(SnackBar(
    behavior: SnackBarBehavior.floating,
    backgroundColor: ok ? AppColors.payD : AppColors.ink,
    duration: duration,
    width: 360,
    shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
    content: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Icon(ok ? Icons.check_circle_outline : Icons.info_outline,
            color: Colors.white, size: 18),
        const SizedBox(width: 10),
        Expanded(
            child: Text(message,
                style: const TextStyle(
                    color: Colors.white, fontWeight: FontWeight.w600))),
      ],
    ),
  ));
}

/// A non-blocking amber warning strip shown when the POS resolved a branch that
/// was NOT the operator's intended/active branch (see `PosContext.branchFallback`).
/// The cashier can still work — this just makes the fallback visible.
class BranchFallbackBanner extends StatelessWidget {
  const BranchFallbackBanner(this.branchName, {super.key});
  final String branchName;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
      decoration: BoxDecoration(
        color: AppColors.warnSoft,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: const Color(0xFFFDE68A)),
      ),
      child: Row(
        children: [
          const Icon(Icons.info_outline, size: 18, color: AppColors.warn),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              context.l10n.uiBranchFallback(branchName),
              style: const TextStyle(
                  color: AppColors.warn,
                  fontSize: 12.5,
                  fontWeight: FontWeight.w600),
            ),
          ),
        ],
      ),
    );
  }
}

/// The subscription banner (ERP ADR-0069 D-6, ADR-0075): amber while a payment
/// is due or overdue, red once the system is read-only.
class SubscriptionStrip extends StatelessWidget {
  const SubscriptionStrip(this.message, {super.key, this.severe = false});
  final String message;
  final bool severe;

  @override
  Widget build(BuildContext context) {
    final fg = severe ? AppColors.danger : AppColors.warn;
    return Semantics(
      liveRegion: true,
      child: Container(
        width: double.infinity,
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        decoration: BoxDecoration(
          color: severe ? AppColors.dangerSoft : AppColors.warnSoft,
          borderRadius: AppRadii.brSm,
          border: Border.all(color: severe ? const Color(0xFFFECACA) : const Color(0xFFFDE68A)),
        ),
        child: Row(
          children: [
            Icon(severe ? Icons.lock_clock_outlined : Icons.event_outlined, size: 18, color: fg),
            const SizedBox(width: 10),
            Expanded(
              child: Text(message,
                  style: TextStyle(color: fg, fontSize: 12.5, fontWeight: FontWeight.w600)),
            ),
          ],
        ),
      ),
    );
  }
}

/// A non-blocking amber strip for something that did not work but does not stop
/// the cashier — e.g. "we couldn't check whether you already have a shift open".
/// Dismissible so it never becomes permanent furniture.
class NoticeStrip extends StatelessWidget {
  const NoticeStrip(this.message, {super.key, this.onDismiss});
  final String message;
  final VoidCallback? onDismiss;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.fromLTRB(14, 10, 6, 10),
      decoration: BoxDecoration(
        color: AppColors.warnSoft,
        borderRadius: AppRadii.brSm,
        border: Border.all(color: const Color(0xFFFDE68A)),
      ),
      child: Row(
        children: [
          const Icon(Icons.info_outline, size: 18, color: AppColors.warn),
          const SizedBox(width: 10),
          Expanded(
            child: Text(message,
                style: const TextStyle(
                    color: AppColors.warn,
                    fontSize: 12.5,
                    fontWeight: FontWeight.w600)),
          ),
          if (onDismiss != null)
            IconButton(
              tooltip: context.l10n.uiDismiss,
              onPressed: onDismiss,
              icon: const Icon(Icons.close, size: 16, color: AppColors.warn),
            ),
        ],
      ),
    );
  }
}

/// Tabular number style helper.
TextStyle numStyle(
        {double size = 14,
        FontWeight weight = FontWeight.w600,
        Color color = AppColors.ink}) =>
    TextStyle(
        fontSize: size,
        fontWeight: weight,
        color: color,
        fontFeatures: kTabular);

/// A numeric value that never wraps or clips: renders [text] on a single line
/// and scales it DOWN to fit its (bounded) parent, so a large money amount
/// shrinks gracefully instead of overflowing/clipping a fixed-width grid cell.
/// Common (small) values render at their natural size. Give it a bounded width
/// (a fixed cell, or a [Flexible]/[Expanded] parent).
class NumText extends StatelessWidget {
  const NumText(this.text,
      {super.key, this.style, this.alignment = Alignment.centerRight});
  final String text;
  final TextStyle? style;
  final Alignment alignment;

  @override
  Widget build(BuildContext context) => FittedBox(
        fit: BoxFit.scaleDown,
        alignment: alignment,
        child: Text(text, maxLines: 1, softWrap: false, style: style),
      );
}
