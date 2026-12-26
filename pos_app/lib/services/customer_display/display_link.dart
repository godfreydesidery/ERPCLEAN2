import 'dart:async';
import 'dart:typed_data';

import 'display_link_stub.dart' if (dart.library.io) 'display_link_win32.dart' as impl;

/// The wire to one customer display. Implementations do their work off the UI
/// isolate and may take any time to answer, or never answer.
abstract interface class DisplayLink {
  /// Opens the port when it is not open, then writes [frame]. False when the
  /// display could not be reached; the port is then closed again.
  Future<bool> send(Uint8List frame);

  /// Releases the port, writing [last] first when the port is open.
  Future<void> close([Uint8List? last]);
}

/// What the platform offers. A provider holds one, so tests can use a fake.
class DisplayPlatform {
  const DisplayPlatform();

  /// Windows only. Everywhere else the settings are hidden and nothing runs.
  bool get supported => impl.displaySupported();

  /// The COM ports Windows knows now, in number order. Opens none of them.
  List<String> ports() => impl.listComPorts();

  /// [init] is sent each time the port is opened. Nothing is opened until the
  /// first [DisplayLink.send].
  DisplayLink open(String port, int baud, Uint8List init) => impl.openLink(port, baud, init);
}

/// Sends the newest frame over a [DisplayLink], one at a time.
///
/// Whoever calls [show] never waits. While a frame is on its way only the
/// newest one after it is kept, so a slow display skips ahead instead of
/// falling behind, and a dead one holds one frame, not a queue. A failed send is
/// tried again quietly, less and less often, always with what is current.
class DisplaySender {
  DisplaySender(this._link, {this.retryDelays = defaultRetries});

  static const defaultRetries = [
    Duration(seconds: 2),
    Duration(seconds: 5),
    Duration(seconds: 15),
  ];

  final DisplayLink _link;
  final List<Duration> retryDelays;

  Uint8List? _next;
  bool _sending = false;
  bool _closed = false;
  int _failures = 0;
  Timer? _retry;

  void show(Uint8List frame) {
    if (_closed) return;
    _next = frame;
    _pump();
  }

  Future<void> _pump() async {
    if (_sending || _closed || _retry != null) return;
    _sending = true;
    while (_next != null && !_closed) {
      final frame = _next!;
      _next = null;
      var ok = false;
      try {
        ok = await _link.send(frame);
      } catch (_) {/* the same as "not reached" */}
      if (_closed) break;
      if (ok) {
        _failures = 0;
        continue;
      }
      _next ??= frame;
      final wait = retryDelays[_failures.clamp(0, retryDelays.length - 1)];
      _failures++;
      _retry = Timer(wait, () {
        _retry = null;
        _pump();
      });
      break;
    }
    _sending = false;
  }

  /// Releases the port, leaving [last] on the display if it can be reached, and
  /// waiting at most [wait] for a stuck one.
  Future<void> close({Uint8List? last, Duration wait = const Duration(seconds: 2)}) async {
    _closed = true;
    _next = null;
    _retry?.cancel();
    _retry = null;
    try {
      await _link.close(last).timeout(wait);
    } catch (_) {/* a stuck driver lets go when it can, or when the app ends */}
  }
}
