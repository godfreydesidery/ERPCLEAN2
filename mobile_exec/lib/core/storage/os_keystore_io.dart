import 'dart:io' show Platform;

/// Android and iOS keep secrets in the OS keystore. Everything else (the
/// Windows desktop build, and `flutter test` on a developer's machine) uses
/// the preferences file.
bool get hasOsKeystore => Platform.isAndroid || Platform.isIOS;
