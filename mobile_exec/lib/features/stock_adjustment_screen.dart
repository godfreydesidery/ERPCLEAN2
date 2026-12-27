import 'dart:async';

import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../services/catalog_service.dart';
import '../services/stock_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';
import 'product_picker.dart';
import 'unit_picker.dart';

/// Stock adjustment — a signed correction with a reason, posted to
/// `/stock/adjustments`.
class StockAdjustmentScreen extends StatefulWidget {
  const StockAdjustmentScreen({super.key});

  @override
  State<StockAdjustmentScreen> createState() => _StockAdjustmentScreenState();
}

class _StockAdjustmentScreenState extends State<StockAdjustmentScreen> {
  ProductItem? _product;
  double _delta = 0;
  AdjustReason? _reason;
  List<AdjustReason> _reasons = const [];
  final _note = TextEditingController();
  bool _busy = false;

  /// The units this product can be counted in, and the one being typed in.
  /// The server takes base units only, so the figure entered here is converted
  /// on the way out — the owner counts cartons, the ledger records pieces.
  List<TxUnit> _units = const [];
  TxUnit? _unit;

  /// The stock this adjustment will act on. Null while it loads, when the user
  /// may not see stock, or when it could not be read.
  AdjustTarget? _target;

  /// The place picked, for an item kept in more than one.
  AdjustPlace? _place;

  bool get _needsPlace => _target?.places.isNotEmpty ?? false;

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  bool get _ready =>
      _product != null &&
      _delta != 0 &&
      _reason != null &&
      _unit != null &&
      (!_needsPlace || _place != null) &&
      !_busy;

  /// The signed change in BASE units — what actually gets posted.
  double get _deltaInBase =>
      double.parse(((_unit?.factor ?? 1) * _delta).toStringAsFixed(6));

  /// The reasons that fit the direction of the change.
  List<AdjustReason> get _choices =>
      _reasons.where((r) => r.allows(_delta)).toList();

  /// Losses are entered as a write-off, unless the server is an older one.
  bool get _lossGoesToWriteOffs =>
      _delta < 0 &&
      !_reasons.any((r) => r.code == 'DAMAGE' && r.allowDecrease);

  void _setDelta(double value) => setState(() {
        _delta = value;
        if (!(_reason?.allows(value) ?? true)) _reason = null;
      });

  Future<void> _pick() async {
    final p = await pickProduct(context);
    if (p == null || !mounted) return;

    // Its units are adjusted by number, which only the web asks for. Without
    // this the server refuses at the very end, with nothing here to fix it.
    if (p.serialTracked) {
      setState(() {
        _product = p;
        _units = const [];
        _unit = null;
        _delta = 0;
      });
      return;
    }

    // Units are loaded before the product is accepted, so the screen can never
    // show a stepper whose unit is a guess.
    try {
      final scope = AppScope.of(context);
      final units = await scope.catalog.transactionUnits(p);
      final reasons = await scope.stock.adjustReasons();
      if (!mounted) return;
      setState(() {
        _product = p;
        _units = units;
        _unit = units.first;
        _reasons = reasons;
        _reason = null;
        _delta = 0;
        _target = null;
        _place = null;
      });
      unawaited(_loadTarget(p));
    } on ApiException catch (e) {
      if (mounted) _showError(e.message);
    } catch (_) {
      if (mounted) _showError('Could not load the details of ${p.name}.');
    }
  }

  /// Loaded beside the form, never in its way: an adjustment can be posted
  /// without it.
  Future<void> _loadTarget(ProductItem p) async {
    final scope = AppScope.of(context);
    if (!scope.session.can('STOCK.VIEW')) return;
    try {
      final t = await scope.stock.adjustTarget(p);
      if (mounted && identical(_product, p)) setState(() => _target = t);
    } catch (_) {
      // No figure is better than a wrong one.
    }
  }

