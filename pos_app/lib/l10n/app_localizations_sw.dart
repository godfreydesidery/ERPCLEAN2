// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for Swahili (`sw`).
class AppLocalizationsSw extends AppLocalizations {
  AppLocalizationsSw([String locale = 'sw']) : super(locale);

  @override
  String get commonOk => 'Sawa';

  @override
  String get commonCancel => 'Ghairi';

  @override
  String get commonClose => 'Funga';

  @override
  String get commonSave => 'Hifadhi';

  @override
  String get commonBack => 'Rudi';

  @override
  String get sessionPleaseWait => 'Tafadhali subiri…';

  @override
  String get commonRetry => 'Jaribu tena';

  @override
  String get commonTryAgain => 'Jaribu tena';

  @override
  String get commonYes => 'Ndiyo';

  @override
  String get commonNo => 'Hapana';

  @override
  String get commonSearch => 'Tafuta';

  @override
  String get commonPrint => 'Chapisha';

  @override
  String get commonReprint => 'Chapisha tena';

  @override
  String get commonConfirm => 'Thibitisha';

  @override
  String get commonContinue => 'Endelea';

  @override
  String get commonAdd => 'Ongeza';

  @override
  String get commonRemove => 'Ondoa';

  @override
  String get commonEdit => 'Badilisha';

  @override
  String get commonDelete => 'Futa';

  @override
  String get commonDone => 'Imekamilika';

  @override
  String get commonApply => 'Tumia';

  @override
  String get commonClear => 'Futa';

  @override
  String get commonRefresh => 'Onyesha upya';

  @override
  String get commonLoading => 'Inapakia…';

  @override
  String get commonNoneOption => '— hakuna —';

  @override
  String get languageEnglish => 'English';

  @override
  String get languageSwahili => 'Kiswahili';

  @override
  String get languageSectionTitle => 'Lugha';

  @override
  String get languageScreen => 'Lugha ya skrini';

  @override
  String get languageReceipt => 'Lugha ya risiti';

  @override
  String get languageReceiptSameAsScreen => 'Sawa na ya skrini';

  @override
  String get languageReceiptHint =>
      'Risiti, tiketi za jikoni na baa, bili na ripoti za zamu zitachapishwa kwa lugha hii.';

  @override
  String get languageChanged => 'Lugha imebadilishwa.';

  @override
  String get setupTitle => 'Mipangilio na ukaguzi';

  @override
  String get setupSubtitle =>
      'Unganisha kaunta hii na seva ya ERP na printa ya risiti.';

  @override
  String get setupHostLabel => 'Seva ya ERP';

  @override
  String get setupHostHelp => 'Njia ya /api/v1 inaongezwa yenyewe.';

  @override
  String get setupReachableUp => 'Imefikiwa — ERP inafanya kazi.';

  @override
  String get setupReachableUnclear => 'Seva imefikiwa, hali yake haieleweki.';

  @override
  String get setupUnreachable => 'Imeshindwa kufikia ERP kwenye seva hii.';

  @override
  String get setupChoosePrinterFirst => 'Chagua printa kwanza.';

  @override
  String setupTestSent(String printer) {
    return 'Jaribio limetumwa kwa $printer.';
  }

  @override
  String get setupTestPrintFailed =>
      'Imeshindwa kuchapisha risiti ya majaribio.';

