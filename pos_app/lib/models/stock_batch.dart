import 'dart:math' as math;

import 'package:intl/intl.dart';

import '../core/json.dart';

/// A batch date as the till shows and prints it (31-12-2026); null when unset.
String? batchDate(String? iso) {
  final d = DateTime.tryParse(iso ?? '');
  return d == null ? null : DateFormat('dd-MM-yyyy').format(d);
}

/// One batch of a product at this branch (ERP ADR-0083). [qty] is in base units.
class StockBatch {
  const StockBatch({
    required this.lotNumber,
    this.expiryDate,
    this.qty = 0,
    this.expired = false,
    this.nearExpiry = false,
  });

  final String lotNumber;

  /// `yyyy-MM-dd`, null for a batch with no expiry date.
  final String? expiryDate;
  final double qty;
  final bool expired;
  final bool nearExpiry;

  factory StockBatch.fromJson(Map<String, dynamic> j) => StockBatch(
        lotNumber: asStrOr(j['lotNumber']),
        expiryDate: asStr(j['expiryDate']),
        qty: asNumOr(j['qty']),
        expired: asBool(j['expired']),
        nearExpiry: asBool(j['nearExpiry']),
      );

  /// Kept with a held basket; the quantity and marks are read again.
  Map<String, dynamic> toJson() => {'lotNumber': lotNumber, 'expiryDate': expiryDate};
}

/// `GET /stock-batches/choices`: the batches of a product in the order the
/// server would use them.
class BatchChoices {
  const BatchChoices({
    this.allowChoice = false,
    this.blocksExpired = false,
    this.batches = const [],
    this.unbatchedQty = 0,
  });

  /// Whether this company lets the cashier pick a batch.
  final bool allowChoice;

  /// Expired stock may not be sold at all, not even with a manager.
  final bool blocksExpired;
  final List<StockBatch> batches;
  final double unbatchedQty;

  factory BatchChoices.fromJson(Map<String, dynamic> j) => BatchChoices(
        allowChoice: asBool(j['allowChoice']),
        blocksExpired: asStr(j['expiredAction']) == 'BLOCK',
        batches: [
          for (final b in asList(j['batches'], StockBatch.fromJson))
            if (b.lotNumber.isNotEmpty) b
        ],
        unbatchedQty: asNumOr(j['unbatchedQty']),
      );

  StockBatch? find(String lotNumber) {
    for (final b in batches) {
      if (b.lotNumber == lotNumber) return b;
    }
    return null;
  }

  /// Base units that can be sold without touching an expired batch.
  double get inDateQty =>
      math.max(0.0, unbatchedQty) +
      batches.where((b) => !b.expired).fold(0.0, (s, b) => s + b.qty);

  /// The batches [qty] base units would come from: in date first, then stock
  /// with no batch, expired last.
  List<StockBatch> automatic(double qty) {
    final out = <StockBatch>[];
    var left = qty;
    for (final expired in [false, true]) {
      for (final b in batches) {
        if (left <= 0.000001) return out;
        if (b.expired != expired || b.qty <= 0) continue;
        out.add(b);
        left -= b.qty;
      }
      if (!expired) left -= math.max(0.0, unbatchedQty);
    }
    return out;
  }
}

/// A batch a finalised sale line took, as printed on the receipt.
class SoldBatch {
  const SoldBatch({required this.lotNumber, this.expiryDate, this.quantity = 0});

  /// Null for stock with no batch.
  final String? lotNumber;
  final String? expiryDate;
  final double quantity;

  factory SoldBatch.fromJson(Map<String, dynamic> j) => SoldBatch(
        lotNumber: asStr(j['lotNumber']),
        expiryDate: asStr(j['expiryDate']),
        quantity: asNumOr(j['quantity']),
      );

  Map<String, dynamic> toJson() =>
      {'lotNumber': lotNumber, 'expiryDate': expiryDate, 'quantity': quantity};
}
