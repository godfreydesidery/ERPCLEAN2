import '../core/api/api_client.dart';
import '../core/json.dart';
import '../models/dashboard.dart';
import '../models/sale.dart';
import '../models/sale_exchange.dart';
import '../models/sale_return.dart';

/// The POS sale path (§09): ring (with idempotency), whole-sale reverse, and the
/// invoice reads used to assemble/reprint a receipt without re-posting (G-8).
class SaleService {
  SaleService(this._api);
  final ApiClient _api;

  /// Rings a sale. [body] is the assembled `PosSaleRequest`. [idempotencyKey] is
  /// resent verbatim on an ambiguous retry so the server returns the original
  /// invoice instead of double-posting (PRIN-4); [xRequestId] correlates the
  /// attempts in the server log.
  Future<SalesInvoice> ring(
    Map<String, dynamic> body, {
    required String idempotencyKey,
    required String xRequestId,
  }) async {
    final data = await _api.post('/pos/sales',
        body: body, idempotencyKey: idempotencyKey, xRequestId: xRequestId);
    return SalesInvoice.fromJson(asMap(data));
  }

  /// Asks what became of the sale sent under [idempotencyKey] (K11).
  ///
  /// This is a READ. It never posts, never re-runs a business guard and stays
  /// valid after the session closes — so it can give the unfinished-sale prompt
  /// a terminal answer instead of another question.
  Future<PosSaleLookup> lookupByIdempotencyKey(String idempotencyKey) async {
    final data = await _api.get('/pos/sales/idempotency/$idempotencyKey');
    return PosSaleLookup.fromJson(asMap(data));
  }

  /// Reverses (voids) a whole POS sale while its session is still OPEN.
  /// Reverses revenue/VAT/cash + stock server-side.
  ///
  /// [authorisedByUid] is the uid a successful manager step-up returned. It is
  /// not decoration and it is not optional in practice: the server re-resolves
  /// it and refuses the refund unless it names a real, active user — someone
  /// OTHER than the cashier — who genuinely holds `SALES.INVOICE.VOID` in this
  /// invoice's company. Send null only when the signed-in user holds that
  /// authority themselves, in which case there is nobody to escalate to.
  Future<void> reverse(String invoiceUid, String reason,
      {String? authorisedByUid}) async {
    await _api.post('/pos/sales/uid/$invoiceUid/reverse', body: {
      'reason': reason,
      'authorisedByUid': ?authorisedByUid,
    });
  }

  // ----------------------------------------------------------------- item returns

  /// What can still be returned on [invoiceUid] and the returns already made
  /// (ERP ADR-0072). `returnable=false` comes with a friendly reason to show.
  Future<PosSaleReturns> getReturns(String invoiceUid) async =>
      PosSaleReturns.fromJson(
          asMap(await _api.get('/pos/sales/uid/$invoiceUid/returns')));

  /// [getReturns] for a sale rung on ANOTHER shift: [sessionUid] is the till's
  /// own open shift, which would pay the refund (ERP ADR-0080). While the
  /// company keeps the same-shift rule the server ignores it.
  Future<PosSaleReturns> getReturnsForShift(String invoiceUid,
          {required String sessionUid}) async =>
      PosSaleReturns.fromJson(asMap(await _api.get(
          '/pos/sales/uid/$invoiceUid/returns',
          query: {'sessionUid': sessionUid})));

  /// Exchanges items of [invoiceUid] for a new sale, saved together or not at
  /// all (ERP ADR-0080). [body] is `{items: <return>, sale: <PosSaleRequest>}`;
  /// [idempotencyKey] is held and resent exactly like a return's.
  Future<PosExchange> exchangeItems(
    String invoiceUid,
    Map<String, dynamic> body, {
    required String idempotencyKey,
  }) async {
    final data = await _api.post('/pos/sales/uid/$invoiceUid/exchanges',
        body: body, idempotencyKey: idempotencyKey, xRequestId: idempotencyKey);
    return PosExchange.fromJson(asMap(data));
  }