  @override
  String setupOfflineSalesWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Mauzo $count ya nje ya mtandao bado yanasubiri seva ya sasa. Yasawazishe kabla ya kubadilisha seva.',
      one:
          'Mauzo 1 ya nje ya mtandao bado yanasubiri seva ya sasa. Yasawazishe kabla ya kubadilisha seva.',
    );
    return '$_temp0';
  }

  @override
  String get setupTestConnection => 'Jaribu muunganisho';

  @override
  String get setupReceiptPrinter => 'Printa ya risiti';

  @override
  String get setupPrinter => 'Printa';

  @override
  String get setupNoPairedPrinters =>
      'Hakuna printa iliyounganishwa. Unganisha printa kwenye mipangilio ya Bluetooth ya Android, ruhusu \"Nearby devices\" kwa OrbixPOS, kisha fungua skrini hii tena.';

  @override
  String get setupNoPrinters =>
      'Hakuna printa iliyoonekana (kompyuta ya Windows tu).';

  @override
  String get setupPaperWidth => 'Upana wa karatasi';

  @override
  String get setupPaper58 => '58 mm · safu 32';

  @override
  String get setupPaper80 => '80 mm · safu 48';

  @override
  String get setupPrintMode => 'Aina ya uchapishaji';

  @override
  String get setupModeThermal => 'Thermal (ESC/POS + kukata)';

  @override
  String get setupModePlain => 'Maandishi ya kawaida';

  @override
  String get setupKickDrawer =>
      'Fungua droo ya pesa baada ya kila mauzo ya taslimu';

  @override
  String get setupDrawerEverySale => 'Ifungue pia kwa mauzo ya kadi na simu';

  @override
  String get setupAutoPrint => 'Chapisha risiti yenyewe baada ya kila mauzo';

  @override
  String get receiptViewDrawerFailed =>
      'Droo ya pesa haikufunguka. Tumia ufunguo wake.';

  @override
  String get setupTestPrint => 'Chapisha majaribio';

  @override
  String get enumLabelTenderCash => 'Taslimu';

  @override
  String get enumLabelTenderMobile => 'Simu';

  @override
  String get enumLabelTenderCheque => 'Hundi';

  @override
  String get enumLabelTenderCard => 'Kadi';

  @override
  String get enumLabelTenderComplimentary => 'Bure (ofa)';

  @override
  String get enumLabelPayoutRefund => 'Rejesha pesa';

  @override
  String get enumLabelPayoutPaidOut => 'Malipo kutoka droo';

  @override
  String get enumLabelPayoutExpense => 'Matumizi';

  @override
  String get enumLabelPayoutSafeDrop => 'Pesa iliyowekwa sefuni';

  @override
  String get enumLabelModeSupermarket => 'Supamaketi';

  @override
  String get enumLabelModePharmacy => 'Famasi';

  @override
  String get enumLabelModeRestaurant => 'Mgahawa';

  @override
  String get enumLabelModeSupermarketBlurb =>
      'Malipo ya haraka kwa kuskani bidhaa';

  @override
  String get enumLabelModePharmacyBlurb =>
      'Kutoa dawa, pamoja na mgonjwa na cheti cha daktari';

  @override
  String get enumLabelModeRestaurantBlurb => 'Huduma mezani kwa tiketi za oda';

  @override
  String get stepUpXReadTitle => 'Idhini ya meneja — X-read';

  @override
  String get stepUpXReadPurpose =>
      'Onyesha ripoti ya droo ya katikati ya zamu hii.';

  @override
  String get stepUpZReadTitle => 'Idhini ya meneja — Z-read';

  @override
  String get stepUpZReadPurpose => 'Chapisha Z-read ya mwisho wa zamu hii.';

  @override
  String get stepUpSaleReverseTitle => 'Idhini ya meneja — rejesha pesa';

  @override
  String get stepUpSaleReversePurpose =>
      'Batilisha mauzo haya na umrudishie mteja pesa zake.';

  @override
  String get stepUpSaleReturnTitle => 'Idhini ya meneja — kurejesha bidhaa';

  @override
  String get stepUpSaleReturnPurpose =>
      'Pokea bidhaa zilizochaguliwa na urudishe pesa zake taslimu kutoka droo.';

  @override
  String get stepUpDiscountTitle => 'Idhini ya meneja — punguzo';

  @override
  String get stepUpDiscountPurpose =>
      'Ruhusu punguzo kubwa kuliko keshia anaweza kutoa peke yake.';

  @override
  String get stepUpComplimentaryTitle => 'Idhini ya meneja — bure (ofa)';

  @override
  String get stepUpComplimentaryPurpose =>
      'Toa bure: hakuna malipo, gharama inaingia kwenye matumizi ya ofa.';

  @override
  String get stepUpCreditTitle =>
      'Idhini ya meneja — zaidi ya kikomo cha mkopo';

  @override
  String get stepUpCreditPurpose =>
      'Weka mauzo haya kwenye akaunti ya mteja ingawa yanavuka kikomo chake cha mkopo.';

  @override
  String get stepUpPayoutTitle => 'Idhini ya meneja — kutoa pesa droo';

  @override
  String get stepUpPayoutPurpose => 'Toa pesa taslimu kutoka droo.';

  @override
  String get stepUpExpenseTitle => 'Idhini ya meneja — matumizi ya kaunta';

  @override
  String get stepUpExpensePurpose => 'Lipa matumizi ya biashara kutoka droo.';

  @override
  String get stepUpSafeDropTitle => 'Idhini ya meneja — kuweka pesa sefuni';

  @override
  String get stepUpSafeDropPurpose =>
      'Hamisha pesa taslimu kutoka droo kwenda sefuni.';

  @override
  String get stepUpTopUpTitle => 'Idhini ya meneja — kuongeza pesa droo';

  @override
  String get stepUpTopUpPurpose =>
      'Hamisha pesa taslimu kutoka sefuni kwenda droo.';

  @override
  String get stepUpRestaurantVoidTitle => 'Idhini ya meneja — futa';

  @override
  String get stepUpRestaurantVoidPurpose =>
      'Futa chakula au vinywaji ambavyo jikoni au baa tayari wameagizwa kuandaa.';

  @override
  String get stepUpRestaurantTransferTitle => 'Idhini ya meneja — hamisha meza';

  @override
  String get stepUpRestaurantTransferPurpose =>
      'Hamishia meza kwa mhudumu mwingine; yeye ndiye ataihudumia na bili yake itahesabiwa kwake.';

  @override
  String get stepUpOfflineSwitchTitle =>
      'Idhini ya meneja — uza nje ya mtandao';

  @override
  String get stepUpOfflineSwitchPurpose =>
      'Seva bado inajibu. Weka kaunta hii iuze nje ya mtandao hata hivyo (itarudi mtandaoni yenyewe seva ikianza kujibu haraka tena).';

  @override
  String get stepUpAbandonSaleTitle =>
      'Idhini ya meneja — acha mauzo yasiyojulikana';

  @override
  String get stepUpAbandonSalePurpose =>
      'Acha kuuliza kuhusu mauzo ambayo matokeo yake bado hayajulikani.';

  @override
  String get apiErrTimeout =>
      'Seva haikujibu kwa wakati. Huenda ombi limekamilika au halijakamilika.';

  @override
  String get apiErrNoConnection =>
      'Imeshindwa kufikia ERP. Kagua muunganisho na anwani ya seva.';

  @override
  String get apiErrBadCertificate => 'Cheti cha usalama cha seva kimekataliwa.';

  @override
  String get apiErrCancelled => 'Ombi limesitishwa.';

  @override
  String get apiErrUnreachable => 'Imeshindwa kufikia ERP — kagua muunganisho.';

  @override
  String get apiErrRejected =>
      'Ombi limekataliwa. Tafadhali kagua ulichoingiza.';

  @override
  String get apiErrSessionExpired =>
      'Muda wa kuingia umeisha. Tafadhali ingia tena.';

  @override
  String get apiErrForbidden => 'Huna ruhusa ya kufanya hili.';

  @override
  String get apiErrNotFound => 'Haikupatikana.';

  @override
  String get apiErrConflict => 'Hili linakinzana na hali ilivyo sasa.';

  @override
  String get apiErrUnsupportedFormat => 'Muundo wa ombi haukubaliki.';

  @override
  String get apiErrUnprocessable => 'Ombi halikuweza kushughulikiwa.';

  @override
  String get apiErrServer =>
      'ERP imepata hitilafu ya seva. Tafadhali jaribu tena.';

  @override
  String apiErrHttp(String status) {
    return 'Kuna tatizo (HTTP $status).';
  }

  @override
  String get offCtlSignInFirst => 'Ingia kwanza.';

  @override
  String get offCtlTillNotAllowed =>
      'Kaunta hii hairuhusiwi kuuza nje ya mtandao.';

  @override
  String get offCtlServerAnswers => 'Seva inajibu — ingia kama kawaida.';

  @override
  String get offCtlSignInNotSeller =>
      'Kuingia nje ya mtandao ni kwa wanaoendesha kaunta na kuuza tu.';

  @override
  String get offCtlOtherBranch =>
      'Mara ya mwisho uliingia kwenye tawi lingine, kwa hiyo huwezi kuingia nje ya mtandao kwenye kaunta hii.';

  @override
  String get offCtlNoCatalog =>
      'Kaunta hii bado haina bidhaa wala bei zilizohifadhiwa, kwa hiyo haiwezi kuuza nje ya mtandao.';

  @override
  String get offCtlNoCatalogForBranch =>
      'Kaunta hii bado haina bidhaa wala bei za tawi lako zilizohifadhiwa, kwa hiyo haiwezi kuuza nje ya mtandao.';

  @override
  String get offCtlTillOnline => 'Kaunta iko mtandaoni.';

  @override
  String get offCtlQueueUnreadableNoNew =>
      'Mauzo ya nje ya mtandao yaliyohifadhiwa kwenye kifaa hiki hayawezi kufunguliwa, kwa hiyo mauzo mapya hayapokelewi. Muulize msimamizi wako.';

  @override
  String get offCtlCapReached =>
      'Kaunta hii imeuza nje ya mtandao kwa saa 24 bila kufikia seva. Unganisha tena na usawazishe kabla ya kuuza tena.';

  @override
  String get offCtlNoWalkIn =>
      'Hakuna mteja wa papo hapo aliyehifadhiwa kwenye kaunta hii, kwa hiyo haiwezi kuuza nje ya mtandao.';

  @override
  String get offCtlOpenShiftFirst => 'Fungua zamu kwanza.';

  @override
  String get offCtlConfirmAge => 'Thibitisha umri wa mteja kwanza.';

  @override
  String get offCtlOpenShiftOnline =>
      'Kaunta iko mtandaoni: fungua zamu kama kawaida.';

  @override
  String offCtlTillHasServerShift(String till, String holder) {
    return '$till tayari ina zamu iliyo wazi kwenye seva ($holder). Zamu ya nje ya mtandao haiwezi kufunguliwa juu yake.';
  }

  @override
  String get offCtlSyncNeedsOnlineSignIn =>
      'Ingia mtandaoni ili kutuma mauzo ya nje ya mtandao.';

  @override
  String get offCtlQueueUnreadable =>
      'Mauzo ya nje ya mtandao yaliyohifadhiwa kwenye kifaa hiki hayawezi kufunguliwa.';

  @override
  String get offCtlSyncFailed =>
      'Mauzo ya nje ya mtandao hayakuweza kutumwa. Kaunta itajaribu tena yenyewe.';

  @override
  String offCtlSyncDeferred(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Mauzo $count yalifanyika baada ya mfumo kuwa wa kusoma tu kwa sababu ya usajili uliochelewa kulipwa. Yanabaki kwenye kaunta hii na yatatumwa tena usajili ukishalipwa.',
      one:
          'Mauzo 1 yalifanyika baada ya mfumo kuwa wa kusoma tu kwa sababu ya usajili uliochelewa kulipwa. Yanabaki kwenye kaunta hii na yatatumwa tena usajili ukishalipwa.',
    );
    return '$_temp0';
  }

  @override
  String get offCtlSignedIn => 'Umeingia nje ya mtandao.';

  @override
  String get offCtlSignInUnknown =>
      'Kuingia nje ya mtandao ni kwa walioingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita tu.';

  @override
  String offCtlSignInWrongTries(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Si sahihi. Umebakiwa na majaribio $count kabla kuingia nje ya mtandao hakujafungwa kwa dakika 15.',
      one:
          'Si sahihi. Umebakiwa na jaribio 1 kabla kuingia nje ya mtandao hakujafungwa kwa dakika 15.',
    );
    return '$_temp0';
  }

  @override
  String get offCtlSignInWrong => 'Si sahihi.';

  @override
  String get offCtlSignInLocked =>
      'Umekosea mara nyingi mno. Kuingia nje ya mtandao kumefungwa kwa mtumiaji huyu kwa dakika 15.';

  @override
  String get offCtlSignInUnavailable =>
      'Kifaa hiki hakiwezi kufungua taarifa zake za kuingia nje ya mtandao. Subiri muunganisho urudi.';

  @override
  String get offCtlBasketEmpty => 'Kikapu ni tupu.';

  @override
  String get offCtlWalkInOnly =>
      'Mauzo ya nje ya mtandao ni kwa mteja wa papo hapo tu. Rudisha mteja kuwa wa papo hapo.';

  @override
  String offCtlNoDiscount(String product) {
    return 'Punguzo haliwezi kutolewa nje ya mtandao. Ondoa punguzo kwenye $product.';
  }

  @override
  String offCtlNoSavedPrice(String product) {
    return '$product haina bei iliyohifadhiwa kwenye kaunta hii, kwa hiyo haiwezi kuuzwa nje ya mtandao. Iondoe.';
  }

  @override
  String get offCtlAddPayment => 'Ongeza malipo.';

  @override
  String get offCtlTenderTypes =>
      'Mauzo ya nje ya mtandao yanapokea taslimu, pesa kwa simu au kadi tu.';

  @override
  String get offCtlTenderAmount => 'Kila malipo yanahitaji kiasi.';

  @override
  String get offCtlEnterMobileRef =>
      'Weka kumbukumbu ya muamala wa pesa kwa simu.';

  @override
  String get offCtlEnterCardApproval => 'Weka namba ya idhini ya kadi.';

  @override
  String get offCtlEnterReference => 'Weka kumbukumbu.';

  @override
  String get offCtlReferenceTooLong =>
      'Kumbukumbu hiyo ni ndefu mno (isizidi herufi 80).';

  @override
  String offCtlOnlyCashChange(String amount) {
    return 'Taslimu pekee ndiyo hutoa chenji. Pesa kwa simu na kadi kwa pamoja haziwezi kuzidi $amount.';
  }

  @override
  String offCtlStillToPay(String amount) {
    return 'Bado kulipwa: $amount.';
  }

  @override
  String get offCtlQueueCannotWrite =>
      'Mauzo ya nje ya mtandao yaliyohifadhiwa kwenye kifaa hiki hayawezi kufunguliwa, kwa hiyo hakuna kipya kinachoandikwa juu yake. Muulize msimamizi wako.';

  @override
  String get offCtlHeldForReview => 'Yamesimamishwa hadi meneja ayakague.';

  @override
  String get appCtlSignInAgain => 'Tafadhali ingia tena.';

  @override
  String get appCtlServerBack =>
      'Seva imerudi. Ingia ili kutuma mauzo ya nje ya mtandao na uendelee.';

  @override
  String get appCtlResumeCheckFailed =>
      'Hatukuweza kukagua kama tayari una zamu iliyo wazi. Kama kaunta yako inaonekana inatumika, ifungue tena kutoka kwenye orodha hapa chini.';

  @override
  String get appCtlSessionEnded =>
      'Muda wako wa kuingia umeisha. Tafadhali ingia tena.';

  @override
  String get appCtlStartupFailed =>
      'OrbixPOS imeshindwa kumaliza kuwaka. Kagua anwani ya seva kwenye Mipangilio ya seva, kisha ingia. Tatizo likiendelea, sakinisha OrbixPOS upya ukiwa umechagua \"Reset this till\'s settings\".';

  @override
  String get appCtlQtyTooLarge =>
      'Idadi hiyo ni kubwa mno — mstari mmoja unaweza kubeba 9,999 tu. Kagua namba na uiandike tena.';

  @override
  String get appCtlAmountZero => 'Weka kiasi kikubwa kuliko sifuri.';

  @override
  String appCtlAmountNoPrice(String name) {
    return '$name haina bei bado, hivyo haiwezi kuuzwa kwa kiasi cha pesa.';
  }

  @override
  String appCtlAmountTooSmall(String name) {
    return '$name: kiasi hicho ni kidogo mno kuuza.';
  }

  @override
  String get regAmountToggle => '= Kiasi';

  @override
  String get regSetAmount => 'Weka kiasi';

  @override
  String appCtlWholeNumbersOnly(String unit) {
    return '$unit huuzwa kwa namba kamili tu.';
  }

  @override
  String get appCtlParkedEmpty => 'Kikapu tupu';

  @override
  String appCtlParkedMore(String first, int count) {
    return '$first + nyingine $count';
  }

  @override
  String msgSubInvoiceOpen(String invoiceNo) {
    return 'Ankara $invoiceNo bado haijalipwa.';
  }

  @override
  String msgSubInvoiceOpenTotal(
    String invoiceNo,
    String currency,
    String amount,
  ) {
    return 'Ankara $invoiceNo ($currency $amount) bado haijalipwa.';
  }

  @override
  String msgSubTrialEnds(String date) {
    return 'Kipindi cha majaribio kinaisha tarehe $date.';
  }

  @override
  String msgSubDue(String date) {
    return 'Ada ya usajili inadaiwa tarehe $date.';
  }

  @override
  String get msgSubGraceSoon =>
      'Malipo yamechelewa. Mfumo utakuwa wa kusoma tu hivi karibuni.';

  @override
  String msgSubGraceOn(String date) {
    return 'Malipo yamechelewa. Mfumo utakuwa wa kusoma tu tarehe $date.';
  }

  @override
  String get msgSubReadOnly =>
      'Ada ya usajili imechelewa, kwa hiyo mfumo ni wa kusoma tu: mauzo yamesimamishwa, lakini bado unaweza kufunga zamu. Malipo yatarudisha huduma kamili.';

  @override
  String get msgDebtEnterAmount => 'Weka kiasi anacholipa mteja.';

  @override
  String get msgDebtTenderTypes =>
      'Pokea malipo ya deni kwa taslimu, pesa kwa simu au kadi.';

  @override
  String get msgDebtKeyMobileRef =>
      'Andika kumbukumbu ya muamala wa pesa kwa simu.';

  @override
  String get msgCreditNeedsOnline =>
      'Mauzo ya mkopo na malipo ya deni yanahitaji kaunta iwe mtandaoni.';

  @override
  String get msgNoCreditAccount =>
      'Mteja huyu hana akaunti ya mkopo, kwa hiyo analipa yote.';

  @override
  String get msgAccountOnHold =>
      'Akaunti ya mteja huyu imesimamishwa. Pokea malipo yote.';

  @override
  String get msgCannotBuyOnAccount => 'Mteja huyu hawezi kununua kwa mkopo.';

  @override
  String get msgAnotherCashier => 'Keshia mwingine';

  @override
  String get msgOrderTakeaway => 'Ya kubeba';

  @override
  String msgOrderTable(String table) {
    return 'Meza $table';
  }

  @override
  String get msgModifierOptional => 'Si lazima';

  @override
  String msgModifierOptionalUpTo(int max) {
    return 'Si lazima — hadi $max';
  }

  @override
  String msgModifierChoose(int min) {
    return 'Chagua $min';
  }

  @override
  String msgModifierChooseRange(int min, int max) {
    return 'Chagua $min hadi $max';
  }

  @override
  String msgModifierChooseAny(int min) {
    return 'Chagua $min au zaidi';
  }

  @override
  String get payPickCustomerFirst => 'Chagua mteja kabla ya kukamilisha mauzo.';

  @override
  String get payRestaurantNeedsServer =>
      'Oda za mgahawa zinahitaji seva. Oda iko salama na italipwa kaunta ikirudi mtandaoni.';

  @override
  String get payAgeTitle => 'Bidhaa zenye kikomo cha umri';

  @override
  String get payAgeConfirmOrder =>
      'Oda hii ina bidhaa zenye kikomo cha umri. Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa.';

  @override
  String payAgeConfirmBasket(String kinds) {
    return 'Kikapu hiki kina bidhaa za $kinds. Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa.';
  }

  @override
  String get payAgeOverride => 'Endelea bila kukagua';

  @override
  String get payAgeVerified => 'Umri umehakikiwa';

  @override
  String get payAgeStopped => 'Mauzo yamesimamishwa: umri haujahakikiwa.';

  @override
  String payTenderedShort(String paid, String total) {
    return 'Kiasi kilicholipwa $paid ni pungufu ya jumla $total.';
  }

  @override
  String payTenderedShortSplit(String paid, String total) {
    return 'Kiasi kilicholipwa $paid ni pungufu ya jumla $total. Tumia Ongeza malipo kugawanya, au weka kiasi chote.';
  }

  @override
  String payEnterTypeAmount(String type) {
    return 'Weka kiasi cha $type, kisha Kamilisha mauzo.';
  }

  @override
  String get payNoReference =>
      'Mauzo hayajakamilika — hakuna kumbukumbu ya malipo. Bonyeza Kamilisha mauzo ukiipata.';

  @override
  String payCompApprovalDetail(String amount, String name) {
    return 'Bure (ofa) $amount kwa $name';
  }

  @override
  String get payApprovalNotApplied =>
      'Idhini hiyo haikuweza kutumika. Jaribu tena.';

  @override
  String get payBasketTooOld =>
      'Kikapu hiki ni cha zamani mno kukamilishwa. Hakuna pesa iliyotozwa — anza mauzo upya.';

  @override
  String payDiscountApprovalDetail(String amount) {
    return 'Punguzo $amount';
  }

  @override
  String payApprovedBy(String name) {
    return 'Imeidhinishwa na $name.';
  }

  @override
  String payDiscountLineDetail(String product, String amount) {
    return '$product: punguzo $amount';
  }

  @override
  String get payOnAccountTitle => 'Weka kwa mkopo?';

  @override
  String payOnAccountBodyUnknown(String customer) {
    return 'Kiasi ambacho hakijalipwa sasa kitawekwa kwenye akaunti ya $customer, kilipwe baadaye.';
  }

  @override
  String payOnAccountBody(String amount, String customer) {
    return '$amount kitawekwa kwenye akaunti ya $customer, kilipwe baadaye.';
  }

  @override
  String get payTheCustomer => 'mteja';

  @override
  String get payPutOnAccount => 'Weka kwa mkopo';

  @override
  String payCreditApprovalDetail(String customer, String amount) {
    return '$customer: $amount kwa mkopo';
  }

  @override
  String get payCustomerFallback => 'Mteja';

  @override
  String get payTheUnpaidRest => 'kiasi kilichobaki';

  @override
  String get payTitle => 'Malipo';

  @override
  String payTitleOrder(String where, String order) {
    return 'Malipo · $where · $order';
  }

  @override
  String payTitleOrderWaiter(String where, String order, String waiter) {
    return 'Malipo · $where · $order · Mhudumu: $waiter';
  }

  @override
  String payAmountDue(String currency) {
    return 'KIASI CHA KULIPA ($currency)';
  }

  @override
  String get payTotal => 'Jumla';

  @override
  String get payPaid => 'Imelipwa';

  @override
  String get payOnAccount => 'Kwa mkopo';

  @override
  String get payRemaining => 'Kilichobaki';

  @override
  String get payChange => 'Chenji';

  @override
  String get payOnAccountSwitch => 'Weka kilichobaki kwa mkopo';

  @override
  String get payOnAccountSwitchHint =>
      'Pokea sehemu ya malipo sasa, au usipokee — kilichobaki ni deni.';

  @override
  String get payNoTenders => 'Chagua kiasi cha haraka au ongeza malipo';

  @override
  String get payNoTendersArrow => 'Chagua kiasi cha haraka au ongeza malipo →';

  @override
  String get payAmbiguous =>
      'Hakuna jibu kutoka ERP, kwa hiyo hatujui kama mauzo haya yamepita. Bonyeza Rudia mauzo haya — ni salama. Kama mauzo yalisharekodiwa utapata risiti ileile, mteja hatatozwa mara ya pili.';

  @override
  String get payFinishOffline =>
      'Hakuna muunganisho — maliza mauzo haya nje ya mtandao';

  @override
  String payServerSaid(String message) {
    return 'ERP imesema: $message';
  }

  @override
  String get payNothingCharged =>
      'Hakuna pesa iliyotozwa. Rekebisha kisha jaribu tena.';

  @override
  String get payApproveCreditLimit => 'Pata idhini ya meneja kuzidi kikomo';

  @override
  String get payApproveDiscount => 'Pata idhini ya meneja kwa punguzo';

  @override
  String get payAddTender => 'Ongeza malipo';

  @override
  String get payRecording => 'Inarekodi mauzo…';

  @override
  String get payRetrySale => 'Rudia mauzo haya';

  @override
  String get payCompleteSale => 'Kamilisha mauzo';

  @override
  String get payDiscount => 'Punguzo';

  @override
  String get payRemoveDiscount => 'Ondoa punguzo';

  @override
  String get payDiscountChange => 'Badilisha';

  @override
  String payDiscountApplied(String amount) {
    return 'Punguzo limewekwa. Kiasi cha kulipa $amount.';
  }

  @override
  String get paySplitBill => 'Gawanya bili';

  @override
  String get payUnpricedNoSplit =>
      'Bidhaa moja haina bei bado, kwa hiyo jumla haijulikani. Rekebisha bei kwanza.';

  @override
  String get payExact => 'Kamili';

  @override
  String get payPercentOption => 'Asilimia (%)';

  @override
  String payAmountOption(String currency) {
    return 'Kiasi ($currency)';
  }

  @override
  String get payPercentOff => 'Asilimia ya punguzo';

  @override
  String get payAmountOff => 'Kiasi cha punguzo';

  @override
  String get payMax100 => 'Isizidi 100%.';

  @override
  String get payCompGivenToTitle => 'Bure (ofa) — amepewa';

  @override
  String get payCompName => 'Jina';

  @override
  String get payCompHint => 'Ni kwa ajili ya nani?';

  @override
  String get payMobileRefTitle => 'Kumbukumbu ya pesa kwa simu';

  @override
  String get payCardApprovalTitle => 'Namba ya idhini ya kadi';

  @override
  String payMobileRefBody(String type, String amount) {
    return '$type $amount. Andika namba ya muamala kutoka kwenye ujumbe wa malipo.';
  }

  @override
  String payCardRefBody(String type, String amount) {
    return '$type $amount. Andika namba ya idhini kutoka kwenye karatasi ya kadi, au ruka.';
  }

  @override
  String get payTxnRefRequired => 'Kumbukumbu ya muamala (lazima)';

  @override
  String get payTxnRef => 'Kumbukumbu ya muamala';

  @override
  String get payRefNotAvailable => 'Haipo';

  @override
  String get payApprovalOptional => 'Namba ya idhini (si lazima)';

  @override
  String get payCardApprovalRequired => 'Namba ya idhini ya kadi (lazima)';

  @override
  String get paySkip => 'Ruka';

  @override
  String get paySplitEnterAmounts => 'Weka kiasi kwa kila aina ya malipo.';

  @override
  String paySplitOnlyCashChange(String due) {
    return 'Taslimu pekee ndiyo hutoa chenji. Kadi, simu, hundi na bure kwa pamoja haviwezi kuzidi $due.';
  }

  @override
  String paySplitStillToPay(String amount) {
    return 'Bado kulipa: $amount.';
  }

  @override
  String get paySplitRest => 'Kilichobaki';

  @override
  String get paySplitTitle => 'Gawanya bili';

  @override
  String paySplitAmountDue(String currency) {
    return 'Kiasi cha kulipa ($currency)';
  }

  @override
  String get paySplitEntered => 'Kilichowekwa';

  @override
  String get payChangeCash => 'Chenji (taslimu)';

  @override
  String get pendingCannotReach =>
      'Imeshindikana kufikia ERP kuhakiki. Jaribu tena muunganisho ukirudi.';

  @override
  String get pendingStillGoing =>
      'Mauzo hayo bado yanapita. Subiri kidogo, kisha hakiki tena.';

  @override
  String pendingWentThroughAs(String invoice) {
    return 'Mauzo hayo yamepita kama $invoice. Hakuna kingine cha kufanya.';
  }

  @override
  String get pendingWentThrough =>
      'Mauzo hayo yamepita na risiti imetolewa. Hakuna kingine cha kufanya.';

  @override
  String get pendingDiscarded => 'Yameondolewa — hakuna pesa iliyotozwa.';

  @override
  String get pendingSettled => 'Mauzo hayo yamekamilika — hii hapa risiti.';

  @override
  String get pendingStillNoAnswer =>
      'Bado hakuna jibu kutoka ERP. Angalia muunganisho kisha jaribu tena.';

  @override
  String get pendingBasketTooOld =>
      'Kikapu hicho ni cha zamani mno kukamilishwa. Hakuna pesa iliyotozwa — anza mauzo upya.';

  @override
  String pendingAbandonDetail(String amount, String at) {
    return 'Mauzo ya $amount yaliyoanza $at.';
  }

  @override
  String get pendingNotApproved =>
      'Haijaidhinishwa — mauzo bado hayajatatuliwa.';

  @override
  String get pendingLeftUnresolved =>
      'Yameachwa bila kutatuliwa. Angalia Mauzo ya leo kabla ya kuyaingiza tena.';

  @override
  String pendingLeftUnresolvedBy(String name) {
    return 'Yameachwa bila kutatuliwa, imeidhinishwa na $name. Angalia Mauzo ya leo kabla ya kuyaingiza tena.';
  }

  @override
  String get pendingTitle => 'Mauzo ambayo hayajakamilika';

  @override
  String pendingBody(String amount, String at) {
    return 'Mauzo ya $amount yaliyoanza $at yalikatizwa kabla hatujajua kama yamepita.';
  }

  @override
  String get pendingLeaveUnresolvedEllipsis => 'Acha bila kutatua…';

  @override
  String get pendingNotNow => 'Si sasa';

  @override
  String get pendingCheckSale => 'Hakiki mauzo';

  @override
  String get pendingCheckSaleWhat =>
      'inauliza ERP kilichotokea. Inasoma tu — haitozi pesa na haiamui chochote.';

  @override
  String get pendingNotNowWhat =>
      'inaacha swali wazi. Kaunta inabaki imezuiwa hadi litatuliwe.';

  @override
  String get pendingLeaveUnresolved => 'Acha bila kutatua';

  @override
  String get pendingLeaveUnresolvedWhat =>
      'inaacha bila jibu. Inahitaji meneja, na inarekodiwa kwenye ERP.';

  @override
  String get pendingNothingRecorded => 'Hakuna kilichorekodiwa';

  @override
  String pendingNeverPostedBody(String amount) {
    return 'ERP haina mauzo yenye kumbukumbu hii, kwa hiyo mteja hakutozwa. Kikapu ($amount) bado kipo hapa.';
  }

  @override
  String get pendingCompleteAdvice =>
      'Kamilisha sasa — hili ndilo chaguo salama. Yanatumwa kwa kumbukumbu ileile, kwa hiyo hata jaribio la kwanza likifika sasa hivi, utapata risiti ileile, mteja hatatozwa mara ya pili.';

  @override
  String get pendingDiscardAdvice =>
      'Ondoa kama mteja ameondoka au hayataki tena.';

  @override
  String get pendingDiscard => 'Ondoa';

  @override
  String get pendingComplete => 'Kamilisha mauzo';

  @override
  String get offPayCannotSell => 'Haiwezekani kuuza hii nje ya mtandao';

  @override
  String get offPaySwitchWalkIn => 'Badili kwa mteja wa papo hapo';

  @override
  String get offPayEarlierUnconfirmed =>
      'Mauzo ya awali bado hayajathibitishwa';

  @override
  String offPayEarlierBody(String amount, String time) {
    return 'Mauzo ya $amount saa $time hayakupata jibu kutoka seva kabla muunganisho haujakatika. Yatahakikiwa seva ikirudi.\n\nKama mteja alishayalipia, usiyaingize tena.';
  }

  @override
  String get offPayNewSale => 'Haya ni mauzo mapya';

  @override
  String offPayEnterReference(String what) {
    return 'Weka $what.';
  }

  @override
  String get offPayAgeBody =>
      'Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa. Nje ya mtandao, ukaguzi wa umri hauwezi kurukwa.';

  @override
  String get offPayStoreFailed =>
      'Mauzo hayakuweza kuhifadhiwa kwenye kaunta hii, kwa hiyo hayajarekodiwa. Jaribu tena.';

  @override
  String get offPayTitle => 'Malipo — NJE YA MTANDAO';

  @override
  String get offPaySubtitle =>
      'Yanahifadhiwa kwenye kaunta hii na kutumwa ERP seva ikirudi. Risiti inaandikwa NJE YA MTANDAO.';

  @override
  String get offPayAmount => 'Kiasi';

  @override
  String get offPayMobileRefRequired => 'Kumbukumbu ya pesa kwa simu (lazima)';

  @override
  String offPayRef(String ref) {
    return 'Kumb. $ref';
  }

  @override
  String get offPayAddSplit => 'Ongeza malipo (gawanya)';

  @override
  String get offPaySaving => 'Inahifadhi mauzo…';

  @override
  String get offPayComplete => 'Kamilisha mauzo nje ya mtandao';

  @override
  String get acctLoadingBalance => 'Inapakia salio…';

  @override
  String get acctTakePayment => 'Pokea malipo';

  @override
  String get acctOwes => 'Anadaiwa';

  @override
  String get acctOverdue => 'Imechelewa';

  @override
  String get acctLimit => 'Kikomo';

  @override
  String get acctNoneSet => 'hakijawekwa';

  @override
  String get acctAvailable => 'Kinachopatikana';

  @override
  String get acctOnHoldBadge => 'IMESIMAMISHWA';

  @override
  String get acctChooseNamed =>
      'Chagua mteja mwenye jina ili kuona akaunti yake.';

  @override
  String get acctTitle => 'Akaunti ya mteja';

  @override
  String acctOnHoldReason(String reason) {
    return 'Imesimamishwa: $reason';
  }

  @override
  String get acctOpenShift => 'Fungua zamu ili kupokea malipo.';

  @override
  String acctPaymentRecorded(String number, String customer, String amount) {
    return 'Malipo $number yamerekodiwa. $customer sasa anadaiwa $amount.';
  }

  @override
  String get acctTheCustomer => 'Mteja';

  @override
  String get acctNoPrinter =>
      'Hakuna printa ya risiti — weka moja kwenye Mipangilio.';

  @override
  String get acctPrintFailed => 'Imeshindikana kuchapisha risiti ya malipo.';

  @override
  String get acctAmbiguous =>
      'Hakuna jibu kutoka ERP, kwa hiyo hatujui kama malipo haya yamerekodiwa. Bonyeza Pokea malipo tena — ni salama, hayatarekodiwa mara mbili.';

  @override
  String get acctDebtTitle => 'Pokea malipo ya deni';

  @override
  String acctAmountPaid(String currency) {
    return 'Kiasi kilicholipwa ($currency)';
  }

  @override
  String get acctClearsOldest =>
      'Malipo yanalipa kwanza ankara za zamani zaidi ambazo hazijalipwa. Kinachozidi deni kinabaki kwenye akaunti kama salio la mteja.';

  @override
  String get prtOfflineSale => '*** MAUZO NJE YA MTANDAO ***';

  @override
  String get prtCopy => '*** NAKALA ***';

  @override
  String get prtCustomerName => 'JINA LA MTEJA:';

  @override
  String get prtNotApplicable => 'hakuna';

  @override
  String get prtReceiptNo => 'NAMBA YA RISITI:';

  @override
  String get prtOfflineNo => 'NAMBA YA NJE YA MTANDAO:';

  @override
  String get prtReceiptDate => 'TAREHE YA RISITI:';

  @override
  String get prtReceiptTime => 'MUDA WA RISITI:';

  @override
  String get prtCashierLabel => 'KESHIA:';

  @override
  String get prtWaiterLabel => 'MHUDUMU:';

  @override
  String get prtTableOrderLabel => 'MEZA / ODA:';

  @override
  String get prtLinesNotLoaded => '(bidhaa hazijapatikana)';

  @override
  String get prtColDescription => 'Bidhaa';

  @override
  String get prtColQty => 'Idadi';

  @override
  String get prtColAmount => 'Kiasi';

  @override
  String prtLessDiscount(String amount) {
    return '  punguzo $amount';
  }

  @override
  String get prtGiftPricesHidden => '* risiti ya zawadi - bila bei *';

  @override
  String get prtTotalExclTax => 'JUMLA BILA KODI:';

  @override
  String prtTaxRate(String rate) {
    return 'KODI A-$rate';
  }

  @override
  String get prtTotalTax => 'JUMLA YA KODI:';

  @override
  String get prtTotalInclTax => 'JUMLA PAMOJA NA KODI:';

  @override
  String get prtTenderCash => 'TASLIMU';

  @override
  String get prtTenderMobileMoney => 'PESA KWA SIMU';

  @override
  String get prtTenderCheque => 'HUNDI';

  @override
  String get prtTenderCard => 'KADI';

  @override
  String get prtTenderComplimentary => 'BURE (OFA)';

  @override
  String prtGivenTo(String name) {
    return 'Imetolewa kwa: $name';
  }

  @override
  String get prtGoodsReturned => 'BIDHAA ZILIZORUDISHWA';

  @override
  String get prtChange => 'CHENJI';

  @override
  String get prtOnAccount => 'KWA MKOPO';

  @override
  String get prtCustomerSignature => 'Sahihi ya mteja:';

  @override
  String get prtThankYou => 'Asante!';

  @override
  String get prtSoldOfflineNote =>
      'Imeuzwa nje ya mtandao. ERP itarekodi mauzo haya kaunta ikiunganishwa tena.';

  @override
  String get prtReversed => '*** IMEBATILISHWA ***';

  @override
  String prtApprovedByName(String name) {
    return 'Imeidhinishwa na $name';
  }

  @override
  String get prtTestPrint => 'Jaribio la kuchapisha';

  @override
  String get prtWidth => 'Upana';

  @override
  String prtWidthCols(int cols) {
    return 'safu $cols';
  }

  @override
  String get prtDate => 'Tarehe';

  @override
  String get prtSampleItemA => 'Bidhaa ya mfano A';

  @override
  String get prtSampleItemB => 'Bidhaa ya mfano B';

  @override
  String prtTotalCurrency(String currency) {
    return 'JUMLA $currency';
  }

  @override
  String get prtAlignmentOk1 => 'Mpangilio uko sawa kama';

  @override
  String get prtAlignmentOk2 => 'kiasi kiko upande wa kulia.';

  @override
  String get prtXReadSubtitle => 'KATI YA ZAMU - SI KUFUNGA';

  @override
  String get prtSalesAllTenders => 'Mauzo (malipo yote)';

  @override
  String get prtOpeningFloat => 'Pesa ya kuanzia';

  @override
  String get prtCashSales => 'Mauzo ya taslimu';

  @override
  String prtExpectedCashCurrency(String currency) {
    return 'PESA INAYOTARAJIWA $currency';
  }

  @override
  String get prtInvoices => 'Ankara';

  @override
  String get prtXReadNoClose1 => 'X-read haifungi zamu';

  @override
  String get prtXReadNoClose2 => 'wala haifuti chochote.';

  @override
  String get prtNotFiscalBanner => '*** SI RISITI YA KODI (EFD) ***';

  @override
  String get prtZReadSubtitle => 'MWISHO WA ZAMU';

  @override
  String get prtExpectedCash => 'Pesa inayotarajiwa';

  @override
  String get prtCountedCash => 'Pesa iliyohesabiwa';

  @override
  String prtVarianceCurrency(String currency) {
    return 'TOFAUTI $currency';
  }

  @override
  String get prtDrawerExact => 'Droo iko sawa kabisa.';

  @override
  String prtDrawerOver(String amount) {
    return 'Droo ina ZIADA ya $amount.';
  }

  @override
  String prtDrawerShort(String amount) {
    return 'Droo ina PUNGUFU ya $amount.';
  }

  @override
  String get prtSummary => 'MUHTASARI';

  @override
  String get prtGrossSales => 'Mauzo yote';

  @override
  String get prtDiscounts => 'Punguzo';

  @override
  String get prtNetSales => 'Mauzo halisi';

  @override
  String get prtOfWhichVat => 'ikiwemo VAT';

  @override
  String get prtTransactions => 'Miamala';

  @override
  String prtVoidedSales(int count) {
    return 'Mauzo yaliyofutwa ($count)';
  }

  @override
  String prtReturnsCount(int count) {
    return 'Marejesho ($count)';
  }

  @override
  String get prtCategories => 'MAKUNDI';

  @override
  String get prtDepartments => 'IDARA';

  @override
  String get prtTeamMembers => 'WAFANYAKAZI';

  @override
  String get prtReprintBanner => '*** NAKALA ***';

  @override
  String get prtSameFigures => 'Takwimu ni sawa na za awali.';

  @override
  String get prtCashierSign => 'Keshia ______________________';

  @override
  String get prtManagerSign => 'Meneja ______________________';

  @override
  String get prtItemsSoldTitle => 'BIDHAA ZILIZOUZWA';

  @override
  String get prtProvisional => 'YA MUDA - HESABU HAIJAFUNGWA';

  @override
  String get prtSessionReport => 'RIPOTI YA ZAMU';

  @override
  String get prtTill => 'Kaunta';

  @override
  String get prtNothingSold => 'Hakuna kilichouzwa.';

  @override
  String get prtLines => 'Mistari';

  @override
  String get prtNetOfReturns =>
      'Baada ya kutoa bidhaa zilizorejeshwa katika zamu hii.';

  @override
  String get prtSession => 'Zamu';

  @override
  String get prtCashier => 'Keshia';

  @override
  String get prtOpened => 'Ilifunguliwa';

  @override
  String get prtClosed => 'Ilifungwa';

  @override
  String get prtReconciled => 'Hesabu ilifungwa';

  @override
  String get prtPrinted => 'Imechapishwa';

  @override
  String get prtPayouts => 'Pesa iliyotolewa droo';

  @override
  String get prtFloatAdded => 'Pesa iliyoongezwa droo';

  @override
  String get prtSafeDrops => 'Pesa iliyowekwa sefuni';

  @override
  String get prtCountedSystem => 'ILIYOHESABIWA NA YA MFUMO';

  @override
  String get prtCounted => 'Iliyohesabiwa';

  @override
  String get prtSystem => 'Kwenye mfumo';

  @override
  String get prtDifference => 'Tofauti';

  @override
  String get prtSlipTakeaway => 'YA KUBEBA';

  @override
  String prtSlipTable(String table) {
    return 'MEZA $table';
  }

  @override
  String get prtSlipVoid => 'IMEFUTWA - USIANDAE';

  @override
  String get prtSlipReprint => 'NAKALA';

  @override
  String get prtSlipVoided => 'Imefutwa';

  @override
  String prtSlipRound(int round) {
    return 'Awamu $round';
  }

  @override
  String prtSlipGuests(int count) {
    return 'Wageni $count';
  }

  @override
  String get prtSlipBy => 'Imetumwa na';

  @override
  String prtSlipCourse(int course) {
    return '-- MLO $course --';
  }

  @override
  String prtSlipReason(String reason) {
    return 'Sababu: $reason';
  }

  @override
  String get prtBillTakeaway => 'Ya kubeba';

  @override
  String prtBillTable(String table) {
    return 'Meza $table';
  }

  @override
  String get prtBillNotReceipt => 'BILI - SI RISITI';

  @override
  String prtBillReprint(int count) {
    return 'NAKALA $count';
  }

  @override
  String get prtBillCustomer => 'Mteja';

  @override
  String get prtBillGuests => 'Wageni';

  @override
  String get prtBillServedBy => 'Mhudumu';

  @override
  String get prtBillNet => 'Bila VAT';

  @override
  String get prtBillPayAtCashier => 'Tafadhali lipia kwa keshia.';

  @override
  String get prtBillReceiptAfter1 => 'Risiti yako itachapishwa';

  @override
  String get prtBillReceiptAfter2 => 'baada ya malipo.';

  @override
  String get prtPaymentReceipt => '*** RISITI YA MALIPO ***';

  @override
  String get prtPaymentReceiptCopy => '** RISITI YA MALIPO - NAKALA **';

  @override
  String get prtDateLabel => 'TAREHE:';

  @override
  String get prtTimeLabel => 'MUDA:';

  @override
  String get prtAmountPaid => 'KIASI KILICHOLIPWA:';

  @override
  String get prtPaidBy => 'NJIA YA MALIPO:';

  @override
  String get prtReference => 'KUMBUKUMBU:';

  @override
  String get prtAppliedTo => 'IMELIPIA:';

  @override
  String get prtInvoice => 'Ankara';

  @override
  String get prtKeptAsCredit => 'IMEBAKI KAMA SALIO:';

  @override
  String get prtBalanceOwed => 'DENI LILILOBAKI:';

  @override
  String get prtNotFiscal => 'Si risiti ya kodi (EFD).';

  @override
  String get prtRefund => '*** MAREJESHO ***';

  @override
  String get prtRefundCopy => '*** MAREJESHO - NAKALA ***';

  @override
  String get prtRefundNo => 'NAMBA YA MAREJESHO:';

  @override
  String get prtOriginalReceipt => 'RISITI YA AWALI:';

  @override
  String get prtApprovedByLabel => 'IMEIDHINISHWA NA:';

  @override
  String get prtNoItems => '(hakuna bidhaa)';

  @override
  String get prtTotalRefunded => 'JUMLA ILIYOREJESHWA:';

  @override
  String get prtRefundedIn => 'IMEREJESHWA KWA:';

  @override
  String get prtDamaged => '(Imeharibika)';

  @override
  String get prtExchange => 'Mabadilishano';

  @override
  String get prtNewReceipt => 'RISITI MPYA:';

  @override
  String get prtNewTotal => 'JUMLA MPYA:';

  @override
  String get prtCashGiven => 'TASLIMU ALIYOPEWA:';

  @override
  String get prtReasonLabel => 'SABABU:';

  @override
  String prtSlipPrintFailed(String station) {
    return 'Imeshindwa kuchapisha oda ya $station.';
  }

  @override
  String get prtNoReceiptPrinter =>
      'Hakuna printa ya risiti — iweke kwenye Mipangilio.';

  @override
  String get prtBillPrintFailed => 'Imeshindwa kuchapisha bili.';

  @override
  String prtStationNoPrinter(String station) {
    return '$station haina printa kwenye kifaa hiki wala kwenye ERP. Chagua printa hapa, au weka anwani yake ya mtandao kwenye ERP.';
  }

  @override
  String get prtStationTestBy => 'Jaribio la printa';

  @override
  String get prtStationTestItem => 'Jaribio la kuchapisha';

  @override
  String prtAgentRetrying(String station, String order) {
    return '$station: $order haijachapishwa — inajaribu tena';
  }

  @override
  String prtAgentPrinted(String station, String where, String order) {
    return '$station: $where · $order';
  }

  @override
  String prtAgentPrintedVoid(String station, String where, String order) {
    return 'IMEFUTWA $station: $where · $order';
  }

  @override
  String get uiSlowConnection => 'Mtandao uko polepole — bado tunasubiri ERP…';

  @override
  String uiBranchFallback(String branch) {
    return 'Unatumia tawi $branch — hatukuweza kuthibitisha tawi lako la kawaida. Hakikisha ni sahihi kabla ya kuuza.';
  }

  @override
  String get uiDismiss => 'Ondoa';

  @override
  String get uiPinEnterYourPin => 'Weka PIN yako';

  @override
  String uiPinDigitsEntered(int count) {
    return 'Tarakimu $count kati ya 4 zimewekwa';
  }

  @override
  String get uiPinUsePassword => 'Tumia nenosiri badala yake';

  @override
  String get uiCategoryAll => 'Zote';

  @override
  String get uiKeyBackspace => 'Futa nyuma';

  @override
  String get uiKeyLetters => 'Herufi';

  @override
  String get uiKeyShift => 'Herufi kubwa';

  @override
  String get uiKeySymbols => 'Alama';

  @override
  String get uiKeySpace => 'Nafasi';

  @override
  String get uiKeySpaceCap => 'nafasi';

  @override
  String get uiKeyEnter => 'Ingiza';

  @override
  String get regRestaurantOfflineTitle => 'Oda za mgahawa zinahitaji seva';

  @override
  String get regRestaurantOfflineBody =>
      'Meza, oda za jikoni na baa, na bili zinahifadhiwa kwenye seva, kwa hiyo haziwezi kushughulikiwa kaunta ikiwa nje ya mtandao. Oda zilizo wazi ziko salama — hakuna kinachopotea — na zitapigiwa bili kama kawaida kaunta ikirudi mtandaoni.';

  @override
  String get regUseQuickSale => 'Tumia kaunta ya mauzo ya haraka';

  @override
  String get regRestaurantOnlyOffline =>
      'Kaunta hii ni ya mgahawa tu, kwa hiyo haiwezi kuuza hadi irudi mtandaoni.';

  @override
  String get regChipSession => 'Zamu';

  @override
  String get regChipWaiter => 'Mhudumu';

  @override
  String get regChipOrdersOnly => 'Oda tu';

  @override
  String get regChipKitchenPrinter => 'Printa ya jikoni';

  @override
  String get regChipPrintsSlips => 'Inachapisha oda';

  @override
  String get regShiftClosedTitle => 'Zamu imefungwa';

  @override
  String get regShiftClosedBody =>
      'Hakuna kinachoweza kuuzwa tena kwenye zamu hii. Funga hesabu yake kwenye menyu ya zamu, kisha fungua zamu mpya.';

  @override
  String get regShiftDoneBody =>
      'Zamu hii imefungwa na hesabu yake imekamilika. Fungua zamu mpya ili kuuza tena.';

  @override
  String get regShiftNew => 'Fungua zamu mpya';

  @override
  String get regShiftNotPaid =>
      'Hayajalipwa - yaingizwe upya kwenye zamu ijayo:';

  @override
  String regShiftHeldSale(String what) {
    return 'Yamesubirishwa: $what';
  }

  @override
  String get regSessionMenu => 'Menyu ya zamu';

  @override
  String get regFinishBeforeSwitch =>
      'Maliza au futa mauzo ya sasa kabla ya kubadilisha aina ya kaunta.';

  @override
  String get regChangeMode => 'Badilisha aina ya kaunta';

  @override
  String get regVariantChoose => 'Aina kadhaa';

  @override
  String get regVariantNone =>
      'Hakuna ya namna hiyo. Badilisha chaguo hapo juu.';

  @override
  String get regSellBy => 'Uza kwa';

  @override
  String regUnitBase(String code) {
    return '$code · kipimo cha msingi';
  }

  @override
  String regUnitPerPack(String code, String factor) {
    return '$code · $factor kwa pakiti';
  }

  @override
  String get regOfflineWalkInOnly =>
      'Mauzo nje ya mtandao ni kwa mteja wa papo hapo tu.';

  @override
  String regPricesNotUpdated(String name) {
    return 'Imeshindikana kubadilisha bei za $name — angalia muunganisho. Mauzo yatatozwa kwa bei yake.';
  }

  @override
  String get regCustomer => 'Mteja';

  @override
  String get regCustomerSearchHint => 'Tafuta jina / namba / simu…';

  @override
  String regCodeWalkIn(String code) {
    return '$code · Papo hapo';
  }

  @override
  String get dashMobileMoney => 'Pesa kwa simu';

  @override
  String get dashTitle => 'Dashibodi ya mauzo';

  @override
  String dashTitleBranch(String branch) {
    return 'Dashibodi ya mauzo · $branch';
  }

  @override
  String get dashToday => 'Leo';

  @override
  String get dashYesterday => 'Jana';

  @override
  String get dashLast7Days => 'Siku 7 zilizopita';

  @override
  String get dashThisMonth => 'Mwezi huu';

  @override
  String get dashChooseDates => 'Chagua tarehe…';

  @override
  String get dashNoSales => 'Hakuna mauzo katika tarehe hizi.';

  @override
  String dashSalesCurrency(String currency) {
    return 'Mauzo ($currency)';
  }

  @override
  String get dashNumberOfSales => 'Idadi ya mauzo';

  @override
  String get dashAverageSale => 'Wastani wa mauzo';

  @override
  String get dashByDay => 'Kwa siku';

  @override
  String dashDaySales(int count) {
    return 'mauzo $count';
  }

  @override
  String get dashByPaymentType => 'Kwa aina ya malipo';

  @override
  String get dashByDepartment => 'Kwa idara';

  @override
  String dashDeptItems(int count) {
    return 'bidhaa $count';
  }

  @override
  String addProdUnroutedProblem(String department, String error) {
    return '\"$department\" itachapishwa kwenye kituo cha kawaida hadi meneja aiweke kwenye Restaurant Setup ($error)';
  }

  @override
  String get addProdNoPriceListProblem =>
      'hakuna orodha ya bei iliyopatikana, kwa hiyo bado haina bei';

  @override
  String addProdPriceNotSaved(String error) {
    return 'bei haikuhifadhiwa ($error)';
  }

  @override
  String addProdBarcodeNotSaved(String error) {
    return 'barcode haikuhifadhiwa ($error)';
  }

  @override
  String addProdWasAdded(String name) {
    return '$name imeongezwa';
  }

  @override
  String addProdProblemsBody(String problems) {
    return 'Lakini $problems. Rekebisha kwenye ERP chini ya Products.';
  }

  @override
  String get addProdProblemsJoin => ', na ';

  @override
  String get addProdDefaultStation => 'kituo cha kawaida';

  @override
  String addProdNoDeptPrintsAt(String station) {
    return 'Hakuna idara: oda zinachapishwa kwenye $station.';
  }

  @override
  String addProdOrdersPrintAt(String station) {
    return 'Oda zinachapishwa kwenye $station, kama bidhaa nyingine za idara hii. Kubadilisha, tumia Restaurant Setup kwenye ERP.';
  }

  @override
  String get addProdPrintsAt => 'Inachapishwa kwenye';

  @override
  String get addProdNewDeptChoose =>
      'Idara mpya: chagua mahali oda zake zitachapishwa.';

  @override
  String get addProdNoPriceListNote =>
      'Hakuna orodha ya bei kwenye ERP: bidhaa itaongezwa bila bei.';

  @override
  String addProdPriceVatIncluded(String currency) {
    return 'Bei ya kuuza kwa $currency, VAT imejumuishwa.';
  }

  @override
  String addProdPriceBeforeVat(String currency) {
    return 'Bei ya kuuza kwa $currency, kabla ya VAT.';
  }

  @override
  String get addProdTitle => 'Ongeza bidhaa';

  @override
  String get addProdName => 'Jina';

  @override
  String get addProdSellingPrice => 'Bei ya kuuza';

  @override
  String get addProdDepartment => 'Idara';

  @override
  String get addProdDepartmentHint => 'mf. Vinywaji';

  @override
  String get addProdSoldBy => 'Inauzwa kwa';

  @override
  String get addProdChargeVat => 'Toza VAT';

  @override
  String get addProdStandardRate => 'Kiwango cha kawaida';

  @override
  String get addProdExempt => 'Imesamehewa';

  @override
  String get addProdTrackStock => 'Fuatilia stoku';

  @override
  String get addProdTrackStockHint =>
      'Zima kwa huduma au bidhaa zinazotengenezwa kwa oda';

  @override
  String get addProdBarcodeOptional => 'Barcode (si lazima)';

  @override
  String get addProdCodeOptional => 'Namba ya bidhaa (si lazima)';

  @override
  String get addProdCodeHint => 'Ukiacha wazi, ERP itaweka namba';

  @override
  String get addProdAddProduct => 'Ongeza bidhaa';

  @override
  String regOnlySoldIn(String name, String unit) {
    return '$name inauzwa kwa $unit tu.';
  }

  @override
  String regPriceLabelEmpty(String name) {
    return 'Lebo ya $name haina bei. Pima tena, au weka kwa mkono.';
  }

  @override
  String regPriceLabelWholeUnit(String name, String unit) {
    return '$name inauzwa kwa $unit nzima, hivyo lebo yake ya bei haiwezi kutumika. Weka idadi.';
  }

  @override
  String regNoItemFound(String query) {
    return 'Hakuna bidhaa ya \"$query\".';
  }

  @override
  String regNoItemYet(String query) {
    return 'Hakuna bidhaa yenye jina \"$query\". Bonyeza Enter kuitafuta kama barcode.';
  }

  @override
  String regNoMatch(String query) {
    return 'Hakuna kinacholingana na \"$query\".';
  }

  @override
  String get regOutOfStockTag => 'imeisha';

  @override
  String regOnlyLeft(String qty) {
    return 'zimebaki $qty tu';
  }

  @override
  String get regAddItemFirst => 'Ongeza bidhaa kwanza.';

  @override
  String get regSelectCustomer => 'Chagua mteja';

  @override
  String get regWalkIn => 'Mteja wa papo hapo';

  @override
  String regTotalCurrency(String currency) {
    return 'Jumla ($currency)';
  }

  @override
  String get regPreviewNote => 'Jumla ya mwisho huhakikiwa wakati wa malipo';

  @override
  String get regPayKey => 'LIPA  ·  F12';

  @override
  String get regPay => 'LIPA';

  @override
  String pharmNoUsableUnit(String name) {
    return '$name: hakuna kipimo kinachotumika.';
  }

  @override
  String get pharmSearchHintKeys => 'Skani au tafuta dawa…  (F2)';

  @override
  String get pharmSearchHint => 'Skani au tafuta dawa…';

  @override
  String get pharmPatient => 'Mgonjwa';

  @override
  String get pharmPrescriber => 'Daktari';

  @override
  String get pharmEmpty => 'Skani au tafuta ili kutoa dawa';

  @override
  String get pharmItems => 'Bidhaa';

  @override
  String get pharmLines => 'Mistari';

  @override
  String regNothingInCategory(String category) {
    return 'Bado hakuna bidhaa kwenye $category.';
  }

  @override
  String regNoUsableUnitConfigured(String name) {
    return '$name: hakuna kipimo kinachotumika kilichowekwa.';
  }

  @override
  String get regSelectLineFirst => 'Chagua mstari kwanza.';

  @override
  String get regNoDiscountOffline =>
      'Punguzo haliwezi kutolewa kaunta ikiwa nje ya mtandao.';

  @override
  String get regHoldFailed =>
      'Imeshindikana kuweka mauzo haya kando kwenye kaunta hii. Yamalize au uyafute.';

  @override
  String get regOnHold =>
      'Mauzo yamewekwa kando. Bonyeza Rudisha mteja akirudi.';

  @override
  String get regHoldOrFinishFirst =>
      'Weka kando au maliza mauzo ya sasa kwanza.';

  @override
  String get regNoSalesOnHold => 'Hakuna mauzo yaliyowekwa kando.';

  @override
  String regItemsNotRestored(int count) {
    return 'Bidhaa $count hazikuweza kurudishwa — kipimo chake hakipo tena. Ziskani tena.';
  }

  @override
  String get regKeyQty => 'Idadi';

  @override
  String get regKeyUnit => 'Kipimo';

  @override
  String get regKeyVoidLine => 'Futa mstari';

  @override
  String get regHold => 'Weka kando';

  @override
  String get regRecall => 'Rudisha';

  @override
  String regRecallCount(int count) {
    return 'Rudisha ($count)';
  }

  @override
  String get regKeyPay => 'Lipa';

  @override
  String get regHideNumberPad => 'Ficha vitufe vya namba';

  @override
  String get regNumberPad => 'Vitufe vya namba';

  @override
  String regPayLines(int count) {
    return 'LIPA · mistari $count';
  }

  @override
  String get regDiscLabel => 'Punguzo ';

  @override
  String get regUndoVoid => 'Rudisha mstari';

  @override
  String get regVoid => 'Futa';

  @override
  String get regSearchHintKeys =>
      'Skani barcode au tafuta kwa namba / jina…  (F2)';

  @override
  String get regSearchHint => 'Skani barcode au tafuta kwa namba / jina…';

  @override
  String get regColCode => 'Namba';

  @override
  String get regColItem => 'Bidhaa';

  @override
  String get regColPrice => 'Bei';

  @override
  String get regColDisc => 'Punguzo';

  @override
  String get regColTotal => 'Jumla';

  @override
  String get regEmptyGrid => 'Skani au tafuta ili kuongeza bidhaa';

  @override
  String get regNoPrice => 'hakuna bei';

  @override
  String get regOutOfStock => 'Imeisha';

  @override
  String regQtyAvailable(String qty) {
    return '$qty zinapatikana';
  }

  @override
  String regQtyInStock(String qty) {
    return '$qty kwenye stoku';
  }

  @override
  String get regSetDiscountFirst => 'Weka punguzo kwenye mstari kwanza.';

  @override
  String regDiscountApprovalDetail(
    String name,
    String amount,
    String currency,
  ) {
    return '$name: punguzo $amount $currency';
  }

  @override
  String regApprovedBy(String name) {
    return 'Imeidhinishwa na $name.';
  }

  @override
  String regTotalCaps(String currency) {
    return 'JUMLA ($currency)';
  }

  @override
  String regLinesItems(int lines, num count, String items) {
    String _temp0 = intl.Intl.pluralLogic(
      lines,
      locale: localeName,
      other: 'mistari $lines',
      one: 'mstari 1',
    );
    String _temp1 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'bidhaa $items',
    );
    return '$_temp0 · $_temp1';
  }

  @override
  String get regQtyToggleKeys => '× Idadi  F4';

  @override
  String get regQtyToggle => '× Idadi';

  @override
  String get regDiscToggle => '− Punguzo';

  @override
  String regDiscountApprovedBy(String name) {
    return 'Punguzo limeidhinishwa na $name';
  }

  @override
  String get regApproveDiscount => 'Idhinisha punguzo…';

  @override
  String get regSetQty => 'Weka idadi';

  @override
  String get regSetDisc => 'Weka punguzo';

  @override
  String get regSalesOnHold => 'Mauzo yaliyowekwa kando';

  @override
  String regHeldAt(String who, String time) {
    return '$who · imewekwa kando saa $time';
  }

  @override
  String restDlgGuestsTitle(String table) {
    return 'Meza $table — wageni wangapi?';
  }

  @override
  String get restDlgSkip => 'Ruka';

  @override
  String restDlgCustomerNameTitle(String where) {
    return '$where — jina la mteja';
  }

  @override
  String get restDlgCustomerNameLabel => 'Jina la mteja (si lazima)';

  @override
  String get restDlgCustomerNameHint => 'Mtu au kampuni';

  @override
  String get restDlgHideKeys => 'Ficha kibodi';

  @override
  String get restDlgShowKeys => 'Kibodi ya skrini';

  @override
  String restDlgTableTitle(String table) {
    return 'Meza $table';
  }

  @override
  String restDlgOrderAtTableSub(String waiter, int count) {
    return '$waiter · bidhaa $count';
  }

  @override
  String restDlgOrderAtTableSubBilled(String waiter, int count) {
    return '$waiter · bidhaa $count · bili imechapishwa';
  }

  @override
  String get restDlgNewOrderAtTable => 'Oda mpya kwenye meza hii';

  @override
  String restDlgVoidTitle(String product) {
    return 'Futa $product';
  }

  @override
  String restDlgVoidSentTo(String station) {
    return 'Hii tayari imeagizwa kwa $station. Karatasi ya VOID itachapishwa huko.';
  }

  @override
  String get restDlgVoidSentKitchen =>
      'Hii tayari imeagizwa jikoni. Karatasi ya VOID itachapishwa huko.';

  @override
  String get restDlgHowMany => 'Ngapi?';

  @override
  String restDlgOfTotal(String total) {
    return ' kati ya $total';
  }

  @override
  String get restDlgVoidReasonChangedMind => 'Mteja amebadili mawazo';

  @override
  String get restDlgVoidReasonWrongItem => 'Bidhaa si sahihi';

  @override
  String get restDlgVoidReasonOutOfStock => 'Imeisha';

  @override
  String get restDlgReason => 'Sababu';

  @override
  String get restDlgKeepIt => 'Usifute';

  @override
  String get restDlgVoid => 'Futa';

  @override
  String restDlgCancelOrderTitle(String number) {
    return 'Ghairi $number?';
  }

  @override
  String get restDlgCancelSomeSent =>
      'Baadhi ya bidhaa zilishatumwa. Karatasi za VOID zitachapishwa jikoni na baa.';

  @override
  String get restDlgCancelNothingSent =>
      'Hakuna kilichotumwa bado, kwa hiyo hakuna kilichoandaliwa.';

  @override
  String get restDlgKeepOrder => 'Endelea na oda';

  @override
  String get restDlgCancelOrder => 'Ghairi oda';

  @override
  String restDlgNotSentTitle(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Bidhaa $count bado hazijatumwa',
      one: 'Bidhaa 1 bado haijatumwa',
    );
    return '$_temp0';
  }

  @override
  String get restDlgSendFirstBodyBill =>
      'Zitume jikoni na baa kabla ya kuchapisha bili? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa.';

  @override
  String get restDlgSendFirstBodyPay =>
      'Zitume jikoni na baa kabla ya kupokea malipo? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa.';

  @override
  String restDlgSendFirstBodyOther(String doing) {
    return 'Zitume jikoni na baa kabla ya: $doing? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa.';
  }

  @override
  String get restDlgSkipSendBill => 'Chapisha bili bila kutuma';

  @override
  String get restDlgSkipSendPay => 'Pokea malipo bila kutuma';

  @override
  String restDlgSkipSendOther(String doing) {
    return '$doing bila kutuma';
  }

  @override
  String get restDlgSendFirst => 'Tuma kwanza';

  @override
  String get restDlgSlipsNotPrinted => 'Baadhi ya karatasi hazikuchapishwa';

  @override
  String get restDlgSlipsNotPrintedBody =>
      'Oda IMETUMWA — karatasi tu ndiyo haipo. Chapisha tena, au waambie wa kituo hicho kwa mdomo.';

  @override
  String get restDlgPrinted => 'Imechapishwa.';

  @override
  String get restDlgBill => 'Bili';

  @override
  String restDlgNotPrinted(String error) {
    return 'Haikuchapishwa: $error';
  }

  @override
  String get restDlgPrintAgain => 'Chapisha tena';

  @override
  String get restDlgCourse => 'Mlo';

  @override
  String get restDlgCourseStarters => '1 · Vitangulizi/Vinywaji';

  @override
  String get restDlgCourseMains => '2 · Chakula kikuu';

  @override
  String get restDlgCourseDessert => '3 · Kitindamlo';

  @override
  String get restDlgHold => 'Shikilia — tuma nikiagiza';

  @override
  String get restDlgKitchenNote => 'Maelezo kwa jikoni (si lazima)';

  @override
  String restDlgChooseGroup(String group) {
    return 'Chagua $group';
  }

  @override
  String get restDlgFireWhichCourse => 'Agiza mlo upi?';

  @override
  String restDlgCourseN(String course) {
    return 'Mlo $course';
  }

  @override
  String get restDlgSplitTitle =>
      'Gawanya bili — hamisha bidhaa kwenda bili mpya';

  @override
  String restDlgSplitMove(String count) {
    return 'Hamisha $count kwenda bili mpya';
  }

  @override
  String get restDlgMergeTitle => 'Unganisha oda nyingine na hii';

  @override
  String get restDlgMergeNone =>
      'Hakuna oda nyingine iliyo wazi katika tawi hili.';

  @override
  String restDlgMergeSub(int count, String waiter) {
    return 'Bidhaa $count · $waiter';
  }

  @override
  String get restDlgMoveToTable => 'Hamishia meza nyingine';

  @override
  String get restDlgSettingsTitle => 'Mipangilio ya mgahawa — kifaa hiki';

  @override
  String get restDlgPromptOff => 'Usiulize';

  @override
  String get restDlgPromptOffDetail =>
      'Oda zinaenda kwa aliyeingia kwenye kaunta hii.';

  @override
  String get restDlgPromptNewOrder => 'Uliza kabla ya oda mpya';

  @override
  String get restDlgPromptNewOrderDetail =>
      'Mhudumu anagusa jina lake na kuandika nenosiri kabla ya kufungua meza au oda ya kubeba; kaunta inamkumbuka kwa dakika 3 bila shughuli.';

  @override
  String get restDlgPromptEveryTable => 'Uliza kila meza inapofunguliwa';

  @override
  String get restDlgPromptEveryTableDetail =>
      'Jina na nenosiri kila unapogusa meza, oda ya kubeba au oda. Hakuna kinachokumbukwa; keshia pia anathibitisha kwa nenosiri lake.';

  @override
  String get restDlgTeamService =>
      'Huduma ya pamoja — mhudumu yeyote anahudumia meza yoyote';

  @override
  String get restDlgTeamServiceDetail =>
      'Ikizimwa: meza ni ya mhudumu anayeihudumia; wahudumu wengine wanaiona lakini hawawezi kuibadilisha, na meneja ndiye anaihamishia kwa mhudumu mwingine.';

  @override
  String get restDlgRestaurantOnly => 'Mgahawa tu — kaunta hii';

  @override
  String get restDlgRestaurantOnlyDetail =>
      'Kaunta hii inaonyesha rejista ya Mgahawa tu: Supermarket na Pharmacy zimefichwa kwa kila anayeingia hapa.';

  @override
  String get restDlgPrintersSection => 'Printa za jikoni na baa';

  @override
  String get restDlgNoStations =>
      'Hakuna vituo vilivyowekwa kwa tawi hili. Meneja anaviongeza kwenye ERP (Point of Sale → Restaurant Setup).';

  @override
  String get restDlgTest => 'Jaribu';

  @override
  String get restDlgPrinter => 'Printa';

  @override
  String get restDlgNoneOnDevice => 'Hakuna kwenye kifaa hiki';

  @override
  String restDlgNetworkPrinter(String address) {
    return 'Mtandao — $address';
  }

  @override
  String restDlgThisDevicePrinter(String printer) {
    return 'Kifaa hiki — $printer';
  }

  @override
  String get restDlgPaper => 'Karatasi';

  @override
  String restDlgPrintAllHere(String station) {
    return 'Chapisha karatasi ZOTE za $station hapa, kutoka kila kaunta';
  }

  @override
  String get restDlgPrintAllHereDetail =>
      'Kwa kompyuta ambayo printa ya kituo imechomekwa. Iache OrbixPOS wazi kwenye kompyuta hiyo.';

  @override
  String restDlgTestSent(String station) {
    return 'Jaribio limetumwa kwa $station.';
  }

  @override
  String restDlgSummaryAgent(String station, String printer) {
    return 'Kifaa hiki kinachapisha kila karatasi ya $station, kutoka kaunta zote, kwenye \"$printer\".';
  }

  @override
  String restDlgSummaryLocal(String printer) {
    return 'Karatasi zinazotumwa kutoka kifaa hiki zinachapishwa kwenye \"$printer\".';
  }

  @override
  String restDlgSummaryNetwork(String address) {
    return 'Inachapisha kwenye printa ya mtandao $address.';
  }

  @override
  String restDlgSummaryNone(String station) {
    return 'Hakuna printa kutoka hapa: karatasi zinaenda kwa kifaa kinachochapisha $station (OrbixPOS kwenye kompyuta ya jikoni) na kwenye Kitchen Display.';
  }

  @override
  String get waiterSignInTitle => 'Nani anahudumia?';

  @override
  String get waiterSignInHelpTyped =>
      'Mhudumu, ingia kwa jina lako la mtumiaji na nenosiri lako.';

  @override
  String get waiterSignInHelpTiles =>
      'Mhudumu, gusa jina lako kisha andika nenosiri lako.';

  @override
  String get waiterSearch => 'Tafuta wahudumu';

  @override
  String get waiterUsername => 'Jina la mtumiaji';

  @override
  String get waiterPassword => 'Nenosiri';

  @override
  String get waiterSignIn => 'Ingia';

  @override
  String get waiterNext => 'Endelea';

  @override
  String get waiterPinNotAccepted => 'PIN hiyo haikukubaliwa.';

  @override
  String get waiterSignInNotAccepted => 'Kuingia huko hakukukubaliwa.';

  @override
  String get waiterAll => 'Wote';

  @override
  String get waiterNoMatch => 'Hakuna mhudumu anayelingana.';

  @override
  String waiterSignInAs(String name) {
    return 'Ingia kama $name';
  }

  @override
  String get waiterAllWaiters => 'Wahudumu wote';

  @override
  String waiterStartingWith(String letter) {
    return 'Wahudumu wanaoanza na $letter';
  }

  @override
  String restRegWaiterServing(String name) {
    return '$name anahudumia.';
  }

  @override
  String restRegCashierTile(String name) {
    return '$name (keshia)';
  }

  @override
  String restRegServedByToast(String waiter) {
    return 'Inahudumiwa na $waiter. Muombe meneja akuhamishie meza hii (Zaidi → Hamisha).';
  }

  @override
  String restRegNoUsableUnit(String product) {
    return '$product: hakuna kipimo kinachotumika.';
  }

  @override
  String restRegCourseSent(int course) {
    return 'Mlo $course umetumwa';
  }

  @override
  String get restRegSent => 'Imetumwa';

  @override
  String restRegSentNoPrinter(String action) {
    return '$action. Hakuna printa ya jikoni au baa iliyowekwa kwa tawi hili.';
  }

  @override
  String restRegNotPrintedOne(String action, String stations) {
    return '$action, lakini $stations haikuchapishwa: hakuna printa iliyochaguliwa kwenye kaunta hii. Chagua moja kwenye Restaurant > Mipangilio, kisha chapisha tena.';
  }

  @override
  String restRegNotPrintedMany(String action, String stations) {
    return '$action, lakini $stations hazikuchapishwa: hakuna printa iliyochaguliwa kwenye kaunta hii. Chagua moja kwenye Restaurant > Mipangilio, kisha chapisha tena.';
  }

  @override
  String restRegSentTo(String action, String stations) {
    return '$action kwa $stations.';
  }

  @override
  String get restRegListAnd => ' na ';

  @override
  String get restRegNothingSent => 'Bado hakuna kilichotumwa kwa oda hii.';

  @override
  String get restRegReprinted => 'Imechapishwa tena';

  @override
  String get restRegAddItemFirst => 'Ongeza bidhaa kwanza.';

  @override
  String restRegBillPrinted(String amount) {
    return 'Bili imechapishwa: $amount.';
  }

  @override
  String get restRegVoidSent => 'Taarifa ya kufuta imetumwa';

  @override
  String restRegCancelDetail(String order, String reason) {
    return 'Ghairi $order — $reason';
  }

  @override
  String restRegOrderCancelled(String order) {
    return '$order imeghairiwa.';
  }

  @override
  String get restRegNothingToSplit =>
      'Kuna bidhaa moja tu — hakuna cha kugawanya.';

  @override
  String restRegMovedToNewCheck(String order) {
    return 'Zimehamishiwa bili mpya, $order. Ifungue kutoka ukumbini.';
  }

  @override
  String restRegMerged(String other, String order) {
    return '$other imeunganishwa na $order.';
  }

  @override
  String get restRegNoOtherWaiters =>
      'Bado hakuna wahudumu wengine kwenye kaunta hii. Wataonekana baada ya mtu kuingia humo.';

  @override
  String restRegMoveToWhichWaiter(String where) {
    return 'Hamisha $where kwa mhudumu yupi?';
  }

  @override
  String restRegNowServedBy(String where, String name) {
    return '$where sasa inahudumiwa na $name.';
  }

  @override
  String restRegMovedToTable(String table) {
    return 'Imehamishiwa meza $table.';
  }

  @override
  String get restRegTabMenu => 'Menyu';

  @override
  String restRegTabOrder(int count) {
    return 'Oda ($count)';
  }

  @override
  String get restRegFloor => 'Ukumbi';

  @override
  String get restRegSignOut => 'Toka';

  @override
  String get restRegPrintingFor => 'Inachapisha kwa';

  @override
  String get restRegAllTills => 'kaunta zote';

  @override
  String get restRegSettings => 'Mipangilio';

  @override
  String get restRegNewTakeaway => 'Oda mpya ya kubeba';

  @override
  String get restRegTables => 'Meza';

  @override
  String restRegOrdersCount(int count) {
    return 'Oda ($count)';
  }

  @override
  String get restRegForbidden =>
      'Oda za mgahawa hazijawashwa kwa akaunti yako. Muombe meneja akupe ruhusa ya \"Restaurant orders\".';

  @override
  String get restRegUnsupported =>
      'Seva hii ya ERP bado haina oda za mgahawa. Sasisha seva ya ERP, kisha jaribu tena.';

  @override
  String get restRegLoadError =>
      'Imeshindwa kupakia ukumbi. Angalia muunganisho na ERP.';

  @override
  String get restRegNoTables =>
      'Hakuna meza zilizowekwa kwa tawi hili. Meneja huziongeza kwenye ERP (Point of Sale → Restaurant Setup). Kwa sasa oda za kubeba zinafanya kazi.';

  @override
  String restRegPending(int count) {
    return 'Zinasubiri ($count)';
  }

  @override
  String restRegCompletedTodayCount(int count) {
    return 'Zilizolipwa leo ($count)';
  }

  @override
  String get restRegCompletedToday => 'Zilizolipwa leo';

  @override
  String get restRegAllWaiters => 'Wahudumu wote';

  @override
  String get restRegNoPaidToday => 'Bado hakuna bili zilizolipwa leo.';

  @override
  String get restRegNoOpenOrders => 'Hakuna oda zilizo wazi.';

  @override
  String get restRegOpenOrders => 'Oda zilizo wazi';

  @override
  String get restRegNoneOpen => 'Hakuna iliyo wazi.';

  @override
  String restRegItemCount(int count) {
    return 'bidhaa $count';
  }

  @override
  String restRegBillAmount(String amount) {
    return 'bili $amount';
  }

  @override
  String get restRegBillPrintedLower => 'bili imechapishwa';

  @override
  String get restRegWhoServing => 'Nani anahudumia?';

  @override
  String restRegServingName(String name) {
    return 'Anahudumia: $name';
  }

  @override
  String restRegSignOutName(String name) {
    return 'Mtoe $name';
  }

  @override
  String get restRegKitchenPrinter => 'Printa ya jikoni';

  @override
  String get restRegAgentActive =>
      'Inachapisha oda mpya za jikoni na baa kutoka kaunta zote. Acha skrini hii wazi.';

  @override
  String get restRegAgentInactive =>
      'Bado haichapishi. Fungua Mipangilio, chagua printa ya kompyuta hii kwa kituo, kisha weka tiki kwenye \"Print ALL slips here\".';

  @override
  String get restRegStationsForbidden =>
      'Akaunti hii haiwezi kuona vituo. Muombe meneja.';

  @override
  String get restRegNothingPrinted => 'Bado hakuna kilichochapishwa.';

  @override
  String get restRegWaitingForOrders => 'Inasubiri oda…';

  @override
  String get restRegSearchMenu => 'Tafuta kwenye menyu…';

  @override
  String get restRegNoMenuItems => 'Hakuna bidhaa kwenye menyu';

  @override
  String get restRegNoPrice => 'Hakuna bei';

  @override
  String restRegGuestCount(int count) {
    return 'wageni $count';
  }

  @override
  String restRegWaiterName(String name) {
    return 'Mhudumu: $name';
  }

  @override
  String get restRegAddCustomerName => 'Ongeza jina la mteja';

  @override
  String get restRegChangeCustomerName => 'Badilisha jina la mteja';

  @override
  String get restRegMore => 'Zaidi';

  @override
  String get restRegMenuTransfer => 'Hamisha kwa mhudumu mwingine…';

  @override
  String get restRegMenuMove => 'Hamia meza nyingine';

  @override
  String get restRegMenuSplit => 'Gawanya bili…';

  @override
  String get restRegMenuMerge => 'Unganisha oda nyingine hapa…';

  @override
  String get restRegMenuReprint => 'Chapisha tena oda za mwisho za jikoni/baa';

  @override
  String get restRegMenuCancel => 'Ghairi oda';

  @override
  String restRegReadOnlyBanner(String waiter) {
    return 'Inahudumiwa na $waiter. Unaweza kuona oda hii lakini huwezi kuibadilisha — muombe meneja akuhamishie meza hii (Zaidi → Hamisha).';
  }

  @override
  String get restRegEmptyTicket =>
      'Gusa bidhaa za menyu kuandaa oda.\nBonyeza kwa muda kwa machaguo, mlo au maelezo.';

  @override
  String get restRegNewNotSent => 'MPYA — BADO HAZIJATUMWA';

  @override
  String get restRegSentGroup => 'ZIMETUMWA';

  @override
  String get restRegSend => 'Tuma';

  @override
  String restRegSendCount(int count) {
    return 'Tuma ($count)';
  }

  @override
  String restRegFireCount(int count) {
    return 'Agiza ($count)';
  }

  @override
  String get restRegReprintBill => 'Chapisha bili tena';

  @override
  String get restRegBill => 'Bili';

  @override
  String restRegBillCurrency(String currency) {
    return 'Bili ($currency)';
  }

  @override
  String get restRegEstimated => 'Makadirio';

  @override
  String get restRegPay => 'LIPA';

  @override
  String get restRegPaymentAtCashier => 'Malipo hupokelewa kwa keshia';

  @override
  String restRegCourseChip(int course) {
    return 'Mlo $course';
  }

  @override
  String get restRegNextCourseTip => 'Hamia mlo unaofuata';

  @override
  String get restRegHeld => 'Imeshikwa';

  @override
  String get restRegHold => 'Shikilia';

  @override
  String get restRegReleaseTip => 'Achilia: itatumwa na Tuma inayofuata';

  @override
  String get restRegHoldTip => 'Shikilia hadi ianzishwe';

  @override
  String restRegVoided(String reason) {
    return 'Imefutwa: $reason';
  }

  @override
  String get restRegReady => 'TAYARI';

  @override
  String get restRegNoStation => 'Hakuna kituo';

  @override
  String restRegRound(int round) {
    return 'awamu $round';
  }

  @override
  String restRegCourseLower(int course) {
    return 'mlo $course';
  }

  @override
  String get restRegVoid => 'Futa';

  @override
  String get restRegOpenUnderMinute => '<dk 1';

  @override
  String restRegOpenMinutes(int minutes) {
    return 'dk $minutes';
  }

  @override
  String restRegOpenHours(int hours, int minutes) {
    return 'saa $hours dk $minutes';
  }

  @override
  String get restRegBillPrintedTag => 'BILI IMECHAPISHWA';

  @override
  String get restRegPaidTag => 'IMELIPWA';

  @override
  String get restRegNoItemsYet => 'Bado hakuna bidhaa.';

  @override
  String get restRegNewTag => 'MPYA';

  @override
  String get restRegHeldTag => 'IMESHIKWA';

  @override
  String get restRegBillTag => 'BILI';

  @override
  String get restRegTotalTag => 'JUMLA';

  @override
  String get restRegTableFree => 'Wazi';

  @override
  String get restRegTableOccupied => 'Ina wateja';

  @override
  String get restRegTableBillPrinted => 'Bili imechapishwa';

  @override
  String get restRegFoodReady => 'Chakula tayari';

  @override
  String restRegSeats(int seats) {
    return 'viti $seats';
  }

  @override
  String get sessionGroupCash => 'Droo ya pesa';

  @override
  String get sessionGroupSales => 'Mauzo na wateja';

  @override
  String get sessionGroupReports => 'Ripoti';

  @override
  String get sessionGroupTill => 'Kaunta hii';

  @override
  String get sessionTitle => 'Zamu';

  @override
  String get sessionCloseMenuTooltip => 'Funga menyu ya zamu';

  @override
  String get sessionInfoStatus => 'Hali';

  @override
  String get sessionInfoOpened => 'Ilifunguliwa';

  @override
  String get sessionInfoFloat => 'Pesa ya kuanzia';

  @override
  String get sessionFiguresUnavailable =>
      'Takwimu za zamu hazipatikani — unganisha tena ili zisasishwe.';

  @override
  String get sessionSignOut => 'Toka';

  @override
  String get sessionNeedsServer => 'Inahitaji seva — kaunta iko nje ya mtandao';

  @override
  String get sessionOfflineSalesTitle => 'Mauzo ya nje ya mtandao';

  @override
  String sessionOfflineWaiting(int count) {
    return 'NJE YA MTANDAO · $count yanasubiri kusawazishwa';
  }

  @override
  String sessionWaitingToSync(int count) {
    return '$count yanasubiri kusawazishwa';
  }

  @override
  String get sessionOfflineSalesSubtitle =>
      'Sawazisha, mauzo yaliyowekwa kando, nje ya mtandao';

  @override
  String get sessionChangePinTitle => 'Badilisha PIN yangu';

  @override
  String get sessionChangePinSubtitle =>
      'PIN ya tarakimu 4 ya kuingia badala ya nenosiri lako';

  @override
  String get sessionXReadSubtitle =>
      'Ripoti ya droo katikati ya zamu — haifuti chochote';

  @override
  String get sessionPayoutTitle => 'Kutoa pesa droo';

  @override
  String get sessionPayoutSubtitle =>
      'Pesa inayotolewa droo — meneja anaidhinisha';

  @override
  String get sessionOnlyWhileOpen => 'Zamu ikiwa wazi tu';

  @override
  String get sessionExpenseTitle => 'Matumizi ya kaunta';

  @override
  String get sessionExpenseSubtitle =>
      'Pesa iliyotumika kwa biashara — kwa kundi';

  @override
  String get sessionCustomerAccountTitle => 'Akaunti ya mteja';

  @override
  String get sessionCustomerAccountSubtitle =>
      'Deni analodaiwa · pokea malipo ya deni';

  @override
  String get sessionTodaysSalesTitle => 'Mauzo ya leo';

  @override
  String get sessionTodaysSalesSubtitle => 'Tafuta na uchapishe risiti tena';

  @override
  String get sessionDashboardTitle => 'Dashibodi ya mauzo';

  @override
  String get sessionDashboardSubtitle =>
      'Mauzo kwa siku, aina ya malipo na idara';

  @override
  String get sessionAddProductTitle => 'Ongeza bidhaa';

  @override
  String get sessionAddProductSubtitle =>
      'Jina, bei, idara — inauzwa papo hapo';

  @override
  String get sessionRecentReceiptsTitle => 'Risiti za karibuni';

  @override
  String get sessionRecentReceiptsSubtitle =>
      'Chapisha tena kutoka kifaa hiki (bila mtandao)';

  @override
  String get sessionLanguageSubtitle => 'Lugha ya skrini na risiti';

  @override
  String get sessionCloseTitle => 'Funga zamu';

  @override
  String get sessionCloseSubtitle => 'Hesabu droo → tofauti';

  @override
  String get sessionAlreadyClosed => 'Zamu tayari imefungwa';

  @override
  String get sessionReconcileTitle => 'Funga hesabu (Z-read)';

  @override
  String get sessionReconcileSubtitle =>
      'Weka tofauti kwenye hesabu — ni ya mwisho';

  @override
  String get sessionCloseFirst => 'Funga zamu kwanza';

  @override
  String get sessionZReadReprintTitle => 'Z-read (nakala)';

  @override
  String get sessionZReadReprintSubtitle =>
      'Takwimu za mwisho za zamu iliyofungwa hesabu';

  @override
  String get sessionAvailableOnceReconciled =>
      'Inapatikana baada ya kufunga hesabu ya zamu';

  @override
  String get sessionReportsTitle => 'Ripoti za zamu';

  @override
  String get sessionReportsSubtitle =>
      'Zamu zilizopita: ripoti, nakala ya Z-read, bidhaa zilizouzwa';

  @override
  String get sessionPinMismatch => 'PIN mpya mbili hazifanani.';

  @override
  String get sessionPinSet => 'PIN yako imewekwa.';

  @override
  String get sessionPinCurrent => 'PIN ya sasa au nenosiri';

  @override
  String get sessionPinNew => 'PIN mpya (tarakimu 4)';

  @override
  String get sessionPinAgain => 'Rudia PIN mpya';

  @override
  String get sessionSavePin => 'Hifadhi PIN';

  @override
  String get sessionApprovalNotConfirmed =>
      'Idhini hiyo haikuthibitishwa. Tafadhali jaribu tena.';

  @override
  String get sessionApprovalNotAccepted =>
      'Idhini hiyo haikukubaliwa. Mwombe msimamizi anayeweza kufunga hesabu ya kaunta.';

  @override
  String get sessionApprovedByFallback => 'meneja';

  @override
  String sessionNumber(String number) {
    return 'Zamu $number';
  }

  @override
  String sessionPayoutDetail(String amount, String reason) {
    return 'Toa $amount — $reason';
  }

  @override
  String sessionProductAdded(String name) {
    return '$name imeongezwa. Itafute ili uiuze.';
  }

  @override
  String get sessionUnfinishedTitle => 'Kuna mauzo hayajakamilika';

  @override
  String sessionUnfinishedBasket(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Mauzo yaliyo kwenye skrini yana mistari $count na hayajalipwa.',
      one: 'Mauzo yaliyo kwenye skrini yana mstari 1 na hayajalipwa.',
    );
    return '$_temp0';
  }

  @override
  String sessionUnfinishedHeld(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Mauzo $count yamesubirishwa.',
      one: 'Mauzo 1 yamesubirishwa.',
    );
    return '$_temp0';
  }

  @override
  String get sessionUnfinishedAsk =>
      'Zamu ikifungwa, itabidi yaingizwe upya kwenye zamu ijayo. Funga hata hivyo?';

  @override
  String sessionOpenOrdersTitle(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Oda $count za mgahawa bado ziko wazi',
      one: 'Oda 1 ya mgahawa bado iko wazi',
    );
    return '$_temp0';
  }

  @override
  String sessionOpenOrdersBody(String where) {
    return '$where.\n\nZitabaki wazi kwa zamu ijayo na zinaweza kulipwa kaunta yoyote. Funga zamu hii hata hivyo?';
  }

  @override
  String get sessionNoPrinter =>
      'Hakuna printa ya risiti — weka moja kwenye Mipangilio.';

  @override
  String get sessionPrinted => 'Imechapishwa.';

  @override
  String get sessionPrintFailed => 'Ripoti haikuchapishwa.';

  @override
  String get sessionSalesAllTenders => 'Mauzo (malipo yote)';

  @override
  String get sessionOpeningFloat => 'Pesa ya kuanzia';

  @override
  String get sessionCashSales => 'Mauzo ya taslimu';

  @override
  String get sessionPayouts => 'Pesa iliyotolewa droo';

  @override
  String get sessionExpectedCash => 'Pesa inayotarajiwa';

  @override
  String sessionInvoiceCount(int count) {
    return 'Ankara $count';
  }

  @override
  String get sessionTakingsHidden =>
      'Jumla za mauzo na malipo hazionyeshwi kwa anayehesabu droo. Meneja anaweza kufungua ripoti kamili.';

  @override
  String get sessionXReadNote => 'X-read haifungi zamu wala haifuti chochote.';

  @override
  String sessionApprovedBy(String name) {
    return 'Imeidhinishwa na $name.';
  }

  @override
  String get sessionFinishShift => 'Maliza zamu';

  @override
  String get sessionExpected => 'Inayotarajiwa';

  @override
  String get sessionCounted => 'Iliyohesabiwa';

  @override
  String get sessionVariance => 'Tofauti';

  @override
  String get sessionZReadReprintNote =>
      'Hii ni nakala. Takwimu ni sawa kabisa na za awali — Z-read ni ya kusoma tu na haiweki chochote kwenye hesabu.';

  @override
  String get sessionByTender => 'Kwa aina ya malipo';

  @override
  String get sessionEnterAmount => 'Weka kiasi.';

  @override
  String get sessionReasonTooShort =>
      'Eleza pesa ni ya nini (angalau maneno machache).';

  @override
  String get sessionPayoutRecorded => 'Pesa iliyotolewa imerekodiwa.';

  @override
  String get sessionPayoutPosted =>
      'Pesa iliyotolewa imerekodiwa na kuingizwa kwenye leja.';

  @override
  String get sessionPayoutRefundHint =>
      'Kumrudishia mteja pesa yake, batilisha mauzo kupitia Mauzo ya leo badala yake — hiyo pia inarudisha stoku na kusahihisha VAT.';

  @override
  String sessionAmountLabel(String currency) {
    return 'Kiasi ($currency)';
  }

  @override
  String get sessionReasonRequired => 'Sababu (lazima)';

  @override
  String get sessionPayoutLedgerNote =>
      'Pesa iliyotolewa huingizwa kwenye leja kama matumizi ya droo, kwa hiyo sababu ndiyo maelezo ya kumbukumbu hiyo.';

  @override
  String get sessionRecord => 'Rekodi';

  @override
  String get sessionCategoryInvalid =>
      'Chagua au andika kundi (herufi 2 hadi 40).';

  @override
  String get sessionExpensePosted =>
      'Matumizi yamerekodiwa na kuingizwa kwenye leja.';

  @override
  String get sessionCategoryRequired => 'Kundi (lazima)';

  @override
  String get sessionExpenseWhatFor => 'Ilikuwa ya nini? (lazima)';

  @override
  String get sessionExpenseNote =>
      'Pesa inatoka droo na kuingizwa kwenye leja kama matumizi chini ya kundi hili. Inaonekana kwenye X-read na Z-read.';

  @override
  String sessionNoSaleMatches(String query) {
    return 'Hakuna mauzo ya leo yanayolingana na \"$query\".';
  }

  @override
  String get sessionCouldNotLoadSales => 'Mauzo hayakupakiwa.';

  @override
  String get sessionNoSalesToday => 'Hakuna mauzo kwenye tawi hili leo.';

  @override
  String get sessionLoadEarlierSales => 'Pakia mauzo ya awali';

  @override
  String get sessionCouldNotLoadTryAgain => 'Imeshindwa kupakia. Jaribu tena';

  @override
  String sessionInvoiceReversed(String number) {
    return '$number  ·  Imebatilishwa';
  }

  @override
  String sessionInvoiceItemsReturned(String number) {
    return '$number  ·  Bidhaa zimerejeshwa';
  }

  @override
  String get sessionEarlierSales => 'Mauzo ya siku zilizopita';

  @override
  String get sessionEarlierHint =>
      'Andika namba ya risiti au jina la mteja, kisha bonyeza Enter.';

  @override
  String sessionEarlierNone(String query) {
    return 'Hakuna mauzo ya tawi hili yanayolingana na \"$query\".';
  }

  @override
  String get sessionSalesSearchHint => 'Namba ya risiti au mteja';

  @override
  String get sessionRecentReceiptsDialogTitle =>
      'Risiti za karibuni (kifaa hiki)';

  @override
  String get sessionNoReceiptsOnDevice =>
      'Bado hakuna risiti kwenye kifaa hiki.';

  @override
  String get sessionEnterCounted => 'Weka pesa iliyohesabiwa.';

  @override
  String get sessionClosedTitle => 'Zamu imefungwa';

  @override
  String get sessionCountDrawerPrompt =>
      'Hesabu droo kisha weka jumla ya pesa taslimu.';

  @override
  String sessionCountedCashLabel(String currency) {
    return 'Pesa iliyohesabiwa ($currency)';
  }

  @override
  String get sessionBlindClosedNote =>
      'Zamu imefungwa. Msimamizi atakagua hesabu na kufunga droo.';

  @override
  String get sessionExpectedFormula =>
      'Inayotarajiwa = pesa ya kuanzia + mauzo ya taslimu − pesa iliyotolewa droo (taslimu tu; kadi na pesa kwa simu hulipwa kando).';

  @override
  String get sessionReconcilePostsVariance =>
      'Funga hesabu (Z-read) huweka tofauti hii — msimamizi.';

  @override
  String get sessionReconcileDialogTitle => 'Funga hesabu ya zamu';

  @override
  String get sessionReconcileBody =>
      'Hii inakamilisha zamu na kuweka tofauti ya pesa kwenye leja kuu. Haiwezi kurudishwa — lakini Z-read inaweza kuchapishwa tena baadaye, kwa hiyo hakuna kinachopotea karatasi ikikwama.';

  @override
  String get sessionReconcileButton => 'Funga hesabu';

  @override
  String get sessionSafeDropTitle => 'Weka pesa sefuni';

  @override
  String sessionSafeDropSubtitle(String safe) {
    return 'Hamisha pesa kutoka droo kwenda $safe — meneja anaidhinisha';
  }

  @override
  String get sessionTopUpTitle => 'Ongeza pesa droo';

  @override
  String sessionTopUpSubtitle(String safe) {
    return 'Hamisha pesa kutoka $safe kwenda droo — meneja anaidhinisha';
  }

  @override
  String sessionSafeDropHint(String safe) {
    return 'Hesabu pesa, iweke kwenye $safe, kisha irekodi hapa.';
  }

  @override
  String sessionTopUpHint(String safe) {
    return 'Chukua pesa kutoka $safe, iweke kwenye droo, kisha irekodi hapa.';
  }

  @override
  String get sessionNoteOptional => 'Maelezo (si lazima)';

  @override
  String sessionSafeDropDetail(String amount, String safe) {
    return '$amount kwenda $safe';
  }

  @override
  String sessionTopUpDetail(String amount, String safe) {
    return '$amount kutoka $safe';
  }

  @override
  String sessionSafeDropRecorded(String amount) {
    return 'Pesa iliyowekwa sefuni imerekodiwa: $amount.';
  }

  @override
  String sessionTopUpRecorded(String amount) {
    return 'Pesa iliyoongezwa droo imerekodiwa: $amount.';
  }

  @override
  String get sessionFloatAdded => 'Pesa iliyoongezwa droo';

  @override
  String get sessionSafeDrops => 'Pesa iliyowekwa sefuni';

  @override
  String get sessionCountNotesPrompt =>
      'Hesabu noti na sarafu zilizo kwenye droo. Weka idadi ya kila moja.';

  @override
  String get sessionCountNotes => 'Noti';

  @override
  String get sessionCountCoins => 'Sarafu';

  @override
  String sessionCountNoteOrCoin(String value) {
    return '$value (noti au sarafu)';
  }

  @override
  String sessionCountHowMany(String value) {
    return 'Idadi ya $value';
  }

  @override
  String get sessionCountCashTotal => 'Pesa taslimu iliyohesabiwa';

  @override
  String sessionCountMobileLabel(String currency) {
    return 'Jumla ya pesa kwa simu ($currency), si lazima';
  }

  @override
  String sessionCountCardLabel(String currency) {
    return 'Jumla ya malipo ya kadi ($currency), si lazima';
  }

  @override
  String get sessionCountedSystem => 'Iliyohesabiwa na ya mfumo';

  @override
  String sessionCountLine(String counted) {
    return 'Iliyohesabiwa $counted';
  }

  @override
  String sessionCountSystemLine(
    String counted,
    String system,
    String difference,
  ) {
    return 'Iliyohesabiwa $counted, mfumo $system, tofauti $difference';
  }

  @override
  String get sessionExpectedFormulaSafe =>
      'Inayotarajiwa = pesa ya kuanzia + pesa iliyoongezwa + mauzo ya taslimu − pesa iliyotolewa droo − pesa iliyowekwa sefuni (taslimu tu; kadi na pesa kwa simu hulipwa kando).';

  @override
  String sessionReconcileDifference(String amount) {
    return 'Tofauti ya pesa taslimu: $amount';
  }

  @override
  String get sessionVarianceReasonRequired => 'Sababu ya tofauti (lazima)';

  @override
  String get sessionVarianceReasonOptional => 'Sababu ya tofauti (si lazima)';

  @override
  String get sessionVarianceReasonMissing =>
      'Andika sababu ya tofauti ya pesa (angalau herufi 3).';

  @override
  String get sessionOwnShiftRefused =>
      'Huwezi kufunga hesabu ya zamu yako mwenyewe. Mwombe msimamizi aifunge.';

  @override
  String get sessionSyncBeforeClosingTitle => 'Sawazisha kabla ya kufunga';

  @override
  String get sessionOpenedOfflineBody =>
      'Zamu hii ilifunguliwa nje ya mtandao. Inaweza kufungwa baada ya zamu na mauzo yake kufika kwenye seva.';

  @override
  String get sessionUnsyncedSalesBody =>
      'Zamu hii bado ina mauzo ya nje ya mtandao ambayo hayajafika kwenye seva. Ifunge baada ya kusawazishwa, ili Z-report iyajumuishe.';

  @override
  String get sessionSyncNow => 'Sawazisha sasa';

  @override
  String get sessionSignOutQuestion => 'Utoke?';

  @override
  String sessionSignOutOfflineBody(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Kaunta iko nje ya mtandao. Ukitoka, ni watu tu walioingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita wanaoweza kuingia tena hadi muunganisho urudi. Mauzo $count ya nje ya mtandao yanabaki salama kwenye kifaa.',
      one:
          'Kaunta iko nje ya mtandao. Ukitoka, ni watu tu walioingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita wanaoweza kuingia tena hadi muunganisho urudi. Mauzo 1 ya nje ya mtandao yanabaki salama kwenye kifaa.',
    );
    return '$_temp0';
  }

  @override
  String sessionSignOutWaitingBody(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Mauzo $count ya nje ya mtandao bado yanasubiri kusawazishwa. Yanabaki salama kwenye kifaa na yatatumwa baada ya kuingia tena.',
      one:
          'Mauzo 1 ya nje ya mtandao bado yanasubiri kusawazishwa. Yanabaki salama kwenye kifaa na yatatumwa baada ya kuingia tena.',
    );
    return '$_temp0';
  }

  @override
  String get sessionReportsNotOnServer =>
      'Seva hii bado haina ripoti za zamu. Omba sasisho la ERP.';

  @override
  String get sessionReportsForbidden => 'Huna ruhusa ya kuona ripoti za zamu.';

  @override
  String get sessionReportsLoadFailed => 'Ripoti za zamu hazikupakiwa.';

  @override
  String get sessionScopeThisTill => 'Kaunta hii';

  @override
  String get sessionScopeBranch => 'Tawi';

  @override
  String sessionReportsLastDays(int days) {
    return 'Siku $days zilizopita, za karibuni kwanza.';
  }

  @override
  String sessionReportsNone(int days) {
    return 'Hakuna zamu katika siku $days zilizopita.';
  }

  @override
  String get sessionStatusOpen => 'Wazi';

  @override
  String get sessionStatusClosed => 'Imefungwa';

  @override
  String get sessionStatusReconciled => 'Hesabu imefungwa';

  @override
  String sessionOpenedStillOpen(String opened) {
    return '$opened  ·  bado iko wazi';
  }

  @override
  String get sessionProvisionalNote =>
      'Ya muda: hesabu ya zamu hii bado haijafungwa, kwa hiyo mauzo yake yanaweza kubadilika na pesa bado haijahesabiwa.';

  @override
  String get sessionSales => 'Mauzo';

  @override
  String get sessionNetSales => 'Mauzo halisi';

  @override
  String get sessionDiscounts => 'Punguzo';

  @override
  String get sessionOfWhichVat => 'ikiwemo VAT';

  @override
  String sessionPaidSales(int count) {
    return 'Mauzo $count yaliyolipwa';
  }

  @override
  String get sessionPaymentTypes => 'Aina za malipo';

  @override
  String get sessionDepartments => 'Idara';

  @override
  String get sessionWaiters => 'Wahudumu';

  @override
  String sessionWaiterBills(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'bili $count',
      one: 'bili 1',
    );
    return '$_temp0';
  }

  @override
  String sessionWaiterGuests(int count) {
    return 'wageni $count';
  }

  @override
  String sessionWaiterVoided(String qty) {
    return '$qty zimefutwa';
  }

  @override
  String get sessionItemsSold => 'Bidhaa zilizouzwa';

  @override
  String get sessionNothingSold => 'Hakuna kilichouzwa.';

  @override
  String sessionItemsSoldSummary(int count, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Bidhaa $count, $amount - chapisha orodha hapa chini.',
      one: 'Bidhaa 1, $amount - chapisha orodha hapa chini.',
    );
    return '$_temp0';
  }

  @override
  String get sessionBillsOpenNow => 'Bili zilizo wazi sasa';

  @override
  String get sessionBillsOpenAtClose =>
      'Bili zilizobaki wazi wakati wa kufunga';

  @override
  String get sessionTakeaway => 'Ya kubeba';

  @override
  String sessionBillAmount(String amount) {
    return 'bili $amount';
  }

  @override
  String get sessionNotBilled => 'bili haijatolewa';

  @override
  String get sessionNotInSales => 'Hazimo kwenye mauzo ya zamu hii.';

  @override
  String get sessionPrintItemsSold => 'Chapisha bidhaa zilizouzwa';

  @override
  String get sessionZReadCopy => 'Nakala ya Z-read';

  @override
  String get shiftPickTillFirst => 'Chagua kaunta kwanza.';

  @override
  String get shiftBusinessMode => 'Aina ya biashara';

  @override
  String get shiftChooseTill => 'Chagua kaunta';

  @override
  String get shiftNewTill => 'Kaunta mpya';

  @override
  String get shiftOpenShiftTitle => 'Fungua zamu';

  @override
  String get shiftSalesDashboard => 'Muhtasari wa mauzo';

  @override
  String get shiftTodaysSales => 'Mauzo ya leo';

  @override
  String get shiftSignOut => 'Toka';

  @override
  String get shiftTillsOffline =>
      'Kaunta iko nje ya mtandao, kwa hiyo orodha ya kaunta haiwezi kusomwa.';

  @override
  String get shiftCouldNotLoadTills => 'Imeshindwa kupakia kaunta.';

  @override
  String get shiftNoActiveTills =>
      'Bado hakuna kaunta zinazotumika kwenye tawi hili.';

  @override
  String shiftTileYourShift(String code) {
    return '$code · Zamu yako';
  }

  @override
  String get shiftOfflineNoTillYet =>
      'Bado hakuna kaunta iliyotumika kwenye kifaa hiki, kwa hiyo zamu ya nje ya mtandao haiwezi kufunguliwa. Subiri muunganisho urudi.';

  @override
  String shiftOfflineTillNotAllowed(String till) {
    return '$till hairuhusiwi kuuza nje ya mtandao. Subiri muunganisho urudi.';
  }

  @override
  String shiftOfflineServerShiftOpen(String till, String holder) {
    return '$till ina zamu iliyo wazi kwenye seva ($holder), kwa hiyo zamu ya nje ya mtandao haiwezi kufunguliwa juu yake.';
  }

  @override
  String shiftResumeOfflineOn(String till) {
    return 'Endelea na zamu yako kwenye $till nje ya mtandao';
  }

  @override
  String shiftSellOfflineOn(String till) {
    return 'Uza nje ya mtandao kwenye $till';
  }

  @override
  String get shiftResumeOfflineBody =>
      'Zamu yako bado iko wazi kwenye seva. Mauzo yanahifadhiwa kwenye kaunta hii na kuongezwa kwenye zamu hiyo muunganisho ukirudi.';

  @override
  String get shiftSellOfflineBody =>
      'Inafungua zamu ya muda kwa pesa ya kuanzia iliyo hapa chini. Mauzo yanahifadhiwa kwenye kaunta hii; seva itaunda zamu na kuyaingiza muunganisho ukirudi.';

  @override
  String get shiftResumeOffline => 'Endelea nje ya mtandao';

  @override
  String get shiftOpenOfflineShift => 'Fungua zamu nje ya mtandao';

  @override
  String get shiftSwitchOfflineAndOpen => 'Hamia nje ya mtandao, fungua zamu';

  @override
  String shiftOpeningFloat(String currency) {
    return 'Pesa ya kuanzia ($currency)';
  }

  @override
  String get shiftOpenSession => 'Fungua zamu';

  @override
  String get shiftYourShift => 'Zamu yako';

  @override
  String shiftOwnShiftNotLoaded(String till, String since) {
    return 'Una zamu iliyo wazi kwenye $till$since, lakini hatukuweza kuipakia sasa hivi. Onyesha upya ujaribu tena.';
  }

  @override
  String get shiftGotIt => 'Sawa';

  @override
  String get shiftTillInUse => 'Kaunta inatumika';

  @override
  String shiftHeldByColleague(String holder, String till, String since) {
    return '$holder ana zamu iliyo wazi kwenye $till$since. Zamu inaisha tu baada ya droo ya pesa kuhesabiwa — keshia huyo anaweza kuifunga akiingia kwa akaunti yake, au msimamizi wa mfumo anaweza kuifunga kwenye ERP.';
  }

  @override
  String get shiftStillOpenTitle => 'Zamu yako bado iko wazi';

  @override
  String shiftStillOpenBody(String till, String since) {
    return 'Tayari una zamu iliyo wazi kwenye $till$since. Endelea ulipoishia, au hesabu droo ya pesa uifunge.';
  }

  @override
  String get shiftAskSupervisorToClose =>
      'Kama huendelei, mwombe msimamizi akufungie.';

  @override
  String get shiftCloseShift => 'Funga zamu';

  @override
  String get shiftResumeShift => 'Endelea na zamu';

  @override
  String get shiftResumeFailedTitle => 'Imeshindwa kufungua tena zamu yako';

  @override
  String shiftResumeFailedBody(String till) {
    return 'Zamu yako kwenye $till bado iko wazi, kwa hiyo hakuna kilichopotea. Mwombe msimamizi akupe ruhusa ya zamu za POS, au hesabu droo ya pesa ufunge zamu.';
  }

  @override
  String get shiftNotNow => 'Si sasa';

  @override
  String get shiftClosedTillFree => 'Zamu imefungwa. Kaunta iko huru tena.';

  @override
  String shiftSince(String time) {
    return ' tangu $time';
  }

  @override
  String get shiftTillName => 'Jina la kaunta';

  @override
  String get shiftCreate => 'Tengeneza';

  @override
  String get shiftTillCreated => 'Kaunta imetengenezwa.';

  @override
  String get shiftCountDrawerFirst =>
      'Hesabu droo ya pesa kisha weka jumla ya taslimu.';

  @override
  String get shiftCloseYourShift => 'Funga zamu yako';

  @override
  String get shiftClosed => 'Zamu imefungwa';

  @override
  String shiftCountCashIn(String till) {
    return 'Hesabu taslimu iliyo kwenye droo ya $till kisha weka jumla. Zamu inafungwa kwa kulinganisha na kiasi hiki.';
  }

  @override
  String shiftCountedCash(String currency) {
    return 'Pesa iliyohesabiwa ($currency)';
  }

  @override
  String get shiftExpected => 'Inayotarajiwa';

  @override
  String get shiftCounted => 'Iliyohesabiwa';

  @override
  String get shiftVariance => 'Tofauti';

  @override
  String get shiftSupervisorReconciles =>
      'Msimamizi atahakiki zamu ili kuingiza tofauti. Kaunta iko tayari kutumika sasa.';

  @override
  String loginTapsLeft(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Gusa mara $count zaidi kufungua Mipangilio ya seva.',
      one: 'Gusa mara 1 zaidi kufungua Mipangilio ya seva.',
    );
    return '$_temp0';
  }

  @override
  String get loginSignIn => 'Ingia';

  @override
  String get loginEnter => 'Ingiza';

  @override
  String get loginWaiters => 'Wahudumu';

  @override
  String get loginTapYourName =>
      'Gusa jina lako, kisha weka PIN au nenosiri lako.';

  @override
  String get loginSearchWaiters => 'Tafuta mhudumu';

  @override
  String get loginSubtitle => 'Fungua kaunta yako uanze zamu yako.';

  @override
  String get loginUsername => 'Jina la mtumiaji';

  @override
  String get loginPassword => 'Nenosiri';

  @override
  String get loginNoConnection => 'Hakuna muunganisho na ERP';

  @override
  String get loginOfflineHelp =>
      'Kama uliingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita, unaweza kuingia nje ya mtandao na kuendelea kuuza. Mauzo yanahifadhiwa kwenye kaunta na kutumwa utakapoingia mtandaoni tena.';

  @override
  String get loginSignInOffline => 'Ingia nje ya mtandao';

  @override
  String get loginHideKeyboard => 'Ficha kibodi';

  @override
  String get loginShowKeyboard => 'Onyesha kibodi';

  @override
  String get loginServerSetup => 'Mipangilio ya seva';

  @override
  String get loginAsideHeadline =>
      'Kaunta ya haraka na ya kuaminika kwa kila biashara.';

  @override
  String get loginAsideTick1 => 'Malipo ya haraka kwa kuskani bidhaa';

  @override
  String get loginAsideTick2 =>
      'Njia nyingi za malipo: taslimu, kadi, pesa kwa simu, hundi na kugawanya';

  @override
  String get loginAsideTick3 => 'Bei, VAT na jumla zinatoka kwenye seva';

  @override
  String get loginAsideTick4 =>
      'Mauzo yanaendelea hata mtandao ukikatika kwa muda mfupi';

  @override
  String get loginAsideTick5 => 'X-read, kufunga zamu na Z-read vimo ndani';

  @override
  String get approvalEnterCredentials =>
      'Weka jina la mtumiaji na nenosiri la meneja.';

  @override
  String get approvalManagerUsername => 'Jina la mtumiaji la meneja';

  @override
  String get approvalManagerPassword => 'Nenosiri la meneja';

  @override
  String get approvalStaySignedIn =>
      'Bado umeingia — hii inakagua tu ruhusa ya meneja kwa kitendo hiki kimoja.';

  @override
  String get approvalApprove => 'Idhinisha';

  @override
  String get syncAllOnServer =>
      'Mauzo yote ya nje ya mtandao yamefika kwenye seva.';

  @override
  String syncStillWaiting(int count) {
    return '$count bado yanasubiri — kaunta inaendelea kujaribu.';
  }

  @override
  String get syncServerAnswers => 'Seva inajibu.';

  @override
  String get syncStillNoAnswer => 'Bado seva haijibu.';

  @override
  String get syncTitle => 'Mauzo ya nje ya mtandao';

  @override
  String get syncTillIs => 'Kaunta iko';

  @override
  String syncOfflineSinceManual(String when) {
    return 'NJE YA MTANDAO tangu $when (imehamishwa na meneja)';
  }

  @override
  String syncOfflineSinceNoConnection(String when) {
    return 'NJE YA MTANDAO tangu $when (hakuna muunganisho)';
  }

  @override
  String get syncOnline => 'Mtandaoni';

  @override
  String get syncWaitingToSync => 'Inasubiri kusawazishwa';

  @override
  String get syncSellingStops => 'Kuuza nje ya mtandao kunasimama';

  @override
  String get syncLastSync => 'Ilisawazishwa mwisho';

  @override
  String get syncLastProblem => 'Tatizo la mwisho';

  @override
  String get syncPricesAsOf => 'Bei zilisasishwa';

  @override
  String get syncOfflineSelling => 'Kuuza nje ya mtandao';

  @override
  String get syncAllowedOnTill => 'Kunaruhusiwa kwenye kaunta hii';

  @override
  String get syncNotAllowedOnTill => 'Hakuruhusiwi kwenye kaunta hii';

  @override
  String get syncStoredWith => 'Mauzo yamehifadhiwa kwa';

  @override
  String get syncStoredSales => 'Mauzo yaliyohifadhiwa';

  @override
  String get syncCannotOpen =>
      'Hayawezi kufunguliwa kwenye kifaa hiki (mtumiaji mwingine wa Windows, au ufunguo wa kifaa umebadilika). Hakuna kinachoandikwa juu yake.';

  @override
  String get syncHeldForManager => 'Yamezuiliwa kwa meneja';

  @override
  String get syncHeldExplain =>
      'Seva haikuyaingiza haya. Yako kwenye orodha ya meneja ya kukagua mauzo ya nje ya mtandao; hakuna zaidi cha kufanya kwenye kaunta.';

  @override
  String get syncDismiss => 'Ondoa';

  @override
  String get syncCheckConnection => 'Kagua muunganisho';

  @override
  String get syncBackOnlineNow => 'Rudi mtandaoni sasa';

  @override
  String get syncGoOffline => 'Hamia nje ya mtandao';

  @override
  String get syncRefreshingPrices => 'Inasasisha bei…';

  @override
  String get syncRefreshPrices => 'Sasisha bei';

  @override
  String get syncSyncing => 'Inasawazisha…';

  @override
  String get syncSyncNow => 'Sawazisha sasa';

  @override
  String offlineSwitchDetail(String till) {
    return 'Seva inajibu. Kaunta $till itauza nje ya mtandao hadi seva ijibu haraka tena.';
  }

  @override
  String get offlineNotSwitched => 'Haijahamishwa — kaunta inabaki mtandaoni.';

  @override
  String get offlineSwitched =>
      'Nje ya mtandao. Mauzo yanahifadhiwa kwenye kaunta hii na kutumwa seva ikirudi.';

  @override
  String get offlineTillNotAllowed =>
      'Kaunta hii hairuhusiwi kuuza nje ya mtandao. Msimamizi wa mfumo anaweza kuiruhusu kwenye POS › Tills.';

  @override
  String get offlineDetails => 'Maelezo';

  @override
  String get offlineBanner =>
      'NJE YA MTANDAO — mauzo yanahifadhiwa kwenye kaunta hii hadi seva irudi';

  @override
  String offlineBannerDetail(int count, String time) {
    return '$count yanasubiri kusawazishwa · bei za $time · taslimu, pesa kwa simu au kadi tu — hakuna punguzo wala kurejesha pesa';
  }

  @override
  String offlineSellingStopsAt(String time) {
    return 'Kuuza nje ya mtandao kutasimama saa $time kama kaunta haitafika kwenye seva.';
  }

  @override
  String get offlineSignedInOffline =>
      'Umeingia nje ya mtandao: mauzo yatatumwa baada ya kuingia mtandaoni tena.';

  @override
  String offlineServerBackSignIn(String time) {
    return 'Seva imerudi. Maliza mauzo haya, kisha ingia mtandaoni ili mauzo ya nje ya mtandao yatumwe (si zaidi ya saa $time).';
  }

  @override
  String offlineServerBackReturn(String time) {
    return 'Seva imerudi. Maliza mauzo haya — kaunta itarudi mtandaoni baada yake (si zaidi ya saa $time).';
  }

  @override
  String get offlineSignInOnline => 'Ingia mtandaoni';

  @override
  String get offlineNoConnection => 'Hakuna muunganisho na ERP.';

  @override
  String get offlineSwitchPrompt =>
      'Hamia nje ya mtandao ili uendelee kuuza? Mauzo yanahifadhiwa kwenye kaunta hii na kutumwa muunganisho ukirudi.';

  @override
  String get offlineTillNotSetUp =>
      'Kaunta hii haijawekwa kuuza nje ya mtandao. Subiri muunganisho, au mwombe msimamizi wa mfumo airuhusu kuuza nje ya mtandao.';

  @override
  String get offlineSwitchToOffline => 'Hamia nje ya mtandao';

  @override
  String get offlineCannotOpen =>
      'Mauzo ya nje ya mtandao kwenye kifaa hiki hayawezi kufunguliwa. Muulize msimamizi wako.';

  @override
  String offlineSending(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Inatuma mauzo $count ya nje ya mtandao…',
      one: 'Inatuma mauzo 1 ya nje ya mtandao…',
    );
    return '$_temp0';
  }

  @override
  String offlineWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Mauzo $count ya nje ya mtandao yanasubiri kusawazishwa',
      one: 'Mauzo 1 ya nje ya mtandao yanasubiri kusawazishwa',
    );
    return '$_temp0';
  }

  @override
  String offlineWaitingError(int count, String error) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Mauzo $count ya nje ya mtandao yanasubiri kusawazishwa — $error',
      one: 'Mauzo 1 ya nje ya mtandao yanasubiri kusawazishwa — $error',
    );
    return '$_temp0';
  }

  @override
  String offlineHeld(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Mauzo $count ya nje ya mtandao yamezuiliwa ili meneja ayakague',
      one: 'Mauzo 1 ya nje ya mtandao yamezuiliwa ili meneja ayakague',
    );
    return '$_temp0';
  }

  @override
  String get receiptViewSaleReversed => 'Mauzo yamebatilishwa';

  @override
  String get receiptViewRecordedOffline => 'Mauzo yamerekodiwa nje ya mtandao';

  @override
  String get receiptViewReceipt => 'Risiti';

  @override
  String get receiptViewSaleComplete => 'Mauzo yamekamilika';

  @override
  String get receiptViewShowPrices => 'Onyesha bei';

  @override
  String get receiptViewGiftReceipt => 'Risiti ya zawadi';

  @override
  String get receiptViewRefundReverse => 'Rejesha pesa / batilisha';

  @override
  String receiptViewReturned(String amount) {
    return 'Imerejeshwa: $amount';
  }

  @override
  String get receiptViewItemsReturned => 'Bidhaa za mauzo haya zilirejeshwa';

  @override
  String get receiptViewReprintSlip => 'Chapisha stakabadhi tena';

  @override
  String get receiptViewNoPrinter =>
      'Hakuna printa ya risiti — weka moja kwenye Mipangilio.';

  @override
  String get receiptViewPrinted => 'Imechapishwa.';

  @override
  String get receiptViewCouldNotPrint => 'Imeshindwa kuchapisha risiti.';

  @override
  String get receiptViewReverseTitle => 'Batilisha mauzo haya?';

  @override
  String get receiptViewReverseBody =>
      'Hii inafuta mauzo yote na kurudisha mapato, VAT, taslimu na stoku. Inaruhusiwa zamu ikiwa wazi, na inahitaji meneja.';

  @override
  String get receiptViewReason => 'Sababu';

  @override
  String receiptViewReverseDetail(String number, String amount) {
    return 'Risiti $number — $amount';
  }

  @override
  String get receiptViewNotApproved => 'Haijaidhinishwa — mauzo yanabaki.';

  @override
  String get receiptViewReversedToast => 'Mauzo yamebatilishwa.';

  @override
  String receiptViewReversedBy(String name) {
    return 'Mauzo yamebatilishwa — yameidhinishwa na $name.';
  }

  @override
  String get returnItemsTitle => 'Rejesha bidhaa';

  @override
  String get returnItemsReturned => 'Bidhaa zimerejeshwa';

  @override
  String get returnSlipPrinted => 'Stakabadhi ya kurejesha pesa imechapishwa.';

  @override
  String get returnCouldNotPrintSlip =>
      'Imeshindwa kuchapisha stakabadhi ya kurejesha pesa.';

  @override
  String get returnTickItems =>
      'Weka alama kwenye bidhaa zinazorudishwa na uandike idadi ya kila moja.';

  @override
  String get returnEnterReason => 'Andika sababu ya kurejesha.';

  @override
  String get returnReasonTooLong => 'Sababu isizidi herufi 255.';

  @override
  String returnApprovalDetail(int count, String number, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Risiti $number — rejesha bidhaa $count, takriban $amount kwa taslimu',
      one: 'Risiti $number — rejesha bidhaa 1, takriban $amount kwa taslimu',
    );
    return '$_temp0';
  }

  @override
  String get returnNotApproved => 'Haijaidhinishwa — hakuna kilichorejeshwa.';

  @override
  String get returnConfirmTitle => 'Rejesha bidhaa hizi?';

  @override
  String returnConfirmBody(int count, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Rejesha bidhaa $count na umrudishie mteja takriban $amount taslimu kutoka droo ya pesa.',
      one:
          'Rejesha bidhaa 1 na umrudishie mteja takriban $amount taslimu kutoka droo ya pesa.',
    );
    return '$_temp0';
  }

  @override
  String get returnAndRefund => 'Rejesha na rudisha pesa';

  @override
  String returnReceiptNo(String number) {
    return 'Risiti $number';
  }

  @override
  String get returnCannotReturn =>
      'Bidhaa za mauzo haya haziwezi kurejeshwa kwenye kaunta.';

  @override
  String returnAlreadyReturned(String amount) {
    return 'Tayari zimerejeshwa kutoka mauzo haya: $amount';
  }

  @override
  String get returnTickHowMany =>
      'Weka alama kwenye bidhaa zinazorudishwa na idadi ya kila moja.';

  @override
  String get returnReasonHint => 'mf. chupa imeharibika';

  @override
  String get returnEstimatedRefund => 'Makadirio ya pesa ya kurejesha';

  @override
  String get returnEstimateNote =>
      'Ni makadirio. ERP itakokotoa kiasi kamili, na hicho ndicho utakachorudisha.';

  @override
  String returnLineStats(String sold, String returned, String left) {
    return 'Imeuzwa $sold · imerejeshwa $returned · imebaki $left';
  }

  @override
  String returnLineStatsUnit(
    String sold,
    String unit,
    String returned,
    String left,
  ) {
    return 'Imeuzwa $sold $unit · imerejeshwa $returned · imebaki $left';
  }

  @override
  String get returnFullyReturned => 'Zote zimerejeshwa';

  @override
  String get returnReturnLabel => 'Rejesha';

  @override
  String get returnOneLess => 'Punguza moja';

  @override
  String get returnOneMore => 'Ongeza moja';

  @override
  String get returnDamaged => 'Imeharibika';

  @override
  String get returnDamagedNoPlace =>
      'Tawi hili halina sehemu ya kutengea bidhaa zilizoharibika. Mwombe msimamizi aongeze moja, au rejesha bidhaa kama kawaida.';

  @override
  String get returnExchange => 'Badilisha na bidhaa za kikapu';

  @override
  String get returnExchangeEmptyBasket =>
      'Weka kwanza bidhaa mpya kwenye kikapu. Kisha fungua risiti hii tena na ubonyeze Badilisha.';

  @override
  String get returnExchangeNoPrice =>
      'Kuna bidhaa kwenye kikapu isiyo na bei. Rekebisha bei kwanza, kisha ujaribu kubadilisha tena.';

  @override
  String get returnExchangeCurrency =>
      'Kikapu lazima kiwe kwa sarafu ileile ya risiti.';

  @override
  String get returnExchangeTitle => 'Kubadilisha bidhaa';

  @override
  String get returnExchangeBack => 'Bidhaa zinazorudishwa';

  @override
  String get returnExchangeNew => 'Bidhaa mpya';

  @override
  String get returnExchangePays => 'Mteja analipa';

  @override
  String get returnExchangeReceives => 'Mteja anapokea';

  @override
  String get returnExchangeEven =>
      'Thamani ni sawa. Hakuna pesa ya kulipa au kurudisha.';

  @override
  String get returnExchangeCashReceived => 'Taslimu iliyopokelewa';

  @override
  String get returnExchangeShort =>
      'Taslimu iliyopokelewa ni pungufu ya kiasi anachotakiwa kulipa mteja.';

  @override
  String get returnExchangeEstimate =>
      'Kiasi hiki ni makadirio. ERP itakokotoa kiasi kamili utakapothibitisha.';

  @override
  String get returnExchangeConfirm => 'Thibitisha';

  @override
  String get returnExchangeDone => 'Bidhaa zimebadilishwa';

  @override
  String get returnExchangePaid => 'Mteja amelipa tofauti';

  @override
  String get returnExchangeReceipt => 'Risiti mpya';

  @override
  String get returnExchangePending =>
      'ERP haikujibu, kwa hiyo hatujui kama mabadilishano yamehifadhiwa. Usitoe pesa yoyote, na usiuze kikapu hiki tena.\n\nBonyeza Jaribu tena: ombi lilelile litatumwa tena, na ERP haitahifadhi mara mbili.';

  @override
  String returnExchangeApproval(String number, String amount, String total) {
    return 'Risiti $number: badilisha bidhaa za takriban $amount na bidhaa mpya za $total';
  }

  @override
  String get returnPendingBody =>
      'ERP haikujibu, kwa hiyo hatujui kama pesa imerejeshwa. Usitoe pesa yoyote bado.\n\nBonyeza Jaribu tena: ombi lilelile litatumwa tena, na ERP haitarejesha pesa mara mbili.';

  @override
  String get returnGiveCustomer => 'Mpe mteja';

  @override
  String get returnInCashFromDrawer => 'taslimu kutoka droo ya pesa';

  @override
  String returnRefundNo(String number) {
    return 'Marejesho $number';
  }

  @override
  String returnRefundNoApproved(String number, String name) {
    return 'Marejesho $number · yameidhinishwa na $name';
  }

  @override
  String get returnPrintSlip => 'Chapisha stakabadhi';

  @override
  String get serialTitle => 'IMEI / namba ya utambulisho';

  @override
  String serialTag(int done, int needed) {
    return 'IMEI $done/$needed';
  }

  @override
  String serialPrompt(String name, int done, int needed) {
    return 'Skani au andika namba ya kila $name. $done kati ya $needed zimeingizwa.';
  }

  @override
  String get serialAdd => 'Ongeza namba';

  @override
  String serialRemove(String number) {
    return 'Ondoa $number';
  }

  @override
  String serialMissing(String name) {
    return 'Ingiza IMEI / namba ya utambulisho ya kila $name kabla ya malipo.';
  }

  @override
  String serialNotInStock(String number) {
    return '$number haipo stoo. Tayari imeuzwa au imetolewa.';
  }

  @override
  String serialAlreadyInBasket(String number) {
    return '$number tayari ipo kwenye mauzo haya.';
  }

  @override
  String get serialTooLong => 'Namba hiyo ni ndefu mno.';

  @override
  String serialEnough(int needed) {
    return 'Namba zote $needed zimeingizwa. Ondoa moja ili kubadilisha.';
  }

  @override
  String serialNoAmount(String name) {
    return '$name huuzwa kwa IMEI / namba ya utambulisho, si kwa kiasi cha pesa.';
  }

  @override
  String serialWholeOnly(String name) {
    return '$name huuzwa kwa IMEI / namba ya utambulisho, hivyo idadi lazima iwe namba kamili.';
  }

  @override
  String serialNotOffline(String name) {
    return 'IMEI / namba ya utambulisho ya $name lazima ihakikiwe, hivyo haiwezi kuuzwa nje ya mtandao.';
  }

  @override
  String get serialReturnTick => 'Weka tiki kwa kila kifaa kilichorudishwa.';

  @override
  String get prtSerial => 'IMEI/SN';

  @override
  String get prtWarrantyUntil => 'Dhamana hadi';

  @override
  String get batchTitle => 'Bechi';

  @override
  String batchNumber(String number) {
    return 'Bechi $number';
  }

  @override
  String batchExpires(String date) {
    return 'Muda unaisha $date';
  }

  @override
  String get batchNone => 'Haina bechi';

  @override
  String get batchExpired => 'Muda umeisha';

  @override
  String get batchExpiresSoon => 'Muda unakaribia kuisha';

  @override
  String get batchNotEnough => 'Haitoshi';

  @override
  String get batchAutomatic => 'Otomatiki';

  @override
  String get batchAutomaticHint => 'Inayoisha muda mapema kwanza';

  @override
  String get payApproveExpired =>
      'Pata idhini ya meneja kuuza bidhaa iliyoisha muda';

  @override
  String get stepUpExpiredTitle => 'Idhini ya meneja — bidhaa iliyoisha muda';

  @override
  String get stepUpExpiredPurpose =>
      'Uza bidhaa hizi ingawa muda wa bechi umeisha.';

  @override
  String get prtBatch => 'Bechi';

  @override
  String get prtExpiry => 'Mwisho';

  @override
  String get displaySection => 'Skrini ya mteja';

  @override
  String get displayEnable => 'Skrini ya mteja imeunganishwa kwenye till hii';

  @override
  String get displayKind => 'Aina ya skrini';

  @override
  String get displayKindNumbers => 'Namba tu (LED)';

  @override
  String get displayKindText => 'Mistari miwili ya maandishi';

  @override
  String get displayCommands => 'Aina ya amri';

  @override
  String get displayCommandsPlain => 'Maandishi ya kawaida';

  @override
  String get displayPort => 'Mlango wa COM';

  @override
  String get displayPortNone => '— chagua —';

  @override
  String get displayNoPorts =>
      'Hakuna mlango wa COM uliopatikana. Chomeka skrini, sakinisha programu yake ya USB kama ipo, kisha fungua ukurasa huu tena.';

  @override
  String get displayBaud => 'Kasi (baud)';

  @override
  String get displayLights => 'Tumia taa za JUMLA na CHENJI';

  @override
  String get displayIdleText => 'Maandishi kati ya mauzo';

  @override
  String get displayIdleHint => 'Tupu = jina la duka';

  @override
  String get displayTest => 'Jaribu skrini';

  @override
  String displayTestSentNumbers(String port) {
    return 'Imetumwa kwa $port. Skrini inapaswa kuonyesha 12345.67. Kama sivyo, jaribu kasi au mlango mwingine.';
  }

  @override
  String displayTestSentText(String port) {
    return 'Imetumwa kwa $port. Skrini inapaswa kuonyesha TEST na 12,345.67. Kama sivyo, jaribu kasi, mlango au aina nyingine ya amri.';
  }

  @override
  String displayTestFailed(String port) {
    return 'Imeshindikana kufikia skrini kwenye $port. Angalia waya, na kwamba hakuna programu nyingine inayotumia mlango huo.';
  }

  @override
  String get displayChoosePort => 'Chagua mlango wa COM wa skrini ya mteja.';

  @override
  String get poleWelcome => 'KARIBU';

  @override
  String get poleTotal => 'JUMLA';

  @override
  String get polePaid => 'UMELIPA';

  @override
  String get poleChange => 'CHENJI';

  @override
  String get poleThanks => 'ASANTE';

  @override
  String get msgOrderDelivery => 'Kupelekwa';

  @override
  String get enumLabelTenderDeposit => 'Amana ya nafasi';

  @override
  String get enumLabelPayoutTips => 'Bakshishi waliyolipwa wahudumu';

  @override
  String get enumLabelPayoutDepositRefund => 'Amana za nafasi zilizorudishwa';

  @override
  String get soldOutBadge => 'Imeisha';

  @override
  String soldOutLeftBadge(String n) {
    return 'Zimebaki $n';
  }

  @override
  String soldOutRefused(String name) {
    return '$name imeisha.';
  }

  @override
  String soldOutOnlyLeft(String name, String n) {
    return '$name: zimebaki $n tu.';
  }

  @override
  String soldOutBackOn(String name) {
    return '$name inapatikana tena.';
  }

  @override
  String soldOutMarked(String name) {
    return '$name imewekwa kuwa imeisha.';
  }

  @override
  String soldOutLimited(String name, String n) {
    return '$name: zimebaki $n za kuuza.';
  }

  @override
  String get soldOutTitle => 'Zilizoisha leo';

  @override
  String get soldOutMenuSubtitle =>
      'Weka alama ya bidhaa iliyoisha, au zilizobaki ngapi';

  @override
  String get soldOutFind => 'Tafuta bidhaa ya kuwekea alama';

  @override
  String get soldOutNone => 'Hakuna bidhaa iliyoisha.';

  @override
  String soldOutMarkedBy(String name) {
    return 'Imewekwa na $name';
  }

  @override
  String get soldOutAvailable => 'Inapatikana tena';

  @override
  String get soldOutTodayOnly =>
      'Orodha hii inajifuta yenyewe siku mpya ya biashara ikianza.';

  @override
  String get soldOutHowManyLeft => 'Zimebaki ngapi?';

  @override
  String get soldOutSetLeft => 'Uza idadi hii tu';

  @override
  String moneyMaybeRecorded(String msg) {
    return '$msg Huenda tayari imerekodiwa.';
  }

  @override
  String get moneyNowRecorded => 'Sasa imerekodiwa.';

  @override
  String get moneyNoAnswer =>
      'Seva haijajibu. Huenda tayari imerekodiwa. Jaribu tena: haiwezi kurekodiwa mara mbili.';

  @override
  String get moneyUnfinishedTitle => 'Maliza hii kwanza';

  @override
  String get moneyUnfinishedBody =>
      'Seva haikujibu, kwa hiyo huenda imerekodiwa au haijarekodiwa. Itume tena: haiwezi kurekodiwa mara mbili.';

  @override
  String get moneyRemoveEntry => 'Iondoe';

  @override
  String get moneyLater => 'Baadaye';

  @override
  String get moneySendAgain => 'Tuma tena';

  @override
  String get moneyPaidBy => 'Imelipwa kwa';

  @override
  String get moneySlipNoPrinter =>
      'Imerekodiwa. Hakuna printa ya risiti iliyowekwa, kwa hiyo karatasi haikuchapishwa.';

  @override
  String moneySlipNotPrinted(String error) {
    return 'Imerekodiwa, lakini karatasi haikuchapishwa: $error';
  }

  @override
  String get moneyMobileRefNeeded =>
      'Weka namba ya kumbukumbu ya malipo ya simu.';

  @override
  String get moneyReference => 'Namba ya kumbukumbu';

  @override
  String get moneyReferenceOptional => 'Namba ya kumbukumbu (si lazima)';

  @override
  String get tipTitle => 'Bakshishi';

  @override
  String get tipAdd => 'Bakshishi';

  @override
  String get tipHint => 'Bakshishi ni ya mhudumu. Haihesabiwi kwenye bili.';

  @override
  String get tipNone => 'Hakuna bakshishi';

  @override
  String get tipCheckTitle => 'Bakshishi hii ni sahihi?';

  @override
  String tipCheckBody(String tip, String total) {
    return 'Bakshishi ni $tip kwenye bili ya $total.';
  }

  @override
  String get tipCheckChange => 'Ibadilishe';

  @override
  String get tipCheckYes => 'Ndiyo, ni sahihi';

  @override
  String get tipNotOffered => 'Seva hii bado hairekodi bakshishi.';

  @override
  String tipRecorded(String amount, String name) {
    return 'Bakshishi ya $amount imerekodiwa kwa $name.';
  }

  @override
  String get tipVoidTitle => 'Ondoa bakshishi';

  @override
  String get tipVoid => 'Ondoa';

  @override
  String tipForOrder(String order) {
    return 'Bakshishi ya $order';
  }

  @override
  String tipGoesTo(String name) {
    return 'Ni ya $name';
  }

  @override
  String get tipPayTitle => 'Lipa bakshishi ya mhudumu';

  @override
  String get tipPaySubtitle => 'Mpe mhudumu bakshishi yake kutoka droo';

  @override
  String get tipPayNone => 'Hakuna bakshishi inayosubiri kulipwa.';

  @override
  String tipPayTooMuch(String amount) {
    return 'Mhudumu huyu anadai $amount tu.';
  }

  @override
  String tipPayDetail(String amount, String name) {
    return 'Lipa bakshishi ya $amount kwa $name';
  }

  @override
  String tipPaid(String amount, String name) {
    return 'Bakshishi ya $amount imelipwa kwa $name.';
  }

  @override
  String get tipPayAction => 'Lipa';

  @override
  String get tipPayWho => 'Mhudumu';

  @override
  String get tipPayHint =>
      'Pesa taslimu kutoka droo. Karatasi itachapishwa mhudumu asaini.';

  @override
  String get bookStatusBooked => 'Imehifadhiwa';

  @override
  String get bookStatusSeated => 'Wamefika';

  @override
  String get bookStatusNoShow => 'Hawakufika';

  @override
  String get bookStatusCancelled => 'Imeghairiwa';

  @override
  String get bookReserved => 'Imehifadhiwa';

  @override
  String bookReservedAt(String time) {
    return 'Imehifadhiwa $time';
  }

  @override
  String bookReservedTitle(String table) {
    return '$table imehifadhiwa';
  }

  @override
  String bookReservedBody(String name, int people, String time) {
    return 'Kwa $name, watu $people, saa $time.';
  }

  @override
  String get bookSeatAnyway => 'Weka wageni wengine';

  @override
  String get bookNotOffered => 'Seva hii bado haipokei nafasi za kuhifadhi.';

  @override
  String bookSaved(String name) {
    return 'Nafasi ya $name imehifadhiwa.';
  }

  @override
  String get bookWhichTable => 'Meza ipi?';

  @override
  String get bookGiveBackFirst => 'Rudisha amana kwanza, kisha ghairi.';

  @override
  String bookCancelTitle(String name) {
    return 'Ghairi nafasi ya $name?';
  }

  @override
  String get bookCancel => 'Ghairi nafasi';

  @override
  String get bookCancelled => 'Nafasi imeghairiwa.';

  @override
  String bookNoShowTitle(String name) {
    return '$name hakufika?';
  }

  @override
  String get bookNoShowDeposit =>
      'Amana inabaki hapa hadi irudishwe au ibaki kuwa ya mgahawa.';

  @override
  String get bookNoShow => 'Hawakufika';

  @override
  String get bookNoShowSaved => 'Imewekwa kuwa hawakufika.';

  @override
  String get bookNeedsShift => 'Fungua zamu kwanza.';

  @override
  String bookDepositTaken(String money) {
    return 'Amana ya $money imepokelewa.';
  }

  @override
  String bookDepositGivenBack(String money) {
    return 'Amana ya $money imerudishwa.';
  }

  @override
  String bookDepositKept(String money) {
    return 'Amana ya $money imebaki kwa mgahawa.';
  }

  @override
  String get bookTitle => 'Nafasi zilizohifadhiwa';

  @override
  String get bookDayBefore => 'Siku iliyotangulia';

  @override
  String get bookDayAfter => 'Siku inayofuata';

  @override
  String bookToday(String date) {
    return 'Leo, $date';
  }

  @override
  String get bookNew => 'Hifadhi nafasi';

  @override
  String get bookEdit => 'Badilisha nafasi';

  @override
  String get bookNone => 'Hakuna nafasi iliyohifadhiwa siku hii.';

  @override
  String get bookTakeDeposit => 'Pokea amana';

  @override
  String get bookGiveBack => 'Rudisha amana';

  @override
  String get bookKeepDeposit => 'Amana ibaki kwa mgahawa';

  @override
  String bookDepositHeld(String money) {
    return 'Amana iliyopo: $money';
  }

  @override
  String get bookArrived => 'Wamefika';

  @override
  String get bookNameNeeded => 'Weka jina la mgeni.';

  @override
  String get bookPartyNeeded => 'Weka idadi ya watu.';

  @override
  String get bookGuestName => 'Jina la mgeni';

  @override
  String get bookPhone => 'Simu';

  @override
  String get bookPeople => 'Watu';

  @override
  String get bookHowLong => 'Kwa muda gani';

  @override
  String bookHours(String h) {
    return 'Saa $h';
  }

  @override
  String get bookTables => 'Meza (acha wazi kuchagua wakifika)';

  @override
  String get bookNote => 'Maelezo';

  @override
  String bookOnlyHeld(String money) {
    return 'Amana iliyopo ni $money tu.';
  }

  @override
  String get bookTakeDepositHint =>
      'Itapunguzwa kwenye bili wageni wakifika. Karatasi itachapishwa.';

  @override
  String get bookGiveBackHint =>
      'Pesa taslimu kutoka droo. Meneja anaidhinisha.';

  @override
  String bookKeepDepositHint(String money) {
    return 'Wageni hawakufika. $money inakuwa ya mgahawa. Meneja anaidhinisha.';
  }

  @override
  String get dlvPreparing => 'Inaandaliwa';

  @override
  String get dlvOut => 'Imetoka kupelekwa';

  @override
  String get dlvDelivered => 'Imefikishwa';

  @override
  String get dlvReturned => 'Imerudi';

  @override
  String get dlvNameNeeded => 'Weka jina la mteja.';

  @override
  String get dlvPhoneNeeded => 'Weka namba ya simu.';

  @override
  String get dlvAddressNeeded => 'Weka mahali inapopelekwa.';

  @override
  String get dlvNew => 'Oda ya kupeleka';

  @override
  String get dlvChange => 'Maelezo ya kupeleka';

  @override
  String get dlvCustomerName => 'Jina la mteja';

  @override
  String get dlvAddress => 'Anwani au maelekezo';

  @override
  String dlvFee(String currency) {
    return 'Gharama ya kupeleka ($currency)';
  }

  @override
  String get dlvRider => 'Dereva';

  @override
  String get dlvRiderLater => 'Chagua baadaye';

  @override
  String get dlvStart => 'Anza oda';

  @override
  String get dlvWhichRider => 'Dereva yupi?';

  @override
  String get dlvNoRiders =>
      'Bado hakuna madereva. Waongeze kwenye Oda za kupeleka > Madereva.';

  @override
  String get dlvNotOffered => 'Seva hii bado haipokei oda za kupeleka.';

  @override
  String dlvOutSaved(String order) {
    return '$order imetoka kupelekwa.';
  }

  @override
  String dlvReturnedTitle(String order) {
    return '$order imerudi?';
  }

  @override
  String get dlvCameBack => 'Imerudi';

  @override
  String get dlvReturnedHint => 'Sema kwa nini, kwa mfano hakukuwa na mtu.';

  @override
  String dlvReturnedSaved(String order) {
    return '$order imerudi. Ifute au ighairi kama haitauzwa.';
  }

  @override
  String get dlvSaved => 'Maelezo ya kupeleka yamehifadhiwa.';

  @override
  String get dlvTitle => 'Oda za kupeleka';

  @override
  String get dlvMoneyFromRider => 'Pesa kutoka kwa dereva';

  @override
  String get dlvRiders => 'Madereva';

  @override
  String get dlvNone => 'Hakuna oda za kupeleka.';

  @override
  String get dlvOpenOrder => 'Fungua oda';

  @override
  String get dlvCancelled => 'Imeghairiwa';

  @override
  String get dlvPaid => 'Imelipwa';

  @override
  String get dlvSendOut => 'Mpe dereva';

  @override
  String dlvDeliveredSaved(String order) {
    return '$order imefikishwa.';
  }

  @override
  String get dlvMore => 'Zaidi';

  @override
  String get dlvRiderNameNeeded => 'Weka jina la dereva.';

  @override
  String get dlvRiderName => 'Jina la dereva';

  @override
  String get dlvAddRider => 'Ongeza dereva';

  @override
  String get dlvNoCustomer => 'Chagua kwanza mteja wa mauzo ya taslimu.';

  @override
  String get dlvNothingOwed => 'Hakuna dereva mwenye pesa ya kuleta.';

  @override
  String dlvMoneyTaken(String money, String name) {
    return '$money imepokelewa kutoka kwa $name.';
  }

  @override
  String dlvOrders(int n) {
    return 'Oda: $n';
  }

  @override
  String get dlvPickOrders => 'Weka alama kwenye oda zinazolipwa.';

  @override
  String dlvMoneyFromRiderName(String name) {
    return 'Pesa kutoka kwa $name';
  }

  @override
  String get dlvToCollect => 'Ya kupokea';

  @override
  String dlvFeeIncluded(String amount) {
    return 'Pamoja na gharama ya kupeleka $amount';
  }

  @override
  String chargeIncluded(String percent) {
    return 'Pamoja na malipo ya huduma $percent%';
  }

  @override
  String get chargeRemoveTitle => 'Ondoa malipo ya huduma';

  @override
  String get chargeRemove => 'Ondoa malipo';

  @override
  String get chargeRemoveHint => 'Kwa nini meza hii hailipi?';

  @override
  String get chargeRemoved => 'Malipo ya huduma yameondolewa';

  @override
  String get chargeRestore => 'Rudisha malipo ya huduma';

  @override
  String get chargeRestored => 'Malipo ya huduma yamerudi kwenye bili.';

  @override
  String get cookedTitle => 'Chakula kilikuwa kimepikwa?';

  @override
  String get cookedBody =>
      'Chakula au vinywaji vilivyoandaliwa vinahesabiwa kuwa vimeharibika.';

  @override
  String get cookedYes => 'Ndiyo, tayari';

  @override
  String get cookedNo => 'Hapana, bado';

  @override
  String payServiceCharge(String percent) {
    return 'Malipo ya huduma $percent%';
  }

  @override
  String get payDeliveryFee => 'Gharama ya kupeleka';

  @override
  String payUseDeposit(String amount) {
    return 'Tumia amana ya nafasi ($amount)';
  }

  @override
  String get payDepositUsed => 'Amana ya nafasi';

  @override
  String get payLeftToPay => 'Ya kulipa sasa';

  @override
  String payTipAmount(String amount) {
    return 'Bakshishi $amount';
  }

  @override
  String get payChangeAfterTip => 'Chenji ya kutoa, baada ya bakshishi';

  @override
  String get payCollectTip => 'Bado kupokea kwa bakshishi';

  @override
  String get stepUpServiceChargeTitle => 'Idhini ya meneja — malipo ya huduma';

  @override
  String get stepUpServiceChargePurpose =>
      'Ondoa malipo ya huduma kwenye oda hii, au yarudishe.';

  @override
  String get stepUpTipPayoutTitle => 'Idhini ya meneja — bakshishi ya mhudumu';

  @override
  String get stepUpTipPayoutPurpose =>
      'Mpe mhudumu bakshishi yake kutoka droo.';

  @override
  String get stepUpDepositRefundTitle => 'Idhini ya meneja — kurudisha amana';

  @override
  String get stepUpDepositRefundPurpose =>
      'Rudisha amana ya nafasi kwa pesa taslimu.';

  @override
  String get stepUpDepositKeepTitle => 'Idhini ya meneja — amana kubaki';

  @override
  String get stepUpDepositKeepPurpose =>
      'Amana ya wageni ambao hawakufika ibaki kwa mgahawa.';

  @override
  String get stepUpAbandonMoneyTitle =>
      'Idhini ya meneja — ondoa kumbukumbu isiyojulikana';

  @override
  String get stepUpAbandonMoneyPurpose =>
      'Acha kuuliza kuhusu bakshishi, amana au pesa ya dereva ambayo matokeo yake bado hayajulikani.';

  @override
  String get prtSlipDelivery => 'KUPELEKWA';

  @override
  String get prtBillDelivery => 'Kupelekwa';

  @override
  String get prtDeliveryPhone => 'Simu';

  @override
  String get prtDeliveryAddress => 'Peleka';

  @override
  String prtBillServiceCharge(String percent) {
    return 'Huduma $percent%';
  }

  @override
  String get prtBillDeliveryFee => 'Gharama ya kupeleka';

  @override
  String get prtBillDeposit => 'Amana iliyolipwa';

  @override
  String prtBillToPay(String currency) {
    return 'KULIPA $currency';
  }

  @override
  String get prtMoneyShift => 'Zamu';

  @override
  String get prtMoneyAmount => 'Kiasi';

  @override
  String get prtTipPayout => 'BAKSHISHI IMELIPWA';

  @override
  String get prtTipWaiter => 'Mhudumu';

  @override
  String get prtTipSignature => 'Sahihi ya mhudumu:';

  @override
  String get prtDepositTaken => 'AMANA YA NAFASI';

  @override
  String get prtDepositGivenBack => 'AMANA IMERUDISHWA';

  @override
  String get prtDepositBooking => 'Nafasi';

  @override
  String get prtDepositGuest => 'Mgeni';

  @override
  String get prtDepositPhone => 'Simu';

  @override
  String get prtDepositFor => 'Kwa ajili ya';

  @override
  String get prtDepositTable => 'Meza';

  @override
  String get prtDepositPaidBy => 'Imelipwa kwa';

  @override
  String get prtDepositReference => 'Kumbukumbu';

  @override
  String get prtDepositReason => 'Sababu';

  @override
  String get prtRiderMoney => 'PESA KUTOKA KWA DEREVA';

  @override
  String get prtRider => 'Dereva';

  @override
  String get prtRiderSignature => 'Sahihi ya dereva:';

  @override
  String get prtTenderDeposit => 'AMANA YA NAFASI';

  @override
  String get sessionTips => 'Bakshishi za wahudumu (si mauzo)';

  @override
  String get sessionTipsCash => 'Bakshishi (taslimu)';

  @override
  String get sessionDepositsCash => 'Amana za nafasi (taslimu)';

  @override
  String get prtTipsNotSales => 'Bakshishi (si mauzo)';

  @override
  String get prtTipsCash => 'Bakshishi (taslimu)';

  @override
  String get prtDepositsCash => 'Amana za nafasi';

  @override
  String get restOffNeedsManager => 'Hii inahitaji meneja na mtandao.';

  @override
  String get restOffItemLater =>
      'Bidhaa hii inaweza kubadilishwa mtandao ukirudi.';

  @override
  String get restOffNotPossible => 'Haiwezekani bila mtandao.';

  @override
  String get restOffNeedsInternet => 'Hii inahitaji mtandao.';

  @override
  String get restOffDeposit =>
      'Amana haiwezi kutumika bila mtandao. Pokea bili nzima na urudishe amana baadaye, au subiri.';

  @override
  String get restOffUseMainTill => 'Hakuna mtandao. Tumia kaunta kuu.';

  @override
  String get restOffUseMainTillBody =>
      'Oda na malipo yanaendelea kwenye kaunta kuu. Kifaa hiki kitafanya kazi tena mtandao ukirudi.';

  @override
  String get restOffTellTitle => 'Waambie sasa';

  @override
  String restOffStationNoPrinter(int count, String stations) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$stations hazina printa kwenye kaunta hii. Waambie oda hii mwenyewe.',
      one:
          '$stations haina printa kwenye kaunta hii. Waambie oda hii mwenyewe.',
    );
    return '$_temp0';
  }

  @override
  String get restOffNotesTitle => 'Taarifa kutoka kwa seva';

  @override
  String get restOffNotesExplain =>
      'Oda hizi zimehifadhiwa. Hakiki tofauti na mhudumu, kisha funga taarifa hapa.';

  @override
  String restOffNotesCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Seva ina taarifa kuhusu oda $count. Fungua Maelezo.',
      one: 'Seva ina taarifa kuhusu oda 1. Fungua Maelezo.',
    );
    return '$_temp0';
  }

  @override
  String get restOffSending => 'Inatuma oda';

  @override
  String get restOffSendingBody =>
      'Meza zitafunguka tena seva ikishapata oda zote zilizochukuliwa bila mtandao.';

  @override
  String get restOffNoFloor =>
      'Kaunta hii bado haina meza na oda zilizohifadhiwa, kwa hiyo haiwezi kuendesha mgahawa bila mtandao.';

  @override
  String get restOffRefusedTitle => 'Oda ambazo seva haikuzipokea';

  @override
  String get restOffRefusedExplain =>
      'Mwambie meneja. Weka kinachohitajika bado kama oda mpya, kisha funga taarifa hapa.';

  @override
  String get restOffRefusedNoReason => 'Seva haikupokea oda hii.';

  @override
  String get restOffAlreadyPaid => 'Oda hii imeshalipwa kwenye kaunta hii.';

  @override
  String get restOffOrderNotHere =>
      'Hii haijahifadhiwa kwenye kaunta hii. Ifungue mtandao ukirudi.';

  @override
  String restOffAddedByItself(String name) {
    return '$name huongezwa kwenye bili yenyewe.';
  }

  @override
  String get restOffChoiceNotHere =>
      'Chaguo hili halijahifadhiwa kwenye kaunta hii. Chagua lingine.';

  @override
  String get restOffNoteTooLong =>
      'Maelezo ni marefu mno. Yasizidi herufi 200.';

  @override
  String get restOffChargeName => 'Ada ya huduma';

  @override
  String restOffOrdersWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Oda $count zinasubiri kutumwa',
      one: 'Oda 1 inasubiri kutumwa',
    );
    return '$_temp0';
  }

  @override
  String restOffRefusedCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Seva haikupokea oda $count. Fungua Maelezo.',
      one: 'Seva haikupokea oda 1. Fungua Maelezo.',
    );
    return '$_temp0';
  }

  @override
  String get restOffPaymentHeld => 'Malipo ya oda hii yanasubiri meneja.';

  @override
  String get stepUpPrescriptionTitle => 'Idhini ya mfamasia';

  @override
  String get stepUpPrescriptionPurpose => 'Uza dawa hii bila cheti.';

  @override
  String get stepUpWitnessTitle => 'Mtu wa pili';

  @override
  String get stepUpWitnessPurpose =>
      'Thibitisha kuwa dawa hii inayodhibitiwa inauzwa kwa usahihi.';

  @override
  String pharmControlledNotOffline(String name) {
    return '$name ni dawa inayodhibitiwa. Haiwezi kuuzwa bila intaneti.';
  }

  @override
  String get pharmClassPrescription => 'Inahitaji cheti';

  @override
  String get pharmClassControlled => 'Inadhibitiwa';

  @override
  String pharmChooseTitle(String query) {
    return 'Dawa za \"$query\"';
  }

  @override
  String get pharmChooseHint =>
      'Chagua dawa ya kuuza. Angalia jina, nguvu na stoku.';

  @override
  String get pharmEqualTitle => 'Dawa zinazolingana';

  @override
  String pharmEqualHint(String medicine) {
    return 'Dawa, nguvu na aina ileile: $medicine';
  }

  @override
  String get pharmEqualNone => 'Hakuna dawa inayolingana.';

  @override
  String pharmEqualSwapped(String name) {
    return 'Imebadilishwa kuwa $name.';
  }

  @override
  String get pharmEqualLinkDropped =>
      'Cheti hakiruhusu dawa ya jina lingine. Chagua cheti tena.';

  @override
  String get pharmStockUnknown => 'Stoku haijulikani';

  @override
  String get pharmCustomer => 'Mteja';

  @override
  String get pharmPrescription => 'Cheti cha dawa';

  @override
  String get pharmPrescriptions => 'Tafuta cheti cha dawa';

  @override
  String get pharmRxSearchHint => 'Namba au jina la mgonjwa';

  @override
  String get pharmRxNone => 'Hakuna cheti kilichopatikana.';

  @override
  String get pharmRxNew => 'Andika cheti kipya';

  @override
  String pharmRxPaper(String number) {
    return 'Karatasi na. $number';
  }

  @override
  String get pharmRxCancelled => 'Kimefutwa';

  @override
  String pharmRxValidUntil(String date) {
    return 'Kinatumika hadi $date';
  }

  @override
  String pharmRxQty(String allowed, String given, String left) {
    return 'Inaruhusiwa $allowed · Imetolewa $given · Imebaki $left';
  }

  @override
  String pharmRxNow(String quantity) {
    return 'Unaweza kutoa sasa: $quantity';
  }

  @override
  String pharmRxNext(String date) {
    return 'Dawa nyingine kuanzia $date';
  }

  @override
  String get pharmRxGive => 'Toa';

  @override
  String pharmRxInBasket(String medicine) {
    return 'Kwenye kikapu: $medicine';
  }

  @override
  String pharmRxTooMuch(String quantity) {
    return 'Unaweza kutoa $quantity tu sasa.';
  }

  @override
  String get pharmRxNeedQty => 'Andika idadi.';

  @override
  String get pharmRxUse => 'Tumia cheti hiki';

  @override
  String pharmRxLinked(String number) {
    return 'Cheti $number';
  }

  @override
  String get pharmRxNewTitle => 'Cheti kipya';

  @override
  String get pharmPatientFind => 'Tafuta mgonjwa';

  @override
  String get pharmPatientNew => 'Mgonjwa mpya';

  @override
  String get pharmPatientSearchHint => 'Jina au simu';

  @override
  String get pharmPatientName => 'Jina la mgonjwa';

  @override
  String get pharmPatientPhone => 'Simu (si lazima)';

  @override
  String get pharmPatientNone => 'Hakuna mgonjwa aliyepatikana.';

  @override
  String get pharmPatientUnknownOutcome =>
      'Seva haikujibu. Tafuta mgonjwa kabla ya kuongeza tena.';

  @override
  String get pharmRegNo => 'Namba ya usajili (si lazima)';

  @override
  String get pharmFacility => 'Hospitali au kliniki (si lazima)';

  @override
  String get pharmPaperNo => 'Namba ya kwenye karatasi (si lazima)';

  @override
  String get pharmRxDate => 'Tarehe kilipoandikwa';

  @override
  String get pharmRxValid => 'Kinatumika hadi (si lazima)';

  @override
  String get pharmRxRepeats => 'Marudio';

  @override
  String get pharmRxInterval => 'Siku kati ya marudio (si lazima)';

  @override
  String get pharmRxMedicines => 'Dawa';

  @override
  String get pharmRxAddMedicine => 'Ongeza dawa';

  @override
  String get pharmMedicineSearchHint => 'Jina la dawa au namba';

  @override
  String pharmRxQtyUnit(String unit) {
    return 'Idadi ($unit)';
  }

  @override
  String get pharmRxDirections => 'Maelekezo (si lazima)';

  @override
  String get pharmRxAllowEqual => 'Dawa ya jina lingine inaruhusiwa';

  @override
  String get pharmRxNeedPatient => 'Chagua au ongeza mgonjwa.';

  @override
  String get pharmRxNeedPrescriber => 'Andika jina la daktari.';

  @override
  String get pharmRxNeedLines => 'Ongeza dawa, kila moja na idadi yake.';

  @override
  String get pharmRxUnknownOutcome =>
      'Seva haikujibu. Tafuta cheti kabla ya kuhifadhi tena.';

  @override
  String get pharmDispTitle => 'Dawa kwenye mauzo haya';

  @override
  String get pharmNoReason => 'Bila cheti';

  @override
  String get pharmReasonLabel => 'Sababu';

  @override
  String get pharmReasonHint => 'Kwa nini inauzwa bila cheti?';

  @override
  String get pharmPharmacistApprove => 'Idhini ya mfamasia';

  @override
  String get pharmSecondPerson => 'Mtu wa pili';

  @override
  String get pharmSecondPersonNeeded =>
      'Mtu wa pili lazima athibitishe dawa inayodhibitiwa.';

  @override
  String pharmControlledNeedsRx(String name) {
    return '$name ni dawa inayodhibitiwa. Inahitaji cheti.';
  }

  @override
  String pharmNeedsRx(String name) {
    return '$name inahitaji cheti, au sababu ambayo mfamasia ameikubali.';
  }

  @override
  String get pharmNeedsPharmacist => 'Mfamasia lazima aikubali sababu.';

  @override
  String get pharmCollectedBy => 'Aliyechukua dawa (si lazima)';

  @override
  String get pharmCollectedId => 'Namba ya kitambulisho chake (si lazima)';

  @override
  String get pharmNoRxAccess =>
      'Huwezi kufungua vyeti vya dawa. Muulize mfamasia.';

  @override
  String get pharmCheckMedicines => 'Angalia dawa';

  @override
  String get pharmHintRequired =>
      'Chagua cheti, au andika sababu ambayo mfamasia ameikubali.';

  @override
  String get pharmHintControlled =>
      'Chagua cheti. Dawa inayodhibitiwa haiuzwi kamwe bila cheti.';

  @override
  String get pharmHintOverride => 'Mwombe mfamasia aikubali sababu.';

  @override
  String get pharmHintWitness => 'Mwombe mtu wa pili athibitishe.';

  @override
  String get pharmHintQuantity =>
      'Toa idadi ndogo zaidi, au chagua cheti kingine.';

  @override
  String get pharmHintTooSoon =>
      'Muda wa dawa nyingine haujafika. Ondoa dawa au chagua cheti kingine.';

  @override
  String get pharmHintNotValid => 'Angalia cheti au chagua kingine.';

  @override
  String get pharmOffTitle => 'Maelezo ya cheti cha dawa';

  @override
  String get pharmOffBody =>
      'Hakuna intaneti. Andika yaliyo kwenye karatasi. Yanatunzwa kwa siri kwenye kaunta hii hadi yatumwe.';

  @override
  String get pharmOffSkip => 'Uza bila maelezo';

  @override
  String get pharmOffNeedNames => 'Andika mgonjwa na daktari.';

  @override
  String get pharmPendingTitle => 'Maelezo yanahitajika ili kumaliza mauzo';

  @override
  String get pharmTotalChanged => 'Jumla imebadilika. Chukua malipo tena.';

  @override
  String get offerPriceNotReady => 'Bei haikuweza kuhakikiwa. Jaribu tena.';

  @override
  String offerNewTotal(String amount) {
    return 'Bei imebadilika. Jumla mpya ni $amount. Chukua malipo tena.';
  }

  @override
  String get offerYouSaved => 'Umeokoa';

  @override
  String get offerBuyMany => 'Bei ya kununua nyingi';

  @override
  String get offerChecking => 'Inahakiki bei…';

  @override
  String get offerSimpleOnly =>
      'Bila intaneti, ofa rahisi za bei tu ndizo zinatumika.';

  @override
  String get billDiscTitle => 'Punguzo la bili';

  @override
  String get billDiscReason => 'Sababu';

  @override
  String get billDiscDamaged => 'Bidhaa zimeharibika';

  @override
  String get billDiscLoyal => 'Mteja wa kudumu';

  @override
  String get billDiscBulk => 'Ananunua nyingi';

  @override
  String get billDiscMatch => 'Kulingana na bei ya duka lingine';

  @override
  String get billDiscRounding => 'Kukamilisha hesabu';

  @override
  String get billDiscOther => 'Nyingine';

  @override
  String billDiscApproval(String amount, String reason) {
    return 'Punguzo la bili $amount ($reason)';
  }

  @override
  String get billDiscNotOffline =>
      'Ondoa punguzo la bili: linahitaji intaneti.';

  @override
  String get prtYouSaved => 'UMEOKOA:';

  @override
  String get prtBillDiscount => 'PAMOJA NA PUNGUZO LA BILI:';

  @override
  String get pharmQtyNeeded => 'Weka idadi zaidi ya sifuri.';

  @override
  String get enumLabelTenderVoucher => 'Vocha';

  @override
  String get enumLabelTenderPoints => 'Pointi';

  @override
  String get prtTenderVoucher => 'VOCHA';

  @override
  String get prtTenderPoints => 'POINTI';

  @override
  String prtVoucherLeft(String last4) {
    return 'SALIO LA VOCHA $last4:';
  }

  @override
  String get prtPointsEarned => 'POINTI ZILIZOPATIKANA:';

  @override
  String get prtPointsBalance => 'SALIO LA POINTI:';

  @override
  String get prtVoucher => 'VOCHA YA ZAWADI';

  @override
  String get prtVoucherCode => 'Namba ya vocha:';

  @override
  String get prtVoucherAmount => 'Kiasi:';

  @override
  String get prtVoucherUntil => 'Mwisho wa matumizi:';

  @override
  String get prtVoucherPaidBy => 'Malipo kwa:';

  @override
  String get prtRefundVoucher => 'KWENYE VOCHA:';

  @override
  String get prtRefundPoints => 'KWA POINTI:';

  @override
  String get prtPointsTakenBack => 'POINTI ZILIZOONDOLEWA:';

  @override
  String get rwdOnlineOnly => 'Pointi na vocha zinahitaji intaneti.';

  @override
  String get rwdEstimatedRefund => 'Makadirio ya marejesho';

  @override
  String get rwdNoCashBack => 'Hakuna pesa taslimu ya kurudisha';

  @override
  String rwdReturnConfirm(int count, String amount) {
    return 'Rejesha bidhaa $count zenye thamani ya takriban $amount?';
  }

  @override
  String get rwdReturnNote =>
      'Pesa iliyolipwa kwa vocha au pointi inarudi huko kwanza, si kwa pesa taslimu.';

  @override
  String get vchPayTitle => 'Lipa kwa vocha';

  @override
  String get vchCode => 'Namba ya vocha';

  @override
  String get vchUse => 'Tumia vocha';

  @override
  String get vchAlreadyUsed => 'Vocha hii tayari iko kwenye malipo haya.';

  @override
  String vchExpired(String date) {
    return 'Vocha hii iliisha muda wake $date.';
  }

  @override
  String get vchCancelled => 'Vocha hii ilifutwa.';

  @override
  String get vchEmpty => 'Vocha hii haina salio.';

  @override
  String vchOtherCurrency(String currency) {
    return 'Vocha hii ni ya $currency.';
  }

  @override
  String get vchNoAnswer => 'Vocha haikuweza kukaguliwa. Jaribu tena.';

  @override
  String vchAdded(String amount, String left) {
    return '$amount imelipwa kwa vocha. Salio ni $left.';
  }

  @override
  String get vchSellTitle => 'Uza vocha ya zawadi';

  @override
  String get vchSellSubtitle => 'Pokea pesa sasa, itumike hapa baadaye';

  @override
  String get vchSellHint =>
      'Mteja analipa sasa na kuitumia baadaye. Si mauzo na haina VAT.';

  @override
  String get vchSellAction => 'Uza vocha';

  @override
  String vchFor(String name) {
    return 'Kwa $name';
  }

  @override
  String get vchNewTitle => 'Vocha mpya';

  @override
  String vchValidUntil(String date) {
    return 'Mwisho wa matumizi $date';
  }

  @override
  String get vchShownOnce =>
      'Namba hii inaonyeshwa sasa tu. Ichapishe au iandike kwa ajili ya mteja.';

  @override
  String get vchPrintAgain => 'Chapisha tena';

  @override
  String get vchGiven => 'Mteja ameipata';

  @override
  String get vchReturnAs => 'Rudisha pesa kwa vocha';

  @override
  String vchReturnConfirm(int count, String amount) {
    return 'Pokea bidhaa $count na utoe vocha ya $amount?';
  }

  @override
  String get vchReturned => 'Imewekwa kwenye vocha';

  @override
  String get ptsPayTitle => 'Lipa kwa pointi';

  @override
  String get ptsToUse => 'Pointi za kutumia';

  @override
  String get ptsUse => 'Tumia pointi';

  @override
  String ptsHas(int count, String points, String amount) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'pointi',
    );
    return 'Mteja ana $_temp0 $points, thamani yake $amount.';
  }

  @override
  String ptsHasTooFew(int count, String points, String min) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'pointi',
    );
    return 'Mteja ana $_temp0 $points. Kiwango cha chini cha kutumia ni $min.';
  }

  @override
  String get ptsNeedCustomer => 'Chagua mteja ili kutumia pointi.';

  @override
  String ptsWorth(String amount) {
    return 'Thamani $amount';
  }

  @override
  String get ptsEnter => 'Weka idadi ya pointi.';

  @override
  String ptsTooMany(int count, String points) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'pointi',
    );
    return 'Hapa zinaweza kutumika $_temp0 zisizozidi $points.';
  }

  @override
  String ptsAtLeast(int count, String points) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'pointi',
    );
    return 'Tumia angalau $_temp0 $points.';
  }

  @override
  String get ptsReturned => 'Imerudishwa kwa pointi';

  @override
  String get ptsTakenBack => 'Pointi zilizoondolewa';

  @override
  String get countWarnTitle => 'Kagua hesabu yako';

  @override
  String countWarnOtherInCash(String amount, String types) {
    return 'Pesa taslimu imezidi kwa $amount, sawa kabisa na iliyolipwa kwa $types kwenye zamu hii. Hesabu pesa taslimu iliyo kwenye droo tu.';
  }

  @override
  String countWarnSameAsOther(String types, String amount) {
    return 'Pesa taslimu na $types ni kiasi kimoja, $amount. Hesabu pesa taslimu iliyo kwenye droo tu.';
  }

  @override
  String countWarnLastCount(String amount) {
    return 'Zamu iliyopita ilihesabu $amount kwenye till hii. Pesa iliyobaki ya zamu hiyo ni pesa ya kuanzia, si mauzo ya zamu hii.';
  }

  @override
  String countWarnNotCounted(String types) {
    return 'Zamu hii ilipokea pesa kwa $types, lakini hujaandika jumla yake.';
  }

  @override
  String get countWarnBack => 'Rudi ukague';

  @override
  String get countWarnCloseAnyway => 'Funga hivyo hivyo';

  @override
  String get countWarnReconcile =>
      'Kufunga hesabu huandika tofauti yote kama pesa iliyozidi au iliyopungua.';

  @override
  String shiftLastCount(String amount) {
    return 'Zamu iliyopita kwenye till hii ilihesabu $amount. Bado ipo kwenye droo?';
  }

  @override
  String get shiftUseLastCount => 'Tumia kama pesa ya kuanzia';
}
