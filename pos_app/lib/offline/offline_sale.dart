/// The rules of an offline sale (ERP ADR-0068 D-3), as pure functions so they
/// can be tested without a screen: what a basket may hold, which payments it
/// may take, what is recorded, and the receipt it prints.
library;

import 'dart:math' as math;

import '../core/money.dart';
import '../l10n/l10n.dart';
import '../models/enums.dart';
import '../models/offers.dart';
import '../models/pharmacy.dart';
import '../models/sale.dart';
import '../state/cart_controller.dart';
import 'offline_models.dart';

const double _eps = 0.0001;

/// Why [cart] cannot be sold offline, or null when it can.
///
/// Offline there is nobody to approve anything, so everything that needs a
/// manager or the server is out: a named or credit customer, a discount, and a
/// line the cache holds no server price for (the till never invents one).
String? offlineBasketProblem(CartState cart) {
  final t = L10n.ui;
  if (cart.isEmpty) return t.offCtlBasketEmpty;
  final customer = cart.customer;
  if (customer == null || !customer.isWalkIn) {
    return t.offCtlWalkInOnly;
  }
  for (final l in cart.activeLines) {
    // ERP ADR-0078: only the server knows whether that very unit is in stock.
    if (l.product.needsSerials) {
      return t.serialNotOffline(l.product.name);
    }
    if (l.product.medicineClass == MedicineClass.controlled) {
      return t.pharmControlledNotOffline(l.product.name);
    }
    if (l.lineDiscountAmount > 0) {
      return t.offCtlNoDiscount(l.product.name);
    }
    if (cart.billDiscount != null) return t.billDiscNotOffline;
    if (l.unitPricePreview == null) {
      return t.offCtlNoSavedPrice(l.product.name);
    }
  }
  return null;
}

/// What the cashier is told when a payment type needs its reference.
String offlineReferenceLabel(TenderType t) => switch (t) {
      TenderType.mobileMoney => 'mobile money transaction reference',
      TenderType.card => 'card approval number',
      _ => 'reference',
    };

/// The whole "Enter the …" prompt for a payment type's reference, in the
/// screen language (one sentence per type: Swahili word order differs).
String offlineReferencePrompt(TenderType t) => switch (t) {
      TenderType.mobileMoney => L10n.ui.offCtlEnterMobileRef,
      TenderType.card => L10n.ui.offCtlEnterCardApproval,
      _ => L10n.ui.offCtlEnterReference,
    };

/// Why [tenders] cannot settle [due] offline, or null when they can.
///
/// Cash, mobile money and card only; mobile money and card each need their
/// reference (the server holds a sale without one); only cash gives change, so
/// the other types together may not exceed what is due.
String? offlineTenderProblem(double due, List<OfflineTender> tenders) {
  final tr = L10n.ui;
  if (tenders.isEmpty) return tr.offCtlAddPayment;
  for (final t in tenders) {
    if (!kOfflineTenders.contains(t.type)) {
      return tr.offCtlTenderTypes;
    }
    if (t.amount <= 0) return tr.offCtlTenderAmount;
    if (offlineTenderNeedsReference(t.type) && (t.reference?.trim().isEmpty ?? true)) {
      return offlineReferencePrompt(t.type);
    }
    if ((t.reference?.trim().length ?? 0) > 80) {
      return tr.offCtlReferenceTooLong;
    }
  }
  final total = tenders.fold(0.0, (s, t) => s + t.amount);
  final nonCash = tenders
      .where((t) => t.type != TenderType.cash)
      .fold(0.0, (s, t) => s + t.amount);
  if (nonCash > due + _eps) {
    return tr.offCtlOnlyCashChange(formatAmount(due));
  }
  if (total + _eps < due) return tr.offCtlStillToPay(formatAmount(due - total));
  return null;
}

/// Change owed to the customer: whatever was handed over beyond [due].
double offlineChange(double due, List<OfflineTender> tenders) =>
    math.max(0, tenders.fold(0.0, (s, t) => s + t.amount) - due);

/// The payments the sale RECORDS: cash is reduced by the change given, so the
/// payments add up to the sale and the server books no over-payment.
List<OfflineTender> recordedTenders(double due, List<OfflineTender> tendered) {
  var change = offlineChange(due, tendered);
  final out = <OfflineTender>[];
  for (final t in tendered.reversed) {
    if (t.type == TenderType.cash && change > _eps) {
      final take = math.min(change, t.amount);
      change -= take;
      final left = t.amount - take;
      if (left > _eps) out.add(OfflineTender(type: t.type, amount: left, reference: t.reference));
      continue;
    }
    out.add(t);
  }
  return out.reversed.toList();
}

