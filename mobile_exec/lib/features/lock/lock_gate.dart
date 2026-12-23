import 'package:flutter/material.dart';

import '../../core/session.dart';
import 'lock_screen.dart';

/// Puts the lock screen over everything the app shows — every pushed page
/// and dialog included — while the app is locked, and feeds the lock the
/// things it needs: touches (for the idle time) and the app going to the
/// background and coming back.
///
/// Sits in `MaterialApp.builder`, above the Navigator, so a page opened
/// before the lock cannot show through it.
class LockGate extends StatefulWidget {
  const LockGate({
    super.key,
    required this.session,
    required this.child,
    this.navigatorKey,
  });

  final Session session;
  final Widget child;

  /// The app's Navigator: on sign-out every page over the home screen is
  /// closed, so the sign-in screen is what shows.
  final GlobalKey<NavigatorState>? navigatorKey;

  @override
  State<LockGate> createState() => _LockGateState();
}

class _LockGateState extends State<LockGate> with WidgetsBindingObserver {
  late bool _wasSignedIn;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    widget.session.lock.enableTimers(true);
    _wasSignedIn = widget.session.signedIn;
    widget.session.addListener(_sessionChanged);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    widget.session.removeListener(_sessionChanged);
    widget.session.lock.enableTimers(false);
    super.dispose();
  }

  void _sessionChanged() {
    final now = widget.session.signedIn;
    if (_wasSignedIn && !now) {
      widget.navigatorKey?.currentState?.popUntil((r) => r.isFirst);
    }
    _wasSignedIn = now;
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    final lock = widget.session.lock;
    switch (state) {
      case AppLifecycleState.resumed:
        lock.onForeground();
      case AppLifecycleState.paused:
      case AppLifecycleState.hidden:
        lock.onBackground();
      case AppLifecycleState.inactive:
      case AppLifecycleState.detached:
        break;
    }
  }

  @override
  Widget build(BuildContext context) {
    final lock = widget.session.lock;
    return Listener(
      behavior: HitTestBehavior.translucent,
      onPointerDown: (_) => lock.touch(),
      child: ListenableBuilder(
        listenable: lock,
        builder: (context, child) => Stack(
          fit: StackFit.expand,
          children: [
            // Kept in the tree (state, scroll positions, open pages) but
            // hidden from sight, touch and screen readers while locked.
            Offstage(
              offstage: lock.locked,
              child: TickerMode(enabled: !lock.locked, child: child!),
            ),
            if (lock.locked)
              // The lock has no Navigator above it: give it its own, for the
              // dialog and tooltips it shows — without the app's hero
              // controller, which one Navigator only may hold.
              HeroControllerScope.none(
                child: Navigator(
                  onGenerateRoute: (_) => PageRouteBuilder<void>(
                    pageBuilder: (_, _, _) =>
                        LockScreen(session: widget.session),
                  ),
                ),
              ),
          ],
        ),
        child: widget.child,
      ),
    );
  }
}
