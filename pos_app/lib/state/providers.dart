import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/api/api_client.dart';
import '../core/api/token_manager.dart';
import '../core/config/app_config.dart';
import '../core/storage/secure_store.dart';
import '../l10n/l10n.dart';
import '../offline/offline_catalog_service.dart';
import '../offline/offline_controller.dart';
import '../offline/offline_providers.dart';
import '../offline/offline_restaurant.dart';
import '../offline/offline_restaurant_service.dart';
import '../services/auth_service.dart';
import '../services/catalog_service.dart';
import '../services/context_service.dart';
import '../services/party_service.dart';
import '../services/offer_service.dart';
import '../services/rewards_service.dart';
import '../services/pharmacy_service.dart';
import '../services/restaurant_service.dart';
import '../services/sale_service.dart';
import '../services/session_service.dart';
import '../services/step_up_service.dart';
import '../services/till_service.dart';
import 'app_controller.dart';

/// The ERP host (scheme+host+port). Seeded at startup from persisted config;
/// the Setup screen updates it (and persists), which rebuilds the API client.
class HostController extends Notifier<String> {
  @override
  String build() => AppConfig.defaultHost;
  void set(String host) => state = host;
}

final baseHostProvider =
    NotifierProvider<HostController, String>(HostController.new);

String _apiBase(String host) {
  final h = host.endsWith('/') ? host.substring(0, host.length - 1) : host;
  return '$h/api/v1';
}

final apiBaseProvider =
    Provider<String>((ref) => _apiBase(ref.watch(baseHostProvider)));

final secureStoreProvider = Provider<SecureStore>((ref) => SecureStore());

final tokenManagerProvider = Provider<TokenManager>((ref) {
  return TokenManager(
    apiBase: ref.watch(apiBaseProvider),
    store: ref.watch(secureStoreProvider),
  );
});

final apiClientProvider = Provider<ApiClient>((ref) {
  return ApiClient(
    apiBase: ref.watch(apiBaseProvider),
    tokens: ref.watch(tokenManagerProvider),
  );
});

// ----------------------------------------------------------------- services

final authServiceProvider = Provider<AuthService>(
    (ref) => AuthService(ref.watch(apiClientProvider), ref.watch(tokenManagerProvider)));

final contextServiceProvider =
    Provider<ContextService>((ref) => ContextService(ref.watch(apiClientProvider)));

/// Catalogue reads. Offline (ERP ADR-0068) they are answered from the offline
/// cache, so the registers keep searching, scanning and pricing unchanged —
/// but only when that cache was built for the active branch (ERP ADR-0073).
final catalogServiceProvider = Provider<CatalogService>((ref) {
  final api = ref.watch(apiClientProvider);
  return OfflineAwareCatalogService(
    api,
    cache: ref.watch(offlineCatalogProvider),
    isOffline: () => ref.read(offlineControllerProvider).offline,
    // The branch the API client scopes every call to (`X-Branch-Uid`), set at
    // online and offline sign-in alike — the branch the server filtered for.
    activeBranchUid: () => api.branchUidOverride,
  );
});

final partyServiceProvider =
    Provider<PartyService>((ref) => PartyService(ref.watch(apiClientProvider)));

final tillServiceProvider =
    Provider<TillService>((ref) => TillService(ref.watch(apiClientProvider)));

final sessionServiceProvider =
    Provider<SessionService>((ref) => SessionService(ref.watch(apiClientProvider)));

final saleServiceProvider =
    Provider<SaleService>((ref) => SaleService(ref.watch(apiClientProvider)));

/// Restaurant orders (ERP ADR-0065): tables, kitchen/bar slips, bill, pay.
/// The restaurant on the main till while the server is unreachable (ERP
/// ADR-0085 D).
final offlineRestaurantProvider = Provider<OfflineRestaurantDesk>((ref) {
  OfflineController ctrl() => ref.read(offlineControllerProvider.notifier);
  return OfflineRestaurantDesk(
    queue: ref.watch(offlineQueueProvider),
    floor: ref.watch(restaurantFloorProvider),
    catalog: ref.watch(offlineCatalogProvider),
    problem: ({required money}) => ctrl().restaurantProblem(money: money),
    changed: () => ctrl().restaurantChanged(),
    clock: () => ctrl().now,
    context: () {
      final app = ref.read(appControllerProvider);
      final till = ctrl().currentTill;
      final ctx = app.context;
      if (till == null || ctx == null) {
        throw RestaurantOfflineRefusal(L10n.ui.offCtlTillNotAllowed);
      }
      return DeskContext(
        till: till,
        branchUid: ctx.branchUid,
        currency: app.currency,
        meUid: app.me?.uid ?? '',
        meName: app.me?.displayName ?? '',
        unitsByUid: app.unitsByUid,
        vatFraction: app.vatFractionFor,
        walkIn: app.defaultCustomer,
        shift: app.shift,
        periodKey: ref.read(offlineControllerProvider).periodKey,
      );
    },
  );
});

final restaurantServiceProvider = Provider<RestaurantService>((ref) {
  final api = ref.watch(apiClientProvider);
  return OfflineAwareRestaurantService(
    api,
    desk: ref.watch(offlineRestaurantProvider),
    isOffline: () => ref.read(offlineControllerProvider).restaurantOffline,
    keepsFloorFor: () {
      final s = ref.read(offlineControllerProvider);
      return s.offline || s.restaurantMain != true
          ? null
          : ref.read(appControllerProvider).context?.branchUid;
    },
    waiterName: (uid) async {
      for (final w in (await AppConfig.load()).waiters) {
        if (w.uid == uid) return w.name;
      }
      return '';
    },
  );
});

/// Manager step-up. Rides on the cashier's own token — it verifies a second
/// person's credentials without ever replacing the session.
final stepUpServiceProvider =
    Provider<StepUpService>((ref) => StepUpService(ref.watch(apiClientProvider)));

final rewardsServiceProvider =
    Provider<RewardsService>((ref) => RewardsService(ref.watch(apiClientProvider)));

final offerServiceProvider =
    Provider<OfferService>((ref) => OfferService(ref.watch(apiClientProvider)));

final pharmacyServiceProvider =
    Provider<PharmacyService>((ref) => PharmacyService(ref.watch(apiClientProvider)));
