import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../l10n/l10n.dart';
import '../../models/catalog.dart';
import '../../offline/offline_controller.dart';
import '../../state/cart_controller.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';

// ERP ADR-0078: a phone is sold by its IMEI. Everything here is inert for a
// product that is not tracked by serial number.

/// One spelling per number, as the server stores it.
String normaliseSerial(String raw) => raw.trim().toUpperCase();

/// "IMEI 1/2" beside a tracked line's name, red until every unit is named.
/// Tapping it opens the numbers. Nothing at all for any other product.
class SerialTag extends ConsumerWidget {
  const SerialTag(this.line, {super.key});
  final CartLine line;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    if (!line.product.needsSerials) return const SizedBox.shrink();
    final missing = line.serialsMissing;
    return Padding(
      padding: const EdgeInsets.only(left: 6),
      child: InkWell(
        key: Key('serial-tag-${line.localId}'),
        onTap: () => editLineSerials(context, ref, line.localId),
        borderRadius: AppRadii.brPill,
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
          decoration: BoxDecoration(
            color: missing ? AppColors.dangerSoft : AppColors.okSoft,
            borderRadius: AppRadii.brPill,
          ),
          child: Text(
              context.l10n.serialTag(line.serialNumbers.length, line.serialsNeeded),
              style: TextStyle(
                  fontSize: 10.5,
                  fontWeight: FontWeight.w700,
                  color: missing ? AppColors.danger : AppColors.ok)),
        ),
      ),
    );
  }
}

/// Asks for the numbers of the units on [lineId]. True when the line names
/// every unit afterwards.
Future<bool> editLineSerials(BuildContext context, WidgetRef ref, String lineId) async {
  CartLine? find() {
    for (final l in ref.read(cartProvider).activeLines) {
      if (l.localId == lineId) return l;
    }
    return null;
  }

  final line = find();
  if (line == null || !line.product.needsSerials) return true;
  final ctrl = ref.read(cartProvider.notifier);
  final numbers = await showDialog<List<String>>(
    context: context,
    builder: (_) => SerialDialog(
      productName: line.product.name,
      needed: line.serialsNeeded,
      initial: line.serialNumbers,
      elsewhere: (n) => ctrl.lineWithSerial(n, exceptLine: lineId) != null,
    ),
  );
  if (numbers != null) ctrl.setSerials(lineId, numbers);
  return !(find()?.serialsMissing ?? false);
}

/// Before payment: every tracked line must name its units. False when the
/// cashier backed out of one, so the basket stays open.
Future<bool> completeSerials(BuildContext context, WidgetRef ref) async {
  for (final l in ref.read(cartProvider).activeLines) {
    if (!l.serialsMissing) continue;
    if (!context.mounted) return false;
    if (!await editLineSerials(context, ref, l.localId)) {
      if (context.mounted) showToast(context, context.l10n.serialMissing(l.product.name));
      return false;
    }
  }
  return true;
}

/// The unit [value] names, when it is an IMEI / serial number in stock:
/// scanning a phone's IMEI rings that phone. [message] says why a known number
/// cannot be rung. Both null when it is not a number the server knows (or it
/// cannot be asked), so the register answers "no match" as it always did.
Future<({Product? product, String? message})> findBySerial(
    WidgetRef ref, String value) async {
  const nothing = (product: null, message: null);
  final number = normaliseSerial(value);
  if (number.length < 5 || ref.read(offlineControllerProvider).offline) return nothing;
  try {
    final catalog = ref.read(catalogServiceProvider);
    final hits = await catalog.findSerial(number);
    if (hits.isEmpty) return nothing;
    final inStock = [for (final h in hits) if (h.inStock) h];
    if (inStock.isEmpty) return (product: null, message: L10n.ui.serialNotInStock(number));
    // The same number on two products: the cashier picks the product instead.
    if (inStock.length > 1) return nothing;
    if (ref.read(cartProvider.notifier).lineWithSerial(number) != null) {
      return (product: null, message: L10n.ui.serialAlreadyInBasket(number));
    }
    return (product: await catalog.getProduct(inStock.first.productUid), message: null);
  } catch (_) {
    return nothing;
  }
}

/// Scan or type the number of each unit; closes itself once all are in.
class SerialDialog extends StatefulWidget {
  const SerialDialog({
    super.key,
    required this.productName,
    required this.needed,
    this.initial = const [],
    this.elsewhere,
  });

  final String productName;
  final int needed;
  final List<String> initial;

  /// Whether a number is already on another line of the basket.
  final bool Function(String number)? elsewhere;

  @override
  State<SerialDialog> createState() => _SerialDialogState();
}

class _SerialDialogState extends State<SerialDialog> {
  late final List<String> _numbers = [...widget.initial];
  final _ctrl = TextEditingController();
  final _focus = FocusNode();
  String? _error;

  @override
  void dispose() {
    _ctrl.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _add() {
    final n = normaliseSerial(_ctrl.text);
    if (n.isEmpty) return;
    final t = context.l10n;
    String? error;
    if (_numbers.contains(n) || (widget.elsewhere?.call(n) ?? false)) {
      error = t.serialAlreadyInBasket(n);
    } else if (n.length > 80) {
      error = t.serialTooLong;
    } else if (_numbers.length >= widget.needed) {
      error = t.serialEnough(widget.needed);
    }
    if (error == null) {
      _numbers.add(n);
      if (_numbers.length == widget.needed) {
        Navigator.pop(context, _numbers);
        return;
      }
    }
    setState(() => _error = error);
    _ctrl.clear();
    _focus.requestFocus();
  }

  @override
  Widget build(BuildContext context) {
    final t = context.l10n;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(t.serialTitle),
      content: SizedBox(
        width: 380,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(t.serialPrompt(widget.productName, _numbers.length, widget.needed)),
              const SizedBox(height: 10),
              TextField(
                key: const Key('serial-input'),
                controller: _ctrl,
                focusNode: _focus,
                autofocus: true,
                textInputAction: TextInputAction.done,
                decoration: InputDecoration(
                  labelText: t.serialTitle,
                  errorText: _error,
                  errorMaxLines: 3,
                  suffixIcon: IconButton(
                      tooltip: t.serialAdd, onPressed: _add, icon: const Icon(Icons.add)),
                ),
                onSubmitted: (_) => _add(),
              ),
              for (final n in _numbers)
                Row(children: [
                  Expanded(child: Text(n, overflow: TextOverflow.ellipsis)),
                  IconButton(
                    tooltip: t.serialRemove(n),
                    onPressed: () => setState(() {
                      _numbers.remove(n);
                      _error = null;
                    }),
                    icon: const Icon(Icons.close, size: 18),
                  ),
                ]),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context), child: Text(t.commonCancel)),
        OrbixButton(
            label: t.commonDone, onPressed: () => Navigator.pop(context, _numbers)),
      ],
    );
  }
}
