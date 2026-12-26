import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../models/pharmacy.dart';
import '../offline/offline_controller.dart';
import '../offline/offline_providers.dart';
import 'app_controller.dart';
import 'providers.dart';

/// The company's prescription rule: from the server while online, from the
/// saved catalogue without internet. Null when the server has no such rule, or
/// it cannot be read — the server then decides at payment.
class PharmacyPolicyReader {
  PharmacyPolicyReader(this._ref);
  final Ref _ref;

  static const Duration ttl = Duration(minutes: 5);

  PharmacyPolicy? _last;
  String? _company;
  DateTime? _at;

  /// Asks again at the next [read]; called when the server refused a sale this
  /// till thought was fine.
  void forget() => _at = null;

  Future<PharmacyPolicy?> read() async {
    final company = _ref.read(appControllerProvider).context?.companyId;
    if (company == null) return null;
    final saved = _ref.read(offlineCatalogProvider).snapshot;
    final savedPolicy = saved.companyId == company ? saved.pharmacyPolicy : null;
    if (_ref.read(offlineControllerProvider).offline) return savedPolicy;
    if (_company != company) {
      _company = company;
      _last = null;
      _at = null;
    }
    final at = _at;
    if (at != null && DateTime.now().difference(at) < ttl) return _last;
    try {
      _last = await _ref
          .read(pharmacyServiceProvider)
          .policy(company)
          .timeout(const Duration(seconds: 8));
      _at = DateTime.now();
    } catch (_) {
      return _last ?? savedPolicy;
    }
    return _last;
  }
}

final pharmacyPolicyProvider =
    Provider<PharmacyPolicyReader>((ref) => PharmacyPolicyReader(ref));
