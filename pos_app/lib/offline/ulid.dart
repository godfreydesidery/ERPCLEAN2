import 'dart:math';

final Random _random = Random.secure();

/// A new ULID (26 characters, Crockford base 32): the till makes the uid of
/// every order line it adds without internet, so a line sent twice is known
/// twice (ERP ADR-0085 D-3).
String newUlid({DateTime? at, Random? random}) {
  const alphabet = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
  final r = random ?? _random;
  var ms = (at ?? DateTime.now()).toUtc().millisecondsSinceEpoch;
  final out = List<String>.filled(26, '0');
  for (var i = 9; i >= 0; i--) {
    out[i] = alphabet[ms % 32];
    ms ~/= 32;
  }
  for (var i = 10; i < 26; i++) {
    out[i] = alphabet[r.nextInt(32)];
  }
  return out.join();
}
