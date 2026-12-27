import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../models/offers.dart';

/// Offers at the till (ERP ADR-0086).
class OfferService {
  OfferService(this._api);
  final ApiClient _api;

  /// Whether the company uses offers, with those the till may apply offline.
  /// Null from a server without offers.
  Future<TillOffers?> offers(String companyId) => _unlessOlder(() async => TillOffers.fromJson(
      asMap(await _api.get('/pos/offers', query: {'companyId': companyId}))));

  /// What [basket] costs. Records nothing. Null from a server without offers.
  Future<BasketQuote?> quote(Map<String, dynamic> basket) => _unlessOlder(() async =>
      BasketQuote.fromJson(asMap(await _api.post('/pos/sales/quote', body: basket)),
          receivedAt: DateTime.now()));

  static Future<T?> _unlessOlder<T>(Future<T> Function() ask) async {
    try {
      return await ask();
    } on ApiException catch (e) {
      if (e.isNotFound || e.statusCode == 405) return null;
      rethrow;
    }
  }
}
