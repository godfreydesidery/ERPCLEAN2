import 'dart:async';

import 'package:flutter/foundation.dart';

import '../storage/secure_store.dart';
import 'biometrics.dart';
import 'pin_hash.dart';

/// What happened when a PIN was tried on the lock screen.
enum UnlockResult {
  /// Right PIN: the app is open.
  unlocked,

  /// Wrong PIN, attempts remain ([AppLock.attemptsLeft]).
  wrong,

  /// Wrong PIN too many times: the session has been ended on this phone.
  signedOut,
}

/// The app lock (G-33 / HQ-G02): a PIN the user sets at first sign-in,
/// optional fingerprint/face unlock, and a lock after a few idle minutes or
/// on coming back from the background.
///
/// A lost or borrowed phone otherwise opens straight into live figures, with
/// till close, prices, stock adjustment and Quick sale one tap away. The
/// server session can outlive the phone (a refresh token rotates for as long
/// as the app is used), so the lock is what stands between the phone and the
/// business.
///
/// - A restored session (the app opened cold) starts locked.
/// - A password sign-in starts unlocked: the password just proved who it is.
/// - [maxAttempts] wrong PINs in a row end the session and forget the PIN.
///   The count is stored, so killing the app does not reset it.
/// - A session restored on a phone with no PIN (an upgrade from a version
///   without the lock) must confirm the password before choosing a PIN —
///   otherwise whoever holds the phone could simply set one.
class AppLock extends ChangeNotifier {
  AppLock({
    required SecureStore store,
    Biometrics? biometrics,
    DateTime Function()? clock,
  })  : _store = store,
        _bio = biometrics ?? Biometrics.forPlatform(),
        _now = clock ?? DateTime.now {
    _lastActivity = _now();
  }

  static const maxAttempts = 5;
  static const defaultIdleMinutes = 5;

  /// The idle times offered in settings, in minutes.
  static const idleChoices = [1, 2, 5, 10, 15];

  /// Back from the background within this long and the app stays open, so
  /// a quick look at a message, a share sheet or the print dialog does not
  /// lock it. Longer, and it locks.
  static const backgroundGrace = Duration(seconds: 30);

  final SecureStore _store;
  final Biometrics _bio;
  final DateTime Function() _now;

  /// Ends the session when too many wrong PINs were tried. Set by Session.
  Future<void> Function()? onLockout;

  String? _user;
  bool _locked = false;
  bool _needsPin = false;
  bool _needsPassword = false;
  int _failures = 0;
  bool _bioAvailable = false;
  bool _bioEnabled = false;
  int _idleMinutes = defaultIdleMinutes;

  late DateTime _lastActivity;
  DateTime? _backgroundAt;
  bool _prompting = false;
  Timer? _idleTimer;
  bool _timers = false;

  /// A user is signed in and the lock applies.
  bool get active => _user != null;

  /// The lock screen covers the app.
  bool get locked => active && _locked && !_needsPin;

  /// The user has no PIN on this phone yet and must choose one.
  bool get needsPin => active && _needsPin;

  /// Before choosing a PIN, the password must be confirmed (see class doc).
  bool get needsPasswordFirst => needsPin && _needsPassword;

  int get attemptsLeft => maxAttempts - _failures;
  bool get biometricAvailable => _bioAvailable;
  bool get biometricEnabled => _bioAvailable && _bioEnabled;
  int get idleMinutes => _idleMinutes;
  Duration get idleTimeout => Duration(minutes: _idleMinutes);

  /// Starts the lock for [userUid]. [restored]: the session came from
  /// storage (the app opened cold) rather than a password just typed.
  Future<void> attach(String userUid, {required bool restored}) async {
    _user = userUid;
    final record = await _store.readPinRecord(userUid);
    _failures = await _store.readPinFailures(userUid);
    _bioEnabled = await _store.readBiometricEnabled(userUid);
    _idleMinutes = await _store.readIdleMinutes() ?? defaultIdleMinutes;
    _bioAvailable = await _bio.available();
    _needsPin = record == null;
    _needsPassword = _needsPin && restored;
    _locked = restored && !_needsPin;
    _backgroundAt = null;
    _lastActivity = _now();
    _schedule();
    notifyListeners();
  }

  /// Stops the lock (sign-out). The PIN stays for the next sign-in of the
  /// same user, unless [forgetPin].
  Future<void> detach({bool forgetPin = false}) async {
    final user = _user;
    if (forgetPin && user != null) await _store.clearPin(user);
    _user = null;
    _locked = false;
    _needsPin = false;
    _needsPassword = false;
    _failures = 0;
    _idleTimer?.cancel();
    _idleTimer = null;
    notifyListeners();
  }

  /// The password was confirmed: the user may now choose a PIN.
  void passwordConfirmed() {
    if (!_needsPassword) return;
    _needsPassword = false;
    notifyListeners();
  }

