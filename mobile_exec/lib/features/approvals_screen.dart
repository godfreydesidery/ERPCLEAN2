import 'package:flutter/material.dart';

import '../app/app_scope.dart';
import '../app/format.dart';
import '../app/theme.dart';
import '../core/api/api_exception.dart';
import '../services/approvals_service.dart';
import '../widgets/async_view.dart';
import '../widgets/common.dart';
import '../widgets/kit.dart';

/// The approvals inbox: purchase orders and other documents waiting for the
/// signed-in user's decision (HQ-G04). Same endpoint and permission as the web
/// inbox; the server decides what this user may approve.
class ApprovalsScreen extends StatefulWidget {
  const ApprovalsScreen({super.key});

  @override
  State<ApprovalsScreen> createState() => _ApprovalsScreenState();
}

class _ApprovalsScreenState extends State<ApprovalsScreen> {
  final _view = GlobalKey<AsyncViewState<ApprovalInbox>>();

  Future<void> _open(ApprovalRequest r) async {
    final decided = await Navigator.of(context).push<bool>(
      MaterialPageRoute(builder: (_) => ApprovalDetailScreen(request: r)),
    );
    if (decided == true) _view.currentState?.reload();
  }

  @override
  Widget build(BuildContext context) {
    final scope = AppScope.of(context);
    final session = scope.session;
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(title: const Text('Approvals', style: HqText.title)),
      body: !session.can(kApprovalsDecide)
          ? const NoPermission(code: kApprovalsDecide)
          : AsyncView<ApprovalInbox>(
              key: _view,
              load: () => scope.approvals.inbox(),
              isEmpty: (d) => d.requests.isEmpty,
              emptyIcon: Icons.task_alt_rounded,
              emptyTitle: 'Nothing waiting for you',
              emptyDetail: 'Requests you can approve appear here.',
              builder: (context, data) {
                final rows = [...data.requests]..sort(
                    (a, b) => (a.submittedAt ?? '').compareTo(b.submittedAt ?? ''));
                return ListView(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
                  children: [
                    SectionLabel(
                      text: 'WAITING FOR YOU',
                      trailing: data.total > rows.length
                          ? '${rows.length} OF ${data.total}'
                          : '${data.total}',
                    ),
                    for (final r in rows) ...[
                      _RequestTile(request: r, onTap: () => _open(r)),
                      const SizedBox(height: 10),
                    ],
                    const SizedBox(height: 10),
                    AsOfLine(
                      asOf: 'Oldest first',
                      coverage: '${session.companyName ?? 'This company'}'
                          ' · every branch you approve for',
                    ),
                  ],
                );
              },
            ),
    );
  }
}

class _RequestTile extends StatelessWidget {
  const _RequestTile({required this.request, required this.onTap});

  final ApprovalRequest request;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final r = request;
    final who = [
      if (r.submittedBy != null && r.submittedBy!.isNotEmpty) r.submittedBy!,
      if (r.branchName != null && r.branchName!.isNotEmpty) r.branchName!,
      when(r.submittedAt),
    ].join(' · ');
    return HqCard(
      onTap: onTap,
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  '${r.documentLabel} · ${r.requestNumber}',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 14.5,
                    fontWeight: FontWeight.w700,
                    color: HqColors.ink,
                  ),
                ),
                if (r.summary != null) ...[
                  const SizedBox(height: 2),
                  Text(
                    r.summary!,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: HqText.body,
                  ),
                ],
                const SizedBox(height: 4),
                Text(who,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: HqText.tiny),
              ],
            ),
          ),
          const SizedBox(width: 10),
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 130),
            child: Amount(
              r.amount == null ? '—' : _money(r.amount!, r.currency),
              alignment: Alignment.centerRight,
              style: const TextStyle(
                fontSize: 14.5,
                fontWeight: FontWeight.w700,
                color: HqColors.ink,
              ),
            ),
          ),
          const SizedBox(width: 4),
          const Icon(Icons.chevron_right, color: HqColors.ink3),
        ],
      ),
    );
  }
}

/// "TZS 1,250,000", or the amount in its own currency when it is not TZS.
String _money(double v, String currency) =>
    currency.isEmpty || currency == 'TZS'
        ? tzs(v)
        : '$currency ${groupDigits(v, decimals: 2)}';

/// One request, with Approve and Reject. A rejection needs a reason.
class ApprovalDetailScreen extends StatefulWidget {
  const ApprovalDetailScreen({super.key, required this.request});

  final ApprovalRequest request;

  @override
  State<ApprovalDetailScreen> createState() => _ApprovalDetailScreenState();
}

