import '../core/json.dart';
import 'sale.dart';
import 'sale_return.dart';

/// A completed exchange (ERP ADR-0080, `PosExchangeDto`): items came back and a
/// new sale went out in one step on the server, so either both exist or neither.
class PosExchange {
  const PosExchange({
    required this.itemReturn,
    required this.sale,
    required this.refundAmount,
    required this.newSaleTotal,
    required this.difference,
    required this.cashToHand,
  });

  final PosSaleReturn itemReturn;
  final SalesInvoice sale;

  /// What the returned items were worth; it is counted towards the new sale.
  final double refundAmount;
  final double newSaleTotal;

  /// New total less the refund: above 0 the customer paid this much more.
  final double difference;

  /// **The cash to hand the customer now** (0 when they paid the difference).
  final double cashToHand;

  factory PosExchange.fromJson(Map<String, dynamic> j) => PosExchange(
        itemReturn: PosSaleReturn.fromJson(asMap(j['itemReturn'])),
        sale: SalesInvoice.fromJson(asMap(j['sale'])),
        refundAmount: asNumOr(j['refundAmount']),
        newSaleTotal: asNumOr(j['newSaleTotal']),
        difference: asNumOr(j['difference']),
        cashToHand: asNumOr(j['cashToHand']),
      );
}
