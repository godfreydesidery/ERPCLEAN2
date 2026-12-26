import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../models/restaurant_extras.dart';
import '../offline/offline_controller.dart';
import 'app_controller.dart';
import 'providers.dart';

/// Today's sold-out list of the branch (ERP ADR-0085 A-1), for the badges on
/// the menu and the product lists. [supported] is false until the ERP has
/// answered once, and stays false on a server without the list.
class SoldOutState {
  const SoldOutState({this.supported = false, this.byProductUid = const {}});
  final bool supported;
  final Map<String, SoldOutMark> byProductUid;

  List<SoldOutMark> get marks => byProductUid.values.toList()
    ..sort((a, b) => a.productName.toLowerCase().compareTo(b.productName.toLowerCase()));

  /// The mark on a product, or null when it is not on the list.
  SoldOutMark? of(String? productUid) => byProductUid[productUid];
}

/// Keeps the list. There is no timer here: the registers ask while they are on
/// screen (the restaurant floor with its own 20-second refresh, the others once
/// a minute), and after an item was refused.
class SoldOutController extends Notifier<SoldOutState> {
  bool _asking = false;

  /// The branch the ERP said "no such list" (or "not you") for; not asked again.
  String? _offFor;
  String? _filledFor;

  @override
  SoldOutState build() => const SoldOutState();

  /// The branch and the person: another branch has another list, and another
  /// sign-in may hold other permissions.
  String get _branch => '${ref.read(apiClientProvider).branchUidOverride}'
      '|${ref.read(appControllerProvider).me?.uid}';

  /// Reads the list. A failure keeps the last one: a weak line must not make a
  /// sold-out dish look available.
  Future<void> refresh() async {
    final branch = _branch;
    if (branch != _filledFor && state.byProductUid.isNotEmpty) state = const SoldOutState();
    if (_asking || _offFor == branch) return;
    // Without internet only the main till counts what is left, on its own.
    final line = ref.read(offlineControllerProvider);
    if (line.offline && !line.restaurantOffline) return;
    _asking = true;
    try {
      final marks = await ref.read(restaurantServiceProvider).listSoldOut();
      if (_branch != branch) return;
      if (marks == null) {
        _offFor = branch;
        state = const SoldOutState();
        return;
      }
      _filledFor = branch;
      state = SoldOutState(
          supported: true, byProductUid: {for (final m in marks) m.productUid: m});
    } catch (_) {
      // Asked again on the next round.
    } finally {
      _asking = false;
    }
  }

  /// Marks a product: 0 = sold out, N = only N left, null = available again.
  Future<void> mark(String productUid, double? limitQty) async {
    final svc = ref.read(restaurantServiceProvider);
    if (limitQty == null) {
      await svc.clearSoldOut(productUid);
    } else {
      await svc.markSoldOut(productUid, limitQty);
    }
    await refresh();
  }
}

final soldOutProvider =
    NotifierProvider<SoldOutController, SoldOutState>(SoldOutController.new);
