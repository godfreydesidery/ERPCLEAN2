// Expenses in plain words (ERP ADR-0093). The server picks the ledger account.
//
//   kinds    GET  /cash/expenses/kinds      CASH.ENTRY.RECORD
//   record   POST /cash/expenses            CASH.ENTRY.RECORD
//   recent   GET  /cash/expenses            CASH.VIEW
//   paid from GET /cash/accounts/options    CASH.ENTRY.RECORD

import '../core/json.dart';
import '../core/session.dart';

/// May record an expense.
const kExpenseRecord = 'CASH.ENTRY.RECORD';

/// A choice in a list: what it was for, or where it was paid from.
class Choice {
  const Choice(this.id, this.label, {this.usual = false});
  final String id;
  final String label;

  /// Chosen already when the screen opens.
  final bool usual;
}

class Expense {
  const Expense({
    required this.kind,
    required this.what,
    required this.amount,
    required this.currency,
    required this.paidOn,
    required this.accountUid,
    required this.note,
  });

  factory Expense.fromJson(Map<String, dynamic> j) => Expense(
        kind: asStr(j['kind']),
        what: asStrOr(j['what']),
        amount: asNumOr(j['amount']),
        currency: asStrOr(j['currency'], 'TZS'),
        paidOn: asStrOr(j['paidOn']),
        accountUid: asStrOr(j['cashBankAccountUid']),
        note: asStrOr(j['note']),
      );

  /// Null when it was recorded on another expense account, on the web.
  final String? kind;
  final String what;
  final double amount;
  final String currency;
  final String paidOn;
  final String accountUid;
  final String note;
}

class ExpenseService {
  ExpenseService(this.session);
  final Session session;

  Future<List<Choice>> kinds() async => [
        for (final j in asList(
            await session.api.get('/cash/expenses/kinds'), (m) => m))
          Choice(asStrOr(j['kind']), asStrOr(j['label'])),
      ];

  /// Where money can be paid from. This branch's cash comes chosen.
  Future<List<Choice>> accounts() async {
    final rows = asList(
      await session.api.get('/cash/accounts/options',
          query: {'companyId': session.companyId}),
      (m) => m,
    );
    final here = rows.indexWhere((j) =>
        asStrOr(j['accountType']) == 'CASH' && asBool(j['inCurrentBranch']));
    final usual = here >= 0
        ? here
        : rows.indexWhere((j) => asBool(j['isDefault'] ?? j['default']));
    return [
      for (final (i, j) in rows.indexed)
        Choice(asStrOr(j['uid']), asStrOr(j['name']), usual: i == usual),
    ];
  }

  Future<List<Expense>> recent() async => asList(
        await session.api.get('/cash/expenses',
            query: {'companyId': session.companyId, 'limit': '10'}),
        Expense.fromJson,
      );

  Future<Expense> record({
    required String kind,
    required double amount,
    required DateTime paidOn,
    required String accountUid,
    required String note,
  }) async {
    final res = await session.api.post('/cash/expenses', body: {
      'companyUid': session.companyUid,
      'kind': kind,
      'amount': amount,
      'paidOn': paidOn.toIso8601String().substring(0, 10),
      'cashBankAccountUid': accountUid,
      if (note.isNotEmpty) 'note': note,
    });
    return Expense.fromJson(asMap(res));
  }
}
