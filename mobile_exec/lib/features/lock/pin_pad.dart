import 'package:flutter/material.dart';

import '../../app/theme.dart';

/// The PIN dots and number pad used by the lock screen and PIN setup.
///
/// Its own keys rather than a text field: no system keyboard to pop up over
/// the lock, nothing for a keyboard app to remember, and it works the same
/// on a phone, a tablet and the PWA.
class PinPad extends StatefulWidget {
  const PinPad({
    super.key,
    required this.onSubmit,
    this.minLength = 4,
    this.maxLength = 6,
    this.enabled = true,
    this.extraKey,
  });

  /// Called with the digits when the user taps OK (or reaches [maxLength]).
  final ValueChanged<String> onSubmit;
  final int minLength;
  final int maxLength;
  final bool enabled;

  /// Shown bottom-left (e.g. a fingerprint button); empty when null.
  final Widget? extraKey;

  @override
  State<PinPad> createState() => PinPadState();
}

class PinPadState extends State<PinPad> {
  String _pin = '';

  /// Empties the dots (after a wrong PIN, or between "enter" and "confirm").
  void clear() => setState(() => _pin = '');

  void _digit(String d) {
    if (!widget.enabled || _pin.length >= widget.maxLength) return;
    setState(() => _pin += d);
    if (_pin.length == widget.maxLength) _submit();
  }

  void _back() {
    if (!widget.enabled || _pin.isEmpty) return;
    setState(() => _pin = _pin.substring(0, _pin.length - 1));
  }

  void _submit() {
    if (!widget.enabled || _pin.length < widget.minLength) return;
    final pin = _pin;
    widget.onSubmit(pin);
  }

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Semantics(
          label: '${_pin.length} digits entered',
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              for (var i = 0; i < widget.maxLength; i++)
                Container(
                  margin: const EdgeInsets.symmetric(horizontal: 7),
                  width: 14,
                  height: 14,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: i < _pin.length ? Colors.white : Colors.transparent,
                    border: Border.all(
                      color: i < widget.minLength
                          ? Colors.white
                          : HqOnDark.tertiary,
                      width: 1.6,
                    ),
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: 26),
        for (final row in const [
          ['1', '2', '3'],
          ['4', '5', '6'],
          ['7', '8', '9'],
        ])
          Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [for (final d in row) _Key(label: d, onTap: () => _digit(d))],
          ),
        Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            SizedBox(
              width: 84,
              height: 72,
              child: Center(child: widget.extraKey ?? const SizedBox()),
            ),
            _Key(label: '0', onTap: () => _digit('0')),
            SizedBox(
              width: 84,
              height: 72,
              child: IconButton(
                onPressed: _pin.isEmpty ? null : _back,
                tooltip: 'Delete',
                icon: const Icon(Icons.backspace_outlined,
                    color: Colors.white, size: 24),
              ),
            ),
          ],
        ),
        const SizedBox(height: 12),
        SizedBox(
          width: 252,
          child: FilledButton(
            onPressed: widget.enabled && _pin.length >= widget.minLength
                ? _submit
                : null,
            style: FilledButton.styleFrom(
              backgroundColor: Colors.white,
              foregroundColor: HqColors.brandD,
              disabledBackgroundColor: Colors.white.withValues(alpha: 0.18),
              disabledForegroundColor: HqOnDark.tertiary,
            ),
            child: const Text('OK'),
          ),
        ),
      ],
    );
  }
}

class _Key extends StatelessWidget {
  const _Key({required this.label, required this.onTap});

  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 84,
      height: 72,
      child: Center(
        child: Material(
          color: Colors.white.withValues(alpha: 0.12),
          shape: const CircleBorder(),
          child: InkWell(
            customBorder: const CircleBorder(),
            onTap: onTap,
            child: SizedBox(
              width: 62,
              height: 62,
              child: Center(
                child: Text(
                  label,
                  style: const TextStyle(
                    fontSize: 26,
                    fontWeight: FontWeight.w600,
                    color: Colors.white,
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// The dark, branded page the lock and PIN screens sit on.
class LockBackdrop extends StatelessWidget {
  const LockBackdrop({
    super.key,
    required this.title,
    required this.message,
    required this.child,
    this.error,
    this.footer,
  });

  final String title;
  final String message;
  final String? error;
  final Widget child;
  final Widget? footer;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: DecoratedBox(
        decoration: const BoxDecoration(gradient: HqSurfaces.heroGradient),
        child: SafeArea(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(24, 24, 24, 20),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Icon(Icons.lock_outline_rounded,
                      color: Colors.white, size: 34),
                  const SizedBox(height: 14),
                  Text(
                    title,
                    textAlign: TextAlign.center,
                    style: const TextStyle(
                      fontSize: 22,
                      fontWeight: FontWeight.w700,
                      color: Colors.white,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    message,
                    textAlign: TextAlign.center,
                    style: const TextStyle(
                        fontSize: 14, color: HqOnDark.secondary, height: 1.35),
                  ),
                  SizedBox(
                    height: 40,
                    child: error == null
                        ? null
                        : Center(
                            child: Text(
                              error!,
                              textAlign: TextAlign.center,
                              style: const TextStyle(
                                fontSize: 13.5,
                                fontWeight: FontWeight.w600,
                                color: Color(0xFFFECACA),
                              ),
                            ),
                          ),
                  ),
                  child,
                  if (footer != null) ...[
                    const SizedBox(height: 14),
                    footer!,
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
