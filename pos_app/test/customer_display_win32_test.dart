@TestOn('windows')
library;

import 'dart:ffi';
import 'dart:typed_data';

import 'package:ffi/ffi.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/services/customer_display/display_link.dart';
import 'package:pos_app/services/customer_display/display_link_win32.dart';
import 'package:win32/win32.dart';

/// The real Windows port code, without a display: a port that does not exist,
/// and a named pipe standing in for one that reads, stalls or goes away.
/// Never opens a COM port of the PC the test runs on.
void main() {
  var n = 0;
  (String, HANDLE) pipe() {
    final name = r'\\.\pipe\orbix-display-test-' '$pid2-${n++}';
    final h = using((a) => CreateNamedPipe(name.toPcwstr(allocator: a), PIPE_ACCESS_INBOUND,
        PIPE_TYPE_BYTE, 1, 4096, 4096, 0, null));
    expect(h, isNot(INVALID_HANDLE_VALUE));
    return (name, h);
  }

  List<int> read(HANDLE h) => using((a) {
        final buffer = a<Uint8>(4096), got = a<Uint32>();
        ReadFile(h, buffer, 4096, got, null);
        return buffer.asTypedList(got.value).toList();
      });

  Uint8List bytes(List<int> b) => Uint8List.fromList(b);

  test('a missing port says no, quickly, every time', () async {
    final link = openLink('COM250', 2400, bytes([0x0C]));
    final watch = Stopwatch()..start();
    expect(await link.send(bytes([1])), isFalse);
    expect(await link.send(bytes([1])), isFalse);
    await link.close();
    expect(watch.elapsed, lessThan(const Duration(seconds: 5)));
    expect(await link.send(bytes([1])), isFalse, reason: 'closed for good');
  });

  test('close leaves its last bytes behind, but never opens a port for them', () async {
    final (name, h) = pipe();
    final used = IsolateDisplayLink(name, 9600, bytes([]), serial: false);
    expect(await used.send(bytes([1])), isTrue);
    await used.close(bytes([0x0C]));
    expect(read(h), [1, 0x0C]);
    CloseHandle(h);

    final unreachable = IsolateDisplayLink(r'\\.\pipe\orbix-display-none', 9600, bytes([]), serial: false);
    expect(await unreachable.send(bytes([1])), isFalse);
    await unreachable.close(bytes([0x0C]));
  });

  test('something that is not a COM port refuses the settings', () async {
    final (name, h) = pipe();
    final link = IsolateDisplayLink(name, 9600, bytes([]));
    expect(await link.send(bytes([1])), isFalse);
    await link.close();
    CloseHandle(h);
  });

  test('start-up bytes go once, then each frame; close releases the port', () async {
    final (name, h) = pipe();
    final link = IsolateDisplayLink(name, 9600, bytes([0x0C, 0x1B, 0x40]), serial: false);
    expect(await link.send(bytes([1, 2])), isTrue);
    expect(await link.send(bytes([3])), isTrue);
    expect(read(h), [0x0C, 0x1B, 0x40, 1, 2, 3]);
    await link.close();
    // The server end reads "broken pipe" only once the client handle is closed.
    using((a) {
      final buffer = a<Uint8>(1), got = a<Uint32>();
      final r = ReadFile(h, buffer, 1, got, null);
      expect((r.value, r.error), (false, ERROR_BROKEN_PIPE));
    });
    CloseHandle(h);
  });

  test('a display that takes no data fails in time while the till keeps working', () async {
    final (name, h) = pipe();
    final link = IsolateDisplayLink(name, 9600, bytes([]), serial: false);
    var ticks = 0;
    var slowest = Duration.zero;
    final watch = Stopwatch()..start();
    bool? answer;
    // Far more than the pipe holds, and nobody reads it.
    final sending = link.send(Uint8List(1 << 20)).then((ok) => answer = ok);
    while (answer == null && watch.elapsed < const Duration(seconds: 10)) {
      final before = watch.elapsed;
      List.generate(20000, (i) => '$i'); // allocate, so the garbage collector runs too
      await Future<void>.delayed(const Duration(milliseconds: 5));
      final took = watch.elapsed - before;
      if (took > slowest) slowest = took;
      ticks++;
    }
    await sending;
    expect(answer, isFalse);
    expect(watch.elapsed, greaterThan(const Duration(milliseconds: 900)));
    expect(watch.elapsed, lessThan(const Duration(seconds: 5)));
    expect(ticks, greaterThan(20));
    expect(slowest, lessThan(const Duration(milliseconds: 700)), reason: 'this isolate never waited');
    await link.close();
    CloseHandle(h);
  });

  test('a display that goes away mid-sale fails, then works once it is back', () async {
    final (name, h) = pipe();
    final link = IsolateDisplayLink(name, 9600, bytes([0x0C]), serial: false);
    expect(await link.send(bytes([1])), isTrue);
    read(h);
    CloseHandle(h);
    expect(await link.send(bytes([2])), isFalse);
    final back = using((a) => CreateNamedPipe(
        name.toPcwstr(allocator: a), PIPE_ACCESS_INBOUND, PIPE_TYPE_BYTE, 1, 4096, 4096, 0, null));
    expect(await link.send(bytes([3])), isTrue);
    expect(read(back), [0x0C, 3], reason: 'set up again after the gap');
    await link.close();
    CloseHandle(back);
  });

  test('close never waits on a port that was never used', () async {
    await openLink('COM250', 9600, bytes([])).close();
  });

  test('listing ports opens none and gives COM names in order', () {
    final ports = const DisplayPlatform().ports();
    final numbers = [for (final p in ports) int.parse(p.substring(3))];
    expect(numbers, [...numbers]..sort());
  });
}

final pid2 = DateTime.now().microsecondsSinceEpoch;
