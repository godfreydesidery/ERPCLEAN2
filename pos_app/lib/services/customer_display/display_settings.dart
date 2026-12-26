import 'package:shared_preferences/shared_preferences.dart';

/// What kind of customer display is connected, and so which commands it is sent.
enum DisplayKind {
  /// LED digits only — no letters at all ("LED8" command set).
  numbers,

  /// Two lines of 20 characters, CD5220 command set.
  textCd5220,

  /// Two lines of 20 characters, ESC/POS customer-display command set.
  textEscPos,

  /// Two lines of 20 characters, no commands beyond "clear".
  textPlain;

  bool get isText => this != numbers;

  /// The speed displays of this kind usually leave the factory with.
  int get usualBaud => isText ? 9600 : 2400;

  static DisplayKind parse(String? s) =>
      values.firstWhere((v) => v.name == s, orElse: () => numbers);
}

/// Speeds offered in Setup.
const List<int> kDisplayBauds = [1200, 2400, 4800, 9600, 19200, 38400, 57600, 115200];

/// The customer display of THIS till (POS-G37, ERP ADR-0081). Kept on the
/// device with the printer settings; a till set up before this existed has none
/// of the keys and reads as "off".
class DisplaySettings {
  const DisplaySettings({
    this.enabled = false,
    this.port = '',
    this.kind = DisplayKind.numbers,
    this.baud = 2400,
    this.lights = true,
    this.idleText = '',
  });

  final bool enabled;

  /// `COM3`. Empty = not chosen yet, which is the same as off.
  final String port;
  final DisplayKind kind;
  final int baud;

  /// Numbers only: also drive the TOTAL / CHANGE indicator lights.
  final bool lights;

  /// Text displays: shown between sales. Empty = the shop's name.
  final String idleText;

  bool get active => enabled && port.isNotEmpty;

  DisplaySettings copyWith({
    bool? enabled,
    String? port,
    DisplayKind? kind,
    int? baud,
    bool? lights,
    String? idleText,
  }) =>
      DisplaySettings(
        enabled: enabled ?? this.enabled,
        port: port ?? this.port,
        kind: kind ?? this.kind,
        baud: baud ?? this.baud,
        lights: lights ?? this.lights,
        idleText: idleText ?? this.idleText,
      );

  static const _kEnabled = 'cfg.display.enabled';
  static const _kPort = 'cfg.display.port';
  static const _kKind = 'cfg.display.kind';
  static const _kBaud = 'cfg.display.baud';
  static const _kLights = 'cfg.display.lights';
  static const _kIdle = 'cfg.display.idleText';

  static DisplaySettings fromPrefs(SharedPreferences prefs) {
    final kind = DisplayKind.parse(prefs.getString(_kKind));
    final baud = prefs.getInt(_kBaud);
    return DisplaySettings(
      enabled: prefs.getBool(_kEnabled) ?? false,
      port: prefs.getString(_kPort) ?? '',
      kind: kind,
      baud: kDisplayBauds.contains(baud) ? baud! : kind.usualBaud,
      lights: prefs.getBool(_kLights) ?? true,
      idleText: prefs.getString(_kIdle) ?? '',
    );
  }

  Future<void> save(SharedPreferences prefs) async {
    await prefs.setBool(_kEnabled, enabled);
    await prefs.setString(_kPort, port);
    await prefs.setString(_kKind, kind.name);
    await prefs.setInt(_kBaud, baud);
    await prefs.setBool(_kLights, lights);
    await prefs.setString(_kIdle, idleText.trim());
  }

  @override
  bool operator ==(Object other) =>
      other is DisplaySettings &&
      other.enabled == enabled &&
      other.port == port &&
      other.kind == kind &&
      other.baud == baud &&
      other.lights == lights &&
      other.idleText == idleText;

  @override
  int get hashCode => Object.hash(enabled, port, kind, baud, lights, idleText);
}
