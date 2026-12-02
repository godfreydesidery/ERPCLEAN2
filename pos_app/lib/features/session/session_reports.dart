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
      return 'This server does not have session reports yet. Ask for the ERP update.';
    }
    if (e.isForbidden) return 'You do not have permission to view session reports.';
    return e.message;
  }
  return 'Could not load the session reports.';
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
                  const Expanded(
                    child: Text('Session reports',
                        style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
                  ),
                  if (app.till != null)
                    SegmentedButton<_SessionScope>(
                      segments: const [
                        ButtonSegment(value: _SessionScope.till, label: Text('This till')),
                        ButtonSegment(value: _SessionScope.branch, label: Text('Branch')),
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
            const Padding(
              padding: EdgeInsets.fromLTRB(20, 0, 20, 10),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text('The last $_sessionReportDays days, newest first.',
                    style: TextStyle(fontSize: 12, color: AppColors.ink3)),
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
                    return const Padding(
                        padding: EdgeInsets.all(40),
                        child: Center(child: Text('No sessions in the last 30 days.')));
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
                            : Text(formatMoneyParts(r.salesAmount, app.currency),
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
                child: OrbixButton(label: 'Close', onPressed: () => Navigator.pop(context)),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

String _statusWord(PosSessionStatus s) => switch (s) {
      PosSessionStatus.open => 'Open',
      PosSessionStatus.closed => 'Closed',
      PosSessionStatus.reconciled => 'Reconciled',
      PosSessionStatus.unknown => '-',
    };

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
      title: Text('Session ${r.sessionNumber}'),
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
                '${r.openedAt == null ? '' : df.format(r.openedAt!.toLocal())}'
                '${r.closedAt == null ? '  ·  still open' : '  -  ${df.format(r.closedAt!.toLocal())}'}',
                style: const TextStyle(fontSize: 12, color: AppColors.ink3),
              ),
              if (r.provisional) ...[
                const SizedBox(height: 8),
                const Text(
                    'Provisional: this session is not reconciled yet, so its sales '
                    'can still change and the cash is not counted.',
                    style: TextStyle(fontSize: 12, color: AppColors.ink3)),
              ],
              const Divider(),
              _ReportRow(b == null ? 'Sales' : 'Net sales', z.totalSalesAmount, currency: cur, bold: true),
              if (b != null) ...[
                _ReportRow('Discounts', b.discount, currency: cur),
                _ReportRow('of which VAT', b.vat, currency: cur),
              ],
              Text('${b?.transactions ?? z.invoiceCount} paid sales',
                  style: const TextStyle(fontSize: 12, color: AppColors.ink3)),
              if (z.tenderSubtotals.isNotEmpty) ...[
                const Divider(),
                const _SectionTitle('Payment types'),
                _TenderBreakdown(subtotals: z.tenderSubtotals),
              ],
              if (b != null && b.departments.isNotEmpty) ...[
                const Divider(),
                const _SectionTitle('Departments'),
                for (final d in b.departments)
                  _WrapRow(d.name, formatMoneyParts(d.amount, cur)),
              ],
              if (r.waiters.isNotEmpty) ...[
                const Divider(),
                const _SectionTitle('Waiters'),
                for (final w in r.waiters)
                  _WrapRow(
                      '${w.name}  (${w.bills} bill${w.bills == 1 ? '' : 's'}'
                      '${w.guests > 0 ? ', ${w.guests} guests' : ''}'
                      '${w.voidedItems > 0 ? ', ${formatQty(w.voidedItems)} voided' : ''})',
                      formatMoneyParts(w.amount, cur)),
              ],
              const Divider(),
              const _SectionTitle('Items sold'),
              Text(
                  r.items.isEmpty
                      ? 'Nothing sold.'
                      : '${r.items.length} item${r.items.length == 1 ? '' : 's'}, '
                          '${formatMoneyParts(r.itemsTotal, cur)} - print the list below.',
                  style: const TextStyle(fontSize: 12.5)),
              if (r.openBills.isNotEmpty) ...[
                const Divider(),
                _SectionTitle(r.closedAt == null
                    ? 'Bills open now'
                    : 'Bills still open at close'),
                for (final o in r.openBills)
                  Text(
                      '${o.orderNumber}  ·  ${o.table ?? 'Takeaway'}'
                      '${o.waiter == null ? '' : '  ·  ${o.waiter}'}'
                      '${o.billed && o.billedAmount != null ? '  ·  bill ${formatMoneyParts(o.billedAmount!, cur)}' : '  ·  not billed'}',
                      style: const TextStyle(fontSize: 12.5)),
                const Text('Not in this session\'s sales.',
                    style: TextStyle(fontSize: 11.5, color: AppColors.ink3)),
              ],
            ],
          ),
        ),
      ),
      actions: [
        if (printer)
          OrbixButton(
              label: 'Print items sold',
              icon: Icons.list_alt_outlined,
              kind: BtnKind.ghost,
              busy: _printing,
              onPressed: _printing ? null : _printItems),
        if (r.status.isReconciled)
          OrbixButton(
              label: 'Z-read copy',
              icon: Icons.print_outlined,
              kind: BtnKind.ghost,
              onPressed: _zReadCopy),
        OrbixButton(label: 'Close', onPressed: () => Navigator.pop(context)),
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
