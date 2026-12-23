// Whether this platform has an OS keystore the app keeps its secrets in.
//
// Android and iOS do (Keystore / Keychain, through flutter_secure_storage).
// The PWA has no secure store at all, and the Windows desktop build keeps
// the toolchain-free preferences file, so both stay on SharedPreferences.
export 'os_keystore_stub.dart' if (dart.library.io) 'os_keystore_io.dart';