class _ApprovalDetailScreenState extends State<ApprovalDetailScreen> {
  final _note = TextEditingController();
  bool _busy = false;

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  Future<bool> _confirm(String title, String body, String action) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Text(body),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: hqInlineButton,
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(action),
          ),
        ],
      ),
    );
    return ok ?? false;
  }

  Future<void> _decide({required bool approve}) async {
    final r = widget.request;
    final note = _note.text.trim();
    if (!approve && note.isEmpty) {
      _snack('Write the reason for rejecting, so ${r.submittedBy ?? 'the '
          'requester'} knows what to change.');
      return;
    }
    final ok = approve
        ? await _confirm('Approve ${r.requestNumber}?',
            '${r.documentLabel} for ${r.amount == null ? 'no amount' : _money(r.amount!, r.currency)}.',
            'Approve')
        : await _confirm('Reject ${r.requestNumber}?',
            'Rejecting ends the approval. The requester sees your reason.',
            'Reject');
    if (!ok || !mounted) return;

    final service = AppScope.of(context).approvals;
    setState(() => _busy = true);
    try {
      if (approve) {
        await service.approve(r.uid, comment: note);
      } else {
        await service.reject(r.uid, reason: note);
      }
      if (!mounted) return;
      await showDoneSheet(
        context,
        title: approve ? 'Approved' : 'Rejected',
        detail: '${r.documentLabel} ${r.requestNumber}',
      );
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) _snack(e.message, bad: true);
    } catch (_) {
      if (mounted) _snack('That did not go through. Try again.', bad: true);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _snack(String message, {bool bad = false}) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        behavior: SnackBarBehavior.floating,
        backgroundColor: bad ? HqColors.bad : HqColors.ink,
        content: Text(message),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final r = widget.request;
    final open = r.openStep;
    return Scaffold(
      backgroundColor: HqColors.bg,
      appBar: AppBar(title: Text(r.requestNumber, style: HqText.title)),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(20, 8, 20, 28),
        children: [
          HqCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(r.documentLabel.toUpperCase(), style: HqText.section),
                const SizedBox(height: 8),
                Amount(
                  r.amount == null ? '—' : _money(r.amount!, r.currency),
                  style: const TextStyle(
                    fontSize: 28,
                    fontWeight: FontWeight.w700,
                    color: HqColors.ink,
                  ),
                ),
                if (r.summary != null) ...[
                  const SizedBox(height: 8),
                  Text(r.summary!, style: HqText.body),
                ],
                const SizedBox(height: 8),
                const Divider(height: 1),
                FigureRow(label: 'Request', value: r.requestNumber),
                FigureRow(label: 'Asked by', value: r.submittedBy ?? '—'),
                FigureRow(label: 'Sent', value: when(r.submittedAt)),
                if (r.branchName != null)
                  FigureRow(label: 'Branch', value: r.branchName!),
              ],
            ),
          ),
          if (r.steps.isNotEmpty) ...[
            const SizedBox(height: 22),
            const SectionLabel(text: 'APPROVAL STEPS'),
            HqCard(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
              child: Column(
                children: [
                  for (final s in r.steps)
                    FigureRow(
                      label: '${s.sequence}. ${s.approver}',
                      value: identical(s, open)
                          ? 'Waiting for you'
                          : _stepStatus(s.status),
                      valueColor: identical(s, open)
                          ? HqColors.warn
                          : s.status == 'APPROVED'
                              ? HqColors.good
                              : s.status == 'REJECTED'
                                  ? HqColors.bad
                                  : HqColors.ink2,
                    ),
                ],
              ),
            ),
          ],
          const SizedBox(height: 22),
          HqField(
            label: 'Note',
            hint: 'Optional when approving, needed to reject',
            controller: _note,
            maxLines: 3,
          ),
          const SizedBox(height: 18),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: _busy ? null : () => _decide(approve: false),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: HqColors.bad,
                    side: const BorderSide(color: HqColors.bad),
                    minimumSize: const Size.fromHeight(48),
                  ),
                  icon: const Icon(Icons.close_rounded, size: 18),
                  label: const Text('Reject'),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: FilledButton.icon(
                  onPressed: _busy ? null : () => _decide(approve: true),
                  style: FilledButton.styleFrom(
                    minimumSize: const Size.fromHeight(48),
                  ),
                  icon: _busy
                      ? const SizedBox(
                          width: 16,
                          height: 16,
                          child: CircularProgressIndicator(
                              strokeWidth: 2, color: Colors.white),
                        )
                      : const Icon(Icons.check_rounded, size: 18),
                  label: const Text('Approve'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  static String _stepStatus(String s) => switch (s) {
        'APPROVED' => 'Approved',
        'REJECTED' => 'Rejected',
        'SKIPPED' => 'Skipped',
        'PENDING' => 'Waiting',
        _ => s,
      };
}
