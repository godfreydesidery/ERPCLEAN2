import 'dart:convert';

import 'package:flutter/foundation.dart';

import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import 'blob_store.dart';
import 'secret_cipher.dart';

/// The restaurant floor as the server last sent it (ERP ADR-0085 D-1). The rows
/// are the server's own JSON, so the screens read them exactly as they read an
/// online answer.
class FloorSnapshot {
  const FloorSnapshot({
    this.branchUid = '',
    this.savedAt,
    this.tables = const [],
    this.orders = const [],
    this.stations = const [],
    this.routes = const [],
    this.groups = const [],
    this.links = const [],
    this.soldOut = const [],
    this.settings,
  });

  final String branchUid;
  final DateTime? savedAt;
  final List<Map<String, dynamic>> tables;

  /// Every live order of the branch, with its lines.
  final List<Map<String, dynamic>> orders;
  final List<Map<String, dynamic>> stations;
  final List<Map<String, dynamic>> routes;
  final List<Map<String, dynamic>> groups;
  final List<Map<String, dynamic>> links;
  final List<Map<String, dynamic>> soldOut;
  final Map<String, dynamic>? settings;

  FloorSnapshot copyWith({List<Map<String, dynamic>>? orders}) => FloorSnapshot(
        branchUid: branchUid,
        savedAt: savedAt,
        tables: tables,
        orders: orders ?? this.orders,
        stations: stations,
        routes: routes,
        groups: groups,
        links: links,
        soldOut: soldOut,
        settings: settings,
      );

  Map<String, dynamic> toJson() => {
        'v': 1,
        'branchUid': branchUid,
        'savedAt': savedAt?.toUtc().toIso8601String(),
        'tables': tables,
        'orders': orders,
        'stations': stations,
        'routes': routes,
        'groups': groups,
        'links': links,
        'soldOut': soldOut,
        'settings': settings,
      };

  factory FloorSnapshot.fromJson(Map<String, dynamic> j) => FloorSnapshot(
        branchUid: asStrOr(j['branchUid']),
        savedAt: asDate(j['savedAt'])?.toUtc(),
        tables: _rows(j['tables']),
        orders: _rows(j['orders']),
        stations: _rows(j['stations']),
        routes: _rows(j['routes']),
        groups: _rows(j['groups']),
        links: _rows(j['links']),
        soldOut: _rows(j['soldOut']),
        settings: j['settings'] is Map ? asMap(j['settings']) : null,
      );

  static List<Map<String, dynamic>> _rows(dynamic v) => asList(v, (m) => m);
}

/// Keeps the floor on the device for the main till, sealed with the device key
/// store like the queue: it holds guests' names and what they ordered.
///
/// It is only a cache. When it cannot be written the till still works from
/// memory, and one that cannot be opened starts empty.
class RestaurantFloorCache {
  RestaurantFloorCache(this._store, this._cipher);

  final BlobStore _store;
  final SecretCipher _cipher;

  static const _key = 'floor';

  /// The saved time alone is rewritten at most this often.
  static const _touchEvery = Duration(minutes: 5);

  FloorSnapshot _snap = const FloorSnapshot();
  bool _loaded = false;
  bool _reading = false;
  Future<void> _tail = Future.value();
  String? _written;
  DateTime? _writtenAt;

  /// Orders the server answered with while a read of the floor was under way:
  /// that read may be older than they are.
  Map<String, Map<String, dynamic>?>? _since;

  FloorSnapshot get snapshot => _snap;

  Future<void> load() async {
    if (_loaded) return;
    _loaded = true;
    try {
      final raw = await _store.read(_key);
      if (raw == null || raw.isEmpty) return;
      final plain = await _cipher.open(raw);
      final saved = FloorSnapshot.fromJson(asMap(jsonDecode(utf8.decode(plain))));
      // An online answer that came first is newer.
      if (_snap.savedAt == null) _snap = saved;
    } catch (e) {
      debugPrint('POS saved floor could not be opened: $e');
    }
  }

  /// Reads the whole floor from the server and keeps it. The tables and the
  /// orders are what matters: without them the last floor stays as it was. Any
  /// other list that fails keeps its last rows, and one this server does not
  /// have (or this user may not see) is empty.
  Future<bool> refresh(ApiClient api, {required String branchUid, DateTime? now}) async {
    if (_reading) return false;
    _reading = true;
    final since = _since = {};
    final old = _snap.branchUid == branchUid ? _snap : const FloorSnapshot();
    Future<List<Map<String, dynamic>>> rows(String path, List<Map<String, dynamic>> last) async {
      try {
        return FloorSnapshot._rows(await api.get('/restaurant/$path'));
      } on ApiException catch (e) {
        return e.isNotFound || e.isForbidden ? const [] : last;
      }
    }

    Future<Map<String, dynamic>?> settings() async {
      try {
        final data = await api.get('/restaurant/settings');
        return data is Map ? asMap(data) : null;
      } on ApiException catch (e) {
        return e.isNotFound || e.isForbidden ? null : old.settings;
      }
    }

    try {
      final must = await Future.wait([
        api.get('/restaurant/tables'),
        api.get('/restaurant/orders'),
      ]);
      final lists = await Future.wait([
        rows('prep-stations', old.stations),
        rows('category-routes', old.routes),
        rows('modifier-groups', old.groups),
        rows('modifier-links', old.links),
        rows('sold-out', old.soldOut),
      ]);
      final charges = await settings();
      final next = FloorSnapshot(
        branchUid: branchUid,
        savedAt: (now ?? DateTime.now()).toUtc(),
        tables: FloorSnapshot._rows(must[0]),
        orders: _merge(FloorSnapshot._rows(must[1]), since),
        stations: lists[0],
        routes: lists[1],
        groups: lists[2],
        links: lists[3],
        soldOut: lists[4],
        settings: charges,
      );
      await _keep(next);
      return true;
    } on ApiException catch (_) {
      return false; // the line is weak: the next round tries again
    } finally {
      _since = null;
      _reading = false;
    }
  }

  static List<Map<String, dynamic>> _merge(
          List<Map<String, dynamic>> orders, Map<String, Map<String, dynamic>?> newer) =>
      [
        for (final o in orders)
          if (!newer.containsKey(asStr(o['uid']))) o,
        for (final o in newer.values) ?o,
      ];

  /// Keeps [order] as the server just answered it, between two reads of the
  /// floor. A paid or cancelled one leaves.
  Future<void> noteOrder(Map<String, dynamic> order, {required String branchUid}) async {
    final uid = asStr(order['uid']) ?? '';
    if (uid.isEmpty || _snap.branchUid != branchUid) return;
    final live = const {'OPEN', 'BILLED'}.contains(asStr(order['status']));
    _since?[uid] = live ? order : null;
    await _keep(_snap.copyWith(orders: _merge(_snap.orders, {uid: live ? order : null})));
  }

  Future<void> _keep(FloorSnapshot next) {
    _snap = next;
    return _tail = _tail.then((_) async {
      try {
        final body = jsonEncode({...next.toJson(), 'savedAt': null});
        final at = next.savedAt;
        final last = _writtenAt;
        if (body == _written &&
            at != null &&
            last != null &&
            at.difference(last) < _touchEvery &&
            at.toLocal().day == last.toLocal().day) {
          return;
        }
        final sealed =
            await _cipher.seal(Uint8List.fromList(utf8.encode(jsonEncode(next.toJson()))));
        await _store.write(_key, sealed);
        _written = body;
        _writtenAt = at;
      } catch (e) {
        debugPrint('POS floor could not be saved: $e');
      }
    });
  }
}
