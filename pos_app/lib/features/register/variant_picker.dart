import 'package:flutter/material.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../l10n/l10n.dart';
import '../../models/catalog.dart';
import '../../services/catalog_service.dart';
import '../../widgets/ui.dart';

/// The search results as the register lists them (#489): several hits of one
/// variant group become a single row. Returns the rows, and the uids of those
/// that stand for a group. A lone hit stays itself, and so does the product
/// whose code was typed in full.
({List<Product> rows, Set<String> groups}) collapseVariants(List<Product> hits, String query) {
  final code = query.trim().toLowerCase();
  bool grouped(Product p) =>
      p.variantGroupUid != null && (code.isEmpty || p.code.toLowerCase() != code);
  final count = <String, int>{};
  for (final p in hits) {
    if (grouped(p)) count.update(p.variantGroupUid!, (n) => n + 1, ifAbsent: () => 1);
  }
  final seen = <String>{};
  final rows = <Product>[];
  final groups = <String>{};
  for (final p in hits) {
    if (!grouped(p) || count[p.variantGroupUid]! < 2) {
      rows.add(p);
    } else if (seen.add(p.variantGroupUid!)) {
      rows.add(p);
      groups.add(p.uid);
    }
  }
  return (rows: rows, groups: groups);
}

/// Asks which colour/size of [groupName] is being sold. Null when dismissed.
///
/// [hint] draws a variant's price and stock; it is drawn again when [loading]
/// (the read that fills them) completes.
Future<Product?> showVariantPicker(
  BuildContext context, {
  required String groupName,
  required List<Product> variants,
  required Widget Function(Product) hint,
  required Future<void> loading,
}) =>
    showDialog<Product>(
      context: context,
      builder: (_) => _VariantPicker(
          groupName: groupName, variants: variants, hint: hint, loading: loading),
    );

/// Asks which variant of [p]'s group is being sold, among those on sale here —
/// or among [found], what the search listed, when the group read has none (an
/// older saved catalogue). Null when dismissed or refused; a refusal is shown.
Future<Product?> chooseVariantOf(
  BuildContext context,
  CatalogService catalog, {
  required String companyId,
  required Product p,
  required List<Product> found,
  required Widget Function(Product) hint,
  required Future<void> Function(List<Product> variants) load,
}) async {
  try {
    final sold = await catalog.variantsOfGroup(companyId, p.variantGroupUid!);
    if (!context.mounted) return null;
    final variants = sold.isNotEmpty
        ? sold
        : [for (final f in found) if (f.variantGroupUid == p.variantGroupUid) f];
    return await showVariantPicker(context,
        groupName: p.variantGroupName ?? p.name,
        variants: variants,
        hint: hint,
        loading: load(variants));
  } on ApiException catch (e) {
    if (context.mounted) {
      showToast(context, e.isUnreachable ? ApiException.unreachableMessage : e.message);
    }
    return null;
  }
}

class _VariantPicker extends StatefulWidget {
  const _VariantPicker(
      {required this.groupName,
      required this.variants,
      required this.hint,
      required this.loading});

  final String groupName;
  final List<Product> variants;
  final Widget Function(Product) hint;
  final Future<void> loading;

  @override
  State<_VariantPicker> createState() => _VariantPickerState();
}

class _VariantPickerState extends State<_VariantPicker> {
  /// Attribute name → the value picked.
  final _picked = <String, String>{};

  @override
  void initState() {
    super.initState();
    widget.loading.whenComplete(() {
      if (mounted) setState(() {});
    });
  }

  /// Attribute name → its values among these variants, in the office's order.
  Map<String, List<String>> get _choices {
    final all = <String, Map<String, int>>{};
    for (final p in widget.variants) {
      for (final a in p.attributes) {
        (all[a.name] ??= {})[a.value] = a.sortOrder;
      }
    }
    return {
      for (final e in all.entries)
        e.key: e.value.keys.toList()..sort((x, y) => e.value[x]!.compareTo(e.value[y]!)),
    };
  }

  bool _matches(Product p) => _picked.entries
      .every((e) => p.attributes.any((a) => a.name == e.key && a.value == e.value));

  @override
  Widget build(BuildContext context) {
    final shown = widget.variants.where(_matches).toList();
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 480, maxHeight: 560),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 14, 8, 4),
              child: Row(children: [
                Expanded(
                  child: Text(widget.groupName,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                ),
                IconButton(
                    tooltip: context.l10n.commonCancel,
                    onPressed: () => Navigator.pop(context),
                    icon: const Icon(Icons.close)),
              ]),
            ),
            Flexible(
              child: ListView(
                shrinkWrap: true,
                children: [
                  for (final c in _choices.entries)
                    if (c.value.length > 1)
                      Padding(
                        padding: const EdgeInsets.fromLTRB(20, 0, 20, 8),
                        child: Wrap(
                          spacing: 8,
                          runSpacing: 4,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            Text(c.key,
                                style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
                            for (final v in c.value)
                              ChoiceChip(
                                label: Text(v),
                                selected: _picked[c.key] == v,
                                onSelected: (on) => setState(
                                    () => on ? _picked[c.key] = v : _picked.remove(c.key)),
                              ),
                          ],
                        ),
                      ),
                  if (shown.isEmpty)
                    Padding(
                      padding: const EdgeInsets.all(20),
                      child: Text(context.l10n.regVariantNone,
                          style: const TextStyle(color: AppColors.ink3)),
                    ),
                  for (final p in shown)
                    ListTile(
                      title: Text(p.name),
                      subtitle: Text(p.code, style: const TextStyle(fontSize: 12)),
                      trailing: widget.hint(p),
                      onTap: () => Navigator.pop(context, p),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 8),
          ],
        ),
      ),
    );
  }
}
