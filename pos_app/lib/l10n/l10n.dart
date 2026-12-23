/// G-64: the till's languages — English (default) and Swahili.
///
/// Screen text comes from [AppLocalizations] (generated from `app_en.arb` /
/// `app_sw.arb`). Widgets read it with `context.l10n`; code with no
/// [BuildContext] (controllers, models, message builders) uses [L10n.ui]; the
/// printed documents take the strings for the till's *receipt* language,
/// [L10n.of]`(code)`, so a till can show English and print Swahili, or the other
/// way round.
library;

import 'package:flutter/widgets.dart';

import 'app_localizations.dart';

export 'app_localizations.dart';

/// The language codes the till offers, in menu order.
const List<String> kTillLanguages = ['en', 'sw'];

/// English, the default everywhere.
const String kDefaultLanguage = 'en';

/// A stored code made safe: anything unknown means English.
String normaliseLanguage(String? code) =>
    kTillLanguages.contains(code) ? code! : kDefaultLanguage;

class L10n {
  L10n._();

  static String _ui = kDefaultLanguage;

  /// The screen language now in force (`en` / `sw`).
  static String get uiLanguage => _ui;

  /// Called when the till's screen language changes (and once at start).
  static void setUiLanguage(String code) => _ui = normaliseLanguage(code);

  /// Strings for [code]; unknown or null means English.
  static AppLocalizations of(String? code) =>
      lookupAppLocalizations(Locale(normaliseLanguage(code)));

  /// English strings — the default for printed documents and tests.
  static AppLocalizations get en => of(kDefaultLanguage);

  /// Strings in the current screen language, for code with no BuildContext.
  static AppLocalizations get ui => of(_ui);
}

extension L10nContext on BuildContext {
  /// The screen strings. Falls back to the current screen language when the
  /// widget sits outside a localized app (a bare `MaterialApp` in a test).
  AppLocalizations get l10n =>
      Localizations.of<AppLocalizations>(this, AppLocalizations) ?? L10n.ui;
}
