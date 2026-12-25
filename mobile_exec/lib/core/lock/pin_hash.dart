import 'dart:convert';
import 'dart:math';

import 'package:crypto/crypto.dart';

/// The app-lock PIN is never stored, only a salted, stretched hash of it
/// (PBKDF2-HMAC-SHA256), so reading the phone's storage does not give it away.
class PinHash {
  PinHash._();

  static const _version = 'v1';
  static const defaultIterations = 10000;

  /// A new record for [pin]: `v1$iterations$salt$hash` (base64).
  static String create(String pin, {int iterations = defaultIterations}) {
    final rnd = Random.secure();
    final salt = List<int>.generate(16, (_) => rnd.nextInt(256));
    final hash = _pbkdf2(utf8.encode(pin), salt, iterations);
    return '$_version\$$iterations\$${base64.encode(salt)}\$${base64.encode(hash)}';
  }

  /// Whether [pin] matches [record]. False for a record it cannot read.
  static bool verify(String pin, String record) {
    final parts = record.split(r'$');
    if (parts.length != 4 || parts[0] != _version) return false;
    final iterations = int.tryParse(parts[1]);
    if (iterations == null || iterations < 1) return false;
    try {
      final salt = base64.decode(parts[2]);
      final want = base64.decode(parts[3]);
      final got = _pbkdf2(utf8.encode(pin), salt, iterations);
      if (got.length != want.length) return false;
      var diff = 0;
      for (var i = 0; i < got.length; i++) {
        diff |= got[i] ^ want[i];
      }
      return diff == 0;
    } on FormatException {
      return false;
    }
  }

  /// One 32-byte block of PBKDF2 — all a 32-byte key needs.
  static List<int> _pbkdf2(List<int> password, List<int> salt, int iterations) {
    final hmac = Hmac(sha256, password);
    var u = hmac.convert([...salt, 0, 0, 0, 1]).bytes;
    final out = List<int>.of(u);
    for (var i = 1; i < iterations; i++) {
      u = hmac.convert(u).bytes;
      for (var j = 0; j < out.length; j++) {
        out[j] ^= u[j];
      }
    }
    return out;
  }
}

/// Why a PIN is refused when it is chosen, or null when it is fine.
///
/// Four to six digits, and not one anybody would guess first: one digit
/// repeated (0000) or a straight run (1234, 9876).
String? pinProblem(String pin) {
  if (!RegExp(r'^\d{4,6}$').hasMatch(pin)) {
    return 'Use 4 to 6 digits.';
  }
  final d = pin.codeUnits.map((c) => c - 48).toList();
  if (d.every((x) => x == d.first)) {
    return 'Do not repeat one digit. Choose a PIN that is harder to guess.';
  }
  bool run(int step) {
    for (var i = 1; i < d.length; i++) {
      if (d[i] - d[i - 1] != step) return false;
    }
    return true;
  }

  if (run(1) || run(-1)) {
    return 'Do not use digits in a row. Choose a PIN that is harder to guess.';
  }
  return null;
}
