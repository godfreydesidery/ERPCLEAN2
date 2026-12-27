import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/brand.dart';
import '../app/theme.dart';
import '../app/version.dart';
import '../core/api/api_exception.dart';
import '../core/lock/app_lock.dart';
import '../core/session.dart';
import '../services/receipt_printer.dart';
import '../widgets/branch_picker.dart';
import '../widgets/common.dart';
import 'change_password_screen.dart';
import 'lock/pin_setup_screen.dart';
import 'quick_sale_screen.dart';

/// Profile, branch and server. Short by design.
class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.onSignOut});

  final VoidCallback onSignOut;

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;

    return Scaffold(
      backgroundColor: HqColors.bg,
      body: SafeArea(
        bottom: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
          children: [
            _ProfileHeader(session: session),
            const SizedBox(height: 22),
            const SectionLabel(text: 'WHERE YOU ARE WORKING'),
            const SizedBox(height: 10),
            HqCard(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Column(
                children: [
                  _Row(
                    icon: Icons.storefront_outlined,
                    title: 'Branch',
                    value: session.activeBranch == null
                        ? 'None assigned'
                        : session.scopeLabel,
                    onTap: session.branches.length < 2
                        ? null
                        : () => _pickBranch(context, session),
                  ),
                  const Divider(height: 1),
                  _Row(
                    icon: Icons.badge_outlined,
                    title: 'Signed in as',
                    value: session.username ?? '—',
                  ),
                  if (ReceiptPrinter.supported &&
                      session.can('POS.SALE.CREATE')) ...[
                    const Divider(height: 1),
                    _Row(
                      icon: Icons.print_outlined,
                      title: 'Receipt printer',
                      value: 'For Quick sale',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                            builder: (_) => const ReceiptPrinterScreen()),
                      ),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionLabel(text: 'SECURITY'),
            const SizedBox(height: 10),
            _SecurityCard(session: session),
            const SizedBox(height: 22),
            SectionLabel(
              text: 'WHAT YOU CAN DO',
              trailing: session.isRoot
                  ? 'ROOT'
                  : '${session.permissions.length} PERMISSIONS',
            ),
            const SizedBox(height: 10),
            HqCard(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Column(
                children: [
                  _Capability(
                    label: 'See sales reports',
                    granted: session.can('SALES.INVOICE.VIEW'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'See stock',
                    granted: session.can('STOCK.VIEW'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'Adjust stock',
                    granted: session.can('STOCK.ADJUST'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'Receive goods',
                    granted: session.can('PURCHASE.RECEIVE.DIRECT'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'Create items',
                    granted: session.can('PRODUCT.MANAGE'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'Create suppliers',
                    granted: session.can('SUPPLIER.MANAGE'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'Close a till',
                    granted: session.can('POS.SESSION.CLOSE'),
                  ),
                  const Divider(height: 1),
                  _Capability(
                    label: 'Sell from this phone',
                    granted: session.can('POS.SALE.CREATE'),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionLabel(text: 'ABOUT'),
            const SizedBox(height: 10),
            HqCard(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Column(
                children: [
                  _Row(
                    icon: Icons.dns_outlined,
                    title: 'Server',
                    value: session.config.baseHost,
                  ),
                  const Divider(height: 1),
                  const _Row(
                    icon: Icons.info_outline_rounded,
                    title: 'Version',
                    value: kAppVersion,
                  ),
                  // Which brand build this is — support's second question,
                  // since a customer app and the generic one look different
                  // but must be diagnosed the same way.
                  const Divider(height: 1),
                  const _Row(
                    icon: Icons.verified_outlined,
                    title: 'Edition',
                    value: Brand.isOrbix
                        ? Brand.appName
                        : '${Brand.appName} · powered by OrbixHQ',
                  ),
                ],
              ),
            ),
            const SizedBox(height: 24),
            OutlinedButton.icon(
              onPressed: onSignOut,
              icon: const Icon(Icons.logout_rounded, size: 19),
              label: const Text('Sign out'),
              style: OutlinedButton.styleFrom(
                foregroundColor: HqColors.bad,
                side: const BorderSide(color: HqColors.line2),
              ),
            ),
          ],
        ),
      ),
    );
  }

  void _pickBranch(BuildContext context, Session session) {
    showBranchPicker(context, session);
  }
}

/// The app lock, the password, and "sign out all devices" (G-33).
class _SecurityCard extends StatelessWidget {
  const _SecurityCard({required this.session});

  final Session session;

  AppLock get _lock => session.lock;

  static String _minutes(int m) => m == 1 ? '1 minute' : '$m minutes';

  Future<void> _pickIdle(BuildContext context) async {
    final picked = await showDialog<int>(
      context: context,
      builder: (context) => SimpleDialog(
        title: const Text('Lock the app after'),
        children: [
          for (final m in AppLock.idleChoices)
            ListTile(
              title: Text('${_minutes(m)} without use'),
              trailing: m == _lock.idleMinutes
                  ? const Icon(Icons.check_rounded, color: HqColors.brand)
                  : null,
              onTap: () => Navigator.of(context).pop(m),
            ),
        ],
      ),
    );
    if (picked != null) await _lock.setIdleMinutes(picked);
  }

  Future<void> _biometric(BuildContext context, bool on) async {
    final ok = await _lock.setBiometricEnabled(on);
    if (!ok && on && context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
        content: Text('Fingerprint unlock was not turned on.'),
      ));
    }
  }

  Future<void> _signOutEverywhere(BuildContext context) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Sign out all devices?'),
        content: const Text(
          'Every phone, tablet and browser signed in as you is signed out, '
          'this one too. Use it if a phone is lost or someone else knows '
          'your password — then change your password.\n\n'
          'A device that is open right now can keep working for up to '
          '15 minutes before it is stopped.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(context).pop(true),
            style: hqInlineButton.copyWith(
              backgroundColor: const WidgetStatePropertyAll(HqColors.bad),
            ),
            child: const Text('Sign out everywhere'),
          ),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await session.signOutEverywhere();
    } on ApiException catch (e) {
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(
          content: Text(e.isNetwork || e.isTimeout
              ? 'Could not reach the server, so nothing was signed out. '
                  'Try again when you are connected.'
              : e.message),
        ));
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: _lock,
      builder: (context, _) => HqCard(
        padding: const EdgeInsets.symmetric(horizontal: 16),
        child: Column(
          children: [
            _Row(
              icon: Icons.pin_outlined,
              title: 'Change app PIN',
              value: 'Asked when the app opens',
              onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(
                builder: (_) =>
                    PinSetupScreen(session: session, changing: true),
              )),
            ),
            if (_lock.biometricAvailable) ...[
              const Divider(height: 1),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                secondary: const Icon(Icons.fingerprint_rounded,
                    size: 21, color: HqColors.ink3),
                title: const Text(
                  'Unlock with fingerprint',
                  style: TextStyle(
                    fontSize: 14.5,
                    fontWeight: FontWeight.w600,
                    color: HqColors.ink,
                  ),
                ),
                subtitle: const Text('Or your face, where the phone has it',
                    style: HqText.tiny),
                value: _lock.biometricEnabled,
                onChanged: (on) => _biometric(context, on),
              ),
            ],
            const Divider(height: 1),
            _Row(
              icon: Icons.timer_outlined,
              title: 'Lock after',
              value: '${_minutes(_lock.idleMinutes)} without use',
              onTap: () => _pickIdle(context),
            ),
            const Divider(height: 1),
            _Row(
              icon: Icons.lock_clock_outlined,
              title: 'Lock now',
              value: 'Hand the phone over safely',
              onTap: _lock.lock,
            ),
            const Divider(height: 1),
            _Row(
              icon: Icons.password_rounded,
              title: 'Change password',
              value: 'Signs out your other devices',
              onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(
                builder: (_) => const ChangePasswordScreen(),
              )),
            ),
            const Divider(height: 1),
            _Row(
              icon: Icons.phonelink_erase_rounded,
              title: 'Sign out all devices',
              value: 'For a lost phone or a shared password',
              onTap: () => _signOutEverywhere(context),
            ),
          ],
        ),
      ),
    );
  }
}

class _ProfileHeader extends StatelessWidget {
  const _ProfileHeader({required this.session});

  final Session session;

  String get _name => session.displayName ?? session.username ?? 'Signed in';

  String get _initials {
    final parts = _name.trim().split(RegExp(r'\s+'));
    if (parts.isEmpty || parts.first.isEmpty) return '?';
    if (parts.length == 1) return parts.first.substring(0, 1).toUpperCase();
    return (parts.first.substring(0, 1) + parts.last.substring(0, 1))
        .toUpperCase();
  }

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        gradient: HqSurfaces.heroGradient,
        borderRadius: BorderRadius.circular(20),
        boxShadow: HqSurfaces.hero,
      ),
      child: Row(
        children: [
          Container(
            width: 56,
            height: 56,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.15),
              shape: BoxShape.circle,
              border: Border.all(color: HqOnDark.hairline),
            ),
            alignment: Alignment.center,
            child: Text(
              _initials,
              style: const TextStyle(
                color: Colors.white,
                fontWeight: FontWeight.w700,
                fontSize: 19,
              ),
            ),
          ),
          const SizedBox(width: 16),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  _name,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 18,
                    fontWeight: FontWeight.w700,
                    color: Colors.white,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  session.isRoot ? 'Administrator' : 'ERP user',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 13,
                    color: HqOnDark.secondary,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row({
    required this.icon,
    required this.title,
    required this.value,
    this.onTap,
  });

  final IconData icon;
  final String title;
  final String value;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      onTap: onTap,
      contentPadding: EdgeInsets.zero,
      leading: Icon(icon, size: 21, color: HqColors.ink3),
      title: Text(
        title,
        style: const TextStyle(
          fontSize: 14.5,
          fontWeight: FontWeight.w600,
          color: HqColors.ink,
        ),
      ),
      subtitle: Text(
        value,
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: HqText.tiny,
      ),
      trailing: onTap == null
          ? null
          : const Icon(Icons.chevron_right, size: 20, color: HqColors.ink3),
    );
  }
}

class _Capability extends StatelessWidget {
  const _Capability({required this.label, required this.granted});

  final String label;
  final bool granted;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 11),
      child: Row(
        children: [
          Icon(
            granted ? Icons.check_circle_rounded : Icons.remove_circle_outline,
            size: 19,
            color: granted ? HqColors.good : HqColors.ink3,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Text(
              label,
              style: TextStyle(
                fontSize: 14,
                color: granted ? HqColors.ink : HqColors.ink3,
                fontWeight: granted ? FontWeight.w500 : FontWeight.w400,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
