import 'package:flutter/material.dart';

import '../app/theme.dart';
import '../core/money.dart';
import '../l10n/l10n.dart';
import '../models/pos.dart';
import 'ui.dart';

/// A count warning (ERP ADR-0092) in the till's language.
String countWarningText(AppLocalizations t, CountWarning w, String currency) {
  final types = w.types.map((x) => x.labelIn(t).toLowerCase()).join(', ');
  final amount = formatMoneyParts(w.amount ?? 0, currency);
  return switch (w.code) {
    'OTHER_MONEY_IN_CASH' => t.countWarnOtherInCash(amount, types),
    'SAME_AS_OTHER_COUNT' => t.countWarnSameAsOther(types, amount),
    'LAST_COUNT_IN_CASH' => t.countWarnLastCount(amount),
    'OTHER_MONEY_NOT_COUNTED' => t.countWarnNotCounted(types),
    _ => w.message,
  };
}

/// Shows what looks wrong and asks whether to close anyway. True at once when
/// there is nothing to say.
Future<bool> confirmCount(
    BuildContext context, List<CountWarning> warnings, String currency) async {
  if (warnings.isEmpty) return true;
  final t = context.l10n;
  final go = await showDialog<bool>(
    context: context,
    builder: (dialog) => AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.countWarnTitle),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 420),
        child: SingleChildScrollView(
            child: CountWarningBox(warnings: warnings, currency: currency)),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(dialog, true),
            child: Text(t.countWarnCloseAnyway)),
        OrbixButton(
            label: t.countWarnBack, onPressed: () => Navigator.pop(dialog, false)),
      ],
    ),
  );
  return go ?? false;
}

class CountWarningBox extends StatelessWidget {
  const CountWarningBox(
      {super.key, required this.warnings, required this.currency, this.note});
  final List<CountWarning> warnings;
  final String currency;
  final String? note;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        decoration:
            BoxDecoration(color: AppColors.warnSoft, borderRadius: AppRadii.brSm),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            for (final (i, w) in warnings.indexed) ...[
              if (i > 0) const SizedBox(height: 8),
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Icon(Icons.warning_amber_rounded,
                      size: 18, color: AppColors.warn),
                  const SizedBox(width: 8),
                  Expanded(
                      child: Text(countWarningText(context.l10n, w, currency),
                          style: const TextStyle(color: AppColors.ink))),
                ],
              ),
            ],
            if (note != null) ...[
              const SizedBox(height: 8),
              Text(note!,
                  style: const TextStyle(fontSize: 12, color: AppColors.ink2)),
            ],
          ],
        ),
      );
}
