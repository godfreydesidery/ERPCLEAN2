import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../widgets/common.dart';

/// Change your own password (`POST /auth/me/password`).
///
/// [forced]: an administrator gave the user a temporary password, and the
/// server flagged it (`mustChangePassword`, HQ-G24). The app then shows this
/// before anything else, with no way past it but changing the password or
/// signing out.
///
/// The server checks the current password (a wrong one counts towards the
/// lockout), applies the password rules, and signs out every other session.
class ChangePasswordScreen extends StatefulWidget {
  const ChangePasswordScreen({super.key, this.forced = false, this.onSignOut});

  final bool forced;
  final VoidCallback? onSignOut;

  @override
  State<ChangePasswordScreen> createState() => _ChangePasswordScreenState();
}

class _ChangePasswordScreenState extends State<ChangePasswordScreen> {
  final _current = TextEditingController();
  final _next = TextEditingController();
  final _again = TextEditingController();
  bool _busy = false;
  bool _obscure = true;
  String? _error;

  @override
  void dispose() {
    _current.dispose();
    _next.dispose();
    _again.dispose();
    super.dispose();
  }

  /// Why the form cannot be sent yet, or null.
  String? _problem() {
    if (_current.text.isEmpty || _next.text.isEmpty || _again.text.isEmpty) {
      return 'Fill in all three fields.';
    }
    if (_next.text != _again.text) {
      return 'The new password and the repeat do not match.';
    }
    if (_next.text == _current.text) {
      return 'Choose a new password that is different from your current one.';
    }
    return null;
  }

  Future<void> _save() async {
    final problem = _problem();
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    final session = AppScope.of(context).session;
    try {
      await session.changePassword(_current.text, _next.text);
      if (!mounted) return;
      if (!widget.forced) {
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
          content: Text('Password changed. Your other devices are signed out.'),
        ));
        Navigator.of(context).pop();
      }
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Could not change it. Try again.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Widget _field(String label, TextEditingController c, {bool last = false}) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: TextField(
        controller: c,
        obscureText: _obscure,
        enabled: !_busy,
        textInputAction: last ? TextInputAction.done : TextInputAction.next,
        onSubmitted: last ? (_) => _save() : null,
        decoration: InputDecoration(labelText: label),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: !widget.forced,
      child: Scaffold(
        backgroundColor: HqColors.bg,
        appBar: AppBar(
          automaticallyImplyLeading: !widget.forced,
          title: Text(widget.forced ? 'Set your password' : 'Change password',
              style: HqText.title),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
          children: [
            if (widget.forced) ...[
              const HqCard(
                child: Text(
                  'You signed in with a temporary password. Choose your own '
                  'before you continue.',
                  style: HqText.body,
                ),
              ),
              const SizedBox(height: 18),
            ],
            HqCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  _field(widget.forced ? 'Temporary password' : 'Current password',
                      _current),
                  _field('New password', _next),
                  _field('New password again', _again, last: true),
                  Align(
                    alignment: Alignment.centerLeft,
                    child: TextButton.icon(
                      onPressed: () => setState(() => _obscure = !_obscure),
                      icon: Icon(
                          _obscure
                              ? Icons.visibility_outlined
                              : Icons.visibility_off_outlined,
                          size: 18),
                      label: Text(_obscure ? 'Show passwords' : 'Hide passwords'),
                    ),
                  ),
                  if (_error != null) ...[
                    const SizedBox(height: 6),
                    Text(_error!,
                        style: const TextStyle(
                            color: HqColors.bad, fontSize: 13.5, height: 1.3)),
                  ],
                  const SizedBox(height: 14),
                  FilledButton(
                    onPressed: _busy ? null : _save,
                    child: _busy
                        ? const SizedBox(
                            width: 20,
                            height: 20,
                            child: CircularProgressIndicator(
                                strokeWidth: 2.2, color: Colors.white),
                          )
                        : const Text('Change password'),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),
            const Text(
              'Changing it signs you out everywhere else — other phones and '
              'browsers sign in again with the new password.',
              style: HqText.tiny,
            ),
            if (widget.forced && widget.onSignOut != null) ...[
              const SizedBox(height: 20),
              OutlinedButton(
                onPressed: _busy ? null : widget.onSignOut,
                child: const Text('Sign out'),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
