part of 'session_menu.dart';

// ============================================================ session reports
//
// Owner rulings (2026-12-02): past sessions of THIS till by default, the whole
// branch on request (the server applies the caller's branch scope either way);
// the full report on screen; the Z-read reprinted from here is stamped REPRINT;
// the items sold are their own print, so the Z-read slip keeps the summaries.

/// How far back the list looks. A till's last month of shifts.
const int _sessionReportDays = 30;

enum _SessionScope { till, branch }

/// Past (and current) sessions: pick one to see its report. Needs the server.
Future<void> showSessionReports(BuildContext context) => showDialog(
      context: context,
      builder: (_) => const _SessionReportsDialog(),
    );

/// The refusal text for a session-report read. A 404 means the ERP predates the
/// report - say so plainly instead of "not found", which reads as lost data.
String _sessionReportError(Object e) {
  if (e is ApiException) {
    if (e.statusCode == 404) {
      return L10n.ui.sessionReportsNotOnServer;
    }
    if (e.isForbidden) return L10n.ui.sessionReportsForbidden;
    return e.message;
  }
  return L10n.ui.sessionReportsLoadFailed;
}

class _SessionReportsDialog extends ConsumerStatefulWidget {
  const _SessionReportsDialog();
  @override
  ConsumerState<_SessionReportsDialog> createState() => _SessionReportsDialogState();
}

class _SessionReportsDialogState extends ConsumerState<_SessionReportsDialog> {
  late _SessionScope _scope;
  Future<List<SessionSearchRow>>? _future;
  String? _opening;

  @override
  void initState() {
    super.initState();
    // A till that knows itself starts on its own shifts; otherwise the branch.
    _scope = ref.read(appControllerProvider).till == null
        ? _SessionScope.branch
        : _SessionScope.till;
    _load();
  }

  void _load() {
    final app = ref.read(appControllerProvider);
    final today = DateTime.now();
    _future = ref.read(sessionServiceProvider).search(
          from: today.subtract(const Duration(days: _sessionReportDays - 1)),
          to: today,
          tillUid: _scope == _SessionScope.till ? app.till?.uid : null,
          branchUid: app.context?.branchUid,
        );
  }