  /// Returns chosen items of a finalised POS sale and refunds them in CASH from
  /// the drawer. [body] is built by `buildReturnRequest`.
  ///
  /// [idempotencyKey] is generated once per attempt and resent verbatim when the
  /// outcome of an attempt is unknown (no answer / 5xx): the server then answers
  /// with the original return instead of refunding twice.
  Future<PosSaleReturn> returnItems(
    String invoiceUid,
    Map<String, dynamic> body, {
    required String idempotencyKey,
  }) async {
    final data = await _api.post('/pos/sales/uid/$invoiceUid/returns',
        body: body, idempotencyKey: idempotencyKey, xRequestId: idempotencyKey);
    return PosSaleReturn.fromJson(asMap(data));
  }

  /// One return, for reprinting its refund slip.
  Future<PosSaleReturn> getReturn(String returnUid) async =>
      PosSaleReturn.fromJson(asMap(await _api.get('/pos/returns/uid/$returnUid')));

  // ----------------------------------------------------------------- receipt reads

  Future<SalesInvoice> getInvoice(String uid) async =>
      SalesInvoice.fromJson(asMap(await _api.get('/sales-invoices/uid/$uid')));

  Future<List<InvoiceLine>> listLines(String uid) async => asList(
      await _api.get('/sales-invoices/uid/$uid/lines'), InvoiceLine.fromJson);

  Future<List<InvoicePayment>> listPayments(String uid) async => asList(
      await _api.get('/sales-invoices/uid/$uid/payments'),
      InvoicePayment.fromJson);

  /// Loads a full receipt (header + lines + payments) from a finalised invoice.
  Future<Receipt> loadReceipt(
    String invoiceUid, {
    required String clientTxnId,
    double? tenderedAmount,
  }) async {
    final invoice = await getInvoice(invoiceUid);
    final lines = await listLines(invoiceUid);
    final payments = await listPayments(invoiceUid);
    return Receipt(
      invoice: invoice,
      lines: lines,
      payments: payments,
      clientTxnId: clientTxnId,
      tenderedAmount: tenderedAmount,
    );
  }

  /// Today's till sales at [branchId] — POS sales finalised since the till's own
  /// local midnight, newest first, reversed ones included (ERP 1.10.2+).
  ///
  /// The day starts at the TILL's midnight, sent as an instant, so a server that
  /// keeps UTC still answers for the shop's calendar day.
  ///
  /// [page] counts from 0 (POS-G20: a busy day has more than one page). The
  /// list is a bare array, so a full page implies there may be more.
  Future<List<SalesInvoice>> listTodaysSales(
    String companyId, {
    required String branchId,
    DateTime? now,
    int page = 0,
    int size = 100,
  }) async {
    final local = (now ?? DateTime.now()).toLocal();
    final midnight = DateTime(local.year, local.month, local.day);
    final data = await _api.get('/sales-invoices', query: {
      'companyId': companyId,
      'branchId': branchId,
      'finalisedFrom': midnight.toUtc().toIso8601String(),
      'page': page,
      'size': size,
    });
    return asList(data, SalesInvoice.fromJson);
  }

  /// Finds till sales of any day whose receipt number or customer matches
  /// [query], newest first. The server's search covers the whole company, so the
  /// caller keeps only its own branch's till sales.
  Future<List<SalesInvoice>> searchSales(
    String companyId, {
    required String query,
    int page = 0,
    int size = 100,
  }) async {
    final data = await _api.get('/sales-invoices', query: {
      'companyId': companyId,
      'q': query,
      'page': page,
      'size': size,
    });
    return asList(data, SalesInvoice.fromJson);
  }

  /// The till's sales dashboard for [from]..[to] at the active branch
  /// (SALES.INVOICE.VIEW).
  Future<PosDashboard> dashboard(DateTime from, DateTime to) async {
    String day(DateTime d) =>
        '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';
    return PosDashboard.fromJson(asMap(await _api
        .get('/pos/dashboard', query: {'fromDate': day(from), 'toDate': day(to)})));
  }
}
