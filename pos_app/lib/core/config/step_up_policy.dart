/// **The single place** that decides which till actions need a manager
/// standing at the terminal, and which permission each of them asks for.
///
/// Kept out of the screens on purpose. Scattering `if (needsManager)` through
/// the register, the session drawer and the receipt sheet is how a policy ends
/// up applied in two places out of three; here it is one table that can be read
/// in ten seconds and changed in one edit.
///
/// ## Choosing the permission code
///
/// A step-up is only a control if the person asking cannot satisfy it
/// themselves. Every code below is one the **CASHIER bundle does not hold**
/// (verified against `R__seed_permissions.sql`):
///
/// | code | held by |
/// |---|---|
/// | `SALES.INVOICE.VOID`      | SALES_MANAGER, BRANCH_MANAGER |
/// | `SALES.DISCOUNT.OVERRIDE` | SALES_MANAGER, BRANCH_MANAGER |
/// | `POS.SESSION.RECONCILE`   | supervisors only (explicitly withheld from CASHIER) |
/// | `SALES.CREDIT.OVERRIDE`   | SALES_MANAGER, BRANCH_MANAGER |
/// | `SALES.EXPIRED.OVERRIDE`  | SALES_MANAGER, BRANCH_MANAGER |
///
/// `POS.SALE.VOID` was the obvious-looking choice for a reversal and is the
/// wrong one: the CASHIER bundle holds it, so a cashier could approve their own
/// refund by retyping their own password. It is not used here.
///
/// Every code must exist in `R__seed_permissions.sql`. The server refuses an
/// unknown code outright — which reads to the operator as "that user is not
/// allowed to approve this action", i.e. a typo would look like a policy
/// decision. Add nothing to this table that has not been grepped for first.
///
/// ## The code must match the server's, both ways
///
/// A step-up is a two-sided contract, and only one side is in this file:
///
/// * the **approver's** code — what this table names — is re-checked server-side
///   after the approval travels on the business request (`saleReverse` →
///   `PosSaleServiceImpl.REVERSAL_AUTHORITY_PERMISSION`, `discountOverride` →
///   `DiscountAuthorisationGuard.DISCOUNT_OVERRIDE_PERMISSION`, `creditOverride`
///   → `SalesInvoiceServiceImpl` finalise, which re-verifies the sale's
///   `creditAuthorisedByUid` through `StepUpAuthService.verifyAuthoriserUid`, `xRead` /
///   `zReadPrint` → the approver check behind
///   `POST /pos/sessions/uid/{uid}/x-read|z-read/authorised`). Naming a
///   different code here than the server re-checks means the manager types the
///   right password, is told "authorised", and the action is then refused — a
///   parity trap that reads to everyone at the till as a broken password.
/// * the **operator's** own gate on the endpoint is a separate thing and stays
///   separate: a cashier reaches `/pos/sales/uid/{uid}/reverse` on
///   `POS.SALE.VOID` and supplies an approver; a supervisor reaches it on
///   `SALES.INVOICE.VOID` and is the approver.
///
/// ## What the client can and cannot enforce
///
/// Nothing here is a security control on its own. This app can be bypassed with
/// curl. Everything in this table therefore has a server-side counterpart that
/// re-verifies the approval against a real, active, **different** user who
/// genuinely holds the code — the client's job is to collect it and send it, not
/// to be trusted about it.
library;

import '../../l10n/l10n.dart';

/// A till action that can be put behind a manager approval.
enum GatedAction {
  /// Mid-shift drawer report, for an operator who cannot read it themselves.
  /// See [kStepUpPolicy] for who is asked and who is not.
  xRead,

  /// Printing the end-of-shift Z-read (including a reprint after the fact).
  zReadPrint,

  /// Reversing / refunding a finalised sale.
  saleReverse,

  /// Returning chosen items of a finalised sale for cash (ERP ADR-0072).
  saleReturn,

  /// A line discount the server has refused as above the company's ceiling.
  discountOverride,

  /// Settling a sale as complimentary (given away, V110).
  complimentary,

  /// Giving up on an unfinished sale whose outcome is still unknown.
  abandonUnfinishedSale,

  /// POS-05: cash paid out of the drawer (paid-out).
  payout,

  /// POS-05: a categorised till expense paid out of the drawer.
  expense,

  /// Cash moved from the drawer to the till's safe (ERP ADR-0084 A-2).
  safeDrop,

  /// Cash moved from the safe to the drawer (ERP ADR-0084 A-3).
  topUp,

  /// Cancel an item (or a whole order) already sent to the kitchen or bar.
  restaurantVoid,

  /// Move a table to another waiter (ADR-0067 D-2), when a waiter asks.
  restaurantTransfer,

