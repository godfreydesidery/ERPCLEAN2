// Wire enums mirroring the backend. Each carries its exact `wire` token (the
// JSON value) and a tolerant `fromWire`. The UI branches on these, never on
// free text.

import '../l10n/l10n.dart';
import 'offers.dart';
import 'pharmacy.dart';

/// `TenderType` — CASH / MOBILE_MONEY / CHEQUE / CARD (sales enums).
enum TenderType {
  cash('CASH', 'Cash'),
  mobileMoney('MOBILE_MONEY', 'Mobile'),
  cheque('CHEQUE', 'Cheque'),
  card('CARD', 'Card'),

  /// Given away (V110): needs a manager's discount approval; no money moves.
  complimentary('COMPLIMENTARY', 'Complimentary'),

  /// A booking deposit used on a bill (ERP ADR-0085 C-2). Put on the sale by the
  /// server only: it is read and printed here, never offered or sent.
  deposit('DEPOSIT', 'Deposit'),

  /// A gift voucher and customer points (ERP ADR-0086): put on the payment by
  /// their own buttons, never keyed as an amount.
  voucher('VOUCHER', 'Voucher'),
  points('POINTS', 'Points');

  const TenderType(this.wire, this.label);
  final String wire;

  /// English name — printed documents and English-only callers.
  final String label;

  /// The types a cashier can choose at payment.
  static const List<TenderType> selectable = [cash, mobileMoney, cheque, card, complimentary];

  /// The name in the strings [t] (on screen: `context.l10n` / `L10n.ui`).
  String labelIn(AppLocalizations t) => switch (this) {
        cash => t.enumLabelTenderCash,
        mobileMoney => t.enumLabelTenderMobile,
        cheque => t.enumLabelTenderCheque,
        card => t.enumLabelTenderCard,
        complimentary => t.enumLabelTenderComplimentary,
        deposit => t.enumLabelTenderDeposit,
        voucher => t.enumLabelTenderVoucher,
        points => t.enumLabelTenderPoints,
      };

  static TenderType fromWire(String? w) =>
      TenderType.values.firstWhere((t) => t.wire == w, orElse: () => cash);
}

/// `PosPayoutType` — REFUND / PAID_OUT / EXPENSE / SAFE_DROP. All subtract from
/// expected cash. EXPENSE is recorded only through the till-expense form and
/// SAFE_DROP only through the safe-drop form (each its own endpoint).
enum PosPayoutType {
  refund('REFUND', 'Refund'),
  paidOut('PAID_OUT', 'Paid out'),
  expense('EXPENSE', 'Expense'),

  /// Cash moved from the drawer to the till's safe (ERP ADR-0084 A-2).
  safeDrop('SAFE_DROP', 'Safe drop'),

  /// Tips given to a waiter from the drawer (ERP ADR-0085 A-5).
  tipPayout('TIP_PAYOUT', 'Tips paid to waiters'),

  /// A booking deposit given back in cash (ERP ADR-0085 C-2).
  depositRefund('DEPOSIT_REFUND', 'Deposits given back');

  const PosPayoutType(this.wire, this.label);
  final String wire;

  /// English name — printed documents and English-only callers.
  final String label;

  /// The name in the strings [t] (on screen: `context.l10n` / `L10n.ui`).
  String labelIn(AppLocalizations t) => switch (this) {
        refund => t.enumLabelPayoutRefund,
        paidOut => t.enumLabelPayoutPaidOut,
        expense => t.enumLabelPayoutExpense,
        safeDrop => t.enumLabelPayoutSafeDrop,
        tipPayout => t.enumLabelPayoutTips,
        depositRefund => t.enumLabelPayoutDepositRefund,
      };

  /// Unknown types fall back to PAID_OUT: a payout the client cannot name is
  /// still cash out of the drawer, and dropping it would make a printed
  /// breakdown stop adding up to the payouts total.
  static PosPayoutType fromWire(String? w) =>
      PosPayoutType.values.firstWhere((t) => t.wire == w, orElse: () => paidOut);
}

/// The machine-readable outcome of a refused `POST /pos/sales` (K11).
///
/// Until K11 every refusal was one 409 that meant four different things, so the
/// till armed a "pending sale" for a plain business rejection and blocked the
/// drawer with nothing actually in flight. These three are now distinguishable
/// by HTTP status, by the `X-Pos-Sale-Status` header, and by `data.code`.
/// The refusing rule's token for a sale refused because an item is not on the
/// branch's menu (ERP ADR-0073; `PosSaleServiceImpl.NOT_ON_BRANCH_MENU`).
const String kNotOnBranchMenu = 'NOT_ON_BRANCH_MENU';

