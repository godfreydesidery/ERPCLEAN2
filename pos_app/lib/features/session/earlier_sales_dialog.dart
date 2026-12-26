import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../app/theme.dart';
import '../../core/api/api_exception.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../models/sale.dart';
import '../../state/app_controller.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import '../receipt/receipt_view.dart';

/// Finds a till sale of ANY day at this branch by receipt number or customer,
/// to reprint it or take its items back on a later shift (ERP ADR-0080).
/// [query] searches straight away, for a number already typed in Today's sales.
Future<void> showEarlierSales(BuildContext context, WidgetRef ref,
    {String query = ''}) async {
  final ctx = ref.read(appControllerProvider).context;
  if (ctx == null) return;
  await showDialog<void>(
    context: context,
    builder: (_) => _EarlierSalesDialog(
        companyId: ctx.companyId, branchId: ctx.branchId, query: query),
  );
}

class _EarlierSalesDialog extends ConsumerStatefulWidget {
  const _EarlierSalesDialog(
      {required this.companyId, required this.branchId, required this.query});
  final String companyId;
  final String branchId;
  final String query;

  @override
  ConsumerState<_EarlierSalesDialog> createState() => _EarlierSalesDialogState();
}

class _EarlierSalesDialogState extends ConsumerState<_EarlierSalesDialog> {
  static const int _pageSize = 100;

  /// Pages read in one go while nothing at this branch has matched yet.
  static const int _pageCap = 5;

  late final _query = TextEditingController(text: widget.query);

  /// The text the list below answers; null before the first search.
  String? _searched;
  final List<SalesInvoice> _rows = [];
  int _nextPage = 0;
  bool _more = false;
  bool _loading = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    if (widget.query.trim().isNotEmpty) _search();
  }

  @override
  void dispose() {
    _query.dispose();
    super.dispose();
  }

  Future<void> _search() async {
    final q = _query.text.trim();
    if (q.isEmpty || _loading) return;
    setState(() {
      _searched = q;
      _rows.clear();
      _nextPage = 0;
      _more = true;
    });
    await _loadMore();
    // A scanned or fully typed receipt number: open it.
    if (mounted &&
        !_more &&
        _rows.length == 1 &&
        _rows.single.invoiceNumber.toLowerCase() == q.toLowerCase()) {
      await _open(_rows.single);
    }
  }

  /// The search covers the whole company, so other branches' sales and sales
  /// made off the till are dropped here, and further pages are read (up to
  /// [_pageCap]) until something of this branch turns up.
  Future<void> _loadMore() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final before = _rows.length;
      for (var i = 0; i < _pageCap && _more && _rows.length == before; i++) {
        final got = await ref.read(saleServiceProvider).searchSales(
            widget.companyId,
            query: _searched!,
            page: _nextPage,
            size: _pageSize);
        if (!mounted) return;
        _nextPage++;
        _more = got.length >= _pageSize;
        _rows.addAll(got.where((s) =>
            s.branchId == widget.branchId &&
            s.posSessionId != null &&
            (s.status.isFinalised || s.status.isVoid)));
      }
    } on ApiException catch (e) {
      if (mounted) _error = e.message;
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _open(SalesInvoice inv) async {
    try {
      final receipt = await ref
          .read(saleServiceProvider)
          .loadReceipt(inv.uid, clientTxnId: inv.uid);
      if (!mounted) return;
      Navigator.pop(context);
      showReceiptSheet(context, ref, receipt, reprint: true);
    } on ApiException catch (e) {
      if (mounted) showToast(context, e.message);
    }
  }

  Widget _message(String text) => Padding(
      padding: const EdgeInsets.all(40),
      child: Center(child: Text(text, textAlign: TextAlign.center)));

  Widget _body() {
    final l10n = context.l10n;
    if (_searched == null) return _message(l10n.sessionEarlierHint);
    if (_rows.isEmpty) {
      if (_loading) {
        return const Padding(
            padding: EdgeInsets.all(40),
            child: Center(child: CircularProgressIndicator()));
      }
      if (_error != null) return _message(_error!);
      if (!_more) return _message(l10n.sessionEarlierNone(_searched!));
    }
    final df = DateFormat('dd-MM-yyyy HH:mm');
    return ListView.separated(
      shrinkWrap: true,
      itemCount: _rows.length + (_more ? 1 : 0),
      separatorBuilder: (_, _) => const Divider(height: 1),
      itemBuilder: (context, i) {
        if (i == _rows.length) {
          return Padding(
            padding: const EdgeInsets.all(8),
            child: Center(
              child: TextButton.icon(
                  key: const Key('earlier-sales-more'),
                  onPressed: _loading ? null : _loadMore,
                  icon: const Icon(Icons.expand_more),
                  label: Text(_error == null
                      ? l10n.sessionLoadEarlierSales
                      : l10n.sessionCouldNotLoadTryAgain)),
            ),
          );
        }
        final inv = _rows[i];
        final details = [
          if (inv.finalisedAt != null) df.format(inv.finalisedAt!.toLocal()),
          if ((inv.customerName ?? '').trim().isNotEmpty) inv.customerName!.trim(),
          if ((inv.createdByName ?? '').trim().isNotEmpty) inv.createdByName!.trim(),
        ];
        return ListTile(
          title: Text(inv.status.isVoid
              ? l10n.sessionInvoiceReversed(inv.invoiceNumber)
              : inv.hasReturns
                  ? l10n.sessionInvoiceItemsReturned(inv.invoiceNumber)
                  : inv.invoiceNumber),
          subtitle: Text(details.join('  ·  ')),
          trailing: Text(formatMoneyParts(inv.grossTotalAmount, inv.currency),
              style: numStyle(weight: FontWeight.w700)),
          onTap: () => _open(inv),
        );
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 520, maxHeight: 600),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 8),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text(context.l10n.sessionEarlierSales,
                    style: const TextStyle(
                        fontSize: 18, fontWeight: FontWeight.w700)),
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 0, 16, 10),
              child: TextField(
                key: const Key('earlier-sales-search'),
                controller: _query,
                autofocus: true,
                textInputAction: TextInputAction.search,
                decoration: InputDecoration(
                  isDense: true,
                  prefixIcon: const Icon(Icons.search, size: 20),
                  hintText: context.l10n.sessionSalesSearchHint,
                ),
                onSubmitted: (_) => _search(),
              ),
            ),
            const Divider(height: 1),
            Flexible(child: _body()),
            Padding(
              padding: const EdgeInsets.all(12),
              child: Align(
                alignment: Alignment.centerRight,
                child: OrbixButton(
                    label: context.l10n.commonClose,
                    kind: BtnKind.ghost,
                    onPressed: () => Navigator.pop(context)),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
