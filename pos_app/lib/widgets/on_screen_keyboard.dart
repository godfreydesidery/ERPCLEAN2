import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import '../app/theme.dart';
import '../l10n/l10n.dart';

/// Whether pop-ups offer our own keys: Android brings its own keyboard up.
bool get offersOnScreenKeys => defaultTargetPlatform != TargetPlatform.android;

/// Types [t] at the caret of [c], over whatever is selected.
void typeInto(TextEditingController c, String t) {
  final text = c.text;
  final sel = c.selection;
  final start = sel.isValid ? sel.start : text.length;
  final end = sel.isValid ? sel.end : text.length;
  c.value = TextEditingValue(
    text: text.replaceRange(start, end, t),
    selection: TextSelection.collapsed(offset: start + t.length),
  );
}

/// Backspace in [c]: the selection, or the character before the caret.
void backspaceIn(TextEditingController c) {
  final sel = c.selection;
  if (sel.isValid && !sel.isCollapsed) return typeInto(c, '');
  final at = sel.isValid ? sel.start : c.text.length;
  if (at == 0) return;
  c.value = TextEditingValue(
      text: c.text.replaceRange(at - 1, at, ''),
      selection: TextSelection.collapsed(offset: at - 1));
}

/// Number keys for a pop-up that asks for a quantity. Like [OnScreenKeyboard],
/// a key counts as a tap in the field, so the field keeps its focus.
class OnScreenNumberPad extends StatelessWidget {
  const OnScreenNumberPad({super.key, required this.controller, this.decimals = true});
  final TextEditingController controller;

  /// False where only whole numbers make sense: no decimal point.
  final bool decimals;

  @override
  Widget build(BuildContext context) => TextFieldTapRegion(
        child: ExcludeFocus(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            for (final row in const ['789', '456', '123', '.0<'])
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 3),
                child: Row(children: [
                  for (final k in row.split(''))
                    k == '<'
                        ? _Key(
                            icon: Icons.backspace_outlined,
                            semantics: context.l10n.uiKeyBackspace,
                            height: 42,
                            onTap: () => backspaceIn(controller))
                        : _Key(
                            label: k,
                            height: 42,
                            onTap: k == '.' && !decimals ? null : () => typeInto(controller, k)),
                ]),
              ),
          ]),
        ),
      );
}

/// A touch keyboard for tills with no physical one (J COB 2026-10-30): types
/// into [controller] — whichever field the screen says is active — at its
/// caret. Letters, a symbols page (passwords carry them), shift for one capital,
/// space, backspace and Enter.
///
/// Wrapped in a [TextFieldTapRegion], so tapping a key counts as tapping the
/// field: the field keeps its focus and caret instead of losing them.
class OnScreenKeyboard extends StatefulWidget {
  const OnScreenKeyboard({
    super.key,
    required this.controller,
    this.onEnter,
    this.enterLabel,
    this.keyHeight = 46,
  });

  /// The field the keys type into; null disables the keys.
  final TextEditingController? controller;

  /// Enter: next field, or submit.
  final VoidCallback? onEnter;
  /// Null: the word for Enter in the screen language.
  final String? enterLabel;
  final double keyHeight;

  @override
  State<OnScreenKeyboard> createState() => _OnScreenKeyboardState();
}

class _OnScreenKeyboardState extends State<OnScreenKeyboard> {
  bool _shift = false;
  bool _symbols = false;

  static const _letters = ['1234567890', 'qwertyuiop', 'asdfghjkl', 'zxcvbnm'];
  static const _symbolRows = ['1234567890', r'!@#$%&*()-', r"_+=/\:;'?", '.,<>[]{}~^'];

  void _insert(String t) {
    final c = widget.controller;
    if (c == null) return;
    typeInto(c, t);
    if (_shift) setState(() => _shift = false);
  }

  void _backspace() {
    final c = widget.controller;
    if (c != null) backspaceIn(c);
  }

