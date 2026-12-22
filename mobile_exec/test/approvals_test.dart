// The approvals inbox reads the engine's DTO as the web inbox does: ids and
// step numbers may arrive as strings, an unknown document type stays readable,
// and the open step is the one waiting for a decision.
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/services/approvals_service.dart';

void main() {
  test('reads a request, steps in order, open step found', () {
    final r = ApprovalRequest.fromJson(const {
      'uid': 'A1',
      'requestNumber': 'APR-1',
      'documentType': 'PURCHASE_ORDER',
      'amount': '250000.00',
      'currency': 'TZS',
      'status': 'PENDING',
      'summary': '  ',
      'submittedByName': 'Neema',
      'steps': [
        {'sequence': '2', 'approverRoleCode': 'GM', 'status': 'PENDING'},
        {
          'sequence': '1',
          'approverRoleCode': 'PM',
          'approverRoleName': 'Procurement Manager',
          'status': 'APPROVED',
        },
      ],
    });

    expect(r.amount, 250000);
    expect(r.documentLabel, 'Purchase order');
    expect(r.summary, isNull, reason: 'a blank summary is no summary');
    expect(r.steps.map((s) => s.sequence), [1, 2]);
    expect(r.steps.first.approver, 'Procurement Manager');
    expect(r.openStep?.approver, 'GM', reason: 'falls back to the role code');
  });

  test('an unknown document type is shown, not dropped', () {
    expect(approvalDocumentLabel('STOCK_WRITE_OFF'), 'STOCK WRITE OFF');
  });

  test('a request with no amount keeps it null, not zero', () {
    final r = ApprovalRequest.fromJson(const {'uid': 'A2', 'steps': []});
    expect(r.amount, isNull);
    expect(r.openStep, isNull);
  });
}