  /// A sale put on a customer's account that goes over their credit limit
  /// (G-44). Never for an account on hold — that has no override at the till.
  creditOverride,

  /// Selling from a batch past its expiry date (ERP ADR-0083).
  expiredStock,

  /// Switch the till to offline selling while the server still answers
  /// (ERP ADR-0068 D-1). Only a manager's PASSWORD — never the 4-digit PIN.
  offlineSwitch,

  /// Taking the service charge off an order, or putting it back (ERP ADR-0085).
  serviceCharge,

  /// Tips paid to a waiter from the drawer (ERP ADR-0085 A-5).
  tipPayout,

  /// A booking deposit given back (ERP ADR-0085 C-2).
  depositRefund,

  /// The deposit of guests who did not come, kept (ERP ADR-0085 C-2).
  depositKeep,

  /// Giving up on a tip, deposit or rider entry that got no answer.
  abandonMoneyEntry,

  /// A pharmacist allows a prescription medicine without one (ERP ADR-0087).
  prescriptionOverride,

  /// The second person at the sale of a controlled medicine (ERP ADR-0087).
  controlledWitness,
}

/// How one [GatedAction] is treated.
class StepUpRule {
  const StepUpRule({
    required this.action,
    required this.requiresApproval,
    required this.permissionCode,
  });

  /// The action this rule is for (picks its title and purpose text).
  final GatedAction action;

  /// When false the action runs on the cashier's own permissions alone.
  final bool requiresApproval;

  /// The permission the approving user must genuinely hold. Must be seeded.
  final String permissionCode;

  /// Dialog title, in the screen language.
  String get title => titleIn(L10n.ui);

  /// One line telling the manager what they are approving, in the screen language.
  String get purpose => purposeIn(L10n.ui);

  /// Dialog title in the strings [t].
  String titleIn(AppLocalizations t) => switch (action) {
        GatedAction.xRead => t.stepUpXReadTitle,
        GatedAction.zReadPrint => t.stepUpZReadTitle,
        GatedAction.saleReverse => t.stepUpSaleReverseTitle,
        GatedAction.saleReturn => t.stepUpSaleReturnTitle,
        GatedAction.discountOverride => t.stepUpDiscountTitle,
        GatedAction.complimentary => t.stepUpComplimentaryTitle,
        GatedAction.creditOverride => t.stepUpCreditTitle,
        GatedAction.expiredStock => t.stepUpExpiredTitle,
        GatedAction.payout => t.stepUpPayoutTitle,
        GatedAction.expense => t.stepUpExpenseTitle,
        GatedAction.safeDrop => t.stepUpSafeDropTitle,
        GatedAction.topUp => t.stepUpTopUpTitle,
        GatedAction.restaurantVoid => t.stepUpRestaurantVoidTitle,
        GatedAction.restaurantTransfer => t.stepUpRestaurantTransferTitle,
        GatedAction.offlineSwitch => t.stepUpOfflineSwitchTitle,
        GatedAction.abandonUnfinishedSale => t.stepUpAbandonSaleTitle,
        GatedAction.serviceCharge => t.stepUpServiceChargeTitle,
        GatedAction.tipPayout => t.stepUpTipPayoutTitle,
        GatedAction.depositRefund => t.stepUpDepositRefundTitle,
        GatedAction.depositKeep => t.stepUpDepositKeepTitle,
        GatedAction.abandonMoneyEntry => t.stepUpAbandonMoneyTitle,
        GatedAction.prescriptionOverride => t.stepUpPrescriptionTitle,
        GatedAction.controlledWitness => t.stepUpWitnessTitle,
      };

  /// What the manager is approving, in the strings [t].
  String purposeIn(AppLocalizations t) => switch (action) {
        GatedAction.xRead => t.stepUpXReadPurpose,
        GatedAction.zReadPrint => t.stepUpZReadPurpose,
        GatedAction.saleReverse => t.stepUpSaleReversePurpose,
        GatedAction.saleReturn => t.stepUpSaleReturnPurpose,
        GatedAction.discountOverride => t.stepUpDiscountPurpose,
        GatedAction.complimentary => t.stepUpComplimentaryPurpose,
        GatedAction.creditOverride => t.stepUpCreditPurpose,
        GatedAction.expiredStock => t.stepUpExpiredPurpose,
        GatedAction.payout => t.stepUpPayoutPurpose,
        GatedAction.expense => t.stepUpExpensePurpose,
        GatedAction.safeDrop => t.stepUpSafeDropPurpose,
        GatedAction.topUp => t.stepUpTopUpPurpose,
        GatedAction.restaurantVoid => t.stepUpRestaurantVoidPurpose,
        GatedAction.restaurantTransfer => t.stepUpRestaurantTransferPurpose,
        GatedAction.offlineSwitch => t.stepUpOfflineSwitchPurpose,
        GatedAction.abandonUnfinishedSale => t.stepUpAbandonSalePurpose,
        GatedAction.serviceCharge => t.stepUpServiceChargePurpose,
        GatedAction.tipPayout => t.stepUpTipPayoutPurpose,
        GatedAction.depositRefund => t.stepUpDepositRefundPurpose,
        GatedAction.depositKeep => t.stepUpDepositKeepPurpose,
        GatedAction.abandonMoneyEntry => t.stepUpAbandonMoneyPurpose,
        GatedAction.prescriptionOverride => t.stepUpPrescriptionPurpose,
        GatedAction.controlledWitness => t.stepUpWitnessPurpose,
      };
}

