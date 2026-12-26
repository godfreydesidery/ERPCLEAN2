import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/catalog.dart';
import '../../models/pharmacy.dart';
import '../../offline/offline_controller.dart';
import '../../offline/offline_providers.dart';
import '../../state/app_controller.dart';
import '../../state/basket_pricer.dart';
import '../../state/cart_controller.dart';
import '../../state/price_cache.dart';
import '../../state/providers.dart';
import '../../state/stock_cache.dart';
import '../../widgets/ui.dart';

/// A quantity in base units: whole numbers without decimals.
String medicineQty(double q) => formatAmount(q, decimals: q % 1 == 0 ? 0 : 2);

/// "Needs prescription" / "Controlled"; nothing for a general medicine.
class MedicineBadge extends StatelessWidget {
  const MedicineBadge(this.medicineClass, {super.key});
  final MedicineClass medicineClass;

  @override
  Widget build(BuildContext context) {
    if (!medicineClass.restricted) return const SizedBox.shrink();
    final controlled = medicineClass == MedicineClass.controlled;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
      decoration: BoxDecoration(
        color: controlled ? AppColors.dangerSoft : AppColors.warnSoft,
        borderRadius: AppRadii.brPill,
      ),
      child: Text(
          controlled ? context.l10n.pharmClassControlled : context.l10n.pharmClassPrescription,
          style: TextStyle(
              fontSize: 10.5,
              fontWeight: FontWeight.w700,
              color: controlled ? AppColors.danger : AppColors.warn)),
    );
  }
}

/// Whether the search [hits] for [query] must be shown as a list: a medicine
/// was found by its generic name, so the first hit is a guess, not an answer
/// (ERP ADR-0087). Never auto-add then, not even a lone hit.
bool medicinesNeedChoice(List<Product> hits, String query) {
  final q = query.trim().toLowerCase();
  if (q.isEmpty) return false;
  return hits.any((p) {
    final m = p.medicine;
    if (m == null) return false;
    if ((m.genericName ?? '').toLowerCase().contains(q)) return true;
    return !p.name.toLowerCase().contains(q) && !p.code.toLowerCase().contains(q);
  });
}

/// The medicines a search found, for the dispenser to choose from. [hint] draws
/// price and stock and is drawn again when [loading] completes.
Future<Product?> showMedicineList(
  BuildContext context, {
  required String query,
  required List<Product> medicines,
  required Widget Function(Product) hint,
  required Future<void> loading,
}) =>
    showDialog<Product>(
      context: context,
      builder: (context) => _MedicineList(
        title: context.l10n.pharmChooseTitle(query),
        note: context.l10n.pharmChooseHint,
        medicines: medicines,
        hint: hint,
        loading: loading,
      ),
    );

class _MedicineList extends StatefulWidget {
  const _MedicineList(
      {required this.title,
      required this.note,
      required this.medicines,
      required this.hint,
      required this.loading});

  final String title;
  final String note;
  final List<Product> medicines;
  final Widget Function(Product) hint;
  final Future<void> loading;

  @override
  State<_MedicineList> createState() => _MedicineListState();
}

class _MedicineListState extends State<_MedicineList> {
  @override
  void initState() {
    super.initState();
    widget.loading.whenComplete(() {
      if (mounted) setState(() {});
    });
  }

  @override
  Widget build(BuildContext context) {
    return MedicineDialog(
      title: widget.title,
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.only(bottom: 8),
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
            child: Text(widget.note, style: const TextStyle(fontSize: 12.5, color: AppColors.ink3)),
          ),
          for (final p in widget.medicines)
            MedicineTile(
              key: Key('medicine-${p.uid}'),
              name: p.name,
              detail: p.medicine?.describe.isNotEmpty ?? false ? p.medicine!.describe : p.code,
              medicineClass: p.medicineClass,
              trailing: widget.hint(p),
              onTap: () => Navigator.pop(context, p),
            ),
        ],
      ),
    );
  }
}

/// The frame of the pharmacy dialogs: a title, a close button, and a body that
/// fits a phone.
class MedicineDialog extends StatelessWidget {
  const MedicineDialog(
      {super.key, required this.title, required this.child, this.actions, this.maxWidth = 560});

  final String title;
  final Widget child;
  final Widget? actions;
  final double maxWidth;

