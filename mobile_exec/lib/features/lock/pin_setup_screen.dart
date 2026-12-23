import 'package:flutter/material.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/lock/app_lock.dart';
import '../../core/lock/pin_hash.dart';
import '../../core/session.dart';
import 'pin_pad.dart';

/// Choose the app PIN (G-33). Shown after the first sign-in on a phone, and
/// as "Change PIN" from the You tab ([changing]).
///
/// On a phone that was already signed in before the lock existed, the
/// password is asked for first: holding the phone must not be enough to set
/// the PIN that guards it.
class PinSetupScreen extends StatefulWidget {
  const PinSetupScreen({
    super.key,
    required this.session,
    this.changing = false,
    this.onSignOut,
  });

  final Session session;

  /// From settings: the current PIN is asked for first, and the screen pops
  /// when done.
  final bool changing;

  /// Offered as the way out on the first-time screen.
  final VoidCallback? onSignOut;

  @override
  State<PinSetupScreen> createState() => _PinSetupScreenState();
}

enum _Step { password, current, enter, confirm, biometric }

class _PinSetupScreenState extends State<PinSetupScreen> {
  final _pad = GlobalKey<PinPadState>();
  final _password = TextEditingController();
  late _Step _step;
  String? _first;
  String? _error;
  bool _busy = false;
  bool _obscure = true;

  @override
  void initState() {
    super.initState();
    _step = widget.changing
        ? _Step.current
        : widget.session.lock.needsPasswordFirst
            ? _Step.password
            : _Step.enter;
  }

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  Future<void> _confirmPassword() async {
    if (_password.text.isEmpty) {
      setState(() => _error = 'Enter your password.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.session.confirmPassword(_password.text);
      widget.session.lock.passwordConfirmed();
      if (mounted) setState(() => _step = _Step.enter);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Could not check it. Try again.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pin(String pin) async {
    _pad.currentState?.clear();
    switch (_step) {
      case _Step.current:
        setState(() => _busy = true);
        final r = await widget.session.lock.checkPin(pin);
        if (!mounted) return;
        setState(() {
          _busy = false;
          if (r == UnlockResult.unlocked) {
            _step = _Step.enter;
            _error = null;
          } else {
            _error = 'That is not your current PIN.';
          }
        });
        if (r == UnlockResult.signedOut && mounted) Navigator.of(context).pop();
      case _Step.enter:
        final problem = pinProblem(pin);
        setState(() {
          if (problem != null) {
            _error = problem;
          } else {
            _first = pin;
            _error = null;
            _step = _Step.confirm;
          }
        });
      case _Step.confirm:
        if (pin != _first) {
          setState(() {
            _first = null;
            _step = _Step.enter;
            _error = 'The two PINs did not match. Start again.';
          });
          return;
        }
        setState(() => _busy = true);
        final lock = widget.session.lock;
        final offerBiometric = !widget.changing && lock.biometricAvailable;
        // Ask about the fingerprint before the PIN is saved: saving it lets
        // the app in, and this page with it.
        if (offerBiometric) {
          setState(() {
            _busy = false;
            _step = _Step.biometric;
          });
          return;
        }
        await _save(pin);
      case _Step.password:
      case _Step.biometric:
        break;
    }
  }

  Future<void> _save(String pin, {bool biometric = false}) async {
    final lock = widget.session.lock;
    try {
      // The fingerprint first, while this page is still up: saving the PIN
      // opens the app and closes the page.
      if (biometric && !await lock.setBiometricEnabled(true) && mounted) {
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
          content: Text('Fingerprint unlock was not turned on. You can turn '
              'it on later under You.'),
        ));
      }
      await lock.setPin(pin);
    } on ArgumentError catch (e) {
      if (mounted) {
        setState(() {
          _busy = false;
          _step = _Step.enter;
          _error = '${e.message}';
        });
      }
      return;
    }
    if (!mounted) return;
    if (widget.changing) {
      ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Your PIN is changed.')));
      Navigator.of(context).pop();
    }
  }

  @override
  Widget build(BuildContext context) {
    return switch (_step) {
      _Step.password => _passwordStep(),
      _Step.biometric => _biometricStep(),
      _ => LockBackdrop(
          title: switch (_step) {
            _Step.current => 'Enter your current PIN',
            _Step.confirm => 'Enter the PIN again',
            _ => widget.changing ? 'Choose a new PIN' : 'Choose an app PIN',
          },
          message: _step == _Step.enter && !widget.changing
              ? 'The app asks for it when you open it, and after a few '
                  'minutes without use. 4 to 6 digits.'
              : _step == _Step.confirm
                  ? 'To be sure you typed it right.'
                  : '4 to 6 digits.',
          error: _error,
          footer: _footer(),
          child: PinPad(key: _pad, enabled: !_busy, onSubmit: _pin),
        ),
    };
  }

  Widget? _footer() {
    if (widget.changing) {
      return TextButton(
        onPressed: () => Navigator.of(context).pop(),
        style: TextButton.styleFrom(foregroundColor: HqOnDark.secondary),
        child: const Text('Cancel'),
      );
    }
    if (widget.onSignOut == null) return null;
    return TextButton(
      onPressed: widget.onSignOut,
      style: TextButton.styleFrom(foregroundColor: HqOnDark.secondary),
      child: const Text('Sign out'),
    );
  }

  Widget _passwordStep() {
    return LockBackdrop(
      title: 'Protect this app with a PIN',
      message: 'First, confirm it is you: enter your password.',
      error: _error,
      footer: _footer(),
      child: Container(
        width: 320,
        padding: const EdgeInsets.all(18),
        decoration: BoxDecoration(
          color: HqColors.panel,
          borderRadius: BorderRadius.circular(16),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            TextField(
              controller: _password,
              obscureText: _obscure,
              autofocus: true,
              onSubmitted: (_) => _confirmPassword(),
              decoration: InputDecoration(
                labelText: 'Password',
                suffixIcon: IconButton(
                  tooltip: _obscure ? 'Show password' : 'Hide password',
                  icon: Icon(_obscure
                      ? Icons.visibility_outlined
                      : Icons.visibility_off_outlined),
                  onPressed: () => setState(() => _obscure = !_obscure),
                ),
              ),
            ),
            const SizedBox(height: 14),
            FilledButton(
              onPressed: _busy ? null : _confirmPassword,
              child: const Text('Continue'),
            ),
          ],
        ),
      ),
    );
  }

  Widget _biometricStep() {
    final pin = _first!;
    return LockBackdrop(
      title: 'Unlock with your fingerprint?',
      message: 'Open the app with a fingerprint or your face instead of '
          'typing the PIN. The PIN still works.',
      error: _error,
      child: SizedBox(
        width: 280,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Icon(Icons.fingerprint_rounded, color: Colors.white, size: 64),
            const SizedBox(height: 22),
            FilledButton(
              onPressed: _busy
                  ? null
                  : () async {
                      setState(() => _busy = true);
                      await _save(pin, biometric: true);
                    },
              style: FilledButton.styleFrom(
                backgroundColor: Colors.white,
                foregroundColor: HqColors.brandD,
              ),
              child: const Text('Use fingerprint'),
            ),
            const SizedBox(height: 10),
            TextButton(
              onPressed: _busy
                  ? null
                  : () async {
                      setState(() => _busy = true);
                      await _save(pin);
                    },
              style: TextButton.styleFrom(foregroundColor: Colors.white),
              child: const Text('Not now'),
            ),
          ],
        ),
      ),
    );
  }
}
