import 'package:local_auth/local_auth.dart';

import '../storage/os_keystore.dart';

/// Fingerprint or face unlock, where the phone has it.
abstract class Biometrics {
  /// Whether the phone can unlock with a fingerprint or face right now
  /// (hardware present and at least one enrolled).
  Future<bool> available();

  /// Asks for a fingerprint or face. False when declined, failed or
  /// unavailable — never throws.
  Future<bool> authenticate(String reason);

  /// The device's biometrics: Android and iOS only (none on the PWA or the
  /// Windows desktop build).
  static Biometrics forPlatform() =>
      hasOsKeystore ? DeviceBiometrics() : const NoBiometrics();
}

/// No biometrics on this platform.
class NoBiometrics implements Biometrics {
  const NoBiometrics();

  @override
  Future<bool> available() async => false;

  @override
  Future<bool> authenticate(String reason) async => false;
}

/// `local_auth` on Android and iOS.
class DeviceBiometrics implements Biometrics {
  final _auth = LocalAuthentication();

  @override
  Future<bool> available() async {
    try {
      if (!await _auth.canCheckBiometrics) return false;
      return (await _auth.getAvailableBiometrics()).isNotEmpty;
    } catch (_) {
      return false;
    }
  }

  @override
  Future<bool> authenticate(String reason) async {
    try {
      // Biometrics only: the phone's own screen PIN must not open the app,
      // or anyone who has watched the owner unlock the phone gets in.
      return await _auth.authenticate(
        localizedReason: reason,
        biometricOnly: true,
        persistAcrossBackgrounding: true,
      );
    } catch (_) {
      return false;
    }
  }
}
