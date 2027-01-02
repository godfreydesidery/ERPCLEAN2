import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../models/enums.dart';
import '../models/pos.dart';
import '../models/session_report.dart';

/// POS session lifecycle (§08): open, view, x-read, payout, close, reconcile.
class SessionService {
  SessionService(this._api);
  final ApiClient _api;

  Future<PosSession> open(String tillUid, double openingFloat) async {
    final data = await _api.post('/pos/sessions',
        body: {'tillUid': tillUid, 'openingFloatAmount': openingFloat});
    return PosSession.fromJson(asMap(data));
  }

  Future<PosSession> getByUid(String uid) async =>
      PosSession.fromJson(asMap(await _api.get('/pos/sessions/uid/$uid')));

  /// Lists sessions for the company, newest first (the server orders them).
  ///
  /// [status] filters server-side — pass `'OPEN'` to look for a live shift. The
  /// filter is not optional in practice: an unfiltered page 0 is every session
  /// the company ever had, so once there are more than [size] of them the one
  /// OPEN row falls off the page and the shift looks lost.
  Future<List<PosSession>> list(
    String companyId, {
    String? status,
    int page = 0,
    int size = 50,
  }) async {
    final data = await _api.get('/pos/sessions', query: {
      'companyId': companyId,
      'status': status,
      'page': page,
      'size': size,
    });
    return asList(data, PosSession.fromJson);
  }

  /// Mid-shift X-read. Valid on an OPEN **and** a CLOSED session (P3 relaxed
  /// it), so an ended shift can still be examined; on a RECONCILED session the
  /// server points at the Z-read instead of producing a second, competing
  /// end-of-shift summary.
  Future<XRead> xRead(String uid) async =>
      XRead.fromJson(asMap(await _api.get('/pos/sessions/uid/$uid/x-read')));

  /// Re-reads the end-of-shift Z-read of an already-reconciled session (P3).
  ///
  /// Read-only and repeatable: it posts nothing and returns byte-for-byte what
  /// the reconciling call returned, so a reprint cannot drift from the document
  /// the cashier signed off. 409 while the session is not yet RECONCILED.
  Future<ZRead> zRead(String uid) async =>
      ZRead.fromJson(asMap(await _api.get('/pos/sessions/uid/$uid/z-read')));

  /// The X-read for an operator who does **not** hold `POS.SESSION.VIEW`,
  /// carrying the uid of the manager who approved it at the terminal.
  ///
  /// [authorisedByUid] comes from `POST /auth/verify-authority` (the manager
  /// typed their own username and password) and is **not a credential**: on its
  /// own it grants nothing. The server re-resolves it from scratch against the
  /// loaded session and refuses unless it names a real, active, different user
  /// who genuinely holds `POS.SESSION.RECONCILE` in that session's company. A
  /// forged or guessed uid buys nothing and is audited.
  ///
  /// It authorises exactly this one request — nothing is issued and nothing
  /// survives it, so the next report needs a fresh approval. Callers must
  /// therefore pass a uid they are about to throw away; see the note on
  /// `_approverUid` in `session_menu.dart` before "optimising" that.
  ///
  /// The same workflow rules as [xRead] apply: 409 once the session is
  /// RECONCILED, where the Z-read is the report to ask for.
  Future<XRead> xReadAuthorised(String uid,
      {required String authorisedByUid}) async {
    final data = await _api.post('/pos/sessions/uid/$uid/x-read/authorised',
        body: {'authorisedByUid': authorisedByUid});
    return XRead.fromJson(asMap(data));
  }

  /// The Z-read of a reconciled session for an operator who does not hold
  /// `POS.SESSION.VIEW`, on a manager's approval.
  ///
  /// See [xReadAuthorised] for what [authorisedByUid] is and is not. Read-only
  /// and repeatable exactly like [zRead]; 409 while the session is not yet
  /// RECONCILED.
  Future<ZRead> zReadAuthorised(String uid,
      {required String authorisedByUid}) async {
    final data = await _api.post('/pos/sessions/uid/$uid/z-read/authorised',
        body: {'authorisedByUid': authorisedByUid});
    return ZRead.fromJson(asMap(data));
  }

  /// Records a drawer payout. Returns the created row (K8) — it carries the GL
  /// journal uid, which is the only place that reference is ever visible.
  ///
  /// [reason] is now mandatory server-side (min 3 chars, trimmed).
  ///
  /// [authorisedByUid] (POS-05) is the uid a manager step-up returned; the
  /// server re-verifies it and names the manager on the audit record.
  Future<PosPayout> payout(
    String uid,
    PosPayoutType type,
    double amount,
    String? reason, {
    String? authorisedByUid,
  }) async {
    final data = await _api.post('/pos/sessions/uid/$uid/payouts', body: {
      'payoutType': type.wire,
      'amount': amount,
      'reason': reason,
      'authorisedByUid': ?authorisedByUid,
    });
    return PosPayout.fromJson(asMap(data));
  }

  /// Records a categorised business expense paid out of the drawer (K8, V94).
  ///
  /// [entryId] is the Idempotency-Key and MUST be stable for one expense entry:
  /// create it ONCE when the operator opens the expense form (with
  /// [ApiClient.newTxnId], exactly as `_PaymentSheet._txnId` does for a sale)
  /// and reuse the SAME value on every retry. A key regenerated per attempt
  /// defeats the mechanism completely — that is how two byte-identical POSTs
  /// produced two payouts and two journals, 2,468 posted for one 1,234 expense.
  ///
  /// Under a repeated key the server replays the ORIGINAL payout (200 with the
  /// same `uid` and `journalEntryUid`), so a retry after a lost response is
  /// safe and needs no confirmation dialog. A 409 means an earlier attempt
  /// under this key is still in flight: wait and re-read the payout list rather
  /// than entering the expense again.
  Future<PosPayout> recordExpense(
    String uid, {
    required double amount,
    required String category,
    required String reason,
    required String entryId,
    String? authorisedByUid,
  }) async {
    final data = await _api.post(
      '/pos/sessions/uid/$uid/expenses',
      body: {
        'amount': amount,
        'category': category,
        'reason': reason,
        'authorisedByUid': ?authorisedByUid,
      },
      idempotencyKey: entryId,
      xRequestId: entryId,
    );
    return PosPayout.fromJson(asMap(data));
  }

