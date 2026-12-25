import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'os_keystore.dart';

/// Where the app keeps its secrets: the session tokens and the app-lock PIN.
///
/// On Android and iOS that is the OS keystore ([KeystoreVault]). The PWA has
/// no secure store — the browser's localStorage is all there is — and the
/// Windows desktop build keeps the toolchain-free preferences file, so both
/// use [PrefsVault]. The PIN lock still guards the app on every platform.
abstract class Vault {
  Future<String?> read(String key);
  Future<void> write(String key, String value);
  Future<void> delete(String key);

  /// True when the secrets are in the OS keystore rather than a plain file.
  bool get isKeystore;

  /// The vault for this platform.
  static Vault forPlatform() => hasOsKeystore ? KeystoreVault() : PrefsVault();
}

/// SharedPreferences (localStorage on the web).
class PrefsVault implements Vault {
  SharedPreferences? _prefs;

  Future<SharedPreferences> get _p async =>
      _prefs ??= await SharedPreferences.getInstance();

  @override
  bool get isKeystore => false;

  @override
  Future<String?> read(String key) async => (await _p).getString(key);

  @override
  Future<void> write(String key, String value) async =>
      (await _p).setString(key, value);

  @override
  Future<void> delete(String key) async => (await _p).remove(key);
}

/// The Android Keystore / iOS Keychain, via flutter_secure_storage.
class KeystoreVault implements Vault {
  KeystoreVault()
      : _s = const FlutterSecureStorage(
          // A backup restored onto another phone cannot decrypt (the key
          // never leaves the original phone's keystore): start clean rather
          // than fail, and the user simply signs in again.
          aOptions: AndroidOptions(resetOnError: true),
          iOptions: IOSOptions(
            accessibility: KeychainAccessibility.first_unlock_this_device,
          ),
        );

  final FlutterSecureStorage _s;

  @override
  bool get isKeystore => true;

  @override
  Future<String?> read(String key) => _s.read(key: key);

  @override
  Future<void> write(String key, String value) =>
      _s.write(key: key, value: value);

  @override
  Future<void> delete(String key) => _s.delete(key: key);
}

/// An in-memory vault, standing in for the OS keystore in tests.
@visibleForTesting
class MemoryVault implements Vault {
  final Map<String, String> values = {};

  @override
  bool get isKeystore => true;

  @override
  Future<String?> read(String key) async => values[key];

  @override
  Future<void> write(String key, String value) async => values[key] = value;

  @override
  Future<void> delete(String key) async => values.remove(key);
}