  Future<void> _open(SessionSearchRow row) async {
    setState(() => _opening = row.uid);
    try {
      final report = await ref.read(sessionServiceProvider).report(row.uid);
      if (!mounted) return;
      setState(() => _opening = null);
      showDialog(context: context, builder: (_) => _SessionReportSheet(report: report));
    } catch (e) {
      if (!mounted) return;
      setState(() => _opening = null);
      showToast(context, _sessionReportError(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final app = ref.watch(appControllerProvider);
    final df = DateFormat('dd MMM HH:mm');
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 560, maxHeight: 640),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(context.l10n.sessionReportsTitle,
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                  ),
                  if (app.till != null)
                    SegmentedButton<_SessionScope>(
                      segments: [
                        ButtonSegment(
                            value: _SessionScope.till,
                            label: Text(context.l10n.sessionScopeThisTill)),
                        ButtonSegment(
                            value: _SessionScope.branch,
                            label: Text(context.l10n.sessionScopeBranch)),
                      ],
                      selected: {_scope},
                      onSelectionChanged: (s) => setState(() {
                        _scope = s.first;
                        _load();
                      }),
                    ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 10),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text(context.l10n.sessionReportsLastDays(_sessionReportDays),
                    style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
              ),
            ),
            const Divider(height: 1),
            Flexible(
              child: FutureBuilder<List<SessionSearchRow>>(
                future: _future,
                builder: (context, snap) {
                  if (snap.connectionState == ConnectionState.waiting) {
                    return const Padding(
                        padding: EdgeInsets.all(40),
                        child: Center(child: CircularProgressIndicator()));
                  }
                  if (snap.hasError) {
                    return Padding(
                        padding: const EdgeInsets.all(40),
                        child: Center(
                            child: Text(_sessionReportError(snap.error!),
                                textAlign: TextAlign.center)));
                  }
                  final list = snap.data ?? const <SessionSearchRow>[];
                  if (list.isEmpty) {
                    return Padding(
                        padding: const EdgeInsets.all(40),
                        child: Center(
                            child: Text(context.l10n.sessionReportsNone(_sessionReportDays))));
                  }
                  return ListView.separated(
                    shrinkWrap: true,
                    itemCount: list.length,
                    separatorBuilder: (_, _) => const Divider(height: 1),
                    itemBuilder: (context, i) {
                      final r = list[i];
                      final opened = r.openedAt == null ? '' : df.format(r.openedAt!.toLocal());
                      final who = [
                        if (_scope == _SessionScope.branch && r.tillName.isNotEmpty) r.tillName,
                        if (r.cashierName.isNotEmpty) r.cashierName,
                      ].join('  ·  ');
                      return ListTile(
                        title: Text('${r.sessionNumber}  ·  ${_statusWord(r.status)}'),
                        subtitle: Text(who.isEmpty ? opened : '$opened  ·  $who'),
                        trailing: _opening == r.uid
                            ? const SizedBox(
                                width: 20, height: 20,
                                child: CircularProgressIndicator(strokeWidth: 2))
                            : Text(
                                r.salesAmount == null
                                    ? '-'
                                    : formatMoneyParts(r.salesAmount!, app.currency),
                                style: numStyle(weight: FontWeight.w700)),
                        onTap: _opening == null ? () => _open(r) : null,
                      );
                    },
                  );
                },
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(12),
              child: Align(
                alignment: Alignment.centerRight,
                child: OrbixButton(label: context.l10n.commonClose, onPressed: () => Navigator.pop(context)),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

String _statusWord(PosSessionStatus s) => s.labelIn(L10n.ui);

/// The context a past session's prints carry: ITS session, cashier and branch,
/// never the current shift's.
ReportContext _pastReportContext(AppData app, SessionReport r) {
  final Company? company = app.context?.company;
  return ReportContext(
    companyName: company?.name ?? 'OrbixPOS',
    branchName: r.branchName,
    cashierName: r.cashierName,
    sessionNumber: r.sessionNumber,
    currency: app.currency,
    companyDetailLines: company == null ? const [] : companyReceiptLines(company),
  );
}

class _SessionReportSheet extends ConsumerStatefulWidget {
  const _SessionReportSheet({required this.report});
  final SessionReport report;
  @override
  ConsumerState<_SessionReportSheet> createState() => _SessionReportSheetState();
}

class _SessionReportSheetState extends ConsumerState<_SessionReportSheet> {
  bool _printing = false;

  Future<void> _printItems() async {
    final app = ref.read(appControllerProvider);
    final cfg = await AppConfig.load();
    if (!mounted) return;
    setState(() => _printing = true);
    final text = buildItemsSoldText(
      report: widget.report,
      ctx: _pastReportContext(app, widget.report),
      width: cfg.receiptWidthCols,
      strings: cfg.language.receiptStrings,
    );
    await _printReport(context, text);
    if (mounted) setState(() => _printing = false);
  }

  void _zReadCopy() {
    final app = ref.read(appControllerProvider);
    // The Z-read sheet's own print gate (manager step-up unless the signed-in
    // user holds it) applies unchanged; the copy is stamped REPRINT.
    showDialog(
      context: context,
      builder: (_) => _ZReadSheet(
        zRead: widget.report.zRead,
        reprint: true,
        reportContext: _pastReportContext(app, widget.report),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final app = ref.watch(appControllerProvider);
    final r = widget.report;
    final z = r.zRead;
    final b = z.breakdown;
    final cur = app.currency;
    final df = DateFormat('dd MMM HH:mm');
    final printer = const ReceiptPrinter().supported;
    return AlertDialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      title: Text(context.l10n.sessionNumber(r.sessionNumber)),
      content: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 460),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                [
                  _statusWord(r.status),
                  if (r.tillName.isNotEmpty) r.tillName,
                  if (r.cashierName.isNotEmpty) r.cashierName,
                ].join('  ·  '),
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
              Text(
                r.closedAt == null
                    ? context.l10n.sessionOpenedStillOpen(
                        r.openedAt == null ? '' : df.format(r.openedAt!.toLocal()))
                    : '${r.openedAt == null ? '' : df.format(r.openedAt!.toLocal())}'
                        '  -  ${df.format(r.closedAt!.toLocal())}',
                style: const TextStyle(fontSize: 12, color: AppColors.ink3),
              ),
              if (r.provisional) ...[
                const SizedBox(height: 8),
                Text(context.l10n.sessionProvisionalNote,
                    style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
              ],
              const Divider(),
              if (r.takingsHidden)
                Text(context.l10n.sessionTakingsHidden,
                    style: const TextStyle(fontSize: 12.5, color: AppColors.ink2))
              else
                _ReportRow(b == null ? context.l10n.sessionSales : context.l10n.sessionNetSales,
                    z.totalSalesAmount, currency: cur, bold: true),
              if (b != null) ...[
                _ReportRow(context.l10n.sessionDiscounts, b.discount, currency: cur),
                _ReportRow(context.l10n.sessionOfWhichVat, b.vat, currency: cur),
              ],
              Text(context.l10n.sessionPaidSales(b?.transactions ?? z.invoiceCount),
                  style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
              if (z.tenderSubtotals.isNotEmpty) ...[
                const Divider(),
                _SectionTitle(context.l10n.sessionPaymentTypes),
                _TenderBreakdown(subtotals: z.tenderSubtotals),
              ],
              if (b != null && b.departments.isNotEmpty) ...[
                const Divider(),
                _SectionTitle(context.l10n.sessionDepartments),
                for (final d in b.departments)
                  _WrapRow(d.name, formatMoneyParts(d.amount, cur)),
              ],
              if (r.waiters.isNotEmpty) ...[
                const Divider(),
                _SectionTitle(context.l10n.sessionWaiters),
                for (final w in r.waiters)
                  _WrapRow(
                      '${w.name}  (${[
                        context.l10n.sessionWaiterBills(w.bills),
                        if (w.guests > 0) context.l10n.sessionWaiterGuests(w.guests),
                        if (w.voidedItems > 0)
                          context.l10n.sessionWaiterVoided(formatQty(w.voidedItems)),
                      ].join(', ')})',
                      formatMoneyParts(w.amount, cur)),
              ],
              if (!r.takingsHidden) ...[
                const Divider(),
                _SectionTitle(context.l10n.sessionItemsSold),
                Text(
                    r.items.isEmpty
                        ? context.l10n.sessionNothingSold
                        : context.l10n.sessionItemsSoldSummary(
                            r.items.length, formatMoneyParts(r.itemsTotal, cur)),
                    style: const TextStyle(fontSize: 12.5)),
              ],
              if (r.openBills.isNotEmpty) ...[
                const Divider(),
                _SectionTitle(r.closedAt == null
                    ? context.l10n.sessionBillsOpenNow
                    : context.l10n.sessionBillsOpenAtClose),
                for (final o in r.openBills)
                  Text(
                      '${o.orderNumber}  ·  ${o.table ?? context.l10n.sessionTakeaway}'
                      '${o.waiter == null ? '' : '  ·  ${o.waiter}'}'
                      '  ·  ${o.billed && o.billedAmount != null ? context.l10n.sessionBillAmount(formatMoneyParts(o.billedAmount!, cur)) : context.l10n.sessionNotBilled}',
                      style: const TextStyle(fontSize: 12.5)),
                Text(context.l10n.sessionNotInSales,
                    style: const TextStyle(fontSize: 11.5, color: AppColors.ink3)),
              ],
            ],
          ),
        ),
      ),
      actions: [
        if (printer && !r.takingsHidden)
          OrbixButton(
              label: context.l10n.sessionPrintItemsSold,
              icon: Icons.list_alt_outlined,
              kind: BtnKind.ghost,
              busy: _printing,
              onPressed: _printing ? null : _printItems),
        if (r.status.isReconciled)
          OrbixButton(
              label: context.l10n.sessionZReadCopy,
              icon: Icons.print_outlined,
              kind: BtnKind.ghost,
              onPressed: _zReadCopy),
        OrbixButton(label: context.l10n.commonClose, onPressed: () => Navigator.pop(context)),
      ],
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle(this.text);
  final String text;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 4),
        child: Text(text, style: const TextStyle(fontWeight: FontWeight.w700)),
      );
}

/// A label that may be long (a waiter with their counts, a department) and an
/// amount: the label wraps, the amount never moves.
class _WrapRow extends StatelessWidget {
  const _WrapRow(this.label, this.amount);
  final String label;
  final String amount;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(child: Text(label, style: const TextStyle(color: AppColors.ink2))),
            const SizedBox(width: 8),
            NumText(amount, style: numStyle(weight: FontWeight.w700)),
          ],
        ),
      );
}