  Future<void> _changeUnit() async {
    if (_units.length < 2) return;
    final picked = await pickUnit(
      context,
      units: _units,
      baseCode: _product!.unit,
      current: _unit,
      title: 'Counting in which unit?',
    );
    if (picked == null || !mounted) return;
    // The number on the stepper means something different in the new unit, so
    // it is reset rather than silently re-scaled.
    setState(() {
      _unit = picked;
      _delta = 0;
    });
  }

  Future<void> _submit() async {
    setState(() => _busy = true);
    final unit = _unit!;
    try {
      await AppScope.of(context).stock.adjust(
            productUid: _product!.uid,
            quantity: _deltaInBase,
            reasonCode: _reason!.code,
            note: _note.text.trim(),
            locationUid: _place?.uid,
          );
      if (!mounted) return;
      final entered = '${_delta > 0 ? '+' : ''}${exactQty(_delta)} ${unit.code}';
      final posted = '${_deltaInBase > 0 ? '+' : ''}'
          '${exactQty(_deltaInBase)} ${_product!.unit}';
      await showDoneSheet(
        context,
        title: 'Adjustment posted',
        detail: '${_product!.name}\n'
            '${unit.isBase ? posted : '$entered = $posted'} · ${_reason!.label}'
            '${_place == null ? '' : '\n${_place!.name}'}',
      );
      if (mounted) Navigator.of(context).pop();
    } on ApiException catch (e) {
      if (mounted) _showError(e.message);
    } catch (_) {
      if (mounted) _showError('Could not post the adjustment.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _showError(String message) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        behavior: SnackBarBehavior.floating,
        backgroundColor: HqColors.bad,
        content: Text(message),
      ),
    );
  }

  String _placeLabel(AdjustPlace p) =>
      '${p.name}: ${exactQty(p.quantity)} ${_product!.unit}';