/// Whether a refused sale may be offered the manager discount-approval path.
///
/// Only for an explicit business REJECTED while the basket in fact holds an
/// unapproved discount — and never when the server named another rule as the
/// reason: an item not sold at this branch is not cured by approving a
/// discount, so the cashier is shown the server's words and nothing else.
bool refusalOffersDiscountApproval({
  required PosSaleFlowStatus status,
  required String? errorCode,
  required bool hasUnapprovedDiscount,
}) =>
    status == PosSaleFlowStatus.rejected &&
    errorCode != kNotOnBranchMenu &&
    !isSoldOutRefusal(errorCode) &&
    !isCreditRefusal(errorCode) &&
    !isDispensingRefusal(errorCode) &&
    errorCode != kPriceChanged &&
    errorCode != kOffersOff &&
    hasUnapprovedDiscount;

/// The item is on today's sold-out list, or fewer are left than were asked for
/// (ERP ADR-0085 A-1). The message names the item and how many are left.
const String kSoldOut = 'SOLD_OUT';
const String kOnlyNLeft = 'ONLY_N_LEFT';

bool isSoldOutRefusal(String? errorCode) =>
    errorCode == kSoldOut || errorCode == kOnlyNLeft;

// G-44: the refusing rules of a sale put on the customer's account.

/// Not a credit-account customer (e.g. the walk-in).
const String kCreditWalkIn = 'CREDIT_WALK_IN';

/// The customer's account is on hold or stopped. No override at the till.
const String kCreditOnHold = 'CREDIT_ON_HOLD';

/// Over the credit limit — a manager may approve it (`SALES.CREDIT.OVERRIDE`).
const String kCreditLimitExceeded = 'CREDIT_LIMIT_EXCEEDED';

/// The manager approval sent with the sale did not check out.
const String kCreditApprovalRefused = 'CREDIT_APPROVAL_REFUSED';

/// True for any of the credit refusal tokens above.
bool isCreditRefusal(String? errorCode) =>
    errorCode != null && errorCode.startsWith('CREDIT_');

/// Whether a refused sale may be offered the manager credit-approval path:
/// an explicit REJECTED for being over the limit, or for an approval that did
/// not check out (a different manager may approve it).
bool refusalOffersCreditApproval({
  required PosSaleFlowStatus status,
  required String? errorCode,
}) =>
    status == PosSaleFlowStatus.rejected &&
    (errorCode == kCreditLimitExceeded || errorCode == kCreditApprovalRefused);

enum PosSaleFlowStatus {
  /// 409 — an earlier attempt under the SAME key has not finished. The only
  /// outcome for which a pending sale may be armed and retried.
  inFlight('IN_FLIGHT'),

  /// 422 — a business rule refused it and **nothing was written** (session
  /// closed, short tender, out of stock, below cost, age gate). Arming a
  /// pending sale here is the ghost-till defect.
  rejected('REJECTED'),

  /// 410 — the pending sale is too old to complete. Discard and ring again.
  staleReplay('STALE_REPLAY'),

  /// No usable token came back (an older server, or a non-sale failure).
  unknown('UNKNOWN');

  const PosSaleFlowStatus(this.wire);
  final String wire;

  /// Resolves the outcome from the server's token, falling back to the HTTP
  /// status.
  ///
  /// The status fallback matters for one real case: a server that predates K11
  /// answers a bare 409 for every refusal. Mapping that to [inFlight] keeps the
  /// old, cautious behaviour (never clear a slot we are unsure about) instead
  /// of silently adopting the new, riskier one against an old backend.
  static PosSaleFlowStatus resolve(String? code, int? statusCode) {
    for (final s in PosSaleFlowStatus.values) {
      if (s.wire == code) return s;
    }
    return switch (statusCode) {
      409 => inFlight,
      422 => rejected,
      410 => staleReplay,
      _ => unknown,
    };
  }
}

/// Verdict of `GET /pos/sales/idempotency/{key}` (K11) — the cheap read that
/// answers "did that sale actually post?" without re-running a single business
/// guard, and therefore still answers it long after the shift closed.
enum PosSaleLookupVerdict {
  /// The sale committed. The invoice reference is populated.
  posted('POSTED'),

  /// No marker exists, and the marker commits with the invoice — so nothing was
  /// recorded. Ring again **reusing the same key**: that closes the only race
  /// (an attempt committing at this instant), because the re-ring then finds
  /// the marker and returns the same invoice instead of creating a second sale.
  neverPosted('NEVER_POSTED'),

  /// A marker is reserved but unstamped — an attempt is genuinely in progress.
  unknown('UNKNOWN');

  const PosSaleLookupVerdict(this.wire);
  final String wire;