  @override
  Widget build(BuildContext context) => Dialog(
        shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
        insetPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 16),
        child: ConstrainedBox(
          constraints: BoxConstraints(maxWidth: maxWidth, maxHeight: 720),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 12, 8, 6),
                child: Row(children: [
                  Expanded(
                    child: Text(title,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                  ),
                  IconButton(
                      tooltip: context.l10n.commonClose,
                      onPressed: () => Navigator.pop(context),
                      icon: const Icon(Icons.close)),
                ]),
              ),
              Flexible(child: child),
              if (actions != null)
                Container(
                  padding: const EdgeInsets.fromLTRB(16, 10, 16, 14),
                  decoration: const BoxDecoration(
                      border: Border(top: BorderSide(color: AppColors.line))),
                  child: actions,
                ),
            ],
          ),
        ),
      );
}

class MedicineTile extends StatelessWidget {
  const MedicineTile(
      {super.key,
      required this.name,
      required this.detail,
      this.medicineClass = MedicineClass.general,
      this.trailing,
      this.onTap});

  final String name;
  final String detail;
  final MedicineClass medicineClass;
  final Widget? trailing;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10),
          child: Row(children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontWeight: FontWeight.w600)),
                  if (detail.isNotEmpty)
                    Text(detail,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
                  if (medicineClass.restricted)
                    Padding(
                        padding: const EdgeInsets.only(top: 3), child: MedicineBadge(medicineClass)),
                ],
              ),
            ),
            if (trailing != null) ...[const SizedBox(width: 10), trailing!],
          ]),
        ),
      );
}

/// Price over stock, as the register's lists show them.
class PriceAndStock extends StatelessWidget {
  const PriceAndStock({super.key, this.price, this.stock, this.unitName});
  final double? price;

  /// Null = not known.
  final double? stock;
  final String? unitName;

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return Column(
      mainAxisSize: MainAxisSize.min,
      mainAxisAlignment: MainAxisAlignment.center,
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        if (price != null)
          Text(formatAmount(price!), style: numStyle(size: 13, weight: FontWeight.w700)),
        Text(
            stock == null
                ? t.pharmStockUnknown
                : stock! <= 0
                    ? t.regOutOfStock
                    : t.regQtyInStock(
                        '${medicineQty(stock!)}${unitName == null ? '' : ' $unitName'}'),
            style: TextStyle(
                fontSize: 11,
                color: stock != null && stock! <= 0 ? AppColors.danger : AppColors.ink3)),
      ],
    );
  }
}

/// The equal medicines of [line] (same generic, strength, form and base unit)
/// with in-date stock and price. The dispenser chooses; nothing is swapped by
/// itself. True when the line was changed.
Future<bool> chooseEqualMedicine(BuildContext context, WidgetRef ref, CartLine line) async {
  final chosen = await showDialog<Product>(
    context: context,
    builder: (_) => _EqualMedicines(line: line),
  );
  if (chosen == null || !context.mounted) return false;
  final unit = ref.read(appControllerProvider).unitsByUid[chosen.baseUnitUid];
  if (unit == null) {
    showToast(context, context.l10n.pharmNoUsableUnit(chosen.name));
    return false;
  }
  final problem = quantityProblem(unit, line.baseQuantity);
  if (problem != null) {
    showToast(context, problem);
    return false;
  }
  final cart = ref.read(cartProvider.notifier);
  final link = ref.read(cartProvider).dispensing.links[line.product.id];
  cart.addProduct(chosen, unit, quantity: line.baseQuantity);
  final added = ref.read(cartProvider).selectedId;
  cart.removeLine(line.localId);
  if (link != null && link.allowEqual) {
    final d = ref.read(cartProvider).dispensing;
    cart.setDispensing(d.copyWith(links: {...d.links, chosen.id: link}));
  }
  if (added != null) await ref.read(basketPricerProvider).price(lineIds: [added]);
  if (context.mounted) {
    final dropped = link != null && !link.allowEqual;
    showToast(
        context,
        dropped
            ? context.l10n.pharmEqualLinkDropped
            : context.l10n.pharmEqualSwapped(chosen.name),
        ok: !dropped);
  }
  return true;
}

