import '../core/json.dart';
import '../core/session.dart';

/// The permission behind the approvals inbox and the approve/reject actions —
/// the same code the web inbox is gated on (`/admin/approvals/inbox`).
const kApprovalsDecide = 'APPROVALS.DECIDE';

/// Friendly names for the approval engine's document types. The engine keeps
/// the type as a free string (ADR-0022 D-1), so this mirrors the web's map
/// (`document-type.util.ts`); an unknown code is shown as it came.
const Map<String, String> kApprovalDocumentTypes = <String, String>{
  'PURCHASE_ORDER': 'Purchase order',
  'PURCHASE_REQUISITION': 'Purchase requisition',
  'RFQ': 'Request for quotation',
  'GOODS_RECEIPT': 'Goods receipt',
  'PURCHASE_RETURN': 'Purchase return',
  'QUOTATION': 'Quotation',
  'SALES_ORDER': 'Sales order',
  'DELIVERY': 'Delivery note',
  'SALES_RETURN': 'Sales return',
  'SALES_INVOICE': 'Sales invoice',
  'BLANKET_ORDER': 'Blanket order',
  'STANDING_ORDER': 'Standing order',
  'AP_BILL': 'Supplier bill',
  'PAYMENT_RUN': 'Payment run',
  'AR_INVOICE': 'AR invoice',
};

String approvalDocumentLabel(String code) =>
    kApprovalDocumentTypes[code] ?? code.replaceAll('_', ' ');

/// One step of an approval chain (`ApprovalRequestStepDto`).
class ApprovalStep {
  const ApprovalStep({
    required this.sequence,
    required this.approver,
    required this.status,
  });

  factory ApprovalStep.fromJson(Map<String, dynamic> j) => ApprovalStep(
        sequence: asIntOr(j['sequence']),
        approver: asStr(j['approverRoleName']) ??
            asStrOr(j['approverRoleCode']),
        status: asStrOr(j['status']),
      );

  final int sequence;

  /// The role that decides this step, by its friendly name when known.
  final String approver;

  /// PENDING, APPROVED, REJECTED or SKIPPED.
  final String status;
}

/// A request waiting in the inbox (`ApprovalRequestDto`).
class ApprovalRequest {
  const ApprovalRequest({
    required this.uid,
    required this.requestNumber,
    required this.documentType,
    required this.amount,
    required this.currency,
    required this.status,
    required this.steps,
    this.summary,
    this.submittedBy,
    this.submittedAt,
    this.branchName,
  });

  factory ApprovalRequest.fromJson(Map<String, dynamic> j) {
    final steps = asList(j['steps'], ApprovalStep.fromJson)
      ..sort((a, b) => a.sequence.compareTo(b.sequence));
    final summary = asStr(j['summary'])?.trim();
    return ApprovalRequest(
      uid: asStrOr(j['uid']),
      requestNumber: asStrOr(j['requestNumber']),
      documentType: asStrOr(j['documentType']),
      amount: asNum(j['amount']),
      currency: asStrOr(j['currency'], 'TZS'),
      status: asStrOr(j['status']),
      steps: steps,
      summary: summary == null || summary.isEmpty ? null : summary,
      submittedBy: asStr(j['submittedByName']),
      submittedAt: asStr(j['submittedAt']),
      branchName: asStr(j['branchName']),
    );
  }

  final String uid;
  final String requestNumber;
  final String documentType;

  /// The document's value; null when the server sent none.
  final double? amount;
  final String currency;
  final String status;
  final List<ApprovalStep> steps;
  final String? summary;

  /// Who sent it for approval, by name; null when the name cannot be read.
  final String? submittedBy;

  /// ISO instant.
  final String? submittedAt;
  final String? branchName;

  String get documentLabel => approvalDocumentLabel(documentType);

  /// The step waiting for a decision now — the one this user is asked about.
  ApprovalStep? get openStep {
    for (final s in steps) {
      if (s.status == 'PENDING') return s;
    }
    return null;
  }
}

/// A page of the inbox plus how many are waiting in all.
class ApprovalInbox {
  const ApprovalInbox({required this.requests, required this.total});

  final List<ApprovalRequest> requests;

  /// Every request waiting for this user, not just the ones on this page.
  final int total;
}

/// The approvals inbox: what is waiting for the signed-in user to decide.
///
/// `GET /approvals/requests/inbox` lists PENDING requests whose open step the
/// caller's roles may decide, in the active company (the server takes it from
/// the branch the app sends). Approve and reject act on that open step.
class ApprovalsService {
  ApprovalsService(this.session);

  final Session session;

  static const _base = '/approvals/requests';

  Future<ApprovalInbox> inbox({int size = 50}) async {
    final res = await session.api.getPage('$_base/inbox', query: {
      'page': 0,
      'size': size,
    });
    final rows = asList(res.data, ApprovalRequest.fromJson);
    return ApprovalInbox(
      requests: rows,
      total: asInt(res.meta['totalElements']) ?? rows.length,
    );
  }

  /// How many requests wait for this user — for the badge. One row is asked
  /// for: the count comes from the page's total.
  Future<int> pendingCount() async => (await inbox(size: 1)).total;

  /// Approve the open step. [comment] is optional.
  Future<ApprovalRequest> approve(String uid, {String? comment}) =>
      _decide(uid, 'approve', 'APPROVE', comment);

  /// Reject the open step, which ends the whole chain. The screen insists on
  /// a reason so the person who asked knows why.
  Future<ApprovalRequest> reject(String uid, {required String reason}) =>
      _decide(uid, 'reject', 'REJECT', reason);

  Future<ApprovalRequest> _decide(
    String uid,
    String path,
    String action,
    String? comment,
  ) async {
    final note = comment?.trim();
    final res = await session.api.post('$_base/uid/$uid/$path', body: {
      'action': action,
      'comment': note == null || note.isEmpty ? null : note,
    });
    return ApprovalRequest.fromJson(asMap(res));
  }
}
