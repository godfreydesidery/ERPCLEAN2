// The customer display's COM port, through win32. Compiled wherever there is
// dart:io; everything guards on Platform.isWindows.
import 'dart:async';
import 'dart:ffi';
import 'dart:io' show Platform;
import 'dart:isolate';
import 'dart:typed_data';

import 'package:ffi/ffi.dart';
import 'package:win32/win32.dart';

import 'display_link.dart' show DisplayLink;

bool displaySupported() => Platform.isWindows;

/// Reads the names Windows has given its serial ports, USB adapters included.
List<String> listComPorts() {
  if (!Platform.isWindows) return const [];
  try {
    return using((arena) {
      const chars = 1 << 16;
      final buffer = arena<Uint16>(chars);
      final got = QueryDosDevice(null, PWSTR(buffer.cast()), chars).value;
      final names = String.fromCharCodes(buffer.asTypedList(got)).split('\x00');
      final ports = [for (final n in names) if (RegExp(r'^COM\d+$').hasMatch(n)) n];
      return ports..sort((a, b) => int.parse(a.substring(3)).compareTo(int.parse(b.substring(3))));
    });
  } catch (_) {
    return const [];
  }
}

DisplayLink openLink(String port, int baud, Uint8List init) =>
    IsolateDisplayLink(r'\\.\' + port, baud, init);

/// Runs a [SerialPort] on an isolate of its own. A driver that hangs in open,
/// write or close holds up that isolate only.
class IsolateDisplayLink implements DisplayLink {
  /// [serial] false skips the COM settings — for a named pipe in the tests.
  IsolateDisplayLink(this._path, this._baud, this._init, {bool serial = true})
      : _serial = serial;

  final String _path;
  final int _baud;
  final Uint8List _init;
  final bool _serial;

  Future<SendPort?>? _worker;
  final _events = ReceivePort();
  final _started = Completer<SendPort?>();
  final _ended = Completer<void>();
  Completer<bool>? _answer;
  bool _closed = false;

  Future<SendPort?> _spawn() async {
    _events.listen((m) {
      if (m is SendPort) {
        _started.complete(m);
      } else if (m is bool) {
        _finish(m);
      } else {
        // null: the worker ended (closed, or died of an error).
        if (!_started.isCompleted) _started.complete(null);
        _finish(false);
        _ended.complete();
        _events.close();
      }
    });
    try {
      await Isolate.spawn(_work, (_events.sendPort, _path, _baud, _init, _serial),
          onExit: _events.sendPort, errorsAreFatal: true, debugName: 'customer display');
    } catch (_) {
      if (!_started.isCompleted) _started.complete(null);
      _events.close();
    }
    return _started.future;
  }

  void _finish(bool ok) {
    final a = _answer;
    _answer = null;
    if (a != null && !a.isCompleted) a.complete(ok);
  }

  @override
  Future<bool> send(Uint8List frame) async {
    if (_closed) return false;
    final worker = await (_worker ??= _spawn());
    if (worker == null || _closed) return false;
    final answer = _answer = Completer<bool>();
    worker.send(frame);
    return answer.future;
  }

  @override
  Future<void> close([Uint8List? last]) async {
    if (_closed) return;
    _closed = true;
    final starting = _worker;
    if (starting == null) {
      _events.close();
      return;
    }
    final worker = await starting;
    if (worker == null) return;
    worker.send((last: last));
    await _ended.future;
  }

  static void _work((SendPort, String, int, Uint8List, bool) args) {
    final (reply, path, baud, init, serial) = args;
    final inbox = ReceivePort();
    SerialPort? port;
    inbox.listen((m) {
      if (m is ({Uint8List? last})) {
        final last = m.last;
        try {
          // Never opens a port only to clear it.
          if (last != null) port?.write(last);
        } catch (_) {/* the port is being given up anyway */}
        port?.close();
        inbox.close(); // ends the isolate; its onExit is the answer
        return;
      }
      var ok = false;
      try {
        if (port == null) {
          final p = SerialPort.open(path, baud, serial: serial);
          if (p != null) {
            port = p;
            ok = p.write(init);
          }
        } else {
          ok = true;
        }
        ok = ok && port!.write(m as Uint8List);
      } catch (_) {
        ok = false;
      }
      if (!ok) {
        port?.close();
        port = null;
      }
      reply.send(ok);
    });
    reply.send(inbox.sendPort);
  }
}

/// A port opened for writing, with a limit on every write.
class SerialPort {
  SerialPort._(this._handle);

  final HANDLE _handle;

  static const int writeTimeoutMs = 1000;

  /// Null when the port is missing, in use, or refuses the settings.
  static SerialPort? open(String path, int baud, {bool serial = true}) => using((arena) {
        final opened = CreateFile(
            path.toPcwstr(allocator: arena),
            GENERIC_WRITE | (serial ? GENERIC_READ : 0),
            const FILE_SHARE_MODE(0),
            null,
            OPEN_EXISTING,
            FILE_FLAG_OVERLAPPED,
            null);
        final handle = opened.value;
        if (handle == INVALID_HANDLE_VALUE) return null;
        if (serial && !_configure(handle, baud, arena)) {
          CloseHandle(handle);
          return null;
        }
        return SerialPort._(handle);
      });

  /// 8 data bits, no parity, 1 stop bit, no handshake: a display that is off or
  /// unplugged must not hold the line. DTR and RTS stay on — some displays draw
  /// power from them or wait for them.
  static bool _configure(HANDLE handle, int baud, Arena arena) {
    final dcb = arena<DCB>();
    dcb.ref.DCBlength = sizeOf<DCB>();
    if (!GetCommState(handle, dcb).value) return false;
    dcb.ref
      ..BaudRate = baud
      ..ByteSize = 8
      ..Parity = NOPARITY
      ..StopBits = ONESTOPBIT
      ..fBinary = 1
      ..fParity = 0
      ..fOutxCtsFlow = 0
      ..fOutxDsrFlow = 0
      ..fDsrSensitivity = 0
      ..fOutX = 0
      ..fInX = 0
      ..fDtrControl = 1
      ..fRtsControl = 1
      ..fAbortOnError = 0;
    if (!SetCommState(handle, dcb).value) return false;
    final timeouts = arena<COMMTIMEOUTS>();
    timeouts.ref.WriteTotalTimeoutConstant = writeTimeoutMs;
    return SetCommTimeouts(handle, timeouts).value;
  }

  /// True when every byte went out in time. The write is overlapped, so one the
  /// driver does not finish is cancelled rather than waited for.
  bool write(Uint8List bytes) => using((arena) {
        final data = arena<Uint8>(bytes.length);
        data.asTypedList(bytes.length).setAll(0, bytes);
        final event = CreateEvent(null, true, false, null).value;
        final io = arena<OVERLAPPED>();
        io.ref.hEvent = event;
        final written = arena<Uint32>();
        try {
          final started = WriteFile(_handle, data, bytes.length, null, io);
          if (!started.value) {
            if (started.error != ERROR_IO_PENDING) return false;
            if (WaitForSingleObject(event, writeTimeoutMs).value != WAIT_OBJECT_0) {
              CancelIoEx(_handle, io);
            }
          }
          // Waits for the cancel to land: the buffers must outlive the write.
          final done = GetOverlappedResult(_handle, io, written, true);
          return done.value && written.value == bytes.length;
        } finally {
          CloseHandle(event);
        }
      });

  void close() => CloseHandle(_handle);
}
