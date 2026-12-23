// G-33: tokens live in the OS keystore on Android/iOS. A phone signed in by
// an older version (tokens in SharedPreferences) is moved over once, and no
// plain copy is left behind. The PWA and desktop keep SharedPreferences.
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/core/storage/secure_store.dart';
import 'package:orbix_hq/core/storage/vault.dart';
import 'package:orbix_hq/models/auth.dart';

Map<String, Object> _plainSession() => <String, Object>{
      'hq.access_token': 'access-old',
      'hq.access_expires': DateTime.utc(2026, 12, 23, 10).toIso8601String(),
      'hq.refresh_token': 'refresh-old',
      'hq.auth_user': jsonEncode({'uid': 'U1', 'username': 'owner'}),
      'hq.branch.U1': 'B1',
    };

TokenBundle _bundle(String refresh) => TokenBundle(
      accessToken: 'access-new',
      accessTokenExpiresAt: DateTime.utc(2026, 12, 23, 11),
      refreshToken: refresh,
      user: AuthUser(
        uid: 'U1',
        username: 'owner',
        displayName: 'Owner',
        isRoot: false,
        activeCompanyUid: 'C1',
        activeBranchUid: 'B1',
        hasBranch: true,
      ),
    );

void main() {
  test('tokens an older version left in preferences move to the keystore',
      () async {
    SharedPreferences.setMockInitialValues(_plainSession());
    final vault = MemoryVault();
    final store = SecureStore(vault: vault);

    final restored = await store.readSession();
    expect(restored?.refreshToken, 'refresh-old');
    expect(restored?.user.uid, 'U1');
    expect(vault.values['hq.refresh_token'], 'refresh-old');

    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), isNull);
    expect(prefs.getString('hq.access_token'), isNull);
    expect(prefs.getString('hq.auth_user'), isNull);
    // A preference, not a credential: stays where it was.
    expect(prefs.getString('hq.branch.U1'), 'B1');
  });

  test('a session already in the keystore wins over a stale plain copy',
      () async {
    SharedPreferences.setMockInitialValues(_plainSession());
    final vault = MemoryVault();
    await SecureStore(vault: vault).saveSession(_bundle('refresh-new'));
    // saveSession migrated (and so deleted) the plain copy; put one back.
    SharedPreferences.setMockInitialValues(_plainSession());

    final restored = await SecureStore(vault: vault).readSession();
    expect(restored?.refreshToken, 'refresh-new');
    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), isNull);
  });

  test('new sessions are written to the keystore only', () async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    final vault = MemoryVault();
    final store = SecureStore(vault: vault);
    await store.saveSession(_bundle('refresh-1'));

    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), isNull);
    expect(vault.values['hq.refresh_token'], 'refresh-1');

    await store.clear();
    expect(vault.values.containsKey('hq.refresh_token'), isFalse);
    expect(await store.readSession(), isNull);
  });

  test('without a keystore (PWA, desktop) preferences hold the tokens',
      () async {
    SharedPreferences.setMockInitialValues(_plainSession());
    final store = SecureStore(vault: PrefsVault());
    expect(store.secretsInKeystore, isFalse);
    expect((await store.readSession())?.refreshToken, 'refresh-old');
    // Nothing to move: the plain copy IS the store.
    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), 'refresh-old');
  });

  test('the host test platform uses preferences, not the keystore', () {
    expect(Vault.forPlatform().isKeystore, isFalse);
  });
}