class _EqualMedicines extends ConsumerStatefulWidget {
  const _EqualMedicines({required this.line});
  final CartLine line;

  @override
  ConsumerState<_EqualMedicines> createState() => _EqualMedicinesState();
}

class _EqualMedicinesState extends ConsumerState<_EqualMedicines> {
  List<({Product product, double? stock, String? unit})>? _rows;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _rows = null;
      _error = null;
    });
    final me = widget.line.product;
    try {
      final rows = <({Product product, double? stock, String? unit})>[];
      if (ref.read(offlineControllerProvider).offline) {
        final m = me.medicine;
        for (final p in ref.read(offlineCatalogProvider).snapshot.products.values) {
          final o = p.medicine;
          if (p.uid == me.uid || o == null || m == null || p.baseUnitUid != me.baseUnitUid) continue;
          if (o.sameAs(m.genericName, m.strength, m.dosageForm)) {
            rows.add((product: p, stock: null, unit: p.baseUnitName));
          }
        }
      } else {
        final found = (await ref.read(pharmacyServiceProvider).equals(me.uid))
            .where((e) => e.productUid != me.uid)
            .take(20)
            .toList();
        final catalog = ref.read(catalogServiceProvider);
        final products = await Future.wait([
          for (final e in found)
            () async {
              try {
                return await catalog.getProduct(e.productUid);
              } on ApiException catch (x) {
                if (x.isNotFound) return null;
                rethrow;
              }
            }()
        ]);
        for (var i = 0; i < found.length; i++) {
          final p = products[i];
          if (p == null || !p.isActive || !p.sellable) continue;
          rows.add((product: p, stock: found[i].inDateQty, unit: found[i].baseUnitName));
        }
      }
      final cart = ref.read(cartProvider);
      await ref.read(priceCacheProvider).refreshFor(rows.map((r) => r.product.uid),
          customerUid: cart.customer?.uid, currency: cart.currency);
      if (mounted) setState(() => _rows = rows);
    } on ApiException catch (e) {
      if (mounted) {
        setState(() => _error = e.isUnreachable ? ApiException.unreachableMessage : e.message);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    final app = ref.read(appControllerProvider);
    final prices = ref.read(priceCacheProvider);
    final rows = _rows;
    return MedicineDialog(
      title: t.pharmEqualTitle,
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.only(bottom: 10),
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
            child: Text(t.pharmEqualHint(widget.line.product.medicine?.describe ?? ''),
                style: const TextStyle(fontSize: 12.5, color: AppColors.ink3)),
          ),
          if (_error != null)
            _Failed(message: _error!, onRetry: _load)
          else if (rows == null)
            const Padding(
                padding: EdgeInsets.all(24), child: Center(child: CircularProgressIndicator()))
          else if (rows.isEmpty)
            Padding(
                padding: const EdgeInsets.all(20),
                child: Text(t.pharmEqualNone, style: const TextStyle(color: AppColors.ink3)))
          else
            for (final r in rows)
              MedicineTile(
                key: Key('equal-${r.product.uid}'),
                name: r.product.name,
                detail: r.product.code,
                medicineClass: r.product.medicineClass,
                trailing: PriceAndStock(
                    price: () {
                      final p = prices.priceFor(r.product.uid);
                      return p != null && p.isResolved
                          ? app.grossUnitPrice(p.amount!, r.product.vatStatus,
                              vatInclusive: p.vatInclusive)
                          : null;
                    }(),
                    stock: r.stock,
                    unitName: r.unit),
                onTap: () => Navigator.pop(context, r.product),
              ),
        ],
      ),
    );
  }
}

class _Failed extends StatelessWidget {
  const _Failed({required this.message, required this.onRetry});
  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.all(20),
        child: Column(children: [
          Text(message, style: const TextStyle(color: AppColors.danger)),
          const SizedBox(height: 8),
          OrbixButton(
              label: context.l10n.commonRetry, kind: BtnKind.ghost, onPressed: onRetry),
        ]),
      );
}

/// Reads branch stock for medicines the search text does not explain (found by
/// generic name), so every row of the list can show how many are left.
Future<void> refreshMedicineStock(StockCache stock, List<Product> found) => Future.wait([
      for (final p in found)
        if (stock.levelForProduct(p.id) == null) stock.refreshFor(p.code),
    ]);
