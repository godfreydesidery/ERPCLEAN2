import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../app/theme.dart';

/// Function-key shortcuts on the retail registers (POS-G21), so a cashier on a
/// Windows till keeps both hands on the keyboard and scanner.
///
/// Only F-keys are bound: a scanner wedge types characters and Enter, and a text
/// field never uses an F-key, so neither can trigger one by accident. Each key
/// calls the same action as its button, with the same gating — no shortcut
/// skips a manager step-up. The bindings live on the register itself, so they
/// go quiet while a dialog (payment, unit picker, approval) has the focus.
abstract final class RegisterKeys {
  static const search = SingleActivator(LogicalKeyboardKey.f2);
  static const quantity = SingleActivator(LogicalKeyboardKey.f4);
  static const unit = SingleActivator(LogicalKeyboardKey.f6);
  static const recall = SingleActivator(LogicalKeyboardKey.f7);
  static const voidLine = SingleActivator(LogicalKeyboardKey.f8);
  static const hold = SingleActivator(LogicalKeyboardKey.f9);
  static const pay = SingleActivator(LogicalKeyboardKey.f12);

  /// Key hints are shown where a keyboard is expected — not on an Android
  /// handheld or tablet, where they would only take room.
  static bool get showHints => defaultTargetPlatform != TargetPlatform.android;
}

/// A small key cap ("F9") shown beside a button label.
class KeyCap extends StatelessWidget {
  const KeyCap(this.label, {super.key, this.light = false});
  final String label;

  /// On a dark or coloured button.
  final bool light;

  @override
  Widget build(BuildContext context) {
    final color = light ? Colors.white70 : AppColors.ink3;
    return Container(
      margin: const EdgeInsets.only(left: 6),
      padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(3),
        border: Border.all(color: light ? Colors.white38 : AppColors.line2),
      ),
      child: Text(label,
          style: TextStyle(fontSize: 10, fontWeight: FontWeight.w600, color: color)),
    );
  }
}

/// One muted line listing the register's keys, e.g. "F2 Search · F12 Pay".
class KeyLegend extends StatelessWidget {
  const KeyLegend(this.keys, {super.key});
  final List<(String, String)> keys;

  @override
  Widget build(BuildContext context) {
    return Text(
      keys.map((k) => '${k.$1} ${k.$2}').join('  ·  '),
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
      style: const TextStyle(fontSize: 11, color: AppColors.ink3),
    );
  }
}
