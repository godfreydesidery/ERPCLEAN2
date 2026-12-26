import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import 'scan_screen.dart';
import 'serial_numbers.dart';

/// Finds a phone by its IMEI or serial number (ERP ADR-0078): where it came
/// from, who bought it, and whether it is still under warranty.
class FindSerialScreen extends StatefulWidget {
  const FindSerialScreen({super.key});

  @override
  State<FindSerialScreen> createState() => _FindSerialScreenState();
}

class _FindSerialScreenState extends State<FindSerialScreen> {
  final _number = TextEditingController();
  List<Map<String, dynamic>>? _units;
  String? _error;
  bool _busy = false;

  @override
  void dispose() {
    _number.dispose();
    super.dispose();
  }

  Future<void> _scan() async {
    final code = await scanBarcode(context);
    if (code == null || !mounted) return;
    _number.text = code;
    await _find();
  }

  Future<void> _find() async {
    final number = normaliseSerial(_number.text);
    if (number.isEmpty || _busy) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _busy = true;
      _error = null;
      _units = null;
    });
    try {
      final rows = await AppScope.of(context)
          .session
          .api
          .get('/stock-serials/search', query: {'serialNumber': number});
      if (!mounted) return;
      setState(() => _units = asList(rows, (m) => m));
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final units = _units;
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(
        title: const Text('Find IMEI / serial number', style: HqText.title),
      ),
      body: !AppScope.of(context).session.can('STOCK.VIEW')
          ? const NoPermission(code: 'STOCK.VIEW')
          : ListView(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
              children: [
                TextField(
                  controller: _number,
                  autofocus: true,
                  textInputAction: TextInputAction.search,
                  onSubmitted: (_) => _find(),
                  decoration: InputDecoration(
                    labelText: 'IMEI / serial number',
                    suffixIcon: IconButton(
                      tooltip: 'Scan with the camera',
                      onPressed: _busy ? null : _scan,
                      icon: const Icon(Icons.qr_code_scanner_rounded),
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                FilledButton(
                  onPressed: _busy ? null : _find,
                  child: Text(_busy ? 'Searching…' : 'Find'),
                ),
                const SizedBox(height: 18),
                if (_error != null)
                  Text(_error!, style: const TextStyle(color: HqColors.bad)),
                if (units != null && units.isEmpty)
                  const Text(
                    'No unit with this number is on file. Check the number, or '
                    'switch to the company that sold it.',
                    style: HqText.label,
                  ),
                for (final u in units ?? const <Map<String, dynamic>>[]) ...[
                  _Unit(unit: u),
                  const SizedBox(height: 12),
                ],
              ],
            ),
    );
  }
}

/// `2026-12-26` as `26/12/2026`; empty when there is no date.
String _day(Object? iso) {
  final d = DateTime.tryParse(asStrOr(iso));
  return d == null
      ? ''
      : '${d.day.toString().padLeft(2, '0')}/'
          '${d.month.toString().padLeft(2, '0')}/${d.year}';
}

/// "Under warranty until …", "Warranty ended …" or "No warranty".
({String text, Color color}) warrantyText(Object? until, DateTime today) {
  final end = DateTime.tryParse(asStrOr(until));
  if (end == null) return (text: 'No warranty', color: HqColors.ink3);
  final over = end.isBefore(DateTime(today.year, today.month, today.day));
  return over
      ? (text: 'Warranty ended ${_day(until)}', color: HqColors.bad)
      : (text: 'Under warranty until ${_day(until)}', color: HqColors.good);
}

class _Unit extends StatelessWidget {
  const _Unit({required this.unit});

  final Map<String, dynamic> unit;

  String get _status {
    if (unit['draft'] is Map) return 'On a draft invoice';
    return switch (asStr(unit['status'])) {
      'IN_STOCK' => 'In stock',
      'SOLD' => 'Sold',
      _ => 'Not in stock',
    };
  }

  String get _origin {
    final receipt = asStr(unit['receiptNumber']);
    if (receipt == null) return 'Registered from existing stock';
    final on = _day(unit['receivedOn']);
    final from = asStr(unit['supplierName']);
    final cost = asNum(unit['unitCost']);
    return [
      'Received on $receipt',
      if (on.isNotEmpty) on,
      if (from != null) 'from $from',
      if (cost != null) 'cost ${asStrOr(unit['costCurrency'])} ${qty(cost)}',
    ].join(' · ');
  }

  @override
  Widget build(BuildContext context) {
    final sales = asList(unit['sales'], (m) => m);
    final draft = unit['draft'] is Map ? asMap(unit['draft']) : null;
    return HqCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(asStrOr(unit['productName']), style: HqText.title),
          const SizedBox(height: 2),
          Text(
            [
              asStrOr(unit['serialNumber']),
              _status,
              asStrOr(unit['branchName']),
              asStrOr(unit['locationName']),
            ].where((s) => s.isNotEmpty).join(' · '),
            style: HqText.label,
          ),
          const SizedBox(height: 6),
          Text(_origin, style: HqText.tiny),
          if (draft != null) ...[
            const SizedBox(height: 6),
            Text(
              'Held by a draft invoice for '
              '${asStrOr(draft['customerName'], 'a customer')} at '
              '${asStrOr(draft['branchName'])}.',
              style: HqText.tiny,
            ),
          ],
          for (final s in sales) ...[const Divider(height: 22), _Sale(sale: s)],
        ],
      ),
    );
  }
}

class _Sale extends StatelessWidget {
  const _Sale({required this.sale});

  final Map<String, dynamic> sale;

  @override
  Widget build(BuildContext context) {
    final back = asStr(sale['releasedReason']);
    final w = warrantyText(sale['warrantyUntil'], DateTime.now());
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Sold to ${asStrOr(sale['customerName'], 'a walk-in customer')}',
          style: const TextStyle(
            fontSize: 14,
            fontWeight: FontWeight.w600,
            color: HqColors.ink,
          ),
        ),
        Text(
          [
            _day(sale['soldOn']),
            asStrOr(sale['documentNumber']),
            asStrOr(sale['branchName']),
          ].where((s) => s.isNotEmpty).join(' · '),
          style: HqText.tiny,
        ),
        const SizedBox(height: 4),
        // Once the unit came back, this sale's warranty is over.
        if (back != null)
          Text(
            '${back == 'VOID' ? 'Sale voided' : 'Returned'} '
            '${_day(sale['releasedOn'])}',
            style: const TextStyle(fontSize: 13, color: HqColors.ink2),
          )
        else
          Text(
            w.text,
            style: TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w700,
              color: w.color,
            ),
          ),
      ],
    );
  }
}
