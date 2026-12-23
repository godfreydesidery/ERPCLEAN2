// G-33 / HQ-G02: the app lock — PIN, fingerprint, idle and background lock,
// and sign-out after too many wrong PINs.
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/core/lock/app_lock.dart';
import 'package:orbix_hq/core/lock/biometrics.dart';
import 'package:orbix_hq/core/lock/pin_hash.dart';
import 'package:orbix_hq/core/storage/secure_store.dart';
import 'package:orbix_hq/core/storage/vault.dart';
import 'package:orbix_hq/models/auth.dart';

class _FakeBio implements Biometrics {
  bool has = true;
  bool answer = true;
  int asked = 0;

  @override
  Future<bool> available() async => has;

  @override
  Future<bool> authenticate(String reason) async {
    asked++;
    return answer;
  }
}

class _Clock {
  DateTime now = DateTime(2026, 12, 23, 9);
  DateTime call() => now;
  void advance(Duration d) => now = now.add(d);
}

void main() {
  late MemoryVault vault;
  late SecureStore store;
  late _Clock clock;
  late _FakeBio bio;

  AppLock newLock() =>
      AppLock(store: store, biometrics: bio, clock: clock.call);

  setUp(() async {
    SharedPreferences.setMockInitialValues(<String, Object>{});
    vault = MemoryVault();
    store = SecureStore(vault: vault);
    clock = _Clock();
    bio = _FakeBio();
  });

  group('PIN hashing', () {
    test('a record verifies its own PIN and no other', () {
      final r = PinHash.create('2580', iterations: 50);
      expect(r, isNot(contains('2580')));
      expect(PinHash.verify('2580', r), isTrue);
      expect(PinHash.verify('2581', r), isFalse);
      expect(PinHash.verify('2580', 'garbage'), isFalse);
    });

    test('two records of one PIN differ (salted)', () {
      expect(PinHash.create('2580', iterations: 10),
          isNot(PinHash.create('2580', iterations: 10)));
    });

    test('easy PINs are refused', () {
      expect(pinProblem('123'), isNotNull);
      expect(pinProblem('1234567'), isNotNull);
      expect(pinProblem('12a4'), isNotNull);
      expect(pinProblem('0000'), isNotNull);
      expect(pinProblem('1234'), isNotNull);
      expect(pinProblem('9876'), isNotNull);
      expect(pinProblem('2580'), isNull);
      expect(pinProblem('190427'), isNull);
    });
  });

  test('first sign-in: no PIN yet, so one must be chosen', () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    expect(lock.needsPin, isTrue);
    expect(lock.needsPasswordFirst, isFalse);
    expect(lock.locked, isFalse);

    await lock.setPin('2580');
    expect(lock.needsPin, isFalse);
    expect(lock.locked, isFalse);
    expect(vault.values['hq.lock.pin.U1'], isNotNull);
    expect(vault.values['hq.lock.pin.U1'], isNot(contains('2580')));
  });

  test('an easy PIN is not saved', () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    expect(() => lock.setPin('1111'), throwsArgumentError);
    expect(lock.needsPin, isTrue);
  });

  test('a session restored without a PIN asks for the password first',
      () async {
    final lock = newLock();
    await lock.attach('U1', restored: true);
    expect(lock.needsPin, isTrue);
    expect(lock.needsPasswordFirst, isTrue);
    lock.passwordConfirmed();
    expect(lock.needsPasswordFirst, isFalse);
  });

  test('opening the app with a saved session starts locked', () async {
    final first = newLock();
    await first.attach('U1', restored: false);
    await first.setPin('2580');

    final lock = newLock();
    await lock.attach('U1', restored: true);
    expect(lock.locked, isTrue);
    expect(await lock.unlock('2580'), UnlockResult.unlocked);
    expect(lock.locked, isFalse);
  });

  test('five wrong PINs sign out and forget the PIN', () async {
    await store.saveSession(TokenBundle(
      accessToken: 'a',
      accessTokenExpiresAt: DateTime.utc(2026, 12, 23, 10),
      refreshToken: 'r',
      user: AuthUser.fromJson(const {'uid': 'U1'}),
    ));
    final lock = newLock();
    var lockedOut = 0;
    lock.onLockout = () async => lockedOut++;
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    lock.lock();

    for (var i = 1; i < AppLock.maxAttempts; i++) {
      expect(await lock.unlock('1357'), UnlockResult.wrong);
      expect(lock.attemptsLeft, AppLock.maxAttempts - i);
    }
    expect(await lock.unlock('1357'), UnlockResult.signedOut);
    expect(lockedOut, 1);
    expect(lock.active, isFalse);
    expect(await store.readSession(), isNull);
    expect(await store.readPinRecord('U1'), isNull);
  });

  test('killing the app does not reset the wrong-PIN count', () async {
    final first = newLock();
    await first.attach('U1', restored: false);
    await first.setPin('2580');
    first.lock();
    await first.unlock('1357');
    await first.unlock('1357');

    final again = newLock();
    await again.attach('U1', restored: true);
    expect(again.attemptsLeft, AppLock.maxAttempts - 2);
    await again.unlock('2580');
    expect(again.attemptsLeft, AppLock.maxAttempts);
  });

  test('locks after the idle time, and a touch restarts it', () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    expect(lock.idleMinutes, AppLock.defaultIdleMinutes);

    clock.advance(const Duration(minutes: 4));
    lock.touch();
    clock.advance(const Duration(minutes: 4));
    lock.checkIdle();
    expect(lock.locked, isFalse);

    clock.advance(const Duration(minutes: 1, seconds: 1));
    lock.checkIdle();
    expect(lock.locked, isTrue);
  });

  test('the idle time can be changed and is remembered', () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    await lock.setIdleMinutes(1);
    clock.advance(const Duration(seconds: 61));
    lock.checkIdle();
    expect(lock.locked, isTrue);

    final again = newLock();
    await again.attach('U1', restored: true);
    expect(again.idleMinutes, 1);
  });

  test('back from the background: a quick look stays open, longer locks',
      () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');

    lock.onBackground();
    clock.advance(const Duration(seconds: 10));
    lock.onForeground();
    expect(lock.locked, isFalse);

    lock.onBackground();
    clock.advance(AppLock.backgroundGrace);
    lock.onForeground();
    expect(lock.locked, isTrue);
  });

  test('fingerprint: turned on only after a good scan, then unlocks', () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    expect(lock.biometricAvailable, isTrue);

    bio.answer = false;
    expect(await lock.setBiometricEnabled(true), isFalse);
    expect(lock.biometricEnabled, isFalse);

    bio.answer = true;
    expect(await lock.setBiometricEnabled(true), isTrue);
    lock.lock();
    expect(await lock.unlockWithBiometrics(), isTrue);
    expect(lock.locked, isFalse);
  });

  test('no fingerprint hardware: never offered', () async {
    bio.has = false;
    final lock = newLock();
    await lock.attach('U1', restored: false);
    expect(lock.biometricAvailable, isFalse);
    expect(await lock.setBiometricEnabled(true), isFalse);
  });

  test('sign-out keeps the PIN for the same user unless told to forget',
      () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    await lock.detach();
    expect(lock.active, isFalse);
    expect(await store.readPinRecord('U1'), isNotNull);

    await lock.attach('U1', restored: false);
    await lock.detach(forgetPin: true);
    expect(await store.readPinRecord('U1'), isNull);
  });

  test('the stored PIN record is not the PIN', () async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    final raw = vault.values['hq.lock.pin.U1']!;
    expect(raw.startsWith(r'v1$'), isTrue);
    expect(utf8.encode(raw).length, greaterThan(40));
  });

  testWidgets('a stray widget test leaves no idle timer behind',
      (tester) async {
    final lock = newLock();
    await lock.attach('U1', restored: false);
    await lock.setPin('2580');
    lock.enableTimers(true);
    lock.enableTimers(false);
    await tester.pumpWidget(const SizedBox());
  });
}