  /// Sets (or changes) the PIN. Throws [ArgumentError] with a user-safe
  /// message when the PIN is too easy (see [pinProblem]).
  Future<void> setPin(String pin) async {
    final user = _user;
    if (user == null) return;
    final problem = pinProblem(pin);
    if (problem != null) throw ArgumentError(problem);
    await _store.savePinRecord(user, PinHash.create(pin));
    await _store.savePinFailures(user, 0);
    _failures = 0;
    _needsPin = false;
    _needsPassword = false;
    _locked = false;
    _touch();
    notifyListeners();
  }

  /// Whether [pin] is the user's PIN, without changing any state — for
  /// "enter your current PIN" before changing it. Does count a wrong one.
  Future<UnlockResult> checkPin(String pin) => _try(pin, unlock: false);

  /// Tries [pin] on the lock screen.
  Future<UnlockResult> unlock(String pin) => _try(pin, unlock: true);

  Future<UnlockResult> _try(String pin, {required bool unlock}) async {
    final user = _user;
    if (user == null) return UnlockResult.signedOut;
    final record = await _store.readPinRecord(user);
    if (record != null && PinHash.verify(pin, record)) {
      _failures = 0;
      await _store.savePinFailures(user, 0);
      if (unlock) _locked = false;
      _touch();
      notifyListeners();
      return UnlockResult.unlocked;
    }
    _failures++;
    await _store.savePinFailures(user, _failures);
    if (_failures >= maxAttempts || record == null) {
      // Tokens first, so the session is gone even if the app is killed now.
      await _store.clear();
      await _store.clearPin(user);
      await onLockout?.call();
      await detach();
      return UnlockResult.signedOut;
    }
    notifyListeners();
    return UnlockResult.wrong;
  }

  /// Fingerprint/face unlock, when enabled. True when it opened the app.
  Future<bool> unlockWithBiometrics() async {
    if (!locked || !biometricEnabled || _prompting) return false;
    _prompting = true;
    try {
      final ok = await _bio.authenticate('Unlock to see your business');
      if (ok && _user != null) {
        _locked = false;
        _failures = 0;
        await _store.savePinFailures(_user!, 0);
        _touch();
        notifyListeners();
      }
      return ok;
    } finally {
      _prompting = false;
      // The system prompt sent the app to the background and back.
      _backgroundAt = null;
    }
  }

  /// Turns fingerprint/face unlock on or off. Turning it on asks for a
  /// fingerprint first, so it is known to work. True when the setting took.
  Future<bool> setBiometricEnabled(bool on) async {
    final user = _user;
    if (user == null) return false;
    if (on) {
      if (!_bioAvailable) return false;
      _prompting = true;
      try {
        if (!await _bio.authenticate('Confirm to unlock the app this way')) {
          return false;
        }
      } finally {
        _prompting = false;
        _backgroundAt = null;
      }
    }
    _bioEnabled = on;
    await _store.saveBiometricEnabled(user, on);
    _touch();
    notifyListeners();
    return true;
  }

  Future<void> setIdleMinutes(int minutes) async {
    _idleMinutes = minutes < 1 ? 1 : minutes;
    await _store.saveIdleMinutes(_idleMinutes);
    _touch();
    notifyListeners();
  }

  /// Locks now (the "Lock now" button, or the idle timer).
  void lock() {
    if (!active || _needsPin || _locked) return;
    _locked = true;
    _idleTimer?.cancel();
    notifyListeners();
  }

  /// The user touched the screen.
  void touch() {
    if (!active || _locked) return;
    if (_idleExpired()) {
      lock();
      return;
    }
    _touch();
  }

  void _touch() {
    _lastActivity = _now();
    _schedule();
  }

  bool _idleExpired() => _now().difference(_lastActivity) >= idleTimeout;

  /// Locks if the idle time has run out. The timer calls it; so can tests.
  void checkIdle() {
    if (active && !_locked && !_needsPin && _idleExpired()) lock();
  }

  /// The app went to the background (or the browser tab was hidden).
  void onBackground() {
    if (_prompting) return;
    _backgroundAt ??= _now();
  }

  /// The app is in front again.
  void onForeground() {
    final away = _backgroundAt;
    _backgroundAt = null;
    if (_prompting || !active) return;
    if (away != null && _now().difference(away) >= backgroundGrace) {
      lock();
      return;
    }
    checkIdle();
  }

  /// Whether the idle timer runs. On only while the app's UI is up (the
  /// lock gate switches it), so tests that never show the app leave no
  /// timer behind.
  void enableTimers(bool on) {
    _timers = on;
    if (on) {
      _schedule();
    } else {
      _idleTimer?.cancel();
      _idleTimer = null;
    }
  }

  void _schedule() {
    _idleTimer?.cancel();
    _idleTimer = null;
    if (!_timers || !active || _locked || _needsPin) return;
    final left = idleTimeout - _now().difference(_lastActivity);
    _idleTimer = Timer(
      left.isNegative ? Duration.zero : left + const Duration(milliseconds: 50),
      checkIdle,
    );
  }

  @override
  void dispose() {
    _idleTimer?.cancel();
    super.dispose();
  }
}
