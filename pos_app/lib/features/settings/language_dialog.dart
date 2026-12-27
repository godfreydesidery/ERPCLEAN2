import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/config/till_language.dart';
import '../../l10n/l10n.dart';
import '../../widgets/ui.dart';

/// G-64: switch this till's screen and receipt language, from the sign-in screen
/// or the session menu. The change applies at once (no restart) and is stored on
/// the device. The same two settings are on the Setup dialog.
Future<void> showLanguageDialog(BuildContext context) => showDialog<void>(
      context: context,
      builder: (_) => const _LanguageDialog(),
    );

class _LanguageDialog extends ConsumerStatefulWidget {
  const _LanguageDialog();
  @override
  ConsumerState<_LanguageDialog> createState() => _LanguageDialogState();
}

class _LanguageDialogState extends ConsumerState<_LanguageDialog> {
  late TillLanguage _value = ref.read(tillLanguageProvider);

  String _name(AppLocalizations t, String code) =>
      code == 'sw' ? t.languageSwahili : t.languageEnglish;

  Future<void> _save() async {
    await ref.read(tillLanguageProvider.notifier).set(_value);
    if (!mounted) return;
    Navigator.of(context).pop();
    showToast(context, L10n.of(_value.screen).languageChanged, ok: true);
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      title: Text(t.languageSectionTitle),
      content: SizedBox(
        width: 360,
        // A short till screen scrolls the choices; Save stays in view.
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(t.languageScreen,
                  style: const TextStyle(
                      fontSize: 12.5, fontWeight: FontWeight.w600, color: AppColors.ink2)),
              RadioGroup<String>(
                groupValue: _value.screen,
                onChanged: (v) => setState(() => _value = _value.copyWith(screen: v)),
                child: Column(children: [
                  for (final code in kTillLanguages)
                    RadioListTile<String>(
                        dense: true, value: code, title: Text(_name(t, code))),
                ]),
              ),
              const SizedBox(height: 8),
              Text(t.languageReceipt,
                  style: const TextStyle(
                      fontSize: 12.5, fontWeight: FontWeight.w600, color: AppColors.ink2)),
              RadioGroup<String>(
                groupValue: _value.receipt,
                onChanged: (v) =>
                    setState(() => _value = _value.copyWith(receipt: v ?? '')),
                child: Column(children: [
                  RadioListTile<String>(
                      dense: true, value: '', title: Text(t.languageReceiptSameAsScreen)),
                  for (final code in kTillLanguages)
                    RadioListTile<String>(
                        dense: true, value: code, title: Text(_name(t, code))),
                ]),
              ),
              const SizedBox(height: 4),
              Text(t.languageReceiptHint,
                  style: const TextStyle(color: AppColors.ink3, fontSize: 11)),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.of(context).pop(), child: Text(t.commonCancel)),
        FilledButton(onPressed: _save, child: Text(t.commonSave)),
      ],
    );
  }
}
