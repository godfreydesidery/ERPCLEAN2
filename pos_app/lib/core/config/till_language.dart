import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../l10n/l10n.dart';

/// G-64: the languages of THIS till, kept on the device like the printer
/// settings (no server setting).
///
/// [screen] is what the cashier reads; [receipt] is what the printer prints —
/// receipts, kitchen and bar slips, bills, X/Z-reads and session reports. An
/// empty [receipt] means "same as the screen".
class TillLanguage {
  const TillLanguage({this.screen = kDefaultLanguage, this.receipt = ''});

  /// `en` or `sw`.
  final String screen;

  /// `''` (same as the screen), `en` or `sw`.
  final String receipt;

  /// The language printed documents use.
  String get receiptLanguage => receipt.isEmpty ? screen : receipt;

  /// The strings for printed documents.
  AppLocalizations get receiptStrings => L10n.of(receiptLanguage);

  TillLanguage copyWith({String? screen, String? receipt}) => TillLanguage(
        screen: normaliseLanguage(screen ?? this.screen),
        receipt: receipt == null
            ? this.receipt
            : (receipt.isEmpty ? '' : normaliseLanguage(receipt)),
      );

  static const String kScreen = 'cfg.uiLanguage';
  static const String kReceipt = 'cfg.receiptLanguage';

  /// Read at start (see `main.dart`) so the first frame is in the right language.
  static TillLanguage initial = const TillLanguage();

  static TillLanguage fromPrefs(SharedPreferences prefs) {
    final receipt = prefs.getString(kReceipt) ?? '';
    return TillLanguage(
      screen: normaliseLanguage(prefs.getString(kScreen)),
      receipt: receipt.isEmpty ? '' : normaliseLanguage(receipt),
    );
  }

  static Future<TillLanguage> load() async =>
      fromPrefs(await SharedPreferences.getInstance());

  Future<void> save() async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(kScreen, screen);
    if (receipt.isEmpty) {
      await prefs.remove(kReceipt);
    } else {
      await prefs.setString(kReceipt, receipt);
    }
  }

  @override
  bool operator ==(Object other) =>
      other is TillLanguage && other.screen == screen && other.receipt == receipt;

  @override
  int get hashCode => Object.hash(screen, receipt);
}

/// The till's languages. Changing them rebuilds the app in the new language at
/// once — no restart — and stores the choice on the device.
class TillLanguageController extends Notifier<TillLanguage> {
  @override
  TillLanguage build() {
    L10n.setUiLanguage(TillLanguage.initial.screen);
    return TillLanguage.initial;
  }

  Future<void> set(TillLanguage value) async {
    L10n.setUiLanguage(value.screen);
    TillLanguage.initial = value;
    state = value;
    await value.save();
  }
}

final tillLanguageProvider =
    NotifierProvider<TillLanguageController, TillLanguage>(TillLanguageController.new);
