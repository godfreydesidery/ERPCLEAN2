import 'package:flutter/material.dart';

import '../../app/theme.dart';
import '../../core/lock/app_lock.dart';
import '../../core/session.dart';
import 'pin_pad.dart';

/// Covers the whole app while it is locked (G-33): the PIN, or a
/// fingerprint/face where the user turned that on.
class LockScreen extends StatefulWidget {
  const LockScreen({super.key, required this.session});

  final Session session;

  @override
  State<LockScreen> createState() => _LockScreenState();
}

class _LockScreenState extends State<LockScreen> {
  final _pad = GlobalKey<PinPadState>();
  bool _busy = false;
  String? _error;

  AppLock get _lock => widget.session.lock;

  @override
  void initState() {
    super.initState();
    // Offer the fingerprint at once; the PIN pad stays under it.
    if (_lock.biometricEnabled) {
      WidgetsBinding.instance.addPostFrameCallback((_) => _biometric());
    }
  }

  Future<void> _biometric() async {
    if (_busy || !mounted) return;
    await _lock.unlockWithBiometrics();
  }

  Future<void> _submit(String pin) async {
    setState(() => _busy = true);
    final result = await _lock.unlock(pin);
    if (!mounted) return;
    _pad.currentState?.clear();
    setState(() {
      _busy = false;
      _error = switch (result) {
        UnlockResult.wrong => _lock.attemptsLeft == 1
            ? 'Wrong PIN. One more wrong PIN signs you out.'
            : 'Wrong PIN. ${_lock.attemptsLeft} tries left.',
        _ => null,
      };
    });
  }

  Future<void> _forgot() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Forgot your PIN?'),
        content: const Text(
          'Sign out, then sign in again with your password. '
          'You will choose a new PIN.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: hqInlineButton,
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Sign out'),
          ),
        ],
      ),
    );
    if (ok != true) return;
    await _lock.detach(forgetPin: true);
    await widget.session.signOut();
  }

  @override
  Widget build(BuildContext context) {
    final name = widget.session.displayName ?? widget.session.username;
    return LockBackdrop(
      title: 'Enter your PIN',
      message: name == null || name.isEmpty
          ? 'The app locked to keep your business private.'
          : 'Signed in as $name. The app locked to keep your business private.',
      error: _error,
      footer: TextButton(
        onPressed: _busy ? null : _forgot,
        style: TextButton.styleFrom(foregroundColor: HqOnDark.secondary),
        child: const Text('Forgot PIN? Sign out'),
      ),
      child: PinPad(
        key: _pad,
        enabled: !_busy,
        onSubmit: _submit,
        extraKey: _lock.biometricEnabled
            ? IconButton(
                onPressed: _busy ? null : _biometric,
                tooltip: 'Unlock with fingerprint or face',
                icon: const Icon(Icons.fingerprint_rounded,
                    color: Colors.white, size: 30),
              )
            : null,
      ),
    );
  }
}
