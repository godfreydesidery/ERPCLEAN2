// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for English (`en`).
class AppLocalizationsEn extends AppLocalizations {
  AppLocalizationsEn([String locale = 'en']) : super(locale);

  @override
  String get commonOk => 'OK';

  @override
  String get commonCancel => 'Cancel';

  @override
  String get commonClose => 'Close';

  @override
  String get commonSave => 'Save';

  @override
  String get commonBack => 'Back';

  @override
  String get sessionPleaseWait => 'Please wait…';

  @override
  String get commonRetry => 'Retry';

  @override
  String get commonTryAgain => 'Try again';

  @override
  String get commonYes => 'Yes';

  @override
  String get commonNo => 'No';

  @override
  String get commonSearch => 'Search';

  @override
  String get commonPrint => 'Print';

  @override
  String get commonReprint => 'Reprint';

  @override
  String get commonConfirm => 'Confirm';

  @override
  String get commonContinue => 'Continue';

  @override
  String get commonAdd => 'Add';

  @override
  String get commonRemove => 'Remove';

  @override
  String get commonEdit => 'Edit';

  @override
  String get commonDelete => 'Delete';

  @override
  String get commonDone => 'Done';

  @override
  String get commonApply => 'Apply';

  @override
  String get commonClear => 'Clear';

  @override
  String get commonRefresh => 'Refresh';

  @override
  String get commonLoading => 'Loading…';

  @override
  String get commonNoneOption => '— none —';

  @override
  String get languageEnglish => 'English';

  @override
  String get languageSwahili => 'Kiswahili';

  @override
  String get languageSectionTitle => 'Language';

  @override
  String get languageScreen => 'Screen language';

  @override
  String get languageReceipt => 'Receipt language';

  @override
  String get languageReceiptSameAsScreen => 'Same as the screen';

  @override
  String get languageReceiptHint =>
      'Receipts, kitchen and bar slips, bills and shift reports print in this language.';

  @override
  String get languageChanged => 'Language changed.';

  @override
  String get setupTitle => 'Setup & diagnostics';

  @override
  String get setupSubtitle =>
      'Point the till at your ERP server and receipt printer.';

  @override
  String get setupHostLabel => 'ERP host';

  @override
  String get setupHostHelp => 'The /api/v1 path is added automatically.';

  @override
  String get setupReachableUp => 'Reachable — ERP is UP.';

  @override
  String get setupReachableUnclear => 'Reached host, status unclear.';

  @override
  String get setupUnreachable => 'Could not reach the ERP at this host.';

  @override
  String get setupChoosePrinterFirst => 'Choose a printer first.';

  @override
  String setupTestSent(String printer) {
    return 'Test sent to $printer.';
  }

  @override
  String get setupTestPrintFailed => 'Could not print the test receipt.';