  @override
  Widget build(BuildContext context) {
    final rows = _symbols ? _symbolRows : _letters;
    final enabled = widget.controller != null;
    return TextFieldTapRegion(
      child: ExcludeFocus(
        child: Container(
          padding: const EdgeInsets.all(8),
          decoration: BoxDecoration(
            color: AppColors.panel2,
            borderRadius: AppRadii.brLg,
            border: Border.all(color: AppColors.line),
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              for (var r = 0; r < rows.length; r++)
                _row([
                  for (final ch in rows[r].split(''))
                    _Key(
                      label: _shift && !_symbols ? ch.toUpperCase() : ch,
                      height: widget.keyHeight,
                      onTap: enabled ? () => _insert(_shift && !_symbols ? ch.toUpperCase() : ch) : null,
                    ),
                  if (r == 0)
                    _Key(
                      icon: Icons.backspace_outlined,
                      semantics: context.l10n.uiKeyBackspace,
                      flex: 2,
                      height: widget.keyHeight,
                      onTap: enabled ? _backspace : null,
                    ),
                ]),
              _row([
                _Key(
                  label: _symbols ? 'abc' : '⇧',
                  semantics: _symbols ? context.l10n.uiKeyLetters : context.l10n.uiKeyShift,
                  flex: 2,
                  height: widget.keyHeight,
                  active: _shift && !_symbols,
                  onTap: () => setState(() {
                    if (_symbols) {
                      _symbols = false;
                    } else {
                      _shift = !_shift;
                    }
                  }),
                ),
                _Key(
                  label: _symbols ? 'abc' : '?123',
                  semantics: _symbols ? context.l10n.uiKeyLetters : context.l10n.uiKeySymbols,
                  flex: 2,
                  height: widget.keyHeight,
                  onTap: () => setState(() {
                    _symbols = !_symbols;
                    _shift = false;
                  }),
                ),
                _Key(label: '@', height: widget.keyHeight, onTap: enabled ? () => _insert('@') : null),
                _Key(
                  label: context.l10n.uiKeySpaceCap,
                  semantics: context.l10n.uiKeySpace,
                  flex: 6,
                  height: widget.keyHeight,
                  onTap: enabled ? () => _insert(' ') : null,
                ),
                _Key(label: '.', height: widget.keyHeight, onTap: enabled ? () => _insert('.') : null),
                _Key(
                  label: widget.enterLabel ?? context.l10n.uiKeyEnter,
                  flex: 3,
                  height: widget.keyHeight,
                  primary: true,
                  onTap: widget.onEnter,
                ),
              ]),
            ],
          ),
        ),
      ),
    );
  }

  Widget _row(List<Widget> keys) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 3),
        child: Row(children: keys),
      );
}

class _Key extends StatelessWidget {
  const _Key({
    this.label,
    this.icon,
    this.semantics,
    this.flex = 1,
    required this.height,
    this.onTap,
    this.active = false,
    this.primary = false,
  });

  final String? label;
  final IconData? icon;
  final String? semantics;
  final int flex;
  final double height;
  final VoidCallback? onTap;
  final bool active;
  final bool primary;

  @override
  Widget build(BuildContext context) {
    final bg = primary
        ? AppColors.brand
        : active
            ? AppColors.brandSoft
            : AppColors.panel;
    final fg = primary ? Colors.white : AppColors.ink;
    return Expanded(
      flex: flex,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 3),
        child: Semantics(
          button: true,
          label: semantics ?? label,
          child: Material(
            color: onTap == null ? AppColors.panel2 : bg,
            borderRadius: AppRadii.brSm,
            child: InkWell(
              borderRadius: AppRadii.brSm,
              onTap: onTap,
              child: Container(
                height: height,
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  borderRadius: AppRadii.brSm,
                  border: Border.all(color: AppColors.line2),
                ),
                child: icon != null
                    ? Icon(icon, size: 20, color: fg)
                    : Text(label ?? '',
                        style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600, color: fg)),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
