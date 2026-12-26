// Web fallback: no serial ports, no dart:ffi.
import 'dart:typed_data';

import 'display_link.dart' show DisplayLink;

bool displaySupported() => false;

List<String> listComPorts() => const [];

DisplayLink openLink(String port, int baud, Uint8List init) =>
    throw UnsupportedError('Customer displays need the Windows app.');
