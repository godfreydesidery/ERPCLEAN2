import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../l10n/l10n.dart';
import '../../state/cart_controller.dart';
import '../../widgets/on_screen_keyboard.dart';
import '../receipt/report_text.dart' show formatQty;

/// Asks how much of [line] is sold. The same rules as the supermarket numpad
/// ([CartController.setQuantity]); a refusal is shown and the box stays open.
/// True when a quantity was set.
Future<bool> editLineQuantity(BuildContext context, CartLine line) async =>
    await showDialog<bool>(context: context, builder: (_) => _QuantityDialog(line)) ?? false;

class _QuantityDialog extends ConsumerStatefulWidget {
  const _QuantityDialog(this.line);
  final CartLine line;
  @override
  ConsumerState<_QuantityDialog> createState() => _QuantityDialogState();
}

class _QuantityDialogState extends ConsumerState<_QuantityDialog> {
  late final _text = TextEditingController(text: formatQty(widget.line.quantity));
  final _focus = FocusNode();
  String? _error;

  void _selectAll() =>
      _text.selection = TextSelection(baseOffset: 0, extentOffset: _text.text.length);

  @override
  void initState() {
    super.initState();
    _selectAll();
  }

  @override
  void dispose() {
    _text.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _apply() {
    final q = double.tryParse(_text.text.trim());
    final problem = q == null || !q.isFinite || q <= 0
        ? context.l10n.pharmQtyNeeded
        : ref.read(cartProvider.notifier).setQuantity(widget.line.localId, q);
    if (problem == null) return Navigator.pop(context, true);
    setState(() => _error = problem);
    _selectAll();
    _focus.requestFocus();
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(widget.line.product.name, maxLines: 2, overflow: TextOverflow.ellipsis),
      content: SizedBox(
        width: 280,
        child: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Padding(
              // Room for the label, which the scroll view would cut.
              padding: const EdgeInsets.only(top: 6),
              child: TextField(
                key: const Key('qty-box'),
                controller: _text,
                focusNode: _focus,
                autofocus: true,
                keyboardType:
                    TextInputType.numberWithOptions(decimal: widget.line.unit.fractional),
                textInputAction: TextInputAction.done,
                onSubmitted: (_) => _apply(),
                decoration: InputDecoration(
                    labelText: context.l10n.pharmRxQtyUnit(widget.line.unit.name),
                    errorText: _error,
                    errorMaxLines: 3),
              ),
            ),
            if (offersOnScreenKeys) ...[
              const SizedBox(height: 10),
              OnScreenNumberPad(controller: _text, decimals: widget.line.unit.fractional),
            ],
          ]),
        ),
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(context.l10n.commonCancel)),
        FilledButton(onPressed: _apply, child: Text(context.l10n.commonApply)),
      ],
    );
  }
}
