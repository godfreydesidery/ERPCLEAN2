import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../models/rewards.dart';

/// Customer points and gift vouchers (ERP ADR-0086, second part). Selling a
/// voucher goes through `sendMoneyEntry`, like other money outside a sale.
class RewardsService {
  RewardsService(this._api);
  final ApiClient _api;

  static const vouchersPath = '/pos/vouchers';

  /// What the company offers, with [customerId]'s points. Null from a server
  /// without points and vouchers.
  Future<Rewards?> rewards(String companyId, {String? customerId}) async {
    try {
      return Rewards.fromJson(asMap(await _api.get('/pos/rewards',
          query: {'companyId': companyId, 'customerId': ?customerId})));
    } on ApiException catch (e) {
      if (e.isNotFound || e.isForbidden || e.statusCode == 405) return null;
      rethrow;
    }
  }

  Future<VoucherCheck> checkVoucher(String code) async =>
      VoucherCheck.fromJson(asMap(await _api.post('$vouchersPath/check', body: {'code': code})));
}
