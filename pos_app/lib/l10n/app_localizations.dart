import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_en.dart';
import 'app_localizations_sw.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations? of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations);
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[
    Locale('en'),
    Locale('sw'),
  ];

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'OK'**
  String get commonOk;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get commonCancel;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Close'**
  String get commonClose;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get commonSave;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Back'**
  String get commonBack;

  /// where: Session menu > Close session / Reconcile button while the server is asked
  ///
  /// In en, this message translates to:
  /// **'Please wait…'**
  String get sessionPleaseWait;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Retry'**
  String get commonRetry;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get commonTryAgain;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Yes'**
  String get commonYes;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'No'**
  String get commonNo;

  /// Common button / field
  ///
  /// In en, this message translates to:
  /// **'Search'**
  String get commonSearch;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Print'**
  String get commonPrint;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Reprint'**
  String get commonReprint;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Confirm'**
  String get commonConfirm;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Continue'**
  String get commonContinue;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Add'**
  String get commonAdd;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get commonRemove;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Edit'**
  String get commonEdit;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get commonDelete;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get commonDone;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Apply'**
  String get commonApply;

  /// Common button (clear a field)
  ///
  /// In en, this message translates to:
  /// **'Clear'**
  String get commonClear;

  /// Common button
  ///
  /// In en, this message translates to:
  /// **'Refresh'**
  String get commonRefresh;

  /// Common progress text
  ///
  /// In en, this message translates to:
  /// **'Loading…'**
  String get commonLoading;

  /// Dropdown 'nothing chosen' option
  ///
  /// In en, this message translates to:
  /// **'— none —'**
  String get commonNoneOption;

  /// Language menus (each language in its own name)
  ///
  /// In en, this message translates to:
  /// **'English'**
  String get languageEnglish;

  /// Language menus (each language in its own name)
  ///
  /// In en, this message translates to:
  /// **'Kiswahili'**
  String get languageSwahili;

  /// Setup dialog > Language section
  ///
  /// In en, this message translates to:
  /// **'Language'**
  String get languageSectionTitle;

  /// Setup dialog > Language
  ///
  /// In en, this message translates to:
  /// **'Screen language'**
  String get languageScreen;

  /// Setup dialog > Language
  ///
  /// In en, this message translates to:
  /// **'Receipt language'**
  String get languageReceipt;

  /// Setup dialog > Receipt language option
  ///
  /// In en, this message translates to:
  /// **'Same as the screen'**
  String get languageReceiptSameAsScreen;

  /// Setup dialog > under Receipt language
  ///
  /// In en, this message translates to:
  /// **'Receipts, kitchen and bar slips, bills and shift reports print in this language.'**
  String get languageReceiptHint;

  /// Toast after changing the language
  ///
  /// In en, this message translates to:
  /// **'Language changed.'**
  String get languageChanged;

  /// Setup dialog title (login screen > gear)
  ///
  /// In en, this message translates to:
  /// **'Setup & diagnostics'**
  String get setupTitle;

  /// Setup dialog subtitle
  ///
  /// In en, this message translates to:
  /// **'Point the till at your ERP server and receipt printer.'**
  String get setupSubtitle;

  /// Setup dialog > host field
  ///
  /// In en, this message translates to:
  /// **'ERP host'**
  String get setupHostLabel;

  /// Setup dialog > under host field
  ///
  /// In en, this message translates to:
  /// **'The /api/v1 path is added automatically.'**
  String get setupHostHelp;

  /// Setup dialog > Test connection result
  ///
  /// In en, this message translates to:
  /// **'Reachable — ERP is UP.'**
  String get setupReachableUp;

  /// Setup dialog > Test connection result
  ///
  /// In en, this message translates to:
  /// **'Reached host, status unclear.'**
  String get setupReachableUnclear;

  /// Setup dialog > Test connection result
  ///
  /// In en, this message translates to:
  /// **'Could not reach the ERP at this host.'**
  String get setupUnreachable;

  /// Setup dialog > Test print without a printer
  ///
  /// In en, this message translates to:
  /// **'Choose a printer first.'**
  String get setupChoosePrinterFirst;

  /// Setup dialog > Test print done
  ///
  /// In en, this message translates to:
  /// **'Test sent to {printer}.'**
  String setupTestSent(String printer);

  /// Setup dialog > Test print failed
  ///
  /// In en, this message translates to:
  /// **'Could not print the test receipt.'**
  String get setupTestPrintFailed;

  /// Setup dialog > Save while offline sales wait
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 offline sale is still waiting for the current server. Sync it before changing the server.} other{{count} offline sales are still waiting for the current server. Sync them before changing the server.}}'**
  String setupOfflineSalesWaiting(int count);

  /// Setup dialog button
  ///
  /// In en, this message translates to:
  /// **'Test connection'**
  String get setupTestConnection;

  /// Setup dialog section
  ///
  /// In en, this message translates to:
  /// **'Receipt printer'**
  String get setupReceiptPrinter;

  /// Setup dialog field
  ///
  /// In en, this message translates to:
  /// **'Printer'**
  String get setupPrinter;

  /// Setup dialog (Android, no printers)
  ///
  /// In en, this message translates to:
  /// **'No paired printers. Pair the printer in Android\'s Bluetooth settings, allow \"Nearby devices\" for OrbixPOS, then open this screen again.'**
  String get setupNoPairedPrinters;

  /// Setup dialog (no printers)
  ///
  /// In en, this message translates to:
  /// **'No printers detected (Windows desktop only).'**
  String get setupNoPrinters;

  /// Setup dialog field
  ///
  /// In en, this message translates to:
  /// **'Paper width'**
  String get setupPaperWidth;

  /// Setup dialog > Paper width option
  ///
  /// In en, this message translates to:
  /// **'58 mm · 32 cols'**
  String get setupPaper58;

  /// Setup dialog > Paper width option
  ///
  /// In en, this message translates to:
  /// **'80 mm · 48 cols'**
  String get setupPaper80;

  /// Setup dialog field
  ///
  /// In en, this message translates to:
  /// **'Print mode'**
  String get setupPrintMode;

  /// Setup dialog > Print mode option
  ///
  /// In en, this message translates to:
  /// **'Thermal (ESC/POS + cut)'**
  String get setupModeThermal;

  /// Setup dialog > Print mode option
  ///
  /// In en, this message translates to:
  /// **'Plain text'**
  String get setupModePlain;

  /// Setup dialog checkbox
  ///
  /// In en, this message translates to:
  /// **'Open the cash drawer after each cash sale'**
  String get setupKickDrawer;

  /// Setup dialog checkbox, shown under setupKickDrawer
  ///
  /// In en, this message translates to:
  /// **'Open it for card and mobile sales too'**
  String get setupDrawerEverySale;

  /// Setup dialog checkbox
  ///
  /// In en, this message translates to:
  /// **'Print the receipt by itself after each sale'**
  String get setupAutoPrint;

  /// Toast after a sale when the drawer signal could not be sent
  ///
  /// In en, this message translates to:
  /// **'The cash drawer did not open. Use its key.'**
  String get receiptViewDrawerFailed;

  /// Setup dialog button
  ///
  /// In en, this message translates to:
  /// **'Test print'**
  String get setupTestPrint;

  /// where: Payment type name (tender buttons, lists)
  ///
  /// In en, this message translates to:
  /// **'Cash'**
  String get enumLabelTenderCash;

  /// where: Payment type name: mobile money (short, on tender buttons)
  ///
  /// In en, this message translates to:
  /// **'Mobile'**
  String get enumLabelTenderMobile;

  /// where: Payment type name
  ///
  /// In en, this message translates to:
  /// **'Cheque'**
  String get enumLabelTenderCheque;

  /// where: Payment type name
  ///
  /// In en, this message translates to:
  /// **'Card'**
  String get enumLabelTenderCard;

  /// where: Payment type name: given away free
  ///
  /// In en, this message translates to:
  /// **'Complimentary'**
  String get enumLabelTenderComplimentary;

  /// where: Cash payout type (drawer report, payout lists)
  ///
  /// In en, this message translates to:
  /// **'Refund'**
  String get enumLabelPayoutRefund;

  /// where: Cash payout type (drawer report, payout lists)
  ///
  /// In en, this message translates to:
  /// **'Paid out'**
  String get enumLabelPayoutPaidOut;

  /// where: Cash payout type (drawer report, payout lists)
  ///
  /// In en, this message translates to:
  /// **'Expense'**
  String get enumLabelPayoutExpense;

  /// where: Cash payout type (drawer report, payout lists)
  ///
  /// In en, this message translates to:
  /// **'Safe drop'**
  String get enumLabelPayoutSafeDrop;

  /// where: Register mode name (mode menu, open shift)
  ///
  /// In en, this message translates to:
  /// **'Supermarket'**
  String get enumLabelModeSupermarket;

  /// where: Register mode name (mode menu, open shift)
  ///
  /// In en, this message translates to:
  /// **'Pharmacy'**
  String get enumLabelModePharmacy;

  /// where: Register mode name (mode menu, open shift)
  ///
  /// In en, this message translates to:
  /// **'Restaurant'**
  String get enumLabelModeRestaurant;

  /// where: Open shift > mode card: one-line description
  ///
  /// In en, this message translates to:
  /// **'Fast scanner-first grocery checkout'**
  String get enumLabelModeSupermarketBlurb;

  /// where: Open shift > mode card: one-line description
  ///
  /// In en, this message translates to:
  /// **'Dispensing with patient & Rx capture'**
  String get enumLabelModePharmacyBlurb;

  /// where: Open shift > mode card: one-line description
  ///
  /// In en, this message translates to:
  /// **'Table service with order tickets'**
  String get enumLabelModeRestaurantBlurb;

  /// where: Manager approval dialog > title (X-read)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — X-read'**
  String get stepUpXReadTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Show the mid-shift drawer report for this session.'**
  String get stepUpXReadPurpose;

  /// where: Manager approval dialog > title (Z-read)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — Z-read'**
  String get stepUpZReadTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Print the end-of-shift Z-read for this session.'**
  String get stepUpZReadPurpose;

  /// where: Manager approval dialog > title (refund a sale)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — refund'**
  String get stepUpSaleReverseTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Reverse this sale and return the money to the customer.'**
  String get stepUpSaleReversePurpose;

  /// where: Manager approval dialog > title (return items)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — item return'**
  String get stepUpSaleReturnTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Take back the chosen items and give their money back in cash from the drawer.'**
  String get stepUpSaleReturnPurpose;

  /// where: Manager approval dialog > title (discount)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — discount'**
  String get stepUpDiscountTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Allow a discount larger than a cashier may give alone.'**
  String get stepUpDiscountPurpose;

  /// where: Manager approval dialog > title (give away free)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — complimentary'**
  String get stepUpComplimentaryTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Give this away: nothing is paid, the cost goes to complimentary expense.'**
  String get stepUpComplimentaryPurpose;

  /// where: Manager approval dialog > title (credit over limit)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — over credit limit'**
  String get stepUpCreditTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Put this sale on the customer\'s account even though it takes them over their credit limit.'**
  String get stepUpCreditPurpose;

  /// where: Manager approval dialog > title (cash payout)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — cash payout'**
  String get stepUpPayoutTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Take cash out of the drawer.'**
  String get stepUpPayoutPurpose;

  /// where: Manager approval dialog > title (till expense)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — till expense'**
  String get stepUpExpenseTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Pay a business expense out of the drawer.'**
  String get stepUpExpensePurpose;

  /// where: Manager approval dialog > title (safe drop)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — safe drop'**
  String get stepUpSafeDropTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Move cash from the drawer to the safe.'**
  String get stepUpSafeDropPurpose;

  /// where: Manager approval dialog > title (add float)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — add float'**
  String get stepUpTopUpTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Move cash from the safe to the drawer.'**
  String get stepUpTopUpPurpose;

  /// where: Manager approval dialog > title (void sent food/drinks)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — void'**
  String get stepUpRestaurantVoidTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Cancel food or drinks the kitchen or bar has already been asked to make.'**
  String get stepUpRestaurantVoidPurpose;

  /// where: Manager approval dialog > title (move table to another waiter)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — move table'**
  String get stepUpRestaurantTransferTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Move a table to another waiter, who then serves it and is credited with its bill.'**
  String get stepUpRestaurantTransferPurpose;

  /// where: Manager approval dialog > title (switch to offline selling)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — sell offline'**
  String get stepUpOfflineSwitchTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'The server still answers. Switch this till to offline selling anyway (it returns online by itself once the server answers quickly again).'**
  String get stepUpOfflineSwitchPurpose;

  /// where: Manager approval dialog > title (give up on an unfinished sale)
  ///
  /// In en, this message translates to:
  /// **'Manager approval — leave a sale unresolved'**
  String get stepUpAbandonSaleTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Stop asking about a sale whose outcome is still unknown.'**
  String get stepUpAbandonSalePurpose;

  /// where: Error message (any screen): request timed out
  ///
  /// In en, this message translates to:
  /// **'The server did not respond in time. The request may or may not have completed.'**
  String get apiErrTimeout;

  /// where: Error message (any screen): no connection
  ///
  /// In en, this message translates to:
  /// **'Cannot reach the ERP. Check the connection and host.'**
  String get apiErrNoConnection;

  /// where: Error message (any screen): TLS certificate refused
  ///
  /// In en, this message translates to:
  /// **'The server certificate was rejected.'**
  String get apiErrBadCertificate;

  /// where: Error message (any screen): request cancelled
  ///
  /// In en, this message translates to:
  /// **'The request was cancelled.'**
  String get apiErrCancelled;

  /// where: Register / dashboard toast: lookup could not reach the server
  ///
  /// In en, this message translates to:
  /// **'Can\'t reach the ERP — check the connection.'**
  String get apiErrUnreachable;

  /// where: Error message (any screen): HTTP 400 with no server text
  ///
  /// In en, this message translates to:
  /// **'The request was rejected. Please check the entry.'**
  String get apiErrRejected;

  /// where: Error message (any screen): HTTP 401 with no server text
  ///
  /// In en, this message translates to:
  /// **'Your session has expired. Please sign in again.'**
  String get apiErrSessionExpired;

  /// where: Error message (any screen): HTTP 403
  ///
  /// In en, this message translates to:
  /// **'You do not have permission for this action.'**
  String get apiErrForbidden;

  /// where: Error message (any screen): HTTP 404 with no server text
  ///
  /// In en, this message translates to:
  /// **'Not found.'**
  String get apiErrNotFound;

  /// where: Error message (any screen): HTTP 409 with no server text
  ///
  /// In en, this message translates to:
  /// **'This conflicts with the current state.'**
  String get apiErrConflict;

  /// where: Error message (any screen): HTTP 415
  ///
  /// In en, this message translates to:
  /// **'Unsupported request format.'**
  String get apiErrUnsupportedFormat;

  /// where: Error message (any screen): HTTP 422 with no server text
  ///
  /// In en, this message translates to:
  /// **'The request could not be processed.'**
  String get apiErrUnprocessable;

  /// where: Error message (any screen): HTTP 5xx
  ///
  /// In en, this message translates to:
  /// **'The ERP had a server error. Please try again.'**
  String get apiErrServer;

  /// where: Error message (any screen): other HTTP status
  ///
  /// In en, this message translates to:
  /// **'Something went wrong (HTTP {status}).'**
  String apiErrHttp(String status);

  /// where: Offline: error when going offline with nobody signed in
  ///
  /// In en, this message translates to:
  /// **'Sign in first.'**
  String get offCtlSignInFirst;

  /// where: Offline sign-in / offline selling: refusal
  ///
  /// In en, this message translates to:
  /// **'This till is not allowed to sell offline.'**
  String get offCtlTillNotAllowed;

  /// where: Offline sign-in: refusal when the server is up
  ///
  /// In en, this message translates to:
  /// **'The server answers — sign in as usual.'**
  String get offCtlServerAnswers;

  /// where: Offline sign-in: refusal
  ///
  /// In en, this message translates to:
  /// **'Offline sign-in is for people who run a till and sell.'**
  String get offCtlSignInNotSeller;

  /// where: Offline sign-in: refusal
  ///
  /// In en, this message translates to:
  /// **'You last signed in at another branch, so you cannot sign in offline on this till.'**
  String get offCtlOtherBranch;

  /// where: Offline sign-in: refusal
  ///
  /// In en, this message translates to:
  /// **'This till has no saved products or prices yet, so it cannot sell offline.'**
  String get offCtlNoCatalog;

  /// where: Offline sign-in: refusal
  ///
  /// In en, this message translates to:
  /// **'This till has no saved products or prices for your branch yet, so it cannot sell offline.'**
  String get offCtlNoCatalogForBranch;

  /// where: Offline payment: why an offline sale cannot be rung
  ///
  /// In en, this message translates to:
  /// **'The till is online.'**
  String get offCtlTillOnline;

  /// where: Offline payment: why an offline sale cannot be rung
  ///
  /// In en, this message translates to:
  /// **'The offline sales stored on this device cannot be opened, so no new ones are taken. Ask your supervisor.'**
  String get offCtlQueueUnreadableNoNew;

  /// where: Offline payment: why an offline sale cannot be rung
  ///
  /// In en, this message translates to:
  /// **'This till has sold offline for 24 hours without reaching the server. Reconnect and sync before selling again.'**
  String get offCtlCapReached;

  /// where: Offline payment: why an offline sale cannot be rung
  ///
  /// In en, this message translates to:
  /// **'No walk-in customer is saved on this till, so it cannot sell offline.'**
  String get offCtlNoWalkIn;

  /// where: Offline payment: why an offline sale cannot be rung
  ///
  /// In en, this message translates to:
  /// **'Open a shift first.'**
  String get offCtlOpenShiftFirst;

  /// where: Offline payment: age-restricted item not confirmed
  ///
  /// In en, this message translates to:
  /// **'Confirm the customer\'s age first.'**
  String get offCtlConfirmAge;

  /// where: Open shift (offline): refusal
  ///
  /// In en, this message translates to:
  /// **'The till is online: open the shift as usual.'**
  String get offCtlOpenShiftOnline;

  /// where: Open shift (offline): refusal; till = till name, holder = cashier name
  ///
  /// In en, this message translates to:
  /// **'{till} already has a shift open on the server ({holder}). An offline shift cannot be opened on it.'**
  String offCtlTillHasServerShift(String till, String holder);

  /// where: Sync sheet: error
  ///
  /// In en, this message translates to:
  /// **'Sign in online to send the offline sales.'**
  String get offCtlSyncNeedsOnlineSignIn;

  /// where: Sync sheet: error
  ///
  /// In en, this message translates to:
  /// **'The offline sales stored on this device cannot be opened.'**
  String get offCtlQueueUnreadable;

  /// where: Sync sheet: error
  ///
  /// In en, this message translates to:
  /// **'The offline sales could not be sent. The till tries again by itself.'**
  String get offCtlSyncFailed;

  /// where: Sync sheet: offline sales kept back (subscription overdue)
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 sale was made after the system became read-only for an overdue subscription. It stays on this till and is sent again once the subscription is paid.} other{{count} sales were made after the system became read-only for an overdue subscription. They stay on this till and are sent again once the subscription is paid.}}'**
  String offCtlSyncDeferred(int count);

  /// where: Sign-in screen: offline sign-in succeeded
  ///
  /// In en, this message translates to:
  /// **'Signed in offline.'**
  String get offCtlSignedIn;

  /// where: Sign-in screen: offline sign-in refused (user not known)
  ///
  /// In en, this message translates to:
  /// **'Offline sign-in is only for people who signed in on this till while it was online in the last 14 days.'**
  String get offCtlSignInUnknown;

  /// where: Sign-in screen: wrong offline password/PIN, tries left
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{That is not correct. 1 more try before offline sign-in is locked for 15 minutes.} other{That is not correct. {count} more tries before offline sign-in is locked for 15 minutes.}}'**
  String offCtlSignInWrongTries(int count);

  /// where: Sign-in screen: wrong offline password/PIN
  ///
  /// In en, this message translates to:
  /// **'That is not correct.'**
  String get offCtlSignInWrong;

  /// where: Sign-in screen: offline sign-in locked
  ///
  /// In en, this message translates to:
  /// **'Too many wrong tries. Offline sign-in is locked for this user for 15 minutes.'**
  String get offCtlSignInLocked;

  /// where: Sign-in screen: offline sign-in data unreadable
  ///
  /// In en, this message translates to:
  /// **'This device cannot open its offline sign-in data. Wait for the connection.'**
  String get offCtlSignInUnavailable;

  /// where: Offline payment: basket problem
  ///
  /// In en, this message translates to:
  /// **'The basket is empty.'**
  String get offCtlBasketEmpty;

  /// where: Offline payment: basket problem
  ///
  /// In en, this message translates to:
  /// **'Offline sales are for the walk-in customer only. Switch the customer back to walk-in.'**
  String get offCtlWalkInOnly;

  /// where: Offline payment: basket problem; product = product name
  ///
  /// In en, this message translates to:
  /// **'Discounts cannot be given offline. Remove the discount on {product}.'**
  String offCtlNoDiscount(String product);

  /// where: Offline payment: basket problem; product = product name
  ///
  /// In en, this message translates to:
  /// **'{product} has no saved price on this till, so it cannot be sold offline. Remove it.'**
  String offCtlNoSavedPrice(String product);

  /// where: Offline payment: tender problem
  ///
  /// In en, this message translates to:
  /// **'Add a payment.'**
  String get offCtlAddPayment;

  /// where: Offline payment: tender problem
  ///
  /// In en, this message translates to:
  /// **'Offline sales take cash, mobile money or card only.'**
  String get offCtlTenderTypes;

  /// where: Offline payment: tender problem
  ///
  /// In en, this message translates to:
  /// **'Each payment needs an amount.'**
  String get offCtlTenderAmount;

  /// where: Offline payment: tender problem (mobile money reference missing)
  ///
  /// In en, this message translates to:
  /// **'Enter the mobile money transaction reference.'**
  String get offCtlEnterMobileRef;

  /// where: Offline payment: tender problem (card approval number missing)
  ///
  /// In en, this message translates to:
  /// **'Enter the card approval number.'**
  String get offCtlEnterCardApproval;

  /// where: Offline payment: tender problem (reference missing)
  ///
  /// In en, this message translates to:
  /// **'Enter the reference.'**
  String get offCtlEnterReference;

  /// where: Offline payment: tender problem
  ///
  /// In en, this message translates to:
  /// **'That reference is too long (80 characters at most).'**
  String get offCtlReferenceTooLong;

  /// where: Offline payment: tender problem; amount = formatted amount due
  ///
  /// In en, this message translates to:
  /// **'Only cash gives change. Mobile money and card together cannot be more than {amount}.'**
  String offCtlOnlyCashChange(String amount);

  /// where: Offline payment: tender problem; amount = formatted amount left
  ///
  /// In en, this message translates to:
  /// **'Still to pay: {amount}.'**
  String offCtlStillToPay(String amount);

  /// where: Offline payment / sync: error
  ///
  /// In en, this message translates to:
  /// **'The offline sales stored on this device cannot be opened, so nothing new is written over them. Ask your supervisor.'**
  String get offCtlQueueCannotWrite;

  /// where: Sync sheet > held sales: default reason
  ///
  /// In en, this message translates to:
  /// **'Held for a manager to review.'**
  String get offCtlHeldForReview;

  /// where: Sign-in screen: saved sign-in unreadable
  ///
  /// In en, this message translates to:
  /// **'Please sign in again.'**
  String get appCtlSignInAgain;

  /// where: Sign-in screen: after an offline sign-in, the server answers again
  ///
  /// In en, this message translates to:
  /// **'The server is back. Sign in to send the offline sales and carry on.'**
  String get appCtlServerBack;

  /// where: Open shift screen: notice
  ///
  /// In en, this message translates to:
  /// **'We couldn\'t check whether you already have a shift open. If your till shows as in use, open it again from the list below.'**
  String get appCtlResumeCheckFailed;

  /// where: Sign-in screen: signed out because the session ended
  ///
  /// In en, this message translates to:
  /// **'Your session ended. Please sign in again.'**
  String get appCtlSessionEnded;

  /// where: Sign-in screen: start-up failed (Server setup and the installer option keep their English names)
  ///
  /// In en, this message translates to:
  /// **'OrbixPOS could not finish starting. Check the server address in Server setup, then sign in. If this keeps happening, reinstall OrbixPOS with \"Reset this till\'s settings\" ticked.'**
  String get appCtlStartupFailed;

  /// where: Register: quantity refused
  ///
  /// In en, this message translates to:
  /// **'That quantity is too large — a line can hold at most 9,999. Check the number and key it again.'**
  String get appCtlQtyTooLarge;

  /// No description provided for @appCtlAmountZero.
  ///
  /// In en, this message translates to:
  /// **'Enter an amount greater than zero.'**
  String get appCtlAmountZero;

  /// No description provided for @appCtlAmountNoPrice.
  ///
  /// In en, this message translates to:
  /// **'{name} has no price yet, so it cannot be sold by amount.'**
  String appCtlAmountNoPrice(String name);

  /// No description provided for @appCtlAmountTooSmall.
  ///
  /// In en, this message translates to:
  /// **'{name}: that amount is too small to sell.'**
  String appCtlAmountTooSmall(String name);

  /// No description provided for @regAmountToggle.
  ///
  /// In en, this message translates to:
  /// **'= Amount'**
  String get regAmountToggle;

  /// No description provided for @regSetAmount.
  ///
  /// In en, this message translates to:
  /// **'Set amount'**
  String get regSetAmount;

  /// where: Register: quantity refused; unit = unit name
  ///
  /// In en, this message translates to:
  /// **'{unit} is sold in whole numbers only.'**
  String appCtlWholeNumbersOnly(String unit);

  /// where: Recall parked sales list: label of an empty parked basket
  ///
  /// In en, this message translates to:
  /// **'Empty basket'**
  String get appCtlParkedEmpty;

  /// where: Recall parked sales list: first item name + how many more items
  ///
  /// In en, this message translates to:
  /// **'{first} + {count} more'**
  String appCtlParkedMore(String first, int count);

  /// where: Subscription banner: unpaid invoice
  ///
  /// In en, this message translates to:
  /// **'Invoice {invoiceNo} is open.'**
  String msgSubInvoiceOpen(String invoiceNo);

  /// where: Subscription banner: unpaid invoice with amount
  ///
  /// In en, this message translates to:
  /// **'Invoice {invoiceNo} ({currency} {amount}) is open.'**
  String msgSubInvoiceOpenTotal(
    String invoiceNo,
    String currency,
    String amount,
  );

  /// where: Subscription banner: trial ending
  ///
  /// In en, this message translates to:
  /// **'Trial ends on {date}.'**
  String msgSubTrialEnds(String date);

  /// where: Subscription banner: payment due
  ///
  /// In en, this message translates to:
  /// **'Subscription due on {date}.'**
  String msgSubDue(String date);

  /// where: Subscription banner: overdue
  ///
  /// In en, this message translates to:
  /// **'Payment overdue. The system will become read-only soon.'**
  String get msgSubGraceSoon;

  /// where: Subscription banner: overdue
  ///
  /// In en, this message translates to:
  /// **'Payment overdue. The system becomes read-only on {date}.'**
  String msgSubGraceOn(String date);

  /// where: Subscription banner: read-only
  ///
  /// In en, this message translates to:
  /// **'Your subscription is overdue, so the system is read-only: selling is paused, but you can still close the shift. Payment restores full access.'**
  String get msgSubReadOnly;

  /// where: Customer account > debt payment: problem
  ///
  /// In en, this message translates to:
  /// **'Enter the amount the customer is paying.'**
  String get msgDebtEnterAmount;

  /// where: Customer account > debt payment: problem
  ///
  /// In en, this message translates to:
  /// **'Take a debt payment in cash, mobile money or card.'**
  String get msgDebtTenderTypes;

  /// where: Customer account > debt payment: problem
  ///
  /// In en, this message translates to:
  /// **'Key the mobile money transaction reference.'**
  String get msgDebtKeyMobileRef;

  /// where: Payment sheet / customer account: offline note
  ///
  /// In en, this message translates to:
  /// **'Credit and debt payments need the till to be online.'**
  String get msgCreditNeedsOnline;

  /// where: Payment sheet: why On account is not offered
  ///
  /// In en, this message translates to:
  /// **'This customer has no credit account, so they pay in full.'**
  String get msgNoCreditAccount;

  /// where: Payment sheet: why On account is not offered
  ///
  /// In en, this message translates to:
  /// **'This customer\'s account is on hold. Take full payment.'**
  String get msgAccountOnHold;

  /// where: Payment sheet: why On account is not offered
  ///
  /// In en, this message translates to:
  /// **'This customer cannot buy on account.'**
  String get msgCannotBuyOnAccount;

  /// where: Open shift / till list: who holds a till, when the name is unknown
  ///
  /// In en, this message translates to:
  /// **'Another cashier'**
  String get msgAnotherCashier;

  /// where: Restaurant: where an order is served (screen)
  ///
  /// In en, this message translates to:
  /// **'Takeaway'**
  String get msgOrderTakeaway;

  /// where: Restaurant: where an order is served (screen); table = table name
  ///
  /// In en, this message translates to:
  /// **'Table {table}'**
  String msgOrderTable(String table);

  /// where: Restaurant > item options dialog: rule of an option group
  ///
  /// In en, this message translates to:
  /// **'Optional'**
  String get msgModifierOptional;

  /// where: Restaurant > item options dialog: rule of an option group
  ///
  /// In en, this message translates to:
  /// **'Optional — up to {max}'**
  String msgModifierOptionalUpTo(int max);

  /// where: Restaurant > item options dialog: rule of an option group
  ///
  /// In en, this message translates to:
  /// **'Choose {min}'**
  String msgModifierChoose(int min);

  /// where: Restaurant > item options dialog: rule of an option group
  ///
  /// In en, this message translates to:
  /// **'Choose {min} to {max}'**
  String msgModifierChooseRange(int min, int max);

  /// where: Restaurant > item options dialog: rule of an option group (no upper limit)
  ///
  /// In en, this message translates to:
  /// **'Choose {min} to any'**
  String msgModifierChooseAny(int min);

  /// where: Payment > toast when the basket has no customer
  ///
  /// In en, this message translates to:
  /// **'Select a customer before completing the sale.'**
  String get payPickCustomerFirst;

  /// where: Restaurant payment > toast while offline
  ///
  /// In en, this message translates to:
  /// **'Restaurant orders need the server. The order is safe and can be paid when the till is back online.'**
  String get payRestaurantNeedsServer;

  /// where: Payment / offline payment > age check dialog title
  ///
  /// In en, this message translates to:
  /// **'Age-restricted items'**
  String get payAgeTitle;

  /// where: Restaurant payment > age check dialog body
  ///
  /// In en, this message translates to:
  /// **'This order contains age-restricted items. Confirm you have verified the customer meets the minimum age.'**
  String get payAgeConfirmOrder;

  /// where: Payment > age check dialog body; kinds = minimum ages e.g. '18+, 21+'
  ///
  /// In en, this message translates to:
  /// **'This basket contains {kinds} items. Confirm you have verified the customer meets the minimum age.'**
  String payAgeConfirmBasket(String kinds);

  /// where: Payment > age check dialog > button for override holders
  ///
  /// In en, this message translates to:
  /// **'Override without check'**
  String get payAgeOverride;

  /// where: Payment / offline payment > age check dialog > confirm button
  ///
  /// In en, this message translates to:
  /// **'Age verified'**
  String get payAgeVerified;

  /// where: Payment / offline payment > toast after age check cancelled
  ///
  /// In en, this message translates to:
  /// **'Sale stopped: age not verified.'**
  String get payAgeStopped;

  /// where: Payment > toast when split tenders do not cover the total
  ///
  /// In en, this message translates to:
  /// **'Tendered {paid} is less than the total {total}.'**
  String payTenderedShort(String paid, String total);

  /// where: Payment > toast when the typed amount is short
  ///
  /// In en, this message translates to:
  /// **'Tendered {paid} is less than the total {total}. Use Add tender to split, or key the full amount.'**
  String payTenderedShortSplit(String paid, String total);

  /// where: Payment > toast when a non-cash type has no amount; type = tender name
  ///
  /// In en, this message translates to:
  /// **'Enter the {type} amount, then Complete sale.'**
  String payEnterTypeAmount(String type);

  /// where: Payment > toast when the tender reference prompt was cancelled
  ///
  /// In en, this message translates to:
  /// **'Sale not completed — no payment reference. Press Complete sale when you have it.'**
  String get payNoReference;

  /// where: Manager approval dialog > detail line for a complimentary settlement
  ///
  /// In en, this message translates to:
  /// **'Complimentary {amount} for {name}'**
  String payCompApprovalDetail(String amount, String name);

  /// where: Payment > toast when an approval came back without an approver
  ///
  /// In en, this message translates to:
  /// **'That approval could not be applied. Try again.'**
  String get payApprovalNotApplied;

  /// where: Payment > toast on a stale replay
  ///
  /// In en, this message translates to:
  /// **'This basket is too old to complete. Nothing was charged — ring it again.'**
  String get payBasketTooOld;

  /// where: Manager approval dialog > detail line for a restaurant order discount
  ///
  /// In en, this message translates to:
  /// **'Discount {amount}'**
  String payDiscountApprovalDetail(String amount);

  /// where: Payment > toast after a manager approval
  ///
  /// In en, this message translates to:
  /// **'Approved by {name}.'**
  String payApprovedBy(String name);

  /// where: Manager approval dialog > one line per discounted product
  ///
  /// In en, this message translates to:
  /// **'{product}: less {amount}'**
  String payDiscountLineDetail(String product, String amount);

  /// where: Payment > on-account confirm dialog title
  ///
  /// In en, this message translates to:
  /// **'Put it on account?'**
  String get payOnAccountTitle;

  /// where: Payment > on-account confirm dialog body when the total is not known; customer = name or 'the customer'
  ///
  /// In en, this message translates to:
  /// **'Whatever is not paid now goes on {customer}\'s account, to be paid later.'**
  String payOnAccountBodyUnknown(String customer);

  /// where: Payment > on-account confirm dialog body; customer = name or 'the customer'
  ///
  /// In en, this message translates to:
  /// **'{amount} goes on {customer}\'s account, to be paid later.'**
  String payOnAccountBody(String amount, String customer);

  /// where: Payment > on-account confirm dialog > stands in for a customer with no name
  ///
  /// In en, this message translates to:
  /// **'the customer'**
  String get payTheCustomer;

  /// where: Payment > on-account confirm dialog > confirm button
  ///
  /// In en, this message translates to:
  /// **'Put on account'**
  String get payPutOnAccount;

  /// where: Manager approval dialog > detail line for going over the credit limit
  ///
  /// In en, this message translates to:
  /// **'{customer}: {amount} on account'**
  String payCreditApprovalDetail(String customer, String amount);

  /// where: Manager approval dialog > credit detail > customer with no name
  ///
  /// In en, this message translates to:
  /// **'Customer'**
  String get payCustomerFallback;

  /// where: Manager approval dialog > credit detail when the amount is not known
  ///
  /// In en, this message translates to:
  /// **'the unpaid rest'**
  String get payTheUnpaidRest;

  /// where: Payment sheet > header
  ///
  /// In en, this message translates to:
  /// **'Payment'**
  String get payTitle;

  /// where: Restaurant payment sheet > header; where = table, order = order number
  ///
  /// In en, this message translates to:
  /// **'Payment · {where} · {order}'**
  String payTitleOrder(String where, String order);

  /// where: Restaurant payment sheet > header with the waiter
  ///
  /// In en, this message translates to:
  /// **'Payment · {where} · {order} · Waiter: {waiter}'**
  String payTitleOrderWaiter(String where, String order, String waiter);

  /// where: Payment / offline payment > amount box caption (capitals)
  ///
  /// In en, this message translates to:
  /// **'AMOUNT DUE ({currency})'**
  String payAmountDue(String currency);

  /// where: Payment / offline payment > summary row
  ///
  /// In en, this message translates to:
  /// **'Total'**
  String get payTotal;

  /// where: Payment / offline payment > summary row
  ///
  /// In en, this message translates to:
  /// **'Paid'**
  String get payPaid;

  /// where: Payment > summary row (amount going on the customer's account)
  ///
  /// In en, this message translates to:
  /// **'On account'**
  String get payOnAccount;

  /// where: Payment / split bill > summary row
  ///
  /// In en, this message translates to:
  /// **'Remaining'**
  String get payRemaining;

  /// where: Payment > summary row (money back)
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get payChange;

  /// where: Payment > on-account switch title
  ///
  /// In en, this message translates to:
  /// **'Put the unpaid rest on account'**
  String get payOnAccountSwitch;

  /// where: Payment > on-account switch subtitle
  ///
  /// In en, this message translates to:
  /// **'Take part payment now, or none — the rest is owed.'**
  String get payOnAccountSwitchHint;

  /// where: Payment > empty tender list (phone)
  ///
  /// In en, this message translates to:
  /// **'Quick-cash or add a tender'**
  String get payNoTenders;

  /// where: Payment > empty tender list (till, points at the keypad)
  ///
  /// In en, this message translates to:
  /// **'Quick-cash or add a tender →'**
  String get payNoTendersArrow;

  /// where: Payment > yellow banner when the outcome is unknown
  ///
  /// In en, this message translates to:
  /// **'No answer from the ERP, so we cannot tell whether this sale went through. Press Retry — it is safe. If the sale was already recorded you will get that same receipt back, never a second charge.'**
  String get payAmbiguous;

  /// where: Payment > button under the unknown-outcome banner
  ///
  /// In en, this message translates to:
  /// **'No connection — finish this sale offline'**
  String get payFinishOffline;

  /// where: Payment > note under the unknown-outcome banner; message = server text
  ///
  /// In en, this message translates to:
  /// **'The ERP said: {message}'**
  String payServerSaid(String message);

  /// where: Payment > red refusal banner
  ///
  /// In en, this message translates to:
  /// **'Nothing was charged. Fix it and try again.'**
  String get payNothingCharged;

  /// where: Payment > refusal banner button (credit limit)
  ///
  /// In en, this message translates to:
  /// **'Get manager approval to go over the limit'**
  String get payApproveCreditLimit;

  /// where: Payment > refusal banner button (discount)
  ///
  /// In en, this message translates to:
  /// **'Get manager approval for the discount'**
  String get payApproveDiscount;

  /// where: Payment > button adding one payment of a split
  ///
  /// In en, this message translates to:
  /// **'Add tender'**
  String get payAddTender;

  /// where: Payment > pay button while posting
  ///
  /// In en, this message translates to:
  /// **'Recording the sale…'**
  String get payRecording;

  /// where: Payment > pay button after an unknown outcome
  ///
  /// In en, this message translates to:
  /// **'Retry this sale'**
  String get payRetrySale;

  /// where: Payment / split bill > pay button
  ///
  /// In en, this message translates to:
  /// **'Complete sale'**
  String get payCompleteSale;

  /// where: Restaurant payment > discount row label; discount dialog title
  ///
  /// In en, this message translates to:
  /// **'Discount'**
  String get payDiscount;

  /// where: Restaurant payment > discount row > tooltip
  ///
  /// In en, this message translates to:
  /// **'Remove discount'**
  String get payRemoveDiscount;

  /// where: Restaurant payment > discount row > button to change the discount (verb)
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get payDiscountChange;

  /// where: Restaurant payment > toast after a discount
  ///
  /// In en, this message translates to:
  /// **'Discount applied. Amount due {amount}.'**
  String payDiscountApplied(String amount);

  /// where: Payment > split bill button
  ///
  /// In en, this message translates to:
  /// **'Split bill'**
  String get paySplitBill;

  /// where: Payment > toast on Split bill with an unpriced line
  ///
  /// In en, this message translates to:
  /// **'An item has no price yet, so the total is not known. Fix the price first.'**
  String get payUnpricedNoSplit;

  /// where: Payment / offline payment > quick-cash button for the exact amount
  ///
  /// In en, this message translates to:
  /// **'Exact'**
  String get payExact;

  /// where: Discount dialog > segment
  ///
  /// In en, this message translates to:
  /// **'Percent (%)'**
  String get payPercentOption;

  /// where: Discount dialog > segment
  ///
  /// In en, this message translates to:
  /// **'Amount ({currency})'**
  String payAmountOption(String currency);

  /// where: Discount dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Percent off'**
  String get payPercentOff;

  /// where: Discount dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Amount off'**
  String get payAmountOff;

  /// where: Discount dialog > error under the field
  ///
  /// In en, this message translates to:
  /// **'Not more than 100%.'**
  String get payMax100;

  /// where: Complimentary dialog > title
  ///
  /// In en, this message translates to:
  /// **'Complimentary — given to'**
  String get payCompGivenToTitle;

  /// where: Complimentary dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Name'**
  String get payCompName;

  /// where: Complimentary dialog > field hint
  ///
  /// In en, this message translates to:
  /// **'Who is this for?'**
  String get payCompHint;

  /// where: Tender reference dialog > title (mobile money)
  ///
  /// In en, this message translates to:
  /// **'Mobile money reference'**
  String get payMobileRefTitle;

  /// where: Tender reference dialog > title (card)
  ///
  /// In en, this message translates to:
  /// **'Card approval number'**
  String get payCardApprovalTitle;

  /// where: Tender reference dialog > text (mobile money); type = tender name
  ///
  /// In en, this message translates to:
  /// **'{type} {amount}. Key the transaction ID from the payment message.'**
  String payMobileRefBody(String type, String amount);

  /// where: Tender reference dialog > text (card); type = tender name
  ///
  /// In en, this message translates to:
  /// **'{type} {amount}. Key the approval number from the card slip, or skip.'**
  String payCardRefBody(String type, String amount);

  /// where: Tender reference dialog / debt payment > field label
  ///
  /// In en, this message translates to:
  /// **'Transaction reference (required)'**
  String get payTxnRefRequired;

  /// where: Tender reference dialog (mobile money) > field label
  ///
  /// In en, this message translates to:
  /// **'Transaction reference'**
  String get payTxnRef;

  /// where: Tender reference dialog and tips > button: the customer has no mobile money reference; saves NA
  ///
  /// In en, this message translates to:
  /// **'Not available'**
  String get payRefNotAvailable;

  /// where: Tender reference dialog > field label (card)
  ///
  /// In en, this message translates to:
  /// **'Approval number (optional)'**
  String get payApprovalOptional;

  /// where: Offline payment / debt payment > field label
  ///
  /// In en, this message translates to:
  /// **'Card approval number (required)'**
  String get payCardApprovalRequired;

  /// where: Tender reference dialog > button (card only)
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get paySkip;

  /// where: Split bill > problem line
  ///
  /// In en, this message translates to:
  /// **'Enter the amount for each payment type.'**
  String get paySplitEnterAmounts;

  /// where: Split bill > problem line
  ///
  /// In en, this message translates to:
  /// **'Only cash gives change. Card, mobile, cheque and complimentary together cannot be more than {due}.'**
  String paySplitOnlyCashChange(String due);

  /// where: Split bill > problem line
  ///
  /// In en, this message translates to:
  /// **'Still to pay: {amount}.'**
  String paySplitStillToPay(String amount);

  /// where: Split bill > small button filling the rest into this payment type
  ///
  /// In en, this message translates to:
  /// **'Rest'**
  String get paySplitRest;

  /// where: Split bill dialog > title
  ///
  /// In en, this message translates to:
  /// **'Split the bill'**
  String get paySplitTitle;

  /// where: Split bill dialog > first summary row
  ///
  /// In en, this message translates to:
  /// **'Amount due ({currency})'**
  String paySplitAmountDue(String currency);

  /// where: Split bill dialog > summary row
  ///
  /// In en, this message translates to:
  /// **'Entered'**
  String get paySplitEntered;

  /// where: Split bill / offline payment > summary row
  ///
  /// In en, this message translates to:
  /// **'Change (cash)'**
  String get payChangeCash;

  /// where: Unfinished sale > toast when the check cannot reach the server
  ///
  /// In en, this message translates to:
  /// **'Cannot reach the ERP to check. Try again when the connection is back.'**
  String get pendingCannotReach;

  /// where: Unfinished sale > toast while an attempt is in flight
  ///
  /// In en, this message translates to:
  /// **'That sale is still going through. Give it a moment, then check again.'**
  String get pendingStillGoing;

  /// where: Unfinished sale > toast when the server has it; invoice = receipt number
  ///
  /// In en, this message translates to:
  /// **'That sale went through as {invoice}. Nothing more to do.'**
  String pendingWentThroughAs(String invoice);

  /// where: Unfinished sale > toast when the server has it (no number)
  ///
  /// In en, this message translates to:
  /// **'That sale went through as a receipt. Nothing more to do.'**
  String get pendingWentThrough;

  /// where: Unfinished sale > toast after Discard
  ///
  /// In en, this message translates to:
  /// **'Discarded — nothing was charged.'**
  String get pendingDiscarded;

  /// where: Unfinished sale > toast after completing it
  ///
  /// In en, this message translates to:
  /// **'That sale is settled — here is the receipt.'**
  String get pendingSettled;

  /// where: Unfinished sale > toast when completing gets no answer
  ///
  /// In en, this message translates to:
  /// **'Still no answer from the ERP. Check the connection and try again.'**
  String get pendingStillNoAnswer;

  /// where: Unfinished sale > toast on a stale replay
  ///
  /// In en, this message translates to:
  /// **'That basket is too old to complete. Nothing was charged — ring it again.'**
  String get pendingBasketTooOld;

  /// where: Manager approval dialog > detail when leaving a sale unresolved; at = date and time
  ///
  /// In en, this message translates to:
  /// **'Sale of {amount} started {at}.'**
  String pendingAbandonDetail(String amount, String at);

  /// where: Unfinished sale > toast when the manager did not approve
  ///
  /// In en, this message translates to:
  /// **'Not approved — the sale is still unresolved.'**
  String get pendingNotApproved;

  /// where: Unfinished sale > toast after leaving it unresolved
  ///
  /// In en, this message translates to:
  /// **'Left unresolved. Check Today\'s sales before ringing it again.'**
  String get pendingLeftUnresolved;

  /// where: Unfinished sale > toast after leaving it unresolved with a manager
  ///
  /// In en, this message translates to:
  /// **'Left unresolved, approved by {name}. Check Today\'s sales before ringing it again.'**
  String pendingLeftUnresolvedBy(String name);

  /// where: Unfinished sale dialog > title
  ///
  /// In en, this message translates to:
  /// **'Unfinished sale'**
  String get pendingTitle;

  /// where: Unfinished sale dialog > text; at = date and time
  ///
  /// In en, this message translates to:
  /// **'A sale of {amount} started at {at} was interrupted before we knew whether it went through.'**
  String pendingBody(String amount, String at);

  /// where: Unfinished sale dialog > button
  ///
  /// In en, this message translates to:
  /// **'Leave unresolved…'**
  String get pendingLeaveUnresolvedEllipsis;

  /// where: Unfinished sale dialog > button and its explanation
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get pendingNotNow;

  /// where: Unfinished sale dialog > button and its explanation
  ///
  /// In en, this message translates to:
  /// **'Check sale'**
  String get pendingCheckSale;

  /// where: Unfinished sale dialog > explanation after 'Check sale — ' (starts lower case)
  ///
  /// In en, this message translates to:
  /// **'asks the ERP what happened. This only reads — it charges nothing and it decides nothing.'**
  String get pendingCheckSaleWhat;

  /// where: Unfinished sale dialog > explanation after 'Not now — ' (starts lower case)
  ///
  /// In en, this message translates to:
  /// **'leaves the question open. The till stays blocked until it is settled.'**
  String get pendingNotNowWhat;

  /// where: Unfinished sale dialog > explanation heading
  ///
  /// In en, this message translates to:
  /// **'Leave unresolved'**
  String get pendingLeaveUnresolved;

  /// where: Unfinished sale dialog > explanation after 'Leave unresolved — ' (starts lower case)
  ///
  /// In en, this message translates to:
  /// **'gives up without an answer. Needs a manager, and is recorded on the ERP.'**
  String get pendingLeaveUnresolvedWhat;

  /// where: Never-posted dialog > title
  ///
  /// In en, this message translates to:
  /// **'Nothing was recorded'**
  String get pendingNothingRecorded;

  /// where: Never-posted dialog > text
  ///
  /// In en, this message translates to:
  /// **'The ERP has no sale under this reference, so the customer was not charged. The basket ({amount}) is still here.'**
  String pendingNeverPostedBody(String amount);

  /// where: Never-posted dialog > advice
  ///
  /// In en, this message translates to:
  /// **'Complete it now — this is the safe option. It is sent under the same reference, so even if the first attempt lands this second, you get that same receipt back, never a second charge.'**
  String get pendingCompleteAdvice;

  /// where: Never-posted dialog > advice
  ///
  /// In en, this message translates to:
  /// **'Discard if the customer has left or no longer wants it.'**
  String get pendingDiscardAdvice;

  /// where: Never-posted dialog > button
  ///
  /// In en, this message translates to:
  /// **'Discard'**
  String get pendingDiscard;

  /// where: Never-posted dialog > button
  ///
  /// In en, this message translates to:
  /// **'Complete the sale'**
  String get pendingComplete;

  /// where: Offline payment > blocked dialog title
  ///
  /// In en, this message translates to:
  /// **'Cannot sell this offline'**
  String get offPayCannotSell;

  /// where: Offline payment > blocked dialog > button
  ///
  /// In en, this message translates to:
  /// **'Switch to walk-in'**
  String get offPaySwitchWalkIn;

  /// where: Offline payment > earlier-sale dialog title
  ///
  /// In en, this message translates to:
  /// **'An earlier sale is still unconfirmed'**
  String get offPayEarlierUnconfirmed;

  /// where: Offline payment > earlier-sale dialog text; time = HH:mm
  ///
  /// In en, this message translates to:
  /// **'A sale of {amount} at {time} got no answer from the server before the connection dropped. It is checked when the server is back.\n\nIf the customer already paid for it, do not ring it again.'**
  String offPayEarlierBody(String amount, String time);

  /// where: Offline payment > earlier-sale dialog > button
  ///
  /// In en, this message translates to:
  /// **'This is a new sale'**
  String get offPayNewSale;

  /// where: Offline payment > problem line; what = reference name e.g. 'mobile money reference'
  ///
  /// In en, this message translates to:
  /// **'Enter the {what}.'**
  String offPayEnterReference(String what);

  /// where: Offline payment > age check dialog text
  ///
  /// In en, this message translates to:
  /// **'Confirm you have checked the customer meets the minimum age. Offline, the age check cannot be overridden.'**
  String get offPayAgeBody;

  /// where: Offline payment > problem line
  ///
  /// In en, this message translates to:
  /// **'The sale could not be stored on this till, so it was not recorded. Try again.'**
  String get offPayStoreFailed;

  /// where: Offline payment > header
  ///
  /// In en, this message translates to:
  /// **'Payment — OFFLINE'**
  String get offPayTitle;

  /// where: Offline payment > text under the header
  ///
  /// In en, this message translates to:
  /// **'Kept on this till and sent to the ERP when the server is back. The receipt is marked OFFLINE.'**
  String get offPaySubtitle;

  /// where: Offline payment > amount field label
  ///
  /// In en, this message translates to:
  /// **'Amount'**
  String get offPayAmount;

  /// where: Offline payment > reference field label
  ///
  /// In en, this message translates to:
  /// **'Mobile money reference (required)'**
  String get offPayMobileRefRequired;

  /// where: Offline payment > tender list > reference under a payment
  ///
  /// In en, this message translates to:
  /// **'Ref {ref}'**
  String offPayRef(String ref);

  /// where: Offline payment > button
  ///
  /// In en, this message translates to:
  /// **'Add payment (split)'**
  String get offPayAddSplit;

  /// where: Offline payment > pay button while saving
  ///
  /// In en, this message translates to:
  /// **'Saving the sale…'**
  String get offPaySaving;

  /// where: Offline payment > pay button
  ///
  /// In en, this message translates to:
  /// **'Complete offline sale'**
  String get offPayComplete;

  /// where: Customer account strip > while loading
  ///
  /// In en, this message translates to:
  /// **'Loading balance…'**
  String get acctLoadingBalance;

  /// where: Customer account strip / account dialog / debt payment > button
  ///
  /// In en, this message translates to:
  /// **'Take payment'**
  String get acctTakePayment;

  /// where: Customer account figures > label
  ///
  /// In en, this message translates to:
  /// **'Owes'**
  String get acctOwes;

  /// where: Customer account figures > label (overdue amount)
  ///
  /// In en, this message translates to:
  /// **'Overdue'**
  String get acctOverdue;

  /// where: Customer account figures > label (credit limit)
  ///
  /// In en, this message translates to:
  /// **'Limit'**
  String get acctLimit;

  /// where: Customer account figures > credit limit value when none
  ///
  /// In en, this message translates to:
  /// **'none set'**
  String get acctNoneSet;

  /// where: Customer account figures > label (credit still available)
  ///
  /// In en, this message translates to:
  /// **'Available'**
  String get acctAvailable;

  /// where: Customer account figures > badge (capitals)
  ///
  /// In en, this message translates to:
  /// **'ON HOLD'**
  String get acctOnHoldBadge;

  /// where: Customer account > toast
  ///
  /// In en, this message translates to:
  /// **'Choose a named customer to see their account.'**
  String get acctChooseNamed;

  /// where: Customer account dialog > title when the customer has no name
  ///
  /// In en, this message translates to:
  /// **'Customer account'**
  String get acctTitle;

  /// where: Customer account dialog > hold reason; reason = server text
  ///
  /// In en, this message translates to:
  /// **'On hold: {reason}'**
  String acctOnHoldReason(String reason);

  /// where: Customer account dialog / debt payment > note
  ///
  /// In en, this message translates to:
  /// **'Open a shift to take a payment.'**
  String get acctOpenShift;

  /// where: Debt payment > toast after recording; customer = name or 'The customer'
  ///
  /// In en, this message translates to:
  /// **'Payment {number} recorded. {customer} now owes {amount}.'**
  String acctPaymentRecorded(String number, String customer, String amount);

  /// where: Debt payment toast > stands in for a customer with no name
  ///
  /// In en, this message translates to:
  /// **'The customer'**
  String get acctTheCustomer;

  /// where: Debt payment > toast when no printer
  ///
  /// In en, this message translates to:
  /// **'No receipt printer set — configure one in Setup.'**
  String get acctNoPrinter;

  /// where: Debt payment > toast when printing failed
  ///
  /// In en, this message translates to:
  /// **'Could not print the payment receipt.'**
  String get acctPrintFailed;

  /// where: Debt payment dialog > error when the outcome is unknown
  ///
  /// In en, this message translates to:
  /// **'No answer from the ERP, so we cannot tell whether this payment was recorded. Press Take payment again — it is safe, it will not be recorded twice.'**
  String get acctAmbiguous;

  /// where: Debt payment dialog > title
  ///
  /// In en, this message translates to:
  /// **'Take a debt payment'**
  String get acctDebtTitle;

  /// where: Debt payment dialog > amount field label
  ///
  /// In en, this message translates to:
  /// **'Amount paid ({currency})'**
  String acctAmountPaid(String currency);

  /// where: Debt payment dialog > note
  ///
  /// In en, this message translates to:
  /// **'The payment clears the oldest unpaid invoices first. Anything over what is owed stays on the account as credit.'**
  String get acctClearsOldest;

  /// Printed receipt: banner on a sale rung offline
  ///
  /// In en, this message translates to:
  /// **'*** OFFLINE SALE ***'**
  String get prtOfflineSale;

  /// Printed receipt: reprint banner
  ///
  /// In en, this message translates to:
  /// **'*** COPY ***'**
  String get prtCopy;

  /// Printed receipt / payment receipt: customer label
  ///
  /// In en, this message translates to:
  /// **'CUSTOMER NAME:'**
  String get prtCustomerName;

  /// Printed receipt: no customer name
  ///
  /// In en, this message translates to:
  /// **'n/a'**
  String get prtNotApplicable;

  /// Printed receipt / payment receipt: number label
  ///
  /// In en, this message translates to:
  /// **'RECEIPT NO:'**
  String get prtReceiptNo;

  /// Printed receipt: the till's own number for an offline sale
  ///
  /// In en, this message translates to:
  /// **'OFFLINE NO:'**
  String get prtOfflineNo;

  /// Printed receipt: date label
  ///
  /// In en, this message translates to:
  /// **'RECEIPT DATE:'**
  String get prtReceiptDate;

  /// Printed receipt: time label
  ///
  /// In en, this message translates to:
  /// **'RECEIPT TIME:'**
  String get prtReceiptTime;

  /// Printed receipt / payment receipt / refund slip: cashier label
  ///
  /// In en, this message translates to:
  /// **'CASHIER:'**
  String get prtCashierLabel;

  /// Printed receipt (restaurant): waiter label
  ///
  /// In en, this message translates to:
  /// **'WAITER:'**
  String get prtWaiterLabel;

  /// Printed receipt (restaurant): table and order label
  ///
  /// In en, this message translates to:
  /// **'TABLE / ORDER:'**
  String get prtTableOrderLabel;

  /// Printed receipt: no item lines
  ///
  /// In en, this message translates to:
  /// **'(line detail not loaded)'**
  String get prtLinesNotLoaded;

  /// Printed receipt / refund slip: item column heading
  ///
  /// In en, this message translates to:
  /// **'Description'**
  String get prtColDescription;

  /// Printed receipt / refund slip: quantity column heading
  ///
  /// In en, this message translates to:
  /// **'Qty'**
  String get prtColQty;

  /// Printed receipt / refund slip: amount column heading
  ///
  /// In en, this message translates to:
  /// **'Amount'**
  String get prtColAmount;

  /// Printed receipt: line discount under an item (keep the two leading spaces)
  ///
  /// In en, this message translates to:
  /// **'  less disc {amount}'**
  String prtLessDiscount(String amount);

  /// Printed gift receipt: footer instead of totals
  ///
  /// In en, this message translates to:
  /// **'* gift receipt - prices hidden *'**
  String get prtGiftPricesHidden;

  /// Printed receipt / refund slip: net total
  ///
  /// In en, this message translates to:
  /// **'TOTAL EXCL OF TAX:'**
  String get prtTotalExclTax;

  /// Printed receipt: VAT per rate; 'A' is the TRA tax letter, keep it
  ///
  /// In en, this message translates to:
  /// **'TAX A-{rate}'**
  String prtTaxRate(String rate);

  /// Printed receipt / refund slip: VAT total
  ///
  /// In en, this message translates to:
  /// **'TOTAL TAX:'**
  String get prtTotalTax;

  /// Printed receipt: grand total
  ///
  /// In en, this message translates to:
  /// **'TOTAL INCL OF TAX:'**
  String get prtTotalInclTax;

  /// Printed receipt / payment receipt / refund slip: tender name
  ///
  /// In en, this message translates to:
  /// **'CASH'**
  String get prtTenderCash;

  /// Printed receipt / payment receipt: tender name
  ///
  /// In en, this message translates to:
  /// **'MOBILE MONEY'**
  String get prtTenderMobileMoney;

  /// Printed receipt / payment receipt: tender name
  ///
  /// In en, this message translates to:
  /// **'CHEQUE'**
  String get prtTenderCheque;

  /// Printed receipt / payment receipt: tender name
  ///
  /// In en, this message translates to:
  /// **'CARD'**
  String get prtTenderCard;

  /// Printed receipt: tender name for a sale given away
  ///
  /// In en, this message translates to:
  /// **'COMPLIMENTARY'**
  String get prtTenderComplimentary;

  /// Printed receipt: who a complimentary sale was given to
  ///
  /// In en, this message translates to:
  /// **'Given to: {name}'**
  String prtGivenTo(String name);

  /// Printed receipt of an exchange: the value of the items brought back, used towards the new sale
  ///
  /// In en, this message translates to:
  /// **'GOODS RETURNED'**
  String get prtGoodsReturned;

  /// Printed receipt: change due
  ///
  /// In en, this message translates to:
  /// **'CHANGE'**
  String get prtChange;

  /// Printed receipt: amount put on the customer's account
  ///
  /// In en, this message translates to:
  /// **'ON ACCOUNT'**
  String get prtOnAccount;

  /// Printed receipt (credit sale) / refund slip: signature line
  ///
  /// In en, this message translates to:
  /// **'Customer signature:'**
  String get prtCustomerSignature;

  /// Printed receipt / payment receipt footer
  ///
  /// In en, this message translates to:
  /// **'Thank you!'**
  String get prtThankYou;

  /// Printed receipt footer of an offline sale not yet synced
  ///
  /// In en, this message translates to:
  /// **'Sold offline. The ERP records this sale when the till reconnects.'**
  String get prtSoldOfflineNote;

  /// Printed receipt of a reversed sale
  ///
  /// In en, this message translates to:
  /// **'*** REVERSED ***'**
  String get prtReversed;

  /// Printed receipt of a reversed sale: approver
  ///
  /// In en, this message translates to:
  /// **'Approved by {name}'**
  String prtApprovedByName(String name);

  /// Printed test page (Setup > Test print)
  ///
  /// In en, this message translates to:
  /// **'Test print'**
  String get prtTestPrint;

  /// Printed test page
  ///
  /// In en, this message translates to:
  /// **'Width'**
  String get prtWidth;

  /// Printed test page: paper width in columns
  ///
  /// In en, this message translates to:
  /// **'{cols} cols'**
  String prtWidthCols(int cols);

  /// Printed test page / bill: date label
  ///
  /// In en, this message translates to:
  /// **'Date'**
  String get prtDate;

  /// Printed test page
  ///
  /// In en, this message translates to:
  /// **'Sample item A'**
  String get prtSampleItemA;

  /// Printed test page
  ///
  /// In en, this message translates to:
  /// **'Sample item B'**
  String get prtSampleItemB;

  /// Printed test page / bill / items-sold report: total with currency code
  ///
  /// In en, this message translates to:
  /// **'TOTAL {currency}'**
  String prtTotalCurrency(String currency);

  /// Printed test page, line 1 of 2
  ///
  /// In en, this message translates to:
  /// **'Alignment OK if the'**
  String get prtAlignmentOk1;

  /// Printed test page, line 2 of 2
  ///
  /// In en, this message translates to:
  /// **'amounts are flush right.'**
  String get prtAlignmentOk2;

  /// Printed X-read: subtitle under X-READ
  ///
  /// In en, this message translates to:
  /// **'MID-SHIFT - NOT A CLOSE'**
  String get prtXReadSubtitle;

  /// Printed X/Z-read
  ///
  /// In en, this message translates to:
  /// **'Sales (all tenders)'**
  String get prtSalesAllTenders;

  /// Printed X/Z-read
  ///
  /// In en, this message translates to:
  /// **'Opening float'**
  String get prtOpeningFloat;

  /// Printed X/Z-read
  ///
  /// In en, this message translates to:
  /// **'Cash sales'**
  String get prtCashSales;

  /// Printed X-read: expected cash in the drawer
  ///
  /// In en, this message translates to:
  /// **'EXPECTED CASH {currency}'**
  String prtExpectedCashCurrency(String currency);

  /// Printed X/Z-read: number of sales
  ///
  /// In en, this message translates to:
  /// **'Invoices'**
  String get prtInvoices;

  /// Printed X-read footer, line 1 of 2
  ///
  /// In en, this message translates to:
  /// **'X-read does not close the shift'**
  String get prtXReadNoClose1;

  /// Printed X-read footer, line 2 of 2
  ///
  /// In en, this message translates to:
  /// **'and resets nothing.'**
  String get prtXReadNoClose2;

  /// Printed X/Z-read and items-sold report footer
  ///
  /// In en, this message translates to:
  /// **'*** NOT A FISCAL RECEIPT ***'**
  String get prtNotFiscalBanner;

  /// Printed Z-read: subtitle under Z-READ
  ///
  /// In en, this message translates to:
  /// **'END OF SHIFT'**
  String get prtZReadSubtitle;

  /// Printed Z-read
  ///
  /// In en, this message translates to:
  /// **'Expected cash'**
  String get prtExpectedCash;

  /// Printed Z-read
  ///
  /// In en, this message translates to:
  /// **'Counted cash'**
  String get prtCountedCash;

  /// Printed Z-read: counted minus expected
  ///
  /// In en, this message translates to:
  /// **'VARIANCE {currency}'**
  String prtVarianceCurrency(String currency);

  /// Printed Z-read: no variance
  ///
  /// In en, this message translates to:
  /// **'Drawer balances exactly.'**
  String get prtDrawerExact;

  /// Printed Z-read: more cash than expected
  ///
  /// In en, this message translates to:
  /// **'Drawer is OVER by {amount}.'**
  String prtDrawerOver(String amount);

  /// Printed Z-read: less cash than expected
  ///
  /// In en, this message translates to:
  /// **'Drawer is SHORT by {amount}.'**
  String prtDrawerShort(String amount);

  /// Printed Z-read section
  ///
  /// In en, this message translates to:
  /// **'SUMMARY'**
  String get prtSummary;

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'Gross sales'**
  String get prtGrossSales;

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'Discounts'**
  String get prtDiscounts;

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'Net sales'**
  String get prtNetSales;

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'of which VAT'**
  String get prtOfWhichVat;

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'Transactions'**
  String get prtTransactions;

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'Voided sales ({count})'**
  String prtVoidedSales(int count);

  /// Printed Z-read summary
  ///
  /// In en, this message translates to:
  /// **'Returns ({count})'**
  String prtReturnsCount(int count);

  /// Printed Z-read section
  ///
  /// In en, this message translates to:
  /// **'CATEGORIES'**
  String get prtCategories;

  /// Printed Z-read section
  ///
  /// In en, this message translates to:
  /// **'DEPARTMENTS'**
  String get prtDepartments;

  /// Printed Z-read section
  ///
  /// In en, this message translates to:
  /// **'TEAM MEMBERS'**
  String get prtTeamMembers;

  /// Printed Z-read reprint banner
  ///
  /// In en, this message translates to:
  /// **'*** REPRINT ***'**
  String get prtReprintBanner;

  /// Printed Z-read reprint note
  ///
  /// In en, this message translates to:
  /// **'Same figures as the original.'**
  String get prtSameFigures;

  /// Printed Z-read signature line
  ///
  /// In en, this message translates to:
  /// **'Cashier ______________________'**
  String get prtCashierSign;

  /// Printed Z-read signature line
  ///
  /// In en, this message translates to:
  /// **'Manager ______________________'**
  String get prtManagerSign;

  /// Printed items-sold report title
  ///
  /// In en, this message translates to:
  /// **'ITEMS SOLD'**
  String get prtItemsSoldTitle;

  /// Printed items-sold report subtitle
  ///
  /// In en, this message translates to:
  /// **'PROVISIONAL - NOT RECONCILED'**
  String get prtProvisional;

  /// Printed items-sold report subtitle
  ///
  /// In en, this message translates to:
  /// **'SESSION REPORT'**
  String get prtSessionReport;

  /// Printed items-sold report
  ///
  /// In en, this message translates to:
  /// **'Till'**
  String get prtTill;

  /// Printed items-sold report
  ///
  /// In en, this message translates to:
  /// **'Nothing sold.'**
  String get prtNothingSold;

  /// Printed items-sold report: number of item lines
  ///
  /// In en, this message translates to:
  /// **'Lines'**
  String get prtLines;

  /// Printed items-sold report footer
  ///
  /// In en, this message translates to:
  /// **'Net of items returned in this session.'**
  String get prtNetOfReturns;

  /// Printed X/Z-read and items-sold: session number
  ///
  /// In en, this message translates to:
  /// **'Session'**
  String get prtSession;

  /// Printed X/Z-read and items-sold
  ///
  /// In en, this message translates to:
  /// **'Cashier'**
  String get prtCashier;

  /// Printed X/Z-read: shift opened at
  ///
  /// In en, this message translates to:
  /// **'Opened'**
  String get prtOpened;

  /// Printed X/Z-read: shift closed at
  ///
  /// In en, this message translates to:
  /// **'Closed'**
  String get prtClosed;

  /// Printed Z-read: reconciled at
  ///
  /// In en, this message translates to:
  /// **'Reconciled'**
  String get prtReconciled;

  /// Printed X/Z-read: printed at
  ///
  /// In en, this message translates to:
  /// **'Printed'**
  String get prtPrinted;

  /// Printed X/Z-read
  ///
  /// In en, this message translates to:
  /// **'Payouts'**
  String get prtPayouts;

  /// Printed X/Z-read: cash moved from the safe to the drawer
  ///
  /// In en, this message translates to:
  /// **'Float added'**
  String get prtFloatAdded;

  /// Printed X/Z-read: cash moved from the drawer to the safe
  ///
  /// In en, this message translates to:
  /// **'Safe drops'**
  String get prtSafeDrops;

  /// Printed X/Z-read: heading, 32 characters at most
  ///
  /// In en, this message translates to:
  /// **'COUNTED AND SYSTEM'**
  String get prtCountedSystem;

  /// Printed X/Z-read, under a payment type
  ///
  /// In en, this message translates to:
  /// **'Counted'**
  String get prtCounted;

  /// Printed X/Z-read, under a payment type
  ///
  /// In en, this message translates to:
  /// **'System'**
  String get prtSystem;

  /// Printed X/Z-read, under a payment type
  ///
  /// In en, this message translates to:
  /// **'Difference'**
  String get prtDifference;

  /// Printed kitchen/bar slip (large)
  ///
  /// In en, this message translates to:
  /// **'TAKEAWAY'**
  String get prtSlipTakeaway;

  /// Printed kitchen/bar slip (large)
  ///
  /// In en, this message translates to:
  /// **'TABLE {table}'**
  String prtSlipTable(String table);

  /// Printed kitchen/bar void slip (large)
  ///
  /// In en, this message translates to:
  /// **'VOID - DO NOT MAKE'**
  String get prtSlipVoid;

  /// Printed kitchen/bar slip reprint mark
  ///
  /// In en, this message translates to:
  /// **'REPRINT'**
  String get prtSlipReprint;

  /// Printed kitchen/bar void slip
  ///
  /// In en, this message translates to:
  /// **'Voided'**
  String get prtSlipVoided;

  /// Printed kitchen/bar slip: which sending of the order
  ///
  /// In en, this message translates to:
  /// **'Round {round}'**
  String prtSlipRound(int round);

  /// Printed kitchen/bar slip
  ///
  /// In en, this message translates to:
  /// **'Guests {count}'**
  String prtSlipGuests(int count);

  /// Printed kitchen/bar slip: who sent it
  ///
  /// In en, this message translates to:
  /// **'By'**
  String get prtSlipBy;

  /// Printed kitchen/bar slip: course heading
  ///
  /// In en, this message translates to:
  /// **'-- COURSE {course} --'**
  String prtSlipCourse(int course);

  /// Printed kitchen/bar void slip
  ///
  /// In en, this message translates to:
  /// **'Reason: {reason}'**
  String prtSlipReason(String reason);

  /// Printed bill
  ///
  /// In en, this message translates to:
  /// **'Takeaway'**
  String get prtBillTakeaway;

  /// Printed bill
  ///
  /// In en, this message translates to:
  /// **'Table {table}'**
  String prtBillTable(String table);

  /// Printed bill banner
  ///
  /// In en, this message translates to:
  /// **'BILL - NOT A RECEIPT'**
  String get prtBillNotReceipt;

  /// Printed bill reprint mark
  ///
  /// In en, this message translates to:
  /// **'REPRINT {count}'**
  String prtBillReprint(int count);

  /// Printed bill
  ///
  /// In en, this message translates to:
  /// **'Customer'**
  String get prtBillCustomer;

  /// Printed bill
  ///
  /// In en, this message translates to:
  /// **'Guests'**
  String get prtBillGuests;

  /// Printed bill
  ///
  /// In en, this message translates to:
  /// **'Served by'**
  String get prtBillServedBy;

  /// Printed bill: total before VAT
  ///
  /// In en, this message translates to:
  /// **'Net'**
  String get prtBillNet;

  /// Printed bill footer, line 1
  ///
  /// In en, this message translates to:
  /// **'Please pay at the cashier.'**
  String get prtBillPayAtCashier;

  /// Printed bill footer, line 2
  ///
  /// In en, this message translates to:
  /// **'Your receipt is printed'**
  String get prtBillReceiptAfter1;

  /// Printed bill footer, line 3
  ///
  /// In en, this message translates to:
  /// **'after payment.'**
  String get prtBillReceiptAfter2;

  /// Printed debt-payment receipt banner
  ///
  /// In en, this message translates to:
  /// **'*** PAYMENT RECEIPT ***'**
  String get prtPaymentReceipt;

  /// Printed debt-payment receipt reprint banner (fits 32 columns)
  ///
  /// In en, this message translates to:
  /// **'*** PAYMENT RECEIPT - COPY ***'**
  String get prtPaymentReceiptCopy;

  /// Printed debt-payment receipt / refund slip
  ///
  /// In en, this message translates to:
  /// **'DATE:'**
  String get prtDateLabel;

  /// Printed debt-payment receipt / refund slip
  ///
  /// In en, this message translates to:
  /// **'TIME:'**
  String get prtTimeLabel;

  /// Printed debt-payment receipt
  ///
  /// In en, this message translates to:
  /// **'AMOUNT PAID:'**
  String get prtAmountPaid;

  /// Printed debt-payment receipt: tender
  ///
  /// In en, this message translates to:
  /// **'PAID BY:'**
  String get prtPaidBy;

  /// Printed debt-payment receipt: tender reference
  ///
  /// In en, this message translates to:
  /// **'REFERENCE:'**
  String get prtReference;

  /// Printed debt-payment receipt: invoices the payment settled
  ///
  /// In en, this message translates to:
  /// **'APPLIED TO:'**
  String get prtAppliedTo;

  /// Printed debt-payment receipt: invoice with no number
  ///
  /// In en, this message translates to:
  /// **'Invoice'**
  String get prtInvoice;

  /// Printed debt-payment receipt: overpayment kept on the account
  ///
  /// In en, this message translates to:
  /// **'KEPT AS CREDIT:'**
  String get prtKeptAsCredit;

  /// Printed debt-payment receipt
  ///
  /// In en, this message translates to:
  /// **'BALANCE NOW OWED:'**
  String get prtBalanceOwed;

  /// Printed debt-payment receipt / refund slip footer
  ///
  /// In en, this message translates to:
  /// **'Not a fiscal receipt.'**
  String get prtNotFiscal;

  /// Printed refund slip banner
  ///
  /// In en, this message translates to:
  /// **'*** REFUND ***'**
  String get prtRefund;

  /// Printed refund slip reprint banner
  ///
  /// In en, this message translates to:
  /// **'*** REFUND - COPY ***'**
  String get prtRefundCopy;

  /// Printed refund slip
  ///
  /// In en, this message translates to:
  /// **'REFUND NO:'**
  String get prtRefundNo;

  /// Printed refund slip
  ///
  /// In en, this message translates to:
  /// **'ORIGINAL RECEIPT:'**
  String get prtOriginalReceipt;

  /// Printed refund slip
  ///
  /// In en, this message translates to:
  /// **'APPROVED BY:'**
  String get prtApprovedByLabel;

  /// Printed refund slip
  ///
  /// In en, this message translates to:
  /// **'(no items)'**
  String get prtNoItems;

  /// Printed refund slip
  ///
  /// In en, this message translates to:
  /// **'TOTAL REFUNDED:'**
  String get prtTotalRefunded;

  /// Printed refund slip: tender
  ///
  /// In en, this message translates to:
  /// **'REFUNDED IN:'**
  String get prtRefundedIn;

  /// Printed refund slip: under a line that came back damaged
  ///
  /// In en, this message translates to:
  /// **'(Damaged)'**
  String get prtDamaged;

  /// Printed refund slip: instead of a tender when the items were exchanged
  ///
  /// In en, this message translates to:
  /// **'Exchange'**
  String get prtExchange;

  /// Printed refund slip: exchange, number of the new receipt
  ///
  /// In en, this message translates to:
  /// **'NEW RECEIPT:'**
  String get prtNewReceipt;

  /// Printed refund slip: exchange, total of the new sale
  ///
  /// In en, this message translates to:
  /// **'NEW TOTAL:'**
  String get prtNewTotal;

  /// Printed refund slip: exchange, cash handed to the customer
  ///
  /// In en, this message translates to:
  /// **'CASH GIVEN:'**
  String get prtCashGiven;

  /// Printed refund slip
  ///
  /// In en, this message translates to:
  /// **'REASON:'**
  String get prtReasonLabel;

  /// Restaurant: message when a kitchen/bar slip fails
  ///
  /// In en, this message translates to:
  /// **'Could not print the {station} slip.'**
  String prtSlipPrintFailed(String station);

  /// Restaurant: print bill without a printer
  ///
  /// In en, this message translates to:
  /// **'No receipt printer set — configure one in Setup.'**
  String get prtNoReceiptPrinter;

  /// Restaurant: print bill failed
  ///
  /// In en, this message translates to:
  /// **'Could not print the bill.'**
  String get prtBillPrintFailed;

  /// Restaurant > Printers: test a station without a printer
  ///
  /// In en, this message translates to:
  /// **'{station} has no printer on this device or in the ERP. Choose a printer here, or set its network address in the ERP.'**
  String prtStationNoPrinter(String station);

  /// Printed station test slip: sender
  ///
  /// In en, this message translates to:
  /// **'Printer test'**
  String get prtStationTestBy;

  /// Printed station test slip: item
  ///
  /// In en, this message translates to:
  /// **'Test print'**
  String get prtStationTestItem;

  /// Restaurant > Print ALL slips here log line
  ///
  /// In en, this message translates to:
  /// **'{station}: {order} did not print — retrying'**
  String prtAgentRetrying(String station, String order);

  /// Restaurant > Print ALL slips here log line
  ///
  /// In en, this message translates to:
  /// **'{station}: {where} · {order}'**
  String prtAgentPrinted(String station, String where, String order);

  /// Restaurant > Print ALL slips here log line (void slip)
  ///
  /// In en, this message translates to:
  /// **'VOID {station}: {where} · {order}'**
  String prtAgentPrintedVoid(String station, String where, String order);

  /// where: Register/payment > slow-wait hint under a busy action
  ///
  /// In en, this message translates to:
  /// **'Slow connection — still waiting for the ERP…'**
  String get uiSlowConnection;

  /// where: Register top > amber branch-fallback strip
  ///
  /// In en, this message translates to:
  /// **'Using branch {branch} — we couldn\'t confirm your usual branch. Check this is correct before selling.'**
  String uiBranchFallback(String branch);

  /// where: Amber notice strip > close button tooltip
  ///
  /// In en, this message translates to:
  /// **'Dismiss'**
  String get uiDismiss;

  /// where: Waiter PIN pad > prompt under the name
  ///
  /// In en, this message translates to:
  /// **'Enter your PIN'**
  String get uiPinEnterYourPin;

  /// where: Waiter PIN pad > screen-reader label of the four dots
  ///
  /// In en, this message translates to:
  /// **'{count} of 4 digits entered'**
  String uiPinDigitsEntered(int count);

  /// where: Waiter PIN pad > button
  ///
  /// In en, this message translates to:
  /// **'Use password instead'**
  String get uiPinUsePassword;

  /// where: Register > category buttons > first button (all categories)
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get uiCategoryAll;

  /// where: On-screen keyboard > backspace key (screen-reader label)
  ///
  /// In en, this message translates to:
  /// **'Backspace'**
  String get uiKeyBackspace;

  /// where: On-screen keyboard > back-to-letters key (screen-reader label)
  ///
  /// In en, this message translates to:
  /// **'Letters'**
  String get uiKeyLetters;

  /// where: On-screen keyboard > shift key (screen-reader label)
  ///
  /// In en, this message translates to:
  /// **'Shift'**
  String get uiKeyShift;

  /// where: On-screen keyboard > symbols key (screen-reader label)
  ///
  /// In en, this message translates to:
  /// **'Symbols'**
  String get uiKeySymbols;

  /// where: On-screen keyboard > space bar (screen-reader label)
  ///
  /// In en, this message translates to:
  /// **'Space'**
  String get uiKeySpace;

  /// where: On-screen keyboard > text on the space bar
  ///
  /// In en, this message translates to:
  /// **'space'**
  String get uiKeySpaceCap;

  /// where: On-screen keyboard > default text on the Enter key
  ///
  /// In en, this message translates to:
  /// **'Enter'**
  String get uiKeyEnter;

  /// where: Restaurant register while offline > heading
  ///
  /// In en, this message translates to:
  /// **'Restaurant orders need the server'**
  String get regRestaurantOfflineTitle;

  /// where: Restaurant register while offline > explanation
  ///
  /// In en, this message translates to:
  /// **'Tables, kitchen and bar slips and bills are kept on the server, so they cannot be worked while the till is offline. Open orders are safe — nothing is lost — and are billed as usual once the till is back online.'**
  String get regRestaurantOfflineBody;

  /// where: Restaurant register while offline > button
  ///
  /// In en, this message translates to:
  /// **'Use the quick-sale register'**
  String get regUseQuickSale;

  /// where: Restaurant register while offline > note when there is no quick-sale register
  ///
  /// In en, this message translates to:
  /// **'This till runs the restaurant only, so it cannot sell until it is back online.'**
  String get regRestaurantOnlyOffline;

  /// where: Register top bar > session chip label
  ///
  /// In en, this message translates to:
  /// **'Session'**
  String get regChipSession;

  /// where: Register top bar > waiter chip label
  ///
  /// In en, this message translates to:
  /// **'Waiter'**
  String get regChipWaiter;

  /// where: Register top bar > waiter chip value
  ///
  /// In en, this message translates to:
  /// **'Orders only'**
  String get regChipOrdersOnly;

  /// where: Register top bar > kitchen-printer chip label
  ///
  /// In en, this message translates to:
  /// **'Kitchen printer'**
  String get regChipKitchenPrinter;

  /// where: Register top bar > kitchen-printer chip value
  ///
  /// In en, this message translates to:
  /// **'Prints slips'**
  String get regChipPrintsSlips;

  /// where: Register > cover over a closed shift
  ///
  /// In en, this message translates to:
  /// **'Shift closed'**
  String get regShiftClosedTitle;

  /// where: Register > cover over a closed shift
  ///
  /// In en, this message translates to:
  /// **'Nothing can be sold on this shift any more. Reconcile it from the session menu, then open a new shift.'**
  String get regShiftClosedBody;

  /// where: Register > cover over a reconciled shift
  ///
  /// In en, this message translates to:
  /// **'This shift is closed and reconciled. Open a new shift to sell again.'**
  String get regShiftDoneBody;

  /// where: Register > cover over a reconciled shift > button
  ///
  /// In en, this message translates to:
  /// **'Open a new shift'**
  String get regShiftNew;

  /// where: Register > cover over a closed shift > list of the unfinished sales
  ///
  /// In en, this message translates to:
  /// **'Not paid - ring up again on the next shift:'**
  String get regShiftNotPaid;

  /// where: Register > cover over a closed shift
  ///
  /// In en, this message translates to:
  /// **'On hold: {what}'**
  String regShiftHeldSale(String what);

  /// where: Register top bar > menu button tooltip
  ///
  /// In en, this message translates to:
  /// **'Session menu'**
  String get regSessionMenu;

  /// where: Register top bar > toast when switching mode with a basket
  ///
  /// In en, this message translates to:
  /// **'Finish or clear the current sale before switching mode.'**
  String get regFinishBeforeSwitch;

  /// where: Register top bar (narrow) > mode menu tooltip
  ///
  /// In en, this message translates to:
  /// **'Change mode'**
  String get regChangeMode;

  /// where: Register search results > a product that comes in several colours or sizes
  ///
  /// In en, this message translates to:
  /// **'Several options'**
  String get regVariantChoose;

  /// where: Colour/size picker > no variant matches the chosen values
  ///
  /// In en, this message translates to:
  /// **'None like that. Change the choice above.'**
  String get regVariantNone;

  /// where: Unit picker > title
  ///
  /// In en, this message translates to:
  /// **'Sell by'**
  String get regSellBy;

  /// where: Unit picker > subtitle of the base unit
  ///
  /// In en, this message translates to:
  /// **'{code} · base unit'**
  String regUnitBase(String code);

  /// where: Unit picker > subtitle of a pack unit
  ///
  /// In en, this message translates to:
  /// **'{code} · {factor} per pack'**
  String regUnitPerPack(String code, String factor);

  /// where: Customer picker > toast when offline
  ///
  /// In en, this message translates to:
  /// **'Offline sales are for the walk-in customer only.'**
  String get regOfflineWalkInOnly;

  /// where: Customer picker > toast when re-pricing fails
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t update prices for {name} — check the connection. The sale will be charged at their price.'**
  String regPricesNotUpdated(String name);

  /// where: Customer picker title; register customer chip label
  ///
  /// In en, this message translates to:
  /// **'Customer'**
  String get regCustomer;

  /// where: Customer picker > search box hint
  ///
  /// In en, this message translates to:
  /// **'Search name / code / phone…'**
  String get regCustomerSearchHint;

  /// where: Customer picker > subtitle of the walk-in customer
  ///
  /// In en, this message translates to:
  /// **'{code} · Walk-in'**
  String regCodeWalkIn(String code);

  /// where: Sales dashboard > by payment type > mobile money row
  ///
  /// In en, this message translates to:
  /// **'Mobile money'**
  String get dashMobileMoney;

  /// where: Sales dashboard > title
  ///
  /// In en, this message translates to:
  /// **'Sales dashboard'**
  String get dashTitle;

  /// where: Sales dashboard > title with the branch
  ///
  /// In en, this message translates to:
  /// **'Sales dashboard · {branch}'**
  String dashTitleBranch(String branch);

  /// where: Sales dashboard > range button
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get dashToday;

  /// where: Sales dashboard > range button
  ///
  /// In en, this message translates to:
  /// **'Yesterday'**
  String get dashYesterday;

  /// where: Sales dashboard > range button
  ///
  /// In en, this message translates to:
  /// **'Last 7 days'**
  String get dashLast7Days;

  /// where: Sales dashboard > range button
  ///
  /// In en, this message translates to:
  /// **'This month'**
  String get dashThisMonth;

  /// where: Sales dashboard > range button
  ///
  /// In en, this message translates to:
  /// **'Choose dates…'**
  String get dashChooseDates;

  /// where: Sales dashboard > empty state
  ///
  /// In en, this message translates to:
  /// **'No sales in these dates.'**
  String get dashNoSales;

  /// where: Sales dashboard > totals tile
  ///
  /// In en, this message translates to:
  /// **'Sales ({currency})'**
  String dashSalesCurrency(String currency);

  /// where: Sales dashboard > totals tile
  ///
  /// In en, this message translates to:
  /// **'Number of sales'**
  String get dashNumberOfSales;

  /// where: Sales dashboard > totals tile
  ///
  /// In en, this message translates to:
  /// **'Average sale'**
  String get dashAverageSale;

  /// where: Sales dashboard > card title
  ///
  /// In en, this message translates to:
  /// **'By day'**
  String get dashByDay;

  /// where: Sales dashboard > by day > note beside a day
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 sale} other{{count} sales}}'**
  String dashDaySales(int count);

  /// where: Sales dashboard > card title
  ///
  /// In en, this message translates to:
  /// **'By payment type'**
  String get dashByPaymentType;

  /// where: Sales dashboard > card title
  ///
  /// In en, this message translates to:
  /// **'By department'**
  String get dashByDepartment;

  /// where: Sales dashboard > by department > note beside a department
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item} other{{count} items}}'**
  String dashDeptItems(int count);

  /// where: Add product > problems after saving > clause: department station not saved
  ///
  /// In en, this message translates to:
  /// **'\"{department}\" will print at the default station until a manager sets it in Restaurant Setup ({error})'**
  String addProdUnroutedProblem(String department, String error);

  /// where: Add product > problems after saving > clause
  ///
  /// In en, this message translates to:
  /// **'no price list was found, so it has no price yet'**
  String get addProdNoPriceListProblem;

  /// where: Add product > problems after saving > clause
  ///
  /// In en, this message translates to:
  /// **'the price was not saved ({error})'**
  String addProdPriceNotSaved(String error);

  /// where: Add product > problems after saving > clause
  ///
  /// In en, this message translates to:
  /// **'the barcode was not saved ({error})'**
  String addProdBarcodeNotSaved(String error);

  /// where: Add product > problems dialog > title
  ///
  /// In en, this message translates to:
  /// **'{name} was added'**
  String addProdWasAdded(String name);

  /// where: Add product > problems dialog > body; {problems} is the clauses joined
  ///
  /// In en, this message translates to:
  /// **'But {problems}. Fix it in the ERP under Products.'**
  String addProdProblemsBody(String problems);

  /// where: Add product > problems dialog > joins two clauses
  ///
  /// In en, this message translates to:
  /// **', and '**
  String get addProdProblemsJoin;

  /// where: Add product > prints-at note > when no default station is known
  ///
  /// In en, this message translates to:
  /// **'the default station'**
  String get addProdDefaultStation;

  /// where: Add product > prints-at note when no department is typed
  ///
  /// In en, this message translates to:
  /// **'No department: orders print at {station}.'**
  String addProdNoDeptPrintsAt(String station);

  /// where: Add product > prints-at note for a routed department
  ///
  /// In en, this message translates to:
  /// **'Orders print at {station}, like the rest of this department. To change it, use Restaurant Setup in the ERP.'**
  String addProdOrdersPrintAt(String station);

  /// where: Add product > station chips label
  ///
  /// In en, this message translates to:
  /// **'Prints at'**
  String get addProdPrintsAt;

  /// where: Add product > note under the station chips
  ///
  /// In en, this message translates to:
  /// **'A new department: choose where its orders print.'**
  String get addProdNewDeptChoose;

  /// where: Add product > note under the price
  ///
  /// In en, this message translates to:
  /// **'No price list in the ERP: the product is added without a price.'**
  String get addProdNoPriceListNote;

  /// where: Add product > note under the price
  ///
  /// In en, this message translates to:
  /// **'Selling price in {currency}, VAT included.'**
  String addProdPriceVatIncluded(String currency);

  /// where: Add product > note under the price
  ///
  /// In en, this message translates to:
  /// **'Selling price in {currency}, before VAT.'**
  String addProdPriceBeforeVat(String currency);

  /// where: Add product > dialog title
  ///
  /// In en, this message translates to:
  /// **'Add a product'**
  String get addProdTitle;

  /// where: Add product > field label
  ///
  /// In en, this message translates to:
  /// **'Name'**
  String get addProdName;

  /// where: Add product > field label
  ///
  /// In en, this message translates to:
  /// **'Selling price'**
  String get addProdSellingPrice;

  /// where: Add product > field label
  ///
  /// In en, this message translates to:
  /// **'Department'**
  String get addProdDepartment;

  /// where: Add product > department field hint
  ///
  /// In en, this message translates to:
  /// **'e.g. Drinks'**
  String get addProdDepartmentHint;

  /// where: Add product > unit dropdown label
  ///
  /// In en, this message translates to:
  /// **'Sold by'**
  String get addProdSoldBy;

  /// where: Add product > switch
  ///
  /// In en, this message translates to:
  /// **'Charge VAT'**
  String get addProdChargeVat;

  /// where: Add product > VAT switch subtitle when on
  ///
  /// In en, this message translates to:
  /// **'Standard rate'**
  String get addProdStandardRate;

  /// where: Add product > VAT switch subtitle when off
  ///
  /// In en, this message translates to:
  /// **'Exempt'**
  String get addProdExempt;

  /// where: Add product > switch
  ///
  /// In en, this message translates to:
  /// **'Track stock'**
  String get addProdTrackStock;

  /// where: Add product > stock switch subtitle
  ///
  /// In en, this message translates to:
  /// **'Turn off for services or items made to order'**
  String get addProdTrackStockHint;

  /// where: Add product > field label
  ///
  /// In en, this message translates to:
  /// **'Barcode (optional)'**
  String get addProdBarcodeOptional;

  /// where: Add product > field label
  ///
  /// In en, this message translates to:
  /// **'Code (optional)'**
  String get addProdCodeOptional;

  /// where: Add product > code field hint
  ///
  /// In en, this message translates to:
  /// **'Left blank, the ERP numbers it'**
  String get addProdCodeHint;

  /// where: Add product > save button
  ///
  /// In en, this message translates to:
  /// **'Add product'**
  String get addProdAddProduct;

  /// where: Register > toast when a line has no other unit
  ///
  /// In en, this message translates to:
  /// **'{name} is only sold in {unit}.'**
  String regOnlySoldIn(String name, String unit);

  /// where: Register > toast after scanning a scale label whose price reads zero
  ///
  /// In en, this message translates to:
  /// **'The label for {name} has no price on it. Weigh it again, or enter it by hand.'**
  String regPriceLabelEmpty(String name);

  /// where: Register > toast after scanning a price label of an item not sold by weight
  ///
  /// In en, this message translates to:
  /// **'{name} is sold in whole {unit}, so its price label cannot be used. Enter the quantity.'**
  String regPriceLabelWholeUnit(String name, String unit);

  /// where: Register > row under the search box when the typed text matches nothing
  ///
  /// In en, this message translates to:
  /// **'No item found for \"{query}\".'**
  String regNoItemFound(String query);

  /// where: Register > row under the search box when text that may be a barcode matches no name or code
  ///
  /// In en, this message translates to:
  /// **'No item named \"{query}\". Press Enter to look it up as a barcode.'**
  String regNoItemYet(String query);

  /// where: Register > toast when a scan or search finds nothing
  ///
  /// In en, this message translates to:
  /// **'No match for \"{query}\".'**
  String regNoMatch(String query);

  /// where: Register > red tag on a basket line
  ///
  /// In en, this message translates to:
  /// **'out of stock'**
  String get regOutOfStockTag;

  /// where: Register > red tag on a basket line; {qty} is the quantity with its unit
  ///
  /// In en, this message translates to:
  /// **'only {qty} left'**
  String regOnlyLeft(String qty);

  /// where: Register > toast on Pay / Qty with an empty basket
  ///
  /// In en, this message translates to:
  /// **'Add an item first.'**
  String get regAddItemFirst;

  /// where: Register > customer chip when none is chosen
  ///
  /// In en, this message translates to:
  /// **'Select customer'**
  String get regSelectCustomer;

  /// where: Register > patient chip / sales on hold > the walk-in customer
  ///
  /// In en, this message translates to:
  /// **'Walk-in'**
  String get regWalkIn;

  /// where: Pharmacy register > totals
  ///
  /// In en, this message translates to:
  /// **'Total ({currency})'**
  String regTotalCurrency(String currency);

  /// where: Register > note under the total
  ///
  /// In en, this message translates to:
  /// **'Final total is checked at payment'**
  String get regPreviewNote;

  /// where: Register > pay button with its key
  ///
  /// In en, this message translates to:
  /// **'PAY  ·  F12'**
  String get regPayKey;

  /// where: Register > pay button
  ///
  /// In en, this message translates to:
  /// **'PAY'**
  String get regPay;

  /// where: Pharmacy register > toast
  ///
  /// In en, this message translates to:
  /// **'{name}: no usable unit.'**
  String pharmNoUsableUnit(String name);

  /// where: Pharmacy register > search box hint (keyboard till)
  ///
  /// In en, this message translates to:
  /// **'Scan or search a drug…  (F2)'**
  String get pharmSearchHintKeys;

  /// where: Pharmacy register > search box hint
  ///
  /// In en, this message translates to:
  /// **'Scan or search a drug…'**
  String get pharmSearchHint;

  /// where: Pharmacy register > patient chip label
  ///
  /// In en, this message translates to:
  /// **'Patient'**
  String get pharmPatient;

  /// where: Pharmacy register > prescriber field hint
  ///
  /// In en, this message translates to:
  /// **'Prescriber'**
  String get pharmPrescriber;

  /// where: Pharmacy register > empty basket
  ///
  /// In en, this message translates to:
  /// **'Scan or search to dispense'**
  String get pharmEmpty;

  /// where: Pharmacy register > totals row
  ///
  /// In en, this message translates to:
  /// **'Items'**
  String get pharmItems;

  /// where: Pharmacy register > totals row
  ///
  /// In en, this message translates to:
  /// **'Lines'**
  String get pharmLines;

  /// where: Register > toast after tapping an empty category
  ///
  /// In en, this message translates to:
  /// **'Nothing in {category} yet.'**
  String regNothingInCategory(String category);

  /// where: Register > toast
  ///
  /// In en, this message translates to:
  /// **'{name}: no usable unit configured.'**
  String regNoUsableUnitConfigured(String name);

  /// where: Register > toast
  ///
  /// In en, this message translates to:
  /// **'Select a line first.'**
  String get regSelectLineFirst;

  /// where: Register > toast
  ///
  /// In en, this message translates to:
  /// **'Discounts cannot be given while the till is offline.'**
  String get regNoDiscountOffline;

  /// where: Register > toast when hold fails
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t put this sale on hold on this till. Finish it or remove it.'**
  String get regHoldFailed;

  /// where: Register > toast after hold
  ///
  /// In en, this message translates to:
  /// **'Sale on hold. Use Recall when the customer is back.'**
  String get regOnHold;

  /// where: Register > toast on Recall with a basket
  ///
  /// In en, this message translates to:
  /// **'Hold or finish the current sale first.'**
  String get regHoldOrFinishFirst;

  /// where: Register > toast on Recall
  ///
  /// In en, this message translates to:
  /// **'No sales on hold.'**
  String get regNoSalesOnHold;

  /// where: Register > toast after Recall
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item could not be restored — its unit is no longer set up. Scan it again.} other{{count} items could not be restored — their units are no longer set up. Scan them again.}}'**
  String regItemsNotRestored(int count);

  /// where: Register > F-key legend; grid column
  ///
  /// In en, this message translates to:
  /// **'Qty'**
  String get regKeyQty;

  /// where: Register > F-key legend; grid column
  ///
  /// In en, this message translates to:
  /// **'Unit'**
  String get regKeyUnit;

  /// where: Register > F-key legend
  ///
  /// In en, this message translates to:
  /// **'Void line'**
  String get regKeyVoidLine;

  /// where: Register > hold button; F-key legend
  ///
  /// In en, this message translates to:
  /// **'Hold'**
  String get regHold;

  /// where: Register > recall button; F-key legend
  ///
  /// In en, this message translates to:
  /// **'Recall'**
  String get regRecall;

  /// where: Register > recall button with the number on hold
  ///
  /// In en, this message translates to:
  /// **'Recall ({count})'**
  String regRecallCount(int count);

  /// where: Register > F-key legend
  ///
  /// In en, this message translates to:
  /// **'Pay'**
  String get regKeyPay;

  /// where: Phone register > number pad button tooltip
  ///
  /// In en, this message translates to:
  /// **'Hide the number pad'**
  String get regHideNumberPad;

  /// where: Phone register > number pad button tooltip
  ///
  /// In en, this message translates to:
  /// **'Number pad'**
  String get regNumberPad;

  /// where: Phone register > pay button
  ///
  /// In en, this message translates to:
  /// **'PAY · {count, plural, =1{1 line} other{{count} lines}}'**
  String regPayLines(int count);

  /// where: Phone register > discount chip label (keep the trailing space)
  ///
  /// In en, this message translates to:
  /// **'Disc '**
  String get regDiscLabel;

  /// where: Phone register > void box tooltip when voided
  ///
  /// In en, this message translates to:
  /// **'Undo void'**
  String get regUndoVoid;

  /// where: Phone register > void box tooltip
  ///
  /// In en, this message translates to:
  /// **'Void'**
  String get regVoid;

  /// where: Register > search box hint (keyboard till)
  ///
  /// In en, this message translates to:
  /// **'Scan a barcode or search by code / name…  (F2)'**
  String get regSearchHintKeys;

  /// where: Register > search box hint
  ///
  /// In en, this message translates to:
  /// **'Scan a barcode or search by code / name…'**
  String get regSearchHint;

  /// where: Register grid > column heading (shown upper case)
  ///
  /// In en, this message translates to:
  /// **'Code'**
  String get regColCode;

  /// where: Register grid > column heading (shown upper case)
  ///
  /// In en, this message translates to:
  /// **'Item'**
  String get regColItem;

  /// where: Register grid > column heading (shown upper case)
  ///
  /// In en, this message translates to:
  /// **'Price'**
  String get regColPrice;

  /// where: Register grid > column heading (shown upper case, narrow)
  ///
  /// In en, this message translates to:
  /// **'Disc'**
  String get regColDisc;

  /// where: Register grid > column heading (shown upper case)
  ///
  /// In en, this message translates to:
  /// **'Total'**
  String get regColTotal;

  /// where: Register > empty basket
  ///
  /// In en, this message translates to:
  /// **'Scan or search to add items'**
  String get regEmptyGrid;

  /// where: Register > search results > product with no price
  ///
  /// In en, this message translates to:
  /// **'no price'**
  String get regNoPrice;

  /// where: Register > search results > stock hint
  ///
  /// In en, this message translates to:
  /// **'Out of stock'**
  String get regOutOfStock;

  /// where: Register > search results > stock hint (server figure)
  ///
  /// In en, this message translates to:
  /// **'{qty} available'**
  String regQtyAvailable(String qty);

  /// where: Register > search results > stock hint (shelf count)
  ///
  /// In en, this message translates to:
  /// **'{qty} in stock'**
  String regQtyInStock(String qty);

  /// where: Register > toast on Approve discount
  ///
  /// In en, this message translates to:
  /// **'Set a discount on the line first.'**
  String get regSetDiscountFirst;

  /// where: Register > manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'{name}: less {amount} {currency}'**
  String regDiscountApprovalDetail(String name, String amount, String currency);

  /// where: Register > toast after a discount approval
  ///
  /// In en, this message translates to:
  /// **'Approved by {name}.'**
  String regApprovedBy(String name);

  /// where: Register > total card heading
  ///
  /// In en, this message translates to:
  /// **'TOTAL ({currency})'**
  String regTotalCaps(String currency);

  /// where: Register > total card > line and item count
  ///
  /// In en, this message translates to:
  /// **'{lines, plural, =1{1 line} other{{lines} lines}} · {count, plural, =1{1 item} other{{items} items}}'**
  String regLinesItems(int lines, num count, String items);

  /// where: Register > number pad target toggle (keyboard till)
  ///
  /// In en, this message translates to:
  /// **'× Qty  F4'**
  String get regQtyToggleKeys;

  /// where: Register > number pad target toggle
  ///
  /// In en, this message translates to:
  /// **'× Qty'**
  String get regQtyToggle;

  /// where: Register > number pad target toggle
  ///
  /// In en, this message translates to:
  /// **'− Disc'**
  String get regDiscToggle;

  /// where: Register > note under the toggle
  ///
  /// In en, this message translates to:
  /// **'Discount approved by {name}'**
  String regDiscountApprovedBy(String name);

  /// where: Register > button under the toggle
  ///
  /// In en, this message translates to:
  /// **'Approve discount…'**
  String get regApproveDiscount;

  /// where: Register > number pad apply button
  ///
  /// In en, this message translates to:
  /// **'Set qty'**
  String get regSetQty;

  /// where: Register > number pad apply button
  ///
  /// In en, this message translates to:
  /// **'Set disc'**
  String get regSetDisc;

  /// where: Recall dialog > title
  ///
  /// In en, this message translates to:
  /// **'Sales on hold'**
  String get regSalesOnHold;

  /// where: Recall dialog > row subtitle; {time} is HH:mm
  ///
  /// In en, this message translates to:
  /// **'{who} · held at {time}'**
  String regHeldAt(String who, String time);

  /// where: Restaurant > guest count dialog > title
  ///
  /// In en, this message translates to:
  /// **'Table {table} — how many guests?'**
  String restDlgGuestsTitle(String table);

  /// where: Restaurant > guest count dialog > skip button
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get restDlgSkip;

  /// where: Restaurant > customer name dialog > title (where = table or takeaway)
  ///
  /// In en, this message translates to:
  /// **'{where} — customer name'**
  String restDlgCustomerNameTitle(String where);

  /// where: Restaurant > guest count / customer name dialog > name field label
  ///
  /// In en, this message translates to:
  /// **'Customer name (optional)'**
  String get restDlgCustomerNameLabel;

  /// where: Restaurant > customer name field > hint
  ///
  /// In en, this message translates to:
  /// **'A person or a company'**
  String get restDlgCustomerNameHint;

  /// where: Restaurant > customer name field > keyboard button tooltip (keys shown)
  ///
  /// In en, this message translates to:
  /// **'Hide keys'**
  String get restDlgHideKeys;

  /// where: Restaurant > customer name field > keyboard button tooltip (keys hidden)
  ///
  /// In en, this message translates to:
  /// **'On-screen keys'**
  String get restDlgShowKeys;

  /// where: Restaurant > busy table order picker > title
  ///
  /// In en, this message translates to:
  /// **'Table {table}'**
  String restDlgTableTitle(String table);

  /// where: Restaurant > busy table order picker > order row subtitle (count is always "items" in English)
  ///
  /// In en, this message translates to:
  /// **'{waiter} · {count, plural, =1{1 item} other{{count} items}}'**
  String restDlgOrderAtTableSub(String waiter, int count);

  /// where: Restaurant > busy table order picker > order row subtitle when the bill is printed
  ///
  /// In en, this message translates to:
  /// **'{waiter} · {count, plural, =1{1 item} other{{count} items}} · bill printed'**
  String restDlgOrderAtTableSubBilled(String waiter, int count);

  /// where: Restaurant > busy table order picker > button
  ///
  /// In en, this message translates to:
  /// **'New order at this table'**
  String get restDlgNewOrderAtTable;

  /// where: Restaurant > void sent item dialog > title
  ///
  /// In en, this message translates to:
  /// **'Void {product}'**
  String restDlgVoidTitle(String product);

  /// where: Restaurant > void sent item dialog > explanation (station = kitchen/bar station name)
  ///
  /// In en, this message translates to:
  /// **'{station} has already been asked to make this. A VOID slip will print there.'**
  String restDlgVoidSentTo(String station);

  /// where: Restaurant > void sent item dialog > explanation when the item has no station
  ///
  /// In en, this message translates to:
  /// **'The kitchen has already been asked to make this. A VOID slip will print there.'**
  String get restDlgVoidSentKitchen;

  /// where: Restaurant > void sent item dialog > quantity label
  ///
  /// In en, this message translates to:
  /// **'How many?'**
  String get restDlgHowMany;

  /// where: Restaurant > void sent item dialog > after the quantity (leading space kept)
  ///
  /// In en, this message translates to:
  /// **' of {total}'**
  String restDlgOfTotal(String total);

  /// where: Restaurant > void sent item dialog > quick reason chip (also becomes the reason text)
  ///
  /// In en, this message translates to:
  /// **'Customer changed mind'**
  String get restDlgVoidReasonChangedMind;

  /// where: Restaurant > void sent item dialog > quick reason chip (also becomes the reason text)
  ///
  /// In en, this message translates to:
  /// **'Wrong item'**
  String get restDlgVoidReasonWrongItem;

  /// where: Restaurant > void sent item dialog > quick reason chip (also becomes the reason text)
  ///
  /// In en, this message translates to:
  /// **'Out of stock'**
  String get restDlgVoidReasonOutOfStock;

  /// where: Restaurant > void item / cancel order dialogs > reason field label
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get restDlgReason;

  /// where: Restaurant > void sent item dialog > back-out button
  ///
  /// In en, this message translates to:
  /// **'Keep it'**
  String get restDlgKeepIt;

  /// where: Restaurant > void sent item dialog > confirm button
  ///
  /// In en, this message translates to:
  /// **'Void'**
  String get restDlgVoid;

  /// where: Restaurant > cancel order dialog > title (number = order number)
  ///
  /// In en, this message translates to:
  /// **'Cancel {number}?'**
  String restDlgCancelOrderTitle(String number);

  /// where: Restaurant > cancel order dialog > body when items were sent
  ///
  /// In en, this message translates to:
  /// **'Some items were already sent. VOID slips will print at the kitchen and bar.'**
  String get restDlgCancelSomeSent;

  /// where: Restaurant > cancel order dialog > body when nothing was sent
  ///
  /// In en, this message translates to:
  /// **'Nothing was sent yet, so nothing was made.'**
  String get restDlgCancelNothingSent;

  /// where: Restaurant > cancel order dialog > back-out button
  ///
  /// In en, this message translates to:
  /// **'Keep the order'**
  String get restDlgKeepOrder;

  /// where: Restaurant > cancel order dialog > confirm button
  ///
  /// In en, this message translates to:
  /// **'Cancel order'**
  String get restDlgCancelOrder;

  /// where: Restaurant > send-first dialog (billing/paying with unsent items) > title
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item not sent yet} other{{count} items not sent yet}}'**
  String restDlgNotSentTitle(int count);

  /// where: Restaurant > send-first dialog > body when printing the bill
  ///
  /// In en, this message translates to:
  /// **'Send them to the kitchen and bar before you print the bill? Items poured or served at the counter can be billed without sending.'**
  String get restDlgSendFirstBodyBill;

  /// where: Restaurant > send-first dialog > body when taking payment
  ///
  /// In en, this message translates to:
  /// **'Send them to the kitchen and bar before you take payment? Items poured or served at the counter can be billed without sending.'**
  String get restDlgSendFirstBodyPay;

  /// where: Restaurant > send-first dialog > body for any other action (fallback; doing = action text from the caller)
  ///
  /// In en, this message translates to:
  /// **'Send them to the kitchen and bar before you {doing}? Items poured or served at the counter can be billed without sending.'**
  String restDlgSendFirstBodyOther(String doing);

  /// where: Restaurant > send-first dialog > skip button when printing the bill
  ///
  /// In en, this message translates to:
  /// **'Print the bill without sending'**
  String get restDlgSkipSendBill;

  /// where: Restaurant > send-first dialog > skip button when taking payment
  ///
  /// In en, this message translates to:
  /// **'Take payment without sending'**
  String get restDlgSkipSendPay;

  /// where: Restaurant > send-first dialog > skip button for any other action (fallback; doing is capitalised)
  ///
  /// In en, this message translates to:
  /// **'{doing} without sending'**
  String restDlgSkipSendOther(String doing);

  /// where: Restaurant > send-first dialog > send button
  ///
  /// In en, this message translates to:
  /// **'Send first'**
  String get restDlgSendFirst;

  /// where: Restaurant > slip failures dialog > title
  ///
  /// In en, this message translates to:
  /// **'Some slips did not print'**
  String get restDlgSlipsNotPrinted;

  /// where: Restaurant > slip failures dialog > explanation
  ///
  /// In en, this message translates to:
  /// **'The order IS sent — only the paper is missing. Reprint, or tell the station by hand.'**
  String get restDlgSlipsNotPrintedBody;

  /// where: Restaurant > slip failures dialog > station row status after a good reprint
  ///
  /// In en, this message translates to:
  /// **'Printed.'**
  String get restDlgPrinted;

  /// where: Restaurant > bill preview dialog > title
  ///
  /// In en, this message translates to:
  /// **'Bill'**
  String get restDlgBill;

  /// where: Restaurant > bill preview dialog > print error line
  ///
  /// In en, this message translates to:
  /// **'Not printed: {error}'**
  String restDlgNotPrinted(String error);

  /// where: Restaurant > bill preview dialog > button
  ///
  /// In en, this message translates to:
  /// **'Print again'**
  String get restDlgPrintAgain;

  /// where: Restaurant > item choices dialog > course section label
  ///
  /// In en, this message translates to:
  /// **'Course'**
  String get restDlgCourse;

  /// where: Restaurant > item choices dialog > course segment 1
  ///
  /// In en, this message translates to:
  /// **'1 · Starters/Drinks'**
  String get restDlgCourseStarters;

  /// where: Restaurant > item choices dialog > course segment 2
  ///
  /// In en, this message translates to:
  /// **'2 · Mains'**
  String get restDlgCourseMains;

  /// where: Restaurant > item choices dialog > course segment 3
  ///
  /// In en, this message translates to:
  /// **'3 · Dessert'**
  String get restDlgCourseDessert;

  /// where: Restaurant > item choices dialog > hold switch
  ///
  /// In en, this message translates to:
  /// **'Hold — send when I fire it'**
  String get restDlgHold;

  /// where: Restaurant > item choices dialog > note field label
  ///
  /// In en, this message translates to:
  /// **'Note for the kitchen (optional)'**
  String get restDlgKitchenNote;

  /// where: Restaurant > item choices dialog > add button while a required choice group is not met
  ///
  /// In en, this message translates to:
  /// **'Choose {group}'**
  String restDlgChooseGroup(String group);

  /// where: Restaurant > fire course dialog > title
  ///
  /// In en, this message translates to:
  /// **'Fire which course?'**
  String get restDlgFireWhichCourse;

  /// where: Restaurant > fire course dialog > course button
  ///
  /// In en, this message translates to:
  /// **'Course {course}'**
  String restDlgCourseN(String course);

  /// where: Restaurant > split bill dialog > title
  ///
  /// In en, this message translates to:
  /// **'Split the bill — move items to a new check'**
  String get restDlgSplitTitle;

  /// where: Restaurant > split bill dialog > confirm button (count = formatted quantity)
  ///
  /// In en, this message translates to:
  /// **'Move {count} to a new check'**
  String restDlgSplitMove(String count);

  /// where: Restaurant > merge order dialog > title
  ///
  /// In en, this message translates to:
  /// **'Merge another order into this one'**
  String get restDlgMergeTitle;

  /// where: Restaurant > merge order dialog > empty list
  ///
  /// In en, this message translates to:
  /// **'There are no other open orders in this branch.'**
  String get restDlgMergeNone;

  /// where: Restaurant > merge order dialog > order row subtitle (count is always "items" in English)
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item} other{{count} items}} · {waiter}'**
  String restDlgMergeSub(int count, String waiter);

  /// where: Restaurant > move table dialog > title
  ///
  /// In en, this message translates to:
  /// **'Move to table'**
  String get restDlgMoveToTable;

  /// where: Restaurant > device settings dialog > title
  ///
  /// In en, this message translates to:
  /// **'Restaurant settings — this device'**
  String get restDlgSettingsTitle;

  /// where: Restaurant > device settings > who is serving > option
  ///
  /// In en, this message translates to:
  /// **'Don\'t ask'**
  String get restDlgPromptOff;

  /// where: Restaurant > device settings > who is serving > option detail
  ///
  /// In en, this message translates to:
  /// **'Orders go to whoever is signed in on this till.'**
  String get restDlgPromptOffDetail;

  /// where: Restaurant > device settings > who is serving > option
  ///
  /// In en, this message translates to:
  /// **'Ask before a new order'**
  String get restDlgPromptNewOrder;

  /// where: Restaurant > device settings > who is serving > option detail
  ///
  /// In en, this message translates to:
  /// **'A waiter taps their name and types their password before opening a table or takeaway; the till remembers them for 3 idle minutes.'**
  String get restDlgPromptNewOrderDetail;

  /// where: Restaurant > device settings > who is serving > option
  ///
  /// In en, this message translates to:
  /// **'Ask every time a table is opened'**
  String get restDlgPromptEveryTable;

  /// where: Restaurant > device settings > who is serving > option detail
  ///
  /// In en, this message translates to:
  /// **'Name and password on every tap of a table, a takeaway or an order. Nothing is remembered; the cashier confirms with their own password too.'**
  String get restDlgPromptEveryTableDetail;

  /// where: Restaurant > device settings > team service switch
  ///
  /// In en, this message translates to:
  /// **'Team service — any waiter can serve any table'**
  String get restDlgTeamService;

  /// where: Restaurant > device settings > team service switch detail
  ///
  /// In en, this message translates to:
  /// **'Off: a table belongs to the waiter serving it; other waiters can see it but not change it, and a manager moves it to another waiter.'**
  String get restDlgTeamServiceDetail;

  /// where: Restaurant > device settings > restaurant-only switch
  ///
  /// In en, this message translates to:
  /// **'Restaurant only — this till'**
  String get restDlgRestaurantOnly;

  /// where: Restaurant > device settings > restaurant-only switch detail
  ///
  /// In en, this message translates to:
  /// **'This till shows only the Restaurant register: Supermarket and Pharmacy are hidden for everyone who signs in here.'**
  String get restDlgRestaurantOnlyDetail;

  /// where: Restaurant > device settings > section label
  ///
  /// In en, this message translates to:
  /// **'Kitchen & bar printers'**
  String get restDlgPrintersSection;

  /// where: Restaurant > device settings > no kitchen/bar stations (ERP menu path kept in English)
  ///
  /// In en, this message translates to:
  /// **'No stations are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup).'**
  String get restDlgNoStations;

  /// where: Restaurant > device settings > station card > test print button
  ///
  /// In en, this message translates to:
  /// **'Test'**
  String get restDlgTest;

  /// where: Restaurant > device settings > station card > printer dropdown label
  ///
  /// In en, this message translates to:
  /// **'Printer'**
  String get restDlgPrinter;

  /// where: Restaurant > device settings > station card > printer option
  ///
  /// In en, this message translates to:
  /// **'None on this device'**
  String get restDlgNoneOnDevice;

  /// where: Restaurant > device settings > station card > printer option (network printer address)
  ///
  /// In en, this message translates to:
  /// **'Network — {address}'**
  String restDlgNetworkPrinter(String address);

  /// where: Restaurant > device settings > station card > printer option (printer on this device)
  ///
  /// In en, this message translates to:
  /// **'This device — {printer}'**
  String restDlgThisDevicePrinter(String printer);

  /// where: Restaurant > device settings > station card > paper width dropdown label
  ///
  /// In en, this message translates to:
  /// **'Paper'**
  String get restDlgPaper;

  /// where: Restaurant > device settings > station card > print-for-all-tills checkbox
  ///
  /// In en, this message translates to:
  /// **'Print ALL {station} slips here, from every till'**
  String restDlgPrintAllHere(String station);

  /// where: Restaurant > device settings > station card > print-for-all-tills checkbox detail
  ///
  /// In en, this message translates to:
  /// **'For the PC the station printer is plugged into. Keep OrbixPOS open on it.'**
  String get restDlgPrintAllHereDetail;

  /// where: Restaurant > device settings > toast after a station test print
  ///
  /// In en, this message translates to:
  /// **'Test sent to {station}.'**
  String restDlgTestSent(String station);

  /// where: Restaurant > device settings > station card > how this station prints
  ///
  /// In en, this message translates to:
  /// **'This device prints every {station} slip, from all tills, on \"{printer}\".'**
  String restDlgSummaryAgent(String station, String printer);

  /// where: Restaurant > device settings > station card > how this station prints
  ///
  /// In en, this message translates to:
  /// **'Slips sent from this device print on \"{printer}\".'**
  String restDlgSummaryLocal(String printer);

  /// where: Restaurant > device settings > station card > how this station prints
  ///
  /// In en, this message translates to:
  /// **'Prints on the network printer {address}.'**
  String restDlgSummaryNetwork(String address);

  /// where: Restaurant > device settings > station card > how this station prints
  ///
  /// In en, this message translates to:
  /// **'No printer from here: slips go to a device that prints {station} (OrbixPOS on the kitchen PC) and to the Kitchen Display.'**
  String restDlgSummaryNone(String station);

  /// where: Restaurant > waiter sign-in dialog title; device settings section label
  ///
  /// In en, this message translates to:
  /// **'Who is serving?'**
  String get waiterSignInTitle;

  /// where: Restaurant > waiter sign-in dialog > help when there are no waiter tiles
  ///
  /// In en, this message translates to:
  /// **'Waiter, sign in with your own username and password.'**
  String get waiterSignInHelpTyped;

  /// where: Restaurant > waiter sign-in dialog > help with waiter tiles
  ///
  /// In en, this message translates to:
  /// **'Waiter, tap your name and type your password.'**
  String get waiterSignInHelpTiles;

  /// where: Restaurant > waiter sign-in dialog > search field label
  ///
  /// In en, this message translates to:
  /// **'Search waiters'**
  String get waiterSearch;

  /// where: Restaurant > waiter sign-in dialog > username field
  ///
  /// In en, this message translates to:
  /// **'Username'**
  String get waiterUsername;

  /// where: Restaurant > waiter sign-in dialog > password field
  ///
  /// In en, this message translates to:
  /// **'Password'**
  String get waiterPassword;

  /// where: Restaurant > waiter sign-in dialog > button and on-screen enter key
  ///
  /// In en, this message translates to:
  /// **'Sign in'**
  String get waiterSignIn;

  /// where: Restaurant > waiter sign-in dialog > on-screen enter key (username/search field)
  ///
  /// In en, this message translates to:
  /// **'Next'**
  String get waiterNext;

  /// where: Restaurant > waiter PIN pad > error when the server gives no message
  ///
  /// In en, this message translates to:
  /// **'That PIN was not accepted.'**
  String get waiterPinNotAccepted;

  /// where: Restaurant > waiter sign-in dialog > error when the server gives no message
  ///
  /// In en, this message translates to:
  /// **'That sign-in was not accepted.'**
  String get waiterSignInNotAccepted;

  /// where: Restaurant > waiter tiles > A–Z strip > show everyone chip
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get waiterAll;

  /// where: Restaurant > waiter tiles > empty search result
  ///
  /// In en, this message translates to:
  /// **'No waiter matches.'**
  String get waiterNoMatch;

  /// where: Restaurant > waiter tiles > tile screen-reader label
  ///
  /// In en, this message translates to:
  /// **'Sign in as {name}'**
  String waiterSignInAs(String name);

  /// where: Restaurant > waiter tiles > All chip screen-reader label
  ///
  /// In en, this message translates to:
  /// **'All waiters'**
  String get waiterAllWaiters;

  /// where: Restaurant > waiter tiles > letter chip screen-reader label
  ///
  /// In en, this message translates to:
  /// **'Waiters starting with {letter}'**
  String waiterStartingWith(String letter);

  /// where: Restaurant register > toast after a waiter signs in on a shared till
  ///
  /// In en, this message translates to:
  /// **'{name} is serving.'**
  String restRegWaiterServing(String name);

  /// where: Restaurant register > Who is serving tile for the signed-in cashier
  ///
  /// In en, this message translates to:
  /// **'{name} (cashier)'**
  String restRegCashierTile(String name);

  /// where: Restaurant register > toast when a waiter tries to change another waiter's table
  ///
  /// In en, this message translates to:
  /// **'Served by {waiter}. Ask a manager to move this table to you (More → Transfer).'**
  String restRegServedByToast(String waiter);

  /// where: Restaurant register > toast when a menu item has no unit
  ///
  /// In en, this message translates to:
  /// **'{product}: no usable unit.'**
  String restRegNoUsableUnit(String product);

  /// where: Restaurant register > first part of the toast after firing a held course (followed by stations)
  ///
  /// In en, this message translates to:
  /// **'Course {course} sent'**
  String restRegCourseSent(int course);

  /// where: Restaurant register > first part of the toast after Send (followed by stations)
  ///
  /// In en, this message translates to:
  /// **'Sent'**
  String get restRegSent;

  /// where: Restaurant register > toast after sending when the branch has no station printers; action = Sent / Course 2 sent / Void sent / Reprinted
  ///
  /// In en, this message translates to:
  /// **'{action}. No kitchen or bar printer is set up for this branch.'**
  String restRegSentNoPrinter(String action);

  /// where: Restaurant register > toast when one station slip was handed off but no printer is chosen on this till
  ///
  /// In en, this message translates to:
  /// **'{action}, but {stations} was not printed: no printer is chosen for it on this till. Choose one in Restaurant > Settings, then reprint.'**
  String restRegNotPrintedOne(String action, String stations);

  /// where: Restaurant register > toast when several station slips were handed off but no printer is chosen on this till
  ///
  /// In en, this message translates to:
  /// **'{action}, but {stations} were not printed: no printer is chosen for them on this till. Choose one in Restaurant > Settings, then reprint.'**
  String restRegNotPrintedMany(String action, String stations);

  /// where: Restaurant register > toast after slips printed; stations = e.g. "Kitchen and Bar"
  ///
  /// In en, this message translates to:
  /// **'{action} to {stations}.'**
  String restRegSentTo(String action, String stations);

  /// where: Restaurant register > joins station names in a list, e.g. "Kitchen and Bar" (keep the spaces)
  ///
  /// In en, this message translates to:
  /// **' and '**
  String get restRegListAnd;

  /// where: Restaurant register > toast on More > Reprint last slips
  ///
  /// In en, this message translates to:
  /// **'Nothing has been sent for this order yet.'**
  String get restRegNothingSent;

  /// where: Restaurant register > first part of the toast after reprinting slips (followed by stations)
  ///
  /// In en, this message translates to:
  /// **'Reprinted'**
  String get restRegReprinted;

  /// where: Restaurant register > toast on Bill / Pay with an empty order
  ///
  /// In en, this message translates to:
  /// **'Add an item first.'**
  String get restRegAddItemFirst;

  /// where: Restaurant register > toast after the bill prints; amount already formatted
  ///
  /// In en, this message translates to:
  /// **'Bill printed: {amount}.'**
  String restRegBillPrinted(String amount);

  /// where: Restaurant register > first part of the toast after voiding an item (followed by stations)
  ///
  /// In en, this message translates to:
  /// **'Void sent'**
  String get restRegVoidSent;

  /// where: Restaurant register > manager approval dialog detail when cancelling a sent order
  ///
  /// In en, this message translates to:
  /// **'Cancel {order} — {reason}'**
  String restRegCancelDetail(String order, String reason);

  /// where: Restaurant register > toast after cancelling an order
  ///
  /// In en, this message translates to:
  /// **'{order} cancelled.'**
  String restRegOrderCancelled(String order);

  /// where: Restaurant register > toast on More > Split the bill
  ///
  /// In en, this message translates to:
  /// **'There is only one item — nothing to split.'**
  String get restRegNothingToSplit;

  /// where: Restaurant register > toast after splitting the bill by item
  ///
  /// In en, this message translates to:
  /// **'Moved to a new check, {order}. Open it from the floor.'**
  String restRegMovedToNewCheck(String order);

  /// where: Restaurant register > toast after merging another order into this one
  ///
  /// In en, this message translates to:
  /// **'{other} merged into {order}.'**
  String restRegMerged(String other, String order);

  /// where: Restaurant register > toast on More > Transfer when no other waiter is known
  ///
  /// In en, this message translates to:
  /// **'No other waiters on this till yet. They appear after someone signs in on it.'**
  String get restRegNoOtherWaiters;

  /// where: Restaurant register > title of the waiter picker on More > Transfer; where = Table 5 / Takeaway
  ///
  /// In en, this message translates to:
  /// **'Move {where} to which waiter?'**
  String restRegMoveToWhichWaiter(String where);

  /// where: Restaurant register > toast after transferring an order to another waiter
  ///
  /// In en, this message translates to:
  /// **'{where} is now served by {name}.'**
  String restRegNowServedBy(String where, String name);

  /// where: Restaurant register > toast after moving an order to another table
  ///
  /// In en, this message translates to:
  /// **'Moved to table {table}.'**
  String restRegMovedToTable(String table);

  /// where: Restaurant register > tab on the order screen (tablet portrait)
  ///
  /// In en, this message translates to:
  /// **'Menu'**
  String get restRegTabMenu;

  /// where: Restaurant register > tab on the order screen (tablet portrait); count = items
  ///
  /// In en, this message translates to:
  /// **'Order ({count})'**
  String restRegTabOrder(int count);

  /// where: Restaurant register > floor screen title, and the back button on the order screen
  ///
  /// In en, this message translates to:
  /// **'Floor'**
  String get restRegFloor;

  /// where: Restaurant register > floor > button for a waiter signed in on their own device
  ///
  /// In en, this message translates to:
  /// **'Sign out'**
  String get restRegSignOut;

  /// where: Restaurant register > floor > chip label when this device prints for every till
  ///
  /// In en, this message translates to:
  /// **'Printing for'**
  String get restRegPrintingFor;

  /// where: Restaurant register > floor > chip value when this device prints for every till
  ///
  /// In en, this message translates to:
  /// **'all tills'**
  String get restRegAllTills;

  /// where: Restaurant register > floor and kitchen printer screen > Settings button
  ///
  /// In en, this message translates to:
  /// **'Settings'**
  String get restRegSettings;

  /// where: Restaurant register > floor > button
  ///
  /// In en, this message translates to:
  /// **'New takeaway'**
  String get restRegNewTakeaway;

  /// where: Restaurant register > floor > view switch
  ///
  /// In en, this message translates to:
  /// **'Tables'**
  String get restRegTables;

  /// where: Restaurant register > floor > view switch; count = open orders
  ///
  /// In en, this message translates to:
  /// **'Orders ({count})'**
  String restRegOrdersCount(int count);

  /// where: Restaurant register > floor notice when the login lacks the permission (permission name stays as in the ERP)
  ///
  /// In en, this message translates to:
  /// **'Restaurant orders are not enabled for your login. Ask a manager to give you the \"Restaurant orders\" permission.'**
  String get restRegForbidden;

  /// where: Restaurant register > floor notice against an old server
  ///
  /// In en, this message translates to:
  /// **'This ERP server does not support restaurant orders yet. Update the ERP server, then try again.'**
  String get restRegUnsupported;

  /// where: Restaurant register > floor notice on a load error
  ///
  /// In en, this message translates to:
  /// **'Could not load the floor. Check the connection to the ERP.'**
  String get restRegLoadError;

  /// where: Restaurant register > floor notice with no tables (ERP menu path stays in English)
  ///
  /// In en, this message translates to:
  /// **'No tables are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup). Takeaway works meanwhile.'**
  String get restRegNoTables;

  /// where: Restaurant register > orders board > switch: open orders
  ///
  /// In en, this message translates to:
  /// **'Pending ({count})'**
  String restRegPending(int count);

  /// where: Restaurant register > orders board > switch: paid bills, with count
  ///
  /// In en, this message translates to:
  /// **'Completed today ({count})'**
  String restRegCompletedTodayCount(int count);

  /// where: Restaurant register > orders board > switch: paid bills
  ///
  /// In en, this message translates to:
  /// **'Completed today'**
  String get restRegCompletedToday;

  /// where: Restaurant register > orders board / open orders > waiter filter
  ///
  /// In en, this message translates to:
  /// **'All waiters'**
  String get restRegAllWaiters;

  /// where: Restaurant register > orders board > empty, completed view
  ///
  /// In en, this message translates to:
  /// **'No bills paid today yet.'**
  String get restRegNoPaidToday;

  /// where: Restaurant register > orders board > empty, pending view
  ///
  /// In en, this message translates to:
  /// **'No open orders.'**
  String get restRegNoOpenOrders;

  /// where: Restaurant register > floor > open orders panel heading
  ///
  /// In en, this message translates to:
  /// **'Open orders'**
  String get restRegOpenOrders;

  /// where: Restaurant register > floor > open orders panel, empty
  ///
  /// In en, this message translates to:
  /// **'None open.'**
  String get restRegNoneOpen;

  /// where: Restaurant register > floor > open orders panel, order line subtitle
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item} other{{count} items}}'**
  String restRegItemCount(int count);

  /// where: Restaurant register > floor > open orders panel, subtitle of a billed order; amount formatted
  ///
  /// In en, this message translates to:
  /// **'bill {amount}'**
  String restRegBillAmount(String amount);

  /// where: Restaurant register > open orders panel subtitle and order header, after a dot
  ///
  /// In en, this message translates to:
  /// **'bill printed'**
  String get restRegBillPrintedLower;

  /// where: Restaurant register > floor > button on a shared till
  ///
  /// In en, this message translates to:
  /// **'Who\'s serving?'**
  String get restRegWhoServing;

  /// where: Restaurant register > floor > chip with the waiter signed in
  ///
  /// In en, this message translates to:
  /// **'Serving: {name}'**
  String restRegServingName(String name);

  /// where: Restaurant register > floor > waiter chip delete tooltip
  ///
  /// In en, this message translates to:
  /// **'Sign out {name}'**
  String restRegSignOutName(String name);

  /// where: Restaurant register > kitchen printer screen title
  ///
  /// In en, this message translates to:
  /// **'Kitchen printer'**
  String get restRegKitchenPrinter;

  /// where: Restaurant register > kitchen printer screen, printing
  ///
  /// In en, this message translates to:
  /// **'Printing new kitchen and bar slips from every till. Keep this screen open.'**
  String get restRegAgentActive;

  /// where: Restaurant register > kitchen printer screen, not printing; the quoted label is the Settings checkbox
  ///
  /// In en, this message translates to:
  /// **'Not printing yet. Open Settings, choose this PC\'s printer for a station, and tick \"Print ALL slips here\".'**
  String get restRegAgentInactive;

  /// where: Restaurant register > kitchen printer screen, no permission
  ///
  /// In en, this message translates to:
  /// **'This login may not see the stations. Ask a manager.'**
  String get restRegStationsForbidden;

  /// where: Restaurant register > kitchen printer screen, empty log
  ///
  /// In en, this message translates to:
  /// **'Nothing printed yet.'**
  String get restRegNothingPrinted;

  /// where: Restaurant register > kitchen printer screen, empty log while running
  ///
  /// In en, this message translates to:
  /// **'Waiting for orders…'**
  String get restRegWaitingForOrders;

  /// where: Restaurant register > order screen > menu search hint
  ///
  /// In en, this message translates to:
  /// **'Search the menu…'**
  String get restRegSearchMenu;

  /// where: Restaurant register > order screen > empty menu
  ///
  /// In en, this message translates to:
  /// **'No menu items'**
  String get restRegNoMenuItems;

  /// where: Restaurant register > order screen > menu tile without a price
  ///
  /// In en, this message translates to:
  /// **'No price'**
  String get restRegNoPrice;

  /// where: Restaurant register > order header, after the order number
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 guest} other{{count} guests}}'**
  String restRegGuestCount(int count);

  /// where: Restaurant register > order header
  ///
  /// In en, this message translates to:
  /// **'Waiter: {name}'**
  String restRegWaiterName(String name);

  /// where: Restaurant register > order header > tooltip
  ///
  /// In en, this message translates to:
  /// **'Add customer name'**
  String get restRegAddCustomerName;

  /// where: Restaurant register > order header > tooltip
  ///
  /// In en, this message translates to:
  /// **'Change customer name'**
  String get restRegChangeCustomerName;

  /// where: Restaurant register > order header > menu tooltip
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get restRegMore;

  /// where: Restaurant register > order header > More menu
  ///
  /// In en, this message translates to:
  /// **'Transfer to another waiter…'**
  String get restRegMenuTransfer;

  /// where: Restaurant register > order header > More menu
  ///
  /// In en, this message translates to:
  /// **'Move to another table'**
  String get restRegMenuMove;

  /// where: Restaurant register > order header > More menu
  ///
  /// In en, this message translates to:
  /// **'Split the bill…'**
  String get restRegMenuSplit;

  /// where: Restaurant register > order header > More menu
  ///
  /// In en, this message translates to:
  /// **'Merge another order into this…'**
  String get restRegMenuMerge;

  /// where: Restaurant register > order header > More menu
  ///
  /// In en, this message translates to:
  /// **'Reprint last kitchen/bar slips'**
  String get restRegMenuReprint;

  /// where: Restaurant register > order header > More menu
  ///
  /// In en, this message translates to:
  /// **'Cancel order'**
  String get restRegMenuCancel;

  /// where: Restaurant register > order screen banner on another waiter's table
  ///
  /// In en, this message translates to:
  /// **'Served by {waiter}. You can see this order but not change it — ask a manager to move the table to you (More → Transfer).'**
  String restRegReadOnlyBanner(String waiter);

  /// where: Restaurant register > order ticket, empty
  ///
  /// In en, this message translates to:
  /// **'Tap menu items to build the order.\nLong-press for choices, a course or a note.'**
  String get restRegEmptyTicket;

  /// where: Restaurant register > order ticket > group heading
  ///
  /// In en, this message translates to:
  /// **'NEW — NOT SENT YET'**
  String get restRegNewNotSent;

  /// where: Restaurant register > order ticket > group heading
  ///
  /// In en, this message translates to:
  /// **'SENT'**
  String get restRegSentGroup;

  /// where: Restaurant register > order ticket > button
  ///
  /// In en, this message translates to:
  /// **'Send'**
  String get restRegSend;

  /// where: Restaurant register > order ticket > button with items to send
  ///
  /// In en, this message translates to:
  /// **'Send ({count})'**
  String restRegSendCount(int count);

  /// where: Restaurant register > order ticket > button: send held items to the kitchen now
  ///
  /// In en, this message translates to:
  /// **'Fire ({count})'**
  String restRegFireCount(int count);

  /// where: Restaurant register > order ticket > button
  ///
  /// In en, this message translates to:
  /// **'Reprint bill'**
  String get restRegReprintBill;

  /// where: Restaurant register > order ticket > button
  ///
  /// In en, this message translates to:
  /// **'Bill'**
  String get restRegBill;

  /// where: Restaurant register > order ticket > total label once billed
  ///
  /// In en, this message translates to:
  /// **'Bill ({currency})'**
  String restRegBillCurrency(String currency);

  /// where: Restaurant register > order ticket > total label before billing
  ///
  /// In en, this message translates to:
  /// **'Estimated'**
  String get restRegEstimated;

  /// where: Restaurant register > order ticket > pay button
  ///
  /// In en, this message translates to:
  /// **'PAY'**
  String get restRegPay;

  /// where: Restaurant register > order ticket on a waiter device
  ///
  /// In en, this message translates to:
  /// **'Payment is taken at the cashier'**
  String get restRegPaymentAtCashier;

  /// where: Restaurant register > order ticket > unsent item chip
  ///
  /// In en, this message translates to:
  /// **'Course {course}'**
  String restRegCourseChip(int course);

  /// where: Restaurant register > order ticket > course chip tooltip
  ///
  /// In en, this message translates to:
  /// **'Move to the next course'**
  String get restRegNextCourseTip;

  /// where: Restaurant register > order ticket > hold chip, held
  ///
  /// In en, this message translates to:
  /// **'Held'**
  String get restRegHeld;

  /// where: Restaurant register > order ticket > hold chip, not held
  ///
  /// In en, this message translates to:
  /// **'Hold'**
  String get restRegHold;

  /// where: Restaurant register > order ticket > hold chip tooltip, held
  ///
  /// In en, this message translates to:
  /// **'Release: send with the next Send'**
  String get restRegReleaseTip;

  /// where: Restaurant register > order ticket > hold chip tooltip
  ///
  /// In en, this message translates to:
  /// **'Hold until fired'**
  String get restRegHoldTip;

  /// where: Restaurant register > order ticket > sent item, voided
  ///
  /// In en, this message translates to:
  /// **'Voided: {reason}'**
  String restRegVoided(String reason);

  /// where: Restaurant register > order ticket sent item status, and orders board item tag
  ///
  /// In en, this message translates to:
  /// **'READY'**
  String get restRegReady;

  /// where: Restaurant register > order ticket > sent item with no prep station
  ///
  /// In en, this message translates to:
  /// **'No station'**
  String get restRegNoStation;

  /// where: Restaurant register > order ticket > sent item, which send it went in
  ///
  /// In en, this message translates to:
  /// **'round {round}'**
  String restRegRound(int round);

  /// where: Restaurant register > order ticket > sent item course
  ///
  /// In en, this message translates to:
  /// **'course {course}'**
  String restRegCourseLower(int course);

  /// where: Restaurant register > order ticket > sent item button
  ///
  /// In en, this message translates to:
  /// **'Void'**
  String get restRegVoid;

  /// where: Restaurant register > orders board > time open, under a minute
  ///
  /// In en, this message translates to:
  /// **'<1m'**
  String get restRegOpenUnderMinute;

  /// where: Restaurant register > orders board > time open in minutes
  ///
  /// In en, this message translates to:
  /// **'{minutes}m'**
  String restRegOpenMinutes(int minutes);

  /// where: Restaurant register > orders board > time open in hours and minutes
  ///
  /// In en, this message translates to:
  /// **'{hours}h {minutes}m'**
  String restRegOpenHours(int hours, int minutes);

  /// where: Restaurant register > orders board > card tag
  ///
  /// In en, this message translates to:
  /// **'BILL PRINTED'**
  String get restRegBillPrintedTag;

  /// where: Restaurant register > orders board > card tag and footer label
  ///
  /// In en, this message translates to:
  /// **'PAID'**
  String get restRegPaidTag;

  /// where: Restaurant register > orders board > empty card
  ///
  /// In en, this message translates to:
  /// **'No items yet.'**
  String get restRegNoItemsYet;

  /// where: Restaurant register > orders board > item not yet sent
  ///
  /// In en, this message translates to:
  /// **'NEW'**
  String get restRegNewTag;

  /// where: Restaurant register > orders board > item held
  ///
  /// In en, this message translates to:
  /// **'HELD'**
  String get restRegHeldTag;

  /// where: Restaurant register > orders board > card footer label
  ///
  /// In en, this message translates to:
  /// **'BILL'**
  String get restRegBillTag;

  /// where: Restaurant register > orders board > card footer label
  ///
  /// In en, this message translates to:
  /// **'TOTAL'**
  String get restRegTotalTag;

  /// where: Restaurant register > floor > table tile state
  ///
  /// In en, this message translates to:
  /// **'Free'**
  String get restRegTableFree;

  /// where: Restaurant register > floor > table tile state
  ///
  /// In en, this message translates to:
  /// **'Occupied'**
  String get restRegTableOccupied;

  /// where: Restaurant register > floor > table tile state
  ///
  /// In en, this message translates to:
  /// **'Bill printed'**
  String get restRegTableBillPrinted;

  /// where: Restaurant register > floor > table tile state
  ///
  /// In en, this message translates to:
  /// **'Food ready'**
  String get restRegFoodReady;

  /// where: Restaurant register > floor > table tile, seat count
  ///
  /// In en, this message translates to:
  /// **'seats {seats}'**
  String restRegSeats(int seats);

  /// where: Session menu > group heading
  ///
  /// In en, this message translates to:
  /// **'Cash drawer'**
  String get sessionGroupCash;

  /// where: Session menu > group heading
  ///
  /// In en, this message translates to:
  /// **'Sales and customers'**
  String get sessionGroupSales;

  /// where: Session menu > group heading
  ///
  /// In en, this message translates to:
  /// **'Reports'**
  String get sessionGroupReports;

  /// where: Session menu > group heading
  ///
  /// In en, this message translates to:
  /// **'This till'**
  String get sessionGroupTill;

  /// where: Session menu > header title, barrier label and the Session info tile
  ///
  /// In en, this message translates to:
  /// **'Session'**
  String get sessionTitle;

  /// where: Session menu > close (X) button tooltip
  ///
  /// In en, this message translates to:
  /// **'Close the session menu'**
  String get sessionCloseMenuTooltip;

  /// where: Session menu > info tile label
  ///
  /// In en, this message translates to:
  /// **'Status'**
  String get sessionInfoStatus;

  /// where: Session menu > info tile label (time the shift opened)
  ///
  /// In en, this message translates to:
  /// **'Opened'**
  String get sessionInfoOpened;

  /// where: Session menu > info tile label (opening float)
  ///
  /// In en, this message translates to:
  /// **'Float'**
  String get sessionInfoFloat;

  /// where: Session menu > warning under the info tiles
  ///
  /// In en, this message translates to:
  /// **'Shift figures unavailable — reconnect to refresh.'**
  String get sessionFiguresUnavailable;

  /// where: Session menu > bottom button; Sign out? dialog > confirm button
  ///
  /// In en, this message translates to:
  /// **'Sign out'**
  String get sessionSignOut;

  /// where: Session menu > disabled row note while offline
  ///
  /// In en, this message translates to:
  /// **'Needs the server — the till is offline'**
  String get sessionNeedsServer;

  /// where: Session menu > row title
  ///
  /// In en, this message translates to:
  /// **'Offline sales'**
  String get sessionOfflineSalesTitle;

  /// where: Session menu > Offline sales row subtitle while offline
  ///
  /// In en, this message translates to:
  /// **'OFFLINE · {count} waiting to sync'**
  String sessionOfflineWaiting(int count);

  /// where: Session menu > Offline sales row subtitle when online
  ///
  /// In en, this message translates to:
  /// **'{count} waiting to sync'**
  String sessionWaitingToSync(int count);

  /// where: Session menu > Offline sales row subtitle
  ///
  /// In en, this message translates to:
  /// **'Sync, held sales, go offline'**
  String get sessionOfflineSalesSubtitle;

  /// where: Session menu > row title (waiter); Change my PIN dialog title
  ///
  /// In en, this message translates to:
  /// **'Change my PIN'**
  String get sessionChangePinTitle;

  /// where: Session menu > Change my PIN row subtitle
  ///
  /// In en, this message translates to:
  /// **'A 4-digit PIN to sign in with instead of your password'**
  String get sessionChangePinSubtitle;

  /// where: Session menu > X-read row subtitle
  ///
  /// In en, this message translates to:
  /// **'Mid-shift drawer report — resets nothing'**
  String get sessionXReadSubtitle;

  /// where: Session menu > row title; Cash payout dialog title
  ///
  /// In en, this message translates to:
  /// **'Cash payout'**
  String get sessionPayoutTitle;

  /// where: Session menu > Cash payout row subtitle
  ///
  /// In en, this message translates to:
  /// **'Cash paid out of the drawer — manager approves'**
  String get sessionPayoutSubtitle;

  /// where: Session menu > disabled row note (payout, expense)
  ///
  /// In en, this message translates to:
  /// **'Only while the session is open'**
  String get sessionOnlyWhileOpen;

  /// where: Session menu > row title; Till expense dialog title
  ///
  /// In en, this message translates to:
  /// **'Till expense'**
  String get sessionExpenseTitle;

  /// where: Session menu > Till expense row subtitle
  ///
  /// In en, this message translates to:
  /// **'Cash paid out for the business — by category'**
  String get sessionExpenseSubtitle;

  /// where: Session menu > row title
  ///
  /// In en, this message translates to:
  /// **'Customer account'**
  String get sessionCustomerAccountTitle;

  /// where: Session menu > Customer account row subtitle
  ///
  /// In en, this message translates to:
  /// **'Balance owed · take a debt payment'**
  String get sessionCustomerAccountSubtitle;

  /// where: Session menu > row title; Today's sales dialog title
  ///
  /// In en, this message translates to:
  /// **'Today\'s sales'**
  String get sessionTodaysSalesTitle;

  /// where: Session menu > Today's sales row subtitle
  ///
  /// In en, this message translates to:
  /// **'Look up & reprint a receipt'**
  String get sessionTodaysSalesSubtitle;

  /// where: Session menu > row title
  ///
  /// In en, this message translates to:
  /// **'Sales dashboard'**
  String get sessionDashboardTitle;

  /// where: Session menu > Sales dashboard row subtitle
  ///
  /// In en, this message translates to:
  /// **'Sales by day, payment type and department'**
  String get sessionDashboardSubtitle;

  /// where: Session menu > row title
  ///
  /// In en, this message translates to:
  /// **'Add a product'**
  String get sessionAddProductTitle;

  /// where: Session menu > Add a product row subtitle
  ///
  /// In en, this message translates to:
  /// **'Name, price, department — sellable straight away'**
  String get sessionAddProductSubtitle;

  /// where: Session menu > row title
  ///
  /// In en, this message translates to:
  /// **'Recent receipts'**
  String get sessionRecentReceiptsTitle;

  /// where: Session menu > Recent receipts row subtitle
  ///
  /// In en, this message translates to:
  /// **'Reprint from this device (offline)'**
  String get sessionRecentReceiptsSubtitle;

  /// where: Session menu > Language row subtitle
  ///
  /// In en, this message translates to:
  /// **'Screen and receipt language'**
  String get sessionLanguageSubtitle;

  /// where: Session menu > row title; Close session dialog title and button; open-orders warning > button
  ///
  /// In en, this message translates to:
  /// **'Close session'**
  String get sessionCloseTitle;

  /// where: Session menu > Close session row subtitle
  ///
  /// In en, this message translates to:
  /// **'Count the drawer → variance'**
  String get sessionCloseSubtitle;

  /// where: Session menu > Close session disabled note
  ///
  /// In en, this message translates to:
  /// **'The session is already closed'**
  String get sessionAlreadyClosed;

  /// where: Session menu > row title
  ///
  /// In en, this message translates to:
  /// **'Reconcile (Z-read)'**
  String get sessionReconcileTitle;

  /// where: Session menu > Reconcile row subtitle
  ///
  /// In en, this message translates to:
  /// **'Post the variance — this is final'**
  String get sessionReconcileSubtitle;

  /// where: Session menu > Reconcile disabled note
  ///
  /// In en, this message translates to:
  /// **'Close the session first'**
  String get sessionCloseFirst;

  /// where: Session menu > row title; Z-read sheet title for a reprint
  ///
  /// In en, this message translates to:
  /// **'Z-read (reprint)'**
  String get sessionZReadReprintTitle;

  /// where: Session menu > Z-read (reprint) row subtitle
  ///
  /// In en, this message translates to:
  /// **'The final figures for a reconciled session'**
  String get sessionZReadReprintSubtitle;

  /// where: Session menu > Z-read (reprint) disabled note
  ///
  /// In en, this message translates to:
  /// **'Available once the session is reconciled'**
  String get sessionAvailableOnceReconciled;

  /// where: Session menu > row title; Session reports dialog title
  ///
  /// In en, this message translates to:
  /// **'Session reports'**
  String get sessionReportsTitle;

  /// where: Session menu > Session reports row subtitle
  ///
  /// In en, this message translates to:
  /// **'Past shifts: report, Z-read copy, items sold'**
  String get sessionReportsSubtitle;

  /// where: Change my PIN dialog > error
  ///
  /// In en, this message translates to:
  /// **'The two new PINs do not match.'**
  String get sessionPinMismatch;

  /// where: Change my PIN > toast after saving
  ///
  /// In en, this message translates to:
  /// **'Your PIN is set.'**
  String get sessionPinSet;

  /// where: Change my PIN dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Current PIN or password'**
  String get sessionPinCurrent;

  /// where: Change my PIN dialog > field label
  ///
  /// In en, this message translates to:
  /// **'New PIN (4 digits)'**
  String get sessionPinNew;

  /// where: Change my PIN dialog > field label
  ///
  /// In en, this message translates to:
  /// **'New PIN again'**
  String get sessionPinAgain;

  /// where: Change my PIN dialog > save button
  ///
  /// In en, this message translates to:
  /// **'Save PIN'**
  String get sessionSavePin;

  /// where: Session menu > toast when a manager approval names nobody
  ///
  /// In en, this message translates to:
  /// **'Could not confirm that approval. Please try again.'**
  String get sessionApprovalNotConfirmed;

  /// where: Session menu > X-read / Z-read refused after a manager approved
  ///
  /// In en, this message translates to:
  /// **'That approval was not accepted. Ask a supervisor who can reconcile the till.'**
  String get sessionApprovalNotAccepted;

  /// where: Z-read reprint > name used in "Approved by …" when the approver has no name
  ///
  /// In en, this message translates to:
  /// **'a manager'**
  String get sessionApprovedByFallback;

  /// where: Manager approval dialog > what is approved; Session report sheet title
  ///
  /// In en, this message translates to:
  /// **'Session {number}'**
  String sessionNumber(String number);

  /// where: Cash payout > manager approval dialog > what is approved
  ///
  /// In en, this message translates to:
  /// **'Pay out {amount} — {reason}'**
  String sessionPayoutDetail(String amount, String reason);

  /// where: Session menu > Add a product > toast
  ///
  /// In en, this message translates to:
  /// **'{name} added. Search for it to sell it.'**
  String sessionProductAdded(String name);

  /// where: Close session > unfinished sales warning > title
  ///
  /// In en, this message translates to:
  /// **'Sales not finished'**
  String get sessionUnfinishedTitle;

  /// where: Close session > unfinished sales warning
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{The sale on the screen has 1 line and is not paid.} other{The sale on the screen has {count} lines and is not paid.}}'**
  String sessionUnfinishedBasket(int count);

  /// where: Close session > unfinished sales warning
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 sale is on hold.} other{{count} sales are on hold.}}'**
  String sessionUnfinishedHeld(int count);

  /// where: Close session > unfinished sales warning
  ///
  /// In en, this message translates to:
  /// **'Once the session is closed they must be rung up again on the next one. Close it anyway?'**
  String get sessionUnfinishedAsk;

  /// where: Close session > open restaurant orders warning > title
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 restaurant order is still open} other{{count} restaurant orders are still open}}'**
  String sessionOpenOrdersTitle(int count);

  /// where: Close session > open restaurant orders warning > body ({where} = table names)
  ///
  /// In en, this message translates to:
  /// **'{where}.\n\nThey stay open for the next shift and are paid from any till. Close this session anyway?'**
  String sessionOpenOrdersBody(String where);

  /// where: Drawer report print > toast
  ///
  /// In en, this message translates to:
  /// **'No receipt printer set — configure one in Setup.'**
  String get sessionNoPrinter;

  /// where: Drawer report print > toast
  ///
  /// In en, this message translates to:
  /// **'Printed.'**
  String get sessionPrinted;

  /// where: Drawer report print > toast
  ///
  /// In en, this message translates to:
  /// **'Could not print the report.'**
  String get sessionPrintFailed;

  /// where: X-read / Z-read sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Sales (all tenders)'**
  String get sessionSalesAllTenders;

  /// where: X-read / Z-read sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Opening float'**
  String get sessionOpeningFloat;

  /// where: X-read / Z-read sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Cash sales'**
  String get sessionCashSales;

  /// where: X-read / Z-read sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Payouts'**
  String get sessionPayouts;

  /// where: X-read sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Expected cash'**
  String get sessionExpectedCash;

  /// where: X-read / Z-read sheet > invoice count
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 invoice} other{{count} invoices}}'**
  String sessionInvoiceCount(int count);

  /// where: Session menu > X-read dialog, in place of the sales figures for a cashier who counts blind
  ///
  /// In en, this message translates to:
  /// **'Sales and payment totals are hidden from the person who counts the drawer. A manager can open the full report.'**
  String get sessionTakingsHidden;

  /// where: X-read sheet > footnote
  ///
  /// In en, this message translates to:
  /// **'An X-read does not close the shift and resets nothing.'**
  String get sessionXReadNote;

  /// where: Z-read sheet > toast after printing with approval
  ///
  /// In en, this message translates to:
  /// **'Approved by {name}.'**
  String sessionApprovedBy(String name);

  /// where: Z-read sheet after reconcile > button
  ///
  /// In en, this message translates to:
  /// **'Finish shift'**
  String get sessionFinishShift;

  /// where: Z-read sheet / Session closed > row label
  ///
  /// In en, this message translates to:
  /// **'Expected'**
  String get sessionExpected;

  /// where: Z-read sheet / Session closed > row label
  ///
  /// In en, this message translates to:
  /// **'Counted'**
  String get sessionCounted;

  /// where: Z-read sheet / Session closed > row label
  ///
  /// In en, this message translates to:
  /// **'Variance'**
  String get sessionVariance;

  /// where: Z-read (reprint) sheet > footnote
  ///
  /// In en, this message translates to:
  /// **'This is a reprint. The figures are identical to the original — the Z-read is read-only and posts nothing.'**
  String get sessionZReadReprintNote;

  /// where: X-read / Z-read sheet > caption over the per-tender breakdown
  ///
  /// In en, this message translates to:
  /// **'By tender'**
  String get sessionByTender;

  /// where: Cash payout / Till expense > toast
  ///
  /// In en, this message translates to:
  /// **'Enter an amount.'**
  String get sessionEnterAmount;

  /// where: Cash payout / Till expense > toast
  ///
  /// In en, this message translates to:
  /// **'Say what the cash is for (at least a few words).'**
  String get sessionReasonTooShort;

  /// where: Cash payout > toast
  ///
  /// In en, this message translates to:
  /// **'Payout recorded.'**
  String get sessionPayoutRecorded;

  /// where: Cash payout > toast
  ///
  /// In en, this message translates to:
  /// **'Payout recorded and posted to the ledger.'**
  String get sessionPayoutPosted;

  /// where: Cash payout dialog > hint at the top
  ///
  /// In en, this message translates to:
  /// **'To give a customer their money back, reverse the sale from Today\'s sales instead — that also returns the stock and corrects the VAT.'**
  String get sessionPayoutRefundHint;

  /// where: Cash payout / Till expense > amount field label
  ///
  /// In en, this message translates to:
  /// **'Amount ({currency})'**
  String sessionAmountLabel(String currency);

  /// where: Cash payout > reason field label
  ///
  /// In en, this message translates to:
  /// **'Reason (required)'**
  String get sessionReasonRequired;

  /// where: Cash payout dialog > footnote
  ///
  /// In en, this message translates to:
  /// **'A paid-out is booked to the ledger as an expense against the drawer, so the reason is what the entry is filed under.'**
  String get sessionPayoutLedgerNote;

  /// where: Cash payout / Till expense > save button
  ///
  /// In en, this message translates to:
  /// **'Record'**
  String get sessionRecord;

  /// where: Till expense > toast
  ///
  /// In en, this message translates to:
  /// **'Choose or type a category (2 to 40 letters).'**
  String get sessionCategoryInvalid;

  /// where: Till expense > toast
  ///
  /// In en, this message translates to:
  /// **'Expense recorded and posted to the ledger.'**
  String get sessionExpensePosted;

  /// where: Till expense > category field label
  ///
  /// In en, this message translates to:
  /// **'Category (required)'**
  String get sessionCategoryRequired;

  /// where: Till expense > reason field label
  ///
  /// In en, this message translates to:
  /// **'What was it for? (required)'**
  String get sessionExpenseWhatFor;

  /// where: Till expense dialog > footnote
  ///
  /// In en, this message translates to:
  /// **'The cash leaves the drawer and is booked to the ledger as an expense under this category. It shows on the X-read and Z-read.'**
  String get sessionExpenseNote;

  /// where: Today's sales > search found nothing (toast and list)
  ///
  /// In en, this message translates to:
  /// **'No sale today matches \"{query}\".'**
  String sessionNoSaleMatches(String query);

  /// where: Today's sales > load error
  ///
  /// In en, this message translates to:
  /// **'Could not load sales.'**
  String get sessionCouldNotLoadSales;

  /// where: Today's sales > empty list
  ///
  /// In en, this message translates to:
  /// **'No sales at this branch today.'**
  String get sessionNoSalesToday;

  /// where: Today's sales > button at the end of the list
  ///
  /// In en, this message translates to:
  /// **'Load earlier sales'**
  String get sessionLoadEarlierSales;

  /// where: Today's sales > button after a failed page
  ///
  /// In en, this message translates to:
  /// **'Could not load. Try again'**
  String get sessionCouldNotLoadTryAgain;

  /// where: Today's sales > row title for a reversed sale
  ///
  /// In en, this message translates to:
  /// **'{number}  ·  Reversed'**
  String sessionInvoiceReversed(String number);

  /// where: Today's sales > row title for a sale with returns
  ///
  /// In en, this message translates to:
  /// **'{number}  ·  Items returned'**
  String sessionInvoiceItemsReturned(String number);

  /// where: Session menu > Earlier sales > title; also the button in Today's sales
  ///
  /// In en, this message translates to:
  /// **'Earlier sales'**
  String get sessionEarlierSales;

  /// where: Session menu > Earlier sales > shown before a search
  ///
  /// In en, this message translates to:
  /// **'Type a receipt number or customer name, then press Enter.'**
  String get sessionEarlierHint;

  /// where: Session menu > Earlier sales > nothing found
  ///
  /// In en, this message translates to:
  /// **'No sale at this branch matches \"{query}\".'**
  String sessionEarlierNone(String query);

  /// where: Today's sales > search box hint
  ///
  /// In en, this message translates to:
  /// **'Receipt number or customer'**
  String get sessionSalesSearchHint;

  /// where: Recent receipts dialog > title
  ///
  /// In en, this message translates to:
  /// **'Recent receipts (this device)'**
  String get sessionRecentReceiptsDialogTitle;

  /// where: Recent receipts dialog > empty list
  ///
  /// In en, this message translates to:
  /// **'No receipts on this device yet.'**
  String get sessionNoReceiptsOnDevice;

  /// where: Close session > toast
  ///
  /// In en, this message translates to:
  /// **'Enter the counted cash.'**
  String get sessionEnterCounted;

  /// where: Close session dialog > title after closing
  ///
  /// In en, this message translates to:
  /// **'Session closed'**
  String get sessionClosedTitle;

  /// where: Close session dialog > instruction
  ///
  /// In en, this message translates to:
  /// **'Count the drawer and enter the cash total.'**
  String get sessionCountDrawerPrompt;

  /// where: Close session dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Counted cash ({currency})'**
  String sessionCountedCashLabel(String currency);

  /// where: Session closed (cashier, blind cash-up) > note
  ///
  /// In en, this message translates to:
  /// **'Session closed. A supervisor will check the count and settle the drawer.'**
  String get sessionBlindClosedNote;

  /// where: Session closed (supervisor) > formula note
  ///
  /// In en, this message translates to:
  /// **'Expected = float + cash sales − payouts (cash tenders only; card & mobile money settle separately).'**
  String get sessionExpectedFormula;

  /// where: Session closed (supervisor) > footnote
  ///
  /// In en, this message translates to:
  /// **'Reconcile (Z-read) posts this variance — supervisor.'**
  String get sessionReconcilePostsVariance;

  /// where: Reconcile dialog > title
  ///
  /// In en, this message translates to:
  /// **'Reconcile session'**
  String get sessionReconcileDialogTitle;

  /// where: Reconcile dialog > body
  ///
  /// In en, this message translates to:
  /// **'This finalises the session and posts the cash variance to the general ledger. This cannot be undone — but the Z-read can be reprinted afterwards, so nothing is lost if the paper jams.'**
  String get sessionReconcileBody;

  /// where: Reconcile dialog > confirm button
  ///
  /// In en, this message translates to:
  /// **'Reconcile'**
  String get sessionReconcileButton;

  /// where: Session menu > row title; Safe drop dialog title
  ///
  /// In en, this message translates to:
  /// **'Safe drop'**
  String get sessionSafeDropTitle;

  /// where: Session menu > Safe drop row subtitle
  ///
  /// In en, this message translates to:
  /// **'Move cash from the drawer to {safe} — manager approves'**
  String sessionSafeDropSubtitle(String safe);

  /// where: Session menu > row title; Add float dialog title
  ///
  /// In en, this message translates to:
  /// **'Add float'**
  String get sessionTopUpTitle;

  /// where: Session menu > Add float row subtitle
  ///
  /// In en, this message translates to:
  /// **'Move cash from {safe} to the drawer — manager approves'**
  String sessionTopUpSubtitle(String safe);

  /// where: Safe drop dialog
  ///
  /// In en, this message translates to:
  /// **'Count the cash, put it in {safe}, then record it here.'**
  String sessionSafeDropHint(String safe);

  /// where: Add float dialog
  ///
  /// In en, this message translates to:
  /// **'Take the cash from {safe}, put it in the drawer, then record it here.'**
  String sessionTopUpHint(String safe);

  /// where: Safe drop / Add float > note field
  ///
  /// In en, this message translates to:
  /// **'Note (optional)'**
  String get sessionNoteOptional;

  /// where: Manager approval dialog > detail
  ///
  /// In en, this message translates to:
  /// **'{amount} to {safe}'**
  String sessionSafeDropDetail(String amount, String safe);

  /// where: Manager approval dialog > detail
  ///
  /// In en, this message translates to:
  /// **'{amount} from {safe}'**
  String sessionTopUpDetail(String amount, String safe);

  /// where: message after a safe drop
  ///
  /// In en, this message translates to:
  /// **'Safe drop recorded: {amount}.'**
  String sessionSafeDropRecorded(String amount);

  /// where: message after adding float
  ///
  /// In en, this message translates to:
  /// **'Float added: {amount}.'**
  String sessionTopUpRecorded(String amount);

  /// where: X-read / Z-read on screen
  ///
  /// In en, this message translates to:
  /// **'Float added'**
  String get sessionFloatAdded;

  /// where: X-read / Z-read on screen
  ///
  /// In en, this message translates to:
  /// **'Safe drops'**
  String get sessionSafeDrops;

  /// where: Close session dialog, counting by note and coin
  ///
  /// In en, this message translates to:
  /// **'Count the notes and coins in the drawer. Enter how many of each.'**
  String get sessionCountNotesPrompt;

  /// where: Close session dialog > heading
  ///
  /// In en, this message translates to:
  /// **'Notes'**
  String get sessionCountNotes;

  /// where: Close session dialog > heading
  ///
  /// In en, this message translates to:
  /// **'Coins'**
  String get sessionCountCoins;

  /// where: Close session dialog > row label
  ///
  /// In en, this message translates to:
  /// **'{value} (note or coin)'**
  String sessionCountNoteOrCoin(String value);

  /// Screen reader label of a note or coin count
  ///
  /// In en, this message translates to:
  /// **'How many of {value}'**
  String sessionCountHowMany(String value);

  /// where: Close session dialog > running total
  ///
  /// In en, this message translates to:
  /// **'Cash counted'**
  String get sessionCountCashTotal;

  /// where: Close session dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Mobile money total ({currency}), optional'**
  String sessionCountMobileLabel(String currency);

  /// where: Close session dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Card total ({currency}), optional'**
  String sessionCountCardLabel(String currency);

  /// where: Close result, X-read, Z-read > heading
  ///
  /// In en, this message translates to:
  /// **'Counted and system'**
  String get sessionCountedSystem;

  /// where: Close result, X-read, Z-read; a payment type's count
  ///
  /// In en, this message translates to:
  /// **'Counted {counted}'**
  String sessionCountLine(String counted);

  /// where: Close result, X-read, Z-read; a payment type's count
  ///
  /// In en, this message translates to:
  /// **'Counted {counted}, system {system}, difference {difference}'**
  String sessionCountSystemLine(
    String counted,
    String system,
    String difference,
  );

  /// where: Close result of a till with a safe
  ///
  /// In en, this message translates to:
  /// **'Expected = float + float added + cash sales − payouts − safe drops (cash tenders only; card & mobile money settle separately).'**
  String get sessionExpectedFormulaSafe;

  /// where: Reconcile dialog
  ///
  /// In en, this message translates to:
  /// **'Cash difference: {amount}'**
  String sessionReconcileDifference(String amount);

  /// where: Reconcile dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Reason for the difference (required)'**
  String get sessionVarianceReasonRequired;

  /// where: Reconcile dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Reason for the difference (optional)'**
  String get sessionVarianceReasonOptional;

  /// where: Reconcile dialog > message
  ///
  /// In en, this message translates to:
  /// **'Give the reason for the cash difference (at least 3 letters).'**
  String get sessionVarianceReasonMissing;

  /// where: Reconcile dialog > the server refused the shift's own cashier
  ///
  /// In en, this message translates to:
  /// **'You cannot confirm your own shift. Ask a supervisor to confirm it.'**
  String get sessionOwnShiftRefused;

  /// where: Close session > offline sales not synced > title
  ///
  /// In en, this message translates to:
  /// **'Sync before closing'**
  String get sessionSyncBeforeClosingTitle;

  /// where: Sync before closing dialog > body (shift opened offline)
  ///
  /// In en, this message translates to:
  /// **'This shift was opened offline. It can be closed once it and its sales have reached the server.'**
  String get sessionOpenedOfflineBody;

  /// where: Sync before closing dialog > body
  ///
  /// In en, this message translates to:
  /// **'This shift still has offline sales that have not reached the server. Close it once they have synced, so the Z-report includes them.'**
  String get sessionUnsyncedSalesBody;

  /// where: Sync before closing dialog > button
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get sessionSyncNow;

  /// where: Sign out while offline dialog > title
  ///
  /// In en, this message translates to:
  /// **'Sign out?'**
  String get sessionSignOutQuestion;

  /// where: Sign out while offline dialog > body
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{The till is offline. After signing out, only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back. The 1 offline sale stays safely on the device.} other{The till is offline. After signing out, only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back. The {count} offline sales stay safely on the device.}}'**
  String sessionSignOutOfflineBody(int count);

  /// where: Sign out with sales waiting to sync dialog > body
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 offline sale is still waiting to sync. It stays safely on the device and is sent after the next sign-in.} other{{count} offline sales are still waiting to sync. They stay safely on the device and are sent after the next sign-in.}}'**
  String sessionSignOutWaitingBody(int count);

  /// where: Session reports > error when the server is too old
  ///
  /// In en, this message translates to:
  /// **'This server does not have session reports yet. Ask for the ERP update.'**
  String get sessionReportsNotOnServer;

  /// where: Session reports > error
  ///
  /// In en, this message translates to:
  /// **'You do not have permission to view session reports.'**
  String get sessionReportsForbidden;

  /// where: Session reports > error
  ///
  /// In en, this message translates to:
  /// **'Could not load the session reports.'**
  String get sessionReportsLoadFailed;

  /// where: Session reports > scope toggle
  ///
  /// In en, this message translates to:
  /// **'This till'**
  String get sessionScopeThisTill;

  /// where: Session reports > scope toggle
  ///
  /// In en, this message translates to:
  /// **'Branch'**
  String get sessionScopeBranch;

  /// where: Session reports > caption under the title
  ///
  /// In en, this message translates to:
  /// **'The last {days} days, newest first.'**
  String sessionReportsLastDays(int days);

  /// where: Session reports > empty list
  ///
  /// In en, this message translates to:
  /// **'No sessions in the last {days} days.'**
  String sessionReportsNone(int days);

  /// where: Session reports > session status word
  ///
  /// In en, this message translates to:
  /// **'Open'**
  String get sessionStatusOpen;

  /// where: Session reports > session status word
  ///
  /// In en, this message translates to:
  /// **'Closed'**
  String get sessionStatusClosed;

  /// where: Session reports > session status word
  ///
  /// In en, this message translates to:
  /// **'Reconciled'**
  String get sessionStatusReconciled;

  /// where: Session report sheet > opened time line for a session still open
  ///
  /// In en, this message translates to:
  /// **'{opened}  ·  still open'**
  String sessionOpenedStillOpen(String opened);

  /// where: Session report sheet > note for an unreconciled session
  ///
  /// In en, this message translates to:
  /// **'Provisional: this session is not reconciled yet, so its sales can still change and the cash is not counted.'**
  String get sessionProvisionalNote;

  /// where: Session report sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Sales'**
  String get sessionSales;

  /// where: Session report sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Net sales'**
  String get sessionNetSales;

  /// where: Session report sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Discounts'**
  String get sessionDiscounts;

  /// where: Session report sheet > row label (VAT inside net sales)
  ///
  /// In en, this message translates to:
  /// **'of which VAT'**
  String get sessionOfWhichVat;

  /// where: Session report sheet > count of paid sales
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 paid sale} other{{count} paid sales}}'**
  String sessionPaidSales(int count);

  /// where: Session report sheet > section title
  ///
  /// In en, this message translates to:
  /// **'Payment types'**
  String get sessionPaymentTypes;

  /// where: Session report sheet > section title
  ///
  /// In en, this message translates to:
  /// **'Departments'**
  String get sessionDepartments;

  /// where: Session report sheet > section title
  ///
  /// In en, this message translates to:
  /// **'Waiters'**
  String get sessionWaiters;

  /// where: Session report sheet > Waiters row, inside the brackets
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 bill} other{{count} bills}}'**
  String sessionWaiterBills(int count);

  /// where: Session report sheet > Waiters row, inside the brackets (only when > 0)
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 guest} other{{count} guests}}'**
  String sessionWaiterGuests(int count);

  /// where: Session report sheet > Waiters row, inside the brackets (formatted quantity)
  ///
  /// In en, this message translates to:
  /// **'{qty} voided'**
  String sessionWaiterVoided(String qty);

  /// where: Session report sheet > section title
  ///
  /// In en, this message translates to:
  /// **'Items sold'**
  String get sessionItemsSold;

  /// where: Session report sheet > Items sold when empty
  ///
  /// In en, this message translates to:
  /// **'Nothing sold.'**
  String get sessionNothingSold;

  /// where: Session report sheet > Items sold summary
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item, {amount} - print the list below.} other{{count} items, {amount} - print the list below.}}'**
  String sessionItemsSoldSummary(int count, String amount);

  /// where: Session report sheet > section title
  ///
  /// In en, this message translates to:
  /// **'Bills open now'**
  String get sessionBillsOpenNow;

  /// where: Session report sheet > section title
  ///
  /// In en, this message translates to:
  /// **'Bills still open at close'**
  String get sessionBillsOpenAtClose;

  /// where: Session report sheet > open bill line (no table)
  ///
  /// In en, this message translates to:
  /// **'Takeaway'**
  String get sessionTakeaway;

  /// where: Session report sheet > open bill line part
  ///
  /// In en, this message translates to:
  /// **'bill {amount}'**
  String sessionBillAmount(String amount);

  /// where: Session report sheet > open bill line part
  ///
  /// In en, this message translates to:
  /// **'not billed'**
  String get sessionNotBilled;

  /// where: Session report sheet > note under open bills
  ///
  /// In en, this message translates to:
  /// **'Not in this session\'s sales.'**
  String get sessionNotInSales;

  /// where: Session report sheet > button
  ///
  /// In en, this message translates to:
  /// **'Print items sold'**
  String get sessionPrintItemsSold;

  /// where: Session report sheet > button
  ///
  /// In en, this message translates to:
  /// **'Z-read copy'**
  String get sessionZReadCopy;

  /// where: Open shift screen > toast when Open session is pressed with no till picked
  ///
  /// In en, this message translates to:
  /// **'Pick a till first.'**
  String get shiftPickTillFirst;

  /// where: Open shift screen > section label above the mode cards
  ///
  /// In en, this message translates to:
  /// **'Business mode'**
  String get shiftBusinessMode;

  /// where: Open shift screen > section label above the till grid
  ///
  /// In en, this message translates to:
  /// **'Choose a till'**
  String get shiftChooseTill;

  /// where: Open shift screen > button and dialog title to create a till
  ///
  /// In en, this message translates to:
  /// **'New till'**
  String get shiftNewTill;

  /// where: Open shift screen > page title
  ///
  /// In en, this message translates to:
  /// **'Open shift'**
  String get shiftOpenShiftTitle;

  /// where: Open shift screen > manager button to open the sales dashboard
  ///
  /// In en, this message translates to:
  /// **'Sales dashboard'**
  String get shiftSalesDashboard;

  /// where: Open shift screen > manager button to open today's sales
  ///
  /// In en, this message translates to:
  /// **'Today\'s sales'**
  String get shiftTodaysSales;

  /// where: Open shift screen > tooltip on the sign-out icon
  ///
  /// In en, this message translates to:
  /// **'Sign out'**
  String get shiftSignOut;

  /// where: Open shift screen > till grid message while offline
  ///
  /// In en, this message translates to:
  /// **'The till is offline, so the till list cannot be read.'**
  String get shiftTillsOffline;

  /// where: Open shift screen > till grid message when the list failed
  ///
  /// In en, this message translates to:
  /// **'Could not load tills.'**
  String get shiftCouldNotLoadTills;

  /// where: Open shift screen > till grid empty message
  ///
  /// In en, this message translates to:
  /// **'No active tills on this branch yet.'**
  String get shiftNoActiveTills;

  /// where: Open shift screen > till tile subtitle when the till holds your own shift
  ///
  /// In en, this message translates to:
  /// **'{code} · Your shift'**
  String shiftTileYourShift(String code);

  /// where: Open shift screen > offline shift note
  ///
  /// In en, this message translates to:
  /// **'No till has been used on this device yet, so an offline shift cannot be opened. Wait for the connection.'**
  String get shiftOfflineNoTillYet;

  /// where: Open shift screen > offline shift note; till = till name
  ///
  /// In en, this message translates to:
  /// **'{till} is not allowed to sell offline. Wait for the connection.'**
  String shiftOfflineTillNotAllowed(String till);

  /// where: Open shift screen > offline shift note; holder = who holds the shift
  ///
  /// In en, this message translates to:
  /// **'{till} has a shift open on the server ({holder}), so an offline shift cannot be opened on it.'**
  String shiftOfflineServerShiftOpen(String till, String holder);

  /// where: Open shift screen > offline shift card title (own shift)
  ///
  /// In en, this message translates to:
  /// **'Resume your shift on {till} offline'**
  String shiftResumeOfflineOn(String till);

  /// where: Open shift screen > offline shift card title
  ///
  /// In en, this message translates to:
  /// **'Sell offline on {till}'**
  String shiftSellOfflineOn(String till);

  /// where: Open shift screen > offline shift card text (own shift)
  ///
  /// In en, this message translates to:
  /// **'Your shift is still open on the server. Sales are kept on this till and added to that shift when the connection is back.'**
  String get shiftResumeOfflineBody;

  /// where: Open shift screen > offline shift card text
  ///
  /// In en, this message translates to:
  /// **'Opens a provisional shift with the float below. Sales are kept on this till; the server creates the shift and posts them when the connection is back.'**
  String get shiftSellOfflineBody;

  /// where: Open shift screen > offline shift card button (own shift)
  ///
  /// In en, this message translates to:
  /// **'Resume offline'**
  String get shiftResumeOffline;

  /// where: Open shift screen > offline shift card button
  ///
  /// In en, this message translates to:
  /// **'Open offline shift'**
  String get shiftOpenOfflineShift;

  /// where: Open shift screen > offline shift card button while still online
  ///
  /// In en, this message translates to:
  /// **'Switch to offline and open shift'**
  String get shiftSwitchOfflineAndOpen;

  /// where: Open shift screen > float field label
  ///
  /// In en, this message translates to:
  /// **'Opening float ({currency})'**
  String shiftOpeningFloat(String currency);

  /// where: Open shift screen > main button
  ///
  /// In en, this message translates to:
  /// **'Open session'**
  String get shiftOpenSession;

  /// where: Open shift screen > occupied-till dialog title (own shift, not loaded)
  ///
  /// In en, this message translates to:
  /// **'Your shift'**
  String get shiftYourShift;

  /// where: Open shift screen > occupied-till dialog; since = shiftSince text or empty
  ///
  /// In en, this message translates to:
  /// **'You have a shift open on {till}{since}, but we could not load it just now. Refresh and try again.'**
  String shiftOwnShiftNotLoaded(String till, String since);

  /// where: Open shift screen > dialog button
  ///
  /// In en, this message translates to:
  /// **'Got it'**
  String get shiftGotIt;

  /// where: Open shift screen > occupied-till dialog title
  ///
  /// In en, this message translates to:
  /// **'Till in use'**
  String get shiftTillInUse;

  /// where: Open shift screen > occupied-till dialog; since = shiftSince text or empty
  ///
  /// In en, this message translates to:
  /// **'{holder} has a shift open on {till}{since}. A shift only ends once the drawer is counted — that cashier can close it from their own sign-in, or an administrator can close it in the ERP.'**
  String shiftHeldByColleague(String holder, String till, String since);

  /// where: Open shift screen > own-shift dialog title
  ///
  /// In en, this message translates to:
  /// **'Your shift is still open'**
  String get shiftStillOpenTitle;

  /// where: Open shift screen > own-shift dialog text; since = shiftSince text or empty
  ///
  /// In en, this message translates to:
  /// **'You already have a shift open on {till}{since}. Carry on where you left off, or count the drawer and close it.'**
  String shiftStillOpenBody(String till, String since);

  /// where: Open shift screen > own-shift dialog hint
  ///
  /// In en, this message translates to:
  /// **'If you\'re not carrying on, ask a supervisor to close it for you.'**
  String get shiftAskSupervisorToClose;

  /// where: Open shift screen > dialog button
  ///
  /// In en, this message translates to:
  /// **'Close shift'**
  String get shiftCloseShift;

  /// where: Open shift screen > own-shift dialog button
  ///
  /// In en, this message translates to:
  /// **'Resume shift'**
  String get shiftResumeShift;

  /// where: Open shift screen > resume-failed dialog title
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t reopen your shift'**
  String get shiftResumeFailedTitle;

  /// where: Open shift screen > resume-failed dialog text
  ///
  /// In en, this message translates to:
  /// **'Your shift on {till} is still open, so nothing has been lost. Ask a supervisor for POS session access, or count the drawer and close the shift.'**
  String shiftResumeFailedBody(String till);

  /// where: Open shift screen > resume-failed dialog button
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get shiftNotNow;

  /// where: Open shift screen > toast after closing an orphaned shift
  ///
  /// In en, this message translates to:
  /// **'Shift closed. The till is free again.'**
  String get shiftClosedTillFree;

  /// where: Open shift screen > appended to the till name in the occupied-till dialogs (note the leading space); time = 09:14 or Aug 1, 09:14
  ///
  /// In en, this message translates to:
  /// **' since {time}'**
  String shiftSince(String time);

  /// where: Open shift screen > New till dialog field
  ///
  /// In en, this message translates to:
  /// **'Till name'**
  String get shiftTillName;

  /// where: Open shift screen > New till dialog button
  ///
  /// In en, this message translates to:
  /// **'Create'**
  String get shiftCreate;

  /// where: Open shift screen > toast after creating a till
  ///
  /// In en, this message translates to:
  /// **'Till created.'**
  String get shiftTillCreated;

  /// where: Open shift screen > cash-up dialog toast when no count was entered
  ///
  /// In en, this message translates to:
  /// **'Count the drawer and enter the cash total.'**
  String get shiftCountDrawerFirst;

  /// where: Open shift screen > cash-up dialog title
  ///
  /// In en, this message translates to:
  /// **'Close your shift'**
  String get shiftCloseYourShift;

  /// where: Open shift screen > cash-up dialog title after closing
  ///
  /// In en, this message translates to:
  /// **'Shift closed'**
  String get shiftClosed;

  /// where: Open shift screen > cash-up dialog text
  ///
  /// In en, this message translates to:
  /// **'Count the cash in the {till} drawer and enter the total. This is what the shift is settled against.'**
  String shiftCountCashIn(String till);

  /// where: Open shift screen > cash-up dialog field label
  ///
  /// In en, this message translates to:
  /// **'Counted cash ({currency})'**
  String shiftCountedCash(String currency);

  /// where: Open shift screen > cash-up result row
  ///
  /// In en, this message translates to:
  /// **'Expected'**
  String get shiftExpected;

  /// where: Open shift screen > cash-up result row
  ///
  /// In en, this message translates to:
  /// **'Counted'**
  String get shiftCounted;

  /// where: Open shift screen > cash-up result row
  ///
  /// In en, this message translates to:
  /// **'Variance'**
  String get shiftVariance;

  /// where: Open shift screen > cash-up result note
  ///
  /// In en, this message translates to:
  /// **'A supervisor reconciles the shift to post the variance. The till is free to use now.'**
  String get shiftSupervisorReconciles;

  /// where: Sign-in screen > toast while tapping the version line
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 more tap for Server setup.} other{{count} more taps for Server setup.}}'**
  String loginTapsLeft(int count);

  /// where: Sign-in screen > title, main button and keyboard Enter key on the password field
  ///
  /// In en, this message translates to:
  /// **'Sign in'**
  String get loginSignIn;

  /// where: Sign-in screen > on-screen keyboard Enter key
  ///
  /// In en, this message translates to:
  /// **'Enter'**
  String get loginEnter;

  /// where: Sign-in screen > waiter tiles heading
  ///
  /// In en, this message translates to:
  /// **'Waiters'**
  String get loginWaiters;

  /// where: Sign-in screen > waiter tiles hint
  ///
  /// In en, this message translates to:
  /// **'Tap your name, then enter your PIN or password.'**
  String get loginTapYourName;

  /// where: Sign-in screen > waiter search field hint
  ///
  /// In en, this message translates to:
  /// **'Search waiters'**
  String get loginSearchWaiters;

  /// where: Sign-in screen > subtitle under Sign in
  ///
  /// In en, this message translates to:
  /// **'Open your till and start your shift.'**
  String get loginSubtitle;

  /// where: Sign-in screen > field label
  ///
  /// In en, this message translates to:
  /// **'Username'**
  String get loginUsername;

  /// where: Sign-in screen > field label
  ///
  /// In en, this message translates to:
  /// **'Password'**
  String get loginPassword;

  /// where: Sign-in screen > offline sign-in box title
  ///
  /// In en, this message translates to:
  /// **'No connection to the ERP'**
  String get loginNoConnection;

  /// where: Sign-in screen > offline sign-in box text
  ///
  /// In en, this message translates to:
  /// **'If you signed in on this till while it was online in the last 14 days, you can sign in offline and keep selling. Sales are kept on the till and sent once you sign in online again.'**
  String get loginOfflineHelp;

  /// where: Sign-in screen > offline sign-in button
  ///
  /// In en, this message translates to:
  /// **'Sign in offline'**
  String get loginSignInOffline;

  /// where: Sign-in screen > keyboard toggle
  ///
  /// In en, this message translates to:
  /// **'Hide keyboard'**
  String get loginHideKeyboard;

  /// where: Sign-in screen > keyboard toggle
  ///
  /// In en, this message translates to:
  /// **'Show keyboard'**
  String get loginShowKeyboard;

  /// where: Sign-in screen > link shown when the ERP cannot be reached
  ///
  /// In en, this message translates to:
  /// **'Server setup'**
  String get loginServerSetup;

  /// where: Sign-in screen > wide-screen side panel headline
  ///
  /// In en, this message translates to:
  /// **'A fast, dependable till for every counter.'**
  String get loginAsideHeadline;

  /// where: Sign-in screen > side panel feature list
  ///
  /// In en, this message translates to:
  /// **'Fast, scanner-first checkout'**
  String get loginAsideTick1;

  /// where: Sign-in screen > side panel feature list
  ///
  /// In en, this message translates to:
  /// **'Multi-tender: cash, card, mobile money, cheque & split'**
  String get loginAsideTick2;

  /// where: Sign-in screen > side panel feature list
  ///
  /// In en, this message translates to:
  /// **'Server-authoritative pricing, VAT & totals'**
  String get loginAsideTick3;

  /// where: Sign-in screen > side panel feature list
  ///
  /// In en, this message translates to:
  /// **'Reliable sales that ride out brief network blips'**
  String get loginAsideTick4;

  /// where: Sign-in screen > side panel feature list
  ///
  /// In en, this message translates to:
  /// **'Built-in X-read, close, and Z-read reconcile'**
  String get loginAsideTick5;

  /// where: Manager approval dialog > error when a field is empty
  ///
  /// In en, this message translates to:
  /// **'Enter the manager username and password.'**
  String get approvalEnterCredentials;

  /// where: Manager approval dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Manager username'**
  String get approvalManagerUsername;

  /// where: Manager approval dialog > field label
  ///
  /// In en, this message translates to:
  /// **'Manager password'**
  String get approvalManagerPassword;

  /// where: Manager approval dialog > note under the fields
  ///
  /// In en, this message translates to:
  /// **'You stay signed in — this only checks the manager’s authority for this one action.'**
  String get approvalStaySignedIn;

  /// where: Manager approval dialog > main button
  ///
  /// In en, this message translates to:
  /// **'Approve'**
  String get approvalApprove;

  /// where: Offline sales sheet > toast after Sync now
  ///
  /// In en, this message translates to:
  /// **'All offline sales are on the server.'**
  String get syncAllOnServer;

  /// where: Offline sales sheet > toast after Sync now
  ///
  /// In en, this message translates to:
  /// **'{count} still waiting — the till keeps trying.'**
  String syncStillWaiting(int count);

  /// where: Offline sales sheet > toast after Check the connection
  ///
  /// In en, this message translates to:
  /// **'The server answers.'**
  String get syncServerAnswers;

  /// where: Offline sales sheet > toast after Check the connection
  ///
  /// In en, this message translates to:
  /// **'Still no answer from the server.'**
  String get syncStillNoAnswer;

  /// where: Offline sales sheet > title
  ///
  /// In en, this message translates to:
  /// **'Offline sales'**
  String get syncTitle;

  /// where: Offline sales sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Till is'**
  String get syncTillIs;

  /// where: Offline sales sheet > Till is row value
  ///
  /// In en, this message translates to:
  /// **'OFFLINE since {when} (switched by a manager)'**
  String syncOfflineSinceManual(String when);

  /// where: Offline sales sheet > Till is row value
  ///
  /// In en, this message translates to:
  /// **'OFFLINE since {when} (no connection)'**
  String syncOfflineSinceNoConnection(String when);

  /// where: Offline sales sheet > Till is row value
  ///
  /// In en, this message translates to:
  /// **'Online'**
  String get syncOnline;

  /// where: Offline sales sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Waiting to sync'**
  String get syncWaitingToSync;

  /// where: Offline sales sheet > row label (value is a date/time)
  ///
  /// In en, this message translates to:
  /// **'Offline selling stops'**
  String get syncSellingStops;

  /// where: Offline sales sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Last sync'**
  String get syncLastSync;

  /// where: Offline sales sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Last problem'**
  String get syncLastProblem;

  /// where: Offline sales sheet > row label (value is a date/time)
  ///
  /// In en, this message translates to:
  /// **'Prices as of'**
  String get syncPricesAsOf;

  /// where: Offline sales sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Offline selling'**
  String get syncOfflineSelling;

  /// where: Offline sales sheet > Offline selling row value
  ///
  /// In en, this message translates to:
  /// **'Allowed on this till'**
  String get syncAllowedOnTill;

  /// where: Offline sales sheet > Offline selling row value
  ///
  /// In en, this message translates to:
  /// **'Not allowed on this till'**
  String get syncNotAllowedOnTill;

  /// where: Offline sales sheet > row label (value is the encryption name)
  ///
  /// In en, this message translates to:
  /// **'Sales stored with'**
  String get syncStoredWith;

  /// where: Offline sales sheet > row label
  ///
  /// In en, this message translates to:
  /// **'Stored sales'**
  String get syncStoredSales;

  /// where: Offline sales sheet > Stored sales row value
  ///
  /// In en, this message translates to:
  /// **'Cannot be opened on this device (another Windows user, or the device key changed). Nothing is written over them.'**
  String get syncCannotOpen;

  /// where: Offline sales sheet > section label
  ///
  /// In en, this message translates to:
  /// **'Held for a manager'**
  String get syncHeldForManager;

  /// where: Offline sales sheet > held sales explanation
  ///
  /// In en, this message translates to:
  /// **'The server did not post these. They are on the manager’s offline review list; nothing more to do on the till.'**
  String get syncHeldExplain;

  /// where: Offline sales sheet > tooltip on a held sale
  ///
  /// In en, this message translates to:
  /// **'Dismiss'**
  String get syncDismiss;

  /// where: Offline sales sheet > button
  ///
  /// In en, this message translates to:
  /// **'Check the connection'**
  String get syncCheckConnection;

  /// where: Offline sales sheet > button
  ///
  /// In en, this message translates to:
  /// **'Back online now'**
  String get syncBackOnlineNow;

  /// where: Offline sales sheet > button
  ///
  /// In en, this message translates to:
  /// **'Go offline'**
  String get syncGoOffline;

  /// where: Offline sales sheet > button while busy
  ///
  /// In en, this message translates to:
  /// **'Refreshing prices…'**
  String get syncRefreshingPrices;

  /// where: Offline sales sheet > button
  ///
  /// In en, this message translates to:
  /// **'Refresh prices'**
  String get syncRefreshPrices;

  /// where: Offline sales sheet > button while busy
  ///
  /// In en, this message translates to:
  /// **'Syncing…'**
  String get syncSyncing;

  /// where: Offline sales sheet > button
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get syncSyncNow;

  /// where: Offline strip / switch > manager approval detail when switching offline
  ///
  /// In en, this message translates to:
  /// **'The server is answering. Till {till} will sell offline until it answers quickly again.'**
  String offlineSwitchDetail(String till);

  /// where: Offline strip / switch > toast
  ///
  /// In en, this message translates to:
  /// **'Not switched — the till stays online.'**
  String get offlineNotSwitched;

  /// where: Offline strip / switch > toast after switching offline
  ///
  /// In en, this message translates to:
  /// **'Offline. Sales are kept on this till and sent when the server is back.'**
  String get offlineSwitched;

  /// where: Offline strip / switch > toast; "POS › Tills" is the ERP web menu path (kept in English)
  ///
  /// In en, this message translates to:
  /// **'This till is not allowed to sell offline. An administrator can allow it under POS › Tills.'**
  String get offlineTillNotAllowed;

  /// where: Offline strip / switch > button on the strip
  ///
  /// In en, this message translates to:
  /// **'Details'**
  String get offlineDetails;

  /// where: Offline strip / switch > offline banner first line
  ///
  /// In en, this message translates to:
  /// **'OFFLINE — sales are kept on this till until the server is back'**
  String get offlineBanner;

  /// where: Offline strip / switch > offline banner second line; time = HH:mm
  ///
  /// In en, this message translates to:
  /// **'{count} waiting to sync · prices as of {time} · cash, mobile money or card only — no discounts or refunds'**
  String offlineBannerDetail(int count, String time);

  /// where: Offline strip / switch > offline banner warning; time = HH:mm
  ///
  /// In en, this message translates to:
  /// **'Offline selling stops at {time} unless the till reaches the server.'**
  String offlineSellingStopsAt(String time);

  /// where: Offline strip / switch > offline banner line
  ///
  /// In en, this message translates to:
  /// **'Signed in offline: sales are sent after the next online sign-in.'**
  String get offlineSignedInOffline;

  /// where: Offline strip / switch > offline banner line; time = HH:mm
  ///
  /// In en, this message translates to:
  /// **'The server is back. Finish this sale, then sign in online so the offline sales can be sent (by {time} at the latest).'**
  String offlineServerBackSignIn(String time);

  /// where: Offline strip / switch > offline banner line; time = HH:mm
  ///
  /// In en, this message translates to:
  /// **'The server is back. Finish this sale — the till returns online after it (by {time} at the latest).'**
  String offlineServerBackReturn(String time);

  /// where: Offline strip / switch > offline banner button
  ///
  /// In en, this message translates to:
  /// **'Sign in online'**
  String get offlineSignInOnline;

  /// where: Offline strip / switch > no-connection strip title
  ///
  /// In en, this message translates to:
  /// **'No connection to the ERP.'**
  String get offlineNoConnection;

  /// where: Offline strip / switch > no-connection strip text
  ///
  /// In en, this message translates to:
  /// **'Switch to offline to keep selling? Sales are kept on this till and sent when the connection is back.'**
  String get offlineSwitchPrompt;

  /// where: Offline strip / switch > no-connection strip text
  ///
  /// In en, this message translates to:
  /// **'This till is not set up to sell offline. Wait for the connection, or ask an administrator to allow offline selling for it.'**
  String get offlineTillNotSetUp;

  /// where: Offline strip / switch > no-connection strip button
  ///
  /// In en, this message translates to:
  /// **'Switch to offline'**
  String get offlineSwitchToOffline;

  /// where: Offline strip / switch > sync strip message
  ///
  /// In en, this message translates to:
  /// **'Offline sales on this device cannot be opened. Ask your supervisor.'**
  String get offlineCannotOpen;

  /// where: Offline strip / switch > sync strip message
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Sending 1 offline sale…} other{Sending {count} offline sales…}}'**
  String offlineSending(int count);

  /// where: Offline strip / switch > sync strip message
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 offline sale waiting to sync} other{{count} offline sales waiting to sync}}'**
  String offlineWaiting(int count);

  /// where: Offline strip / switch > sync strip message with the last sync problem
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 offline sale waiting to sync — {error}} other{{count} offline sales waiting to sync — {error}}}'**
  String offlineWaitingError(int count, String error);

  /// where: Offline strip / switch > sync strip message
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 offline sale was held for a manager to review} other{{count} offline sales were held for a manager to review}}'**
  String offlineHeld(int count);

  /// where: Receipt screen > title
  ///
  /// In en, this message translates to:
  /// **'Sale reversed'**
  String get receiptViewSaleReversed;

  /// where: Receipt screen > title
  ///
  /// In en, this message translates to:
  /// **'Sale recorded offline'**
  String get receiptViewRecordedOffline;

  /// Title of a receipt opened again after the sale
  ///
  /// In en, this message translates to:
  /// **'Receipt'**
  String get receiptViewReceipt;

  /// where: Receipt screen > title
  ///
  /// In en, this message translates to:
  /// **'Sale complete'**
  String get receiptViewSaleComplete;

  /// where: Receipt screen > gift toggle button
  ///
  /// In en, this message translates to:
  /// **'Show prices'**
  String get receiptViewShowPrices;

  /// where: Receipt screen > gift toggle button
  ///
  /// In en, this message translates to:
  /// **'Gift receipt'**
  String get receiptViewGiftReceipt;

  /// where: Receipt screen > button
  ///
  /// In en, this message translates to:
  /// **'Refund / reverse'**
  String get receiptViewRefundReverse;

  /// where: Receipt screen > returns stamp; amount = formatted money
  ///
  /// In en, this message translates to:
  /// **'Returned: {amount}'**
  String receiptViewReturned(String amount);

  /// where: Receipt screen > returns stamp
  ///
  /// In en, this message translates to:
  /// **'Items on this sale were returned'**
  String get receiptViewItemsReturned;

  /// where: Receipt screen > tooltip on a return row
  ///
  /// In en, this message translates to:
  /// **'Reprint slip'**
  String get receiptViewReprintSlip;

  /// where: Receipt screen / Return items > toast when no printer is set
  ///
  /// In en, this message translates to:
  /// **'No receipt printer set — configure one in Setup.'**
  String get receiptViewNoPrinter;

  /// where: Receipt screen > toast
  ///
  /// In en, this message translates to:
  /// **'Printed.'**
  String get receiptViewPrinted;

  /// where: Receipt screen > toast
  ///
  /// In en, this message translates to:
  /// **'Could not print the receipt.'**
  String get receiptViewCouldNotPrint;

  /// where: Receipt screen > reverse dialog title
  ///
  /// In en, this message translates to:
  /// **'Reverse this sale?'**
  String get receiptViewReverseTitle;

  /// where: Receipt screen > reverse dialog text
  ///
  /// In en, this message translates to:
  /// **'This voids the whole sale and reverses revenue, VAT, cash and stock. Allowed while the session is open, and it needs a manager.'**
  String get receiptViewReverseBody;

  /// where: Receipt screen / Return items > reason field label
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get receiptViewReason;

  /// where: Receipt screen > manager approval detail for a reversal
  ///
  /// In en, this message translates to:
  /// **'Receipt {number} — {amount}'**
  String receiptViewReverseDetail(String number, String amount);

  /// where: Receipt screen > toast
  ///
  /// In en, this message translates to:
  /// **'Not approved — the sale stands.'**
  String get receiptViewNotApproved;

  /// where: Receipt screen > toast
  ///
  /// In en, this message translates to:
  /// **'Sale reversed.'**
  String get receiptViewReversedToast;

  /// where: Receipt screen > toast
  ///
  /// In en, this message translates to:
  /// **'Sale reversed — approved by {name}.'**
  String receiptViewReversedBy(String name);

  /// where: Return items dialog > title; also the Receipt screen button
  ///
  /// In en, this message translates to:
  /// **'Return items'**
  String get returnItemsTitle;

  /// where: Return items dialog > title when done
  ///
  /// In en, this message translates to:
  /// **'Items returned'**
  String get returnItemsReturned;

  /// where: Return items dialog > toast
  ///
  /// In en, this message translates to:
  /// **'Refund slip printed.'**
  String get returnSlipPrinted;

  /// where: Return items dialog > toast
  ///
  /// In en, this message translates to:
  /// **'Could not print the refund slip.'**
  String get returnCouldNotPrintSlip;

  /// where: Return items dialog > error when nothing is ticked
  ///
  /// In en, this message translates to:
  /// **'Tick the items coming back and enter how many of each.'**
  String get returnTickItems;

  /// where: Return items dialog > error
  ///
  /// In en, this message translates to:
  /// **'Enter the reason for the return.'**
  String get returnEnterReason;

  /// where: Return items dialog > error
  ///
  /// In en, this message translates to:
  /// **'Keep the reason under 255 characters.'**
  String get returnReasonTooLong;

  /// where: Return items dialog > manager approval detail
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Receipt {number} — return 1 item, about {amount} in cash} other{Receipt {number} — return {count} items, about {amount} in cash}}'**
  String returnApprovalDetail(int count, String number, String amount);

  /// where: Return items dialog > toast
  ///
  /// In en, this message translates to:
  /// **'Not approved — nothing was returned.'**
  String get returnNotApproved;

  /// where: Return items dialog > supervisor confirm title
  ///
  /// In en, this message translates to:
  /// **'Return these items?'**
  String get returnConfirmTitle;

  /// where: Return items dialog > supervisor confirm text
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Return 1 item and give about {amount} back in cash from the drawer.} other{Return {count} items and give about {amount} back in cash from the drawer.}}'**
  String returnConfirmBody(int count, String amount);

  /// where: Return items dialog > main button
  ///
  /// In en, this message translates to:
  /// **'Return & refund'**
  String get returnAndRefund;

  /// where: Return items dialog > subtitle
  ///
  /// In en, this message translates to:
  /// **'Receipt {number}'**
  String returnReceiptNo(String number);

  /// where: Return items dialog > message
  ///
  /// In en, this message translates to:
  /// **'Items on this sale cannot be returned at the till.'**
  String get returnCannotReturn;

  /// where: Return items dialog > note
  ///
  /// In en, this message translates to:
  /// **'Already returned from this sale: {amount}'**
  String returnAlreadyReturned(String amount);

  /// where: Return items dialog > instruction
  ///
  /// In en, this message translates to:
  /// **'Tick the items coming back and how many of each.'**
  String get returnTickHowMany;

  /// where: Return items dialog > reason field hint
  ///
  /// In en, this message translates to:
  /// **'e.g. damaged bottle'**
  String get returnReasonHint;

  /// where: Return items dialog > estimate box label
  ///
  /// In en, this message translates to:
  /// **'Estimated cash refund'**
  String get returnEstimatedRefund;

  /// where: Return items dialog > estimate box note
  ///
  /// In en, this message translates to:
  /// **'An estimate. The ERP works out the exact amount, and that is what you give back.'**
  String get returnEstimateNote;

  /// where: Return items dialog > line quantities
  ///
  /// In en, this message translates to:
  /// **'Sold {sold} · returned {returned} · left {left}'**
  String returnLineStats(String sold, String returned, String left);

  /// where: Return items dialog > line quantities with a unit name
  ///
  /// In en, this message translates to:
  /// **'Sold {sold} {unit} · returned {returned} · left {left}'**
  String returnLineStatsUnit(
    String sold,
    String unit,
    String returned,
    String left,
  );

  /// where: Return items dialog > line status
  ///
  /// In en, this message translates to:
  /// **'Fully returned'**
  String get returnFullyReturned;

  /// where: Return items dialog > label before the quantity stepper
  ///
  /// In en, this message translates to:
  /// **'Return'**
  String get returnReturnLabel;

  /// where: Return items dialog > stepper tooltip
  ///
  /// In en, this message translates to:
  /// **'One less'**
  String get returnOneLess;

  /// where: Return items dialog > stepper tooltip
  ///
  /// In en, this message translates to:
  /// **'One more'**
  String get returnOneMore;

  /// where: Return items dialog > switch on a ticked line whose goods came back damaged
  ///
  /// In en, this message translates to:
  /// **'Damaged'**
  String get returnDamaged;

  /// where: Return items dialog > message when the branch cannot take damaged goods
  ///
  /// In en, this message translates to:
  /// **'This branch has no quarantine location for damaged goods. Ask an administrator to add one, or return the item as normal.'**
  String get returnDamagedNoPlace;

  /// where: Return items dialog > button: swap the ticked items for the items in the basket
  ///
  /// In en, this message translates to:
  /// **'Exchange for the basket'**
  String get returnExchange;

  /// where: Return items dialog > Exchange > message when the basket is empty
  ///
  /// In en, this message translates to:
  /// **'Put the new items in the basket first. Then open this receipt again and tap Exchange.'**
  String get returnExchangeEmptyBasket;

  /// where: Return items dialog > Exchange > message
  ///
  /// In en, this message translates to:
  /// **'An item in the basket has no price yet. Fix its price first, then try the exchange again.'**
  String get returnExchangeNoPrice;

  /// where: Return items dialog > Exchange > message
  ///
  /// In en, this message translates to:
  /// **'The basket must be in the same currency as the receipt.'**
  String get returnExchangeCurrency;

  /// where: Return items dialog > Exchange > pay dialog title
  ///
  /// In en, this message translates to:
  /// **'Exchange'**
  String get returnExchangeTitle;

  /// where: Return items dialog > Exchange > pay dialog row
  ///
  /// In en, this message translates to:
  /// **'Items coming back'**
  String get returnExchangeBack;

  /// where: Return items dialog > Exchange > pay dialog and done panel row
  ///
  /// In en, this message translates to:
  /// **'New items'**
  String get returnExchangeNew;

  /// where: Return items dialog > Exchange > pay dialog: the new items cost more
  ///
  /// In en, this message translates to:
  /// **'Customer pays'**
  String get returnExchangePays;

  /// where: Return items dialog > Exchange > pay dialog: the new items cost less
  ///
  /// In en, this message translates to:
  /// **'Customer receives'**
  String get returnExchangeReceives;

  /// where: Return items dialog > Exchange > pay dialog and done panel
  ///
  /// In en, this message translates to:
  /// **'Even exchange. No money changes hands.'**
  String get returnExchangeEven;

  /// where: Return items dialog > Exchange > pay dialog field
  ///
  /// In en, this message translates to:
  /// **'Cash received'**
  String get returnExchangeCashReceived;

  /// where: Return items dialog > Exchange > pay dialog error
  ///
  /// In en, this message translates to:
  /// **'The cash received is less than what the customer must pay.'**
  String get returnExchangeShort;

  /// where: Return items dialog > Exchange > pay dialog note
  ///
  /// In en, this message translates to:
  /// **'These amounts are estimates. ERP works out the exact amounts when you confirm.'**
  String get returnExchangeEstimate;

  /// where: Return items dialog > Exchange > pay dialog button
  ///
  /// In en, this message translates to:
  /// **'Confirm exchange'**
  String get returnExchangeConfirm;

  /// where: Return items dialog > Exchange > dialog title when done
  ///
  /// In en, this message translates to:
  /// **'Exchange complete'**
  String get returnExchangeDone;

  /// where: Return items dialog > Exchange > done panel
  ///
  /// In en, this message translates to:
  /// **'Customer paid the difference'**
  String get returnExchangePaid;

  /// where: Return items dialog > Exchange > done panel button: opens the new receipt
  ///
  /// In en, this message translates to:
  /// **'New receipt'**
  String get returnExchangeReceipt;

  /// where: Return items dialog > Exchange > panel when the outcome is unknown
  ///
  /// In en, this message translates to:
  /// **'ERP did not answer, so we do not know if the exchange was saved. Do not hand over any cash, and do not sell the basket again.\n\nPress Retry: the same request is sent again, and ERP will not save it twice.'**
  String get returnExchangePending;

  /// where: Return items dialog > Exchange > manager approval detail
  ///
  /// In en, this message translates to:
  /// **'Receipt {number}: exchange items worth about {amount} for new items of {total}'**
  String returnExchangeApproval(String number, String amount, String total);

  /// where: Return items dialog > unknown-outcome message (names the Retry button)
  ///
  /// In en, this message translates to:
  /// **'The ERP did not answer, so we can\'t tell whether the refund went through. Do not hand over any cash yet.\n\nPress Retry: the same request is sent again, and the ERP will not refund it twice.'**
  String get returnPendingBody;

  /// where: Return items dialog > done panel, above the amount
  ///
  /// In en, this message translates to:
  /// **'Give the customer'**
  String get returnGiveCustomer;

  /// where: Return items dialog > done panel, below the amount
  ///
  /// In en, this message translates to:
  /// **'in cash from the drawer'**
  String get returnInCashFromDrawer;

  /// where: Return items dialog > done panel
  ///
  /// In en, this message translates to:
  /// **'Refund {number}'**
  String returnRefundNo(String number);

  /// where: Return items dialog > done panel
  ///
  /// In en, this message translates to:
  /// **'Refund {number} · approved by {name}'**
  String returnRefundNoApproved(String number, String name);

  /// where: Return items dialog > done panel button
  ///
  /// In en, this message translates to:
  /// **'Print slip'**
  String get returnPrintSlip;

  /// No description provided for @serialTitle.
  ///
  /// In en, this message translates to:
  /// **'IMEI / serial number'**
  String get serialTitle;

  /// No description provided for @serialTag.
  ///
  /// In en, this message translates to:
  /// **'IMEI {done}/{needed}'**
  String serialTag(int done, int needed);

  /// No description provided for @serialPrompt.
  ///
  /// In en, this message translates to:
  /// **'Scan or type the number of each {name}. {done} of {needed} entered.'**
  String serialPrompt(String name, int done, int needed);

  /// No description provided for @serialAdd.
  ///
  /// In en, this message translates to:
  /// **'Add number'**
  String get serialAdd;

  /// No description provided for @serialRemove.
  ///
  /// In en, this message translates to:
  /// **'Remove {number}'**
  String serialRemove(String number);

  /// No description provided for @serialMissing.
  ///
  /// In en, this message translates to:
  /// **'Enter the IMEI / serial number of each {name} before payment.'**
  String serialMissing(String name);

  /// No description provided for @serialNotInStock.
  ///
  /// In en, this message translates to:
  /// **'{number} is not in stock. It has already been sold or taken out.'**
  String serialNotInStock(String number);

  /// No description provided for @serialAlreadyInBasket.
  ///
  /// In en, this message translates to:
  /// **'{number} is already in this sale.'**
  String serialAlreadyInBasket(String number);

  /// No description provided for @serialTooLong.
  ///
  /// In en, this message translates to:
  /// **'That number is too long.'**
  String get serialTooLong;

  /// No description provided for @serialEnough.
  ///
  /// In en, this message translates to:
  /// **'All {needed} numbers are entered. Remove one to change it.'**
  String serialEnough(int needed);

  /// No description provided for @serialNoAmount.
  ///
  /// In en, this message translates to:
  /// **'{name} is sold by IMEI / serial number, not by amount.'**
  String serialNoAmount(String name);

  /// No description provided for @serialWholeOnly.
  ///
  /// In en, this message translates to:
  /// **'{name} is sold by IMEI / serial number, so the quantity must be a whole number.'**
  String serialWholeOnly(String name);

  /// No description provided for @serialNotOffline.
  ///
  /// In en, this message translates to:
  /// **'{name} needs its IMEI / serial number checked, so it cannot be sold offline.'**
  String serialNotOffline(String name);

  /// No description provided for @serialReturnTick.
  ///
  /// In en, this message translates to:
  /// **'Tick each unit that came back.'**
  String get serialReturnTick;

  /// No description provided for @prtSerial.
  ///
  /// In en, this message translates to:
  /// **'IMEI/SN'**
  String get prtSerial;

  /// No description provided for @prtWarrantyUntil.
  ///
  /// In en, this message translates to:
  /// **'Warranty until'**
  String get prtWarrantyUntil;

  /// No description provided for @batchTitle.
  ///
  /// In en, this message translates to:
  /// **'Batch'**
  String get batchTitle;

  /// No description provided for @batchNumber.
  ///
  /// In en, this message translates to:
  /// **'Batch {number}'**
  String batchNumber(String number);

  /// No description provided for @batchExpires.
  ///
  /// In en, this message translates to:
  /// **'Expires {date}'**
  String batchExpires(String date);

  /// No description provided for @batchNone.
  ///
  /// In en, this message translates to:
  /// **'No batch'**
  String get batchNone;

  /// No description provided for @batchExpired.
  ///
  /// In en, this message translates to:
  /// **'Expired'**
  String get batchExpired;

  /// No description provided for @batchExpiresSoon.
  ///
  /// In en, this message translates to:
  /// **'Expires soon'**
  String get batchExpiresSoon;

  /// No description provided for @batchNotEnough.
  ///
  /// In en, this message translates to:
  /// **'Not enough'**
  String get batchNotEnough;

  /// No description provided for @batchAutomatic.
  ///
  /// In en, this message translates to:
  /// **'Automatic'**
  String get batchAutomatic;

  /// No description provided for @batchAutomaticHint.
  ///
  /// In en, this message translates to:
  /// **'Earliest expiry first'**
  String get batchAutomaticHint;

  /// No description provided for @payApproveExpired.
  ///
  /// In en, this message translates to:
  /// **'Get manager approval to sell expired stock'**
  String get payApproveExpired;

  /// No description provided for @stepUpExpiredTitle.
  ///
  /// In en, this message translates to:
  /// **'Manager approval — expired stock'**
  String get stepUpExpiredTitle;

  /// No description provided for @stepUpExpiredPurpose.
  ///
  /// In en, this message translates to:
  /// **'Sell these items although their batch has expired.'**
  String get stepUpExpiredPurpose;

  /// No description provided for @prtBatch.
  ///
  /// In en, this message translates to:
  /// **'Batch'**
  String get prtBatch;

  /// No description provided for @prtExpiry.
  ///
  /// In en, this message translates to:
  /// **'Exp'**
  String get prtExpiry;

  /// where: Setup & diagnostics, customer display. Section heading
  ///
  /// In en, this message translates to:
  /// **'Customer display'**
  String get displaySection;

  /// where: Setup & diagnostics, customer display. Checkbox
  ///
  /// In en, this message translates to:
  /// **'A customer display is connected to this till'**
  String get displayEnable;

  /// where: Setup & diagnostics, customer display. Dropdown label
  ///
  /// In en, this message translates to:
  /// **'Display type'**
  String get displayKind;

  /// where: Setup & diagnostics, customer display. Option
  ///
  /// In en, this message translates to:
  /// **'Numbers only (LED)'**
  String get displayKindNumbers;

  /// where: Setup & diagnostics, customer display. Option
  ///
  /// In en, this message translates to:
  /// **'Two lines of text'**
  String get displayKindText;

  /// where: Setup & diagnostics, customer display. Dropdown label, text displays
  ///
  /// In en, this message translates to:
  /// **'Command set'**
  String get displayCommands;

  /// where: Setup & diagnostics, customer display. Option; the other two are product names
  ///
  /// In en, this message translates to:
  /// **'Plain text'**
  String get displayCommandsPlain;

  /// where: Setup & diagnostics, customer display. Dropdown label
  ///
  /// In en, this message translates to:
  /// **'COM port'**
  String get displayPort;

  /// where: Setup & diagnostics, customer display. Option
  ///
  /// In en, this message translates to:
  /// **'— choose —'**
  String get displayPortNone;

  /// where: Setup & diagnostics, customer display. Hint
  ///
  /// In en, this message translates to:
  /// **'No COM ports found. Plug the display in, install its USB driver if it has one, then open this screen again.'**
  String get displayNoPorts;

  /// where: Setup & diagnostics, customer display. Dropdown label
  ///
  /// In en, this message translates to:
  /// **'Speed (baud)'**
  String get displayBaud;

  /// where: Setup & diagnostics, customer display. Checkbox, numbers display
  ///
  /// In en, this message translates to:
  /// **'Use the TOTAL and CHANGE lights'**
  String get displayLights;

  /// where: Setup & diagnostics, customer display. Field label, text displays
  ///
  /// In en, this message translates to:
  /// **'Text between sales'**
  String get displayIdleText;

  /// where: Setup & diagnostics, customer display. Field hint
  ///
  /// In en, this message translates to:
  /// **'Empty = the shop\'s name'**
  String get displayIdleHint;

  /// where: Setup & diagnostics, customer display. Button
  ///
  /// In en, this message translates to:
  /// **'Test display'**
  String get displayTest;

  /// where: Setup & diagnostics, customer display. Test result
  ///
  /// In en, this message translates to:
  /// **'Sent to {port}. The display should read 12345.67. If not, try another speed or port.'**
  String displayTestSentNumbers(String port);

  /// where: Setup & diagnostics, customer display. Test result
  ///
  /// In en, this message translates to:
  /// **'Sent to {port}. The display should show TEST and 12,345.67. If not, try another speed, port or command set.'**
  String displayTestSentText(String port);

  /// where: Setup & diagnostics, customer display. Test result
  ///
  /// In en, this message translates to:
  /// **'Could not reach the display on {port}. Check the cable and that no other program uses the port.'**
  String displayTestFailed(String port);

  /// where: Setup & diagnostics, customer display. Message
  ///
  /// In en, this message translates to:
  /// **'Choose the COM port of the customer display.'**
  String get displayChoosePort;

  /// ON THE DISPLAY: 20 characters at most, plain ASCII
  ///
  /// In en, this message translates to:
  /// **'WELCOME'**
  String get poleWelcome;

  /// ON THE DISPLAY: keep short, plain ASCII
  ///
  /// In en, this message translates to:
  /// **'TOTAL'**
  String get poleTotal;

  /// ON THE DISPLAY: keep short, plain ASCII
  ///
  /// In en, this message translates to:
  /// **'PAID'**
  String get polePaid;

  /// ON THE DISPLAY: keep short, plain ASCII
  ///
  /// In en, this message translates to:
  /// **'CHANGE'**
  String get poleChange;

  /// ON THE DISPLAY: 20 characters at most, plain ASCII
  ///
  /// In en, this message translates to:
  /// **'THANK YOU'**
  String get poleThanks;

  /// where: Restaurant: where an order is served (screen)
  ///
  /// In en, this message translates to:
  /// **'Delivery'**
  String get msgOrderDelivery;

  /// where: Payment type on screen: booking deposit put on a bill
  ///
  /// In en, this message translates to:
  /// **'Booking deposit'**
  String get enumLabelTenderDeposit;

  /// where: Shift report: kind of cash paid out
  ///
  /// In en, this message translates to:
  /// **'Tips paid to waiters'**
  String get enumLabelPayoutTips;

  /// where: Shift report: kind of cash paid out
  ///
  /// In en, this message translates to:
  /// **'Booking deposits given back'**
  String get enumLabelPayoutDepositRefund;

  /// where: Product tile badge / sold-out dialog button
  ///
  /// In en, this message translates to:
  /// **'Sold out'**
  String get soldOutBadge;

  /// where: Product tile badge
  ///
  /// In en, this message translates to:
  /// **'{n} left'**
  String soldOutLeftBadge(String n);

  /// where: Toast when a sold-out product is added
  ///
  /// In en, this message translates to:
  /// **'{name} is sold out.'**
  String soldOutRefused(String name);

  /// where: Toast when more is added than is left
  ///
  /// In en, this message translates to:
  /// **'Only {n} left of {name}.'**
  String soldOutOnlyLeft(String name, String n);

  /// where: Sold-out list > toast
  ///
  /// In en, this message translates to:
  /// **'{name} is available again.'**
  String soldOutBackOn(String name);

  /// where: Sold-out list > toast
  ///
  /// In en, this message translates to:
  /// **'{name} is marked sold out.'**
  String soldOutMarked(String name);

  /// where: Sold-out list > toast
  ///
  /// In en, this message translates to:
  /// **'{name}: {n} left to sell.'**
  String soldOutLimited(String name, String n);

  /// where: Sold-out list > title, and the button that opens it
  ///
  /// In en, this message translates to:
  /// **'Sold out today'**
  String get soldOutTitle;

  /// where: Cash menu > sold-out row
  ///
  /// In en, this message translates to:
  /// **'Mark what is finished, or how many are left'**
  String get soldOutMenuSubtitle;

  /// where: Sold-out list > search box
  ///
  /// In en, this message translates to:
  /// **'Find an item to mark'**
  String get soldOutFind;

  /// where: Sold-out list > empty
  ///
  /// In en, this message translates to:
  /// **'Nothing is sold out.'**
  String get soldOutNone;

  /// where: Sold-out list > row
  ///
  /// In en, this message translates to:
  /// **'Marked by {name}'**
  String soldOutMarkedBy(String name);

  /// where: Sold-out list > button
  ///
  /// In en, this message translates to:
  /// **'Available again'**
  String get soldOutAvailable;

  /// where: Sold-out list > note
  ///
  /// In en, this message translates to:
  /// **'The list is cleared by itself for the next business day.'**
  String get soldOutTodayOnly;

  /// where: Sold-out dialog > number field
  ///
  /// In en, this message translates to:
  /// **'How many are left?'**
  String get soldOutHowManyLeft;

  /// where: Sold-out dialog > button
  ///
  /// In en, this message translates to:
  /// **'Sell only this many'**
  String get soldOutSetLeft;

  /// where: Toast/dialog: a tip or deposit whose answer was lost
  ///
  /// In en, this message translates to:
  /// **'{msg} It may already be recorded.'**
  String moneyMaybeRecorded(String msg);

  /// where: Toast after sending an unanswered entry again
  ///
  /// In en, this message translates to:
  /// **'It is recorded now.'**
  String get moneyNowRecorded;

  /// where: Money dialog: no answer from the server
  ///
  /// In en, this message translates to:
  /// **'No answer from the server. It may already be recorded. Try again: it is never recorded twice.'**
  String get moneyNoAnswer;

  /// where: Dialog: an entry with no answer yet
  ///
  /// In en, this message translates to:
  /// **'Finish this first'**
  String get moneyUnfinishedTitle;

  /// where: Dialog: an entry with no answer yet
  ///
  /// In en, this message translates to:
  /// **'The server never answered, so this may or may not be recorded. Send it again: it is never recorded twice.'**
  String get moneyUnfinishedBody;

  /// where: Dialog: an entry with no answer yet > button
  ///
  /// In en, this message translates to:
  /// **'Remove it'**
  String get moneyRemoveEntry;

  /// where: Dialog: an entry with no answer yet > button
  ///
  /// In en, this message translates to:
  /// **'Later'**
  String get moneyLater;

  /// where: Dialog: an entry with no answer yet > button
  ///
  /// In en, this message translates to:
  /// **'Send again'**
  String get moneySendAgain;

  /// where: Tip, deposit and rider money dialogs > payment type
  ///
  /// In en, this message translates to:
  /// **'Paid by'**
  String get moneyPaidBy;

  /// where: Toast after a tip/deposit slip could not print
  ///
  /// In en, this message translates to:
  /// **'It is recorded. No receipt printer is set up, so no slip was printed.'**
  String get moneySlipNoPrinter;

  /// where: Toast after a tip/deposit slip could not print
  ///
  /// In en, this message translates to:
  /// **'It is recorded, but the slip did not print: {error}'**
  String moneySlipNotPrinted(String error);

  /// where: Toast: mobile money without a reference
  ///
  /// In en, this message translates to:
  /// **'Enter the mobile money reference.'**
  String get moneyMobileRefNeeded;

  /// where: Money dialogs > field
  ///
  /// In en, this message translates to:
  /// **'Reference number'**
  String get moneyReference;

  /// where: Money dialogs > field
  ///
  /// In en, this message translates to:
  /// **'Reference number (optional)'**
  String get moneyReferenceOptional;

  /// where: Payment sheet and tip dialog
  ///
  /// In en, this message translates to:
  /// **'Tip'**
  String get tipTitle;

  /// where: Completed orders > button on a paid bill
  ///
  /// In en, this message translates to:
  /// **'Tip'**
  String get tipAdd;

  /// where: Tip dialog > note
  ///
  /// In en, this message translates to:
  /// **'The tip goes to the waiter. It is not part of the bill.'**
  String get tipHint;

  /// where: Tip dialog > button
  ///
  /// In en, this message translates to:
  /// **'No tip'**
  String get tipNone;

  /// where: Dialog: an unusually large tip
  ///
  /// In en, this message translates to:
  /// **'Is this tip right?'**
  String get tipCheckTitle;

  /// where: Dialog: an unusually large tip
  ///
  /// In en, this message translates to:
  /// **'The tip is {tip} on a bill of {total}.'**
  String tipCheckBody(String tip, String total);

  /// where: Dialog: an unusually large tip > button
  ///
  /// In en, this message translates to:
  /// **'Change it'**
  String get tipCheckChange;

  /// where: Dialog: an unusually large tip > button
  ///
  /// In en, this message translates to:
  /// **'Yes, it is right'**
  String get tipCheckYes;

  /// where: Toast: older server
  ///
  /// In en, this message translates to:
  /// **'This server does not record tips yet.'**
  String get tipNotOffered;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Tip of {amount} recorded for {name}.'**
  String tipRecorded(String amount, String name);

  /// where: Tip dialog > take a tip back
  ///
  /// In en, this message translates to:
  /// **'Remove tip'**
  String get tipVoidTitle;

  /// where: Tip dialog > button
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get tipVoid;

  /// where: Tip dialog > title
  ///
  /// In en, this message translates to:
  /// **'Tip for {order}'**
  String tipForOrder(String order);

  /// where: Tip dialog
  ///
  /// In en, this message translates to:
  /// **'Goes to {name}'**
  String tipGoesTo(String name);

  /// where: Cash menu and dialog > title
  ///
  /// In en, this message translates to:
  /// **'Pay waiter\'s tips'**
  String get tipPayTitle;

  /// where: Cash menu > row
  ///
  /// In en, this message translates to:
  /// **'Hand a waiter their tips from the drawer'**
  String get tipPaySubtitle;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'No tips are waiting to be paid.'**
  String get tipPayNone;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Only {amount} is waiting for this waiter.'**
  String tipPayTooMuch(String amount);

  /// where: Manager approval > what is approved
  ///
  /// In en, this message translates to:
  /// **'Pay tips of {amount} to {name}'**
  String tipPayDetail(String amount, String name);

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'{amount} in tips paid to {name}.'**
  String tipPaid(String amount, String name);

  /// where: Pay tips dialog > button
  ///
  /// In en, this message translates to:
  /// **'Pay out'**
  String get tipPayAction;

  /// where: Pay tips dialog > field
  ///
  /// In en, this message translates to:
  /// **'Waiter'**
  String get tipPayWho;

  /// where: Pay tips dialog > note
  ///
  /// In en, this message translates to:
  /// **'Cash from the drawer. A slip prints for the waiter to sign.'**
  String get tipPayHint;

  /// where: Booking status
  ///
  /// In en, this message translates to:
  /// **'Booked'**
  String get bookStatusBooked;

  /// where: Booking status
  ///
  /// In en, this message translates to:
  /// **'Arrived'**
  String get bookStatusSeated;

  /// where: Booking status
  ///
  /// In en, this message translates to:
  /// **'Did not come'**
  String get bookStatusNoShow;

  /// where: Booking status
  ///
  /// In en, this message translates to:
  /// **'Cancelled'**
  String get bookStatusCancelled;

  /// where: Table tile
  ///
  /// In en, this message translates to:
  /// **'Reserved'**
  String get bookReserved;

  /// where: Table tile
  ///
  /// In en, this message translates to:
  /// **'Reserved {time}'**
  String bookReservedAt(String time);

  /// where: Dialog: tapping a reserved table
  ///
  /// In en, this message translates to:
  /// **'{table} is reserved'**
  String bookReservedTitle(String table);

  /// where: Dialog: tapping a reserved table
  ///
  /// In en, this message translates to:
  /// **'For {name}, {people} people, at {time}.'**
  String bookReservedBody(String name, int people, String time);

  /// where: Dialog: tapping a reserved table > button
  ///
  /// In en, this message translates to:
  /// **'Seat others here'**
  String get bookSeatAnyway;

  /// where: Bookings on an older server
  ///
  /// In en, this message translates to:
  /// **'This server does not take bookings yet.'**
  String get bookNotOffered;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Booking for {name} saved.'**
  String bookSaved(String name);

  /// where: Seating a booking > title
  ///
  /// In en, this message translates to:
  /// **'Which table?'**
  String get bookWhichTable;

  /// where: Toast: cancelling a booking that holds a deposit
  ///
  /// In en, this message translates to:
  /// **'Give the deposit back first, then cancel.'**
  String get bookGiveBackFirst;

  /// where: Cancel booking > title
  ///
  /// In en, this message translates to:
  /// **'Cancel the booking for {name}?'**
  String bookCancelTitle(String name);

  /// where: Bookings > menu
  ///
  /// In en, this message translates to:
  /// **'Cancel booking'**
  String get bookCancel;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Booking cancelled.'**
  String get bookCancelled;

  /// where: Dialog
  ///
  /// In en, this message translates to:
  /// **'Did {name} not come?'**
  String bookNoShowTitle(String name);

  /// where: Dialog
  ///
  /// In en, this message translates to:
  /// **'The deposit stays here until it is given back or kept.'**
  String get bookNoShowDeposit;

  /// where: Bookings > menu
  ///
  /// In en, this message translates to:
  /// **'Did not come'**
  String get bookNoShow;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Marked as did not come.'**
  String get bookNoShowSaved;

  /// where: Toast: money without an open shift
  ///
  /// In en, this message translates to:
  /// **'Open a shift first.'**
  String get bookNeedsShift;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Deposit of {money} taken.'**
  String bookDepositTaken(String money);

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Deposit of {money} given back.'**
  String bookDepositGivenBack(String money);

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Deposit of {money} kept.'**
  String bookDepositKept(String money);

  /// where: Bookings > title and button
  ///
  /// In en, this message translates to:
  /// **'Bookings'**
  String get bookTitle;

  /// where: Bookings > tooltip
  ///
  /// In en, this message translates to:
  /// **'Day before'**
  String get bookDayBefore;

  /// where: Bookings > tooltip
  ///
  /// In en, this message translates to:
  /// **'Day after'**
  String get bookDayAfter;

  /// where: Bookings > date button
  ///
  /// In en, this message translates to:
  /// **'Today, {date}'**
  String bookToday(String date);

  /// where: Bookings > button and title
  ///
  /// In en, this message translates to:
  /// **'New booking'**
  String get bookNew;

  /// where: Bookings > title
  ///
  /// In en, this message translates to:
  /// **'Change booking'**
  String get bookEdit;

  /// where: Bookings > empty
  ///
  /// In en, this message translates to:
  /// **'No bookings on this day.'**
  String get bookNone;

  /// where: Bookings > menu and title
  ///
  /// In en, this message translates to:
  /// **'Take a deposit'**
  String get bookTakeDeposit;

  /// where: Bookings > menu and title
  ///
  /// In en, this message translates to:
  /// **'Give the deposit back'**
  String get bookGiveBack;

  /// where: Bookings > menu and title
  ///
  /// In en, this message translates to:
  /// **'Keep the deposit'**
  String get bookKeepDeposit;

  /// where: Booking row and order
  ///
  /// In en, this message translates to:
  /// **'Deposit held: {money}'**
  String bookDepositHeld(String money);

  /// where: Bookings > button: the guests came
  ///
  /// In en, this message translates to:
  /// **'They have arrived'**
  String get bookArrived;

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'Enter the guest\'s name.'**
  String get bookNameNeeded;

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'Enter how many people.'**
  String get bookPartyNeeded;

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'Guest name'**
  String get bookGuestName;

  /// where: Booking, delivery and rider forms
  ///
  /// In en, this message translates to:
  /// **'Phone'**
  String get bookPhone;

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'People'**
  String get bookPeople;

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'How long'**
  String get bookHowLong;

  /// where: Booking form > how long
  ///
  /// In en, this message translates to:
  /// **'{h} h'**
  String bookHours(String h);

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'Tables (leave empty to choose on arrival)'**
  String get bookTables;

  /// where: Booking form
  ///
  /// In en, this message translates to:
  /// **'Note'**
  String get bookNote;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Only {money} is held.'**
  String bookOnlyHeld(String money);

  /// where: Take deposit dialog
  ///
  /// In en, this message translates to:
  /// **'It comes off the bill when the guests arrive. A slip prints.'**
  String get bookTakeDepositHint;

  /// where: Give back dialog
  ///
  /// In en, this message translates to:
  /// **'Cash from the drawer. A manager approves it.'**
  String get bookGiveBackHint;

  /// where: Keep deposit dialog
  ///
  /// In en, this message translates to:
  /// **'The guests did not come. {money} becomes the restaurant\'s. A manager approves it.'**
  String bookKeepDepositHint(String money);

  /// where: Delivery status
  ///
  /// In en, this message translates to:
  /// **'Preparing'**
  String get dlvPreparing;

  /// where: Delivery status
  ///
  /// In en, this message translates to:
  /// **'Out for delivery'**
  String get dlvOut;

  /// where: Delivery status and button
  ///
  /// In en, this message translates to:
  /// **'Delivered'**
  String get dlvDelivered;

  /// where: Delivery status
  ///
  /// In en, this message translates to:
  /// **'Came back'**
  String get dlvReturned;

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Enter the customer\'s name.'**
  String get dlvNameNeeded;

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Enter a phone number.'**
  String get dlvPhoneNeeded;

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Enter where it goes.'**
  String get dlvAddressNeeded;

  /// where: Floor button and form title
  ///
  /// In en, this message translates to:
  /// **'New delivery'**
  String get dlvNew;

  /// where: Order menu and form title
  ///
  /// In en, this message translates to:
  /// **'Delivery details'**
  String get dlvChange;

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Customer name'**
  String get dlvCustomerName;

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Address or directions'**
  String get dlvAddress;

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Delivery fee ({currency})'**
  String dlvFee(String currency);

  /// where: Delivery form
  ///
  /// In en, this message translates to:
  /// **'Rider'**
  String get dlvRider;

  /// where: Delivery form > rider list
  ///
  /// In en, this message translates to:
  /// **'Choose later'**
  String get dlvRiderLater;

  /// where: Delivery form > button
  ///
  /// In en, this message translates to:
  /// **'Start order'**
  String get dlvStart;

  /// where: Send out > title
  ///
  /// In en, this message translates to:
  /// **'Which rider?'**
  String get dlvWhichRider;

  /// where: Send out > empty
  ///
  /// In en, this message translates to:
  /// **'No riders yet. Add them under Deliveries > Riders.'**
  String get dlvNoRiders;

  /// where: Deliveries on an older server
  ///
  /// In en, this message translates to:
  /// **'This server does not take delivery orders yet.'**
  String get dlvNotOffered;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'{order} is out for delivery.'**
  String dlvOutSaved(String order);

  /// where: Dialog
  ///
  /// In en, this message translates to:
  /// **'{order} came back?'**
  String dlvReturnedTitle(String order);

  /// where: Deliveries > menu and button
  ///
  /// In en, this message translates to:
  /// **'It came back'**
  String get dlvCameBack;

  /// where: Dialog
  ///
  /// In en, this message translates to:
  /// **'Say why, for example nobody was there.'**
  String get dlvReturnedHint;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'{order} came back. Void or cancel it if it will not be sold.'**
  String dlvReturnedSaved(String order);

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Delivery details saved.'**
  String get dlvSaved;

  /// where: Deliveries > title and button
  ///
  /// In en, this message translates to:
  /// **'Deliveries'**
  String get dlvTitle;

  /// where: Deliveries > button and title
  ///
  /// In en, this message translates to:
  /// **'Money from rider'**
  String get dlvMoneyFromRider;

  /// where: Deliveries > button and title
  ///
  /// In en, this message translates to:
  /// **'Riders'**
  String get dlvRiders;

  /// where: Deliveries > empty
  ///
  /// In en, this message translates to:
  /// **'No deliveries.'**
  String get dlvNone;

  /// where: Deliveries > menu
  ///
  /// In en, this message translates to:
  /// **'Open the order'**
  String get dlvOpenOrder;

  /// where: Deliveries > row
  ///
  /// In en, this message translates to:
  /// **'Cancelled'**
  String get dlvCancelled;

  /// where: Deliveries > row
  ///
  /// In en, this message translates to:
  /// **'Paid'**
  String get dlvPaid;

  /// where: Deliveries > button
  ///
  /// In en, this message translates to:
  /// **'Send out'**
  String get dlvSendOut;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'{order} is delivered.'**
  String dlvDeliveredSaved(String order);

  /// where: Tooltip: more actions
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get dlvMore;

  /// where: Riders > toast
  ///
  /// In en, this message translates to:
  /// **'Enter the rider\'s name.'**
  String get dlvRiderNameNeeded;

  /// where: Riders > field
  ///
  /// In en, this message translates to:
  /// **'Rider name'**
  String get dlvRiderName;

  /// where: Riders > button
  ///
  /// In en, this message translates to:
  /// **'Add rider'**
  String get dlvAddRider;

  /// where: Toast: walk-in customer not set
  ///
  /// In en, this message translates to:
  /// **'Choose the customer for cash sales first.'**
  String get dlvNoCustomer;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'No rider has money to bring.'**
  String get dlvNothingOwed;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'{money} received from {name}.'**
  String dlvMoneyTaken(String money, String name);

  /// where: Rider list > row
  ///
  /// In en, this message translates to:
  /// **'Orders: {n}'**
  String dlvOrders(int n);

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Tick the orders that are being paid.'**
  String get dlvPickOrders;

  /// where: Dialog title
  ///
  /// In en, this message translates to:
  /// **'Money from {name}'**
  String dlvMoneyFromRiderName(String name);

  /// where: Money from rider > total
  ///
  /// In en, this message translates to:
  /// **'To collect'**
  String get dlvToCollect;

  /// where: Order screen, under the total
  ///
  /// In en, this message translates to:
  /// **'Includes delivery fee {amount}'**
  String dlvFeeIncluded(String amount);

  /// where: Order screen, under the total
  ///
  /// In en, this message translates to:
  /// **'Includes service charge {percent}%'**
  String chargeIncluded(String percent);

  /// where: Order menu and dialog
  ///
  /// In en, this message translates to:
  /// **'Remove service charge'**
  String get chargeRemoveTitle;

  /// where: Dialog > button
  ///
  /// In en, this message translates to:
  /// **'Remove charge'**
  String get chargeRemove;

  /// where: Dialog
  ///
  /// In en, this message translates to:
  /// **'Why does this table not pay it?'**
  String get chargeRemoveHint;

  /// where: Order screen and toast
  ///
  /// In en, this message translates to:
  /// **'Service charge removed'**
  String get chargeRemoved;

  /// where: Order menu
  ///
  /// In en, this message translates to:
  /// **'Put service charge back'**
  String get chargeRestore;

  /// where: Toast
  ///
  /// In en, this message translates to:
  /// **'Service charge is back on the bill.'**
  String get chargeRestored;

  /// where: Voiding a sent item or cancelling an order
  ///
  /// In en, this message translates to:
  /// **'Was the food cooked?'**
  String get cookedTitle;

  /// where: Voiding a sent item or cancelling an order
  ///
  /// In en, this message translates to:
  /// **'Food or drinks already made are counted as wasted.'**
  String get cookedBody;

  /// where: Voiding a sent item > button
  ///
  /// In en, this message translates to:
  /// **'Yes, already made'**
  String get cookedYes;

  /// where: Voiding a sent item > button
  ///
  /// In en, this message translates to:
  /// **'No, not made'**
  String get cookedNo;

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'Service charge {percent}%'**
  String payServiceCharge(String percent);

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'Delivery fee'**
  String get payDeliveryFee;

  /// where: Payment sheet > switch
  ///
  /// In en, this message translates to:
  /// **'Use the booking deposit ({amount})'**
  String payUseDeposit(String amount);

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'Booking deposit'**
  String get payDepositUsed;

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'To pay now'**
  String get payLeftToPay;

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'Tip {amount}'**
  String payTipAmount(String amount);

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'Change to give, after the tip'**
  String get payChangeAfterTip;

  /// where: Payment sheet > row
  ///
  /// In en, this message translates to:
  /// **'Still to collect for the tip'**
  String get payCollectTip;

  /// where: Manager approval dialog > title
  ///
  /// In en, this message translates to:
  /// **'Manager approval — service charge'**
  String get stepUpServiceChargeTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Take the service charge off this order, or put it back.'**
  String get stepUpServiceChargePurpose;

  /// where: Manager approval dialog > title
  ///
  /// In en, this message translates to:
  /// **'Manager approval — waiter\'s tips'**
  String get stepUpTipPayoutTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Hand a waiter their tips from the drawer.'**
  String get stepUpTipPayoutPurpose;

  /// where: Manager approval dialog > title
  ///
  /// In en, this message translates to:
  /// **'Manager approval — give deposit back'**
  String get stepUpDepositRefundTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Give a booking deposit back in cash.'**
  String get stepUpDepositRefundPurpose;

  /// where: Manager approval dialog > title
  ///
  /// In en, this message translates to:
  /// **'Manager approval — keep deposit'**
  String get stepUpDepositKeepTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Keep the deposit of guests who did not come.'**
  String get stepUpDepositKeepPurpose;

  /// where: Manager approval dialog > title
  ///
  /// In en, this message translates to:
  /// **'Manager approval — remove an unknown entry'**
  String get stepUpAbandonMoneyTitle;

  /// where: Manager approval dialog > what is being approved
  ///
  /// In en, this message translates to:
  /// **'Stop asking about a tip, deposit or rider\'s money whose result is still unknown.'**
  String get stepUpAbandonMoneyPurpose;

  /// where: Printed kitchen slip
  ///
  /// In en, this message translates to:
  /// **'DELIVERY'**
  String get prtSlipDelivery;

  /// where: Printed bill
  ///
  /// In en, this message translates to:
  /// **'Delivery'**
  String get prtBillDelivery;

  /// where: Printed kitchen slip and bill
  ///
  /// In en, this message translates to:
  /// **'Phone'**
  String get prtDeliveryPhone;

  /// where: Printed kitchen slip and bill
  ///
  /// In en, this message translates to:
  /// **'Deliver to'**
  String get prtDeliveryAddress;

  /// where: Printed bill
  ///
  /// In en, this message translates to:
  /// **'Service charge {percent}%'**
  String prtBillServiceCharge(String percent);

  /// where: Printed bill
  ///
  /// In en, this message translates to:
  /// **'Delivery fee'**
  String get prtBillDeliveryFee;

  /// where: Printed bill
  ///
  /// In en, this message translates to:
  /// **'Deposit paid'**
  String get prtBillDeposit;

  /// where: Printed bill
  ///
  /// In en, this message translates to:
  /// **'TO PAY {currency}'**
  String prtBillToPay(String currency);

  /// where: Printed tip/deposit/rider slip
  ///
  /// In en, this message translates to:
  /// **'Shift'**
  String get prtMoneyShift;

  /// where: Printed tip/deposit/rider slip
  ///
  /// In en, this message translates to:
  /// **'Amount'**
  String get prtMoneyAmount;

  /// where: Printed slip > title
  ///
  /// In en, this message translates to:
  /// **'TIPS PAID'**
  String get prtTipPayout;

  /// where: Printed tip slip
  ///
  /// In en, this message translates to:
  /// **'Waiter'**
  String get prtTipWaiter;

  /// where: Printed tip slip
  ///
  /// In en, this message translates to:
  /// **'Waiter signature:'**
  String get prtTipSignature;

  /// where: Printed slip > title
  ///
  /// In en, this message translates to:
  /// **'BOOKING DEPOSIT'**
  String get prtDepositTaken;

  /// where: Printed slip > title
  ///
  /// In en, this message translates to:
  /// **'DEPOSIT GIVEN BACK'**
  String get prtDepositGivenBack;

  /// where: Printed deposit slip
  ///
  /// In en, this message translates to:
  /// **'Booking'**
  String get prtDepositBooking;

  /// where: Printed deposit slip
  ///
  /// In en, this message translates to:
  /// **'Guest'**
  String get prtDepositGuest;

  /// where: Printed deposit slip
  ///
  /// In en, this message translates to:
  /// **'Phone'**
  String get prtDepositPhone;

  /// where: Printed deposit slip: the day and time booked
  ///
  /// In en, this message translates to:
  /// **'For'**
  String get prtDepositFor;

  /// where: Printed deposit slip
  ///
  /// In en, this message translates to:
  /// **'Table'**
  String get prtDepositTable;

  /// where: Printed deposit and rider slip
  ///
  /// In en, this message translates to:
  /// **'Paid by'**
  String get prtDepositPaidBy;

  /// where: Printed deposit slip
  ///
  /// In en, this message translates to:
  /// **'Reference'**
  String get prtDepositReference;

  /// where: Printed deposit slip
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get prtDepositReason;

  /// where: Printed slip > title
  ///
  /// In en, this message translates to:
  /// **'MONEY FROM RIDER'**
  String get prtRiderMoney;

  /// where: Printed slips and bill
  ///
  /// In en, this message translates to:
  /// **'Rider'**
  String get prtRider;

  /// where: Printed rider slip
  ///
  /// In en, this message translates to:
  /// **'Rider signature:'**
  String get prtRiderSignature;

  /// where: Printed receipt > payment type
  ///
  /// In en, this message translates to:
  /// **'BOOKING DEPOSIT'**
  String get prtTenderDeposit;

  /// where: X-read and shift close > row
  ///
  /// In en, this message translates to:
  /// **'Waiters\' tips (not in sales)'**
  String get sessionTips;

  /// where: X-read and shift close > row
  ///
  /// In en, this message translates to:
  /// **'Tips in cash'**
  String get sessionTipsCash;

  /// where: X-read and shift close > row
  ///
  /// In en, this message translates to:
  /// **'Booking deposits in cash'**
  String get sessionDepositsCash;

  /// where: Printed X-read and Z-read
  ///
  /// In en, this message translates to:
  /// **'Tips (not in sales)'**
  String get prtTipsNotSales;

  /// where: Printed X-read and Z-read
  ///
  /// In en, this message translates to:
  /// **'Tips (cash)'**
  String get prtTipsCash;

  /// where: Printed X-read and Z-read
  ///
  /// In en, this message translates to:
  /// **'Booking deposits (cash)'**
  String get prtDepositsCash;

  /// where: Restaurant without internet > refused: void, cancel, discount, removing the charge
  ///
  /// In en, this message translates to:
  /// **'This needs a manager and the internet.'**
  String get restOffNeedsManager;

  /// where: Restaurant without internet > changing an item from before the outage
  ///
  /// In en, this message translates to:
  /// **'This item can be changed when the internet is back.'**
  String get restOffItemLater;

  /// where: Restaurant without internet > refused: split, merge, transfer, move table
  ///
  /// In en, this message translates to:
  /// **'Not possible without internet.'**
  String get restOffNotPossible;

  /// where: Restaurant without internet > refused: deliveries, bookings, tips on paid bills, sold-out changes
  ///
  /// In en, this message translates to:
  /// **'This needs the internet.'**
  String get restOffNeedsInternet;

  /// where: Restaurant payment without internet > the guests paid a booking deposit
  ///
  /// In en, this message translates to:
  /// **'The deposit cannot be used without internet. Take the full bill and give the deposit back later, or wait.'**
  String get restOffDeposit;

  /// where: Restaurant without internet > a device that is not the main till (title)
  ///
  /// In en, this message translates to:
  /// **'No internet. Use the main till.'**
  String get restOffUseMainTill;

  /// where: Restaurant without internet > a device that is not the main till (text)
  ///
  /// In en, this message translates to:
  /// **'Orders and payments go on at the main till. This device works again when the internet is back.'**
  String get restOffUseMainTillBody;

  /// where: Restaurant without internet > dialog after sending, when a station has no printer (title); them = the kitchen or bar staff
  ///
  /// In en, this message translates to:
  /// **'Tell them now'**
  String get restOffTellTitle;

  /// where: Restaurant without internet > dialog after sending, above the items; stations = name(s) of the kitchen or bar
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{{stations} has no printer on this till. Tell them this order yourself.} other{{stations} have no printer on this till. Tell them this order yourself.}}'**
  String restOffStationNoPrinter(int count, String stations);

  /// where: Offline sales screen > orders the server saved with a remark, for example another quantity (title)
  ///
  /// In en, this message translates to:
  /// **'Notes from the server'**
  String get restOffNotesTitle;

  /// where: Offline sales screen > orders the server saved with a remark (text)
  ///
  /// In en, this message translates to:
  /// **'These orders were saved. Check the difference with the waiter, then close the note here.'**
  String get restOffNotesExplain;

  /// where: Offline strip > orders the server saved with a remark
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{The server has a note about 1 order. Open Details.} other{The server has notes about {count} orders. Open Details.}}'**
  String restOffNotesCount(int count);

  /// where: Restaurant > the floor is locked after the internet came back (title)
  ///
  /// In en, this message translates to:
  /// **'Sending orders'**
  String get restOffSending;

  /// where: Restaurant > the floor is locked after the internet came back (text)
  ///
  /// In en, this message translates to:
  /// **'The tables open again when the server has every order taken without internet.'**
  String get restOffSendingBody;

  /// where: Restaurant without internet > nothing was saved before the outage
  ///
  /// In en, this message translates to:
  /// **'This till has no saved tables and orders yet, so it cannot run the restaurant without internet.'**
  String get restOffNoFloor;

  /// where: Offline sales screen > list of refused restaurant orders (title)
  ///
  /// In en, this message translates to:
  /// **'Orders the server did not take'**
  String get restOffRefusedTitle;

  /// where: Offline sales screen > list of refused restaurant orders (text)
  ///
  /// In en, this message translates to:
  /// **'Tell a manager. Enter what is still needed as a new order, then close the note here.'**
  String get restOffRefusedExplain;

  /// where: Offline sales screen > refused restaurant order without a reason
  ///
  /// In en, this message translates to:
  /// **'The server did not take this order.'**
  String get restOffRefusedNoReason;

  /// where: Restaurant without internet > opening an order that was paid here
  ///
  /// In en, this message translates to:
  /// **'This order is already paid on this till.'**
  String get restOffAlreadyPaid;

  /// where: Restaurant without internet > an order or table this till does not know
  ///
  /// In en, this message translates to:
  /// **'This is not saved on this till. Open it when the internet is back.'**
  String get restOffOrderNotHere;

  /// where: Restaurant without internet > adding the service charge or delivery fee as an item
  ///
  /// In en, this message translates to:
  /// **'{name} is added to the bill by itself.'**
  String restOffAddedByItself(String name);

  /// where: Restaurant without internet > an unknown choice on an item
  ///
  /// In en, this message translates to:
  /// **'This choice is not saved on this till. Pick another one.'**
  String get restOffChoiceNotHere;

  /// where: Restaurant without internet > item note
  ///
  /// In en, this message translates to:
  /// **'The note is too long. Use 200 letters or less.'**
  String get restOffNoteTooLong;

  /// where: Restaurant without internet > name of the charge when the till knows no other
  ///
  /// In en, this message translates to:
  /// **'Service charge'**
  String get restOffChargeName;

  /// where: Offline strip and offline sales screen > restaurant orders not on the server yet
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 order waiting to be sent} other{{count} orders waiting to be sent}}'**
  String restOffOrdersWaiting(int count);

  /// where: Offline strip > refused restaurant orders
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{The server did not take 1 order. Open Details.} other{The server did not take {count} orders. Open Details.}}'**
  String restOffRefusedCount(int count);

  /// where: Restaurant order > paid without internet and held by the server
  ///
  /// In en, this message translates to:
  /// **'Payment for this order is waiting for a manager.'**
  String get restOffPaymentHeld;

  /// No description provided for @stepUpPrescriptionTitle.
  ///
  /// In en, this message translates to:
  /// **'Pharmacist approval'**
  String get stepUpPrescriptionTitle;

  /// No description provided for @stepUpPrescriptionPurpose.
  ///
  /// In en, this message translates to:
  /// **'Sell this medicine without a prescription.'**
  String get stepUpPrescriptionPurpose;

  /// No description provided for @stepUpWitnessTitle.
  ///
  /// In en, this message translates to:
  /// **'Second person'**
  String get stepUpWitnessTitle;

  /// No description provided for @stepUpWitnessPurpose.
  ///
  /// In en, this message translates to:
  /// **'Confirm that this controlled medicine is sold correctly.'**
  String get stepUpWitnessPurpose;

  /// No description provided for @pharmControlledNotOffline.
  ///
  /// In en, this message translates to:
  /// **'{name} is a controlled medicine. It cannot be sold without internet.'**
  String pharmControlledNotOffline(String name);

  /// No description provided for @pharmClassPrescription.
  ///
  /// In en, this message translates to:
  /// **'Needs prescription'**
  String get pharmClassPrescription;

  /// No description provided for @pharmClassControlled.
  ///
  /// In en, this message translates to:
  /// **'Controlled'**
  String get pharmClassControlled;

  /// No description provided for @pharmChooseTitle.
  ///
  /// In en, this message translates to:
  /// **'Medicines for \"{query}\"'**
  String pharmChooseTitle(String query);

  /// No description provided for @pharmChooseHint.
  ///
  /// In en, this message translates to:
  /// **'Choose what to sell. Check the name, strength and stock.'**
  String get pharmChooseHint;

  /// No description provided for @pharmEqualTitle.
  ///
  /// In en, this message translates to:
  /// **'Equal medicines'**
  String get pharmEqualTitle;

  /// No description provided for @pharmEqualHint.
  ///
  /// In en, this message translates to:
  /// **'Same medicine, strength and form: {medicine}'**
  String pharmEqualHint(String medicine);

  /// No description provided for @pharmEqualNone.
  ///
  /// In en, this message translates to:
  /// **'No equal medicine found.'**
  String get pharmEqualNone;

  /// No description provided for @pharmEqualSwapped.
  ///
  /// In en, this message translates to:
  /// **'Changed to {name}.'**
  String pharmEqualSwapped(String name);

  /// No description provided for @pharmEqualLinkDropped.
  ///
  /// In en, this message translates to:
  /// **'The prescription does not allow another brand. Choose the prescription again.'**
  String get pharmEqualLinkDropped;

  /// No description provided for @pharmStockUnknown.
  ///
  /// In en, this message translates to:
  /// **'Stock not known'**
  String get pharmStockUnknown;

  /// No description provided for @pharmCustomer.
  ///
  /// In en, this message translates to:
  /// **'Customer'**
  String get pharmCustomer;

  /// No description provided for @pharmPrescription.
  ///
  /// In en, this message translates to:
  /// **'Prescription'**
  String get pharmPrescription;

  /// No description provided for @pharmPrescriptions.
  ///
  /// In en, this message translates to:
  /// **'Find a prescription'**
  String get pharmPrescriptions;

  /// No description provided for @pharmRxSearchHint.
  ///
  /// In en, this message translates to:
  /// **'Number or patient name'**
  String get pharmRxSearchHint;

  /// No description provided for @pharmRxNone.
  ///
  /// In en, this message translates to:
  /// **'No prescription found.'**
  String get pharmRxNone;

  /// No description provided for @pharmRxNew.
  ///
  /// In en, this message translates to:
  /// **'Record a new prescription'**
  String get pharmRxNew;

  /// No description provided for @pharmRxPaper.
  ///
  /// In en, this message translates to:
  /// **'Paper no. {number}'**
  String pharmRxPaper(String number);

  /// No description provided for @pharmRxCancelled.
  ///
  /// In en, this message translates to:
  /// **'Cancelled'**
  String get pharmRxCancelled;

  /// No description provided for @pharmRxValidUntil.
  ///
  /// In en, this message translates to:
  /// **'Valid until {date}'**
  String pharmRxValidUntil(String date);

  /// No description provided for @pharmRxQty.
  ///
  /// In en, this message translates to:
  /// **'Allowed {allowed} · Given {given} · Left {left}'**
  String pharmRxQty(String allowed, String given, String left);

  /// No description provided for @pharmRxNow.
  ///
  /// In en, this message translates to:
  /// **'Can give now: {quantity}'**
  String pharmRxNow(String quantity);

  /// No description provided for @pharmRxNext.
  ///
  /// In en, this message translates to:
  /// **'Next supply from {date}'**
  String pharmRxNext(String date);

  /// No description provided for @pharmRxGive.
  ///
  /// In en, this message translates to:
  /// **'Give'**
  String get pharmRxGive;

  /// No description provided for @pharmRxInBasket.
  ///
  /// In en, this message translates to:
  /// **'In the basket: {medicine}'**
  String pharmRxInBasket(String medicine);

  /// No description provided for @pharmRxTooMuch.
  ///
  /// In en, this message translates to:
  /// **'Only {quantity} can be given now.'**
  String pharmRxTooMuch(String quantity);

  /// No description provided for @pharmRxNeedQty.
  ///
  /// In en, this message translates to:
  /// **'Enter the quantity.'**
  String get pharmRxNeedQty;

  /// No description provided for @pharmRxUse.
  ///
  /// In en, this message translates to:
  /// **'Use this prescription'**
  String get pharmRxUse;

  /// No description provided for @pharmRxLinked.
  ///
  /// In en, this message translates to:
  /// **'Prescription {number}'**
  String pharmRxLinked(String number);

  /// No description provided for @pharmRxNewTitle.
  ///
  /// In en, this message translates to:
  /// **'New prescription'**
  String get pharmRxNewTitle;

  /// No description provided for @pharmPatientFind.
  ///
  /// In en, this message translates to:
  /// **'Find the patient'**
  String get pharmPatientFind;

  /// No description provided for @pharmPatientNew.
  ///
  /// In en, this message translates to:
  /// **'New patient'**
  String get pharmPatientNew;

  /// No description provided for @pharmPatientSearchHint.
  ///
  /// In en, this message translates to:
  /// **'Name or phone'**
  String get pharmPatientSearchHint;

  /// No description provided for @pharmPatientName.
  ///
  /// In en, this message translates to:
  /// **'Patient name'**
  String get pharmPatientName;

  /// No description provided for @pharmPatientPhone.
  ///
  /// In en, this message translates to:
  /// **'Phone (optional)'**
  String get pharmPatientPhone;

  /// No description provided for @pharmPatientNone.
  ///
  /// In en, this message translates to:
  /// **'No patient found.'**
  String get pharmPatientNone;

  /// No description provided for @pharmPatientUnknownOutcome.
  ///
  /// In en, this message translates to:
  /// **'No answer from the server. Search for the patient before adding again.'**
  String get pharmPatientUnknownOutcome;

  /// No description provided for @pharmRegNo.
  ///
  /// In en, this message translates to:
  /// **'Registration number (optional)'**
  String get pharmRegNo;

  /// No description provided for @pharmFacility.
  ///
  /// In en, this message translates to:
  /// **'Hospital or clinic (optional)'**
  String get pharmFacility;

  /// No description provided for @pharmPaperNo.
  ///
  /// In en, this message translates to:
  /// **'Number on the paper (optional)'**
  String get pharmPaperNo;

  /// No description provided for @pharmRxDate.
  ///
  /// In en, this message translates to:
  /// **'Date written'**
  String get pharmRxDate;

  /// No description provided for @pharmRxValid.
  ///
  /// In en, this message translates to:
  /// **'Valid until (optional)'**
  String get pharmRxValid;

  /// No description provided for @pharmRxRepeats.
  ///
  /// In en, this message translates to:
  /// **'Repeats'**
  String get pharmRxRepeats;

  /// No description provided for @pharmRxInterval.
  ///
  /// In en, this message translates to:
  /// **'Days between repeats (optional)'**
  String get pharmRxInterval;

  /// No description provided for @pharmRxMedicines.
  ///
  /// In en, this message translates to:
  /// **'Medicines'**
  String get pharmRxMedicines;

  /// No description provided for @pharmRxAddMedicine.
  ///
  /// In en, this message translates to:
  /// **'Add a medicine'**
  String get pharmRxAddMedicine;

  /// No description provided for @pharmMedicineSearchHint.
  ///
  /// In en, this message translates to:
  /// **'Medicine name or code'**
  String get pharmMedicineSearchHint;

  /// No description provided for @pharmRxQtyUnit.
  ///
  /// In en, this message translates to:
  /// **'Quantity ({unit})'**
  String pharmRxQtyUnit(String unit);

  /// No description provided for @pharmRxDirections.
  ///
  /// In en, this message translates to:
  /// **'Directions (optional)'**
  String get pharmRxDirections;

  /// No description provided for @pharmRxAllowEqual.
  ///
  /// In en, this message translates to:
  /// **'Another brand is allowed'**
  String get pharmRxAllowEqual;

  /// No description provided for @pharmRxNeedPatient.
  ///
  /// In en, this message translates to:
  /// **'Choose or add the patient.'**
  String get pharmRxNeedPatient;

  /// No description provided for @pharmRxNeedPrescriber.
  ///
  /// In en, this message translates to:
  /// **'Enter the prescriber\'s name.'**
  String get pharmRxNeedPrescriber;

  /// No description provided for @pharmRxNeedLines.
  ///
  /// In en, this message translates to:
  /// **'Add the medicines, each with a quantity.'**
  String get pharmRxNeedLines;

  /// No description provided for @pharmRxUnknownOutcome.
  ///
  /// In en, this message translates to:
  /// **'No answer from the server. Search for the prescription before saving again.'**
  String get pharmRxUnknownOutcome;

  /// No description provided for @pharmDispTitle.
  ///
  /// In en, this message translates to:
  /// **'Medicines in this sale'**
  String get pharmDispTitle;

  /// No description provided for @pharmNoReason.
  ///
  /// In en, this message translates to:
  /// **'Without a prescription'**
  String get pharmNoReason;

  /// No description provided for @pharmReasonLabel.
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get pharmReasonLabel;

  /// No description provided for @pharmReasonHint.
  ///
  /// In en, this message translates to:
  /// **'Why is it sold without a prescription?'**
  String get pharmReasonHint;

  /// No description provided for @pharmPharmacistApprove.
  ///
  /// In en, this message translates to:
  /// **'Pharmacist approval'**
  String get pharmPharmacistApprove;

  /// No description provided for @pharmSecondPerson.
  ///
  /// In en, this message translates to:
  /// **'Second person'**
  String get pharmSecondPerson;

  /// No description provided for @pharmSecondPersonNeeded.
  ///
  /// In en, this message translates to:
  /// **'A second person must confirm the controlled medicine.'**
  String get pharmSecondPersonNeeded;

  /// No description provided for @pharmControlledNeedsRx.
  ///
  /// In en, this message translates to:
  /// **'{name} is a controlled medicine. It needs a prescription.'**
  String pharmControlledNeedsRx(String name);

  /// No description provided for @pharmNeedsRx.
  ///
  /// In en, this message translates to:
  /// **'{name} needs a prescription, or a reason that a pharmacist accepts.'**
  String pharmNeedsRx(String name);

  /// No description provided for @pharmNeedsPharmacist.
  ///
  /// In en, this message translates to:
  /// **'A pharmacist must accept the reason.'**
  String get pharmNeedsPharmacist;

  /// No description provided for @pharmCollectedBy.
  ///
  /// In en, this message translates to:
  /// **'Collected by (optional)'**
  String get pharmCollectedBy;

  /// No description provided for @pharmCollectedId.
  ///
  /// In en, this message translates to:
  /// **'Their ID number (optional)'**
  String get pharmCollectedId;

  /// No description provided for @pharmNoRxAccess.
  ///
  /// In en, this message translates to:
  /// **'You cannot open prescriptions. Ask a pharmacist.'**
  String get pharmNoRxAccess;

  /// No description provided for @pharmCheckMedicines.
  ///
  /// In en, this message translates to:
  /// **'Check the medicines'**
  String get pharmCheckMedicines;

  /// No description provided for @pharmHintRequired.
  ///
  /// In en, this message translates to:
  /// **'Choose the prescription, or give a reason that a pharmacist accepts.'**
  String get pharmHintRequired;

  /// No description provided for @pharmHintControlled.
  ///
  /// In en, this message translates to:
  /// **'Choose the prescription. A controlled medicine is never sold without one.'**
  String get pharmHintControlled;

  /// No description provided for @pharmHintOverride.
  ///
  /// In en, this message translates to:
  /// **'Ask a pharmacist to accept the reason.'**
  String get pharmHintOverride;

  /// No description provided for @pharmHintWitness.
  ///
  /// In en, this message translates to:
  /// **'Ask a second person to confirm.'**
  String get pharmHintWitness;

  /// No description provided for @pharmHintQuantity.
  ///
  /// In en, this message translates to:
  /// **'Give a smaller quantity, or choose another prescription.'**
  String get pharmHintQuantity;

  /// No description provided for @pharmHintTooSoon.
  ///
  /// In en, this message translates to:
  /// **'The next supply is not due yet. Take the medicine out or choose another prescription.'**
  String get pharmHintTooSoon;

  /// No description provided for @pharmHintNotValid.
  ///
  /// In en, this message translates to:
  /// **'Check the prescription or choose another one.'**
  String get pharmHintNotValid;

  /// No description provided for @pharmOffTitle.
  ///
  /// In en, this message translates to:
  /// **'Prescription details'**
  String get pharmOffTitle;

  /// No description provided for @pharmOffBody.
  ///
  /// In en, this message translates to:
  /// **'There is no internet. Type what is on the paper. It is kept locked on this till until it is sent.'**
  String get pharmOffBody;

  /// No description provided for @pharmOffSkip.
  ///
  /// In en, this message translates to:
  /// **'Sell without the details'**
  String get pharmOffSkip;

  /// No description provided for @pharmOffNeedNames.
  ///
  /// In en, this message translates to:
  /// **'Enter the patient and the prescriber.'**
  String get pharmOffNeedNames;

  /// No description provided for @pharmPendingTitle.
  ///
  /// In en, this message translates to:
  /// **'Details needed to finish the sale'**
  String get pharmPendingTitle;

  /// No description provided for @pharmTotalChanged.
  ///
  /// In en, this message translates to:
  /// **'The total changed. Take the payment again.'**
  String get pharmTotalChanged;

  /// No description provided for @offerPriceNotReady.
  ///
  /// In en, this message translates to:
  /// **'The price could not be checked. Try again.'**
  String get offerPriceNotReady;

  /// No description provided for @offerNewTotal.
  ///
  /// In en, this message translates to:
  /// **'The price changed. The new total is {amount}. Take the payment again.'**
  String offerNewTotal(String amount);

  /// No description provided for @offerYouSaved.
  ///
  /// In en, this message translates to:
  /// **'You saved'**
  String get offerYouSaved;

  /// No description provided for @offerBuyMany.
  ///
  /// In en, this message translates to:
  /// **'Price for buying many'**
  String get offerBuyMany;

  /// No description provided for @offerChecking.
  ///
  /// In en, this message translates to:
  /// **'Checking the price…'**
  String get offerChecking;

  /// No description provided for @offerSimpleOnly.
  ///
  /// In en, this message translates to:
  /// **'Without internet only simple price offers apply.'**
  String get offerSimpleOnly;

  /// No description provided for @billDiscTitle.
  ///
  /// In en, this message translates to:
  /// **'Bill discount'**
  String get billDiscTitle;

  /// No description provided for @billDiscReason.
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get billDiscReason;

  /// No description provided for @billDiscDamaged.
  ///
  /// In en, this message translates to:
  /// **'Damaged goods'**
  String get billDiscDamaged;

  /// No description provided for @billDiscLoyal.
  ///
  /// In en, this message translates to:
  /// **'Loyal customer'**
  String get billDiscLoyal;

  /// No description provided for @billDiscBulk.
  ///
  /// In en, this message translates to:
  /// **'Buying many'**
  String get billDiscBulk;

  /// No description provided for @billDiscMatch.
  ///
  /// In en, this message translates to:
  /// **'Matching another shop\'s price'**
  String get billDiscMatch;

  /// No description provided for @billDiscRounding.
  ///
  /// In en, this message translates to:
  /// **'Rounding'**
  String get billDiscRounding;

  /// No description provided for @billDiscOther.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get billDiscOther;

  /// No description provided for @billDiscApproval.
  ///
  /// In en, this message translates to:
  /// **'Bill discount {amount} ({reason})'**
  String billDiscApproval(String amount, String reason);

  /// No description provided for @billDiscNotOffline.
  ///
  /// In en, this message translates to:
  /// **'Remove the bill discount: it needs internet.'**
  String get billDiscNotOffline;

  /// No description provided for @prtYouSaved.
  ///
  /// In en, this message translates to:
  /// **'YOU SAVED:'**
  String get prtYouSaved;

  /// No description provided for @prtBillDiscount.
  ///
  /// In en, this message translates to:
  /// **'INCL. BILL DISCOUNT:'**
  String get prtBillDiscount;

  /// No description provided for @pharmQtyNeeded.
  ///
  /// In en, this message translates to:
  /// **'Enter a quantity greater than zero.'**
  String get pharmQtyNeeded;

  /// No description provided for @enumLabelTenderVoucher.
  ///
  /// In en, this message translates to:
  /// **'Voucher'**
  String get enumLabelTenderVoucher;

  /// No description provided for @enumLabelTenderPoints.
  ///
  /// In en, this message translates to:
  /// **'Points'**
  String get enumLabelTenderPoints;

  /// No description provided for @prtTenderVoucher.
  ///
  /// In en, this message translates to:
  /// **'VOUCHER'**
  String get prtTenderVoucher;

  /// No description provided for @prtTenderPoints.
  ///
  /// In en, this message translates to:
  /// **'POINTS'**
  String get prtTenderPoints;

  /// No description provided for @prtVoucherLeft.
  ///
  /// In en, this message translates to:
  /// **'VOUCHER {last4} LEFT:'**
  String prtVoucherLeft(String last4);

  /// No description provided for @prtPointsEarned.
  ///
  /// In en, this message translates to:
  /// **'POINTS EARNED:'**
  String get prtPointsEarned;

  /// No description provided for @prtPointsBalance.
  ///
  /// In en, this message translates to:
  /// **'POINTS BALANCE:'**
  String get prtPointsBalance;

  /// No description provided for @prtVoucher.
  ///
  /// In en, this message translates to:
  /// **'GIFT VOUCHER'**
  String get prtVoucher;

  /// No description provided for @prtVoucherCode.
  ///
  /// In en, this message translates to:
  /// **'Voucher code:'**
  String get prtVoucherCode;

  /// No description provided for @prtVoucherAmount.
  ///
  /// In en, this message translates to:
  /// **'Amount:'**
  String get prtVoucherAmount;

  /// No description provided for @prtVoucherUntil.
  ///
  /// In en, this message translates to:
  /// **'Valid until:'**
  String get prtVoucherUntil;

  /// No description provided for @prtVoucherPaidBy.
  ///
  /// In en, this message translates to:
  /// **'Paid by:'**
  String get prtVoucherPaidBy;

  /// No description provided for @prtRefundVoucher.
  ///
  /// In en, this message translates to:
  /// **'TO VOUCHER:'**
  String get prtRefundVoucher;

  /// No description provided for @prtRefundPoints.
  ///
  /// In en, this message translates to:
  /// **'GIVEN BACK AS POINTS:'**
  String get prtRefundPoints;

  /// No description provided for @prtPointsTakenBack.
  ///
  /// In en, this message translates to:
  /// **'POINTS TAKEN BACK:'**
  String get prtPointsTakenBack;

  /// No description provided for @rwdOnlineOnly.
  ///
  /// In en, this message translates to:
  /// **'Points and vouchers need internet.'**
  String get rwdOnlineOnly;

  /// No description provided for @rwdEstimatedRefund.
  ///
  /// In en, this message translates to:
  /// **'Estimated refund'**
  String get rwdEstimatedRefund;

  /// No description provided for @rwdNoCashBack.
  ///
  /// In en, this message translates to:
  /// **'No cash to give back'**
  String get rwdNoCashBack;

  /// No description provided for @rwdReturnConfirm.
  ///
  /// In en, this message translates to:
  /// **'Take back {count, plural, =1{1 item} other{{count} items}} worth about {amount}?'**
  String rwdReturnConfirm(int count, String amount);

  /// No description provided for @rwdReturnNote.
  ///
  /// In en, this message translates to:
  /// **'Money that was paid by voucher or points goes back there first, not in cash.'**
  String get rwdReturnNote;

  /// No description provided for @vchPayTitle.
  ///
  /// In en, this message translates to:
  /// **'Pay with a voucher'**
  String get vchPayTitle;

  /// No description provided for @vchCode.
  ///
  /// In en, this message translates to:
  /// **'Voucher code'**
  String get vchCode;

  /// No description provided for @vchUse.
  ///
  /// In en, this message translates to:
  /// **'Use voucher'**
  String get vchUse;

  /// No description provided for @vchAlreadyUsed.
  ///
  /// In en, this message translates to:
  /// **'This voucher is already on this payment.'**
  String get vchAlreadyUsed;

  /// No description provided for @vchExpired.
  ///
  /// In en, this message translates to:
  /// **'This voucher ended on {date}.'**
  String vchExpired(String date);

  /// No description provided for @vchCancelled.
  ///
  /// In en, this message translates to:
  /// **'This voucher was cancelled.'**
  String get vchCancelled;

  /// No description provided for @vchEmpty.
  ///
  /// In en, this message translates to:
  /// **'Nothing is left on this voucher.'**
  String get vchEmpty;

  /// No description provided for @vchOtherCurrency.
  ///
  /// In en, this message translates to:
  /// **'This voucher is in {currency}.'**
  String vchOtherCurrency(String currency);

  /// No description provided for @vchNoAnswer.
  ///
  /// In en, this message translates to:
  /// **'The voucher could not be checked. Try again.'**
  String get vchNoAnswer;

  /// No description provided for @vchAdded.
  ///
  /// In en, this message translates to:
  /// **'{amount} paid by voucher. {left} is left on it.'**
  String vchAdded(String amount, String left);

  /// No description provided for @vchSellTitle.
  ///
  /// In en, this message translates to:
  /// **'Sell a gift voucher'**
  String get vchSellTitle;

  /// No description provided for @vchSellSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Take money now, to be spent here later'**
  String get vchSellSubtitle;

  /// No description provided for @vchSellHint.
  ///
  /// In en, this message translates to:
  /// **'The customer pays now and spends it later. It is not a sale and has no VAT.'**
  String get vchSellHint;

  /// No description provided for @vchSellAction.
  ///
  /// In en, this message translates to:
  /// **'Sell voucher'**
  String get vchSellAction;

  /// No description provided for @vchFor.
  ///
  /// In en, this message translates to:
  /// **'For {name}'**
  String vchFor(String name);

  /// No description provided for @vchNewTitle.
  ///
  /// In en, this message translates to:
  /// **'New voucher'**
  String get vchNewTitle;

  /// No description provided for @vchValidUntil.
  ///
  /// In en, this message translates to:
  /// **'Valid until {date}'**
  String vchValidUntil(String date);

  /// No description provided for @vchShownOnce.
  ///
  /// In en, this message translates to:
  /// **'The code is shown only now. Print it or write it down for the customer.'**
  String get vchShownOnce;

  /// No description provided for @vchPrintAgain.
  ///
  /// In en, this message translates to:
  /// **'Print again'**
  String get vchPrintAgain;

  /// No description provided for @vchGiven.
  ///
  /// In en, this message translates to:
  /// **'Customer has it'**
  String get vchGiven;

  /// No description provided for @vchReturnAs.
  ///
  /// In en, this message translates to:
  /// **'Give the refund as a voucher'**
  String get vchReturnAs;

  /// No description provided for @vchReturnConfirm.
  ///
  /// In en, this message translates to:
  /// **'Take back {count, plural, =1{1 item} other{{count} items}} and give a voucher for {amount}?'**
  String vchReturnConfirm(int count, String amount);

  /// No description provided for @vchReturned.
  ///
  /// In en, this message translates to:
  /// **'Put on a voucher'**
  String get vchReturned;

  /// No description provided for @ptsPayTitle.
  ///
  /// In en, this message translates to:
  /// **'Pay with points'**
  String get ptsPayTitle;

  /// No description provided for @ptsToUse.
  ///
  /// In en, this message translates to:
  /// **'Points to use'**
  String get ptsToUse;

  /// No description provided for @ptsUse.
  ///
  /// In en, this message translates to:
  /// **'Use points'**
  String get ptsUse;

  /// No description provided for @ptsHas.
  ///
  /// In en, this message translates to:
  /// **'Customer has {points} {count, plural, =1{point} other{points}}, worth {amount}.'**
  String ptsHas(int count, String points, String amount);

  /// No description provided for @ptsHasTooFew.
  ///
  /// In en, this message translates to:
  /// **'Customer has {points} {count, plural, =1{point} other{points}}. The least that can be used is {min}.'**
  String ptsHasTooFew(int count, String points, String min);

  /// No description provided for @ptsNeedCustomer.
  ///
  /// In en, this message translates to:
  /// **'Choose the customer to use points.'**
  String get ptsNeedCustomer;

  /// No description provided for @ptsWorth.
  ///
  /// In en, this message translates to:
  /// **'Worth {amount}'**
  String ptsWorth(String amount);

  /// No description provided for @ptsEnter.
  ///
  /// In en, this message translates to:
  /// **'Enter how many points.'**
  String get ptsEnter;

  /// No description provided for @ptsTooMany.
  ///
  /// In en, this message translates to:
  /// **'No more than {points} {count, plural, =1{point} other{points}} can be used here.'**
  String ptsTooMany(int count, String points);

  /// No description provided for @ptsAtLeast.
  ///
  /// In en, this message translates to:
  /// **'Use at least {points} {count, plural, =1{point} other{points}}.'**
  String ptsAtLeast(int count, String points);

  /// No description provided for @ptsReturned.
  ///
  /// In en, this message translates to:
  /// **'Given back as points'**
  String get ptsReturned;

  /// No description provided for @ptsTakenBack.
  ///
  /// In en, this message translates to:
  /// **'Points taken back'**
  String get ptsTakenBack;

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'Check your count'**
  String get countWarnTitle;

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'The cash is over by {amount}, exactly the amount this shift took by {types}. Count only the cash in the drawer.'**
  String countWarnOtherInCash(String amount, String types);

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'The cash and {types} are the same amount, {amount}. Count only the cash in the drawer.'**
  String countWarnSameAsOther(String types, String amount);

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'The shift before this one counted {amount} on this till. Cash left from that shift belongs in the opening float, not in this shift\'s sales.'**
  String countWarnLastCount(String amount);

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'This shift took money by {types}, but you did not enter the total.'**
  String countWarnNotCounted(String types);

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'Go back and check'**
  String get countWarnBack;

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'Close anyway'**
  String get countWarnCloseAnyway;

  /// where: Close or reconcile a shift > count warning
  ///
  /// In en, this message translates to:
  /// **'Reconciling books the whole difference as cash over or short.'**
  String get countWarnReconcile;

  /// where: Open shift > opening float
  ///
  /// In en, this message translates to:
  /// **'The last shift on this till counted {amount}. Is it still in the drawer?'**
  String shiftLastCount(String amount);

  /// where: Open shift > opening float
  ///
  /// In en, this message translates to:
  /// **'Use as opening float'**
  String get shiftUseLastCount;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en', 'sw'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppLocalizationsEn();
    case 'sw':
      return AppLocalizationsSw();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