  @override
  String setupOfflineSalesWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$count offline sales are still waiting for the current server. Sync them before changing the server.',
      one:
          '1 offline sale is still waiting for the current server. Sync it before changing the server.',
    );
    return '$_temp0';
  }

  @override
  String get setupTestConnection => 'Test connection';

  @override
  String get setupReceiptPrinter => 'Receipt printer';

  @override
  String get setupPrinter => 'Printer';

  @override
  String get setupNoPairedPrinters =>
      'No paired printers. Pair the printer in Android\'s Bluetooth settings, allow \"Nearby devices\" for OrbixPOS, then open this screen again.';

  @override
  String get setupNoPrinters => 'No printers detected (Windows desktop only).';

  @override
  String get setupPaperWidth => 'Paper width';

  @override
  String get setupPaper58 => '58 mm · 32 cols';

  @override
  String get setupPaper80 => '80 mm · 48 cols';

  @override
  String get setupPrintMode => 'Print mode';

  @override
  String get setupModeThermal => 'Thermal (ESC/POS + cut)';

  @override
  String get setupModePlain => 'Plain text';

  @override
  String get setupKickDrawer => 'Open the cash drawer after each cash sale';

  @override
  String get setupDrawerEverySale => 'Open it for card and mobile sales too';

  @override
  String get setupAutoPrint => 'Print the receipt by itself after each sale';

  @override
  String get receiptViewDrawerFailed =>
      'The cash drawer did not open. Use its key.';

  @override
  String get setupTestPrint => 'Test print';

  @override
  String get enumLabelTenderCash => 'Cash';

  @override
  String get enumLabelTenderMobile => 'Mobile';

  @override
  String get enumLabelTenderCheque => 'Cheque';

  @override
  String get enumLabelTenderCard => 'Card';

  @override
  String get enumLabelTenderComplimentary => 'Complimentary';

  @override
  String get enumLabelPayoutRefund => 'Refund';

  @override
  String get enumLabelPayoutPaidOut => 'Paid out';

  @override
  String get enumLabelPayoutExpense => 'Expense';

  @override
  String get enumLabelPayoutSafeDrop => 'Safe drop';

  @override
  String get enumLabelModeSupermarket => 'Supermarket';

  @override
  String get enumLabelModePharmacy => 'Pharmacy';

  @override
  String get enumLabelModeRestaurant => 'Restaurant';

  @override
  String get enumLabelModeSupermarketBlurb =>
      'Fast scanner-first grocery checkout';

  @override
  String get enumLabelModePharmacyBlurb =>
      'Dispensing with patient & Rx capture';

  @override
  String get enumLabelModeRestaurantBlurb => 'Table service with order tickets';

  @override
  String get stepUpXReadTitle => 'Manager approval — X-read';

  @override
  String get stepUpXReadPurpose =>
      'Show the mid-shift drawer report for this session.';

  @override
  String get stepUpZReadTitle => 'Manager approval — Z-read';

  @override
  String get stepUpZReadPurpose =>
      'Print the end-of-shift Z-read for this session.';

  @override
  String get stepUpSaleReverseTitle => 'Manager approval — refund';

  @override
  String get stepUpSaleReversePurpose =>
      'Reverse this sale and return the money to the customer.';

  @override
  String get stepUpSaleReturnTitle => 'Manager approval — item return';

  @override
  String get stepUpSaleReturnPurpose =>
      'Take back the chosen items and give their money back in cash from the drawer.';

  @override
  String get stepUpDiscountTitle => 'Manager approval — discount';

  @override
  String get stepUpDiscountPurpose =>
      'Allow a discount larger than a cashier may give alone.';

  @override
  String get stepUpComplimentaryTitle => 'Manager approval — complimentary';

  @override
  String get stepUpComplimentaryPurpose =>
      'Give this away: nothing is paid, the cost goes to complimentary expense.';

  @override
  String get stepUpCreditTitle => 'Manager approval — over credit limit';

  @override
  String get stepUpCreditPurpose =>
      'Put this sale on the customer\'s account even though it takes them over their credit limit.';

  @override
  String get stepUpPayoutTitle => 'Manager approval — cash payout';

  @override
  String get stepUpPayoutPurpose => 'Take cash out of the drawer.';

  @override
  String get stepUpExpenseTitle => 'Manager approval — till expense';

  @override
  String get stepUpExpensePurpose =>
      'Pay a business expense out of the drawer.';

  @override
  String get stepUpSafeDropTitle => 'Manager approval — safe drop';

  @override
  String get stepUpSafeDropPurpose => 'Move cash from the drawer to the safe.';

  @override
  String get stepUpTopUpTitle => 'Manager approval — add float';

  @override
  String get stepUpTopUpPurpose => 'Move cash from the safe to the drawer.';

  @override
  String get stepUpRestaurantVoidTitle => 'Manager approval — void';

  @override
  String get stepUpRestaurantVoidPurpose =>
      'Cancel food or drinks the kitchen or bar has already been asked to make.';

  @override
  String get stepUpRestaurantTransferTitle => 'Manager approval — move table';

  @override
  String get stepUpRestaurantTransferPurpose =>
      'Move a table to another waiter, who then serves it and is credited with its bill.';

  @override
  String get stepUpOfflineSwitchTitle => 'Manager approval — sell offline';

  @override
  String get stepUpOfflineSwitchPurpose =>
      'The server still answers. Switch this till to offline selling anyway (it returns online by itself once the server answers quickly again).';

  @override
  String get stepUpAbandonSaleTitle =>
      'Manager approval — leave a sale unresolved';

  @override
  String get stepUpAbandonSalePurpose =>
      'Stop asking about a sale whose outcome is still unknown.';

  @override
  String get apiErrTimeout =>
      'The server did not respond in time. The request may or may not have completed.';

  @override
  String get apiErrNoConnection =>
      'Cannot reach the ERP. Check the connection and host.';

  @override
  String get apiErrBadCertificate => 'The server certificate was rejected.';

  @override
  String get apiErrCancelled => 'The request was cancelled.';

  @override
  String get apiErrUnreachable =>
      'Can\'t reach the ERP — check the connection.';

  @override
  String get apiErrRejected =>
      'The request was rejected. Please check the entry.';

  @override
  String get apiErrSessionExpired =>
      'Your session has expired. Please sign in again.';

  @override
  String get apiErrForbidden => 'You do not have permission for this action.';

  @override
  String get apiErrNotFound => 'Not found.';

  @override
  String get apiErrConflict => 'This conflicts with the current state.';

  @override
  String get apiErrUnsupportedFormat => 'Unsupported request format.';

  @override
  String get apiErrUnprocessable => 'The request could not be processed.';

  @override
  String get apiErrServer => 'The ERP had a server error. Please try again.';

  @override
  String apiErrHttp(String status) {
    return 'Something went wrong (HTTP $status).';
  }

  @override
  String get offCtlSignInFirst => 'Sign in first.';

  @override
  String get offCtlTillNotAllowed =>
      'This till is not allowed to sell offline.';

  @override
  String get offCtlServerAnswers => 'The server answers — sign in as usual.';

  @override
  String get offCtlSignInNotSeller =>
      'Offline sign-in is for people who run a till and sell.';

  @override
  String get offCtlOtherBranch =>
      'You last signed in at another branch, so you cannot sign in offline on this till.';

  @override
  String get offCtlNoCatalog =>
      'This till has no saved products or prices yet, so it cannot sell offline.';

  @override
  String get offCtlNoCatalogForBranch =>
      'This till has no saved products or prices for your branch yet, so it cannot sell offline.';

  @override
  String get offCtlTillOnline => 'The till is online.';

  @override
  String get offCtlQueueUnreadableNoNew =>
      'The offline sales stored on this device cannot be opened, so no new ones are taken. Ask your supervisor.';

  @override
  String get offCtlCapReached =>
      'This till has sold offline for 24 hours without reaching the server. Reconnect and sync before selling again.';

  @override
  String get offCtlNoWalkIn =>
      'No walk-in customer is saved on this till, so it cannot sell offline.';

  @override
  String get offCtlOpenShiftFirst => 'Open a shift first.';

  @override
  String get offCtlConfirmAge => 'Confirm the customer\'s age first.';

  @override
  String get offCtlOpenShiftOnline =>
      'The till is online: open the shift as usual.';

  @override
  String offCtlTillHasServerShift(String till, String holder) {
    return '$till already has a shift open on the server ($holder). An offline shift cannot be opened on it.';
  }

  @override
  String get offCtlSyncNeedsOnlineSignIn =>
      'Sign in online to send the offline sales.';

  @override
  String get offCtlQueueUnreadable =>
      'The offline sales stored on this device cannot be opened.';

  @override
  String get offCtlSyncFailed =>
      'The offline sales could not be sent. The till tries again by itself.';

  @override
  String offCtlSyncDeferred(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$count sales were made after the system became read-only for an overdue subscription. They stay on this till and are sent again once the subscription is paid.',
      one:
          '1 sale was made after the system became read-only for an overdue subscription. It stays on this till and is sent again once the subscription is paid.',
    );
    return '$_temp0';
  }

  @override
  String get offCtlSignedIn => 'Signed in offline.';

  @override
  String get offCtlSignInUnknown =>
      'Offline sign-in is only for people who signed in on this till while it was online in the last 14 days.';

  @override
  String offCtlSignInWrongTries(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'That is not correct. $count more tries before offline sign-in is locked for 15 minutes.',
      one:
          'That is not correct. 1 more try before offline sign-in is locked for 15 minutes.',
    );
    return '$_temp0';
  }

  @override
  String get offCtlSignInWrong => 'That is not correct.';

  @override
  String get offCtlSignInLocked =>
      'Too many wrong tries. Offline sign-in is locked for this user for 15 minutes.';

  @override
  String get offCtlSignInUnavailable =>
      'This device cannot open its offline sign-in data. Wait for the connection.';

  @override
  String get offCtlBasketEmpty => 'The basket is empty.';

  @override
  String get offCtlWalkInOnly =>
      'Offline sales are for the walk-in customer only. Switch the customer back to walk-in.';

  @override
  String offCtlNoDiscount(String product) {
    return 'Discounts cannot be given offline. Remove the discount on $product.';
  }

  @override
  String offCtlNoSavedPrice(String product) {
    return '$product has no saved price on this till, so it cannot be sold offline. Remove it.';
  }

  @override
  String get offCtlAddPayment => 'Add a payment.';

  @override
  String get offCtlTenderTypes =>
      'Offline sales take cash, mobile money or card only.';

  @override
  String get offCtlTenderAmount => 'Each payment needs an amount.';

  @override
  String get offCtlEnterMobileRef =>
      'Enter the mobile money transaction reference.';

  @override
  String get offCtlEnterCardApproval => 'Enter the card approval number.';

  @override
  String get offCtlEnterReference => 'Enter the reference.';

  @override
  String get offCtlReferenceTooLong =>
      'That reference is too long (80 characters at most).';

  @override
  String offCtlOnlyCashChange(String amount) {
    return 'Only cash gives change. Mobile money and card together cannot be more than $amount.';
  }

  @override
  String offCtlStillToPay(String amount) {
    return 'Still to pay: $amount.';
  }

  @override
  String get offCtlQueueCannotWrite =>
      'The offline sales stored on this device cannot be opened, so nothing new is written over them. Ask your supervisor.';

  @override
  String get offCtlHeldForReview => 'Held for a manager to review.';

  @override
  String get appCtlSignInAgain => 'Please sign in again.';

  @override
  String get appCtlServerBack =>
      'The server is back. Sign in to send the offline sales and carry on.';

  @override
  String get appCtlResumeCheckFailed =>
      'We couldn\'t check whether you already have a shift open. If your till shows as in use, open it again from the list below.';

  @override
  String get appCtlSessionEnded => 'Your session ended. Please sign in again.';

  @override
  String get appCtlStartupFailed =>
      'OrbixPOS could not finish starting. Check the server address in Server setup, then sign in. If this keeps happening, reinstall OrbixPOS with \"Reset this till\'s settings\" ticked.';

  @override
  String get appCtlQtyTooLarge =>
      'That quantity is too large — a line can hold at most 9,999. Check the number and key it again.';

  @override
  String get appCtlAmountZero => 'Enter an amount greater than zero.';

  @override
  String appCtlAmountNoPrice(String name) {
    return '$name has no price yet, so it cannot be sold by amount.';
  }

  @override
  String appCtlAmountTooSmall(String name) {
    return '$name: that amount is too small to sell.';
  }

  @override
  String get regAmountToggle => '= Amount';

  @override
  String get regSetAmount => 'Set amount';

  @override
  String appCtlWholeNumbersOnly(String unit) {
    return '$unit is sold in whole numbers only.';
  }

  @override
  String get appCtlParkedEmpty => 'Empty basket';

  @override
  String appCtlParkedMore(String first, int count) {
    return '$first + $count more';
  }

  @override
  String msgSubInvoiceOpen(String invoiceNo) {
    return 'Invoice $invoiceNo is open.';
  }

  @override
  String msgSubInvoiceOpenTotal(
    String invoiceNo,
    String currency,
    String amount,
  ) {
    return 'Invoice $invoiceNo ($currency $amount) is open.';
  }

  @override
  String msgSubTrialEnds(String date) {
    return 'Trial ends on $date.';
  }

  @override
  String msgSubDue(String date) {
    return 'Subscription due on $date.';
  }

  @override
  String get msgSubGraceSoon =>
      'Payment overdue. The system will become read-only soon.';

  @override
  String msgSubGraceOn(String date) {
    return 'Payment overdue. The system becomes read-only on $date.';
  }

  @override
  String get msgSubReadOnly =>
      'Your subscription is overdue, so the system is read-only: selling is paused, but you can still close the shift. Payment restores full access.';

  @override
  String get msgDebtEnterAmount => 'Enter the amount the customer is paying.';

  @override
  String get msgDebtTenderTypes =>
      'Take a debt payment in cash, mobile money or card.';

  @override
  String get msgDebtKeyMobileRef =>
      'Key the mobile money transaction reference.';

  @override
  String get msgCreditNeedsOnline =>
      'Credit and debt payments need the till to be online.';

  @override
  String get msgNoCreditAccount =>
      'This customer has no credit account, so they pay in full.';

  @override
  String get msgAccountOnHold =>
      'This customer\'s account is on hold. Take full payment.';

  @override
  String get msgCannotBuyOnAccount => 'This customer cannot buy on account.';

  @override
  String get msgAnotherCashier => 'Another cashier';

  @override
  String get msgOrderTakeaway => 'Takeaway';

  @override
  String msgOrderTable(String table) {
    return 'Table $table';
  }

  @override
  String get msgModifierOptional => 'Optional';

  @override
  String msgModifierOptionalUpTo(int max) {
    return 'Optional — up to $max';
  }

  @override
  String msgModifierChoose(int min) {
    return 'Choose $min';
  }

  @override
  String msgModifierChooseRange(int min, int max) {
    return 'Choose $min to $max';
  }

  @override
  String msgModifierChooseAny(int min) {
    return 'Choose $min to any';
  }

  @override
  String get payPickCustomerFirst =>
      'Select a customer before completing the sale.';

  @override
  String get payRestaurantNeedsServer =>
      'Restaurant orders need the server. The order is safe and can be paid when the till is back online.';

  @override
  String get payAgeTitle => 'Age-restricted items';

  @override
  String get payAgeConfirmOrder =>
      'This order contains age-restricted items. Confirm you have verified the customer meets the minimum age.';

  @override
  String payAgeConfirmBasket(String kinds) {
    return 'This basket contains $kinds items. Confirm you have verified the customer meets the minimum age.';
  }

  @override
  String get payAgeOverride => 'Override without check';

  @override
  String get payAgeVerified => 'Age verified';

  @override
  String get payAgeStopped => 'Sale stopped: age not verified.';

  @override
  String payTenderedShort(String paid, String total) {
    return 'Tendered $paid is less than the total $total.';
  }

  @override
  String payTenderedShortSplit(String paid, String total) {
    return 'Tendered $paid is less than the total $total. Use Add tender to split, or key the full amount.';
  }

  @override
  String payEnterTypeAmount(String type) {
    return 'Enter the $type amount, then Complete sale.';
  }

  @override
  String get payNoReference =>
      'Sale not completed — no payment reference. Press Complete sale when you have it.';

  @override
  String payCompApprovalDetail(String amount, String name) {
    return 'Complimentary $amount for $name';
  }

  @override
  String get payApprovalNotApplied =>
      'That approval could not be applied. Try again.';

  @override
  String get payBasketTooOld =>
      'This basket is too old to complete. Nothing was charged — ring it again.';

  @override
  String payDiscountApprovalDetail(String amount) {
    return 'Discount $amount';
  }

  @override
  String payApprovedBy(String name) {
    return 'Approved by $name.';
  }

  @override
  String payDiscountLineDetail(String product, String amount) {
    return '$product: less $amount';
  }

  @override
  String get payOnAccountTitle => 'Put it on account?';

  @override
  String payOnAccountBodyUnknown(String customer) {
    return 'Whatever is not paid now goes on $customer\'s account, to be paid later.';
  }

  @override
  String payOnAccountBody(String amount, String customer) {
    return '$amount goes on $customer\'s account, to be paid later.';
  }

  @override
  String get payTheCustomer => 'the customer';

  @override
  String get payPutOnAccount => 'Put on account';

  @override
  String payCreditApprovalDetail(String customer, String amount) {
    return '$customer: $amount on account';
  }

  @override
  String get payCustomerFallback => 'Customer';

  @override
  String get payTheUnpaidRest => 'the unpaid rest';

  @override
  String get payTitle => 'Payment';

  @override
  String payTitleOrder(String where, String order) {
    return 'Payment · $where · $order';
  }

  @override
  String payTitleOrderWaiter(String where, String order, String waiter) {
    return 'Payment · $where · $order · Waiter: $waiter';
  }

  @override
  String payAmountDue(String currency) {
    return 'AMOUNT DUE ($currency)';
  }

  @override
  String get payTotal => 'Total';

  @override
  String get payPaid => 'Paid';

  @override
  String get payOnAccount => 'On account';

  @override
  String get payRemaining => 'Remaining';

  @override
  String get payChange => 'Change';

  @override
  String get payOnAccountSwitch => 'Put the unpaid rest on account';

  @override
  String get payOnAccountSwitchHint =>
      'Take part payment now, or none — the rest is owed.';

  @override
  String get payNoTenders => 'Quick-cash or add a tender';

  @override
  String get payNoTendersArrow => 'Quick-cash or add a tender →';

  @override
  String get payAmbiguous =>
      'No answer from the ERP, so we cannot tell whether this sale went through. Press Retry — it is safe. If the sale was already recorded you will get that same receipt back, never a second charge.';

  @override
  String get payFinishOffline => 'No connection — finish this sale offline';

  @override
  String payServerSaid(String message) {
    return 'The ERP said: $message';
  }

  @override
  String get payNothingCharged => 'Nothing was charged. Fix it and try again.';

  @override
  String get payApproveCreditLimit =>
      'Get manager approval to go over the limit';

  @override
  String get payApproveDiscount => 'Get manager approval for the discount';

  @override
  String get payAddTender => 'Add tender';

  @override
  String get payRecording => 'Recording the sale…';

  @override
  String get payRetrySale => 'Retry this sale';

  @override
  String get payCompleteSale => 'Complete sale';

  @override
  String get payDiscount => 'Discount';

  @override
  String get payRemoveDiscount => 'Remove discount';

  @override
  String get payDiscountChange => 'Change';

  @override
  String payDiscountApplied(String amount) {
    return 'Discount applied. Amount due $amount.';
  }

  @override
  String get paySplitBill => 'Split bill';

  @override
  String get payUnpricedNoSplit =>
      'An item has no price yet, so the total is not known. Fix the price first.';

  @override
  String get payExact => 'Exact';

  @override
  String get payPercentOption => 'Percent (%)';

  @override
  String payAmountOption(String currency) {
    return 'Amount ($currency)';
  }

  @override
  String get payPercentOff => 'Percent off';

  @override
  String get payAmountOff => 'Amount off';

  @override
  String get payMax100 => 'Not more than 100%.';

  @override
  String get payCompGivenToTitle => 'Complimentary — given to';

  @override
  String get payCompName => 'Name';

  @override
  String get payCompHint => 'Who is this for?';

  @override
  String get payMobileRefTitle => 'Mobile money reference';

  @override
  String get payCardApprovalTitle => 'Card approval number';

  @override
  String payMobileRefBody(String type, String amount) {
    return '$type $amount. Key the transaction ID from the payment message.';
  }

  @override
  String payCardRefBody(String type, String amount) {
    return '$type $amount. Key the approval number from the card slip, or skip.';
  }

  @override
  String get payTxnRefRequired => 'Transaction reference (required)';

  @override
  String get payTxnRef => 'Transaction reference';

  @override
  String get payRefNotAvailable => 'Not available';

  @override
  String get payApprovalOptional => 'Approval number (optional)';

  @override
  String get payCardApprovalRequired => 'Card approval number (required)';

  @override
  String get paySkip => 'Skip';

  @override
  String get paySplitEnterAmounts => 'Enter the amount for each payment type.';

  @override
  String paySplitOnlyCashChange(String due) {
    return 'Only cash gives change. Card, mobile, cheque and complimentary together cannot be more than $due.';
  }

  @override
  String paySplitStillToPay(String amount) {
    return 'Still to pay: $amount.';
  }

  @override
  String get paySplitRest => 'Rest';

  @override
  String get paySplitTitle => 'Split the bill';

  @override
  String paySplitAmountDue(String currency) {
    return 'Amount due ($currency)';
  }

  @override
  String get paySplitEntered => 'Entered';

  @override
  String get payChangeCash => 'Change (cash)';

  @override
  String get pendingCannotReach =>
      'Cannot reach the ERP to check. Try again when the connection is back.';

  @override
  String get pendingStillGoing =>
      'That sale is still going through. Give it a moment, then check again.';

  @override
  String pendingWentThroughAs(String invoice) {
    return 'That sale went through as $invoice. Nothing more to do.';
  }

  @override
  String get pendingWentThrough =>
      'That sale went through as a receipt. Nothing more to do.';

  @override
  String get pendingDiscarded => 'Discarded — nothing was charged.';

  @override
  String get pendingSettled => 'That sale is settled — here is the receipt.';

  @override
  String get pendingStillNoAnswer =>
      'Still no answer from the ERP. Check the connection and try again.';

  @override
  String get pendingBasketTooOld =>
      'That basket is too old to complete. Nothing was charged — ring it again.';

  @override
  String pendingAbandonDetail(String amount, String at) {
    return 'Sale of $amount started $at.';
  }

  @override
  String get pendingNotApproved =>
      'Not approved — the sale is still unresolved.';

  @override
  String get pendingLeftUnresolved =>
      'Left unresolved. Check Today\'s sales before ringing it again.';

  @override
  String pendingLeftUnresolvedBy(String name) {
    return 'Left unresolved, approved by $name. Check Today\'s sales before ringing it again.';
  }

  @override
  String get pendingTitle => 'Unfinished sale';

  @override
  String pendingBody(String amount, String at) {
    return 'A sale of $amount started at $at was interrupted before we knew whether it went through.';
  }

  @override
  String get pendingLeaveUnresolvedEllipsis => 'Leave unresolved…';

  @override
  String get pendingNotNow => 'Not now';

  @override
  String get pendingCheckSale => 'Check sale';

  @override
  String get pendingCheckSaleWhat =>
      'asks the ERP what happened. This only reads — it charges nothing and it decides nothing.';

  @override
  String get pendingNotNowWhat =>
      'leaves the question open. The till stays blocked until it is settled.';

  @override
  String get pendingLeaveUnresolved => 'Leave unresolved';

  @override
  String get pendingLeaveUnresolvedWhat =>
      'gives up without an answer. Needs a manager, and is recorded on the ERP.';

  @override
  String get pendingNothingRecorded => 'Nothing was recorded';

  @override
  String pendingNeverPostedBody(String amount) {
    return 'The ERP has no sale under this reference, so the customer was not charged. The basket ($amount) is still here.';
  }

  @override
  String get pendingCompleteAdvice =>
      'Complete it now — this is the safe option. It is sent under the same reference, so even if the first attempt lands this second, you get that same receipt back, never a second charge.';

  @override
  String get pendingDiscardAdvice =>
      'Discard if the customer has left or no longer wants it.';

  @override
  String get pendingDiscard => 'Discard';

  @override
  String get pendingComplete => 'Complete the sale';

  @override
  String get offPayCannotSell => 'Cannot sell this offline';

  @override
  String get offPaySwitchWalkIn => 'Switch to walk-in';

  @override
  String get offPayEarlierUnconfirmed => 'An earlier sale is still unconfirmed';

  @override
  String offPayEarlierBody(String amount, String time) {
    return 'A sale of $amount at $time got no answer from the server before the connection dropped. It is checked when the server is back.\n\nIf the customer already paid for it, do not ring it again.';
  }

  @override
  String get offPayNewSale => 'This is a new sale';

  @override
  String offPayEnterReference(String what) {
    return 'Enter the $what.';
  }

  @override
  String get offPayAgeBody =>
      'Confirm you have checked the customer meets the minimum age. Offline, the age check cannot be overridden.';

  @override
  String get offPayStoreFailed =>
      'The sale could not be stored on this till, so it was not recorded. Try again.';

  @override
  String get offPayTitle => 'Payment — OFFLINE';

  @override
  String get offPaySubtitle =>
      'Kept on this till and sent to the ERP when the server is back. The receipt is marked OFFLINE.';

  @override
  String get offPayAmount => 'Amount';

  @override
  String get offPayMobileRefRequired => 'Mobile money reference (required)';

  @override
  String offPayRef(String ref) {
    return 'Ref $ref';
  }

  @override
  String get offPayAddSplit => 'Add payment (split)';

  @override
  String get offPaySaving => 'Saving the sale…';

  @override
  String get offPayComplete => 'Complete offline sale';

  @override
  String get acctLoadingBalance => 'Loading balance…';

  @override
  String get acctTakePayment => 'Take payment';

  @override
  String get acctOwes => 'Owes';

  @override
  String get acctOverdue => 'Overdue';

  @override
  String get acctLimit => 'Limit';

  @override
  String get acctNoneSet => 'none set';

  @override
  String get acctAvailable => 'Available';

  @override
  String get acctOnHoldBadge => 'ON HOLD';

  @override
  String get acctChooseNamed => 'Choose a named customer to see their account.';

  @override
  String get acctTitle => 'Customer account';

  @override
  String acctOnHoldReason(String reason) {
    return 'On hold: $reason';
  }

  @override
  String get acctOpenShift => 'Open a shift to take a payment.';

  @override
  String acctPaymentRecorded(String number, String customer, String amount) {
    return 'Payment $number recorded. $customer now owes $amount.';
  }

  @override
  String get acctTheCustomer => 'The customer';

  @override
  String get acctNoPrinter =>
      'No receipt printer set — configure one in Setup.';

  @override
  String get acctPrintFailed => 'Could not print the payment receipt.';

  @override
  String get acctAmbiguous =>
      'No answer from the ERP, so we cannot tell whether this payment was recorded. Press Take payment again — it is safe, it will not be recorded twice.';

  @override
  String get acctDebtTitle => 'Take a debt payment';

  @override
  String acctAmountPaid(String currency) {
    return 'Amount paid ($currency)';
  }

  @override
  String get acctClearsOldest =>
      'The payment clears the oldest unpaid invoices first. Anything over what is owed stays on the account as credit.';

  @override
  String get prtOfflineSale => '*** OFFLINE SALE ***';

  @override
  String get prtCopy => '*** COPY ***';

  @override
  String get prtCustomerName => 'CUSTOMER NAME:';

  @override
  String get prtNotApplicable => 'n/a';

  @override
  String get prtReceiptNo => 'RECEIPT NO:';

  @override
  String get prtOfflineNo => 'OFFLINE NO:';

  @override
  String get prtReceiptDate => 'RECEIPT DATE:';

  @override
  String get prtReceiptTime => 'RECEIPT TIME:';

  @override
  String get prtCashierLabel => 'CASHIER:';

  @override
  String get prtWaiterLabel => 'WAITER:';

  @override
  String get prtTableOrderLabel => 'TABLE / ORDER:';

  @override
  String get prtLinesNotLoaded => '(line detail not loaded)';

  @override
  String get prtColDescription => 'Description';

  @override
  String get prtColQty => 'Qty';

  @override
  String get prtColAmount => 'Amount';

  @override
  String prtLessDiscount(String amount) {
    return '  less disc $amount';
  }

  @override
  String get prtGiftPricesHidden => '* gift receipt - prices hidden *';

  @override
  String get prtTotalExclTax => 'TOTAL EXCL OF TAX:';

  @override
  String prtTaxRate(String rate) {
    return 'TAX A-$rate';
  }

  @override
  String get prtTotalTax => 'TOTAL TAX:';

  @override
  String get prtTotalInclTax => 'TOTAL INCL OF TAX:';

  @override
  String get prtTenderCash => 'CASH';

  @override
  String get prtTenderMobileMoney => 'MOBILE MONEY';

  @override
  String get prtTenderCheque => 'CHEQUE';

  @override
  String get prtTenderCard => 'CARD';

  @override
  String get prtTenderComplimentary => 'COMPLIMENTARY';

  @override
  String prtGivenTo(String name) {
    return 'Given to: $name';
  }

  @override
  String get prtGoodsReturned => 'GOODS RETURNED';

  @override
  String get prtChange => 'CHANGE';

  @override
  String get prtOnAccount => 'ON ACCOUNT';

  @override
  String get prtCustomerSignature => 'Customer signature:';

  @override
  String get prtThankYou => 'Thank you!';

  @override
  String get prtSoldOfflineNote =>
      'Sold offline. The ERP records this sale when the till reconnects.';

  @override
  String get prtReversed => '*** REVERSED ***';

  @override
  String prtApprovedByName(String name) {
    return 'Approved by $name';
  }

  @override
  String get prtTestPrint => 'Test print';

  @override
  String get prtWidth => 'Width';

  @override
  String prtWidthCols(int cols) {
    return '$cols cols';
  }

  @override
  String get prtDate => 'Date';

  @override
  String get prtSampleItemA => 'Sample item A';

  @override
  String get prtSampleItemB => 'Sample item B';

  @override
  String prtTotalCurrency(String currency) {
    return 'TOTAL $currency';
  }

  @override
  String get prtAlignmentOk1 => 'Alignment OK if the';

  @override
  String get prtAlignmentOk2 => 'amounts are flush right.';

  @override
  String get prtXReadSubtitle => 'MID-SHIFT - NOT A CLOSE';

  @override
  String get prtSalesAllTenders => 'Sales (all tenders)';

  @override
  String get prtOpeningFloat => 'Opening float';

  @override
  String get prtCashSales => 'Cash sales';

  @override
  String prtExpectedCashCurrency(String currency) {
    return 'EXPECTED CASH $currency';
  }

  @override
  String get prtInvoices => 'Invoices';

  @override
  String get prtXReadNoClose1 => 'X-read does not close the shift';

  @override
  String get prtXReadNoClose2 => 'and resets nothing.';

  @override
  String get prtNotFiscalBanner => '*** NOT A FISCAL RECEIPT ***';

  @override
  String get prtZReadSubtitle => 'END OF SHIFT';

  @override
  String get prtExpectedCash => 'Expected cash';

  @override
  String get prtCountedCash => 'Counted cash';

  @override
  String prtVarianceCurrency(String currency) {
    return 'VARIANCE $currency';
  }

  @override
  String get prtDrawerExact => 'Drawer balances exactly.';

  @override
  String prtDrawerOver(String amount) {
    return 'Drawer is OVER by $amount.';
  }

  @override
  String prtDrawerShort(String amount) {
    return 'Drawer is SHORT by $amount.';
  }

  @override
  String get prtSummary => 'SUMMARY';

  @override
  String get prtGrossSales => 'Gross sales';

  @override
  String get prtDiscounts => 'Discounts';

  @override
  String get prtNetSales => 'Net sales';

  @override
  String get prtOfWhichVat => 'of which VAT';

  @override
  String get prtTransactions => 'Transactions';

  @override
  String prtVoidedSales(int count) {
    return 'Voided sales ($count)';
  }

  @override
  String prtReturnsCount(int count) {
    return 'Returns ($count)';
  }

  @override
  String get prtCategories => 'CATEGORIES';

  @override
  String get prtDepartments => 'DEPARTMENTS';

  @override
  String get prtTeamMembers => 'TEAM MEMBERS';

  @override
  String get prtReprintBanner => '*** REPRINT ***';

  @override
  String get prtSameFigures => 'Same figures as the original.';

  @override
  String get prtCashierSign => 'Cashier ______________________';

  @override
  String get prtManagerSign => 'Manager ______________________';

  @override
  String get prtItemsSoldTitle => 'ITEMS SOLD';

  @override
  String get prtProvisional => 'PROVISIONAL - NOT RECONCILED';

  @override
  String get prtSessionReport => 'SESSION REPORT';

  @override
  String get prtTill => 'Till';

  @override
  String get prtNothingSold => 'Nothing sold.';

  @override
  String get prtLines => 'Lines';

  @override
  String get prtNetOfReturns => 'Net of items returned in this session.';

  @override
  String get prtSession => 'Session';

  @override
  String get prtCashier => 'Cashier';

  @override
  String get prtOpened => 'Opened';

  @override
  String get prtClosed => 'Closed';

  @override
  String get prtReconciled => 'Reconciled';

  @override
  String get prtPrinted => 'Printed';

  @override
  String get prtPayouts => 'Payouts';

  @override
  String get prtFloatAdded => 'Float added';

  @override
  String get prtSafeDrops => 'Safe drops';

  @override
  String get prtCountedSystem => 'COUNTED AND SYSTEM';

  @override
  String get prtCounted => 'Counted';

  @override
  String get prtSystem => 'System';

  @override
  String get prtDifference => 'Difference';

  @override
  String get prtSlipTakeaway => 'TAKEAWAY';

  @override
  String prtSlipTable(String table) {
    return 'TABLE $table';
  }

  @override
  String get prtSlipVoid => 'VOID - DO NOT MAKE';

  @override
  String get prtSlipReprint => 'REPRINT';

  @override
  String get prtSlipVoided => 'Voided';

  @override
  String prtSlipRound(int round) {
    return 'Round $round';
  }

  @override
  String prtSlipGuests(int count) {
    return 'Guests $count';
  }

  @override
  String get prtSlipBy => 'By';

  @override
  String prtSlipCourse(int course) {
    return '-- COURSE $course --';
  }

  @override
  String prtSlipReason(String reason) {
    return 'Reason: $reason';
  }

  @override
  String get prtBillTakeaway => 'Takeaway';

  @override
  String prtBillTable(String table) {
    return 'Table $table';
  }

  @override
  String get prtBillNotReceipt => 'BILL - NOT A RECEIPT';

  @override
  String prtBillReprint(int count) {
    return 'REPRINT $count';
  }

  @override
  String get prtBillCustomer => 'Customer';

  @override
  String get prtBillGuests => 'Guests';

  @override
  String get prtBillServedBy => 'Served by';

  @override
  String get prtBillNet => 'Net';

  @override
  String get prtBillPayAtCashier => 'Please pay at the cashier.';

  @override
  String get prtBillReceiptAfter1 => 'Your receipt is printed';

  @override
  String get prtBillReceiptAfter2 => 'after payment.';

  @override
  String get prtPaymentReceipt => '*** PAYMENT RECEIPT ***';

  @override
  String get prtPaymentReceiptCopy => '*** PAYMENT RECEIPT - COPY ***';

  @override
  String get prtDateLabel => 'DATE:';

  @override
  String get prtTimeLabel => 'TIME:';

  @override
  String get prtAmountPaid => 'AMOUNT PAID:';

  @override
  String get prtPaidBy => 'PAID BY:';

  @override
  String get prtReference => 'REFERENCE:';

  @override
  String get prtAppliedTo => 'APPLIED TO:';

  @override
  String get prtInvoice => 'Invoice';

  @override
  String get prtKeptAsCredit => 'KEPT AS CREDIT:';

  @override
  String get prtBalanceOwed => 'BALANCE NOW OWED:';

  @override
  String get prtNotFiscal => 'Not a fiscal receipt.';

  @override
  String get prtRefund => '*** REFUND ***';

  @override
  String get prtRefundCopy => '*** REFUND - COPY ***';

  @override
  String get prtRefundNo => 'REFUND NO:';

  @override
  String get prtOriginalReceipt => 'ORIGINAL RECEIPT:';

  @override
  String get prtApprovedByLabel => 'APPROVED BY:';

  @override
  String get prtNoItems => '(no items)';

  @override
  String get prtTotalRefunded => 'TOTAL REFUNDED:';

  @override
  String get prtRefundedIn => 'REFUNDED IN:';

  @override
  String get prtDamaged => '(Damaged)';

  @override
  String get prtExchange => 'Exchange';

  @override
  String get prtNewReceipt => 'NEW RECEIPT:';

  @override
  String get prtNewTotal => 'NEW TOTAL:';

  @override
  String get prtCashGiven => 'CASH GIVEN:';

  @override
  String get prtReasonLabel => 'REASON:';

  @override
  String prtSlipPrintFailed(String station) {
    return 'Could not print the $station slip.';
  }

  @override
  String get prtNoReceiptPrinter =>
      'No receipt printer set — configure one in Setup.';

  @override
  String get prtBillPrintFailed => 'Could not print the bill.';

  @override
  String prtStationNoPrinter(String station) {
    return '$station has no printer on this device or in the ERP. Choose a printer here, or set its network address in the ERP.';
  }

  @override
  String get prtStationTestBy => 'Printer test';

  @override
  String get prtStationTestItem => 'Test print';

  @override
  String prtAgentRetrying(String station, String order) {
    return '$station: $order did not print — retrying';
  }

  @override
  String prtAgentPrinted(String station, String where, String order) {
    return '$station: $where · $order';
  }

  @override
  String prtAgentPrintedVoid(String station, String where, String order) {
    return 'VOID $station: $where · $order';
  }

  @override
  String get uiSlowConnection => 'Slow connection — still waiting for the ERP…';

  @override
  String uiBranchFallback(String branch) {
    return 'Using branch $branch — we couldn\'t confirm your usual branch. Check this is correct before selling.';
  }

  @override
  String get uiDismiss => 'Dismiss';

  @override
  String get uiPinEnterYourPin => 'Enter your PIN';

  @override
  String uiPinDigitsEntered(int count) {
    return '$count of 4 digits entered';
  }

  @override
  String get uiPinUsePassword => 'Use password instead';

  @override
  String get uiCategoryAll => 'All';

  @override
  String get uiKeyBackspace => 'Backspace';

  @override
  String get uiKeyLetters => 'Letters';

  @override
  String get uiKeyShift => 'Shift';

  @override
  String get uiKeySymbols => 'Symbols';

  @override
  String get uiKeySpace => 'Space';

  @override
  String get uiKeySpaceCap => 'space';

  @override
  String get uiKeyEnter => 'Enter';

  @override
  String get regRestaurantOfflineTitle => 'Restaurant orders need the server';

  @override
  String get regRestaurantOfflineBody =>
      'Tables, kitchen and bar slips and bills are kept on the server, so they cannot be worked while the till is offline. Open orders are safe — nothing is lost — and are billed as usual once the till is back online.';

  @override
  String get regUseQuickSale => 'Use the quick-sale register';

  @override
  String get regRestaurantOnlyOffline =>
      'This till runs the restaurant only, so it cannot sell until it is back online.';

  @override
  String get regChipSession => 'Session';

  @override
  String get regChipWaiter => 'Waiter';

  @override
  String get regChipOrdersOnly => 'Orders only';

  @override
  String get regChipKitchenPrinter => 'Kitchen printer';

  @override
  String get regChipPrintsSlips => 'Prints slips';

  @override
  String get regShiftClosedTitle => 'Shift closed';

  @override
  String get regShiftClosedBody =>
      'Nothing can be sold on this shift any more. Reconcile it from the session menu, then open a new shift.';

  @override
  String get regShiftDoneBody =>
      'This shift is closed and reconciled. Open a new shift to sell again.';

  @override
  String get regShiftNew => 'Open a new shift';

  @override
  String get regShiftNotPaid => 'Not paid - ring up again on the next shift:';

  @override
  String regShiftHeldSale(String what) {
    return 'On hold: $what';
  }

  @override
  String get regSessionMenu => 'Session menu';

  @override
  String get regFinishBeforeSwitch =>
      'Finish or clear the current sale before switching mode.';

  @override
  String get regChangeMode => 'Change mode';

  @override
  String get regVariantChoose => 'Several options';

  @override
  String get regVariantNone => 'None like that. Change the choice above.';

  @override
  String get regSellBy => 'Sell by';

  @override
  String regUnitBase(String code) {
    return '$code · base unit';
  }

  @override
  String regUnitPerPack(String code, String factor) {
    return '$code · $factor per pack';
  }

  @override
  String get regOfflineWalkInOnly =>
      'Offline sales are for the walk-in customer only.';

  @override
  String regPricesNotUpdated(String name) {
    return 'Couldn\'t update prices for $name — check the connection. The sale will be charged at their price.';
  }

  @override
  String get regCustomer => 'Customer';

  @override
  String get regCustomerSearchHint => 'Search name / code / phone…';

  @override
  String regCodeWalkIn(String code) {
    return '$code · Walk-in';
  }

  @override
  String get dashMobileMoney => 'Mobile money';

  @override
  String get dashTitle => 'Sales dashboard';

  @override
  String dashTitleBranch(String branch) {
    return 'Sales dashboard · $branch';
  }

  @override
  String get dashToday => 'Today';

  @override
  String get dashYesterday => 'Yesterday';

  @override
  String get dashLast7Days => 'Last 7 days';

  @override
  String get dashThisMonth => 'This month';

  @override
  String get dashChooseDates => 'Choose dates…';

  @override
  String get dashNoSales => 'No sales in these dates.';

  @override
  String dashSalesCurrency(String currency) {
    return 'Sales ($currency)';
  }

  @override
  String get dashNumberOfSales => 'Number of sales';

  @override
  String get dashAverageSale => 'Average sale';

  @override
  String get dashByDay => 'By day';

  @override
  String dashDaySales(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count sales',
      one: '1 sale',
    );
    return '$_temp0';
  }

  @override
  String get dashByPaymentType => 'By payment type';

  @override
  String get dashByDepartment => 'By department';

  @override
  String dashDeptItems(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$_temp0';
  }

  @override
  String addProdUnroutedProblem(String department, String error) {
    return '\"$department\" will print at the default station until a manager sets it in Restaurant Setup ($error)';
  }

  @override
  String get addProdNoPriceListProblem =>
      'no price list was found, so it has no price yet';

  @override
  String addProdPriceNotSaved(String error) {
    return 'the price was not saved ($error)';
  }

  @override
  String addProdBarcodeNotSaved(String error) {
    return 'the barcode was not saved ($error)';
  }

  @override
  String addProdWasAdded(String name) {
    return '$name was added';
  }

  @override
  String addProdProblemsBody(String problems) {
    return 'But $problems. Fix it in the ERP under Products.';
  }

  @override
  String get addProdProblemsJoin => ', and ';

  @override
  String get addProdDefaultStation => 'the default station';

  @override
  String addProdNoDeptPrintsAt(String station) {
    return 'No department: orders print at $station.';
  }

  @override
  String addProdOrdersPrintAt(String station) {
    return 'Orders print at $station, like the rest of this department. To change it, use Restaurant Setup in the ERP.';
  }

  @override
  String get addProdPrintsAt => 'Prints at';

  @override
  String get addProdNewDeptChoose =>
      'A new department: choose where its orders print.';

  @override
  String get addProdNoPriceListNote =>
      'No price list in the ERP: the product is added without a price.';

  @override
  String addProdPriceVatIncluded(String currency) {
    return 'Selling price in $currency, VAT included.';
  }

  @override
  String addProdPriceBeforeVat(String currency) {
    return 'Selling price in $currency, before VAT.';
  }

  @override
  String get addProdTitle => 'Add a product';

  @override
  String get addProdName => 'Name';

  @override
  String get addProdSellingPrice => 'Selling price';

  @override
  String get addProdDepartment => 'Department';

  @override
  String get addProdDepartmentHint => 'e.g. Drinks';

  @override
  String get addProdSoldBy => 'Sold by';

  @override
  String get addProdChargeVat => 'Charge VAT';

  @override
  String get addProdStandardRate => 'Standard rate';

  @override
  String get addProdExempt => 'Exempt';

  @override
  String get addProdTrackStock => 'Track stock';

  @override
  String get addProdTrackStockHint =>
      'Turn off for services or items made to order';

  @override
  String get addProdBarcodeOptional => 'Barcode (optional)';

  @override
  String get addProdCodeOptional => 'Code (optional)';

  @override
  String get addProdCodeHint => 'Left blank, the ERP numbers it';

  @override
  String get addProdAddProduct => 'Add product';

  @override
  String regOnlySoldIn(String name, String unit) {
    return '$name is only sold in $unit.';
  }

  @override
  String regPriceLabelEmpty(String name) {
    return 'The label for $name has no price on it. Weigh it again, or enter it by hand.';
  }

  @override
  String regPriceLabelWholeUnit(String name, String unit) {
    return '$name is sold in whole $unit, so its price label cannot be used. Enter the quantity.';
  }

  @override
  String regNoItemFound(String query) {
    return 'No item found for \"$query\".';
  }

  @override
  String regNoItemYet(String query) {
    return 'No item named \"$query\". Press Enter to look it up as a barcode.';
  }

  @override
  String regNoMatch(String query) {
    return 'No match for \"$query\".';
  }

  @override
  String get regOutOfStockTag => 'out of stock';

  @override
  String regOnlyLeft(String qty) {
    return 'only $qty left';
  }

  @override
  String get regAddItemFirst => 'Add an item first.';

  @override
  String get regSelectCustomer => 'Select customer';

  @override
  String get regWalkIn => 'Walk-in';

  @override
  String regTotalCurrency(String currency) {
    return 'Total ($currency)';
  }

  @override
  String get regPreviewNote => 'Final total is checked at payment';

  @override
  String get regPayKey => 'PAY  ·  F12';

  @override
  String get regPay => 'PAY';

  @override
  String pharmNoUsableUnit(String name) {
    return '$name: no usable unit.';
  }

  @override
  String get pharmSearchHintKeys => 'Scan or search a drug…  (F2)';

  @override
  String get pharmSearchHint => 'Scan or search a drug…';

  @override
  String get pharmPatient => 'Patient';

  @override
  String get pharmPrescriber => 'Prescriber';

  @override
  String get pharmEmpty => 'Scan or search to dispense';

  @override
  String get pharmItems => 'Items';

  @override
  String get pharmLines => 'Lines';

  @override
  String regNothingInCategory(String category) {
    return 'Nothing in $category yet.';
  }

  @override
  String regNoUsableUnitConfigured(String name) {
    return '$name: no usable unit configured.';
  }

  @override
  String get regSelectLineFirst => 'Select a line first.';

  @override
  String get regNoDiscountOffline =>
      'Discounts cannot be given while the till is offline.';

  @override
  String get regHoldFailed =>
      'Couldn\'t put this sale on hold on this till. Finish it or remove it.';

  @override
  String get regOnHold => 'Sale on hold. Use Recall when the customer is back.';

  @override
  String get regHoldOrFinishFirst => 'Hold or finish the current sale first.';

  @override
  String get regNoSalesOnHold => 'No sales on hold.';

  @override
  String regItemsNotRestored(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$count items could not be restored — their units are no longer set up. Scan them again.',
      one:
          '1 item could not be restored — its unit is no longer set up. Scan it again.',
    );
    return '$_temp0';
  }

  @override
  String get regKeyQty => 'Qty';

  @override
  String get regKeyUnit => 'Unit';

  @override
  String get regKeyVoidLine => 'Void line';

  @override
  String get regHold => 'Hold';

  @override
  String get regRecall => 'Recall';

  @override
  String regRecallCount(int count) {
    return 'Recall ($count)';
  }

  @override
  String get regKeyPay => 'Pay';

  @override
  String get regHideNumberPad => 'Hide the number pad';

  @override
  String get regNumberPad => 'Number pad';

  @override
  String regPayLines(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count lines',
      one: '1 line',
    );
    return 'PAY · $_temp0';
  }

  @override
  String get regDiscLabel => 'Disc ';

  @override
  String get regUndoVoid => 'Undo void';

  @override
  String get regVoid => 'Void';

  @override
  String get regSearchHintKeys =>
      'Scan a barcode or search by code / name…  (F2)';

  @override
  String get regSearchHint => 'Scan a barcode or search by code / name…';

  @override
  String get regColCode => 'Code';

  @override
  String get regColItem => 'Item';

  @override
  String get regColPrice => 'Price';

  @override
  String get regColDisc => 'Disc';

  @override
  String get regColTotal => 'Total';

  @override
  String get regEmptyGrid => 'Scan or search to add items';

  @override
  String get regNoPrice => 'no price';

  @override
  String get regOutOfStock => 'Out of stock';

  @override
  String regQtyAvailable(String qty) {
    return '$qty available';
  }

  @override
  String regQtyInStock(String qty) {
    return '$qty in stock';
  }

  @override
  String get regSetDiscountFirst => 'Set a discount on the line first.';

  @override
  String regDiscountApprovalDetail(
    String name,
    String amount,
    String currency,
  ) {
    return '$name: less $amount $currency';
  }

  @override
  String regApprovedBy(String name) {
    return 'Approved by $name.';
  }

  @override
  String regTotalCaps(String currency) {
    return 'TOTAL ($currency)';
  }

  @override
  String regLinesItems(int lines, num count, String items) {
    String _temp0 = intl.Intl.pluralLogic(
      lines,
      locale: localeName,
      other: '$lines lines',
      one: '1 line',
    );
    String _temp1 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$items items',
      one: '1 item',
    );
    return '$_temp0 · $_temp1';
  }

  @override
  String get regQtyToggleKeys => '× Qty  F4';

  @override
  String get regQtyToggle => '× Qty';

  @override
  String get regDiscToggle => '− Disc';

  @override
  String regDiscountApprovedBy(String name) {
    return 'Discount approved by $name';
  }

  @override
  String get regApproveDiscount => 'Approve discount…';

  @override
  String get regSetQty => 'Set qty';

  @override
  String get regSetDisc => 'Set disc';

  @override
  String get regSalesOnHold => 'Sales on hold';

  @override
  String regHeldAt(String who, String time) {
    return '$who · held at $time';
  }

  @override
  String restDlgGuestsTitle(String table) {
    return 'Table $table — how many guests?';
  }

  @override
  String get restDlgSkip => 'Skip';

  @override
  String restDlgCustomerNameTitle(String where) {
    return '$where — customer name';
  }

  @override
  String get restDlgCustomerNameLabel => 'Customer name (optional)';

  @override
  String get restDlgCustomerNameHint => 'A person or a company';

  @override
  String get restDlgHideKeys => 'Hide keys';

  @override
  String get restDlgShowKeys => 'On-screen keys';

  @override
  String restDlgTableTitle(String table) {
    return 'Table $table';
  }

  @override
  String restDlgOrderAtTableSub(String waiter, int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$waiter · $_temp0';
  }

  @override
  String restDlgOrderAtTableSubBilled(String waiter, int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$waiter · $_temp0 · bill printed';
  }

  @override
  String get restDlgNewOrderAtTable => 'New order at this table';

  @override
  String restDlgVoidTitle(String product) {
    return 'Void $product';
  }

  @override
  String restDlgVoidSentTo(String station) {
    return '$station has already been asked to make this. A VOID slip will print there.';
  }

  @override
  String get restDlgVoidSentKitchen =>
      'The kitchen has already been asked to make this. A VOID slip will print there.';

  @override
  String get restDlgHowMany => 'How many?';

  @override
  String restDlgOfTotal(String total) {
    return ' of $total';
  }

  @override
  String get restDlgVoidReasonChangedMind => 'Customer changed mind';

  @override
  String get restDlgVoidReasonWrongItem => 'Wrong item';

  @override
  String get restDlgVoidReasonOutOfStock => 'Out of stock';

  @override
  String get restDlgReason => 'Reason';

  @override
  String get restDlgKeepIt => 'Keep it';

  @override
  String get restDlgVoid => 'Void';

  @override
  String restDlgCancelOrderTitle(String number) {
    return 'Cancel $number?';
  }

  @override
  String get restDlgCancelSomeSent =>
      'Some items were already sent. VOID slips will print at the kitchen and bar.';

  @override
  String get restDlgCancelNothingSent =>
      'Nothing was sent yet, so nothing was made.';

  @override
  String get restDlgKeepOrder => 'Keep the order';

  @override
  String get restDlgCancelOrder => 'Cancel order';

  @override
  String restDlgNotSentTitle(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items not sent yet',
      one: '1 item not sent yet',
    );
    return '$_temp0';
  }

  @override
  String get restDlgSendFirstBodyBill =>
      'Send them to the kitchen and bar before you print the bill? Items poured or served at the counter can be billed without sending.';

  @override
  String get restDlgSendFirstBodyPay =>
      'Send them to the kitchen and bar before you take payment? Items poured or served at the counter can be billed without sending.';

  @override
  String restDlgSendFirstBodyOther(String doing) {
    return 'Send them to the kitchen and bar before you $doing? Items poured or served at the counter can be billed without sending.';
  }

  @override
  String get restDlgSkipSendBill => 'Print the bill without sending';

  @override
  String get restDlgSkipSendPay => 'Take payment without sending';

  @override
  String restDlgSkipSendOther(String doing) {
    return '$doing without sending';
  }

  @override
  String get restDlgSendFirst => 'Send first';

  @override
  String get restDlgSlipsNotPrinted => 'Some slips did not print';

  @override
  String get restDlgSlipsNotPrintedBody =>
      'The order IS sent — only the paper is missing. Reprint, or tell the station by hand.';

  @override
  String get restDlgPrinted => 'Printed.';

  @override
  String get restDlgBill => 'Bill';

  @override
  String restDlgNotPrinted(String error) {
    return 'Not printed: $error';
  }

  @override
  String get restDlgPrintAgain => 'Print again';

  @override
  String get restDlgCourse => 'Course';

  @override
  String get restDlgCourseStarters => '1 · Starters/Drinks';

  @override
  String get restDlgCourseMains => '2 · Mains';

  @override
  String get restDlgCourseDessert => '3 · Dessert';

  @override
  String get restDlgHold => 'Hold — send when I fire it';

  @override
  String get restDlgKitchenNote => 'Note for the kitchen (optional)';

  @override
  String restDlgChooseGroup(String group) {
    return 'Choose $group';
  }

  @override
  String get restDlgFireWhichCourse => 'Fire which course?';

  @override
  String restDlgCourseN(String course) {
    return 'Course $course';
  }

  @override
  String get restDlgSplitTitle => 'Split the bill — move items to a new check';

  @override
  String restDlgSplitMove(String count) {
    return 'Move $count to a new check';
  }

  @override
  String get restDlgMergeTitle => 'Merge another order into this one';

  @override
  String get restDlgMergeNone =>
      'There are no other open orders in this branch.';

  @override
  String restDlgMergeSub(int count, String waiter) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$_temp0 · $waiter';
  }

  @override
  String get restDlgMoveToTable => 'Move to table';

  @override
  String get restDlgSettingsTitle => 'Restaurant settings — this device';

  @override
  String get restDlgPromptOff => 'Don\'t ask';

  @override
  String get restDlgPromptOffDetail =>
      'Orders go to whoever is signed in on this till.';

  @override
  String get restDlgPromptNewOrder => 'Ask before a new order';

  @override
  String get restDlgPromptNewOrderDetail =>
      'A waiter taps their name and types their password before opening a table or takeaway; the till remembers them for 3 idle minutes.';

  @override
  String get restDlgPromptEveryTable => 'Ask every time a table is opened';

  @override
  String get restDlgPromptEveryTableDetail =>
      'Name and password on every tap of a table, a takeaway or an order. Nothing is remembered; the cashier confirms with their own password too.';

  @override
  String get restDlgTeamService =>
      'Team service — any waiter can serve any table';

  @override
  String get restDlgTeamServiceDetail =>
      'Off: a table belongs to the waiter serving it; other waiters can see it but not change it, and a manager moves it to another waiter.';

  @override
  String get restDlgRestaurantOnly => 'Restaurant only — this till';

  @override
  String get restDlgRestaurantOnlyDetail =>
      'This till shows only the Restaurant register: Supermarket and Pharmacy are hidden for everyone who signs in here.';

  @override
  String get restDlgPrintersSection => 'Kitchen & bar printers';

  @override
  String get restDlgNoStations =>
      'No stations are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup).';

  @override
  String get restDlgTest => 'Test';

  @override
  String get restDlgPrinter => 'Printer';

  @override
  String get restDlgNoneOnDevice => 'None on this device';

  @override
  String restDlgNetworkPrinter(String address) {
    return 'Network — $address';
  }

  @override
  String restDlgThisDevicePrinter(String printer) {
    return 'This device — $printer';
  }

  @override
  String get restDlgPaper => 'Paper';

  @override
  String restDlgPrintAllHere(String station) {
    return 'Print ALL $station slips here, from every till';
  }

  @override
  String get restDlgPrintAllHereDetail =>
      'For the PC the station printer is plugged into. Keep OrbixPOS open on it.';

  @override
  String restDlgTestSent(String station) {
    return 'Test sent to $station.';
  }

  @override
  String restDlgSummaryAgent(String station, String printer) {
    return 'This device prints every $station slip, from all tills, on \"$printer\".';
  }

  @override
  String restDlgSummaryLocal(String printer) {
    return 'Slips sent from this device print on \"$printer\".';
  }

  @override
  String restDlgSummaryNetwork(String address) {
    return 'Prints on the network printer $address.';
  }

  @override
  String restDlgSummaryNone(String station) {
    return 'No printer from here: slips go to a device that prints $station (OrbixPOS on the kitchen PC) and to the Kitchen Display.';
  }

  @override
  String get waiterSignInTitle => 'Who is serving?';

  @override
  String get waiterSignInHelpTyped =>
      'Waiter, sign in with your own username and password.';

  @override
  String get waiterSignInHelpTiles =>
      'Waiter, tap your name and type your password.';

  @override
  String get waiterSearch => 'Search waiters';

  @override
  String get waiterUsername => 'Username';

  @override
  String get waiterPassword => 'Password';

  @override
  String get waiterSignIn => 'Sign in';

  @override
  String get waiterNext => 'Next';

  @override
  String get waiterPinNotAccepted => 'That PIN was not accepted.';

  @override
  String get waiterSignInNotAccepted => 'That sign-in was not accepted.';

  @override
  String get waiterAll => 'All';

  @override
  String get waiterNoMatch => 'No waiter matches.';

  @override
  String waiterSignInAs(String name) {
    return 'Sign in as $name';
  }

  @override
  String get waiterAllWaiters => 'All waiters';

  @override
  String waiterStartingWith(String letter) {
    return 'Waiters starting with $letter';
  }

  @override
  String restRegWaiterServing(String name) {
    return '$name is serving.';
  }

  @override
  String restRegCashierTile(String name) {
    return '$name (cashier)';
  }

  @override
  String restRegServedByToast(String waiter) {
    return 'Served by $waiter. Ask a manager to move this table to you (More → Transfer).';
  }

  @override
  String restRegNoUsableUnit(String product) {
    return '$product: no usable unit.';
  }

  @override
  String restRegCourseSent(int course) {
    return 'Course $course sent';
  }

  @override
  String get restRegSent => 'Sent';

  @override
  String restRegSentNoPrinter(String action) {
    return '$action. No kitchen or bar printer is set up for this branch.';
  }

  @override
  String restRegNotPrintedOne(String action, String stations) {
    return '$action, but $stations was not printed: no printer is chosen for it on this till. Choose one in Restaurant > Settings, then reprint.';
  }

  @override
  String restRegNotPrintedMany(String action, String stations) {
    return '$action, but $stations were not printed: no printer is chosen for them on this till. Choose one in Restaurant > Settings, then reprint.';
  }

  @override
  String restRegSentTo(String action, String stations) {
    return '$action to $stations.';
  }

  @override
  String get restRegListAnd => ' and ';

  @override
  String get restRegNothingSent => 'Nothing has been sent for this order yet.';

  @override
  String get restRegReprinted => 'Reprinted';

  @override
  String get restRegAddItemFirst => 'Add an item first.';

  @override
  String restRegBillPrinted(String amount) {
    return 'Bill printed: $amount.';
  }

  @override
  String get restRegVoidSent => 'Void sent';

  @override
  String restRegCancelDetail(String order, String reason) {
    return 'Cancel $order — $reason';
  }

  @override
  String restRegOrderCancelled(String order) {
    return '$order cancelled.';
  }

  @override
  String get restRegNothingToSplit =>
      'There is only one item — nothing to split.';

  @override
  String restRegMovedToNewCheck(String order) {
    return 'Moved to a new check, $order. Open it from the floor.';
  }

  @override
  String restRegMerged(String other, String order) {
    return '$other merged into $order.';
  }

  @override
  String get restRegNoOtherWaiters =>
      'No other waiters on this till yet. They appear after someone signs in on it.';

  @override
  String restRegMoveToWhichWaiter(String where) {
    return 'Move $where to which waiter?';
  }

  @override
  String restRegNowServedBy(String where, String name) {
    return '$where is now served by $name.';
  }

  @override
  String restRegMovedToTable(String table) {
    return 'Moved to table $table.';
  }

  @override
  String get restRegTabMenu => 'Menu';

  @override
  String restRegTabOrder(int count) {
    return 'Order ($count)';
  }

  @override
  String get restRegFloor => 'Floor';

  @override
  String get restRegSignOut => 'Sign out';

  @override
  String get restRegPrintingFor => 'Printing for';

  @override
  String get restRegAllTills => 'all tills';

  @override
  String get restRegSettings => 'Settings';

  @override
  String get restRegNewTakeaway => 'New takeaway';

  @override
  String get restRegTables => 'Tables';

  @override
  String restRegOrdersCount(int count) {
    return 'Orders ($count)';
  }

  @override
  String get restRegForbidden =>
      'Restaurant orders are not enabled for your login. Ask a manager to give you the \"Restaurant orders\" permission.';

  @override
  String get restRegUnsupported =>
      'This ERP server does not support restaurant orders yet. Update the ERP server, then try again.';

  @override
  String get restRegLoadError =>
      'Could not load the floor. Check the connection to the ERP.';

  @override
  String get restRegNoTables =>
      'No tables are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup). Takeaway works meanwhile.';

  @override
  String restRegPending(int count) {
    return 'Pending ($count)';
  }

  @override
  String restRegCompletedTodayCount(int count) {
    return 'Completed today ($count)';
  }

  @override
  String get restRegCompletedToday => 'Completed today';

  @override
  String get restRegAllWaiters => 'All waiters';

  @override
  String get restRegNoPaidToday => 'No bills paid today yet.';

  @override
  String get restRegNoOpenOrders => 'No open orders.';

  @override
  String get restRegOpenOrders => 'Open orders';

  @override
  String get restRegNoneOpen => 'None open.';

  @override
  String restRegItemCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$_temp0';
  }

  @override
  String restRegBillAmount(String amount) {
    return 'bill $amount';
  }

  @override
  String get restRegBillPrintedLower => 'bill printed';

  @override
  String get restRegWhoServing => 'Who\'s serving?';

  @override
  String restRegServingName(String name) {
    return 'Serving: $name';
  }

  @override
  String restRegSignOutName(String name) {
    return 'Sign out $name';
  }

  @override
  String get restRegKitchenPrinter => 'Kitchen printer';

  @override
  String get restRegAgentActive =>
      'Printing new kitchen and bar slips from every till. Keep this screen open.';

  @override
  String get restRegAgentInactive =>
      'Not printing yet. Open Settings, choose this PC\'s printer for a station, and tick \"Print ALL slips here\".';

  @override
  String get restRegStationsForbidden =>
      'This login may not see the stations. Ask a manager.';

  @override
  String get restRegNothingPrinted => 'Nothing printed yet.';

  @override
  String get restRegWaitingForOrders => 'Waiting for orders…';

  @override
  String get restRegSearchMenu => 'Search the menu…';

  @override
  String get restRegNoMenuItems => 'No menu items';

  @override
  String get restRegNoPrice => 'No price';

  @override
  String restRegGuestCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count guests',
      one: '1 guest',
    );
    return '$_temp0';
  }

  @override
  String restRegWaiterName(String name) {
    return 'Waiter: $name';
  }

  @override
  String get restRegAddCustomerName => 'Add customer name';

  @override
  String get restRegChangeCustomerName => 'Change customer name';

  @override
  String get restRegMore => 'More';

  @override
  String get restRegMenuTransfer => 'Transfer to another waiter…';

  @override
  String get restRegMenuMove => 'Move to another table';

  @override
  String get restRegMenuSplit => 'Split the bill…';

  @override
  String get restRegMenuMerge => 'Merge another order into this…';

  @override
  String get restRegMenuReprint => 'Reprint last kitchen/bar slips';

  @override
  String get restRegMenuCancel => 'Cancel order';

  @override
  String restRegReadOnlyBanner(String waiter) {
    return 'Served by $waiter. You can see this order but not change it — ask a manager to move the table to you (More → Transfer).';
  }

  @override
  String get restRegEmptyTicket =>
      'Tap menu items to build the order.\nLong-press for choices, a course or a note.';

  @override
  String get restRegNewNotSent => 'NEW — NOT SENT YET';

  @override
  String get restRegSentGroup => 'SENT';

  @override
  String get restRegSend => 'Send';

  @override
  String restRegSendCount(int count) {
    return 'Send ($count)';
  }

  @override
  String restRegFireCount(int count) {
    return 'Fire ($count)';
  }

  @override
  String get restRegReprintBill => 'Reprint bill';

  @override
  String get restRegBill => 'Bill';

  @override
  String restRegBillCurrency(String currency) {
    return 'Bill ($currency)';
  }

  @override
  String get restRegEstimated => 'Estimated';

  @override
  String get restRegPay => 'PAY';

  @override
  String get restRegPaymentAtCashier => 'Payment is taken at the cashier';

  @override
  String restRegCourseChip(int course) {
    return 'Course $course';
  }

  @override
  String get restRegNextCourseTip => 'Move to the next course';

  @override
  String get restRegHeld => 'Held';

  @override
  String get restRegHold => 'Hold';

  @override
  String get restRegReleaseTip => 'Release: send with the next Send';

  @override
  String get restRegHoldTip => 'Hold until fired';

  @override
  String restRegVoided(String reason) {
    return 'Voided: $reason';
  }

  @override
  String get restRegReady => 'READY';

  @override
  String get restRegNoStation => 'No station';

  @override
  String restRegRound(int round) {
    return 'round $round';
  }

  @override
  String restRegCourseLower(int course) {
    return 'course $course';
  }

  @override
  String get restRegVoid => 'Void';

  @override
  String get restRegOpenUnderMinute => '<1m';

  @override
  String restRegOpenMinutes(int minutes) {
    return '${minutes}m';
  }

  @override
  String restRegOpenHours(int hours, int minutes) {
    return '${hours}h ${minutes}m';
  }

  @override
  String get restRegBillPrintedTag => 'BILL PRINTED';

  @override
  String get restRegPaidTag => 'PAID';

  @override
  String get restRegNoItemsYet => 'No items yet.';

  @override
  String get restRegNewTag => 'NEW';

  @override
  String get restRegHeldTag => 'HELD';

  @override
  String get restRegBillTag => 'BILL';

  @override
  String get restRegTotalTag => 'TOTAL';

  @override
  String get restRegTableFree => 'Free';

  @override
  String get restRegTableOccupied => 'Occupied';

  @override
  String get restRegTableBillPrinted => 'Bill printed';

  @override
  String get restRegFoodReady => 'Food ready';

  @override
  String restRegSeats(int seats) {
    return 'seats $seats';
  }

  @override
  String get sessionGroupCash => 'Cash drawer';

  @override
  String get sessionGroupSales => 'Sales and customers';

  @override
  String get sessionGroupReports => 'Reports';

  @override
  String get sessionGroupTill => 'This till';

  @override
  String get sessionTitle => 'Session';

  @override
  String get sessionCloseMenuTooltip => 'Close the session menu';

  @override
  String get sessionInfoStatus => 'Status';

  @override
  String get sessionInfoOpened => 'Opened';

  @override
  String get sessionInfoFloat => 'Float';

  @override
  String get sessionFiguresUnavailable =>
      'Shift figures unavailable — reconnect to refresh.';

  @override
  String get sessionSignOut => 'Sign out';

  @override
  String get sessionNeedsServer => 'Needs the server — the till is offline';

  @override
  String get sessionOfflineSalesTitle => 'Offline sales';

  @override
  String sessionOfflineWaiting(int count) {
    return 'OFFLINE · $count waiting to sync';
  }

  @override
  String sessionWaitingToSync(int count) {
    return '$count waiting to sync';
  }

  @override
  String get sessionOfflineSalesSubtitle => 'Sync, held sales, go offline';

  @override
  String get sessionChangePinTitle => 'Change my PIN';

  @override
  String get sessionChangePinSubtitle =>
      'A 4-digit PIN to sign in with instead of your password';

  @override
  String get sessionXReadSubtitle => 'Mid-shift drawer report — resets nothing';

  @override
  String get sessionPayoutTitle => 'Cash payout';

  @override
  String get sessionPayoutSubtitle =>
      'Cash paid out of the drawer — manager approves';

  @override
  String get sessionOnlyWhileOpen => 'Only while the session is open';

  @override
  String get sessionExpenseTitle => 'Till expense';

  @override
  String get sessionExpenseSubtitle =>
      'Cash paid out for the business — by category';

  @override
  String get sessionCustomerAccountTitle => 'Customer account';

  @override
  String get sessionCustomerAccountSubtitle =>
      'Balance owed · take a debt payment';

  @override
  String get sessionTodaysSalesTitle => 'Today\'s sales';

  @override
  String get sessionTodaysSalesSubtitle => 'Look up & reprint a receipt';

  @override
  String get sessionDashboardTitle => 'Sales dashboard';

  @override
  String get sessionDashboardSubtitle =>
      'Sales by day, payment type and department';

  @override
  String get sessionAddProductTitle => 'Add a product';

  @override
  String get sessionAddProductSubtitle =>
      'Name, price, department — sellable straight away';

  @override
  String get sessionRecentReceiptsTitle => 'Recent receipts';

  @override
  String get sessionRecentReceiptsSubtitle =>
      'Reprint from this device (offline)';

  @override
  String get sessionLanguageSubtitle => 'Screen and receipt language';

  @override
  String get sessionCloseTitle => 'Close session';

  @override
  String get sessionCloseSubtitle => 'Count the drawer → variance';

  @override
  String get sessionAlreadyClosed => 'The session is already closed';

  @override
  String get sessionReconcileTitle => 'Reconcile (Z-read)';

  @override
  String get sessionReconcileSubtitle => 'Post the variance — this is final';

  @override
  String get sessionCloseFirst => 'Close the session first';

  @override
  String get sessionZReadReprintTitle => 'Z-read (reprint)';

  @override
  String get sessionZReadReprintSubtitle =>
      'The final figures for a reconciled session';

  @override
  String get sessionAvailableOnceReconciled =>
      'Available once the session is reconciled';

  @override
  String get sessionReportsTitle => 'Session reports';

  @override
  String get sessionReportsSubtitle =>
      'Past shifts: report, Z-read copy, items sold';

  @override
  String get sessionPinMismatch => 'The two new PINs do not match.';

  @override
  String get sessionPinSet => 'Your PIN is set.';

  @override
  String get sessionPinCurrent => 'Current PIN or password';

  @override
  String get sessionPinNew => 'New PIN (4 digits)';

  @override
  String get sessionPinAgain => 'New PIN again';

  @override
  String get sessionSavePin => 'Save PIN';

  @override
  String get sessionApprovalNotConfirmed =>
      'Could not confirm that approval. Please try again.';

  @override
  String get sessionApprovalNotAccepted =>
      'That approval was not accepted. Ask a supervisor who can reconcile the till.';

  @override
  String get sessionApprovedByFallback => 'a manager';

  @override
  String sessionNumber(String number) {
    return 'Session $number';
  }

  @override
  String sessionPayoutDetail(String amount, String reason) {
    return 'Pay out $amount — $reason';
  }

  @override
  String sessionProductAdded(String name) {
    return '$name added. Search for it to sell it.';
  }

  @override
  String get sessionUnfinishedTitle => 'Sales not finished';

  @override
  String sessionUnfinishedBasket(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'The sale on the screen has $count lines and is not paid.',
      one: 'The sale on the screen has 1 line and is not paid.',
    );
    return '$_temp0';
  }

  @override
  String sessionUnfinishedHeld(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count sales are on hold.',
      one: '1 sale is on hold.',
    );
    return '$_temp0';
  }

  @override
  String get sessionUnfinishedAsk =>
      'Once the session is closed they must be rung up again on the next one. Close it anyway?';

  @override
  String sessionOpenOrdersTitle(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count restaurant orders are still open',
      one: '1 restaurant order is still open',
    );
    return '$_temp0';
  }

  @override
  String sessionOpenOrdersBody(String where) {
    return '$where.\n\nThey stay open for the next shift and are paid from any till. Close this session anyway?';
  }

  @override
  String get sessionNoPrinter =>
      'No receipt printer set — configure one in Setup.';

  @override
  String get sessionPrinted => 'Printed.';

  @override
  String get sessionPrintFailed => 'Could not print the report.';

  @override
  String get sessionSalesAllTenders => 'Sales (all tenders)';

  @override
  String get sessionOpeningFloat => 'Opening float';

  @override
  String get sessionCashSales => 'Cash sales';

  @override
  String get sessionPayouts => 'Payouts';

  @override
  String get sessionExpectedCash => 'Expected cash';

  @override
  String sessionInvoiceCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count invoices',
      one: '1 invoice',
    );
    return '$_temp0';
  }

  @override
  String get sessionTakingsHidden =>
      'Sales and payment totals are hidden from the person who counts the drawer. A manager can open the full report.';

  @override
  String get sessionXReadNote =>
      'An X-read does not close the shift and resets nothing.';

  @override
  String sessionApprovedBy(String name) {
    return 'Approved by $name.';
  }

  @override
  String get sessionFinishShift => 'Finish shift';

  @override
  String get sessionExpected => 'Expected';

  @override
  String get sessionCounted => 'Counted';

  @override
  String get sessionVariance => 'Variance';

  @override
  String get sessionZReadReprintNote =>
      'This is a reprint. The figures are identical to the original — the Z-read is read-only and posts nothing.';

  @override
  String get sessionByTender => 'By tender';

  @override
  String get sessionEnterAmount => 'Enter an amount.';

  @override
  String get sessionReasonTooShort =>
      'Say what the cash is for (at least a few words).';

  @override
  String get sessionPayoutRecorded => 'Payout recorded.';

  @override
  String get sessionPayoutPosted => 'Payout recorded and posted to the ledger.';

  @override
  String get sessionPayoutRefundHint =>
      'To give a customer their money back, reverse the sale from Today\'s sales instead — that also returns the stock and corrects the VAT.';

  @override
  String sessionAmountLabel(String currency) {
    return 'Amount ($currency)';
  }

  @override
  String get sessionReasonRequired => 'Reason (required)';

  @override
  String get sessionPayoutLedgerNote =>
      'A paid-out is booked to the ledger as an expense against the drawer, so the reason is what the entry is filed under.';

  @override
  String get sessionRecord => 'Record';

  @override
  String get sessionCategoryInvalid =>
      'Choose or type a category (2 to 40 letters).';

  @override
  String get sessionExpensePosted =>
      'Expense recorded and posted to the ledger.';

  @override
  String get sessionCategoryRequired => 'Category (required)';

  @override
  String get sessionExpenseWhatFor => 'What was it for? (required)';

  @override
  String get sessionExpenseNote =>
      'The cash leaves the drawer and is booked to the ledger as an expense under this category. It shows on the X-read and Z-read.';

  @override
  String sessionNoSaleMatches(String query) {
    return 'No sale today matches \"$query\".';
  }

  @override
  String get sessionCouldNotLoadSales => 'Could not load sales.';

  @override
  String get sessionNoSalesToday => 'No sales at this branch today.';

  @override
  String get sessionLoadEarlierSales => 'Load earlier sales';

  @override
  String get sessionCouldNotLoadTryAgain => 'Could not load. Try again';

  @override
  String sessionInvoiceReversed(String number) {
    return '$number  ·  Reversed';
  }

  @override
  String sessionInvoiceItemsReturned(String number) {
    return '$number  ·  Items returned';
  }

  @override
  String get sessionEarlierSales => 'Earlier sales';

  @override
  String get sessionEarlierHint =>
      'Type a receipt number or customer name, then press Enter.';

  @override
  String sessionEarlierNone(String query) {
    return 'No sale at this branch matches \"$query\".';
  }

  @override
  String get sessionSalesSearchHint => 'Receipt number or customer';

  @override
  String get sessionRecentReceiptsDialogTitle =>
      'Recent receipts (this device)';

  @override
  String get sessionNoReceiptsOnDevice => 'No receipts on this device yet.';

  @override
  String get sessionEnterCounted => 'Enter the counted cash.';

  @override
  String get sessionClosedTitle => 'Session closed';

  @override
  String get sessionCountDrawerPrompt =>
      'Count the drawer and enter the cash total.';

  @override
  String sessionCountedCashLabel(String currency) {
    return 'Counted cash ($currency)';
  }

  @override
  String get sessionBlindClosedNote =>
      'Session closed. A supervisor will check the count and settle the drawer.';

  @override
  String get sessionExpectedFormula =>
      'Expected = float + cash sales − payouts (cash tenders only; card & mobile money settle separately).';

  @override
  String get sessionReconcilePostsVariance =>
      'Reconcile (Z-read) posts this variance — supervisor.';

  @override
  String get sessionReconcileDialogTitle => 'Reconcile session';

  @override
  String get sessionReconcileBody =>
      'This finalises the session and posts the cash variance to the general ledger. This cannot be undone — but the Z-read can be reprinted afterwards, so nothing is lost if the paper jams.';

  @override
  String get sessionReconcileButton => 'Reconcile';

  @override
  String get sessionSafeDropTitle => 'Safe drop';

  @override
  String sessionSafeDropSubtitle(String safe) {
    return 'Move cash from the drawer to $safe — manager approves';
  }

  @override
  String get sessionTopUpTitle => 'Add float';

  @override
  String sessionTopUpSubtitle(String safe) {
    return 'Move cash from $safe to the drawer — manager approves';
  }

  @override
  String sessionSafeDropHint(String safe) {
    return 'Count the cash, put it in $safe, then record it here.';
  }

  @override
  String sessionTopUpHint(String safe) {
    return 'Take the cash from $safe, put it in the drawer, then record it here.';
  }

  @override
  String get sessionNoteOptional => 'Note (optional)';

  @override
  String sessionSafeDropDetail(String amount, String safe) {
    return '$amount to $safe';
  }

  @override
  String sessionTopUpDetail(String amount, String safe) {
    return '$amount from $safe';
  }

  @override
  String sessionSafeDropRecorded(String amount) {
    return 'Safe drop recorded: $amount.';
  }

  @override
  String sessionTopUpRecorded(String amount) {
    return 'Float added: $amount.';
  }

  @override
  String get sessionFloatAdded => 'Float added';

  @override
  String get sessionSafeDrops => 'Safe drops';

  @override
  String get sessionCountNotesPrompt =>
      'Count the notes and coins in the drawer. Enter how many of each.';

  @override
  String get sessionCountNotes => 'Notes';

  @override
  String get sessionCountCoins => 'Coins';

  @override
  String sessionCountNoteOrCoin(String value) {
    return '$value (note or coin)';
  }

  @override
  String sessionCountHowMany(String value) {
    return 'How many of $value';
  }

  @override
  String get sessionCountCashTotal => 'Cash counted';

  @override
  String sessionCountMobileLabel(String currency) {
    return 'Mobile money total ($currency), optional';
  }

  @override
  String sessionCountCardLabel(String currency) {
    return 'Card total ($currency), optional';
  }

  @override
  String get sessionCountedSystem => 'Counted and system';

  @override
  String sessionCountLine(String counted) {
    return 'Counted $counted';
  }

  @override
  String sessionCountSystemLine(
    String counted,
    String system,
    String difference,
  ) {
    return 'Counted $counted, system $system, difference $difference';
  }

  @override
  String get sessionExpectedFormulaSafe =>
      'Expected = float + float added + cash sales − payouts − safe drops (cash tenders only; card & mobile money settle separately).';

  @override
  String sessionReconcileDifference(String amount) {
    return 'Cash difference: $amount';
  }

  @override
  String get sessionVarianceReasonRequired =>
      'Reason for the difference (required)';

  @override
  String get sessionVarianceReasonOptional =>
      'Reason for the difference (optional)';

  @override
  String get sessionVarianceReasonMissing =>
      'Give the reason for the cash difference (at least 3 letters).';

  @override
  String get sessionOwnShiftRefused =>
      'You cannot confirm your own shift. Ask a supervisor to confirm it.';

  @override
  String get sessionSyncBeforeClosingTitle => 'Sync before closing';

  @override
  String get sessionOpenedOfflineBody =>
      'This shift was opened offline. It can be closed once it and its sales have reached the server.';

  @override
  String get sessionUnsyncedSalesBody =>
      'This shift still has offline sales that have not reached the server. Close it once they have synced, so the Z-report includes them.';

  @override
  String get sessionSyncNow => 'Sync now';

  @override
  String get sessionSignOutQuestion => 'Sign out?';

  @override
  String sessionSignOutOfflineBody(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'The till is offline. After signing out, only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back. The $count offline sales stay safely on the device.',
      one:
          'The till is offline. After signing out, only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back. The 1 offline sale stays safely on the device.',
    );
    return '$_temp0';
  }

  @override
  String sessionSignOutWaitingBody(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$count offline sales are still waiting to sync. They stay safely on the device and are sent after the next sign-in.',
      one:
          '1 offline sale is still waiting to sync. It stays safely on the device and is sent after the next sign-in.',
    );
    return '$_temp0';
  }

  @override
  String get sessionReportsNotOnServer =>
      'This server does not have session reports yet. Ask for the ERP update.';

  @override
  String get sessionReportsForbidden =>
      'You do not have permission to view session reports.';

  @override
  String get sessionReportsLoadFailed => 'Could not load the session reports.';

  @override
  String get sessionScopeThisTill => 'This till';

  @override
  String get sessionScopeBranch => 'Branch';

  @override
  String sessionReportsLastDays(int days) {
    return 'The last $days days, newest first.';
  }

  @override
  String sessionReportsNone(int days) {
    return 'No sessions in the last $days days.';
  }

  @override
  String get sessionStatusOpen => 'Open';

  @override
  String get sessionStatusClosed => 'Closed';

  @override
  String get sessionStatusReconciled => 'Reconciled';

  @override
  String sessionOpenedStillOpen(String opened) {
    return '$opened  ·  still open';
  }

  @override
  String get sessionProvisionalNote =>
      'Provisional: this session is not reconciled yet, so its sales can still change and the cash is not counted.';

  @override
  String get sessionSales => 'Sales';

  @override
  String get sessionNetSales => 'Net sales';

  @override
  String get sessionDiscounts => 'Discounts';

  @override
  String get sessionOfWhichVat => 'of which VAT';

  @override
  String sessionPaidSales(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count paid sales',
      one: '1 paid sale',
    );
    return '$_temp0';
  }

  @override
  String get sessionPaymentTypes => 'Payment types';

  @override
  String get sessionDepartments => 'Departments';

  @override
  String get sessionWaiters => 'Waiters';

  @override
  String sessionWaiterBills(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count bills',
      one: '1 bill',
    );
    return '$_temp0';
  }

  @override
  String sessionWaiterGuests(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count guests',
      one: '1 guest',
    );
    return '$_temp0';
  }

  @override
  String sessionWaiterVoided(String qty) {
    return '$qty voided';
  }

  @override
  String get sessionItemsSold => 'Items sold';

  @override
  String get sessionNothingSold => 'Nothing sold.';

  @override
  String sessionItemsSoldSummary(int count, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items, $amount - print the list below.',
      one: '1 item, $amount - print the list below.',
    );
    return '$_temp0';
  }

  @override
  String get sessionBillsOpenNow => 'Bills open now';

  @override
  String get sessionBillsOpenAtClose => 'Bills still open at close';

  @override
  String get sessionTakeaway => 'Takeaway';

  @override
  String sessionBillAmount(String amount) {
    return 'bill $amount';
  }

  @override
  String get sessionNotBilled => 'not billed';

  @override
  String get sessionNotInSales => 'Not in this session\'s sales.';

  @override
  String get sessionPrintItemsSold => 'Print items sold';

  @override
  String get sessionZReadCopy => 'Z-read copy';

  @override
  String get shiftPickTillFirst => 'Pick a till first.';

  @override
  String get shiftBusinessMode => 'Business mode';

  @override
  String get shiftChooseTill => 'Choose a till';

  @override
  String get shiftNewTill => 'New till';

  @override
  String get shiftOpenShiftTitle => 'Open shift';

  @override
  String get shiftSalesDashboard => 'Sales dashboard';

  @override
  String get shiftTodaysSales => 'Today\'s sales';

  @override
  String get shiftSignOut => 'Sign out';

  @override
  String get shiftTillsOffline =>
      'The till is offline, so the till list cannot be read.';

  @override
  String get shiftCouldNotLoadTills => 'Could not load tills.';

  @override
  String get shiftNoActiveTills => 'No active tills on this branch yet.';

  @override
  String shiftTileYourShift(String code) {
    return '$code · Your shift';
  }

  @override
  String get shiftOfflineNoTillYet =>
      'No till has been used on this device yet, so an offline shift cannot be opened. Wait for the connection.';

  @override
  String shiftOfflineTillNotAllowed(String till) {
    return '$till is not allowed to sell offline. Wait for the connection.';
  }

  @override
  String shiftOfflineServerShiftOpen(String till, String holder) {
    return '$till has a shift open on the server ($holder), so an offline shift cannot be opened on it.';
  }

  @override
  String shiftResumeOfflineOn(String till) {
    return 'Resume your shift on $till offline';
  }

  @override
  String shiftSellOfflineOn(String till) {
    return 'Sell offline on $till';
  }

  @override
  String get shiftResumeOfflineBody =>
      'Your shift is still open on the server. Sales are kept on this till and added to that shift when the connection is back.';

  @override
  String get shiftSellOfflineBody =>
      'Opens a provisional shift with the float below. Sales are kept on this till; the server creates the shift and posts them when the connection is back.';

  @override
  String get shiftResumeOffline => 'Resume offline';

  @override
  String get shiftOpenOfflineShift => 'Open offline shift';

  @override
  String get shiftSwitchOfflineAndOpen => 'Switch to offline and open shift';

  @override
  String shiftOpeningFloat(String currency) {
    return 'Opening float ($currency)';
  }

  @override
  String get shiftOpenSession => 'Open session';

  @override
  String get shiftYourShift => 'Your shift';

  @override
  String shiftOwnShiftNotLoaded(String till, String since) {
    return 'You have a shift open on $till$since, but we could not load it just now. Refresh and try again.';
  }

  @override
  String get shiftGotIt => 'Got it';

  @override
  String get shiftTillInUse => 'Till in use';

  @override
  String shiftHeldByColleague(String holder, String till, String since) {
    return '$holder has a shift open on $till$since. A shift only ends once the drawer is counted — that cashier can close it from their own sign-in, or an administrator can close it in the ERP.';
  }

  @override
  String get shiftStillOpenTitle => 'Your shift is still open';

  @override
  String shiftStillOpenBody(String till, String since) {
    return 'You already have a shift open on $till$since. Carry on where you left off, or count the drawer and close it.';
  }

  @override
  String get shiftAskSupervisorToClose =>
      'If you\'re not carrying on, ask a supervisor to close it for you.';

  @override
  String get shiftCloseShift => 'Close shift';

  @override
  String get shiftResumeShift => 'Resume shift';

  @override
  String get shiftResumeFailedTitle => 'Couldn\'t reopen your shift';

  @override
  String shiftResumeFailedBody(String till) {
    return 'Your shift on $till is still open, so nothing has been lost. Ask a supervisor for POS session access, or count the drawer and close the shift.';
  }

  @override
  String get shiftNotNow => 'Not now';

  @override
  String get shiftClosedTillFree => 'Shift closed. The till is free again.';

  @override
  String shiftSince(String time) {
    return ' since $time';
  }

  @override
  String get shiftTillName => 'Till name';

  @override
  String get shiftCreate => 'Create';

  @override
  String get shiftTillCreated => 'Till created.';

  @override
  String get shiftCountDrawerFirst =>
      'Count the drawer and enter the cash total.';

  @override
  String get shiftCloseYourShift => 'Close your shift';

  @override
  String get shiftClosed => 'Shift closed';

  @override
  String shiftCountCashIn(String till) {
    return 'Count the cash in the $till drawer and enter the total. This is what the shift is settled against.';
  }

  @override
  String shiftCountedCash(String currency) {
    return 'Counted cash ($currency)';
  }

  @override
  String get shiftExpected => 'Expected';

  @override
  String get shiftCounted => 'Counted';

  @override
  String get shiftVariance => 'Variance';

  @override
  String get shiftSupervisorReconciles =>
      'A supervisor reconciles the shift to post the variance. The till is free to use now.';

  @override
  String loginTapsLeft(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count more taps for Server setup.',
      one: '1 more tap for Server setup.',
    );
    return '$_temp0';
  }

  @override
  String get loginSignIn => 'Sign in';

  @override
  String get loginEnter => 'Enter';

  @override
  String get loginWaiters => 'Waiters';

  @override
  String get loginTapYourName =>
      'Tap your name, then enter your PIN or password.';

  @override
  String get loginSearchWaiters => 'Search waiters';

  @override
  String get loginSubtitle => 'Open your till and start your shift.';

  @override
  String get loginUsername => 'Username';

  @override
  String get loginPassword => 'Password';

  @override
  String get loginNoConnection => 'No connection to the ERP';

  @override
  String get loginOfflineHelp =>
      'If you signed in on this till while it was online in the last 14 days, you can sign in offline and keep selling. Sales are kept on the till and sent once you sign in online again.';

  @override
  String get loginSignInOffline => 'Sign in offline';

  @override
  String get loginHideKeyboard => 'Hide keyboard';

  @override
  String get loginShowKeyboard => 'Show keyboard';

  @override
  String get loginServerSetup => 'Server setup';

  @override
  String get loginAsideHeadline => 'A fast, dependable till for every counter.';

  @override
  String get loginAsideTick1 => 'Fast, scanner-first checkout';

  @override
  String get loginAsideTick2 =>
      'Multi-tender: cash, card, mobile money, cheque & split';

  @override
  String get loginAsideTick3 => 'Server-authoritative pricing, VAT & totals';

  @override
  String get loginAsideTick4 =>
      'Reliable sales that ride out brief network blips';

  @override
  String get loginAsideTick5 => 'Built-in X-read, close, and Z-read reconcile';

  @override
  String get approvalEnterCredentials =>
      'Enter the manager username and password.';

  @override
  String get approvalManagerUsername => 'Manager username';

  @override
  String get approvalManagerPassword => 'Manager password';

  @override
  String get approvalStaySignedIn =>
      'You stay signed in — this only checks the manager’s authority for this one action.';

  @override
  String get approvalApprove => 'Approve';

  @override
  String get syncAllOnServer => 'All offline sales are on the server.';

  @override
  String syncStillWaiting(int count) {
    return '$count still waiting — the till keeps trying.';
  }

  @override
  String get syncServerAnswers => 'The server answers.';

  @override
  String get syncStillNoAnswer => 'Still no answer from the server.';

  @override
  String get syncTitle => 'Offline sales';

  @override
  String get syncTillIs => 'Till is';

  @override
  String syncOfflineSinceManual(String when) {
    return 'OFFLINE since $when (switched by a manager)';
  }

  @override
  String syncOfflineSinceNoConnection(String when) {
    return 'OFFLINE since $when (no connection)';
  }

  @override
  String get syncOnline => 'Online';

  @override
  String get syncWaitingToSync => 'Waiting to sync';

  @override
  String get syncSellingStops => 'Offline selling stops';

  @override
  String get syncLastSync => 'Last sync';

  @override
  String get syncLastProblem => 'Last problem';

  @override
  String get syncPricesAsOf => 'Prices as of';

  @override
  String get syncOfflineSelling => 'Offline selling';

  @override
  String get syncAllowedOnTill => 'Allowed on this till';

  @override
  String get syncNotAllowedOnTill => 'Not allowed on this till';

  @override
  String get syncStoredWith => 'Sales stored with';

  @override
  String get syncStoredSales => 'Stored sales';

  @override
  String get syncCannotOpen =>
      'Cannot be opened on this device (another Windows user, or the device key changed). Nothing is written over them.';

  @override
  String get syncHeldForManager => 'Held for a manager';

  @override
  String get syncHeldExplain =>
      'The server did not post these. They are on the manager’s offline review list; nothing more to do on the till.';

  @override
  String get syncDismiss => 'Dismiss';

  @override
  String get syncCheckConnection => 'Check the connection';

  @override
  String get syncBackOnlineNow => 'Back online now';

  @override
  String get syncGoOffline => 'Go offline';

  @override
  String get syncRefreshingPrices => 'Refreshing prices…';

  @override
  String get syncRefreshPrices => 'Refresh prices';

  @override
  String get syncSyncing => 'Syncing…';

  @override
  String get syncSyncNow => 'Sync now';

  @override
  String offlineSwitchDetail(String till) {
    return 'The server is answering. Till $till will sell offline until it answers quickly again.';
  }

  @override
  String get offlineNotSwitched => 'Not switched — the till stays online.';

  @override
  String get offlineSwitched =>
      'Offline. Sales are kept on this till and sent when the server is back.';

  @override
  String get offlineTillNotAllowed =>
      'This till is not allowed to sell offline. An administrator can allow it under POS › Tills.';

  @override
  String get offlineDetails => 'Details';

  @override
  String get offlineBanner =>
      'OFFLINE — sales are kept on this till until the server is back';

  @override
  String offlineBannerDetail(int count, String time) {
    return '$count waiting to sync · prices as of $time · cash, mobile money or card only — no discounts or refunds';
  }

  @override
  String offlineSellingStopsAt(String time) {
    return 'Offline selling stops at $time unless the till reaches the server.';
  }

  @override
  String get offlineSignedInOffline =>
      'Signed in offline: sales are sent after the next online sign-in.';

  @override
  String offlineServerBackSignIn(String time) {
    return 'The server is back. Finish this sale, then sign in online so the offline sales can be sent (by $time at the latest).';
  }

  @override
  String offlineServerBackReturn(String time) {
    return 'The server is back. Finish this sale — the till returns online after it (by $time at the latest).';
  }

  @override
  String get offlineSignInOnline => 'Sign in online';

  @override
  String get offlineNoConnection => 'No connection to the ERP.';

  @override
  String get offlineSwitchPrompt =>
      'Switch to offline to keep selling? Sales are kept on this till and sent when the connection is back.';

  @override
  String get offlineTillNotSetUp =>
      'This till is not set up to sell offline. Wait for the connection, or ask an administrator to allow offline selling for it.';

  @override
  String get offlineSwitchToOffline => 'Switch to offline';

  @override
  String get offlineCannotOpen =>
      'Offline sales on this device cannot be opened. Ask your supervisor.';

  @override
  String offlineSending(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Sending $count offline sales…',
      one: 'Sending 1 offline sale…',
    );
    return '$_temp0';
  }

  @override
  String offlineWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count offline sales waiting to sync',
      one: '1 offline sale waiting to sync',
    );
    return '$_temp0';
  }

  @override
  String offlineWaitingError(int count, String error) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count offline sales waiting to sync — $error',
      one: '1 offline sale waiting to sync — $error',
    );
    return '$_temp0';
  }

  @override
  String offlineHeld(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count offline sales were held for a manager to review',
      one: '1 offline sale was held for a manager to review',
    );
    return '$_temp0';
  }

  @override
  String get receiptViewSaleReversed => 'Sale reversed';

  @override
  String get receiptViewRecordedOffline => 'Sale recorded offline';

  @override
  String get receiptViewReceipt => 'Receipt';

  @override
  String get receiptViewSaleComplete => 'Sale complete';

  @override
  String get receiptViewShowPrices => 'Show prices';

  @override
  String get receiptViewGiftReceipt => 'Gift receipt';

  @override
  String get receiptViewRefundReverse => 'Refund / reverse';

  @override
  String receiptViewReturned(String amount) {
    return 'Returned: $amount';
  }

  @override
  String get receiptViewItemsReturned => 'Items on this sale were returned';

  @override
  String get receiptViewReprintSlip => 'Reprint slip';

  @override
  String get receiptViewNoPrinter =>
      'No receipt printer set — configure one in Setup.';

  @override
  String get receiptViewPrinted => 'Printed.';

  @override
  String get receiptViewCouldNotPrint => 'Could not print the receipt.';

  @override
  String get receiptViewReverseTitle => 'Reverse this sale?';

  @override
  String get receiptViewReverseBody =>
      'This voids the whole sale and reverses revenue, VAT, cash and stock. Allowed while the session is open, and it needs a manager.';

  @override
  String get receiptViewReason => 'Reason';

  @override
  String receiptViewReverseDetail(String number, String amount) {
    return 'Receipt $number — $amount';
  }

  @override
  String get receiptViewNotApproved => 'Not approved — the sale stands.';

  @override
  String get receiptViewReversedToast => 'Sale reversed.';

  @override
  String receiptViewReversedBy(String name) {
    return 'Sale reversed — approved by $name.';
  }

  @override
  String get returnItemsTitle => 'Return items';

  @override
  String get returnItemsReturned => 'Items returned';

  @override
  String get returnSlipPrinted => 'Refund slip printed.';

  @override
  String get returnCouldNotPrintSlip => 'Could not print the refund slip.';

  @override
  String get returnTickItems =>
      'Tick the items coming back and enter how many of each.';

  @override
  String get returnEnterReason => 'Enter the reason for the return.';

  @override
  String get returnReasonTooLong => 'Keep the reason under 255 characters.';

  @override
  String returnApprovalDetail(int count, String number, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Receipt $number — return $count items, about $amount in cash',
      one: 'Receipt $number — return 1 item, about $amount in cash',
    );
    return '$_temp0';
  }

  @override
  String get returnNotApproved => 'Not approved — nothing was returned.';

  @override
  String get returnConfirmTitle => 'Return these items?';

  @override
  String returnConfirmBody(int count, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Return $count items and give about $amount back in cash from the drawer.',
      one: 'Return 1 item and give about $amount back in cash from the drawer.',
    );
    return '$_temp0';
  }

  @override
  String get returnAndRefund => 'Return & refund';

  @override
  String returnReceiptNo(String number) {
    return 'Receipt $number';
  }

  @override
  String get returnCannotReturn =>
      'Items on this sale cannot be returned at the till.';

  @override
  String returnAlreadyReturned(String amount) {
    return 'Already returned from this sale: $amount';
  }

  @override
  String get returnTickHowMany =>
      'Tick the items coming back and how many of each.';

  @override
  String get returnReasonHint => 'e.g. damaged bottle';

  @override
  String get returnEstimatedRefund => 'Estimated cash refund';

  @override
  String get returnEstimateNote =>
      'An estimate. The ERP works out the exact amount, and that is what you give back.';

  @override
  String returnLineStats(String sold, String returned, String left) {
    return 'Sold $sold · returned $returned · left $left';
  }

  @override
  String returnLineStatsUnit(
    String sold,
    String unit,
    String returned,
    String left,
  ) {
    return 'Sold $sold $unit · returned $returned · left $left';
  }

  @override
  String get returnFullyReturned => 'Fully returned';

  @override
  String get returnReturnLabel => 'Return';

  @override
  String get returnOneLess => 'One less';

  @override
  String get returnOneMore => 'One more';

  @override
  String get returnDamaged => 'Damaged';

  @override
  String get returnDamagedNoPlace =>
      'This branch has no quarantine location for damaged goods. Ask an administrator to add one, or return the item as normal.';

  @override
  String get returnExchange => 'Exchange for the basket';

  @override
  String get returnExchangeEmptyBasket =>
      'Put the new items in the basket first. Then open this receipt again and tap Exchange.';

  @override
  String get returnExchangeNoPrice =>
      'An item in the basket has no price yet. Fix its price first, then try the exchange again.';

  @override
  String get returnExchangeCurrency =>
      'The basket must be in the same currency as the receipt.';

  @override
  String get returnExchangeTitle => 'Exchange';

  @override
  String get returnExchangeBack => 'Items coming back';

  @override
  String get returnExchangeNew => 'New items';

  @override
  String get returnExchangePays => 'Customer pays';

  @override
  String get returnExchangeReceives => 'Customer receives';

  @override
  String get returnExchangeEven => 'Even exchange. No money changes hands.';

  @override
  String get returnExchangeCashReceived => 'Cash received';

  @override
  String get returnExchangeShort =>
      'The cash received is less than what the customer must pay.';

  @override
  String get returnExchangeEstimate =>
      'These amounts are estimates. ERP works out the exact amounts when you confirm.';

  @override
  String get returnExchangeConfirm => 'Confirm exchange';

  @override
  String get returnExchangeDone => 'Exchange complete';

  @override
  String get returnExchangePaid => 'Customer paid the difference';

  @override
  String get returnExchangeReceipt => 'New receipt';

  @override
  String get returnExchangePending =>
      'ERP did not answer, so we do not know if the exchange was saved. Do not hand over any cash, and do not sell the basket again.\n\nPress Retry: the same request is sent again, and ERP will not save it twice.';

  @override
  String returnExchangeApproval(String number, String amount, String total) {
    return 'Receipt $number: exchange items worth about $amount for new items of $total';
  }

  @override
  String get returnPendingBody =>
      'The ERP did not answer, so we can\'t tell whether the refund went through. Do not hand over any cash yet.\n\nPress Retry: the same request is sent again, and the ERP will not refund it twice.';

  @override
  String get returnGiveCustomer => 'Give the customer';

  @override
  String get returnInCashFromDrawer => 'in cash from the drawer';

  @override
  String returnRefundNo(String number) {
    return 'Refund $number';
  }

  @override
  String returnRefundNoApproved(String number, String name) {
    return 'Refund $number · approved by $name';
  }

  @override
  String get returnPrintSlip => 'Print slip';

  @override
  String get serialTitle => 'IMEI / serial number';

  @override
  String serialTag(int done, int needed) {
    return 'IMEI $done/$needed';
  }

  @override
  String serialPrompt(String name, int done, int needed) {
    return 'Scan or type the number of each $name. $done of $needed entered.';
  }

  @override
  String get serialAdd => 'Add number';

  @override
  String serialRemove(String number) {
    return 'Remove $number';
  }

  @override
  String serialMissing(String name) {
    return 'Enter the IMEI / serial number of each $name before payment.';
  }

  @override
  String serialNotInStock(String number) {
    return '$number is not in stock. It has already been sold or taken out.';
  }

  @override
  String serialAlreadyInBasket(String number) {
    return '$number is already in this sale.';
  }

  @override
  String get serialTooLong => 'That number is too long.';

  @override
  String serialEnough(int needed) {
    return 'All $needed numbers are entered. Remove one to change it.';
  }

  @override
  String serialNoAmount(String name) {
    return '$name is sold by IMEI / serial number, not by amount.';
  }

  @override
  String serialWholeOnly(String name) {
    return '$name is sold by IMEI / serial number, so the quantity must be a whole number.';
  }

  @override
  String serialNotOffline(String name) {
    return '$name needs its IMEI / serial number checked, so it cannot be sold offline.';
  }

  @override
  String get serialReturnTick => 'Tick each unit that came back.';

  @override
  String get prtSerial => 'IMEI/SN';

  @override
  String get prtWarrantyUntil => 'Warranty until';

  @override
  String get batchTitle => 'Batch';

  @override
  String batchNumber(String number) {
    return 'Batch $number';
  }

  @override
  String batchExpires(String date) {
    return 'Expires $date';
  }

  @override
  String get batchNone => 'No batch';

  @override
  String get batchExpired => 'Expired';

  @override
  String get batchExpiresSoon => 'Expires soon';

  @override
  String get batchNotEnough => 'Not enough';

  @override
  String get batchAutomatic => 'Automatic';

  @override
  String get batchAutomaticHint => 'Earliest expiry first';

  @override
  String get payApproveExpired => 'Get manager approval to sell expired stock';

  @override
  String get stepUpExpiredTitle => 'Manager approval — expired stock';

  @override
  String get stepUpExpiredPurpose =>
      'Sell these items although their batch has expired.';

  @override
  String get prtBatch => 'Batch';

  @override
  String get prtExpiry => 'Exp';

  @override
  String get displaySection => 'Customer display';

  @override
  String get displayEnable => 'A customer display is connected to this till';

  @override
  String get displayKind => 'Display type';

  @override
  String get displayKindNumbers => 'Numbers only (LED)';

  @override
  String get displayKindText => 'Two lines of text';

  @override
  String get displayCommands => 'Command set';

  @override
  String get displayCommandsPlain => 'Plain text';

  @override
  String get displayPort => 'COM port';

  @override
  String get displayPortNone => '— choose —';

  @override
  String get displayNoPorts =>
      'No COM ports found. Plug the display in, install its USB driver if it has one, then open this screen again.';

  @override
  String get displayBaud => 'Speed (baud)';

  @override
  String get displayLights => 'Use the TOTAL and CHANGE lights';

  @override
  String get displayIdleText => 'Text between sales';

  @override
  String get displayIdleHint => 'Empty = the shop\'s name';

  @override
  String get displayTest => 'Test display';

  @override
  String displayTestSentNumbers(String port) {
    return 'Sent to $port. The display should read 12345.67. If not, try another speed or port.';
  }

  @override
  String displayTestSentText(String port) {
    return 'Sent to $port. The display should show TEST and 12,345.67. If not, try another speed, port or command set.';
  }

  @override
  String displayTestFailed(String port) {
    return 'Could not reach the display on $port. Check the cable and that no other program uses the port.';
  }

  @override
  String get displayChoosePort =>
      'Choose the COM port of the customer display.';

  @override
  String get poleWelcome => 'WELCOME';

  @override
  String get poleTotal => 'TOTAL';

  @override
  String get polePaid => 'PAID';

  @override
  String get poleChange => 'CHANGE';

  @override
  String get poleThanks => 'THANK YOU';

  @override
  String get msgOrderDelivery => 'Delivery';

  @override
  String get enumLabelTenderDeposit => 'Booking deposit';

  @override
  String get enumLabelPayoutTips => 'Tips paid to waiters';

  @override
  String get enumLabelPayoutDepositRefund => 'Booking deposits given back';

  @override
  String get soldOutBadge => 'Sold out';

  @override
  String soldOutLeftBadge(String n) {
    return '$n left';
  }

  @override
  String soldOutRefused(String name) {
    return '$name is sold out.';
  }

  @override
  String soldOutOnlyLeft(String name, String n) {
    return 'Only $n left of $name.';
  }

  @override
  String soldOutBackOn(String name) {
    return '$name is available again.';
  }

  @override
  String soldOutMarked(String name) {
    return '$name is marked sold out.';
  }

  @override
  String soldOutLimited(String name, String n) {
    return '$name: $n left to sell.';
  }

  @override
  String get soldOutTitle => 'Sold out today';

  @override
  String get soldOutMenuSubtitle =>
      'Mark what is finished, or how many are left';

  @override
  String get soldOutFind => 'Find an item to mark';

  @override
  String get soldOutNone => 'Nothing is sold out.';

  @override
  String soldOutMarkedBy(String name) {
    return 'Marked by $name';
  }

  @override
  String get soldOutAvailable => 'Available again';

  @override
  String get soldOutTodayOnly =>
      'The list is cleared by itself for the next business day.';

  @override
  String get soldOutHowManyLeft => 'How many are left?';

  @override
  String get soldOutSetLeft => 'Sell only this many';

  @override
  String moneyMaybeRecorded(String msg) {
    return '$msg It may already be recorded.';
  }

  @override
  String get moneyNowRecorded => 'It is recorded now.';

  @override
  String get moneyNoAnswer =>
      'No answer from the server. It may already be recorded. Try again: it is never recorded twice.';

  @override
  String get moneyUnfinishedTitle => 'Finish this first';

  @override
  String get moneyUnfinishedBody =>
      'The server never answered, so this may or may not be recorded. Send it again: it is never recorded twice.';

  @override
  String get moneyRemoveEntry => 'Remove it';

  @override
  String get moneyLater => 'Later';

  @override
  String get moneySendAgain => 'Send again';

  @override
  String get moneyPaidBy => 'Paid by';

  @override
  String get moneySlipNoPrinter =>
      'It is recorded. No receipt printer is set up, so no slip was printed.';

  @override
  String moneySlipNotPrinted(String error) {
    return 'It is recorded, but the slip did not print: $error';
  }

  @override
  String get moneyMobileRefNeeded => 'Enter the mobile money reference.';

  @override
  String get moneyReference => 'Reference number';

  @override
  String get moneyReferenceOptional => 'Reference number (optional)';

  @override
  String get tipTitle => 'Tip';

  @override
  String get tipAdd => 'Tip';

  @override
  String get tipHint =>
      'The tip goes to the waiter. It is not part of the bill.';

  @override
  String get tipNone => 'No tip';

  @override
  String get tipCheckTitle => 'Is this tip right?';

  @override
  String tipCheckBody(String tip, String total) {
    return 'The tip is $tip on a bill of $total.';
  }

  @override
  String get tipCheckChange => 'Change it';

  @override
  String get tipCheckYes => 'Yes, it is right';

  @override
  String get tipNotOffered => 'This server does not record tips yet.';

  @override
  String tipRecorded(String amount, String name) {
    return 'Tip of $amount recorded for $name.';
  }

  @override
  String get tipVoidTitle => 'Remove tip';

  @override
  String get tipVoid => 'Remove';

  @override
  String tipForOrder(String order) {
    return 'Tip for $order';
  }

  @override
  String tipGoesTo(String name) {
    return 'Goes to $name';
  }

  @override
  String get tipPayTitle => 'Pay waiter\'s tips';

  @override
  String get tipPaySubtitle => 'Hand a waiter their tips from the drawer';

  @override
  String get tipPayNone => 'No tips are waiting to be paid.';

  @override
  String tipPayTooMuch(String amount) {
    return 'Only $amount is waiting for this waiter.';
  }

  @override
  String tipPayDetail(String amount, String name) {
    return 'Pay tips of $amount to $name';
  }

  @override
  String tipPaid(String amount, String name) {
    return '$amount in tips paid to $name.';
  }

  @override
  String get tipPayAction => 'Pay out';

  @override
  String get tipPayWho => 'Waiter';

  @override
  String get tipPayHint =>
      'Cash from the drawer. A slip prints for the waiter to sign.';

  @override
  String get bookStatusBooked => 'Booked';

  @override
  String get bookStatusSeated => 'Arrived';

  @override
  String get bookStatusNoShow => 'Did not come';

  @override
  String get bookStatusCancelled => 'Cancelled';

  @override
  String get bookReserved => 'Reserved';

  @override
  String bookReservedAt(String time) {
    return 'Reserved $time';
  }

  @override
  String bookReservedTitle(String table) {
    return '$table is reserved';
  }

  @override
  String bookReservedBody(String name, int people, String time) {
    return 'For $name, $people people, at $time.';
  }

  @override
  String get bookSeatAnyway => 'Seat others here';

  @override
  String get bookNotOffered => 'This server does not take bookings yet.';

  @override
  String bookSaved(String name) {
    return 'Booking for $name saved.';
  }

  @override
  String get bookWhichTable => 'Which table?';

  @override
  String get bookGiveBackFirst => 'Give the deposit back first, then cancel.';

  @override
  String bookCancelTitle(String name) {
    return 'Cancel the booking for $name?';
  }

  @override
  String get bookCancel => 'Cancel booking';

  @override
  String get bookCancelled => 'Booking cancelled.';

  @override
  String bookNoShowTitle(String name) {
    return 'Did $name not come?';
  }

  @override
  String get bookNoShowDeposit =>
      'The deposit stays here until it is given back or kept.';

  @override
  String get bookNoShow => 'Did not come';

  @override
  String get bookNoShowSaved => 'Marked as did not come.';

  @override
  String get bookNeedsShift => 'Open a shift first.';

  @override
  String bookDepositTaken(String money) {
    return 'Deposit of $money taken.';
  }

  @override
  String bookDepositGivenBack(String money) {
    return 'Deposit of $money given back.';
  }

  @override
  String bookDepositKept(String money) {
    return 'Deposit of $money kept.';
  }

  @override
  String get bookTitle => 'Bookings';

  @override
  String get bookDayBefore => 'Day before';

  @override
  String get bookDayAfter => 'Day after';

  @override
  String bookToday(String date) {
    return 'Today, $date';
  }

  @override
  String get bookNew => 'New booking';

  @override
  String get bookEdit => 'Change booking';

  @override
  String get bookNone => 'No bookings on this day.';

  @override
  String get bookTakeDeposit => 'Take a deposit';

  @override
  String get bookGiveBack => 'Give the deposit back';

  @override
  String get bookKeepDeposit => 'Keep the deposit';

  @override
  String bookDepositHeld(String money) {
    return 'Deposit held: $money';
  }

  @override
  String get bookArrived => 'They have arrived';

  @override
  String get bookNameNeeded => 'Enter the guest\'s name.';

  @override
  String get bookPartyNeeded => 'Enter how many people.';

  @override
  String get bookGuestName => 'Guest name';

  @override
  String get bookPhone => 'Phone';

  @override
  String get bookPeople => 'People';

  @override
  String get bookHowLong => 'How long';

  @override
  String bookHours(String h) {
    return '$h h';
  }

  @override
  String get bookTables => 'Tables (leave empty to choose on arrival)';

  @override
  String get bookNote => 'Note';

  @override
  String bookOnlyHeld(String money) {
    return 'Only $money is held.';
  }

  @override
  String get bookTakeDepositHint =>
      'It comes off the bill when the guests arrive. A slip prints.';

  @override
  String get bookGiveBackHint => 'Cash from the drawer. A manager approves it.';

  @override
  String bookKeepDepositHint(String money) {
    return 'The guests did not come. $money becomes the restaurant\'s. A manager approves it.';
  }

  @override
  String get dlvPreparing => 'Preparing';

  @override
  String get dlvOut => 'Out for delivery';

  @override
  String get dlvDelivered => 'Delivered';

  @override
  String get dlvReturned => 'Came back';

  @override
  String get dlvNameNeeded => 'Enter the customer\'s name.';

  @override
  String get dlvPhoneNeeded => 'Enter a phone number.';

  @override
  String get dlvAddressNeeded => 'Enter where it goes.';

  @override
  String get dlvNew => 'New delivery';

  @override
  String get dlvChange => 'Delivery details';

  @override
  String get dlvCustomerName => 'Customer name';

  @override
  String get dlvAddress => 'Address or directions';

  @override
  String dlvFee(String currency) {
    return 'Delivery fee ($currency)';
  }

  @override
  String get dlvRider => 'Rider';

  @override
  String get dlvRiderLater => 'Choose later';

  @override
  String get dlvStart => 'Start order';

  @override
  String get dlvWhichRider => 'Which rider?';

  @override
  String get dlvNoRiders =>
      'No riders yet. Add them under Deliveries > Riders.';

  @override
  String get dlvNotOffered => 'This server does not take delivery orders yet.';

  @override
  String dlvOutSaved(String order) {
    return '$order is out for delivery.';
  }

  @override
  String dlvReturnedTitle(String order) {
    return '$order came back?';
  }

  @override
  String get dlvCameBack => 'It came back';

  @override
  String get dlvReturnedHint => 'Say why, for example nobody was there.';

  @override
  String dlvReturnedSaved(String order) {
    return '$order came back. Void or cancel it if it will not be sold.';
  }

  @override
  String get dlvSaved => 'Delivery details saved.';

  @override
  String get dlvTitle => 'Deliveries';

  @override
  String get dlvMoneyFromRider => 'Money from rider';

  @override
  String get dlvRiders => 'Riders';

  @override
  String get dlvNone => 'No deliveries.';

  @override
  String get dlvOpenOrder => 'Open the order';

  @override
  String get dlvCancelled => 'Cancelled';

  @override
  String get dlvPaid => 'Paid';

  @override
  String get dlvSendOut => 'Send out';

  @override
  String dlvDeliveredSaved(String order) {
    return '$order is delivered.';
  }

  @override
  String get dlvMore => 'More';

  @override
  String get dlvRiderNameNeeded => 'Enter the rider\'s name.';

  @override
  String get dlvRiderName => 'Rider name';

  @override
  String get dlvAddRider => 'Add rider';

  @override
  String get dlvNoCustomer => 'Choose the customer for cash sales first.';

  @override
  String get dlvNothingOwed => 'No rider has money to bring.';

  @override
  String dlvMoneyTaken(String money, String name) {
    return '$money received from $name.';
  }

  @override
  String dlvOrders(int n) {
    return 'Orders: $n';
  }

  @override
  String get dlvPickOrders => 'Tick the orders that are being paid.';

  @override
  String dlvMoneyFromRiderName(String name) {
    return 'Money from $name';
  }

  @override
  String get dlvToCollect => 'To collect';

  @override
  String dlvFeeIncluded(String amount) {
    return 'Includes delivery fee $amount';
  }

  @override
  String chargeIncluded(String percent) {
    return 'Includes service charge $percent%';
  }

  @override
  String get chargeRemoveTitle => 'Remove service charge';

  @override
  String get chargeRemove => 'Remove charge';

  @override
  String get chargeRemoveHint => 'Why does this table not pay it?';

  @override
  String get chargeRemoved => 'Service charge removed';

  @override
  String get chargeRestore => 'Put service charge back';

  @override
  String get chargeRestored => 'Service charge is back on the bill.';

  @override
  String get cookedTitle => 'Was the food cooked?';

  @override
  String get cookedBody => 'Food or drinks already made are counted as wasted.';

  @override
  String get cookedYes => 'Yes, already made';

  @override
  String get cookedNo => 'No, not made';

  @override
  String payServiceCharge(String percent) {
    return 'Service charge $percent%';
  }

  @override
  String get payDeliveryFee => 'Delivery fee';

  @override
  String payUseDeposit(String amount) {
    return 'Use the booking deposit ($amount)';
  }

  @override
  String get payDepositUsed => 'Booking deposit';

  @override
  String get payLeftToPay => 'To pay now';

  @override
  String payTipAmount(String amount) {
    return 'Tip $amount';
  }

  @override
  String get payChangeAfterTip => 'Change to give, after the tip';

  @override
  String get payCollectTip => 'Still to collect for the tip';

  @override
  String get stepUpServiceChargeTitle => 'Manager approval — service charge';

  @override
  String get stepUpServiceChargePurpose =>
      'Take the service charge off this order, or put it back.';

  @override
  String get stepUpTipPayoutTitle => 'Manager approval — waiter\'s tips';

  @override
  String get stepUpTipPayoutPurpose =>
      'Hand a waiter their tips from the drawer.';

  @override
  String get stepUpDepositRefundTitle => 'Manager approval — give deposit back';

  @override
  String get stepUpDepositRefundPurpose =>
      'Give a booking deposit back in cash.';

  @override
  String get stepUpDepositKeepTitle => 'Manager approval — keep deposit';

  @override
  String get stepUpDepositKeepPurpose =>
      'Keep the deposit of guests who did not come.';

  @override
  String get stepUpAbandonMoneyTitle =>
      'Manager approval — remove an unknown entry';

  @override
  String get stepUpAbandonMoneyPurpose =>
      'Stop asking about a tip, deposit or rider\'s money whose result is still unknown.';

  @override
  String get prtSlipDelivery => 'DELIVERY';

  @override
  String get prtBillDelivery => 'Delivery';

  @override
  String get prtDeliveryPhone => 'Phone';

  @override
  String get prtDeliveryAddress => 'Deliver to';

  @override
  String prtBillServiceCharge(String percent) {
    return 'Service charge $percent%';
  }

  @override
  String get prtBillDeliveryFee => 'Delivery fee';

  @override
  String get prtBillDeposit => 'Deposit paid';

  @override
  String prtBillToPay(String currency) {
    return 'TO PAY $currency';
  }

  @override
  String get prtMoneyShift => 'Shift';

  @override
  String get prtMoneyAmount => 'Amount';

  @override
  String get prtTipPayout => 'TIPS PAID';

  @override
  String get prtTipWaiter => 'Waiter';

  @override
  String get prtTipSignature => 'Waiter signature:';

  @override
  String get prtDepositTaken => 'BOOKING DEPOSIT';

  @override
  String get prtDepositGivenBack => 'DEPOSIT GIVEN BACK';

  @override
  String get prtDepositBooking => 'Booking';

  @override
  String get prtDepositGuest => 'Guest';

  @override
  String get prtDepositPhone => 'Phone';

  @override
  String get prtDepositFor => 'For';

  @override
  String get prtDepositTable => 'Table';

  @override
  String get prtDepositPaidBy => 'Paid by';

  @override
  String get prtDepositReference => 'Reference';

  @override
  String get prtDepositReason => 'Reason';

  @override
  String get prtRiderMoney => 'MONEY FROM RIDER';

  @override
  String get prtRider => 'Rider';

  @override
  String get prtRiderSignature => 'Rider signature:';

  @override
  String get prtTenderDeposit => 'BOOKING DEPOSIT';

  @override
  String get sessionTips => 'Waiters\' tips (not in sales)';

  @override
  String get sessionTipsCash => 'Tips in cash';

  @override
  String get sessionDepositsCash => 'Booking deposits in cash';

  @override
  String get prtTipsNotSales => 'Tips (not in sales)';

  @override
  String get prtTipsCash => 'Tips (cash)';

  @override
  String get prtDepositsCash => 'Booking deposits (cash)';

  @override
  String get restOffNeedsManager => 'This needs a manager and the internet.';

  @override
  String get restOffItemLater =>
      'This item can be changed when the internet is back.';

  @override
  String get restOffNotPossible => 'Not possible without internet.';

  @override
  String get restOffNeedsInternet => 'This needs the internet.';

  @override
  String get restOffDeposit =>
      'The deposit cannot be used without internet. Take the full bill and give the deposit back later, or wait.';

  @override
  String get restOffUseMainTill => 'No internet. Use the main till.';

  @override
  String get restOffUseMainTillBody =>
      'Orders and payments go on at the main till. This device works again when the internet is back.';

  @override
  String get restOffTellTitle => 'Tell them now';

  @override
  String restOffStationNoPrinter(int count, String stations) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$stations have no printer on this till. Tell them this order yourself.',
      one:
          '$stations has no printer on this till. Tell them this order yourself.',
    );
    return '$_temp0';
  }

  @override
  String get restOffNotesTitle => 'Notes from the server';

  @override
  String get restOffNotesExplain =>
      'These orders were saved. Check the difference with the waiter, then close the note here.';

  @override
  String restOffNotesCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'The server has notes about $count orders. Open Details.',
      one: 'The server has a note about 1 order. Open Details.',
    );
    return '$_temp0';
  }

  @override
  String get restOffSending => 'Sending orders';

  @override
  String get restOffSendingBody =>
      'The tables open again when the server has every order taken without internet.';

  @override
  String get restOffNoFloor =>
      'This till has no saved tables and orders yet, so it cannot run the restaurant without internet.';

  @override
  String get restOffRefusedTitle => 'Orders the server did not take';

  @override
  String get restOffRefusedExplain =>
      'Tell a manager. Enter what is still needed as a new order, then close the note here.';

  @override
  String get restOffRefusedNoReason => 'The server did not take this order.';

  @override
  String get restOffAlreadyPaid => 'This order is already paid on this till.';

  @override
  String get restOffOrderNotHere =>
      'This is not saved on this till. Open it when the internet is back.';

  @override
  String restOffAddedByItself(String name) {
    return '$name is added to the bill by itself.';
  }

  @override
  String get restOffChoiceNotHere =>
      'This choice is not saved on this till. Pick another one.';

  @override
  String get restOffNoteTooLong =>
      'The note is too long. Use 200 letters or less.';

  @override
  String get restOffChargeName => 'Service charge';

  @override
  String restOffOrdersWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count orders waiting to be sent',
      one: '1 order waiting to be sent',
    );
    return '$_temp0';
  }

  @override
  String restOffRefusedCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'The server did not take $count orders. Open Details.',
      one: 'The server did not take 1 order. Open Details.',
    );
    return '$_temp0';
  }

  @override
  String get restOffPaymentHeld =>
      'Payment for this order is waiting for a manager.';

  @override
  String get stepUpPrescriptionTitle => 'Pharmacist approval';

  @override
  String get stepUpPrescriptionPurpose =>
      'Sell this medicine without a prescription.';

  @override
  String get stepUpWitnessTitle => 'Second person';

  @override
  String get stepUpWitnessPurpose =>
      'Confirm that this controlled medicine is sold correctly.';

  @override
  String pharmControlledNotOffline(String name) {
    return '$name is a controlled medicine. It cannot be sold without internet.';
  }

  @override
  String get pharmClassPrescription => 'Needs prescription';

  @override
  String get pharmClassControlled => 'Controlled';

  @override
  String pharmChooseTitle(String query) {
    return 'Medicines for \"$query\"';
  }

  @override
  String get pharmChooseHint =>
      'Choose what to sell. Check the name, strength and stock.';

  @override
  String get pharmEqualTitle => 'Equal medicines';

  @override
  String pharmEqualHint(String medicine) {
    return 'Same medicine, strength and form: $medicine';
  }

  @override
  String get pharmEqualNone => 'No equal medicine found.';

  @override
  String pharmEqualSwapped(String name) {
    return 'Changed to $name.';
  }

  @override
  String get pharmEqualLinkDropped =>
      'The prescription does not allow another brand. Choose the prescription again.';

  @override
  String get pharmStockUnknown => 'Stock not known';

  @override
  String get pharmCustomer => 'Customer';

  @override
  String get pharmPrescription => 'Prescription';

  @override
  String get pharmPrescriptions => 'Find a prescription';

  @override
  String get pharmRxSearchHint => 'Number or patient name';

  @override
  String get pharmRxNone => 'No prescription found.';

  @override
  String get pharmRxNew => 'Record a new prescription';

  @override
  String pharmRxPaper(String number) {
    return 'Paper no. $number';
  }

  @override
  String get pharmRxCancelled => 'Cancelled';

  @override
  String pharmRxValidUntil(String date) {
    return 'Valid until $date';
  }

  @override
  String pharmRxQty(String allowed, String given, String left) {
    return 'Allowed $allowed · Given $given · Left $left';
  }

  @override
  String pharmRxNow(String quantity) {
    return 'Can give now: $quantity';
  }

  @override
  String pharmRxNext(String date) {
    return 'Next supply from $date';
  }

  @override
  String get pharmRxGive => 'Give';

  @override
  String pharmRxInBasket(String medicine) {
    return 'In the basket: $medicine';
  }

  @override
  String pharmRxTooMuch(String quantity) {
    return 'Only $quantity can be given now.';
  }

  @override
  String get pharmRxNeedQty => 'Enter the quantity.';

  @override
  String get pharmRxUse => 'Use this prescription';

  @override
  String pharmRxLinked(String number) {
    return 'Prescription $number';
  }

  @override
  String get pharmRxNewTitle => 'New prescription';

  @override
  String get pharmPatientFind => 'Find the patient';

  @override
  String get pharmPatientNew => 'New patient';

  @override
  String get pharmPatientSearchHint => 'Name or phone';

  @override
  String get pharmPatientName => 'Patient name';

  @override
  String get pharmPatientPhone => 'Phone (optional)';

  @override
  String get pharmPatientNone => 'No patient found.';

  @override
  String get pharmPatientUnknownOutcome =>
      'No answer from the server. Search for the patient before adding again.';

  @override
  String get pharmRegNo => 'Registration number (optional)';

  @override
  String get pharmFacility => 'Hospital or clinic (optional)';

  @override
  String get pharmPaperNo => 'Number on the paper (optional)';

  @override
  String get pharmRxDate => 'Date written';

  @override
  String get pharmRxValid => 'Valid until (optional)';

  @override
  String get pharmRxRepeats => 'Repeats';

  @override
  String get pharmRxInterval => 'Days between repeats (optional)';

  @override
  String get pharmRxMedicines => 'Medicines';

  @override
  String get pharmRxAddMedicine => 'Add a medicine';

  @override
  String get pharmMedicineSearchHint => 'Medicine name or code';

  @override
  String pharmRxQtyUnit(String unit) {
    return 'Quantity ($unit)';
  }

  @override
  String get pharmRxDirections => 'Directions (optional)';

  @override
  String get pharmRxAllowEqual => 'Another brand is allowed';

  @override
  String get pharmRxNeedPatient => 'Choose or add the patient.';

  @override
  String get pharmRxNeedPrescriber => 'Enter the prescriber\'s name.';

  @override
  String get pharmRxNeedLines => 'Add the medicines, each with a quantity.';

  @override
  String get pharmRxUnknownOutcome =>
      'No answer from the server. Search for the prescription before saving again.';

  @override
  String get pharmDispTitle => 'Medicines in this sale';

  @override
  String get pharmNoReason => 'Without a prescription';

  @override
  String get pharmReasonLabel => 'Reason';

  @override
  String get pharmReasonHint => 'Why is it sold without a prescription?';

  @override
  String get pharmPharmacistApprove => 'Pharmacist approval';

  @override
  String get pharmSecondPerson => 'Second person';

  @override
  String get pharmSecondPersonNeeded =>
      'A second person must confirm the controlled medicine.';

  @override
  String pharmControlledNeedsRx(String name) {
    return '$name is a controlled medicine. It needs a prescription.';
  }

  @override
  String pharmNeedsRx(String name) {
    return '$name needs a prescription, or a reason that a pharmacist accepts.';
  }

  @override
  String get pharmNeedsPharmacist => 'A pharmacist must accept the reason.';

  @override
  String get pharmCollectedBy => 'Collected by (optional)';

  @override
  String get pharmCollectedId => 'Their ID number (optional)';

  @override
  String get pharmNoRxAccess =>
      'You cannot open prescriptions. Ask a pharmacist.';

  @override
  String get pharmCheckMedicines => 'Check the medicines';

  @override
  String get pharmHintRequired =>
      'Choose the prescription, or give a reason that a pharmacist accepts.';

  @override
  String get pharmHintControlled =>
      'Choose the prescription. A controlled medicine is never sold without one.';

  @override
  String get pharmHintOverride => 'Ask a pharmacist to accept the reason.';

  @override
  String get pharmHintWitness => 'Ask a second person to confirm.';

  @override
  String get pharmHintQuantity =>
      'Give a smaller quantity, or choose another prescription.';

  @override
  String get pharmHintTooSoon =>
      'The next supply is not due yet. Take the medicine out or choose another prescription.';

  @override
  String get pharmHintNotValid =>
      'Check the prescription or choose another one.';

  @override
  String get pharmOffTitle => 'Prescription details';

  @override
  String get pharmOffBody =>
      'There is no internet. Type what is on the paper. It is kept locked on this till until it is sent.';

  @override
  String get pharmOffSkip => 'Sell without the details';

  @override
  String get pharmOffNeedNames => 'Enter the patient and the prescriber.';

  @override
  String get pharmPendingTitle => 'Details needed to finish the sale';

  @override
  String get pharmTotalChanged => 'The total changed. Take the payment again.';

  @override
  String get offerPriceNotReady => 'The price could not be checked. Try again.';

  @override
  String offerNewTotal(String amount) {
    return 'The price changed. The new total is $amount. Take the payment again.';
  }

  @override
  String get offerYouSaved => 'You saved';

  @override
  String get offerBuyMany => 'Price for buying many';

  @override
  String get offerChecking => 'Checking the price…';

  @override
  String get offerSimpleOnly =>
      'Without internet only simple price offers apply.';

  @override
  String get billDiscTitle => 'Bill discount';

  @override
  String get billDiscReason => 'Reason';

  @override
  String get billDiscDamaged => 'Damaged goods';

  @override
  String get billDiscLoyal => 'Loyal customer';

  @override
  String get billDiscBulk => 'Buying many';

  @override
  String get billDiscMatch => 'Matching another shop\'s price';

  @override
  String get billDiscRounding => 'Rounding';

  @override
  String get billDiscOther => 'Other';

  @override
  String billDiscApproval(String amount, String reason) {
    return 'Bill discount $amount ($reason)';
  }

  @override
  String get billDiscNotOffline =>
      'Remove the bill discount: it needs internet.';

  @override
  String get prtYouSaved => 'YOU SAVED:';

  @override
  String get prtBillDiscount => 'INCL. BILL DISCOUNT:';

  @override
  String get pharmQtyNeeded => 'Enter a quantity greater than zero.';

  @override
  String get enumLabelTenderVoucher => 'Voucher';

  @override
  String get enumLabelTenderPoints => 'Points';

  @override
  String get prtTenderVoucher => 'VOUCHER';

  @override
  String get prtTenderPoints => 'POINTS';

  @override
  String prtVoucherLeft(String last4) {
    return 'VOUCHER $last4 LEFT:';
  }

  @override
  String get prtPointsEarned => 'POINTS EARNED:';

  @override
  String get prtPointsBalance => 'POINTS BALANCE:';

  @override
  String get prtVoucher => 'GIFT VOUCHER';

  @override
  String get prtVoucherCode => 'Voucher code:';

  @override
  String get prtVoucherAmount => 'Amount:';

  @override
  String get prtVoucherUntil => 'Valid until:';

  @override
  String get prtVoucherPaidBy => 'Paid by:';

  @override
  String get prtRefundVoucher => 'TO VOUCHER:';

  @override
  String get prtRefundPoints => 'GIVEN BACK AS POINTS:';

  @override
  String get prtPointsTakenBack => 'POINTS TAKEN BACK:';

  @override
  String get rwdOnlineOnly => 'Points and vouchers need internet.';

  @override
  String get rwdEstimatedRefund => 'Estimated refund';

  @override
  String get rwdNoCashBack => 'No cash to give back';

  @override
  String rwdReturnConfirm(int count, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return 'Take back $_temp0 worth about $amount?';
  }

  @override
  String get rwdReturnNote =>
      'Money that was paid by voucher or points goes back there first, not in cash.';

  @override
  String get vchPayTitle => 'Pay with a voucher';

  @override
  String get vchCode => 'Voucher code';

  @override
  String get vchUse => 'Use voucher';

  @override
  String get vchAlreadyUsed => 'This voucher is already on this payment.';

  @override
  String vchExpired(String date) {
    return 'This voucher ended on $date.';
  }

  @override
  String get vchCancelled => 'This voucher was cancelled.';

  @override
  String get vchEmpty => 'Nothing is left on this voucher.';

  @override
  String vchOtherCurrency(String currency) {
    return 'This voucher is in $currency.';
  }

  @override
  String get vchNoAnswer => 'The voucher could not be checked. Try again.';

  @override
  String vchAdded(String amount, String left) {
    return '$amount paid by voucher. $left is left on it.';
  }

  @override
  String get vchSellTitle => 'Sell a gift voucher';

  @override
  String get vchSellSubtitle => 'Take money now, to be spent here later';

  @override
  String get vchSellHint =>
      'The customer pays now and spends it later. It is not a sale and has no VAT.';

  @override
  String get vchSellAction => 'Sell voucher';

  @override
  String vchFor(String name) {
    return 'For $name';
  }

  @override
  String get vchNewTitle => 'New voucher';

  @override
  String vchValidUntil(String date) {
    return 'Valid until $date';
  }

  @override
  String get vchShownOnce =>
      'The code is shown only now. Print it or write it down for the customer.';

  @override
  String get vchPrintAgain => 'Print again';

  @override
  String get vchGiven => 'Customer has it';

  @override
  String get vchReturnAs => 'Give the refund as a voucher';

  @override
  String vchReturnConfirm(int count, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return 'Take back $_temp0 and give a voucher for $amount?';
  }

  @override
  String get vchReturned => 'Put on a voucher';

  @override
  String get ptsPayTitle => 'Pay with points';

  @override
  String get ptsToUse => 'Points to use';

  @override
  String get ptsUse => 'Use points';

  @override
  String ptsHas(int count, String points, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'points',
      one: 'point',
    );
    return 'Customer has $points $_temp0, worth $amount.';
  }

  @override
  String ptsHasTooFew(int count, String points, String min) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'points',
      one: 'point',
    );
    return 'Customer has $points $_temp0. The least that can be used is $min.';
  }

  @override
  String get ptsNeedCustomer => 'Choose the customer to use points.';

  @override
  String ptsWorth(String amount) {
    return 'Worth $amount';
  }

  @override
  String get ptsEnter => 'Enter how many points.';

  @override
  String ptsTooMany(int count, String points) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'points',
      one: 'point',
    );
    return 'No more than $points $_temp0 can be used here.';
  }

  @override
  String ptsAtLeast(int count, String points) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'points',
      one: 'point',
    );
    return 'Use at least $points $_temp0.';
  }

  @override
  String get ptsReturned => 'Given back as points';

  @override
  String get ptsTakenBack => 'Points taken back';

  @override
  String get countWarnTitle => 'Check your count';

  @override
  String countWarnOtherInCash(String amount, String types) {
    return 'The cash is over by $amount, exactly the amount this shift took by $types. Count only the cash in the drawer.';
  }

  @override
  String countWarnSameAsOther(String types, String amount) {
    return 'The cash and $types are the same amount, $amount. Count only the cash in the drawer.';
  }

  @override
  String countWarnLastCount(String amount) {
    return 'The shift before this one counted $amount on this till. Cash left from that shift belongs in the opening float, not in this shift\'s sales.';
  }

  @override
  String countWarnNotCounted(String types) {
    return 'This shift took money by $types, but you did not enter the total.';
  }

  @override
  String get countWarnBack => 'Go back and check';

  @override
  String get countWarnCloseAnyway => 'Close anyway';

  @override
  String get countWarnReconcile =>
      'Reconciling books the whole difference as cash over or short.';

  @override
  String shiftLastCount(String amount) {
    return 'The last shift on this till counted $amount. Is it still in the drawer?';
  }

  @override
  String get shiftUseLastCount => 'Use as opening float';
}