/// The basket's lines at the prices it shows — each one the server's cached
/// answer, with that price list's VAT stance.
List<OfflineLine> offlineLinesFrom(CartState cart) => [
      for (final l in cart.activeLines)
        OfflineLine(
          productId: l.product.id,
          productUid: l.product.uid,
          productCode: l.product.code,
          productName: l.product.name,
          unitId: l.unit.id,
          unitName: l.unit.name,
          quantity: _tillOffer(l)?.quantity ?? l.quantity,
          unitPrice: l.unitNetPrice ?? l.unitPricePreview!,
          priceInclusive: l.unitNetPrice == null,
          vatFraction: l.vatFraction,
          vatStatus: l.product.vatStatus,
          saleAmount: l.saleAmount,
          offerUid: _tillOffer(l)?.offerUid,
          offerName: _tillOffer(l)?.offerName,
          offerDiscount: _tillOffer(l)?.offerDiscount ?? 0,
        ),
    ];

/// The price-off this till put on [l] itself; a server's quote names no uid.
QuotedLine? _tillOffer(CartLine l) => l.quoted?.offerUid == null ? null : l.quoted;

/// The total the customer is shown for [lines], rounded per line.
double offlineGross(List<OfflineLine> lines, int minorUnits) =>
    lines.fold(0.0, (s, l) => s + l.amounts(minorUnits).gross);

/// The printed receipt of an offline sale. It is marked OFFLINE and numbered
/// with the offline number until the sale has synced (then the journal copy
/// gets the real invoice number, and still prints the OFFLINE mark).
Receipt offlineReceipt(
  OfflineSale sale, {
  required List<OfflineTender> tendered,
  required int minorUnits,
}) {
  var net = 0.0, vat = 0.0, gross = 0.0;
  final lines = <InvoiceLine>[];
  for (var i = 0; i < sale.lines.length; i++) {
    final l = sale.lines[i];
    final a = l.amounts(minorUnits);
    net += a.net;
    vat += a.vat;
    gross += a.gross;
    lines.add(InvoiceLine(
      lineNo: i + 1,
      productCode: l.productCode,
      productName: l.productName,
      unitName: l.unitName,
      quantity: l.quantity,
      unitPriceAmount: l.priceInclusive
          ? l.unitPrice
          : roundMinor(l.unitPrice * (1 + l.vatFraction), minorUnits),
      lineDiscountAmount: l.offerDiscount,
      offerName: l.offerName,
      offerDiscount: l.offerDiscount,
      netAmount: a.net,
      vatAmount: a.vat,
      grossAmount: a.gross,
      vatRate: l.vatFraction,
      vatStatus: VatStatus.fromWire(l.vatStatus),
    ));
  }
  // The service charge is its own line, as the server books it (ADR-0085).
  final r = sale.restaurant;
  if (r != null && r.serviceChargeAmount > 0) {
    final charge = r.serviceChargeAmount;
    final chargeNet = roundMinor(charge / (1 + r.chargeVatFraction), minorUnits);
    net += chargeNet;
    vat += charge - chargeNet;
    gross += charge;
    lines.add(InvoiceLine(
      lineNo: lines.length + 1,
      productCode: '',
      productName: r.chargeName,
      unitName: '',
      quantity: 1,
      unitPriceAmount: charge,
      lineDiscountAmount: 0,
      netAmount: chargeNet,
      vatAmount: roundMinor(charge - chargeNet, minorUnits),
      grossAmount: charge,
      vatRate: r.chargeVatFraction,
      vatStatus: VatStatus.fromWire(r.chargeVatStatus),
    ));
  }
  final change = offlineChange(sale.grossTotal, tendered);
  var changePlaced = false;
  final payments = <InvoicePayment>[];
  for (final t in tendered) {
    final carriesChange = !changePlaced && t.type == TenderType.cash && change > _eps;
    if (carriesChange) changePlaced = true;
    payments.add(InvoicePayment(
      tenderType: t.type,
      amount: t.amount,
      changeAmount: carriesChange ? change : 0,
      reference: t.reference,
    ));
  }
  return Receipt(
    invoice: SalesInvoice(
      id: '',
      uid: 'offline:${sale.idempotencyKey}',
      invoiceNumber: sale.offlineNumber,
      status: InvoiceStatus.finalised,
      customerId: sale.customerId,
      customerName: sale.customerName,
      agentName: null,
      currency: sale.currency,
      netTotalAmount: roundMinor(net, minorUnits),
      vatTotalAmount: roundMinor(vat, minorUnits),
      grossTotalAmount: roundMinor(gross, minorUnits),
      taxSummary: null,
      finalisedAt: sale.soldAt,
      notes: sale.notes,
      createdByName: sale.cashierName,
      soldOffline: true,
      offlineNumber: sale.offlineNumber,
      offerSaving: sale.lines.fold(0.0, (s, l) => s + l.offerSaving(minorUnits)),
    ),
    lines: lines,
    payments: payments,
    clientTxnId: sale.idempotencyKey,
    tenderedAmount: sale.cashTendered,
  );
}
