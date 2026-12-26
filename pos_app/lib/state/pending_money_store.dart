import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Money booked at the till outside a sale (ERP ADR-0085, a voucher ADR-0086).
enum MoneyKind { tip, tipPayout, deposit, depositRefund, depositKeep, riderSettle, voucher }

/// One money entry that was sent to the ERP and has no answer yet.
///
/// The sale path keeps its attempt in `PendingSaleStore`; this is the same idea
/// for tips, deposits and rider money. The key and the exact body are written to
/// the device BEFORE the request, so after a lost reply, or a till that was
/// closed half-way, the same entry goes again under the same key and the ERP
/// books it once.
class PendingMoney {
  const PendingMoney({
    required this.kind,
    required this.key,
    required this.path,
    required this.body,
    required this.what,
    required this.amount,
    required this.currency,
    required this.startedAt,
    this.knownUids,
  });

  final MoneyKind kind;

  /// The Idempotency-Key, made once for the entry.
  final String key;
  final String path;
  final Map<String, dynamic> body;

  /// Whose money it is, so the cashier recognises it: an order, a guest, a name.
  final String what;
  final double amount;
  final String currency;
  final DateTime startedAt;

  /// Tips only: the tips already on the order before this one was sent. A tip
  /// that is there now and was not then is this one, so it is not sent again.
  final List<String>? knownUids;

  Map<String, dynamic> toJson() => {
        'kind': kind.name,
        'key': key,
        'path': path,
        'body': body,
        'what': what,
        'amount': amount,
        'currency': currency,
        'startedAt': startedAt.toIso8601String(),
        if (knownUids != null) 'knownUids': knownUids,
      };

  static PendingMoney? fromJson(Map<String, dynamic> j) {
    final kind = MoneyKind.values.where((k) => k.name == j['kind']).firstOrNull;
    final key = j['key']?.toString() ?? '';
    final path = j['path']?.toString() ?? '';
    if (kind == null || key.isEmpty || path.isEmpty) return null;
    return PendingMoney(
      kind: kind,
      key: key,
      path: path,
      body: (j['body'] as Map?)?.cast<String, dynamic>() ?? const {},
      what: j['what']?.toString() ?? '',
      amount: (j['amount'] as num?)?.toDouble() ?? 0,
      currency: j['currency']?.toString() ?? '',
      startedAt: DateTime.tryParse(j['startedAt']?.toString() ?? '') ?? DateTime.now(),
      knownUids: (j['knownUids'] as List?)?.map((e) => e.toString()).toList(),
    );
  }
}

/// The unanswered money entries of this device. Like `PendingSaleStore`, no
/// method throws: the safety net must never stop the work it protects.
class PendingMoneyStore {
  static const _key = 'pos.pending_money';

  Future<List<PendingMoney>> read() async {
    try {
      final p = await SharedPreferences.getInstance();
      return [
        for (final raw in p.getStringList(_key) ?? const <String>[])
          ?PendingMoney.fromJson((jsonDecode(raw) as Map).cast<String, dynamic>()),
      ];
    } catch (e) {
      debugPrint('POS could not read the unanswered money entries: $e');
      return const [];
    }
  }

  /// Keeps [entry]. Must finish before the entry is sent.
  Future<void> save(PendingMoney entry) =>
      _write((all) => [...all.where((e) => e.key != entry.key), entry]);

  Future<void> remove(String key) => _write((all) => all.where((e) => e.key != key).toList());

  Future<void> _write(List<PendingMoney> Function(List<PendingMoney> all) change) async {
    try {
      final next = change(await read());
      final p = await SharedPreferences.getInstance();
      await p.setStringList(_key, [for (final e in next) jsonEncode(e.toJson())]);
    } catch (e) {
      debugPrint('POS could not keep the unanswered money entry: $e');
    }
  }
}

final pendingMoneyStoreProvider =
    Provider<PendingMoneyStore>((ref) => PendingMoneyStore());
