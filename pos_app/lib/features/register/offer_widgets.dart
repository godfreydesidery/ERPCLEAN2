import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/money.dart';
import '../../l10n/l10n.dart';
import '../../state/basket_offers.dart';
import '../../state/cart_controller.dart';
import '../../widgets/ui.dart';

/// Prices the basket before payment (ERP ADR-0086). False, with the reason
/// shown, when it has no price to pay by.
Future<bool> basketPriced(BuildContext context, WidgetRef ref) async {
  final problem = await ref
      .read(basketOffersProvider.notifier)
      .ensure(maxAge: const Duration(minutes: 2));
  if (!context.mounted) return false;
  if (problem != null) showToast(context, problem);
  return problem == null;
}

/// What an offer, or a quantity price, does to a basket line.
class OfferNote extends StatelessWidget {
  const OfferNote(this.line, {super.key, this.padding = EdgeInsets.zero, this.color});
  final CartLine line;
  final EdgeInsets padding;
  final Color? color;

  static bool shownFor(CartLine line) {
    final q = line.quoted;
    return !line.voided && q != null && (q.hasOffer || q.isQuantityPrice);
  }

  @override
  Widget build(BuildContext context) {
    if (!shownFor(line)) return const SizedBox.shrink();
    final q = line.quoted!;
    const style = TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: AppColors.payD);
    return Container(
      key: Key('offer-${line.localId}'),
      color: color,
      padding: padding.add(const EdgeInsets.symmetric(vertical: 3)),
      child: Row(
        children: [
          const Icon(Icons.local_offer_outlined, size: 14, color: AppColors.payD),
          const SizedBox(width: 6),
          Expanded(
            child: Text(q.hasOffer ? q.offerName! : context.l10n.offerBuyMany,
                maxLines: 2, overflow: TextOverflow.ellipsis, style: style),
          ),
          if (q.hasOffer) ...[
            const SizedBox(width: 8),
            Text('− ${formatAmount(q.offerSaving)}', style: style),
          ],
        ],
      ),
    );
  }
}

/// Above the Pay button: what the customer saved, or why there is no price yet.
class OfferSummary extends ConsumerWidget {
  const OfferSummary({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final offers = ref.watch(basketOffersProvider);
    final cart = ref.watch(cartProvider);
    if (!offers.enabled || cart.isEmpty) return const SizedBox.shrink();
    final t = context.l10n;
    final quote = cart.quote;
    final rows = <(String, String, Color)>[
      if (quote == null)
        (offers.problem ?? t.offerChecking, '',
            offers.problem == null ? AppColors.ink3 : AppColors.danger)
      else ...[
        if (quote.offerSaving > 0)
          (t.offerYouSaved, formatAmount(quote.offerSaving), AppColors.payD),
        if (quote.billDiscountAmount > 0)
          (t.billDiscTitle, '− ${formatAmount(quote.billDiscountAmount)}', AppColors.payD),
      ],
    ];
    return Padding(
      padding: EdgeInsets.only(bottom: rows.isEmpty ? 0 : 6),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          for (final (label, amount, color) in rows)
            Row(
              children: [
                Expanded(
                  child: Text(label,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: color)),
                ),
                const SizedBox(width: 8),
                Text(amount, style: numStyle(weight: FontWeight.w800, color: color)),
              ],
            ),
        ],
      ),
    );
  }
}