  List<Widget> _onHand(AdjustTarget target) {
    final session = AppScope.of(context).session;
    final now = _needsPlace ? _place?.quantity : target.quantity;
    if (now == null) return const [];
    final unit = _product!.unit;
    final after = double.parse((now + _deltaInBase).toStringAsFixed(6));
    final where = [
      if (session.allBranches) ?session.activeBranch?.name,
      ?(_place?.name ?? target.locationName),
    ].join(' · ');
    return [
      const Divider(height: 16),
      FigureRow(label: 'On hand now', value: '${exactQty(now)} $unit'),
      FigureRow(
        label: 'After this change',
        value: '${exactQty(after)} $unit',
        valueColor: after < 0 ? HqColors.bad : null,
      ),
      if (where.isNotEmpty) Text(where, style: HqText.tiny),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final session = AppScope.of(context).session;

    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Stock adjustment', style: HqText.title),
      ),
      body: !session.can('STOCK.ADJUST')
          ? const NoPermission(code: 'STOCK.ADJUST')
          : ListView(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
              children: [
                ProductPickerTile(product: _product, onTap: _pick),
                if (_product?.serialTracked ?? false) ...[
                  const SizedBox(height: 20),
                  HqCard(
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Icon(Icons.info_outline_rounded,
                            size: 20, color: HqColors.warn),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            '${_product!.name} is tracked by IMEI / serial '
                            'number, so an adjustment must name each unit. '
                            'Do this one on the web: Inventory, then '
                            'Adjust Stock.',
                            style: HqText.body,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
                if (_product != null && _unit != null) ...[
                  const SizedBox(height: 20),
                  if (_needsPlace) ...[
                    HqDropdown(
                      label: 'Place',
                      required: true,
                      items: [for (final p in _target!.places) _placeLabel(p)],
                      value: _place == null ? null : _placeLabel(_place!),
                      hint: 'Kept in more than one place. Which one?',
                      onChanged: (v) => setState(() => _place = _target!.places
                          .where((p) => _placeLabel(p) == v)
                          .firstOrNull),
                    ),
                    const SizedBox(height: 18),
                  ],
                  Row(
                    children: [
                      Text('Adjust by', style: HqText.label),
                      const Spacer(),
                      if (_units.length > 1)
                        InkWell(
                          onTap: _changeUnit,
                          borderRadius: BorderRadius.circular(6),
                          child: Padding(
                            padding: const EdgeInsets.symmetric(
                                horizontal: 4, vertical: 2),
                            child: Row(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Text(
                                  'in ${_unit!.code}',
                                  style: const TextStyle(
                                    fontSize: 13,
                                    fontWeight: FontWeight.w700,
                                    color: HqColors.brand,
                                  ),
                                ),
                                const SizedBox(width: 3),
                                const Icon(Icons.swap_horiz_rounded,
                                    size: 16, color: HqColors.brand),
                              ],
                            ),
                          ),
                        ),
                    ],
                  ),
                  const SizedBox(height: 8),
                  QtyStepper(
                    value: _delta,
                    allowNegative: true,
                    allowDecimals: _unit!.decimals,
                    unit: _unit!.code,
                    onChanged: _setDelta,
                  ),
                  const SizedBox(height: 10),
                  Row(
                    children: [
                      for (final step in const [-10, -1, 1, 10]) ...[
                        Expanded(
                          child: OutlinedButton(
                            onPressed: () => _setDelta(double.parse(
                                (_delta + step).toStringAsFixed(3))),
                            style: OutlinedButton.styleFrom(
                              minimumSize: const Size.fromHeight(40),
                              padding: EdgeInsets.zero,
                              side: const BorderSide(color: HqColors.line2),
                            ),
                            child: Text(
                              step > 0 ? '+$step' : '$step',
                              style: const TextStyle(
                                fontSize: 14,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                        ),
                        if (step != 10) const SizedBox(width: 8),
                      ],
                    ],
                  ),
                  const SizedBox(height: 18),
                  HqCard(
                    padding: const EdgeInsets.symmetric(
                        horizontal: 16, vertical: 12),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        FigureRow(
                          // Always stated in the base unit: that is the number
                          // the ledger moves, whatever was typed above.
                          label: 'Change to post',
                          value: '${_deltaInBase > 0 ? '+' : ''}'
                              '${exactQty(_deltaInBase)} ${_product!.unit}',
                          emphasise: true,
                          valueColor:
                              _delta < 0 ? HqColors.bad : HqColors.brand,
                        ),
                        if (!_unit!.isBase) ...[
                          const SizedBox(height: 4),
                          Text(
                            '${exactQty(_delta)} ${_unit!.code} x '
                            '${_unit!.factorLabel} '
                            '${_product!.unit}',
                            style: HqText.tiny,
                          ),
                        ],
                        if (_target != null) ..._onHand(_target!),
                      ],
                    ),
                  ),
                  const SizedBox(height: 20),
                  if (_choices.isEmpty)
                    Text(
                      _delta < 0
                          ? 'You are not allowed to lower stock here.'
                          : 'You are not allowed to adjust stock here.',
                      style: HqText.body,
                    )
                  else
                    HqDropdown(
                      label: 'Reason',
                      required: true,
                      items: [for (final r in _choices) r.label],
                      value: _reason?.label,
                      hint: 'Why is the quantity changing?',
                      onChanged: (v) => setState(() => _reason = _choices
                          .where((r) => r.label == v)
                          .firstOrNull),
                    ),
                  if (_lossGoesToWriteOffs) ...[
                    const SizedBox(height: 8),
                    Text(
                      'Damaged, expired, missing or other lost stock is entered '
                      'on the web: Inventory, then Stock Write-offs.',
                      style: HqText.tiny,
                    ),
                  ],
                  const SizedBox(height: 18),
                  HqField(
                    label: 'Note',
                    controller: _note,
                    hint: 'Optional — anything the auditor should know',
                    maxLines: 3,
                  ),
                ],
                const SizedBox(height: 26),
                FilledButton(
                  onPressed: _ready ? _submit : null,
                  child: _busy
                      ? const SizedBox(
                          width: 20,
                          height: 20,
                          child: CircularProgressIndicator(
                            strokeWidth: 2.2,
                            color: Colors.white,
                          ),
                        )
                      : const Text('Post adjustment'),
                ),
              ],
            ),
    );
  }
}