  /// Moves cash from the drawer to the till's safe (ERP ADR-0084 A-2).
  ///
  /// [entryId] is the Idempotency-Key: one per entry, the SAME on every retry,
  /// exactly as for [recordExpense].
  Future<SafeTransfer> safeDrop(
    String uid, {
    required double amount,
    required String entryId,
    String? note,
    String? authorisedByUid,
  }) =>
      _safeTransfer('/pos/sessions/uid/$uid/safe-drops',
          amount: amount, entryId: entryId, note: note, authorisedByUid: authorisedByUid);

  /// Moves cash from the safe to the drawer (ERP ADR-0084 A-3). The operator or
  /// [authorisedByUid] must hold `POS.SESSION.RECONCILE`. See [safeDrop] for
  /// [entryId].
  Future<SafeTransfer> topUp(
    String uid, {
    required double amount,
    required String entryId,
    String? note,
    String? authorisedByUid,
  }) =>
      _safeTransfer('/pos/sessions/uid/$uid/top-ups',
          amount: amount, entryId: entryId, note: note, authorisedByUid: authorisedByUid);

  Future<SafeTransfer> _safeTransfer(
    String path, {
    required double amount,
    required String entryId,
    String? note,
    String? authorisedByUid,
  }) async {
    final data = await _api.post(
      path,
      body: {
        'amount': amount,
        'note': ?note,
        'authorisedByUid': ?authorisedByUid,
      },
      idempotencyKey: entryId,
      xRequestId: entryId,
    );
    return SafeTransfer.fromJson(asMap(data));
  }

  /// The individual payouts of a session, oldest first (K8).
  Future<List<PosPayout>> listPayouts(String uid) async => asList(
      await _api.get('/pos/sessions/uid/$uid/payouts'), PosPayout.fromJson);

  /// What looks wrong in a count, before the shift is closed with it (ERP
  /// ADR-0092). A help, not a gate: when it cannot be asked there is nothing to
  /// warn about, and the close itself reports what is wrong.
  Future<List<CountWarning>> checkCount(
    String uid,
    double countedCash, {
    List<SessionCount>? counts,
  }) async {
    try {
      return asList(
          await _api.post('/pos/sessions/uid/$uid/count-check', body: {
            'countedCashAmount': countedCash,
            'counts': ?counts?.map((c) => c.toJson()).toList(),
          }),
          CountWarning.fromJson);
    } on ApiException {
      return const [];
    }
  }

  /// The cash the last shift counted on [tillUid] and nobody banked since. Null
  /// when there is none or it cannot be asked (an older server).
  Future<double?> lastTillCount(String tillUid) async {
    try {
      final data =
          await _api.get('/pos/sessions/last-count', query: {'tillUid': tillUid});
      return data is Map ? asNum(data['countedCashAmount']) : null;
    } on ApiException {
      return null;
    }
  }

  /// [counts] (ERP ADR-0084 A-5) is left out when null: an older server gets
  /// the request it always had. Its CASH amount must equal [countedCash].
  Future<PosSession> close(
    String uid,
    double countedCash, {
    String? notes,
    List<SessionCount>? counts,
  }) async {
    final data = await _api.post('/pos/sessions/uid/$uid/close', body: {
      'countedCashAmount': countedCash,
      'notes': notes,
      'counts': ?counts?.map((c) => c.toJson()).toList(),
    });
    return PosSession.fromJson(asMap(data));
  }

  /// [varianceReason] (ERP ADR-0084 A-6) is left out when null.
  Future<ZRead> reconcile(String uid, {String? notes, String? varianceReason}) async {
    final data = await _api.post('/pos/sessions/uid/$uid/reconcile',
        body: {'notes': notes, 'varianceReason': ?varianceReason});
    return ZRead.fromJson(asMap(data));
  }

  /// Sessions open at any time between [from] and [to] (inclusive dates),
  /// newest first (ERP 2026-12-02+; 404 on an older server). Pass [tillUid]
  /// for one till, [branchUid] for one branch; the server applies the
  /// caller's branch scope either way. Needs `POS.SESSION.VIEW`.
  Future<List<SessionSearchRow>> search({
    required DateTime from,
    required DateTime to,
    String? tillUid,
    String? branchUid,
    int size = 50,
  }) async {
    final data = await _api.get('/pos/sessions/search', query: {
      'fromDate': _isoDate(from),
      'toDate': _isoDate(to),
      'tillUid': tillUid,
      'branchUid': branchUid,
      'page': 0,
      'size': size,
    });
    return asList(data, SessionSearchRow.fromJson);
  }

  /// Everything that happened in one session — the Z-read plus items sold,
  /// waiters and the bills left open (ERP 2026-12-02+; 404 on an older server).
  /// Read-only; any status (provisional until reconciled).
  Future<SessionReport> report(String uid) async => SessionReport.fromJson(
      asMap(await _api.get('/pos/sessions/uid/$uid/report')));

  static String _isoDate(DateTime d) =>
      '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}'
      '-${d.day.toString().padLeft(2, '0')}';
}
