import 'dart:math' as math;

import '../core/json.dart';

/// The company's points and vouchers, with one customer's points
/// (ERP ADR-0086, `GET /pos/rewards`).
class Rewards {
  const Rewards({
    this.pointsEnabled = false,
    this.vouchersEnabled = false,
    this.refundToVoucher = false,
    this.spendPerPoint = 0,
    this.pointValue = 0,
    this.minPointsToUse = 0,
    this.points = 0,
    this.pointsValue = 0,
  });

  final bool pointsEnabled;
  final bool vouchersEnabled;

  /// The company lets a refund be given as a voucher.
  final bool refundToVoucher;

  /// How much money earns one point.
  final double spendPerPoint;

  /// What one point is worth.
  final double pointValue;
  final double minPointsToUse;
  final double points;
  final double pointsValue;

  bool get any => pointsEnabled || vouchersEnabled;

  bool get canUsePoints =>
      pointsEnabled && pointValue > 0 && points >= 1 && points >= minPointsToUse;

  /// The most points that may go towards [due]: whole points, never more than
  /// the customer has or the money still to pay.
  int pointsFor(double due) => !canUsePoints
      ? 0
      : math.max(0, math.min(points.floor(), ((due + 1e-6) / pointValue).floor()));

  factory Rewards.fromJson(Map<String, dynamic> j) => Rewards(
        pointsEnabled: asBool(j['pointsEnabled']),
        vouchersEnabled: asBool(j['vouchersEnabled']),
        refundToVoucher: asBool(j['refundToVoucher']),
        spendPerPoint: asNumOr(j['spendPerPoint']),
        pointValue: asNumOr(j['pointValue']),
        minPointsToUse: asNumOr(j['minPointsToUse']),
        points: asNumOr(j['points']),
        pointsValue: asNumOr(j['pointsValue']),
      );
}

/// What a voucher still holds (`POST /pos/vouchers/check`).
class VoucherCheck {
  const VoucherCheck({
    required this.last4,
    required this.balance,
    required this.currency,
    required this.status,
    this.expiresOn,
  });

  final String last4;
  final double balance;
  final String currency;

  /// `ACTIVE`, `EXPIRED` or `CANCELLED`.
  final String status;
  final String? expiresOn;

  bool get usable => status == 'ACTIVE' && balance > 0;

  factory VoucherCheck.fromJson(Map<String, dynamic> j) => VoucherCheck(
        last4: asStrOr(j['last4']),
        balance: asNumOr(j['balance']),
        currency: asStrOr(j['currency']),
        status: asStrOr(j['status'], 'ACTIVE'),
        expiresOn: asStr(j['expiresOn']),
      );
}

/// A voucher just sold, or given for a refund. The only time its [code] is
/// known: it is shown and printed, never kept on the till.
class NewVoucher {
  const NewVoucher({
    required this.code,
    required this.amount,
    required this.currency,
    this.expiresOn,
  });

  final String code;
  final double amount;
  final String currency;
  final String? expiresOn;

  factory NewVoucher.fromJson(Map<String, dynamic> j) => NewVoucher(
        code: asStrOr(j['code']),
        amount: asNumOr(j['amount']),
        currency: asStrOr(j['currency']),
        expiresOn: asStr(j['expiresOn']),
      );
}

/// Refusals over a voucher or points: that part of the payment is taken off.
bool isVoucherRefusal(String? code) =>
    code != null && (code.startsWith('VOUCHER_') || code == 'VOUCHERS_NOT_ENABLED');

bool isPointsRefusal(String? code) =>
    code != null && (code.startsWith('POINTS_') || code == 'NOT_ENOUGH_POINTS');

const String _voucherLeftOut = 'voucherLeftOut';

/// [body] as it may be kept on the till: a voucher is as good as cash, so its
/// code never reaches the disk. A mark is left, so a replay can ask for it.
Map<String, dynamic> withoutVoucherCodes(Map<String, dynamic> body) =>
    _onTenders(body, (t) => t.containsKey('voucherCode')
        ? {
            for (final e in t.entries)
              if (e.key != 'voucherCode') e.key: e.value,
            _voucherLeftOut: true,
          }
        : t);

/// How many vouchers of [body] have lost their code on the disk.
int vouchersLeftOut(Map<String, dynamic> body) {
  var n = 0;
  _onTenders(body, (t) {
    if (t[_voucherLeftOut] == true) n++;
    return t;
  });
  return n;
}

/// [body] with the codes keyed in again, in the order of the payments.
Map<String, dynamic> withVoucherCodes(Map<String, dynamic> body, List<String> codes) {
  var i = 0;
  return _onTenders(body, (t) => t[_voucherLeftOut] == true && i < codes.length
      ? {
          for (final e in t.entries)
            if (e.key != _voucherLeftOut) e.key: e.value,
          'voucherCode': codes[i++],
        }
      : t);
}

Map<String, dynamic> _onTenders(
    Map<String, dynamic> body, Map<String, dynamic> Function(Map<String, dynamic>) change) {
  final tenders = body['tenders'];
  if (tenders is! List) return body;
  return {
    ...body,
    'tenders': [for (final t in tenders) change((t as Map).cast<String, dynamic>())],
  };
}
