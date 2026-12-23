import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import '../../models/auth.dart';
import 'vault.dart';

/// Persists the auth tokens + user thumbnail, and the app-lock PIN.
///
/// Secrets go to the [Vault]: the OS keystore on Android and iOS (G-33), the
/// preferences file elsewhere (the PWA has no secure store; see [Vault]).
/// Preferences that are not credentials — the branch last chosen, the lock's
/// idle time — stay in SharedPreferences on every platform.
///
/// Phones that signed in before the keystore was used have their tokens in
/// SharedPreferences. The first read moves them into the keystore and deletes
/// the plain copies, so nobody is signed out by the upgrade.
class SecureStore {
  SecureStore({Vault? vault}) : _vault = vault ?? Vault.forPlatform();

  final Vault _vault;
  SharedPreferences? _prefs;

  Future<SharedPreferences> get _p async =>
      _prefs ??= await SharedPreferences.getInstance();

  /// True when the tokens are kept in the OS keystore.
  bool get secretsInKeystore => _vault.isKeystore;

  static const _kAccess = 'hq.access_token';
  static const _kExpires = 'hq.access_expires';
  static const _kRefresh = 'hq.refresh_token';
  static const _kUser = 'hq.auth_user';
  static const _tokenKeys = [_kAccess, _kExpires, _kRefresh, _kUser];

  bool _migrated = false;

  /// Moves tokens an older version left in SharedPreferences into the
  /// keystore, once per launch. A session already in the keystore wins: the
  /// plain copies are then simply deleted.
  Future<void> _migrate() async {
    if (_migrated || !_vault.isKeystore) return;
    final p = await _p;
    final plain = {for (final k in _tokenKeys) k: p.getString(k)};
    if (plain.values.any((v) => v != null)) {
      final inVault = await _vault.read(_kRefresh);
      if (inVault == null && plain[_kRefresh] != null) {
        for (final e in plain.entries) {
          final v = e.value;
          if (v != null) await _vault.write(e.key, v);
        }
      }
      for (final k in _tokenKeys) {
        await p.remove(k);
      }
    }
    _migrated = true;
  }

  Future<void> saveSession(TokenBundle b) async {
    await _migrate();
    await _vault.write(_kAccess, b.accessToken);
    await _vault.write(_kExpires, b.accessTokenExpiresAt.toIso8601String());
    await _vault.write(_kRefresh, b.refreshToken);
    await _vault.write(
      _kUser,
      jsonEncode({
        'uid': b.user.uid,
        'username': b.user.username,
        'displayName': b.user.displayName,
        'isRoot': b.user.isRoot,
        'activeCompanyUid': b.user.activeCompanyUid,
        'activeBranchUid': b.user.activeBranchUid,
        'hasBranch': b.user.hasBranch,
      }),
    );
  }

  Future<TokenBundle?> readSession() async {
    await _migrate();
    final access = await _vault.read(_kAccess);
    final refresh = await _vault.read(_kRefresh);
    final userStr = await _vault.read(_kUser);
    if (access == null || refresh == null || userStr == null) return null;
    final user = AuthUser.fromJson(
        (jsonDecode(userStr) as Map).cast<String, dynamic>());
    return TokenBundle(
      accessToken: access,
      accessTokenExpiresAt:
          DateTime.tryParse(await _vault.read(_kExpires) ?? '')?.toUtc() ??
              DateTime.now().toUtc(),
      refreshToken: refresh,
      user: user,
    );
  }

  /// The branch [userUid] last chose on this device. Kept across sign-outs:
  /// it is a preference, not a credential, and the app only honours it while
  /// the user is still assigned to that branch.
  Future<String?> readBranchUid(String? userUid) async {
    if (userUid == null) return null;
    return (await _p).getString('$_kBranchPrefix$userUid');
  }

  Future<void> saveBranchUid(String? userUid, String branchUid) async {
    if (userUid == null) return;
    await (await _p).setString('$_kBranchPrefix$userUid', branchUid);
  }

  static const _kBranchPrefix = 'hq.branch.';

  /// Whether [userUid] last chose "All branches".
  Future<bool> readAllBranches(String? userUid) async {
    if (userUid == null) return false;
    return (await _p).getBool('$_kAllPrefix$userUid') ?? false;
  }

  Future<void> saveAllBranches(String? userUid, bool all) async {
    if (userUid == null) return;
    await (await _p).setBool('$_kAllPrefix$userUid', all);
  }

  static const _kAllPrefix = 'hq.allbranches.';

  Future<void> clear() async {
    for (final k in _tokenKeys) {
      await _vault.delete(k);
    }
    // Belt and braces: never leave a plain copy behind either.
    final p = await _p;
    for (final k in _tokenKeys) {
      await p.remove(k);
    }
  }

  // ------------------------------------------------------------- app lock

  static const _kPin = 'hq.lock.pin.';
  static const _kFailures = 'hq.lock.failures.';
  static const _kBiometric = 'hq.lock.biometric.';
  static const _kIdle = 'hq.lock.idle_minutes';

  /// The user's PIN record (salt + hash, never the PIN), or null if none.
  Future<String?> readPinRecord(String userUid) => _vault.read('$_kPin$userUid');

  Future<void> savePinRecord(String userUid, String record) =>
      _vault.write('$_kPin$userUid', record);

  /// Wrong PINs in a row. In the vault, so clearing the app's preferences
  /// does not reset the count.
  Future<int> readPinFailures(String userUid) async =>
      int.tryParse(await _vault.read('$_kFailures$userUid') ?? '') ?? 0;

  Future<void> savePinFailures(String userUid, int n) =>
      _vault.write('$_kFailures$userUid', '$n');

  /// Forgets the user's PIN: the next sign-in sets a new one.
  Future<void> clearPin(String userUid) async {
    await _vault.delete('$_kPin$userUid');
    await _vault.delete('$_kFailures$userUid');
    await (await _p).remove('$_kBiometric$userUid');
  }

  Future<bool> readBiometricEnabled(String userUid) async =>
      (await _p).getBool('$_kBiometric$userUid') ?? false;

  Future<void> saveBiometricEnabled(String userUid, bool on) async =>
      (await _p).setBool('$_kBiometric$userUid', on);

  /// Minutes without a touch before the app locks; null = the default.
  Future<int?> readIdleMinutes() async => (await _p).getInt(_kIdle);

  Future<void> saveIdleMinutes(int minutes) async =>
      (await _p).setInt(_kIdle, minutes);
}