  static PosSaleLookupVerdict fromWire(String? w) => PosSaleLookupVerdict.values
      .firstWhere((v) => v.wire == w, orElse: () => unknown);
}

/// `PosSessionStatus` — OPEN -> CLOSED -> RECONCILED.
enum PosSessionStatus {
  open('OPEN'),
  closed('CLOSED'),
  reconciled('RECONCILED'),
  unknown('UNKNOWN');

  const PosSessionStatus(this.wire);
  final String wire;

  static PosSessionStatus fromWire(String? w) => PosSessionStatus.values
      .firstWhere((s) => s.wire == w, orElse: () => unknown);

  bool get isOpen => this == open;
  bool get isClosed => this == closed;
  bool get isReconciled => this == reconciled;

  /// Closed or reconciled: nothing can be sold on the shift any more.
  bool get isOver => isClosed || isReconciled;

  String labelIn(AppLocalizations t) => switch (this) {
        open => t.sessionStatusOpen,
        closed => t.sessionStatusClosed,
        reconciled => t.sessionStatusReconciled,
        unknown => '-',
      };
}

/// `InvoiceStatus` — DRAFT -> FINALISED -> VOID.
enum InvoiceStatus {
  draft('DRAFT'),
  finalised('FINALISED'),
  voided('VOID'),
  unknown('UNKNOWN');

  const InvoiceStatus(this.wire);
  final String wire;

  static InvoiceStatus fromWire(String? w) =>
      InvoiceStatus.values.firstWhere((s) => s.wire == w, orElse: () => unknown);

  bool get isFinalised => this == finalised;
  bool get isVoid => this == voided;
}

/// `VatStatus` — a line's VAT classification (STANDARD / ZERO_RATED / EXEMPT).
/// [unknown] covers receipts journalled before the field was carried.
enum VatStatus {
  standard('STANDARD'),
  zeroRated('ZERO_RATED'),
  exempt('EXEMPT'),
  unknown('UNKNOWN');

  const VatStatus(this.wire);
  final String wire;

  static VatStatus fromWire(String? w) =>
      VatStatus.values.firstWhere((s) => s.wire == w, orElse: () => unknown);
}

/// `UnitPriceStatus` — why a batch-resolved price is present or absent
/// (`POST /product-prices/resolve`, P2).
enum UnitPriceStatus {
  /// A price was found. `amount`/`currency` are populated.
  resolved('RESOLVED'),

  /// The product has no price row. `amount`/`currency` are null.
  noPrice('NO_PRICE'),

  /// The requested unit is neither the product's base unit nor one of its
  /// configured bulk packs.
  unitNotApplicable('UNIT_NOT_APPLICABLE'),

  unknown('UNKNOWN');

  const UnitPriceStatus(this.wire);
  final String wire;

  static UnitPriceStatus fromWire(String? w) =>
      UnitPriceStatus.values.firstWhere((s) => s.wire == w, orElse: () => unknown);

  bool get isResolved => this == resolved;
}

/// `RestrictedKind` — NONE / AGE_18 / AGE_21 (age-restriction gate, ADR-0044 D-3a).
enum RestrictedKind {
  none('NONE'),
  age18('AGE_18'),
  age21('AGE_21');

  const RestrictedKind(this.wire);
  final String wire;

  static RestrictedKind fromWire(String? w) =>
      RestrictedKind.values.firstWhere((s) => s.wire == w, orElse: () => none);

  bool get isRestricted => this != none;

  /// Minimum-age label for the acknowledgement prompt.
  String get ageLabel => switch (this) {
        age18 => '18+',
        age21 => '21+',
        none => '',
      };
}

/// The three OrbixPOS register verticals. Shared payment/receipt/session spine;
/// only the register changes (prototype README).
enum BusinessMode {
  supermarket('Supermarket', '🛒', 'Fast scanner-first grocery checkout'),
  pharmacy('Pharmacy', '💊', 'Dispensing with patient & Rx capture'),
  restaurant('Restaurant', '🍽', 'Table service with order tickets');

  const BusinessMode(this.label, this.glyph, this.blurb);
  final String label;
  final String glyph;
  final String blurb;

  /// [label] in the strings [t] (on screen: `context.l10n` / `L10n.ui`).
  String labelIn(AppLocalizations t) => switch (this) {
        supermarket => t.enumLabelModeSupermarket,
        pharmacy => t.enumLabelModePharmacy,
        restaurant => t.enumLabelModeRestaurant,
      };

  /// [blurb] in the strings [t].
  String blurbIn(AppLocalizations t) => switch (this) {
        supermarket => t.enumLabelModeSupermarketBlurb,
        pharmacy => t.enumLabelModePharmacyBlurb,
        restaurant => t.enumLabelModeRestaurantBlurb,
      };
}