/// The policy table.
///
/// **A rule here is only reached by someone who cannot do the thing alone.**
/// That is the whole shape of the X-read entry below, and it is worth spelling
/// out because the flag reads as if it were unconditional:
///
/// * An operator who holds `POS.SESSION.VIEW` reads their own X-read with **no
///   prompt at all** — the drawer calls the plain `GET` exactly as before. A
///   mid-shift X-read is a cashier's own self-check ("does my drawer agree with
///   the till before I go on break?"); it posts nothing, resets nothing, and
///   making a manager walk over for someone already allowed is a workflow
///   regression whose predictable result is that nobody checks their drawer.
/// * An operator who does **not** hold it used to see no X-read row whatsoever
///   (permission-denied rows are hidden), which shop owners read as the till
///   losing the feature after they deliberately withdrew the permission. For
///   them the row stays, and a manager's password at the terminal opens the
///   report for that ONE view — nothing is minted, nothing is cached, and the
///   next report asks again.
///
/// The **Z-read** is the shift's closing statement, the document a variance is
/// argued from, and reprintable after the fact — printing it takes a manager,
/// and its reprint reaches the report through the same two doors. A manager
/// who is signed in at the till already is that manager: the print gate skips
/// the prompt for someone holding the approver code, exactly as the refund
/// sheet does, or a one-manager shop could never print its own Z-read.
///
/// Both drawer reports therefore ask for the SAME approver code, so a manager
/// who can approve one can approve the other and the prompt never has to
/// explain a distinction the shop floor cannot see.
const Map<GatedAction, StepUpRule> kStepUpPolicy = {
  GatedAction.xRead: StepUpRule(
    action: GatedAction.xRead,
    requiresApproval: true,
    // Must equal the approver code the server re-checks on
    // POST /pos/sessions/uid/{uid}/x-read/authorised. `POS.SESSION.VIEW` would
    // be the wrong choice here even though it is what the plain GET wants: the
    // CASHIER bundle can hold it, so a cashier could approve their own report
    // by retyping their own password.
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  GatedAction.zReadPrint: StepUpRule(
    action: GatedAction.zReadPrint,
    requiresApproval: true,
    // Deliberately the same code as [GatedAction.xRead] — see the note above the
    // table. Also what the server re-checks on
    // POST /pos/sessions/uid/{uid}/z-read/authorised.
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  GatedAction.saleReverse: StepUpRule(
    action: GatedAction.saleReverse,
    requiresApproval: true,
    // Must equal PosSaleServiceImpl.REVERSAL_AUTHORITY_PERMISSION on the server: the reversal
    // carries the approver's uid and the server re-resolves it against this same code, so a drift
    // shows up at the till as "the manager was approved and the refund was refused anyway".
    permissionCode: 'SALES.INVOICE.VOID',
  ),
  GatedAction.saleReturn: StepUpRule(
    action: GatedAction.saleReturn,
    requiresApproval: true,
    // ADR-0072: the same authority as the reversal — PosSaleReturnServiceImpl re-checks the
    // approver's uid against PosSaleServiceImpl.REVERSAL_AUTHORITY_PERMISSION, which is this code.
    permissionCode: 'SALES.INVOICE.VOID',
  ),
  GatedAction.discountOverride: StepUpRule(
    action: GatedAction.discountOverride,
    requiresApproval: true,
    // Must equal DiscountAuthorisationGuard.DISCOUNT_OVERRIDE_PERMISSION on the server: the guard
    // re-checks this same code after the step-up, so a drift shows up at the till as "your own
    // manager may not approve this".
    permissionCode: 'SALES.DISCOUNT.OVERRIDE',
  ),
  GatedAction.complimentary: StepUpRule(
    action: GatedAction.complimentary,
    requiresApproval: true,
    // Must equal ComplimentaryAuthorisationGuard.PERMISSION (= SALES.DISCOUNT.OVERRIDE).
    permissionCode: 'SALES.DISCOUNT.OVERRIDE',
  ),
  GatedAction.creditOverride: StepUpRule(
    action: GatedAction.creditOverride,
    requiresApproval: true,
    // G-44: must equal the code SalesInvoiceServiceImpl's finalise re-checks for the sale's
    // creditAuthorisedByUid (StepUpAuthService.verifyAuthoriserUid). The CASHIER bundle does not
    // hold it, so a cashier cannot approve their own customer's credit.
    permissionCode: 'SALES.CREDIT.OVERRIDE',
  ),
  GatedAction.expiredStock: StepUpRule(
    action: GatedAction.expiredStock,
    requiresApproval: true,
    // The server re-checks this code for the line's expiredAuthorisedByUid.
    permissionCode: 'SALES.EXPIRED.OVERRIDE',
  ),
  GatedAction.prescriptionOverride: StepUpRule(
    action: GatedAction.prescriptionOverride,
    requiresApproval: true,
    permissionCode: 'PHARMACY.PRESCRIPTION.OVERRIDE',
  ),
  GatedAction.controlledWitness: StepUpRule(
    action: GatedAction.controlledWitness,
    requiresApproval: true,
    permissionCode: 'PHARMACY.CONTROLLED.WITNESS',
  ),
  GatedAction.payout: StepUpRule(
    action: GatedAction.payout,
    requiresApproval: true,
    // Must equal PosSessionServiceImpl.PAYOUT_APPROVAL_PERMISSION: the payout carries the
    // approver's uid and the server re-resolves it against this same code.
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  GatedAction.expense: StepUpRule(
    action: GatedAction.expense,
    requiresApproval: true,
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  // ADR-0084 A-2 / A-3: a safe drop is approved exactly like a paid-out, and a
  // top-up always needs a holder of this code (the operator, or an approver).
  GatedAction.safeDrop: StepUpRule(
    action: GatedAction.safeDrop,
    requiresApproval: true,
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  GatedAction.topUp: StepUpRule(
    action: GatedAction.topUp,
    requiresApproval: true,
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  GatedAction.restaurantVoid: StepUpRule(
    action: GatedAction.restaurantVoid,
    requiresApproval: true,
    // Must equal RestaurantOrderServiceImpl.VOID_PERMISSION on the server: the void carries the
    // approver's uid and the server re-resolves it against this same code. The CASHIER bundle does
    // not hold it, so a cashier cannot approve their own void.
    permissionCode: 'RESTAURANT.ORDER.VOID',
  ),
  GatedAction.restaurantTransfer: StepUpRule(
    action: GatedAction.restaurantTransfer,
    requiresApproval: true,
    // Equal to the server's transfer authority (RestaurantOrderServiceImpl: VOID_PERMISSION).
    permissionCode: 'RESTAURANT.ORDER.VOID',
  ),
  GatedAction.offlineSwitch: StepUpRule(
    action: GatedAction.offlineSwitch,
    requiresApproval: true,
    // ADR-0068 D-1 / Appendix B: seeded for SALES_MANAGER and BRANCH_MANAGER, never CASHIER. The
    // till sends the approver's uid as the offline period's switchedByUid; the server records it.
    // The dialog asks for the manager's password: a PIN verifier falls to 10,000 guesses, and the
    // switch relaxes the rules for the whole till (D-7).
    permissionCode: 'POS.OFFLINE.SWITCH',
  ),
  GatedAction.abandonUnfinishedSale: StepUpRule(
    action: GatedAction.abandonUnfinishedSale,
    requiresApproval: true,
    permissionCode: 'SALES.INVOICE.VOID',
  ),
  // ADR-0085: "void authority" for the charge and the deposits, the payout code for tips.
  GatedAction.serviceCharge: StepUpRule(
    action: GatedAction.serviceCharge,
    requiresApproval: true,
    permissionCode: 'RESTAURANT.ORDER.VOID',
  ),
  GatedAction.tipPayout: StepUpRule(
    action: GatedAction.tipPayout,
    requiresApproval: true,
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
  GatedAction.depositRefund: StepUpRule(
    action: GatedAction.depositRefund,
    requiresApproval: true,
    permissionCode: 'RESTAURANT.ORDER.VOID',
  ),
  GatedAction.depositKeep: StepUpRule(
    action: GatedAction.depositKeep,
    requiresApproval: true,
    permissionCode: 'RESTAURANT.ORDER.VOID',
  ),
  GatedAction.abandonMoneyEntry: StepUpRule(
    action: GatedAction.abandonMoneyEntry,
    requiresApproval: true,
    permissionCode: 'POS.SESSION.RECONCILE',
  ),
};

/// The rule for [action]. Every action has one — the map is exhaustive.
StepUpRule stepUpRuleFor(GatedAction action) => kStepUpPolicy[action]!;
