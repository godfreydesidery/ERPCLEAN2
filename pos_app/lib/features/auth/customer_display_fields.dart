import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../l10n/l10n.dart';
import '../../services/customer_display/customer_display.dart';
import '../../services/customer_display/display_settings.dart';
import '../../widgets/ui.dart';

/// The customer-display part of Setup (POS-G37): shown on Windows only.
class CustomerDisplayFields extends ConsumerStatefulWidget {
  const CustomerDisplayFields({super.key, required this.value, required this.onChanged});

  final DisplaySettings value;
  final ValueChanged<DisplaySettings> onChanged;

  @override
  ConsumerState<CustomerDisplayFields> createState() => _CustomerDisplayFieldsState();
}

class _CustomerDisplayFieldsState extends ConsumerState<CustomerDisplayFields> {
  late final List<String> _ports = ref.read(displayPlatformProvider).ports();
  final _idleText = TextEditingController();
  bool _testing = false;

  DisplaySettings get _v => widget.value;

  @override
  void initState() {
    super.initState();
    _idleText.text = _v.idleText;
  }

  @override
  void didUpdateWidget(CustomerDisplayFields old) {
    super.didUpdateWidget(old);
    // The stored settings arrive a moment after the dialog opens.
    if (_idleText.text != _v.idleText) _idleText.text = _v.idleText;
  }

  @override
  void dispose() {
    _idleText.dispose();
    super.dispose();
  }

  /// A new type starts at its usual speed; the installer can change it after.
  void _setKind(DisplayKind kind) => widget.onChanged(_v.copyWith(
      kind: kind, baud: kind.isText == _v.kind.isText ? _v.baud : kind.usualBaud));

  Future<void> _test() async {
    final port = _v.port;
    if (port.isEmpty) return showToast(context, context.l10n.displayChoosePort);
    setState(() => _testing = true);
    final ok = await ref.read(customerDisplayProvider).test(_v);
    if (!mounted) return;
    setState(() => _testing = false);
    final t = context.l10n;
    showToast(
        context,
        !ok
            ? t.displayTestFailed(port)
            : _v.kind.isText
                ? t.displayTestSentText(port)
                : t.displayTestSentNumbers(port),
        ok: ok,
        duration: const Duration(seconds: 6));
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(t.displaySection),
        _check(t.displayEnable, _v.enabled, (v) => widget.onChanged(_v.copyWith(enabled: v))),
        if (_v.enabled) ...[
          const SizedBox(height: 8),
          _dropdown<bool>(t.displayKind, _v.kind.isText, {
            false: t.displayKindNumbers,
            true: t.displayKindText,
          }, (text) {
            if (text != _v.kind.isText) {
              _setKind(text ? DisplayKind.textCd5220 : DisplayKind.numbers);
            }
          }),
          if (_v.kind.isText)
            _dropdown<DisplayKind>(t.displayCommands, _v.kind, {
              DisplayKind.textCd5220: 'CD5220',
              DisplayKind.textEscPos: 'ESC/POS',
              DisplayKind.textPlain: t.displayCommandsPlain,
            }, _setKind),
          _dropdown<String>(t.displayPort, _v.port, {
            '': t.displayPortNone,
            for (final p in _ports) p: p,
            // A saved port that is unplugged now stays chosen.
            if (_v.port.isNotEmpty) _v.port: _v.port,
          }, (p) => widget.onChanged(_v.copyWith(port: p))),
          if (_ports.isEmpty)
            Padding(
              padding: const EdgeInsets.only(bottom: 14),
              child: Text(t.displayNoPorts,
                  style: const TextStyle(color: AppColors.ink3, fontSize: 11)),
            ),
          _dropdown<int>(t.displayBaud, _v.baud, {for (final b in kDisplayBauds) b: '$b'},
              (b) => widget.onChanged(_v.copyWith(baud: b))),
          if (_v.kind.isText)
            OrbixField(
              label: t.displayIdleText,
              controller: _idleText,
              hint: t.displayIdleHint,
              onChanged: (s) => widget.onChanged(_v.copyWith(idleText: s)),
            )
          else
            _check(t.displayLights, _v.lights, (v) => widget.onChanged(_v.copyWith(lights: v))),
          const SizedBox(height: 10),
          OrbixButton(
              label: t.displayTest,
              icon: Icons.point_of_sale,
              kind: BtnKind.ghost,
              busy: _testing,
              onPressed: _test),
        ],
      ],
    );
  }

  Widget _check(String label, bool value, ValueChanged<bool> onChanged) => InkWell(
        borderRadius: AppRadii.brSm,
        onTap: () => onChanged(!value),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 4),
          child: Row(children: [
            Checkbox(value: value, onChanged: (v) => onChanged(v ?? false)),
            Expanded(child: Text(label, style: const TextStyle(fontSize: 13.5))),
          ]),
        ),
      );

  Widget _dropdown<T>(String label, T value, Map<T, String> items, ValueChanged<T> onChanged) =>
      Padding(
        padding: const EdgeInsets.only(bottom: 14),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(label,
              style: const TextStyle(
                  fontSize: 12.5, fontWeight: FontWeight.w600, color: AppColors.ink2)),
          const SizedBox(height: 6),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            decoration: BoxDecoration(
              color: AppColors.panel,
              borderRadius: AppRadii.brSm,
              border: Border.all(color: AppColors.line2),
            ),
            child: DropdownButtonHideUnderline(
              child: DropdownButton<T>(
                value: value,
                isExpanded: true,
                items: [
                  for (final e in items.entries)
                    DropdownMenuItem(value: e.key, child: Text(e.value)),
                ],
                onChanged: (v) {
                  if (v != null) onChanged(v);
                },
              ),
            ),
          ),
        ]),
      );
}
