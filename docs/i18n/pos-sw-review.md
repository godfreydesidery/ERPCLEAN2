# OrbixPOS in Swahili — reviewer sheet (G-64)

Draft translations of every screen and printed string in the POS app (Flutter, `pos_app/`), for a Swahili speaker to check before release. Translated by Claude; **not yet reviewed**.

- **1150 strings**, each in `pos_app/lib/l10n/app_en.arb` (English, unchanged) and `pos_app/lib/l10n/app_sw.arb` (Swahili).
- **171 strings are flagged** below as "unsure" — please look at those first.
- Aim: plain Tanzanian shop and restaurant Swahili, short words a cashier or waiter uses every day. Not textbook or literal translations.
- To correct a string, edit the Swahili column (or the `app_sw.arb` value with the same key) and keep anything in `{curly braces}` exactly as it is: the till puts a number or name there.

## How the till uses it

- **Setup** (sign-in screen, gear icon) → Language: *Screen language* (English / Kiswahili) and *Receipt language* (Same as the screen / English / Kiswahili). Also in the session menu → **Language** while signed in. The change applies at once, no restart, and is kept on that till only.
- The receipt language covers sale receipts (including gift, copy and reversed), credit-sale signature lines, kitchen and bar slips, the bill, X-read, Z-read, items-sold report, debt-payment receipt and refund slip. The on-screen receipt preview follows the receipt language too.
- Kitchen and bar slips print in the receipt language of the device that prints them (the till that sends, or a kitchen PC set to "Print ALL slips here").

## Choices the reviewer should confirm

- Terms kept as they are: OrbixPOS, ERP, TRA, EFD, VFD, VAT, TIN, VRN, PIN, X-READ / Z-READ, M-Pesa, product names, numbers, currency codes, the TRA tax letters (A, C, E).
- The receipt is an ordinary (non-fiscal) sales receipt, so its TRA-style labels are translated: JUMLA BILA KODI, KODI A-18%, JUMLA YA KODI, JUMLA PAMOJA NA KODI. If you prefer the Swahili receipt to keep the English TRA wording like an EFD receipt, say so.
- "Not a fiscal receipt" = "SI RISITI YA KODI (EFD)".
- Core words: Mauzo (sale/sales), Risiti (receipt), Jumla (total), Punguzo (discount), Chenji (change), Malipo (payment), Taslimu (cash), Pesa kwa simu (mobile money; "Simu" on short buttons), Kadi, Hundi (cheque), Mkopo / kwa mkopo (credit / on account), Deni (debt), Mteja (customer), Keshia (cashier), Meneja (manager), Mhudumu (waiter), Meza (table), Oda (order), Bili (bill), Zamu (shift/session), Kaunta (till), Droo ya pesa (cash drawer), Pesa ya kuanzia (opening float), Tofauti (variance), Stoku (stock), Bidhaa (item).
- Restaurant: course = "Mlo" (mlo wa kwanza), round of sending = "Awamu", fire a course = "Agiza", takeaway = "Ya kubeba", complimentary = "Bure (ofa)".
- Cash out of the drawer: all payouts = "Pesa iliyotolewa droo"; the "Paid out" type = "Malipo kutoka droo"; refund = "Rejesha pesa"; expense = "Matumizi".
- Invoices count on X/Z-read and screens = "Ankara".

## Left in English on purpose

- Error messages that come from the ERP server (they are English on the server; the till shows them as sent).
- Names of web ERP screens and menu paths quoted inside a Swahili sentence (e.g. "Point of Sale → Restaurant Setup", "Restaurant orders"), because the web ERP is still English.
- Month names in dates (e.g. "Aug 1"): the dates use a fixed English format; numeric dates (23-12-2026) are unaffected.
- Till expense category chips (Transport, Cleaning, Repairs, Meals, Utilities, Stationery): the chip text is saved on the expense and groups the managers' expense report, so translating it per till would split the groups. Owner to decide.
- Text saved to the server: the pharmacy sale notes (Patient / Prescriber / Rx), the default reverse reason "POS reversal", the session number "Offline shift", the approver fallback "a manager", the restaurant order "where" text stored in audit details.
- Quick void-reason chips ARE translated, so on a Swahili till the reason saved with the void is Swahili.

## Strings flagged as unsure

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `enumLabelTenderMobile` | Mobile | Simu | where: Payment type name: mobile money (short, on tender buttons) | Simu = short for 'Pesa kwa simu' on narrow tender buttons; alternative 'Pesa kwa simu' if it fits |
| `enumLabelTenderComplimentary` | Complimentary | Bure (ofa) | where: Payment type name: given away free | Bure (ofa) per glossary; on narrow tender buttons 'Ofa' alone may be better |
| `enumLabelPayoutPaidOut` | Paid out | Malipo kutoka droo | where: Cash payout type (drawer report, payout lists) | Malipo kutoka droo (glossary 'Payout'); alternative 'Pesa iliyotolewa' |
| `enumLabelPayoutExpense` | Expense | Matumizi | where: Cash payout type (drawer report, payout lists) | Matumizi; alternative 'Gharama' |
| `enumLabelModeSupermarket` | Supermarket | Supamaketi | where: Register mode name (mode menu, open shift) | Supamaketi (loanword); alternative 'Duka kubwa' |
| `enumLabelModePharmacy` | Pharmacy | Famasi | where: Register mode name (mode menu, open shift) | Famasi (loanword); alternative 'Duka la dawa' |
| `enumLabelModePharmacyBlurb` | Dispensing with patient & Rx capture | Kutoa dawa, pamoja na mgonjwa na cheti cha daktari | where: Open shift > mode card: one-line description | Rx capture rendered as 'cheti cha daktari' (prescription) |
| `stepUpRestaurantTransferPurpose` | Move a table to another waiter, who then serves it and is credited with its bill. | Hamishia meza kwa mhudumu mwingine; yeye ndiye ataihudumia na bili yake itahesabiwa kwake. | where: Manager approval dialog > what is being approved | 'is credited with its bill' = 'bili yake itahesabiwa kwake'; check it reads naturally |
| `stepUpAbandonSaleTitle` | Manager approval — leave a sale unresolved | Idhini ya meneja — acha mauzo yasiyojulikana | where: Manager approval dialog > title (give up on an unfinished sale) | 'leave a sale unresolved' rendered as 'acha mauzo yasiyojulikana' (sale whose outcome is unknown) |
| `apiErrUnsupportedFormat` | Unsupported request format. | Muundo wa ombi haukubaliki. | where: Error message (any screen): HTTP 415 | technical; rarely shown |
| `offCtlSyncDeferred` | {count, plural, =1{1 sale was made after the system became read-only for an overdue subscription. It stays on this till and is sent again once the subscription is paid.} other{{count} sales were made after the system became read-only for an overdue subscription. They stay on this till and are sent again once the subscription is paid.}} | {count, plural, =1{Mauzo 1 yalifanyika baada ya mfumo kuwa wa kusoma tu kwa sababu ya usajili uliochelewa kulipwa. Yanabaki kwenye kaunta hii na yatatumwa tena usajili ukishalipwa.} other{Mauzo {count} yalifanyika baada ya mfumo kuwa wa kusoma tu kwa sababu ya usajili uliochelewa kulipwa. Yanabaki kwenye kaunta hii na yatatumwa tena usajili ukishalipwa.}} | where: Sync sheet: offline sales kept back (subscription overdue) | subscription = 'usajili' / 'ada ya usajili'; read-only = 'wa kusoma tu'; check wording |
| `offCtlSignInWrongTries` | {count, plural, =1{That is not correct. 1 more try before offline sign-in is locked for 15 minutes.} other{That is not correct. {count} more tries before offline sign-in is locked for 15 minutes.}} | {count, plural, =1{Si sahihi. Umebakiwa na jaribio 1 kabla kuingia nje ya mtandao hakujafungwa kwa dakika 15.} other{Si sahihi. Umebakiwa na majaribio {count} kabla kuingia nje ya mtandao hakujafungwa kwa dakika 15.}} | where: Sign-in screen: wrong offline password/PIN, tries left | 'kabla ... hakujafungwa' — check the negative-before construction reads naturally; alt 'kabla ya kufungiwa kuingia nje ya mtandao kwa dakika 15' |
| `offCtlHeldForReview` | Held for a manager to review. | Yamesimamishwa hadi meneja ayakague. | where: Sync sheet > held sales: default reason | plural agreement assumes 'mauzo' (sale) as subject |
| `appCtlStartupFailed` | OrbixPOS could not finish starting. Check the server address in Server setup, then sign in. If this keeps happening, reinstall OrbixPOS with "Reset this till's settings" ticked. | OrbixPOS imeshindwa kumaliza kuwaka. Kagua anwani ya seva kwenye Server setup, kisha ingia. Tatizo likiendelea, sakinisha OrbixPOS upya ukiwa umechagua "Reset this till's settings". | where: Sign-in screen: start-up failed (Server setup and the installer option keep their English names) | 'Server setup' and "Reset this till's settings" left in English: they name a hidden button and an installer checkbox; update if the setup button gets a Swahili label |
| `appCtlParkedMore` | {first} + {count} more | {first} + nyingine {count} | where: Recall parked sales list: first item name + how many more items | 'nyingine' agrees with bidhaa (N-class); check |
| `msgSubInvoiceOpen` | Invoice {invoiceNo} is open. | Ankara {invoiceNo} bado haijalipwa. | where: Subscription banner: unpaid invoice | 'is open' rendered as 'bado haijalipwa' (still unpaid) |
| `msgSubDue` | Subscription due on {date}. | Ada ya usajili inadaiwa tarehe {date}. | where: Subscription banner: payment due | 'Subscription due' rendered as 'Ada ya usajili inadaiwa' |
| `msgModifierChooseAny` | Choose {min} to any | Chagua {min} au zaidi | where: Restaurant > item options dialog: rule of an option group (no upper limit) | English 'Choose N to any' rendered as 'Chagua N au zaidi' (N or more) |
| `payAgeConfirmBasket` | This basket contains {kinds} items. Confirm you have verified the customer meets the minimum age. | Kikapu hiki kina bidhaa za {kinds}. Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa. | where: Payment > age check dialog body; kinds = minimum ages e.g. '18+, 21+' | {kinds} is '18+' / '21+' -> 'bidhaa za 18+'; check it reads naturally |
| `payAgeOverride` | Override without check | Endelea bila kukagua | where: Payment > age check dialog > button for override holders | 'Endelea bila kukagua' (continue without checking); alt 'Ruka ukaguzi' |
| `payBasketTooOld` | This basket is too old to complete. Nothing was charged — ring it again. | Kikapu hiki ni cha zamani mno kukamilishwa. Hakuna pesa iliyotozwa — anza mauzo upya. | where: Payment > toast on a stale replay | 'ring it again' rendered as 'anza mauzo upya' (start the sale again) |
| `payOnAccountBody` | {amount} goes on {customer}'s account, to be paid later. | {amount} kitawekwa kwenye akaunti ya {customer}, kilipwe baadaye. | where: Payment > on-account confirm dialog body; customer = name or 'the customer' | starts with an amount then 'kitawekwa' (kiasi agreement); check agreement reads well |
| `payTheUnpaidRest` | the unpaid rest | kiasi kilichobaki | where: Manager approval dialog > credit detail when the amount is not known | 'kiasi kilichobaki'; alt 'salio ambalo halijalipwa' |
| `payNoTenders` | Quick-cash or add a tender | Chagua kiasi cha haraka au ongeza malipo | where: Payment > empty tender list (phone) | 'Quick-cash' rendered as 'kiasi cha haraka'; alt 'pesa ya haraka' |
| `payAmbiguous` | No answer from the ERP, so we cannot tell whether this sale went through. Press Retry — it is safe. If the sale was already recorded you will get that same receipt back, never a second charge. | Hakuna jibu kutoka ERP, kwa hiyo hatujui kama mauzo haya yamepita. Bonyeza Rudia mauzo haya — ni salama. Kama mauzo yalisharekodiwa utapata risiti ileile, mteja hatatozwa mara ya pili. | where: Payment > yellow banner when the outcome is unknown | tells the cashier to press 'Rudia mauzo haya' (the Swahili Retry button text) rather than a literal 'Retry' |
| `payFinishOffline` | No connection — finish this sale offline | Hakuna muunganisho — maliza mauzo haya nje ya mtandao | where: Payment > button under the unknown-outcome banner | long button text; alt 'Hakuna mtandao — maliza nje ya mtandao' |
| `payExact` | Exact | Kamili | where: Payment / offline payment > quick-cash button for the exact amount | 'Kamili' on a narrow quick-cash tile; alt 'Sawa kabisa' |
| `payCompGivenToTitle` | Complimentary — given to | Bure (ofa) — amepewa | where: Complimentary dialog > title | 'Bure (ofa) — amepewa' (given to); alt 'Bure (ofa) — kwa nani' |
| `paySplitRest` | Rest | Kilichobaki | where: Split bill > small button filling the rest into this payment type | 'Kilichobaki' is long for the small TextButton beside each split row (English 'Rest'); alt 'Baki' |
| `pendingLeftUnresolved` | Left unresolved. Check Today's sales before ringing it again. | Yameachwa bila kutatuliwa. Angalia Mauzo ya leo kabla ya kuyaingiza tena. | where: Unfinished sale > toast after leaving it unresolved | 'Mauzo ya leo' must match whatever the Today's sales screen is called in Swahili |
| `pendingLeftUnresolvedBy` | Left unresolved, approved by {name}. Check Today's sales before ringing it again. | Yameachwa bila kutatuliwa, imeidhinishwa na {name}. Angalia Mauzo ya leo kabla ya kuyaingiza tena. | where: Unfinished sale > toast after leaving it unresolved with a manager | same as pendingLeftUnresolved (Today's sales menu name) |
| `pendingTitle` | Unfinished sale | Mauzo ambayo hayajakamilika | where: Unfinished sale dialog > title | 'Mauzo ambayo hayajakamilika' is long for a dialog title; alt 'Mauzo yaliyokatizwa' |
| `pendingNotNowWhat` | leaves the question open. The till stays blocked until it is settled. | inaacha swali wazi. Kaunta inabaki imezuiwa hadi litatuliwe. | where: Unfinished sale dialog > explanation after 'Not now — ' (starts lower case) | 'Kaunta inabaki imezuiwa' (till stays blocked) |
| `offPayEnterReference` | Enter the {what}. | Weka {what}. | where: Offline payment > problem line; what = reference name e.g. 'mobile money reference' | {what} comes from offlineReferenceLabel (offline_sale.dart, not this group) and stays English until that file is converted |
| `offPayTitle` | Payment — OFFLINE | Malipo — NJE YA MTANDAO | where: Offline payment > header | 'NJE YA MTANDAO' in capitals; long beside the close button |
| `offPaySubtitle` | Kept on this till and sent to the ERP when the server is back. The receipt is marked OFFLINE. | Yanahifadhiwa kwenye kaunta hii na kutumwa ERP seva ikirudi. Risiti inaandikwa NJE YA MTANDAO. | where: Offline payment > text under the header | keeps the word OFFLINE because it describes the mark printed on the receipt; if the Swahili receipt prints another word, change this to match |
| `offPayRef` | Ref {ref} | Kumb. {ref} | where: Offline payment > tender list > reference under a payment | 'Kumb.' as short for Kumbukumbu |
| `acctOverdue` | Overdue | Imechelewa | where: Customer account figures > label (overdue amount) | 'Imechelewa' for the overdue amount; alt 'Deni lililochelewa' (longer) |
| `acctAvailable` | Available | Kinachopatikana | where: Customer account figures > label (credit still available) | 'Kinachopatikana' for credit still available; alt 'Kilichobaki' |
| `acctOnHoldBadge` | ON HOLD | IMESIMAMISHWA | where: Customer account figures > badge (capitals) | 'IMESIMAMISHWA' for an account on hold; alt 'IMEZUIWA' |
| `acctNoPrinter` | No receipt printer set — configure one in Setup. | Hakuna printa ya risiti — weka moja kwenye Mipangilio. | where: Debt payment > toast when no printer | 'Setup' rendered as 'Mipangilio' - must match the Swahili name of the Setup screen |
| `acctClearsOldest` | The payment clears the oldest unpaid invoices first. Anything over what is owed stays on the account as credit. | Malipo yanalipa kwanza ankara za zamani zaidi ambazo hazijalipwa. Kinachozidi deni kinabaki kwenye akaunti kama salio la mteja. | where: Debt payment dialog > note | 'invoices' rendered as 'ankara'; 'as credit' rendered as 'kama salio la mteja' |
| `prtOfflineNo` | OFFLINE NO: | NAMBA YA NJE YA MTANDAO: | Printed receipt: the till's own number for an offline sale | "NAMBA YA NJE YA MTANDAO" is long (stacks at 58 mm); alternative "NAMBA YA KAUNTA". |
| `prtLinesNotLoaded` | (line detail not loaded) | (bidhaa hazijapatikana) | Printed receipt: no item lines | Fallback when a reprint has no item lines. |
| `prtTotalExclTax` | TOTAL EXCL OF TAX: | JUMLA BILA KODI: | Printed receipt / refund slip: net total | TRA-style labels translated (this receipt is NOT fiscal). Alternative: keep the English TRA wording on Swahili receipts if the owner prefers they match EFD receipts. |
| `prtTaxRate` | TAX A-{rate} | KODI A-{rate} | Printed receipt: VAT per rate; 'A' is the TRA tax letter, keep it | "KODI A-18%" — the letter A is the TRA tax letter and is kept. |
| `prtTotalInclTax` | TOTAL INCL OF TAX: | JUMLA PAMOJA NA KODI: | Printed receipt: grand total | "JUMLA PAMOJA NA KODI" — 21 chars; stacks on its own line at 58 mm when the total is long (by design). |
| `prtTenderComplimentary` | COMPLIMENTARY | BURE (OFA) | Printed receipt: tender name for a sale given away | "BURE (OFA)" for complimentary (given away). |
| `prtInvoices` | Invoices | Ankara | Printed X/Z-read: number of sales | "Ankara" (invoice) used for the count of sales on X/Z-read to match the screen; alternative "Idadi ya mauzo". |
| `prtNotFiscalBanner` | *** NOT A FISCAL RECEIPT *** | *** SI RISITI YA KODI (EFD) *** | Printed X/Z-read and items-sold report footer | "SI RISITI YA KODI (EFD)" for "not a fiscal receipt"; alternative "SI RISITI HALALI YA EFD". |
| `prtGrossSales` | Gross sales | Mauzo yote | Printed Z-read summary | "Mauzo yote" (all sales) for gross sales; alternative "Mauzo ghafi" (more technical). |
| `prtPayouts` | Payouts | Pesa iliyotolewa droo | Printed X/Z-read | Payouts (all cash taken out of the drawer) = "Pesa iliyotolewa droo"; the "Paid out" type stays "Malipo kutoka droo" (enumLabelPayoutPaidOut) so the two lines differ on the X/Z-read. Lead also set sessionPayouts / sessionPayoutTitle to match. |
| `prtSlipVoid` | VOID - DO NOT MAKE | IMEFUTWA - USIANDAE | Printed kitchen/bar void slip (large) | "IMEFUTWA - USIANDAE" (cancelled - do not prepare). Check it reads clearly for cooks. |
| `prtSlipBy` | By | Imetumwa na | Printed kitchen/bar slip: who sent it | "Imetumwa na" (sent by) on kitchen slips. |
| `prtSlipCourse` | -- COURSE {course} -- | -- MLO {course} -- | Printed kitchen/bar slip: course heading | Course = "MLO" (mlo wa kwanza = first course); round of sending = "Awamu". Check with the restaurant screens. |
| `prtBillNet` | Net | Bila VAT | Printed bill: total before VAT | "Bila VAT" (without VAT) for Net on the bill. |
| `prtAppliedTo` | APPLIED TO: | IMELIPIA: | Printed debt-payment receipt: invoices the payment settled | "IMELIPIA:" (paid for) heading over the settled invoices. Check. |
| `prtKeptAsCredit` | KEPT AS CREDIT: | IMEBAKI KAMA SALIO: | Printed debt-payment receipt: overpayment kept on the account | Overpayment left on the customer's account: "IMEBAKI KAMA SALIO". Check. |
| `prtNotFiscal` | Not a fiscal receipt. | Si risiti ya kodi (EFD). | Printed debt-payment receipt / refund slip footer | Same wording as prtNotFiscalBanner. |
| `uiPinDigitsEntered` | {count} of 4 digits entered | Tarakimu {count} kati ya 4 zimewekwa | where: Waiter PIN pad > screen-reader label of the four dots | Screen-reader text; "tarakimu" = digits. |
| `uiKeyShift` | Shift | Herufi kubwa | where: On-screen keyboard > shift key (screen-reader label) | Screen-reader label for the shift key; "Herufi kubwa" (capital letters). |
| `uiKeyEnter` | Enter | Ingiza | where: On-screen keyboard > default text on the Enter key | Enter key text = "Ingiza"; alternative "Endelea". |
| `regChipPrintsSlips` | Prints slips | Inachapisha oda | where: Register top bar > kitchen-printer chip value | English "Prints slips" (kitchen order slips). "Inachapisha oda" is short; alternative "Inachapisha tiketi za oda". |
| `regFinishBeforeSwitch` | Finish or clear the current sale before switching mode. | Maliza au futa mauzo ya sasa kabla ya kubadilisha aina ya kaunta. | where: Register top bar > toast when switching mode with a basket | "mode" (supermarket / pharmacy / restaurant register) rendered as "aina ya kaunta"; alternative "hali" or "mfumo". |
| `regChangeMode` | Change mode | Badilisha aina ya kaunta | where: Register top bar (narrow) > mode menu tooltip | Same "mode" wording as regFinishBeforeSwitch. |
| `regUnitPerPack` | {code} · {factor} per pack | {code} · {factor} kwa pakiti | where: Unit picker > subtitle of a pack unit | "pack" = "pakiti"; alternative "kifurushi". |
| `regCustomerSearchHint` | Search name / code / phone… | Tafuta jina / namba / simu… | where: Customer picker > search box hint | "code" (customer code) rendered as "namba". |
| `dashDaySales` | {count} sales | mauzo {count} | where: Sales dashboard > by day > note beside a day | English always says "sales" (no plural rule), kept identical. |
| `addProdProblemsBody` | But {problems}. Fix it in the ERP under Products. | Lakini {problems}. Rekebisha kwenye ERP chini ya Products. | where: Add product > problems dialog > body; {problems} is the clauses joined | Body is built from clauses (addProdUnroutedProblem, addProdNoPriceListProblem, addProdPriceNotSaved, addProdBarcodeNotSaved) joined with addProdProblemsJoin, as the English code does; the clauses start lower case. "Products" / "Restaurant Setup" kept as the ERP screen names. |
| `addProdPrintsAt` | Prints at | Inachapishwa kwenye | where: Add product > station chips label | "Prints at" (station chips) = "Inachapishwa kwenye"; alternative "Chapisha kwenye". |
| `addProdExempt` | Exempt | Imesamehewa | where: Add product > VAT switch subtitle when off | "Exempt" (VAT) = "Imesamehewa"; alternative "Haina VAT". |
| `addProdCodeOptional` | Code (optional) | Namba ya bidhaa (si lazima) | where: Add product > field label | "Code" rendered as "Namba ya bidhaa"; "Kodi" avoided (tax). |
| `regPreviewNote` | preview — ERP is authoritative | makadirio — ERP ndiyo sahihi | where: Register > note under the total | "preview — ERP is authoritative" = "makadirio — ERP ndiyo sahihi" (estimate, the ERP is right). Alternative "awali — ERP ndiyo ya mwisho". |
| `pharmPrescriber` | Prescriber | Daktari | where: Pharmacy register > prescriber field hint | Glossary: Prescriber = Daktari. |
| `pharmRxNo` | Rx # | Cheti # | where: Pharmacy register > prescription number field hint (narrow) | "Rx #" in a 110-130 px field; "Cheti #" (prescription number). Alternative keep "Rx #". |
| `regOnHold` | Sale on hold. Use Recall when the customer is back. | Mauzo yamewekwa kando. Bonyeza Rudisha mteja akirudi. | where: Register > toast after hold | Refers to the Recall button by its Swahili name "Rudisha"; keep in step with regRecall. |
| `regItemsNotRestored` | {count} item(s) could not be restored — their unit is no longer set up. Scan them again. | Bidhaa {count} hazikuweza kurudishwa — kipimo chake hakipo tena. Ziskani tena. | where: Register > toast after Recall | English keeps "item(s)" (no plural rule); Swahili "Bidhaa {count}" works for any number. "Ziskani" = scan them. |
| `regHold` | Hold | Weka kando | where: Register > hold button; F-key legend | "Weka kando" on a half-width button next to Recall + key cap F9; check it fits. |
| `regRecall` | Recall | Rudisha | where: Register > recall button; F-key legend | "Recall" (bring back a held sale) = "Rudisha"; could be confused with Rejesha (return). Alternative "Endelea" (glossary Resume) or "Fungua". |
| `regRecallCount` | Recall ({count}) | Rudisha ({count}) | where: Register > recall button with the number on hold | Same as regRecall. |
| `regUndoVoid` | Undo void | Rudisha mstari | where: Phone register > void box tooltip when voided | "Undo void" = "Rudisha mstari" (bring the line back); alternative "Ondoa ufutaji". |
| `regColCode` | Code | Namba | where: Register grid > column heading (shown upper case) | "Code" (product code) rendered as "Namba"; "Kodi" avoided (means tax). |
| `regColDisc` | Disc | Punguzo | where: Register grid > column heading (shown upper case, narrow) | Column is 70-82 px and shown upper case: "PUNGUZO" at 11 px may be cut with an ellipsis. Alternative "PUNG." . |
| `regDiscToggle` | − Disc | − Punguzo | where: Register > number pad target toggle | "− Punguzo" on a half-width toggle; check it fits. |
| `regSetDisc` | Set disc | Weka punguzo | where: Register > number pad apply button | "Weka punguzo" on a half-width button; check it fits. |
| `regHeldAt` | {who} · held at {time} | {who} · imewekwa kando saa {time} | where: Recall dialog > row subtitle; {time} is HH:mm | "saa {time}" with a 24-hour HH:mm clock; a Swahili reader may expect Swahili time. Alternative "{who} · kando tangu {time}". |
| `restDlgVoidSentTo` | {station} has already been asked to make this. A VOID slip will print there. | Hii tayari imeagizwa kwa {station}. Karatasi ya VOID itachapishwa huko. | where: Restaurant > void sent item dialog > explanation (station = kitchen/bar station name) | Reworded to 'Hii tayari imeagizwa kwa {station}' (station = Kitchen/Bar name) for natural word order. |
| `restDlgKeepIt` | Keep it | Usifute | where: Restaurant > void sent item dialog > back-out button | 'Usifute' (don't void) for 'Keep it'; alt 'Iache'. |
| `restDlgKeepOrder` | Keep the order | Endelea na oda | where: Restaurant > cancel order dialog > back-out button | 'Endelea na oda' (carry on with the order); alt 'Usighairi'. |
| `restDlgSendFirstBodyOther` | Send them to the kitchen and bar before you {doing}? Items poured or served at the counter can be billed without sending. | Zitume jikoni na baa kabla ya: {doing}? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa. | where: Restaurant > send-first dialog > body for any other action (fallback; doing = action text from the caller) | Fallback only — caller passes English action text; Swahili glues it after 'kabla ya:'. Normally the Bill/Pay keys are used. |
| `restDlgSkipSendOther` | {doing} without sending | {doing} bila kutuma | where: Restaurant > send-first dialog > skip button for any other action (fallback; doing is capitalised) | Fallback only — same as above. |
| `restDlgSlipsNotPrintedBody` | The order IS sent — only the paper is missing. Reprint, or tell the station by hand. | Oda IMETUMWA — karatasi tu ndiyo haipo. Chapisha tena, au waambie wa kituo hicho kwa mdomo. | where: Restaurant > slip failures dialog > explanation | 'tell the station by hand' = 'waambie wa kituo hicho kwa mdomo' (tell them verbally). |
| `restDlgCourse` | Course | Mlo | where: Restaurant > item choices dialog > course section label | Lead unified the restaurant terms: course = "Mlo" (mlo wa kwanza), round of sending = "Awamu", fire = "Agiza". Workers had "Kozi"/"Awamu" and "Anzisha". / Meal course = 'Awamu'; alternative 'Mlo' (Course 2 = 'Mlo wa 2'). Used on fire-course buttons too. |
| `restDlgCourseStarters` | 1 · Starters/Drinks | 1 · Vitangulizi/Vinywaji | where: Restaurant > item choices dialog > course segment 1 | 'Vitangulizi' for starters; some places just say 'Starters' — check with Tulia staff. |
| `restDlgCourseDessert` | 3 · Dessert | 3 · Kitindamlo | where: Restaurant > item choices dialog > course segment 3 | 'Kitindamlo' is standard but may feel formal; alternative 'Dessert'/'Kitamu'. |
| `restDlgHold` | Hold — send when I fire it | Shikilia — tuma nikiagiza | where: Restaurant > item choices dialog > hold switch | 'Shikilia — tuma nikiagiza' (hold, send when I order it); 'fire' has no plain Swahili; alt 'Subirisha — tuma nikisema'. |
| `restDlgFireWhichCourse` | Fire which course? | Agiza mlo upi? | where: Restaurant > fire course dialog > title | 'Fire' rendered as 'Agiza' (order it to the kitchen); alt 'Tuma awamu ipi jikoni?'. |
| `restDlgSplitTitle` | Split the bill — move items to a new check | Gawanya bili — hamisha bidhaa kwenda bili mpya | where: Restaurant > split bill dialog > title | 'check' (split bill part) rendered as 'bili mpya' per glossary Bill = Bili. |
| `restDlgMoveToTable` | Move to table | Hamishia meza nyingine | where: Restaurant > move table dialog > title | 'Hamishia meza nyingine' (move to another table). |
| `restDlgRestaurantOnlyDetail` | This till shows only the Restaurant register: Supermarket and Pharmacy are hidden for everyone who signs in here. | Kaunta hii inaonyesha rejista ya Mgahawa tu: Supermarket na Pharmacy zimefichwa kwa kila anayeingia hapa. | where: Restaurant > device settings > restaurant-only switch detail | Register names Supermarket/Pharmacy left in English as module names; Restaurant rendered 'Mgahawa' — align with whatever the register-picker worker chose. |
| `restDlgNoStations` | No stations are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup). | Hakuna vituo vilivyowekwa kwa tawi hili. Meneja anaviongeza kwenye ERP (Point of Sale → Restaurant Setup). | where: Restaurant > device settings > no kitchen/bar stations (ERP menu path kept in English) | ERP menu path 'Point of Sale → Restaurant Setup' kept in English (the ERP web is English). |
| `restDlgSummaryNone` | No printer from here: slips go to a device that prints {station} (OrbixPOS on the kitchen PC) and to the Kitchen Display. | Hakuna printa kutoka hapa: karatasi zinaenda kwa kifaa kinachochapisha {station} (OrbixPOS kwenye kompyuta ya jikoni) na kwenye Kitchen Display. | where: Restaurant > device settings > station card > how this station prints | 'Kitchen Display' kept in English (product screen name). |
| `waiterNext` | Next | Endelea | where: Restaurant > waiter sign-in dialog > on-screen enter key (username/search field) | On-screen keyboard enter key; 'Endelea' — alt 'Mbele'. Narrow key. |
| `waiterSignInNotAccepted` | That sign-in was not accepted. | Kuingia huko hakukukubaliwa. | where: Restaurant > waiter sign-in dialog > error when the server gives no message | 'Kuingia huko hakukukubaliwa' — alt 'Imeshindwa kuingia.' |
| `restRegCourseSent` | Course {course} sent | Mlo {course} umetumwa | where: Restaurant register > first part of the toast after firing a held course (followed by stations) | Course = 'Kozi' (loanword, hotels); alternatives 'Mlo wa 2' / 'Awamu'. Must match the course wording in restaurant_dialogs (askItemChoices/askFireCourse). |
| `restRegNotPrintedOne` | {action}, but {stations} was not printed: no printer is chosen for it on this till. Choose one in Restaurant > Settings, then reprint. | {action}, lakini {stations} haikuchapishwa: hakuna printa iliyochaguliwa kwenye kaunta hii. Chagua moja kwenye Restaurant > Mipangilio, kisha chapisha tena. | where: Restaurant register > toast when one station slip was handed off but no printer is chosen on this till | Path 'Restaurant > Mipangilio' keeps 'Restaurant' as the module/menu name; align with however the nav label for Restaurant is translated (Mgahawa?). |
| `restRegNotPrintedMany` | {action}, but {stations} were not printed: no printer is chosen for them on this till. Choose one in Restaurant > Settings, then reprint. | {action}, lakini {stations} hazikuchapishwa: hakuna printa iliyochaguliwa kwenye kaunta hii. Chagua moja kwenye Restaurant > Mipangilio, kisha chapisha tena. | where: Restaurant register > toast when several station slips were handed off but no printer is chosen on this till | Same path note as restRegNotPrintedOne. |
| `restRegVoidSent` | Void sent | Taarifa ya kufuta imetumwa | where: Restaurant register > first part of the toast after voiding an item (followed by stations) | 'Taarifa ya kufuta imetumwa' (void notice sent) is long but it is a toast; shorter 'Kufuta kumetumwa'. |
| `restRegMovedToNewCheck` | Moved to a new check, {order}. Open it from the floor. | Zimehamishiwa bili mpya, {order}. Ifungue kutoka ukumbini. | where: Restaurant register > toast after splitting the bill by item | 'ukumbini' = from the floor view; follows restRegFloor choice. |
| `restRegFloor` | Floor | Ukumbi | where: Restaurant register > floor screen title, and the back button on the order screen | 'Ukumbi' (dining hall) for the floor/tables view; alternative 'Meza' (tables). |
| `restRegNewTakeaway` | New takeaway | Oda mpya ya kubeba | where: Restaurant register > floor > button | 'Oda mpya ya kubeba' is long for a floor button; shorter 'Ya kubeba mpya'. |
| `restRegForbidden` | Restaurant orders are not enabled for your login. Ask a manager to give you the "Restaurant orders" permission. | Oda za mgahawa hazijawashwa kwa akaunti yako. Muombe meneja akupe ruhusa ya "Restaurant orders". | where: Restaurant register > floor notice when the login lacks the permission (permission name stays as in the ERP) | Permission name "Restaurant orders" kept in English because it is the ERP (English) permission label. |
| `restRegUnsupported` | This ERP server does not support restaurant orders yet. Update the ERP server, then try again. | Seva hii ya ERP bado haina oda za mgahawa. Sasisha seva ya ERP, kisha jaribu tena. | where: Restaurant register > floor notice against an old server | 'haina oda za mgahawa' (does not have restaurant orders) for 'does not support'; 'Sasisha' = update. |
| `restRegLoadError` | Could not load the floor. Check the connection to the ERP. | Imeshindwa kupakia ukumbi. Angalia muunganisho na ERP. | where: Restaurant register > floor notice on a load error | 'ukumbi' = floor; follows restRegFloor choice. |
| `restRegNoTables` | No tables are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup). Takeaway works meanwhile. | Hakuna meza zilizowekwa kwa tawi hili. Meneja huziongeza kwenye ERP (Point of Sale → Restaurant Setup). Kwa sasa oda za kubeba zinafanya kazi. | where: Restaurant register > floor notice with no tables (ERP menu path stays in English) | ERP menu path 'Point of Sale → Restaurant Setup' kept in English (web ERP is English). |
| `restRegCompletedTodayCount` | Completed today ({count}) | Zilizolipwa leo ({count}) | where: Restaurant register > orders board > switch: paid bills, with count | 'Zilizolipwa leo' (paid today) for 'Completed today' - completed means paid here; literal would be 'Zilizokamilika leo'. |
| `restRegCompletedToday` | Completed today | Zilizolipwa leo | where: Restaurant register > orders board > switch: paid bills | See restRegCompletedTodayCount. |
| `restRegSignOutName` | Sign out {name} | Mtoe {name} | where: Restaurant register > floor > waiter chip delete tooltip | Chip delete tooltip; 'Mtoe {name}' (take {name} out); alternative 'Ondoa {name}'. |
| `restRegAgentInactive` | Not printing yet. Open Settings, choose this PC's printer for a station, and tick "Print ALL slips here". | Bado haichapishi. Fungua Mipangilio, chagua printa ya kompyuta hii kwa kituo, kisha weka tiki kwenye "Print ALL slips here". | where: Restaurant register > kitchen printer screen, not printing; the quoted label is the Settings checkbox | Quotes the Settings checkbox "Print ALL slips here" (restaurant_dialogs.dart, other worker) in English; align with that worker's Swahili label once known. |
| `restRegNewNotSent` | NEW — NOT SENT YET | MPYA — BADO HAZIJATUMWA | where: Restaurant register > order ticket > group heading | 'MPYA — BADO HAZIJATUMWA' group heading (plural items). |
| `restRegFireCount` | Fire ({count}) | Agiza ({count}) | where: Restaurant register > order ticket > button: send held items to the kitchen now | Fire (start held items) = 'Anzisha'; alternatives 'Pika', 'Achilia'. Half-width button. |
| `restRegReprintBill` | Reprint bill | Chapisha bili tena | where: Restaurant register > order ticket > button | Half-width ticket button; 'Chapisha bili tena' may wrap; shorter 'Chapisha tena'. |
| `restRegCourseChip` | Course {course} | Mlo {course} | where: Restaurant register > order ticket > unsent item chip | Course = 'Kozi'; see restRegCourseSent. Small chip. |
| `restRegHeld` | Held | Imeshikwa | where: Restaurant register > order ticket > hold chip, held | 'Imeshikwa' for a held item (small chip); alternative 'Imesimamishwa' (longer). |
| `restRegHold` | Hold | Shikilia | where: Restaurant register > order ticket > hold chip, not held | 'Shikilia' = hold back; small chip. |
| `restRegHoldTip` | Hold until fired | Shikilia hadi ianzishwe | where: Restaurant register > order ticket > hold chip tooltip | 'ianzishwe' follows the 'Anzisha' choice for Fire. |
| `restRegRound` | round {round} | awamu {round} | where: Restaurant register > order ticket > sent item, which send it went in | Fire round = 'awamu' (which send batch). |
| `restRegCourseLower` | course {course} | mlo {course} | where: Restaurant register > order ticket > sent item course | Course = 'kozi'; see restRegCourseSent. |
| `restRegOpenMinutes` | {minutes}m | dk {minutes} | where: Restaurant register > orders board > time open in minutes | Time-open abbreviations 'dk' (dakika) and 'saa'; narrow card header. |
| `restRegOpenHours` | {hours}h {minutes}m | saa {hours} dk {minutes} | where: Restaurant register > orders board > time open in hours and minutes | 'saa {h} dk {m}'; see restRegOpenMinutes. |
| `restRegBillPrintedTag` | BILL PRINTED | BILI IMECHAPISHWA | where: Restaurant register > orders board > card tag | 'BILI IMECHAPISHWA' tag in a 130-px column on the board card; may be tight. |
| `restRegHeldTag` | HELD | IMESHIKWA | where: Restaurant register > orders board > item held | 'IMESHIKWA' small tag; see restRegHeld. |
| `restRegTableOccupied` | Occupied | Ina wateja | where: Restaurant register > floor > table tile state | 'Ina wateja' (has customers) on a table tile; alternative 'Imekaliwa'. |
| `sessionFiguresUnavailable` | Shift figures unavailable — reconnect to refresh. | Takwimu za zamu hazipatikani — unganisha tena ili zisasishwe. | where: Session menu > warning under the info tiles | 'unganisha tena ili zisasishwe' - 'sasisha' for refresh; alternative 'onyesha upya'. |
| `sessionOfflineSalesSubtitle` | Sync, held sales, go offline | Sawazisha, mauzo yaliyowekwa kando, nje ya mtandao | where: Session menu > Offline sales row subtitle | 'Sawazisha, mauzo yaliyowekwa kando, nje ya mtandao' - 'go offline' shortened to 'nje ya mtandao'; alternative 'ingia nje ya mtandao'. |
| `sessionPayoutTitle` | Cash payout | Kutoa pesa droo | where: Session menu > row title; Cash payout dialog title | 'Malipo kutoka droo' from the glossary (Payout); also used for sessionPayouts row label. Fairly long for a drawer row title but the row wraps. |
| `sessionReconcileTitle` | Reconcile (Z-read) | Funga hesabu (Z-read) | where: Session menu > row title | Reconcile = 'Funga hesabu' (close the books). Alternatives: 'Linganisha hesabu', 'Hakiki'. Used consistently in sessionReconcileButton, sessionReconcileDialogTitle, sessionReconcilePostsVariance, sessionStatusReconciled ('Hesabu imefungwa'), sessionZReadReprintSubtitle, sessionAvailableOnceReconciled, sessionApprovalNotAccepted, sessionProvisionalNote. |
| `sessionApprovedByFallback` | a manager | meneja | where: Z-read reprint > name used in "Approved by …" when the approver has no name | 'meneja' is spliced into sessionApprovedBy ('Imeidhinishwa na meneja.') - reads naturally. |
| `sessionInvoiceCount` | {count} invoices | Ankara {count} | where: X-read / Z-read sheet > invoice count (always plural in English) | Invoice = 'Ankara' (not in glossary). Alternative 'Risiti {count}' if shops say risiti for every sale. |
| `sessionPayoutLedgerNote` | A paid-out is booked to the ledger as an expense against the drawer, so the reason is what the entry is filed under. | Pesa iliyotolewa huingizwa kwenye leja kama matumizi ya droo, kwa hiyo sababu ndiyo maelezo ya kumbukumbu hiyo. | where: Cash payout dialog > footnote | Accounting wording ('leja', 'kumbukumbu') - check a Swahili-speaking bookkeeper is happy with 'leja'. |
| `sessionExpectedFormula` | Expected = float + cash sales − payouts (cash tenders only; card & mobile money settle separately). | Inayotarajiwa = pesa ya kuanzia + mauzo ya taslimu − pesa iliyotolewa droo (taslimu tu; kadi na pesa kwa simu hulipwa kando). | where: Session closed (supervisor) > formula note | Long formula line; Swahili is longer than English but it wraps (small grey footnote). |
| `sessionSignOutQuestion` | Sign out? | Utoke? | where: Sign out while offline dialog > title | 'Utoke?' (do you want to sign out?); alternative 'Toka?'. |
| `sessionReportsLastDays` | The last {days} days, newest first. | Siku {days} zilizopita, za karibuni kwanza. | where: Session reports > caption under the title | 'Siku {days} zilizopita, za karibuni kwanza' - 'newest first'; alternative 'mpya juu'. |
| `sessionStatusReconciled` | Reconciled | Hesabu imefungwa | where: Session reports > session status word | 'Hesabu imefungwa' (books closed) for a reconciled session; alternative 'Imehakikiwa'. |
| `sessionNetSales` | Net sales | Mauzo halisi | where: Session report sheet > row label | 'Mauzo halisi' for net sales; alternative 'Mauzo baada ya punguzo'. |
| `sessionOfWhichVat` | of which VAT | ikiwemo VAT | where: Session report sheet > row label (VAT inside net sales) | 'ikiwemo VAT' (including VAT) for 'of which VAT'; alternative 'kati yake VAT'. |
| `sessionWaiterVoided` | {qty} voided | {qty} zimefutwa | where: Session report sheet > Waiters row, inside the brackets (formatted quantity) | '{qty} zimefutwa' - 'voided' items; noun class assumes bidhaa (zi-). |
| `sessionNotBilled` | not billed | bili haijatolewa | where: Session report sheet > open bill line part | 'bili haijatolewa' (no bill issued yet). |
| `shiftSalesDashboard` | Sales dashboard | Muhtasari wa mauzo | where: Open shift screen > manager button to open the sales dashboard | "Dashboard" rendered as "Muhtasari wa mauzo" (sales summary); align with whatever the dashboard group uses for the dashboard screen title. |
| `shiftSwitchOfflineAndOpen` | Switch to offline and open shift | Hamia nje ya mtandao, fungua zamu | where: Open shift screen > offline shift card button while still online | Button; Swahili is longer than English ("Hamia nje ya mtandao, fungua zamu"). Full-width-ish button, should fit. |
| `shiftHeldByColleague` | {holder} has a shift open on {till}{since}. A shift only ends once the drawer is counted — that cashier can close it from their own sign-in, or an administrator can close it in the ERP. | {holder} ana zamu iliyo wazi kwenye {till}{since}. Zamu inaisha tu baada ya droo ya pesa kuhesabiwa — keshia huyo anaweza kuifunga akiingia kwa akaunti yake, au msimamizi wa mfumo anaweza kuifunga kwenye ERP. | where: Open shift screen > occupied-till dialog; since = shiftSince text or empty | "administrator" = "msimamizi wa mfumo" (system admin) to keep it apart from a shop supervisor "msimamizi". |
| `shiftSince` |  since {time} |  tangu {time} | where: Open shift screen > appended to the till name in the occupied-till dialogs (note the leading space); time = 09:14 or Aug 1, 09:14 | Glued into sentences as " tangu 09:14"; the earlier-day form uses DateFormat("MMM d") so the month name stays English (e.g. "tangu Aug 1, 09:14"). Lead may want a Swahili-aware date format. |
| `shiftCreate` | Create | Tengeneza | where: Open shift screen > New till dialog button | "Tengeneza" for Create (new till); alternative "Ongeza". |
| `shiftSupervisorReconciles` | A supervisor reconciles the shift to post the variance. The till is free to use now. | Msimamizi atahakiki zamu ili kuingiza tofauti. Kaunta iko tayari kutumika sasa. | where: Open shift screen > cash-up result note | "atahakiki zamu ili kuingiza tofauti" for "reconciles ... to post the variance"; reviewer check wording. |
| `loginEnter` | Enter | Ingiza | where: Sign-in screen > on-screen keyboard Enter key | On-screen keyboard Enter key: "Ingiza"; key is narrow, alternative "Sawa". |
| `loginAsideHeadline` | A fast, dependable till for every counter. | Kaunta ya haraka na ya kuaminika kwa kila biashara. | where: Sign-in screen > wide-screen side panel headline | "for every counter" rendered as "kwa kila biashara" (for every business) to avoid repeating kaunta. |
| `loginAsideTick1` | Fast, scanner-first checkout | Malipo ya haraka kwa kuskani bidhaa | where: Sign-in screen > side panel feature list | "scanner-first checkout" rendered loosely as "Malipo ya haraka kwa kuskani bidhaa". |
| `loginAsideTick4` | Reliable sales that ride out brief network blips | Mauzo yanaendelea hata mtandao ukikatika kwa muda mfupi | where: Sign-in screen > side panel feature list | "ride out brief network blips" rendered loosely ("continue even if the network drops briefly"). |
| `loginAsideTick5` | Built-in X-read, close, and Z-read reconcile | X-read, kufunga zamu na Z-read vimo ndani | where: Sign-in screen > side panel feature list | "X-read, kufunga zamu na Z-read vimo ndani" — loose; reviewer check. |
| `syncLastSync` | Last sync | Ilisawazishwa mwisho | where: Offline sales sheet > row label | "Ilisawazishwa mwisho" (last synced); alternative "Usawazishaji wa mwisho". |
| `syncPricesAsOf` | Prices as of | Bei zilisasishwa | where: Offline sales sheet > row label (value is a date/time) | Row label "Prices as of" rendered "Bei zilisasishwa" (prices updated), value is a date; 150 px label column. |
| `syncStoredWith` | Sales stored with | Mauzo yamehifadhiwa kwa | where: Offline sales sheet > row label (value is the encryption name) | "Sales stored with" + encryption name: "Mauzo yamehifadhiwa kwa"; reviewer check. |
| `syncHeldForManager` | Held for a manager | Yamezuiliwa kwa meneja | where: Offline sales sheet > section label | "Held" = "Yamezuiliwa" (held back); alternative "Yanasubiri meneja". |
| `offlineDetails` | Details | Maelezo | where: Offline strip / switch > button on the strip | "Details" = "Maelezo" (same word the glossary uses for Note); alternative "Zaidi". |
| `offlineBannerDetail` | {count} waiting to sync · prices as of {time} · cash, mobile money or card only — no discounts or refunds | {count} yanasubiri kusawazishwa · bei za {time} · taslimu, pesa kwa simu au kadi tu — hakuna punguzo wala kurejesha pesa | where: Offline strip / switch > offline banner second line; time = HH:mm | "prices as of {time}" rendered "bei za {time}"; time is HH:mm or a dash. |
| `offlineServerBackSignIn` | The server is back. Finish this sale, then sign in online so the offline sales can be sent (by {time} at the latest). | Seva imerudi. Maliza mauzo haya, kisha ingia mtandaoni ili mauzo ya nje ya mtandao yatumwe (si zaidi ya saa {time}). | where: Offline strip / switch > offline banner line; time = HH:mm | "by {time} at the latest" rendered "si zaidi ya saa {time}". |
| `receiptViewReprintSlip` | Reprint slip | Chapisha stakabadhi tena | where: Receipt screen > tooltip on a return row | Refund slip = "stakabadhi" (also returnPrintSlip, returnSlipPrinted); align with the lead's printed refund-slip wording. |
| `receiptViewReverseBody` | This voids the whole sale and reverses revenue, VAT, cash and stock. Allowed while the session is open, and it needs a manager. | Hii inafuta mauzo yote na kurudisha mapato, VAT, taslimu na stoku. Inaruhusiwa zamu ikiwa wazi, na inahitaji meneja. | where: Receipt screen > reverse dialog text | "voids the whole sale" = "inafuta mauzo yote"; "reverses revenue" = "kurudisha mapato". Reviewer check accounting wording. |
| `returnAndRefund` | Return & refund | Rejesha na rudisha pesa | where: Return items dialog > main button | "Return & refund" = "Rejesha na rudisha pesa" on a half-width danger button; may be tight on phones. Alternative "Rejesha bidhaa". |
| `returnEstimateNote` | An estimate. The ERP works out the exact amount, and that is what you give back. | Ni makadirio. ERP itakokotoa kiasi kamili, na hicho ndicho utakachorudisha. | where: Return items dialog > estimate box note | "works out" = "itakokotoa" (will calculate); simpler alternative "itapiga hesabu". |
| `returnRefundNo` | Refund {number} | Marejesho {number} | where: Return items dialog > done panel | "Refund R-123" rendered "Marejesho R-123" (returns); alternative "Urejeshaji pesa". |

## Printed samples

Generated by `pos_app/test/l10n_swahili_test.dart` fixtures. Every line fits the paper (58 mm = 32 columns, 80 mm = 48 columns); a label too long to sit beside its amount gets its own line with the amount under it. Dates/times printed "now" vary.

### Sale receipt — Swahili, 58 mm (32 columns)

```text
          TEMBO GROUP
      Plot 12 Nyerere Road
        TIN: 123-456-789
             Dar HQ
================================
JINA LA MTEJA:   Mama Neema Duka
================================
NAMBA YA RISITI:        INV-0001
TAREHE YA RISITI:     23-12-2026
MUDA WA RISITI:         14:30:00
KESHIA:             Amina Mwanga
MHUDUMU:                    Asha
MEZA / ODA:   Meza T4 / ORD-0007
================================
Bidhaa          Idadi    Kiasi  
Sukari 1kg          2 2,360.00 A
  @ 1,000.00
  punguzo 100.00
Mafuta ya           1 1,180.00 A
kupikia Tembo
lita 5 chupa
kubwa
================================
JUMLA BILA KODI:        3,000.00
KODI A-18%                540.00
JUMLA YA KODI:            540.00
JUMLA PAMOJA NA KODI:
                    TZS 3,540.00
================================
PESA KWA SIMU           2,000.00
TASLIMU                 2,000.00
CHENJI                    460.00

            Asante!
```

### Sale receipt — Swahili, 80 mm (48 columns)

```text
                  TEMBO GROUP
              Plot 12 Nyerere Road
                TIN: 123-456-789
                     Dar HQ
================================================
JINA LA MTEJA:                   Mama Neema Duka
================================================
NAMBA YA RISITI:                        INV-0001
TAREHE YA RISITI:                     23-12-2026
MUDA WA RISITI:                         14:30:00
KESHIA:                             Amina Mwanga
MHUDUMU:                                    Asha
MEZA / ODA:                   Meza T4 / ORD-0007
================================================
Bidhaa                          Idadi    Kiasi  
Sukari 1kg                          2 2,360.00 A
  @ 1,000.00
  punguzo 100.00
Mafuta ya kupikia Tembo lita 5      1 1,180.00 A
chupa kubwa
================================================
JUMLA BILA KODI:                        3,000.00
KODI A-18%                                540.00
JUMLA YA KODI:                            540.00
JUMLA PAMOJA NA KODI:               TZS 3,540.00
================================================
PESA KWA SIMU                           2,000.00
TASLIMU                                 2,000.00
CHENJI                                    460.00

                    Asante!
```

### Same sale receipt — English, 58 mm (unchanged layout, for comparison)

```text
          TEMBO GROUP
      Plot 12 Nyerere Road
        TIN: 123-456-789
             Dar HQ
================================
CUSTOMER NAME:   Mama Neema Duka
================================
RECEIPT NO:             INV-0001
RECEIPT DATE:         23-12-2026
RECEIPT TIME:           14:30:00
CASHIER:            Amina Mwanga
WAITER:                     Asha
TABLE / ORDER:
              Meza T4 / ORD-0007
================================
Description       Qty   Amount  
Sukari 1kg          2 2,360.00 A
  @ 1,000.00
  less disc 100.00
Mafuta ya kupikia   1 1,180.00 A
Tembo lita 5
chupa kubwa
================================
TOTAL EXCL OF TAX:      3,000.00
TAX A-18%                 540.00
TOTAL TAX:                540.00
TOTAL INCL OF TAX:  TZS 3,540.00
================================
MOBILE MONEY            2,000.00
CASH                    2,000.00
CHANGE                    460.00

           Thank you!
```

### Same sale receipt — English, 80 mm

```text
                  TEMBO GROUP
              Plot 12 Nyerere Road
                TIN: 123-456-789
                     Dar HQ
================================================
CUSTOMER NAME:                   Mama Neema Duka
================================================
RECEIPT NO:                             INV-0001
RECEIPT DATE:                         23-12-2026
RECEIPT TIME:                           14:30:00
CASHIER:                            Amina Mwanga
WAITER:                                     Asha
TABLE / ORDER:                Meza T4 / ORD-0007
================================================
Description                       Qty   Amount  
Sukari 1kg                          2 2,360.00 A
  @ 1,000.00
  less disc 100.00
Mafuta ya kupikia Tembo lita 5      1 1,180.00 A
chupa kubwa
================================================
TOTAL EXCL OF TAX:                      3,000.00
TAX A-18%                                 540.00
TOTAL TAX:                                540.00
TOTAL INCL OF TAX:                  TZS 3,540.00
================================================
MOBILE MONEY                            2,000.00
CASH                                    2,000.00
CHANGE                                    460.00

                   Thank you!
```

### Credit sale (on account) — Swahili, 58 mm

```text
          TEMBO GROUP
================================
JINA LA MTEJA:   Mama Neema Duka
================================
NAMBA YA RISITI:        INV-0001
TAREHE YA RISITI:     23-12-2026
MUDA WA RISITI:         14:30:00
KESHIA:                    Amina
================================
Bidhaa          Idadi    Kiasi  
Sukari 1kg          2 2,360.00 A
  @ 1,000.00
  punguzo 100.00
Mafuta ya           1 1,180.00 A
kupikia Tembo
lita 5 chupa
kubwa
================================
JUMLA BILA KODI:        3,000.00
KODI A-18%                540.00
JUMLA YA KODI:            540.00
JUMLA PAMOJA NA KODI:
                    TZS 3,540.00
================================
TASLIMU                 2,000.00
KWA MKOPO               1,540.00

Sahihi ya mteja:

--------------------------------

            Asante!
```

### Gift receipt — Swahili, 58 mm

```text
          TEMBO GROUP
      Plot 12 Nyerere Road
        TIN: 123-456-789
             Dar HQ
================================
JINA LA MTEJA:   Mama Neema Duka
================================
NAMBA YA RISITI:        INV-0001
TAREHE YA RISITI:     23-12-2026
MUDA WA RISITI:         14:30:00
KESHIA:             Amina Mwanga
MHUDUMU:                    Asha
MEZA / ODA:   Meza T4 / ORD-0007
================================
Bidhaa                     Idadi
Sukari 1kg                     2
Mafuta ya kupikia Tembo        1
lita 5 chupa kubwa
================================
* risiti ya zawadi - bila bei *

            Asante!
```

### Reversed sale, reprint — Swahili, 58 mm

```text
          TEMBO GROUP
      Plot 12 Nyerere Road
        TIN: 123-456-789
             Dar HQ
================================
         *** NAKALA ***
================================
JINA LA MTEJA:   Mama Neema Duka
================================
NAMBA YA RISITI:        INV-0001
TAREHE YA RISITI:     23-12-2026
MUDA WA RISITI:         14:30:00
KESHIA:             Amina Mwanga
MHUDUMU:                    Asha
MEZA / ODA:   Meza T4 / ORD-0007
================================
Bidhaa          Idadi    Kiasi  
Sukari 1kg          2 2,360.00 A
  @ 1,000.00
  punguzo 100.00
Mafuta ya           1 1,180.00 A
kupikia Tembo
lita 5 chupa
kubwa
================================
JUMLA BILA KODI:        3,000.00
KODI A-18%                540.00
JUMLA YA KODI:            540.00
JUMLA PAMOJA NA KODI:
                    TZS 3,540.00
================================
PESA KWA SIMU           2,000.00
TASLIMU                 2,000.00
CHENJI                    460.00

            Asante!

     *** IMEBATILISHWA ***
  Imeidhinishwa na Halima Juma
```

### X-read — Swahili, 58 mm

```text
           Cafe Tulia
         Dar es Salaam

             X-READ
   KATI YA ZAMU - SI KUFUNGA

Zamu                    POS-0062
Keshia                     Imani
Ilifunguliwa    2026-12-23 07:30
Imechapishwa    2026-12-23 21:35
--------------------------------
Mauzo (malipo yote) 1,306,020.00
  Taslimu           1,288,000.00
  Simu                 12,020.00
  Bure (ofa)            6,000.00
--------------------------------
Pesa ya kuanzia        20,000.00
Mauzo ya taslimu    1,288,000.00
Pesa iliyotolewa droo  -2,000.00
  Rejesha pesa (2)     -1,500.00
  Malipo kutoka droo (1) -500.00
  Matumizi                 -0.00
--------------------------------
PESA INAYOTARAJIWA TZS
                    1,306,000.00
--------------------------------
Ankara                        40

      X-read haifungi zamu
     wala haifuti chochote.

*** SI RISITI YA KODI (EFD) ***
```

### Z-read (reprint) — Swahili, 58 mm

```text
           Cafe Tulia
         Dar es Salaam

             Z-READ
         MWISHO WA ZAMU

Zamu                    POS-0062
Keshia                     Imani
Ilifunguliwa    2026-12-23 07:30
Ilifungwa       2026-12-23 22:05
Hesabu ilifungwa
                2026-12-23 22:20
Imechapishwa    2026-12-23 21:35
--------------------------------
Mauzo (malipo yote) 1,306,020.00
  Taslimu           1,288,000.00
  Simu                 12,020.00
  Bure (ofa)            6,000.00
--------------------------------
Pesa ya kuanzia        20,000.00
Mauzo ya taslimu    1,288,000.00
Pesa iliyotolewa droo  -2,000.00
  Rejesha pesa (2)     -1,500.00
  Malipo kutoka droo (1) -500.00
  Matumizi                 -0.00
--------------------------------
Pesa inayotarajiwa  1,306,000.00
Pesa iliyohesabiwa  1,305,500.00
TOFAUTI TZS              -500.00
  Droo ina PUNGUFU ya 500.00.
--------------------------------
Ankara                        40

           MUHTASARI
Mauzo yote          1,318,020.00
Punguzo                12,000.00
Mauzo halisi        1,306,020.00
ikiwemo VAT           199,223.39
Miamala                       40
Mauzo yaliyofutwa (2)  12,000.00
Marejesho (1)           1,180.00
--------------------------------
            MAKUNDI
VINYWAJI              238,000.00
--------------------------------
             IDARA
JIKONI                500,000.00
--------------------------------
          WAFANYAKAZI
Imani Samantar (40) 1,306,020.00
--------------------------------

         *** NAKALA ***
  Takwimu ni sawa na za awali.

 Keshia ______________________

 Meneja ______________________

*** SI RISITI YA KODI (EFD) ***
```

### Z-read (reprint) — Swahili, 80 mm

```text
                   Cafe Tulia
                 Dar es Salaam

                     Z-READ
                 MWISHO WA ZAMU

Zamu                                    POS-0062
Keshia                                     Imani
Ilifunguliwa                    2026-12-23 07:30
Ilifungwa                       2026-12-23 22:05
Hesabu ilifungwa                2026-12-23 22:20
Imechapishwa                    2026-12-23 21:35
------------------------------------------------
Mauzo (malipo yote)                 1,306,020.00
  Taslimu                           1,288,000.00
  Simu                                 12,020.00
  Bure (ofa)                            6,000.00
------------------------------------------------
Pesa ya kuanzia                        20,000.00
Mauzo ya taslimu                    1,288,000.00
Pesa iliyotolewa droo                  -2,000.00
  Rejesha pesa (2)                     -1,500.00
  Malipo kutoka droo (1)                 -500.00
  Matumizi                                 -0.00
------------------------------------------------
Pesa inayotarajiwa                  1,306,000.00
Pesa iliyohesabiwa                  1,305,500.00
TOFAUTI TZS                              -500.00
          Droo ina PUNGUFU ya 500.00.
------------------------------------------------
Ankara                                        40

                   MUHTASARI
Mauzo yote                          1,318,020.00
Punguzo                                12,000.00
Mauzo halisi                        1,306,020.00
ikiwemo VAT                           199,223.39
Miamala                                       40
Mauzo yaliyofutwa (2)                  12,000.00
Marejesho (1)                           1,180.00
------------------------------------------------
                    MAKUNDI
VINYWAJI                              238,000.00
------------------------------------------------
                     IDARA
JIKONI                                500,000.00
------------------------------------------------
                  WAFANYAKAZI
Imani Samantar (40)                 1,306,020.00
------------------------------------------------

                 *** NAKALA ***
          Takwimu ni sawa na za awali.

         Keshia ______________________

         Meneja ______________________

        *** SI RISITI YA KODI (EFD) ***
```

### Items sold — Swahili, 58 mm

```text
           Cafe Tulia
         Dar es Salaam

       BIDHAA ZILIZOUZWA
  YA MUDA - HESABU HAIJAFUNGWA

Zamu                    POS-0062
Keshia                     Imani
Ilifunguliwa    2026-12-23 07:30
Ilifungwa       2026-12-23 22:05
Imechapishwa    2026-12-23 21:35
Kaunta                  Kaunta 1
--------------------------------
12 Kikombe x Chai ya m 18,000.00
3 x Chipsi mayai    1,290,000.00
--------------------------------
JUMLA TZS           1,308,000.00
Mistari                        2

     Baada ya kutoa bidhaa
zilizorejeshwa katika zamu hii.

*** SI RISITI YA KODI (EFD) ***
```

### Kitchen slip — Swahili, 58 mm (short lines print double size)

```text
     JIKONI
             NAKALA
================================
    MEZA T4
ORD-0007        23/12/2026 12:40
Awamu 2                 Wageni 3
Imetumwa na                 Asha
--------------------------------
          -- MLO 1 --
2 x Wali nyama
  >> bila
  pilipili
          -- MLO 2 --
1 x Ndizi
--------------------------------
```

### Void kitchen slip, takeaway — Swahili, 58 mm

```text
     JIKONI
   IMEFUTWA -
    USIANDAE
             NAKALA
================================
   YA KUBEBA
ORD-0007        23/12/2026 12:40
Imefutwa                Wageni 3
Imetumwa na                 Asha
--------------------------------
          -- MLO 1 --
2 x Wali nyama
  >> bila
  pilipili
          -- MLO 2 --
1 x Ndizi
  Sababu: Mteja amebadili
--------------------------------
```

### Bill — Swahili, 58 mm

```text
           Cafe Tulia
              Dar

        BILI - SI RISITI
            NAKALA 1
================================
Meza T4                 ORD-0007
Mteja                   Bw. Juma
Wageni                         3
Mhudumu                     Asha
Tarehe          23/12/2026 13:05
--------------------------------
Wali nyama
  2 x 6,000.00         12,000.00
--------------------------------
Bila VAT               10,169.00
VAT                     1,831.00
================================
JUMLA TZS              12,000.00
================================

  Tafadhali lipia kwa keshia.
    Risiti yako itachapishwa
        baada ya malipo.
```

### Debt payment receipt (copy) — Swahili, 58 mm

```text
          TEMBO GROUP
             Dar HQ
================================
** RISITI YA MALIPO - NAKALA **
================================
JINA LA MTEJA:   Mama Neema Duka
NAMBA YA RISITI:        RCT-0007
TAREHE:               23-12-2026
MUDA:                   21:35:59
KESHIA:               John Komba
================================
KIASI KILICHOLIPWA:
                TZS 1,250,000.00
NJIA YA MALIPO:    PESA KWA SIMU
KUMBUKUMBU:             MP-99881
================================
IMELIPIA:
INV-0101            1,200,000.00
Ankara                 45,000.00
IMEBAKI KAMA SALIO:     5,000.00
--------------------------------
DENI LILILOBAKI:        TZS 0.00
================================

            Asante!
    Si risiti ya kodi (EFD).
```

### Refund slip (copy) — Swahili, 58 mm

```text
          TEMBO GROUP
             Dar HQ
================================
   *** MAREJESHO - NAKALA ***
================================
NAMBA YA MAREJESHO:     PRT-0001
RISITI YA AWALI:        INV-0042
TAREHE:               23-12-2026
MUDA:                   12:14:03
KESHIA:             Asha Cashier
IMEIDHINISHWA NA:   Jane Manager
================================
Bidhaa            Idadi    Kiasi
Soda 500ml            1 1,180.00
================================
JUMLA BILA KODI:        1,000.00
JUMLA YA KODI:            180.00
JUMLA ILIYOREJESHWA:
                    TZS 1,180.00
IMEREJESHWA KWA:         TASLIMU
================================
SABABU:
chupa imevunjika

Sahihi ya mteja:

--------------------------------

    Si risiti ya kodi (EFD).
```

### Setup test print — Swahili, 58 mm

```text
            OrbixPOS
     Jaribio la kuchapisha

Upana                    safu 32
Tarehe          2026-12-23 21:35
--------------------------------
Bidhaa ya mfano A       1,000.00
Bidhaa ya mfano B       2,500.00
--------------------------------
JUMLA TZS               3,500.00

    Mpangilio uko sawa kama
  kiasi kiko upande wa kulia.
```

## All strings

### Common words, language and Setup (56)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `commonOk` | OK | Sawa | Common button |  |
| `commonCancel` | Cancel | Ghairi | Common button |  |
| `commonClose` | Close | Funga | Common button |  |
| `commonSave` | Save | Hifadhi | Common button |  |
| `commonBack` | Back | Rudi | Common button |  |
| `commonRetry` | Retry | Jaribu tena | Common button |  |
| `commonTryAgain` | Try again | Jaribu tena | Common button |  |
| `commonYes` | Yes | Ndiyo | Common button |  |
| `commonNo` | No | Hapana | Common button |  |
| `commonSearch` | Search | Tafuta | Common button / field |  |
| `commonPrint` | Print | Chapisha | Common button |  |
| `commonReprint` | Reprint | Chapisha tena | Common button |  |
| `commonConfirm` | Confirm | Thibitisha | Common button |  |
| `commonContinue` | Continue | Endelea | Common button |  |
| `commonAdd` | Add | Ongeza | Common button |  |
| `commonRemove` | Remove | Ondoa | Common button |  |
| `commonEdit` | Edit | Badilisha | Common button |  |
| `commonDelete` | Delete | Futa | Common button |  |
| `commonDone` | Done | Imekamilika | Common button |  |
| `commonApply` | Apply | Tumia | Common button |  |
| `commonClear` | Clear | Futa | Common button (clear a field) |  |
| `commonRefresh` | Refresh | Onyesha upya | Common button |  |
| `commonLoading` | Loading… | Inapakia… | Common progress text |  |
| `commonNoneOption` | — none — | — hakuna — | Dropdown 'nothing chosen' option |  |
| `languageEnglish` | English | English | Language menus (each language in its own name) |  |
| `languageSwahili` | Kiswahili | Kiswahili | Language menus (each language in its own name) |  |
| `languageSectionTitle` | Language | Lugha | Setup dialog > Language section |  |
| `languageScreen` | Screen language | Lugha ya skrini | Setup dialog > Language |  |
| `languageReceipt` | Receipt language | Lugha ya risiti | Setup dialog > Language |  |
| `languageReceiptSameAsScreen` | Same as the screen | Sawa na ya skrini | Setup dialog > Receipt language option |  |
| `languageReceiptHint` | Receipts, kitchen and bar slips, bills and shift reports print in this language. | Risiti, tiketi za jikoni na baa, bili na ripoti za zamu zitachapishwa kwa lugha hii. | Setup dialog > under Receipt language |  |
| `languageChanged` | Language changed. | Lugha imebadilishwa. | Toast after changing the language |  |
| `setupTitle` | Setup & diagnostics | Mipangilio na ukaguzi | Setup dialog title (login screen > gear) |  |
| `setupSubtitle` | Point the till at your ERP server and receipt printer. | Unganisha kaunta hii na seva ya ERP na printa ya risiti. | Setup dialog subtitle |  |
| `setupHostLabel` | ERP host | Seva ya ERP | Setup dialog > host field |  |
| `setupHostHelp` | The /api/v1 path is added automatically. | Njia ya /api/v1 inaongezwa yenyewe. | Setup dialog > under host field |  |
| `setupReachableUp` | Reachable — ERP is UP. | Imefikiwa — ERP inafanya kazi. | Setup dialog > Test connection result |  |
| `setupReachableUnclear` | Reached host, status unclear. | Seva imefikiwa, hali yake haieleweki. | Setup dialog > Test connection result |  |
| `setupUnreachable` | Could not reach the ERP at this host. | Imeshindwa kufikia ERP kwenye seva hii. | Setup dialog > Test connection result |  |
| `setupChoosePrinterFirst` | Choose a printer first. | Chagua printa kwanza. | Setup dialog > Test print without a printer |  |
| `setupTestSent` | Test sent to {printer}. | Jaribio limetumwa kwa {printer}. | Setup dialog > Test print done |  |
| `setupTestPrintFailed` | Could not print the test receipt. | Imeshindwa kuchapisha risiti ya majaribio. | Setup dialog > Test print failed |  |
| `setupOfflineSalesWaiting` | {count, plural, =1{1 offline sale is still waiting for the current server. Sync it before changing the server.} other{{count} offline sales are still waiting for the current server. Sync them before changing the server.}} | {count, plural, =1{Mauzo 1 ya nje ya mtandao bado yanasubiri seva ya sasa. Yasawazishe kabla ya kubadilisha seva.} other{Mauzo {count} ya nje ya mtandao bado yanasubiri seva ya sasa. Yasawazishe kabla ya kubadilisha seva.}} | Setup dialog > Save while offline sales wait |  |
| `setupTestConnection` | Test connection | Jaribu muunganisho | Setup dialog button |  |
| `setupReceiptPrinter` | Receipt printer | Printa ya risiti | Setup dialog section |  |
| `setupPrinter` | Printer | Printa | Setup dialog field |  |
| `setupNoPairedPrinters` | No paired printers. Pair the printer in Android's Bluetooth settings, allow "Nearby devices" for OrbixPOS, then open this screen again. | Hakuna printa iliyounganishwa. Unganisha printa kwenye mipangilio ya Bluetooth ya Android, ruhusu "Nearby devices" kwa OrbixPOS, kisha fungua skrini hii tena. | Setup dialog (Android, no printers) |  |
| `setupNoPrinters` | No printers detected (Windows desktop only). | Hakuna printa iliyoonekana (kompyuta ya Windows tu). | Setup dialog (no printers) |  |
| `setupPaperWidth` | Paper width | Upana wa karatasi | Setup dialog field |  |
| `setupPaper58` | 58 mm · 32 cols | 58 mm · safu 32 | Setup dialog > Paper width option |  |
| `setupPaper80` | 80 mm · 48 cols | 80 mm · safu 48 | Setup dialog > Paper width option |  |
| `setupPrintMode` | Print mode | Aina ya uchapishaji | Setup dialog field |  |
| `setupModeThermal` | Thermal (ESC/POS + cut) | Thermal (ESC/POS + kukata) | Setup dialog > Print mode option |  |
| `setupModePlain` | Plain text | Maandishi ya kawaida | Setup dialog > Print mode option |  |
| `setupKickDrawer` | Open cash drawer after printing | Fungua droo ya pesa baada ya kuchapisha | Setup dialog checkbox |  |
| `setupTestPrint` | Test print | Chapisha majaribio | Setup dialog button |  |

### Printed documents (receipts, slips, bill, X/Z-read, reports) (139)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `prtOfflineSale` | *** OFFLINE SALE *** | *** MAUZO NJE YA MTANDAO *** | Printed receipt: banner on a sale rung offline |  |
| `prtCopy` | *** COPY *** | *** NAKALA *** | Printed receipt: reprint banner |  |
| `prtCustomerName` | CUSTOMER NAME: | JINA LA MTEJA: | Printed receipt / payment receipt: customer label |  |
| `prtNotApplicable` | n/a | hakuna | Printed receipt: no customer name |  |
| `prtReceiptNo` | RECEIPT NO: | NAMBA YA RISITI: | Printed receipt / payment receipt: number label |  |
| `prtOfflineNo` | OFFLINE NO: | NAMBA YA NJE YA MTANDAO: | Printed receipt: the till's own number for an offline sale | UNSURE: "NAMBA YA NJE YA MTANDAO" is long (stacks at 58 mm); alternative "NAMBA YA KAUNTA". |
| `prtReceiptDate` | RECEIPT DATE: | TAREHE YA RISITI: | Printed receipt: date label |  |
| `prtReceiptTime` | RECEIPT TIME: | MUDA WA RISITI: | Printed receipt: time label |  |
| `prtCashierLabel` | CASHIER: | KESHIA: | Printed receipt / payment receipt / refund slip: cashier label |  |
| `prtWaiterLabel` | WAITER: | MHUDUMU: | Printed receipt (restaurant): waiter label |  |
| `prtTableOrderLabel` | TABLE / ORDER: | MEZA / ODA: | Printed receipt (restaurant): table and order label |  |
| `prtLinesNotLoaded` | (line detail not loaded) | (bidhaa hazijapatikana) | Printed receipt: no item lines | UNSURE: Fallback when a reprint has no item lines. |
| `prtColDescription` | Description | Bidhaa | Printed receipt / refund slip: item column heading |  |
| `prtColQty` | Qty | Idadi | Printed receipt / refund slip: quantity column heading |  |
| `prtColAmount` | Amount | Kiasi | Printed receipt / refund slip: amount column heading |  |
| `prtLessDiscount` |   less disc {amount} |   punguzo {amount} | Printed receipt: line discount under an item (keep the two leading spaces) |  |
| `prtGiftPricesHidden` | * gift receipt - prices hidden * | * risiti ya zawadi - bila bei * | Printed gift receipt: footer instead of totals |  |
| `prtTotalExclTax` | TOTAL EXCL OF TAX: | JUMLA BILA KODI: | Printed receipt / refund slip: net total | UNSURE: TRA-style labels translated (this receipt is NOT fiscal). Alternative: keep the English TRA wording on Swahili receipts if the owner prefers they match EFD receipts. |
| `prtTaxRate` | TAX A-{rate} | KODI A-{rate} | Printed receipt: VAT per rate; 'A' is the TRA tax letter, keep it | UNSURE: "KODI A-18%" — the letter A is the TRA tax letter and is kept. |
| `prtTotalTax` | TOTAL TAX: | JUMLA YA KODI: | Printed receipt / refund slip: VAT total |  |
| `prtTotalInclTax` | TOTAL INCL OF TAX: | JUMLA PAMOJA NA KODI: | Printed receipt: grand total | UNSURE: "JUMLA PAMOJA NA KODI" — 21 chars; stacks on its own line at 58 mm when the total is long (by design). |
| `prtTenderCash` | CASH | TASLIMU | Printed receipt / payment receipt / refund slip: tender name |  |
| `prtTenderMobileMoney` | MOBILE MONEY | PESA KWA SIMU | Printed receipt / payment receipt: tender name |  |
| `prtTenderCheque` | CHEQUE | HUNDI | Printed receipt / payment receipt: tender name |  |
| `prtTenderCard` | CARD | KADI | Printed receipt / payment receipt: tender name |  |
| `prtTenderComplimentary` | COMPLIMENTARY | BURE (OFA) | Printed receipt: tender name for a sale given away | UNSURE: "BURE (OFA)" for complimentary (given away). |
| `prtGivenTo` | Given to: {name} | Imetolewa kwa: {name} | Printed receipt: who a complimentary sale was given to |  |
| `prtChange` | CHANGE | CHENJI | Printed receipt: change due |  |
| `prtOnAccount` | ON ACCOUNT | KWA MKOPO | Printed receipt: amount put on the customer's account |  |
| `prtCustomerSignature` | Customer signature: | Sahihi ya mteja: | Printed receipt (credit sale) / refund slip: signature line |  |
| `prtThankYou` | Thank you! | Asante! | Printed receipt / payment receipt footer |  |
| `prtSoldOfflineNote` | Sold offline. The ERP records this sale when the till reconnects. | Imeuzwa nje ya mtandao. ERP itarekodi mauzo haya kaunta ikiunganishwa tena. | Printed receipt footer of an offline sale not yet synced |  |
| `prtReversed` | *** REVERSED *** | *** IMEBATILISHWA *** | Printed receipt of a reversed sale |  |
| `prtApprovedByName` | Approved by {name} | Imeidhinishwa na {name} | Printed receipt of a reversed sale: approver |  |
| `prtTestPrint` | Test print | Jaribio la kuchapisha | Printed test page (Setup > Test print) |  |
| `prtWidth` | Width | Upana | Printed test page |  |
| `prtWidthCols` | {cols} cols | safu {cols} | Printed test page: paper width in columns |  |
| `prtDate` | Date | Tarehe | Printed test page / bill: date label |  |
| `prtSampleItemA` | Sample item A | Bidhaa ya mfano A | Printed test page |  |
| `prtSampleItemB` | Sample item B | Bidhaa ya mfano B | Printed test page |  |
| `prtTotalCurrency` | TOTAL {currency} | JUMLA {currency} | Printed test page / bill / items-sold report: total with currency code |  |
| `prtAlignmentOk1` | Alignment OK if the | Mpangilio uko sawa kama | Printed test page, line 1 of 2 |  |
| `prtAlignmentOk2` | amounts are flush right. | kiasi kiko upande wa kulia. | Printed test page, line 2 of 2 |  |
| `prtXReadSubtitle` | MID-SHIFT - NOT A CLOSE | KATI YA ZAMU - SI KUFUNGA | Printed X-read: subtitle under X-READ |  |
| `prtSalesAllTenders` | Sales (all tenders) | Mauzo (malipo yote) | Printed X/Z-read |  |
| `prtOpeningFloat` | Opening float | Pesa ya kuanzia | Printed X/Z-read |  |
| `prtCashSales` | Cash sales | Mauzo ya taslimu | Printed X/Z-read |  |
| `prtExpectedCashCurrency` | EXPECTED CASH {currency} | PESA INAYOTARAJIWA {currency} | Printed X-read: expected cash in the drawer |  |
| `prtInvoices` | Invoices | Ankara | Printed X/Z-read: number of sales | UNSURE: "Ankara" (invoice) used for the count of sales on X/Z-read to match the screen; alternative "Idadi ya mauzo". |
| `prtXReadNoClose1` | X-read does not close the shift | X-read haifungi zamu | Printed X-read footer, line 1 of 2 |  |
| `prtXReadNoClose2` | and resets nothing. | wala haifuti chochote. | Printed X-read footer, line 2 of 2 |  |
| `prtNotFiscalBanner` | *** NOT A FISCAL RECEIPT *** | *** SI RISITI YA KODI (EFD) *** | Printed X/Z-read and items-sold report footer | UNSURE: "SI RISITI YA KODI (EFD)" for "not a fiscal receipt"; alternative "SI RISITI HALALI YA EFD". |
| `prtZReadSubtitle` | END OF SHIFT | MWISHO WA ZAMU | Printed Z-read: subtitle under Z-READ |  |
| `prtExpectedCash` | Expected cash | Pesa inayotarajiwa | Printed Z-read |  |
| `prtCountedCash` | Counted cash | Pesa iliyohesabiwa | Printed Z-read |  |
| `prtVarianceCurrency` | VARIANCE {currency} | TOFAUTI {currency} | Printed Z-read: counted minus expected |  |
| `prtDrawerExact` | Drawer balances exactly. | Droo iko sawa kabisa. | Printed Z-read: no variance |  |
| `prtDrawerOver` | Drawer is OVER by {amount}. | Droo ina ZIADA ya {amount}. | Printed Z-read: more cash than expected |  |
| `prtDrawerShort` | Drawer is SHORT by {amount}. | Droo ina PUNGUFU ya {amount}. | Printed Z-read: less cash than expected |  |
| `prtSummary` | SUMMARY | MUHTASARI | Printed Z-read section |  |
| `prtGrossSales` | Gross sales | Mauzo yote | Printed Z-read summary | UNSURE: "Mauzo yote" (all sales) for gross sales; alternative "Mauzo ghafi" (more technical). |
| `prtDiscounts` | Discounts | Punguzo | Printed Z-read summary |  |
| `prtNetSales` | Net sales | Mauzo halisi | Printed Z-read summary |  |
| `prtOfWhichVat` | of which VAT | ikiwemo VAT | Printed Z-read summary |  |
| `prtTransactions` | Transactions | Miamala | Printed Z-read summary |  |
| `prtVoidedSales` | Voided sales ({count}) | Mauzo yaliyofutwa ({count}) | Printed Z-read summary |  |
| `prtReturnsCount` | Returns ({count}) | Marejesho ({count}) | Printed Z-read summary |  |
| `prtCategories` | CATEGORIES | MAKUNDI | Printed Z-read section |  |
| `prtDepartments` | DEPARTMENTS | IDARA | Printed Z-read section |  |
| `prtTeamMembers` | TEAM MEMBERS | WAFANYAKAZI | Printed Z-read section |  |
| `prtReprintBanner` | *** REPRINT *** | *** NAKALA *** | Printed Z-read reprint banner |  |
| `prtSameFigures` | Same figures as the original. | Takwimu ni sawa na za awali. | Printed Z-read reprint note |  |
| `prtCashierSign` | Cashier ______________________ | Keshia ______________________ | Printed Z-read signature line |  |
| `prtManagerSign` | Manager ______________________ | Meneja ______________________ | Printed Z-read signature line |  |
| `prtItemsSoldTitle` | ITEMS SOLD | BIDHAA ZILIZOUZWA | Printed items-sold report title |  |
| `prtProvisional` | PROVISIONAL - NOT RECONCILED | YA MUDA - HESABU HAIJAFUNGWA | Printed items-sold report subtitle |  |
| `prtSessionReport` | SESSION REPORT | RIPOTI YA ZAMU | Printed items-sold report subtitle |  |
| `prtTill` | Till | Kaunta | Printed items-sold report |  |
| `prtNothingSold` | Nothing sold. | Hakuna kilichouzwa. | Printed items-sold report |  |
| `prtLines` | Lines | Mistari | Printed items-sold report: number of item lines |  |
| `prtNetOfReturns` | Net of items returned in this session. | Baada ya kutoa bidhaa zilizorejeshwa katika zamu hii. | Printed items-sold report footer |  |
| `prtSession` | Session | Zamu | Printed X/Z-read and items-sold: session number |  |
| `prtCashier` | Cashier | Keshia | Printed X/Z-read and items-sold |  |
| `prtOpened` | Opened | Ilifunguliwa | Printed X/Z-read: shift opened at |  |
| `prtClosed` | Closed | Ilifungwa | Printed X/Z-read: shift closed at |  |
| `prtReconciled` | Reconciled | Hesabu ilifungwa | Printed Z-read: reconciled at |  |
| `prtPrinted` | Printed | Imechapishwa | Printed X/Z-read: printed at |  |
| `prtPayouts` | Payouts | Pesa iliyotolewa droo | Printed X/Z-read | UNSURE: Payouts (all cash taken out of the drawer) = "Pesa iliyotolewa droo"; the "Paid out" type stays "Malipo kutoka droo" (enumLabelPayoutPaidOut) so the two lines differ on the X/Z-read. Lead also set sessionPayouts / sessionPayoutTitle to match. |
| `prtSlipTakeaway` | TAKEAWAY | YA KUBEBA | Printed kitchen/bar slip (large) |  |
| `prtSlipTable` | TABLE {table} | MEZA {table} | Printed kitchen/bar slip (large) |  |
| `prtSlipVoid` | VOID - DO NOT MAKE | IMEFUTWA - USIANDAE | Printed kitchen/bar void slip (large) | UNSURE: "IMEFUTWA - USIANDAE" (cancelled - do not prepare). Check it reads clearly for cooks. |
| `prtSlipReprint` | REPRINT | NAKALA | Printed kitchen/bar slip reprint mark |  |
| `prtSlipVoided` | Voided | Imefutwa | Printed kitchen/bar void slip |  |
| `prtSlipRound` | Round {round} | Awamu {round} | Printed kitchen/bar slip: which sending of the order |  |
| `prtSlipGuests` | Guests {count} | Wageni {count} | Printed kitchen/bar slip |  |
| `prtSlipBy` | By | Imetumwa na | Printed kitchen/bar slip: who sent it | UNSURE: "Imetumwa na" (sent by) on kitchen slips. |
| `prtSlipCourse` | -- COURSE {course} -- | -- MLO {course} -- | Printed kitchen/bar slip: course heading | UNSURE: Course = "MLO" (mlo wa kwanza = first course); round of sending = "Awamu". Check with the restaurant screens. |
| `prtSlipReason` | Reason: {reason} | Sababu: {reason} | Printed kitchen/bar void slip |  |
| `prtBillTakeaway` | Takeaway | Ya kubeba | Printed bill |  |
| `prtBillTable` | Table {table} | Meza {table} | Printed bill |  |
| `prtBillNotReceipt` | BILL - NOT A RECEIPT | BILI - SI RISITI | Printed bill banner |  |
| `prtBillReprint` | REPRINT {count} | NAKALA {count} | Printed bill reprint mark |  |
| `prtBillCustomer` | Customer | Mteja | Printed bill |  |
| `prtBillGuests` | Guests | Wageni | Printed bill |  |
| `prtBillServedBy` | Served by | Mhudumu | Printed bill |  |
| `prtBillNet` | Net | Bila VAT | Printed bill: total before VAT | UNSURE: "Bila VAT" (without VAT) for Net on the bill. |
| `prtBillPayAtCashier` | Please pay at the cashier. | Tafadhali lipia kwa keshia. | Printed bill footer, line 1 |  |
| `prtBillReceiptAfter1` | Your receipt is printed | Risiti yako itachapishwa | Printed bill footer, line 2 |  |
| `prtBillReceiptAfter2` | after payment. | baada ya malipo. | Printed bill footer, line 3 |  |
| `prtPaymentReceipt` | *** PAYMENT RECEIPT *** | *** RISITI YA MALIPO *** | Printed debt-payment receipt banner |  |
| `prtPaymentReceiptCopy` | *** PAYMENT RECEIPT - COPY *** | ** RISITI YA MALIPO - NAKALA ** | Printed debt-payment receipt reprint banner (fits 32 columns) |  |
| `prtDateLabel` | DATE: | TAREHE: | Printed debt-payment receipt / refund slip |  |
| `prtTimeLabel` | TIME: | MUDA: | Printed debt-payment receipt / refund slip |  |
| `prtAmountPaid` | AMOUNT PAID: | KIASI KILICHOLIPWA: | Printed debt-payment receipt |  |
| `prtPaidBy` | PAID BY: | NJIA YA MALIPO: | Printed debt-payment receipt: tender |  |
| `prtReference` | REFERENCE: | KUMBUKUMBU: | Printed debt-payment receipt: tender reference |  |
| `prtAppliedTo` | APPLIED TO: | IMELIPIA: | Printed debt-payment receipt: invoices the payment settled | UNSURE: "IMELIPIA:" (paid for) heading over the settled invoices. Check. |
| `prtInvoice` | Invoice | Ankara | Printed debt-payment receipt: invoice with no number |  |
| `prtKeptAsCredit` | KEPT AS CREDIT: | IMEBAKI KAMA SALIO: | Printed debt-payment receipt: overpayment kept on the account | UNSURE: Overpayment left on the customer's account: "IMEBAKI KAMA SALIO". Check. |
| `prtBalanceOwed` | BALANCE NOW OWED: | DENI LILILOBAKI: | Printed debt-payment receipt |  |
| `prtNotFiscal` | Not a fiscal receipt. | Si risiti ya kodi (EFD). | Printed debt-payment receipt / refund slip footer | UNSURE: Same wording as prtNotFiscalBanner. |
| `prtRefund` | *** REFUND *** | *** MAREJESHO *** | Printed refund slip banner |  |
| `prtRefundCopy` | *** REFUND - COPY *** | *** MAREJESHO - NAKALA *** | Printed refund slip reprint banner |  |
| `prtRefundNo` | REFUND NO: | NAMBA YA MAREJESHO: | Printed refund slip |  |
| `prtOriginalReceipt` | ORIGINAL RECEIPT: | RISITI YA AWALI: | Printed refund slip |  |
| `prtApprovedByLabel` | APPROVED BY: | IMEIDHINISHWA NA: | Printed refund slip |  |
| `prtNoItems` | (no items) | (hakuna bidhaa) | Printed refund slip |  |
| `prtTotalRefunded` | TOTAL REFUNDED: | JUMLA ILIYOREJESHWA: | Printed refund slip |  |
| `prtRefundedIn` | REFUNDED IN: | IMEREJESHWA KWA: | Printed refund slip: tender |  |
| `prtReasonLabel` | REASON: | SABABU: | Printed refund slip |  |
| `prtSlipPrintFailed` | Could not print the {station} slip. | Imeshindwa kuchapisha oda ya {station}. | Restaurant: message when a kitchen/bar slip fails |  |
| `prtNoReceiptPrinter` | No receipt printer set — configure one in Setup. | Hakuna printa ya risiti — iweke kwenye Mipangilio. | Restaurant: print bill without a printer |  |
| `prtBillPrintFailed` | Could not print the bill. | Imeshindwa kuchapisha bili. | Restaurant: print bill failed |  |
| `prtStationNoPrinter` | {station} has no printer on this device or in the ERP. Choose a printer here, or set its network address in the ERP. | {station} haina printa kwenye kifaa hiki wala kwenye ERP. Chagua printa hapa, au weka anwani yake ya mtandao kwenye ERP. | Restaurant > Printers: test a station without a printer |  |
| `prtStationTestBy` | Printer test | Jaribio la printa | Printed station test slip: sender |  |
| `prtStationTestItem` | Test print | Jaribio la kuchapisha | Printed station test slip: item |  |
| `prtAgentRetrying` | {station}: {order} did not print — retrying | {station}: {order} haijachapishwa — inajaribu tena | Restaurant > Print ALL slips here log line |  |
| `prtAgentPrinted` | {station}: {where} · {order} | {station}: {where} · {order} | Restaurant > Print ALL slips here log line |  |
| `prtAgentPrintedVoid` | VOID {station}: {where} · {order} | IMEFUTWA {station}: {where} · {order} | Restaurant > Print ALL slips here log line (void slip) |  |

### Messages from the till logic (errors, offline, approvals, tender and mode names) (126)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `enumLabelTenderCash` | Cash | Taslimu | where: Payment type name (tender buttons, lists) |  |
| `enumLabelTenderMobile` | Mobile | Simu | where: Payment type name: mobile money (short, on tender buttons) | UNSURE: Simu = short for 'Pesa kwa simu' on narrow tender buttons; alternative 'Pesa kwa simu' if it fits |
| `enumLabelTenderCheque` | Cheque | Hundi | where: Payment type name |  |
| `enumLabelTenderCard` | Card | Kadi | where: Payment type name |  |
| `enumLabelTenderComplimentary` | Complimentary | Bure (ofa) | where: Payment type name: given away free | UNSURE: Bure (ofa) per glossary; on narrow tender buttons 'Ofa' alone may be better |
| `enumLabelPayoutRefund` | Refund | Rejesha pesa | where: Cash payout type (drawer report, payout lists) |  |
| `enumLabelPayoutPaidOut` | Paid out | Malipo kutoka droo | where: Cash payout type (drawer report, payout lists) | UNSURE: Malipo kutoka droo (glossary 'Payout'); alternative 'Pesa iliyotolewa' |
| `enumLabelPayoutExpense` | Expense | Matumizi | where: Cash payout type (drawer report, payout lists) | UNSURE: Matumizi; alternative 'Gharama' |
| `enumLabelModeSupermarket` | Supermarket | Supamaketi | where: Register mode name (mode menu, open shift) | UNSURE: Supamaketi (loanword); alternative 'Duka kubwa' |
| `enumLabelModePharmacy` | Pharmacy | Famasi | where: Register mode name (mode menu, open shift) | UNSURE: Famasi (loanword); alternative 'Duka la dawa' |
| `enumLabelModeRestaurant` | Restaurant | Mgahawa | where: Register mode name (mode menu, open shift) |  |
| `enumLabelModeSupermarketBlurb` | Fast scanner-first grocery checkout | Malipo ya haraka kwa kuskani bidhaa | where: Open shift > mode card: one-line description |  |
| `enumLabelModePharmacyBlurb` | Dispensing with patient & Rx capture | Kutoa dawa, pamoja na mgonjwa na cheti cha daktari | where: Open shift > mode card: one-line description | UNSURE: Rx capture rendered as 'cheti cha daktari' (prescription) |
| `enumLabelModeRestaurantBlurb` | Table service with order tickets | Huduma mezani kwa tiketi za oda | where: Open shift > mode card: one-line description |  |
| `stepUpXReadTitle` | Manager approval — X-read | Idhini ya meneja — X-read | where: Manager approval dialog > title (X-read) |  |
| `stepUpXReadPurpose` | Show the mid-shift drawer report for this session. | Onyesha ripoti ya droo ya katikati ya zamu hii. | where: Manager approval dialog > what is being approved |  |
| `stepUpZReadTitle` | Manager approval — Z-read | Idhini ya meneja — Z-read | where: Manager approval dialog > title (Z-read) |  |
| `stepUpZReadPurpose` | Print the end-of-shift Z-read for this session. | Chapisha Z-read ya mwisho wa zamu hii. | where: Manager approval dialog > what is being approved |  |
| `stepUpSaleReverseTitle` | Manager approval — refund | Idhini ya meneja — rejesha pesa | where: Manager approval dialog > title (refund a sale) |  |
| `stepUpSaleReversePurpose` | Reverse this sale and return the money to the customer. | Batilisha mauzo haya na umrudishie mteja pesa zake. | where: Manager approval dialog > what is being approved |  |
| `stepUpSaleReturnTitle` | Manager approval — item return | Idhini ya meneja — kurejesha bidhaa | where: Manager approval dialog > title (return items) |  |
| `stepUpSaleReturnPurpose` | Take back the chosen items and give their money back in cash from the drawer. | Pokea bidhaa zilizochaguliwa na urudishe pesa zake taslimu kutoka droo. | where: Manager approval dialog > what is being approved |  |
| `stepUpDiscountTitle` | Manager approval — discount | Idhini ya meneja — punguzo | where: Manager approval dialog > title (discount) |  |
| `stepUpDiscountPurpose` | Allow a discount larger than a cashier may give alone. | Ruhusu punguzo kubwa kuliko keshia anaweza kutoa peke yake. | where: Manager approval dialog > what is being approved |  |
| `stepUpComplimentaryTitle` | Manager approval — complimentary | Idhini ya meneja — bure (ofa) | where: Manager approval dialog > title (give away free) |  |
| `stepUpComplimentaryPurpose` | Give this away: nothing is paid, the cost goes to complimentary expense. | Toa bure: hakuna malipo, gharama inaingia kwenye matumizi ya ofa. | where: Manager approval dialog > what is being approved |  |
| `stepUpCreditTitle` | Manager approval — over credit limit | Idhini ya meneja — zaidi ya kikomo cha mkopo | where: Manager approval dialog > title (credit over limit) |  |
| `stepUpCreditPurpose` | Put this sale on the customer's account even though it takes them over their credit limit. | Weka mauzo haya kwenye akaunti ya mteja ingawa yanavuka kikomo chake cha mkopo. | where: Manager approval dialog > what is being approved |  |
| `stepUpPayoutTitle` | Manager approval — cash payout | Idhini ya meneja — kutoa pesa droo | where: Manager approval dialog > title (cash payout) |  |
| `stepUpPayoutPurpose` | Take cash out of the drawer. | Toa pesa taslimu kutoka droo. | where: Manager approval dialog > what is being approved |  |
| `stepUpExpenseTitle` | Manager approval — till expense | Idhini ya meneja — matumizi ya kaunta | where: Manager approval dialog > title (till expense) |  |
| `stepUpExpensePurpose` | Pay a business expense out of the drawer. | Lipa matumizi ya biashara kutoka droo. | where: Manager approval dialog > what is being approved |  |
| `stepUpRestaurantVoidTitle` | Manager approval — void | Idhini ya meneja — futa | where: Manager approval dialog > title (void sent food/drinks) |  |
| `stepUpRestaurantVoidPurpose` | Cancel food or drinks the kitchen or bar has already been asked to make. | Futa chakula au vinywaji ambavyo jikoni au baa tayari wameagizwa kuandaa. | where: Manager approval dialog > what is being approved |  |
| `stepUpRestaurantTransferTitle` | Manager approval — move table | Idhini ya meneja — hamisha meza | where: Manager approval dialog > title (move table to another waiter) |  |
| `stepUpRestaurantTransferPurpose` | Move a table to another waiter, who then serves it and is credited with its bill. | Hamishia meza kwa mhudumu mwingine; yeye ndiye ataihudumia na bili yake itahesabiwa kwake. | where: Manager approval dialog > what is being approved | UNSURE: 'is credited with its bill' = 'bili yake itahesabiwa kwake'; check it reads naturally |
| `stepUpOfflineSwitchTitle` | Manager approval — sell offline | Idhini ya meneja — uza nje ya mtandao | where: Manager approval dialog > title (switch to offline selling) |  |
| `stepUpOfflineSwitchPurpose` | The server still answers. Switch this till to offline selling anyway (it returns online by itself once the server answers quickly again). | Seva bado inajibu. Weka kaunta hii iuze nje ya mtandao hata hivyo (itarudi mtandaoni yenyewe seva ikianza kujibu haraka tena). | where: Manager approval dialog > what is being approved |  |
| `stepUpAbandonSaleTitle` | Manager approval — leave a sale unresolved | Idhini ya meneja — acha mauzo yasiyojulikana | where: Manager approval dialog > title (give up on an unfinished sale) | UNSURE: 'leave a sale unresolved' rendered as 'acha mauzo yasiyojulikana' (sale whose outcome is unknown) |
| `stepUpAbandonSalePurpose` | Stop asking about a sale whose outcome is still unknown. | Acha kuuliza kuhusu mauzo ambayo matokeo yake bado hayajulikani. | where: Manager approval dialog > what is being approved |  |
| `apiErrTimeout` | The server did not respond in time. The request may or may not have completed. | Seva haikujibu kwa wakati. Huenda ombi limekamilika au halijakamilika. | where: Error message (any screen): request timed out |  |
| `apiErrNoConnection` | Cannot reach the ERP. Check the connection and host. | Imeshindwa kufikia ERP. Kagua muunganisho na anwani ya seva. | where: Error message (any screen): no connection |  |
| `apiErrBadCertificate` | The server certificate was rejected. | Cheti cha usalama cha seva kimekataliwa. | where: Error message (any screen): TLS certificate refused |  |
| `apiErrCancelled` | The request was cancelled. | Ombi limesitishwa. | where: Error message (any screen): request cancelled |  |
| `apiErrUnreachable` | Can't reach the ERP — check the connection. | Imeshindwa kufikia ERP — kagua muunganisho. | where: Register / dashboard toast: lookup could not reach the server |  |
| `apiErrRejected` | The request was rejected. Please check the entry. | Ombi limekataliwa. Tafadhali kagua ulichoingiza. | where: Error message (any screen): HTTP 400 with no server text |  |
| `apiErrSessionExpired` | Your session has expired. Please sign in again. | Muda wa kuingia umeisha. Tafadhali ingia tena. | where: Error message (any screen): HTTP 401 with no server text |  |
| `apiErrForbidden` | You do not have permission for this action. | Huna ruhusa ya kufanya hili. | where: Error message (any screen): HTTP 403 |  |
| `apiErrNotFound` | Not found. | Haikupatikana. | where: Error message (any screen): HTTP 404 with no server text |  |
| `apiErrConflict` | This conflicts with the current state. | Hili linakinzana na hali ilivyo sasa. | where: Error message (any screen): HTTP 409 with no server text |  |
| `apiErrUnsupportedFormat` | Unsupported request format. | Muundo wa ombi haukubaliki. | where: Error message (any screen): HTTP 415 | UNSURE: technical; rarely shown |
| `apiErrUnprocessable` | The request could not be processed. | Ombi halikuweza kushughulikiwa. | where: Error message (any screen): HTTP 422 with no server text |  |
| `apiErrServer` | The ERP had a server error. Please try again. | ERP imepata hitilafu ya seva. Tafadhali jaribu tena. | where: Error message (any screen): HTTP 5xx |  |
| `apiErrHttp` | Something went wrong (HTTP {status}). | Kuna tatizo (HTTP {status}). | where: Error message (any screen): other HTTP status |  |
| `offCtlSignInFirst` | Sign in first. | Ingia kwanza. | where: Offline: error when going offline with nobody signed in |  |
| `offCtlTillNotAllowed` | This till is not allowed to sell offline. | Kaunta hii hairuhusiwi kuuza nje ya mtandao. | where: Offline sign-in / offline selling: refusal |  |
| `offCtlServerAnswers` | The server answers — sign in as usual. | Seva inajibu — ingia kama kawaida. | where: Offline sign-in: refusal when the server is up |  |
| `offCtlSignInNotSeller` | Offline sign-in is for people who run a till and sell. | Kuingia nje ya mtandao ni kwa wanaoendesha kaunta na kuuza tu. | where: Offline sign-in: refusal |  |
| `offCtlOtherBranch` | You last signed in at another branch, so you cannot sign in offline on this till. | Mara ya mwisho uliingia kwenye tawi lingine, kwa hiyo huwezi kuingia nje ya mtandao kwenye kaunta hii. | where: Offline sign-in: refusal |  |
| `offCtlNoCatalog` | This till has no saved products or prices yet, so it cannot sell offline. | Kaunta hii bado haina bidhaa wala bei zilizohifadhiwa, kwa hiyo haiwezi kuuza nje ya mtandao. | where: Offline sign-in: refusal |  |
| `offCtlNoCatalogForBranch` | This till has no saved products or prices for your branch yet, so it cannot sell offline. | Kaunta hii bado haina bidhaa wala bei za tawi lako zilizohifadhiwa, kwa hiyo haiwezi kuuza nje ya mtandao. | where: Offline sign-in: refusal |  |
| `offCtlTillOnline` | The till is online. | Kaunta iko mtandaoni. | where: Offline payment: why an offline sale cannot be rung |  |
| `offCtlQueueUnreadableNoNew` | The offline sales stored on this device cannot be opened, so no new ones are taken. Ask your supervisor. | Mauzo ya nje ya mtandao yaliyohifadhiwa kwenye kifaa hiki hayawezi kufunguliwa, kwa hiyo mauzo mapya hayapokelewi. Muulize msimamizi wako. | where: Offline payment: why an offline sale cannot be rung |  |
| `offCtlCapReached` | This till has sold offline for 24 hours without reaching the server. Reconnect and sync before selling again. | Kaunta hii imeuza nje ya mtandao kwa saa 24 bila kufikia seva. Unganisha tena na usawazishe kabla ya kuuza tena. | where: Offline payment: why an offline sale cannot be rung |  |
| `offCtlNoWalkIn` | No walk-in customer is saved on this till, so it cannot sell offline. | Hakuna mteja wa papo hapo aliyehifadhiwa kwenye kaunta hii, kwa hiyo haiwezi kuuza nje ya mtandao. | where: Offline payment: why an offline sale cannot be rung |  |
| `offCtlOpenShiftFirst` | Open a shift first. | Fungua zamu kwanza. | where: Offline payment: why an offline sale cannot be rung |  |
| `offCtlConfirmAge` | Confirm the customer's age first. | Thibitisha umri wa mteja kwanza. | where: Offline payment: age-restricted item not confirmed |  |
| `offCtlOpenShiftOnline` | The till is online: open the shift as usual. | Kaunta iko mtandaoni: fungua zamu kama kawaida. | where: Open shift (offline): refusal |  |
| `offCtlTillHasServerShift` | {till} already has a shift open on the server ({holder}). An offline shift cannot be opened on it. | {till} tayari ina zamu iliyo wazi kwenye seva ({holder}). Zamu ya nje ya mtandao haiwezi kufunguliwa juu yake. | where: Open shift (offline): refusal; till = till name, holder = cashier name |  |
| `offCtlSyncNeedsOnlineSignIn` | Sign in online to send the offline sales. | Ingia mtandaoni ili kutuma mauzo ya nje ya mtandao. | where: Sync sheet: error |  |
| `offCtlQueueUnreadable` | The offline sales stored on this device cannot be opened. | Mauzo ya nje ya mtandao yaliyohifadhiwa kwenye kifaa hiki hayawezi kufunguliwa. | where: Sync sheet: error |  |
| `offCtlSyncFailed` | The offline sales could not be sent. The till tries again by itself. | Mauzo ya nje ya mtandao hayakuweza kutumwa. Kaunta itajaribu tena yenyewe. | where: Sync sheet: error |  |
| `offCtlSyncDeferred` | {count, plural, =1{1 sale was made after the system became read-only for an overdue subscription. It stays on this till and is sent again once the subscription is paid.} other{{count} sales were made after the system became read-only for an overdue subscription. They stay on this till and are sent again once the subscription is paid.}} | {count, plural, =1{Mauzo 1 yalifanyika baada ya mfumo kuwa wa kusoma tu kwa sababu ya usajili uliochelewa kulipwa. Yanabaki kwenye kaunta hii na yatatumwa tena usajili ukishalipwa.} other{Mauzo {count} yalifanyika baada ya mfumo kuwa wa kusoma tu kwa sababu ya usajili uliochelewa kulipwa. Yanabaki kwenye kaunta hii na yatatumwa tena usajili ukishalipwa.}} | where: Sync sheet: offline sales kept back (subscription overdue) | UNSURE: subscription = 'usajili' / 'ada ya usajili'; read-only = 'wa kusoma tu'; check wording |
| `offCtlSignedIn` | Signed in offline. | Umeingia nje ya mtandao. | where: Sign-in screen: offline sign-in succeeded |  |
| `offCtlSignInUnknown` | Offline sign-in is only for people who signed in on this till while it was online in the last 14 days. | Kuingia nje ya mtandao ni kwa walioingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita tu. | where: Sign-in screen: offline sign-in refused (user not known) |  |
| `offCtlSignInWrongTries` | {count, plural, =1{That is not correct. 1 more try before offline sign-in is locked for 15 minutes.} other{That is not correct. {count} more tries before offline sign-in is locked for 15 minutes.}} | {count, plural, =1{Si sahihi. Umebakiwa na jaribio 1 kabla kuingia nje ya mtandao hakujafungwa kwa dakika 15.} other{Si sahihi. Umebakiwa na majaribio {count} kabla kuingia nje ya mtandao hakujafungwa kwa dakika 15.}} | where: Sign-in screen: wrong offline password/PIN, tries left | UNSURE: 'kabla ... hakujafungwa' — check the negative-before construction reads naturally; alt 'kabla ya kufungiwa kuingia nje ya mtandao kwa dakika 15' |
| `offCtlSignInWrong` | That is not correct. | Si sahihi. | where: Sign-in screen: wrong offline password/PIN |  |
| `offCtlSignInLocked` | Too many wrong tries. Offline sign-in is locked for this user for 15 minutes. | Umekosea mara nyingi mno. Kuingia nje ya mtandao kumefungwa kwa mtumiaji huyu kwa dakika 15. | where: Sign-in screen: offline sign-in locked |  |
| `offCtlSignInUnavailable` | This device cannot open its offline sign-in data. Wait for the connection. | Kifaa hiki hakiwezi kufungua taarifa zake za kuingia nje ya mtandao. Subiri muunganisho urudi. | where: Sign-in screen: offline sign-in data unreadable |  |
| `offCtlBasketEmpty` | The basket is empty. | Kikapu ni tupu. | where: Offline payment: basket problem |  |
| `offCtlWalkInOnly` | Offline sales are for the walk-in customer only. Switch the customer back to walk-in. | Mauzo ya nje ya mtandao ni kwa mteja wa papo hapo tu. Rudisha mteja kuwa wa papo hapo. | where: Offline payment: basket problem |  |
| `offCtlNoDiscount` | Discounts cannot be given offline. Remove the discount on {product}. | Punguzo haliwezi kutolewa nje ya mtandao. Ondoa punguzo kwenye {product}. | where: Offline payment: basket problem; product = product name |  |
| `offCtlNoSavedPrice` | {product} has no saved price on this till, so it cannot be sold offline. Remove it. | {product} haina bei iliyohifadhiwa kwenye kaunta hii, kwa hiyo haiwezi kuuzwa nje ya mtandao. Iondoe. | where: Offline payment: basket problem; product = product name |  |
| `offCtlAddPayment` | Add a payment. | Ongeza malipo. | where: Offline payment: tender problem |  |
| `offCtlTenderTypes` | Offline sales take cash, mobile money or card only. | Mauzo ya nje ya mtandao yanapokea taslimu, pesa kwa simu au kadi tu. | where: Offline payment: tender problem |  |
| `offCtlTenderAmount` | Each payment needs an amount. | Kila malipo yanahitaji kiasi. | where: Offline payment: tender problem |  |
| `offCtlEnterMobileRef` | Enter the mobile money transaction reference. | Weka kumbukumbu ya muamala wa pesa kwa simu. | where: Offline payment: tender problem (mobile money reference missing) |  |
| `offCtlEnterCardApproval` | Enter the card approval number. | Weka namba ya idhini ya kadi. | where: Offline payment: tender problem (card approval number missing) |  |
| `offCtlEnterReference` | Enter the reference. | Weka kumbukumbu. | where: Offline payment: tender problem (reference missing) |  |
| `offCtlReferenceTooLong` | That reference is too long (80 characters at most). | Kumbukumbu hiyo ni ndefu mno (isizidi herufi 80). | where: Offline payment: tender problem |  |
| `offCtlOnlyCashChange` | Only cash gives change. Mobile money and card together cannot be more than {amount}. | Taslimu pekee ndiyo hutoa chenji. Pesa kwa simu na kadi kwa pamoja haziwezi kuzidi {amount}. | where: Offline payment: tender problem; amount = formatted amount due |  |
| `offCtlStillToPay` | Still to pay: {amount}. | Bado kulipwa: {amount}. | where: Offline payment: tender problem; amount = formatted amount left |  |
| `offCtlQueueCannotWrite` | The offline sales stored on this device cannot be opened, so nothing new is written over them. Ask your supervisor. | Mauzo ya nje ya mtandao yaliyohifadhiwa kwenye kifaa hiki hayawezi kufunguliwa, kwa hiyo hakuna kipya kinachoandikwa juu yake. Muulize msimamizi wako. | where: Offline payment / sync: error |  |
| `offCtlHeldForReview` | Held for a manager to review. | Yamesimamishwa hadi meneja ayakague. | where: Sync sheet > held sales: default reason | UNSURE: plural agreement assumes 'mauzo' (sale) as subject |
| `appCtlSignInAgain` | Please sign in again. | Tafadhali ingia tena. | where: Sign-in screen: saved sign-in unreadable |  |
| `appCtlServerBack` | The server is back. Sign in to send the offline sales and carry on. | Seva imerudi. Ingia ili kutuma mauzo ya nje ya mtandao na uendelee. | where: Sign-in screen: after an offline sign-in, the server answers again |  |
| `appCtlResumeCheckFailed` | We couldn't check whether you already have a shift open. If your till shows as in use, open it again from the list below. | Hatukuweza kukagua kama tayari una zamu iliyo wazi. Kama kaunta yako inaonekana inatumika, ifungue tena kutoka kwenye orodha hapa chini. | where: Open shift screen: notice |  |
| `appCtlSessionEnded` | Your session ended. Please sign in again. | Muda wako wa kuingia umeisha. Tafadhali ingia tena. | where: Sign-in screen: signed out because the session ended |  |
| `appCtlStartupFailed` | OrbixPOS could not finish starting. Check the server address in Server setup, then sign in. If this keeps happening, reinstall OrbixPOS with "Reset this till's settings" ticked. | OrbixPOS imeshindwa kumaliza kuwaka. Kagua anwani ya seva kwenye Server setup, kisha ingia. Tatizo likiendelea, sakinisha OrbixPOS upya ukiwa umechagua "Reset this till's settings". | where: Sign-in screen: start-up failed (Server setup and the installer option keep their English names) | UNSURE: 'Server setup' and "Reset this till's settings" left in English: they name a hidden button and an installer checkbox; update if the setup button gets a Swahili label |
| `appCtlQtyTooLarge` | That quantity is too large — a line can hold at most 9,999. Check the number and key it again. | Idadi hiyo ni kubwa mno — mstari mmoja unaweza kubeba 9,999 tu. Kagua namba na uiandike tena. | where: Register: quantity refused |  |
| `appCtlWholeNumbersOnly` | {unit} is sold in whole numbers only. | {unit} huuzwa kwa namba kamili tu. | where: Register: quantity refused; unit = unit name |  |
| `appCtlParkedEmpty` | Empty basket | Kikapu tupu | where: Recall parked sales list: label of an empty parked basket |  |
| `appCtlParkedMore` | {first} + {count} more | {first} + nyingine {count} | where: Recall parked sales list: first item name + how many more items | UNSURE: 'nyingine' agrees with bidhaa (N-class); check |
| `msgSubInvoiceOpen` | Invoice {invoiceNo} is open. | Ankara {invoiceNo} bado haijalipwa. | where: Subscription banner: unpaid invoice | UNSURE: 'is open' rendered as 'bado haijalipwa' (still unpaid) |
| `msgSubInvoiceOpenTotal` | Invoice {invoiceNo} ({currency} {amount}) is open. | Ankara {invoiceNo} ({currency} {amount}) bado haijalipwa. | where: Subscription banner: unpaid invoice with amount |  |
| `msgSubTrialEnds` | Trial ends on {date}. | Kipindi cha majaribio kinaisha tarehe {date}. | where: Subscription banner: trial ending |  |
| `msgSubDue` | Subscription due on {date}. | Ada ya usajili inadaiwa tarehe {date}. | where: Subscription banner: payment due | UNSURE: 'Subscription due' rendered as 'Ada ya usajili inadaiwa' |
| `msgSubGraceSoon` | Payment overdue. The system will become read-only soon. | Malipo yamechelewa. Mfumo utakuwa wa kusoma tu hivi karibuni. | where: Subscription banner: overdue |  |
| `msgSubGraceOn` | Payment overdue. The system becomes read-only on {date}. | Malipo yamechelewa. Mfumo utakuwa wa kusoma tu tarehe {date}. | where: Subscription banner: overdue |  |
| `msgSubReadOnly` | Your subscription is overdue, so the system is read-only: selling is paused, but you can still close the shift. Payment restores full access. | Ada ya usajili imechelewa, kwa hiyo mfumo ni wa kusoma tu: mauzo yamesimamishwa, lakini bado unaweza kufunga zamu. Malipo yatarudisha huduma kamili. | where: Subscription banner: read-only |  |
| `msgDebtEnterAmount` | Enter the amount the customer is paying. | Weka kiasi anacholipa mteja. | where: Customer account > debt payment: problem |  |
| `msgDebtTenderTypes` | Take a debt payment in cash, mobile money or card. | Pokea malipo ya deni kwa taslimu, pesa kwa simu au kadi. | where: Customer account > debt payment: problem |  |
| `msgDebtKeyMobileRef` | Key the mobile money transaction reference. | Andika kumbukumbu ya muamala wa pesa kwa simu. | where: Customer account > debt payment: problem |  |
| `msgDebtKeyCardApproval` | Key the card approval number. | Andika namba ya idhini ya kadi. | where: Customer account > debt payment: problem |  |
| `msgCreditNeedsOnline` | Credit and debt payments need the till to be online. | Mauzo ya mkopo na malipo ya deni yanahitaji kaunta iwe mtandaoni. | where: Payment sheet / customer account: offline note |  |
| `msgNoCreditAccount` | This customer has no credit account, so they pay in full. | Mteja huyu hana akaunti ya mkopo, kwa hiyo analipa yote. | where: Payment sheet: why On account is not offered |  |
| `msgAccountOnHold` | This customer's account is on hold. Take full payment. | Akaunti ya mteja huyu imesimamishwa. Pokea malipo yote. | where: Payment sheet: why On account is not offered |  |
| `msgCannotBuyOnAccount` | This customer cannot buy on account. | Mteja huyu hawezi kununua kwa mkopo. | where: Payment sheet: why On account is not offered |  |
| `msgAnotherCashier` | Another cashier | Keshia mwingine | where: Open shift / till list: who holds a till, when the name is unknown |  |
| `msgOrderTakeaway` | Takeaway | Ya kubeba | where: Restaurant: where an order is served (screen) |  |
| `msgOrderTable` | Table {table} | Meza {table} | where: Restaurant: where an order is served (screen); table = table name |  |
| `msgModifierOptional` | Optional | Si lazima | where: Restaurant > item options dialog: rule of an option group |  |
| `msgModifierOptionalUpTo` | Optional — up to {max} | Si lazima — hadi {max} | where: Restaurant > item options dialog: rule of an option group |  |
| `msgModifierChoose` | Choose {min} | Chagua {min} | where: Restaurant > item options dialog: rule of an option group |  |
| `msgModifierChooseRange` | Choose {min} to {max} | Chagua {min} hadi {max} | where: Restaurant > item options dialog: rule of an option group |  |
| `msgModifierChooseAny` | Choose {min} to any | Chagua {min} au zaidi | where: Restaurant > item options dialog: rule of an option group (no upper limit) | UNSURE: English 'Choose N to any' rendered as 'Chagua N au zaidi' (N or more) |

### Session menu, shift reports, payouts, today's sales (148)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `sessionTitle` | Session | Zamu | where: Session menu > header title, barrier label and the Session info tile |  |
| `sessionCloseMenuTooltip` | Close the session menu | Funga menyu ya zamu | where: Session menu > close (X) button tooltip |  |
| `sessionInfoStatus` | Status | Hali | where: Session menu > info tile label |  |
| `sessionInfoOpened` | Opened | Ilifunguliwa | where: Session menu > info tile label (time the shift opened) |  |
| `sessionInfoFloat` | Float | Pesa ya kuanzia | where: Session menu > info tile label (opening float) |  |
| `sessionFiguresUnavailable` | Shift figures unavailable — reconnect to refresh. | Takwimu za zamu hazipatikani — unganisha tena ili zisasishwe. | where: Session menu > warning under the info tiles | UNSURE: 'unganisha tena ili zisasishwe' - 'sasisha' for refresh; alternative 'onyesha upya'. |
| `sessionSignOut` | Sign out | Toka | where: Session menu > bottom button; Sign out? dialog > confirm button |  |
| `sessionNeedsServer` | Needs the server — the till is offline | Inahitaji seva — kaunta iko nje ya mtandao | where: Session menu > disabled row note while offline |  |
| `sessionOfflineSalesTitle` | Offline sales | Mauzo ya nje ya mtandao | where: Session menu > row title |  |
| `sessionOfflineWaiting` | OFFLINE · {count} waiting to sync | NJE YA MTANDAO · {count} yanasubiri kusawazishwa | where: Session menu > Offline sales row subtitle while offline |  |
| `sessionWaitingToSync` | {count} waiting to sync | {count} yanasubiri kusawazishwa | where: Session menu > Offline sales row subtitle when online |  |
| `sessionOfflineSalesSubtitle` | Sync, held sales, go offline | Sawazisha, mauzo yaliyowekwa kando, nje ya mtandao | where: Session menu > Offline sales row subtitle | UNSURE: 'Sawazisha, mauzo yaliyowekwa kando, nje ya mtandao' - 'go offline' shortened to 'nje ya mtandao'; alternative 'ingia nje ya mtandao'. |
| `sessionChangePinTitle` | Change my PIN | Badilisha PIN yangu | where: Session menu > row title (waiter); Change my PIN dialog title |  |
| `sessionChangePinSubtitle` | A 4-digit PIN to sign in with instead of your password | PIN ya tarakimu 4 ya kuingia badala ya nenosiri lako | where: Session menu > Change my PIN row subtitle |  |
| `sessionXReadSubtitle` | Mid-shift drawer report — resets nothing | Ripoti ya droo katikati ya zamu — haifuti chochote | where: Session menu > X-read row subtitle |  |
| `sessionPayoutTitle` | Cash payout | Kutoa pesa droo | where: Session menu > row title; Cash payout dialog title | UNSURE: 'Malipo kutoka droo' from the glossary (Payout); also used for sessionPayouts row label. Fairly long for a drawer row title but the row wraps. |
| `sessionPayoutSubtitle` | Cash paid out of the drawer — manager approves | Pesa inayotolewa droo — meneja anaidhinisha | where: Session menu > Cash payout row subtitle |  |
| `sessionOnlyWhileOpen` | Only while the session is open | Zamu ikiwa wazi tu | where: Session menu > disabled row note (payout, expense) |  |
| `sessionExpenseTitle` | Till expense | Matumizi ya kaunta | where: Session menu > row title; Till expense dialog title |  |
| `sessionExpenseSubtitle` | Cash paid out for the business — by category | Pesa iliyotumika kwa biashara — kwa kundi | where: Session menu > Till expense row subtitle |  |
| `sessionCustomerAccountTitle` | Customer account | Akaunti ya mteja | where: Session menu > row title |  |
| `sessionCustomerAccountSubtitle` | Balance owed · take a debt payment | Deni analodaiwa · pokea malipo ya deni | where: Session menu > Customer account row subtitle |  |
| `sessionTodaysSalesTitle` | Today's sales | Mauzo ya leo | where: Session menu > row title; Today's sales dialog title |  |
| `sessionTodaysSalesSubtitle` | Look up & reprint a receipt | Tafuta na uchapishe risiti tena | where: Session menu > Today's sales row subtitle |  |
| `sessionDashboardTitle` | Sales dashboard | Dashibodi ya mauzo | where: Session menu > row title |  |
| `sessionDashboardSubtitle` | Sales by day, payment type and department | Mauzo kwa siku, aina ya malipo na idara | where: Session menu > Sales dashboard row subtitle |  |
| `sessionAddProductTitle` | Add a product | Ongeza bidhaa | where: Session menu > row title |  |
| `sessionAddProductSubtitle` | Name, price, department — sellable straight away | Jina, bei, idara — inauzwa papo hapo | where: Session menu > Add a product row subtitle |  |
| `sessionRecentReceiptsTitle` | Recent receipts | Risiti za karibuni | where: Session menu > row title |  |
| `sessionRecentReceiptsSubtitle` | Reprint from this device (offline) | Chapisha tena kutoka kifaa hiki (bila mtandao) | where: Session menu > Recent receipts row subtitle |  |
| `sessionLanguageSubtitle` | Screen and receipt language | Lugha ya skrini na risiti | where: Session menu > Language row subtitle |  |
| `sessionCloseTitle` | Close session | Funga zamu | where: Session menu > row title; Close session dialog title and button; open-orders warning > button |  |
| `sessionCloseSubtitle` | Count the drawer → variance | Hesabu droo → tofauti | where: Session menu > Close session row subtitle |  |
| `sessionAlreadyClosed` | The session is already closed | Zamu tayari imefungwa | where: Session menu > Close session disabled note |  |
| `sessionReconcileTitle` | Reconcile (Z-read) | Funga hesabu (Z-read) | where: Session menu > row title | UNSURE: Reconcile = 'Funga hesabu' (close the books). Alternatives: 'Linganisha hesabu', 'Hakiki'. Used consistently in sessionReconcileButton, sessionReconcileDialogTitle, sessionReconcilePostsVariance, sessionStatusReconciled ('Hesabu imefungwa'), sessionZReadReprintSubtitle, sessionAvailableOnceReconciled, sessionApprovalNotAccepted, sessionProvisionalNote. |
| `sessionReconcileSubtitle` | Post the variance — this is final | Weka tofauti kwenye hesabu — ni ya mwisho | where: Session menu > Reconcile row subtitle |  |
| `sessionCloseFirst` | Close the session first | Funga zamu kwanza | where: Session menu > Reconcile disabled note |  |
| `sessionZReadReprintTitle` | Z-read (reprint) | Z-read (nakala) | where: Session menu > row title; Z-read sheet title for a reprint |  |
| `sessionZReadReprintSubtitle` | The final figures for a reconciled session | Takwimu za mwisho za zamu iliyofungwa hesabu | where: Session menu > Z-read (reprint) row subtitle |  |
| `sessionAvailableOnceReconciled` | Available once the session is reconciled | Inapatikana baada ya kufunga hesabu ya zamu | where: Session menu > Z-read (reprint) disabled note |  |
| `sessionReportsTitle` | Session reports | Ripoti za zamu | where: Session menu > row title; Session reports dialog title |  |
| `sessionReportsSubtitle` | Past shifts: report, Z-read copy, items sold | Zamu zilizopita: ripoti, nakala ya Z-read, bidhaa zilizouzwa | where: Session menu > Session reports row subtitle |  |
| `sessionPinMismatch` | The two new PINs do not match. | PIN mpya mbili hazifanani. | where: Change my PIN dialog > error |  |
| `sessionPinSet` | Your PIN is set. | PIN yako imewekwa. | where: Change my PIN > toast after saving |  |
| `sessionPinCurrent` | Current PIN or password | PIN ya sasa au nenosiri | where: Change my PIN dialog > field label |  |
| `sessionPinNew` | New PIN (4 digits) | PIN mpya (tarakimu 4) | where: Change my PIN dialog > field label |  |
| `sessionPinAgain` | New PIN again | Rudia PIN mpya | where: Change my PIN dialog > field label |  |
| `sessionSavePin` | Save PIN | Hifadhi PIN | where: Change my PIN dialog > save button |  |
| `sessionApprovalNotConfirmed` | Could not confirm that approval. Please try again. | Idhini hiyo haikuthibitishwa. Tafadhali jaribu tena. | where: Session menu > toast when a manager approval names nobody |  |
| `sessionApprovalNotAccepted` | That approval was not accepted. Ask a supervisor who can reconcile the till. | Idhini hiyo haikukubaliwa. Mwombe msimamizi anayeweza kufunga hesabu ya kaunta. | where: Session menu > X-read / Z-read refused after a manager approved |  |
| `sessionApprovedByFallback` | a manager | meneja | where: Z-read reprint > name used in "Approved by …" when the approver has no name | UNSURE: 'meneja' is spliced into sessionApprovedBy ('Imeidhinishwa na meneja.') - reads naturally. |
| `sessionNumber` | Session {number} | Zamu {number} | where: Manager approval dialog > what is approved; Session report sheet title |  |
| `sessionPayoutDetail` | Pay out {amount} — {reason} | Toa {amount} — {reason} | where: Cash payout > manager approval dialog > what is approved |  |
| `sessionProductAdded` | {name} added. Search for it to sell it. | {name} imeongezwa. Itafute ili uiuze. | where: Session menu > Add a product > toast |  |
| `sessionOpenOrdersTitle` | {count, plural, =1{1 restaurant order is still open} other{{count} restaurant orders are still open}} | {count, plural, =1{Oda 1 ya mgahawa bado iko wazi} other{Oda {count} za mgahawa bado ziko wazi}} | where: Close session > open restaurant orders warning > title |  |
| `sessionOpenOrdersBody` | {where}.<br><br>They stay open for the next shift and are paid from any till. Close this session anyway? | {where}.<br><br>Zitabaki wazi kwa zamu ijayo na zinaweza kulipwa kaunta yoyote. Funga zamu hii hata hivyo? | where: Close session > open restaurant orders warning > body ({where} = table names) |  |
| `sessionNoPrinter` | No receipt printer set — configure one in Setup. | Hakuna printa ya risiti — weka moja kwenye Mipangilio. | where: Drawer report print > toast |  |
| `sessionPrinted` | Printed. | Imechapishwa. | where: Drawer report print > toast |  |
| `sessionPrintFailed` | Could not print the report. | Ripoti haikuchapishwa. | where: Drawer report print > toast |  |
| `sessionSalesAllTenders` | Sales (all tenders) | Mauzo (malipo yote) | where: X-read / Z-read sheet > row label |  |
| `sessionOpeningFloat` | Opening float | Pesa ya kuanzia | where: X-read / Z-read sheet > row label |  |
| `sessionCashSales` | Cash sales | Mauzo ya taslimu | where: X-read / Z-read sheet > row label |  |
| `sessionPayouts` | Payouts | Pesa iliyotolewa droo | where: X-read / Z-read sheet > row label |  |
| `sessionExpectedCash` | Expected cash | Pesa inayotarajiwa | where: X-read sheet > row label |  |
| `sessionInvoiceCount` | {count} invoices | Ankara {count} | where: X-read / Z-read sheet > invoice count (always plural in English) | UNSURE: Invoice = 'Ankara' (not in glossary). Alternative 'Risiti {count}' if shops say risiti for every sale. |
| `sessionXReadNote` | An X-read does not close the shift and resets nothing. | X-read haifungi zamu wala haifuti chochote. | where: X-read sheet > footnote |  |
| `sessionApprovedBy` | Approved by {name}. | Imeidhinishwa na {name}. | where: Z-read sheet > toast after printing with approval |  |
| `sessionFinishShift` | Finish shift | Maliza zamu | where: Z-read sheet after reconcile > button |  |
| `sessionExpected` | Expected | Inayotarajiwa | where: Z-read sheet / Session closed > row label |  |
| `sessionCounted` | Counted | Iliyohesabiwa | where: Z-read sheet / Session closed > row label |  |
| `sessionVariance` | Variance | Tofauti | where: Z-read sheet / Session closed > row label |  |
| `sessionZReadReprintNote` | This is a reprint. The figures are identical to the original — the Z-read is read-only and posts nothing. | Hii ni nakala. Takwimu ni sawa kabisa na za awali — Z-read ni ya kusoma tu na haiweki chochote kwenye hesabu. | where: Z-read (reprint) sheet > footnote |  |
| `sessionByTender` | By tender | Kwa aina ya malipo | where: X-read / Z-read sheet > caption over the per-tender breakdown |  |
| `sessionEnterAmount` | Enter an amount. | Weka kiasi. | where: Cash payout / Till expense > toast |  |
| `sessionReasonTooShort` | Say what the cash is for (at least a few words). | Eleza pesa ni ya nini (angalau maneno machache). | where: Cash payout / Till expense > toast |  |
| `sessionPayoutRecorded` | Payout recorded. | Pesa iliyotolewa imerekodiwa. | where: Cash payout > toast |  |
| `sessionPayoutPosted` | Payout recorded and posted to the ledger. | Pesa iliyotolewa imerekodiwa na kuingizwa kwenye leja. | where: Cash payout > toast |  |
| `sessionPayoutRefundHint` | To give a customer their money back, reverse the sale from Today's sales instead — that also returns the stock and corrects the VAT. | Kumrudishia mteja pesa yake, batilisha mauzo kupitia Mauzo ya leo badala yake — hiyo pia inarudisha stoku na kusahihisha VAT. | where: Cash payout dialog > hint at the top |  |
| `sessionAmountLabel` | Amount ({currency}) | Kiasi ({currency}) | where: Cash payout / Till expense > amount field label |  |
| `sessionReasonRequired` | Reason (required) | Sababu (lazima) | where: Cash payout > reason field label |  |
| `sessionPayoutLedgerNote` | A paid-out is booked to the ledger as an expense against the drawer, so the reason is what the entry is filed under. | Pesa iliyotolewa huingizwa kwenye leja kama matumizi ya droo, kwa hiyo sababu ndiyo maelezo ya kumbukumbu hiyo. | where: Cash payout dialog > footnote | UNSURE: Accounting wording ('leja', 'kumbukumbu') - check a Swahili-speaking bookkeeper is happy with 'leja'. |
| `sessionRecord` | Record | Rekodi | where: Cash payout / Till expense > save button |  |
| `sessionCategoryInvalid` | Choose or type a category (2 to 40 letters). | Chagua au andika kundi (herufi 2 hadi 40). | where: Till expense > toast |  |
| `sessionExpensePosted` | Expense recorded and posted to the ledger. | Matumizi yamerekodiwa na kuingizwa kwenye leja. | where: Till expense > toast |  |
| `sessionCategoryRequired` | Category (required) | Kundi (lazima) | where: Till expense > category field label |  |
| `sessionExpenseWhatFor` | What was it for? (required) | Ilikuwa ya nini? (lazima) | where: Till expense > reason field label |  |
| `sessionExpenseNote` | The cash leaves the drawer and is booked to the ledger as an expense under this category. It shows on the X-read and Z-read. | Pesa inatoka droo na kuingizwa kwenye leja kama matumizi chini ya kundi hili. Inaonekana kwenye X-read na Z-read. | where: Till expense dialog > footnote |  |
| `sessionNoSaleMatches` | No sale today matches "{query}". | Hakuna mauzo ya leo yanayolingana na "{query}". | where: Today's sales > search found nothing (toast and list) |  |
| `sessionCouldNotLoadSales` | Could not load sales. | Mauzo hayakupakiwa. | where: Today's sales > load error |  |
| `sessionNoSalesToday` | No sales at this branch today. | Hakuna mauzo kwenye tawi hili leo. | where: Today's sales > empty list |  |
| `sessionLoadEarlierSales` | Load earlier sales | Pakia mauzo ya awali | where: Today's sales > button at the end of the list |  |
| `sessionCouldNotLoadTryAgain` | Could not load. Try again | Imeshindwa kupakia. Jaribu tena | where: Today's sales > button after a failed page |  |
| `sessionInvoiceReversed` | {number}  ·  Reversed | {number}  ·  Imebatilishwa | where: Today's sales > row title for a reversed sale |  |
| `sessionInvoiceItemsReturned` | {number}  ·  Items returned | {number}  ·  Bidhaa zimerejeshwa | where: Today's sales > row title for a sale with returns |  |
| `sessionSalesSearchHint` | Receipt number or customer | Namba ya risiti au mteja | where: Today's sales > search box hint |  |
| `sessionRecentReceiptsDialogTitle` | Recent receipts (this device) | Risiti za karibuni (kifaa hiki) | where: Recent receipts dialog > title |  |
| `sessionNoReceiptsOnDevice` | No receipts on this device yet. | Bado hakuna risiti kwenye kifaa hiki. | where: Recent receipts dialog > empty list |  |
| `sessionEnterCounted` | Enter the counted cash. | Weka pesa iliyohesabiwa. | where: Close session > toast |  |
| `sessionClosedTitle` | Session closed | Zamu imefungwa | where: Close session dialog > title after closing |  |
| `sessionCountDrawerPrompt` | Count the drawer and enter the cash total. | Hesabu droo kisha weka jumla ya pesa taslimu. | where: Close session dialog > instruction |  |
| `sessionCountedCashLabel` | Counted cash ({currency}) | Pesa iliyohesabiwa ({currency}) | where: Close session dialog > field label |  |
| `sessionBlindClosedNote` | Session closed. A supervisor will check the count and settle the drawer. | Zamu imefungwa. Msimamizi atakagua hesabu na kufunga droo. | where: Session closed (cashier, blind cash-up) > note |  |
| `sessionExpectedFormula` | Expected = float + cash sales − payouts (cash tenders only; card & mobile money settle separately). | Inayotarajiwa = pesa ya kuanzia + mauzo ya taslimu − pesa iliyotolewa droo (taslimu tu; kadi na pesa kwa simu hulipwa kando). | where: Session closed (supervisor) > formula note | UNSURE: Long formula line; Swahili is longer than English but it wraps (small grey footnote). |
| `sessionReconcilePostsVariance` | Reconcile (Z-read) posts this variance — supervisor. | Funga hesabu (Z-read) huweka tofauti hii — msimamizi. | where: Session closed (supervisor) > footnote |  |
| `sessionReconcileDialogTitle` | Reconcile session | Funga hesabu ya zamu | where: Reconcile dialog > title |  |
| `sessionReconcileBody` | This finalises the session and posts the cash variance to the general ledger. This cannot be undone — but the Z-read can be reprinted afterwards, so nothing is lost if the paper jams. | Hii inakamilisha zamu na kuweka tofauti ya pesa kwenye leja kuu. Haiwezi kurudishwa — lakini Z-read inaweza kuchapishwa tena baadaye, kwa hiyo hakuna kinachopotea karatasi ikikwama. | where: Reconcile dialog > body |  |
| `sessionReconcileButton` | Reconcile | Funga hesabu | where: Reconcile dialog > confirm button |  |
| `sessionSyncBeforeClosingTitle` | Sync before closing | Sawazisha kabla ya kufunga | where: Close session > offline sales not synced > title |  |
| `sessionOpenedOfflineBody` | This shift was opened offline. It can be closed once it and its sales have reached the server. | Zamu hii ilifunguliwa nje ya mtandao. Inaweza kufungwa baada ya zamu na mauzo yake kufika kwenye seva. | where: Sync before closing dialog > body (shift opened offline) |  |
| `sessionUnsyncedSalesBody` | This shift still has offline sales that have not reached the server. Close it once they have synced, so the Z-report includes them. | Zamu hii bado ina mauzo ya nje ya mtandao ambayo hayajafika kwenye seva. Ifunge baada ya kusawazishwa, ili Z-report iyajumuishe. | where: Sync before closing dialog > body |  |
| `sessionSyncNow` | Sync now | Sawazisha sasa | where: Sync before closing dialog > button |  |
| `sessionSignOutQuestion` | Sign out? | Utoke? | where: Sign out while offline dialog > title | UNSURE: 'Utoke?' (do you want to sign out?); alternative 'Toka?'. |
| `sessionSignOutOfflineBody` | {count, plural, =1{The till is offline. After signing out, only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back. The 1 offline sale stay safely on the device.} other{The till is offline. After signing out, only people who signed in on this till while it was online in the last 14 days can sign in again until the connection is back. The {count} offline sales stay safely on the device.}} | {count, plural, =1{Kaunta iko nje ya mtandao. Ukitoka, ni watu tu walioingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita wanaoweza kuingia tena hadi muunganisho urudi. Mauzo 1 ya nje ya mtandao yanabaki salama kwenye kifaa.} other{Kaunta iko nje ya mtandao. Ukitoka, ni watu tu walioingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita wanaoweza kuingia tena hadi muunganisho urudi. Mauzo {count} ya nje ya mtandao yanabaki salama kwenye kifaa.}} | where: Sign out while offline dialog > body (English "The 1 offline sale stay" kept exactly as before) |  |
| `sessionSignOutWaitingBody` | {count, plural, =1{1 offline sale is still waiting to sync. They stay safely on the device and are sent after the next sign-in.} other{{count} offline sales are still waiting to sync. They stay safely on the device and are sent after the next sign-in.}} | {count, plural, =1{Mauzo 1 ya nje ya mtandao bado yanasubiri kusawazishwa. Yanabaki salama kwenye kifaa na yatatumwa baada ya kuingia tena.} other{Mauzo {count} ya nje ya mtandao bado yanasubiri kusawazishwa. Yanabaki salama kwenye kifaa na yatatumwa baada ya kuingia tena.}} | where: Sign out with sales waiting to sync dialog > body |  |
| `sessionReportsNotOnServer` | This server does not have session reports yet. Ask for the ERP update. | Seva hii bado haina ripoti za zamu. Omba sasisho la ERP. | where: Session reports > error when the server is too old |  |
| `sessionReportsForbidden` | You do not have permission to view session reports. | Huna ruhusa ya kuona ripoti za zamu. | where: Session reports > error |  |
| `sessionReportsLoadFailed` | Could not load the session reports. | Ripoti za zamu hazikupakiwa. | where: Session reports > error |  |
| `sessionScopeThisTill` | This till | Kaunta hii | where: Session reports > scope toggle |  |
| `sessionScopeBranch` | Branch | Tawi | where: Session reports > scope toggle |  |
| `sessionReportsLastDays` | The last {days} days, newest first. | Siku {days} zilizopita, za karibuni kwanza. | where: Session reports > caption under the title | UNSURE: 'Siku {days} zilizopita, za karibuni kwanza' - 'newest first'; alternative 'mpya juu'. |
| `sessionReportsNone` | No sessions in the last {days} days. | Hakuna zamu katika siku {days} zilizopita. | where: Session reports > empty list |  |
| `sessionStatusOpen` | Open | Wazi | where: Session reports > session status word |  |
| `sessionStatusClosed` | Closed | Imefungwa | where: Session reports > session status word |  |
| `sessionStatusReconciled` | Reconciled | Hesabu imefungwa | where: Session reports > session status word | UNSURE: 'Hesabu imefungwa' (books closed) for a reconciled session; alternative 'Imehakikiwa'. |
| `sessionOpenedStillOpen` | {opened}  ·  still open | {opened}  ·  bado iko wazi | where: Session report sheet > opened time line for a session still open |  |
| `sessionProvisionalNote` | Provisional: this session is not reconciled yet, so its sales can still change and the cash is not counted. | Ya muda: hesabu ya zamu hii bado haijafungwa, kwa hiyo mauzo yake yanaweza kubadilika na pesa bado haijahesabiwa. | where: Session report sheet > note for an unreconciled session |  |
| `sessionSales` | Sales | Mauzo | where: Session report sheet > row label |  |
| `sessionNetSales` | Net sales | Mauzo halisi | where: Session report sheet > row label | UNSURE: 'Mauzo halisi' for net sales; alternative 'Mauzo baada ya punguzo'. |
| `sessionDiscounts` | Discounts | Punguzo | where: Session report sheet > row label |  |
| `sessionOfWhichVat` | of which VAT | ikiwemo VAT | where: Session report sheet > row label (VAT inside net sales) | UNSURE: 'ikiwemo VAT' (including VAT) for 'of which VAT'; alternative 'kati yake VAT'. |
| `sessionPaidSales` | {count} paid sales | Mauzo {count} yaliyolipwa | where: Session report sheet > count of paid sales (always plural in English) |  |
| `sessionPaymentTypes` | Payment types | Aina za malipo | where: Session report sheet > section title |  |
| `sessionDepartments` | Departments | Idara | where: Session report sheet > section title |  |
| `sessionWaiters` | Waiters | Wahudumu | where: Session report sheet > section title |  |
| `sessionWaiterBills` | {count, plural, =1{1 bill} other{{count} bills}} | {count, plural, =1{bili 1} other{bili {count}}} | where: Session report sheet > Waiters row, inside the brackets |  |
| `sessionWaiterGuests` | {count} guests | wageni {count} | where: Session report sheet > Waiters row, inside the brackets (only when > 0) |  |
| `sessionWaiterVoided` | {qty} voided | {qty} zimefutwa | where: Session report sheet > Waiters row, inside the brackets (formatted quantity) | UNSURE: '{qty} zimefutwa' - 'voided' items; noun class assumes bidhaa (zi-). |
| `sessionItemsSold` | Items sold | Bidhaa zilizouzwa | where: Session report sheet > section title |  |
| `sessionNothingSold` | Nothing sold. | Hakuna kilichouzwa. | where: Session report sheet > Items sold when empty |  |
| `sessionItemsSoldSummary` | {count, plural, =1{1 item, {amount} - print the list below.} other{{count} items, {amount} - print the list below.}} | {count, plural, =1{Bidhaa 1, {amount} - chapisha orodha hapa chini.} other{Bidhaa {count}, {amount} - chapisha orodha hapa chini.}} | where: Session report sheet > Items sold summary |  |
| `sessionBillsOpenNow` | Bills open now | Bili zilizo wazi sasa | where: Session report sheet > section title |  |
| `sessionBillsOpenAtClose` | Bills still open at close | Bili zilizobaki wazi wakati wa kufunga | where: Session report sheet > section title |  |
| `sessionTakeaway` | Takeaway | Ya kubeba | where: Session report sheet > open bill line (no table) |  |
| `sessionBillAmount` | bill {amount} | bili {amount} | where: Session report sheet > open bill line part |  |
| `sessionNotBilled` | not billed | bili haijatolewa | where: Session report sheet > open bill line part | UNSURE: 'bili haijatolewa' (no bill issued yet). |
| `sessionNotInSales` | Not in this session's sales. | Hazimo kwenye mauzo ya zamu hii. | where: Session report sheet > note under open bills |  |
| `sessionPrintItemsSold` | Print items sold | Chapisha bidhaa zilizouzwa | where: Session report sheet > button |  |
| `sessionZReadCopy` | Z-read copy | Nakala ya Z-read | where: Session report sheet > button |  |

### Payment sheet, pending sales, offline payment, customer account and debt payments (143)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `payPickCustomerFirst` | Select a customer before completing the sale. | Chagua mteja kabla ya kukamilisha mauzo. | where: Payment > toast when the basket has no customer |  |
| `payRestaurantNeedsServer` | Restaurant orders need the server. The order is safe and can be paid when the till is back online. | Oda za mgahawa zinahitaji seva. Oda iko salama na italipwa kaunta ikirudi mtandaoni. | where: Restaurant payment > toast while offline |  |
| `payAgeTitle` | Age-restricted items | Bidhaa zenye kikomo cha umri | where: Payment / offline payment > age check dialog title |  |
| `payAgeConfirmOrder` | This order contains age-restricted items. Confirm you have verified the customer meets the minimum age. | Oda hii ina bidhaa zenye kikomo cha umri. Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa. | where: Restaurant payment > age check dialog body |  |
| `payAgeConfirmBasket` | This basket contains {kinds} items. Confirm you have verified the customer meets the minimum age. | Kikapu hiki kina bidhaa za {kinds}. Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa. | where: Payment > age check dialog body; kinds = minimum ages e.g. '18+, 21+' | UNSURE: {kinds} is '18+' / '21+' -> 'bidhaa za 18+'; check it reads naturally |
| `payAgeOverride` | Override without check | Endelea bila kukagua | where: Payment > age check dialog > button for override holders | UNSURE: 'Endelea bila kukagua' (continue without checking); alt 'Ruka ukaguzi' |
| `payAgeVerified` | Age verified | Umri umehakikiwa | where: Payment / offline payment > age check dialog > confirm button |  |
| `payAgeStopped` | Sale stopped: age not verified. | Mauzo yamesimamishwa: umri haujahakikiwa. | where: Payment / offline payment > toast after age check cancelled |  |
| `payTenderedShort` | Tendered {paid} is less than the total {total}. | Kiasi kilicholipwa {paid} ni pungufu ya jumla {total}. | where: Payment > toast when split tenders do not cover the total |  |
| `payTenderedShortSplit` | Tendered {paid} is less than the total {total}. Use Add tender to split, or key the full amount. | Kiasi kilicholipwa {paid} ni pungufu ya jumla {total}. Tumia Ongeza malipo kugawanya, au weka kiasi chote. | where: Payment > toast when the typed amount is short |  |
| `payEnterTypeAmount` | Enter the {type} amount, then Complete sale. | Weka kiasi cha {type}, kisha Kamilisha mauzo. | where: Payment > toast when a non-cash type has no amount; type = tender name |  |
| `payNoReference` | Sale not completed — no payment reference. Press Complete sale when you have it. | Mauzo hayajakamilika — hakuna kumbukumbu ya malipo. Bonyeza Kamilisha mauzo ukiipata. | where: Payment > toast when the tender reference prompt was cancelled |  |
| `payCompApprovalDetail` | Complimentary {amount} for {name} | Bure (ofa) {amount} kwa {name} | where: Manager approval dialog > detail line for a complimentary settlement |  |
| `payApprovalNotApplied` | That approval could not be applied. Try again. | Idhini hiyo haikuweza kutumika. Jaribu tena. | where: Payment > toast when an approval came back without an approver |  |
| `payBasketTooOld` | This basket is too old to complete. Nothing was charged — ring it again. | Kikapu hiki ni cha zamani mno kukamilishwa. Hakuna pesa iliyotozwa — anza mauzo upya. | where: Payment > toast on a stale replay | UNSURE: 'ring it again' rendered as 'anza mauzo upya' (start the sale again) |
| `payDiscountApprovalDetail` | Discount {amount} | Punguzo {amount} | where: Manager approval dialog > detail line for a restaurant order discount |  |
| `payApprovedBy` | Approved by {name}. | Imeidhinishwa na {name}. | where: Payment > toast after a manager approval |  |
| `payDiscountLineDetail` | {product}: less {amount} | {product}: punguzo {amount} | where: Manager approval dialog > one line per discounted product |  |
| `payOnAccountTitle` | Put it on account? | Weka kwa mkopo? | where: Payment > on-account confirm dialog title |  |
| `payOnAccountBodyUnknown` | Whatever is not paid now goes on {customer}'s account, to be paid later. | Kiasi ambacho hakijalipwa sasa kitawekwa kwenye akaunti ya {customer}, kilipwe baadaye. | where: Payment > on-account confirm dialog body when the total is not known; customer = name or 'the customer' |  |
| `payOnAccountBody` | {amount} goes on {customer}'s account, to be paid later. | {amount} kitawekwa kwenye akaunti ya {customer}, kilipwe baadaye. | where: Payment > on-account confirm dialog body; customer = name or 'the customer' | UNSURE: starts with an amount then 'kitawekwa' (kiasi agreement); check agreement reads well |
| `payTheCustomer` | the customer | mteja | where: Payment > on-account confirm dialog > stands in for a customer with no name |  |
| `payPutOnAccount` | Put on account | Weka kwa mkopo | where: Payment > on-account confirm dialog > confirm button |  |
| `payCreditApprovalDetail` | {customer}: {amount} on account | {customer}: {amount} kwa mkopo | where: Manager approval dialog > detail line for going over the credit limit |  |
| `payCustomerFallback` | Customer | Mteja | where: Manager approval dialog > credit detail > customer with no name |  |
| `payTheUnpaidRest` | the unpaid rest | kiasi kilichobaki | where: Manager approval dialog > credit detail when the amount is not known | UNSURE: 'kiasi kilichobaki'; alt 'salio ambalo halijalipwa' |
| `payTitle` | Payment | Malipo | where: Payment sheet > header |  |
| `payTitleOrder` | Payment · {where} · {order} | Malipo · {where} · {order} | where: Restaurant payment sheet > header; where = table, order = order number |  |
| `payTitleOrderWaiter` | Payment · {where} · {order} · Waiter: {waiter} | Malipo · {where} · {order} · Mhudumu: {waiter} | where: Restaurant payment sheet > header with the waiter |  |
| `payAmountDue` | AMOUNT DUE ({currency}) | KIASI CHA KULIPA ({currency}) | where: Payment / offline payment > amount box caption (capitals) |  |
| `payTotal` | Total | Jumla | where: Payment / offline payment > summary row |  |
| `payPaid` | Paid | Imelipwa | where: Payment / offline payment > summary row |  |
| `payOnAccount` | On account | Kwa mkopo | where: Payment > summary row (amount going on the customer's account) |  |
| `payRemaining` | Remaining | Kilichobaki | where: Payment / split bill > summary row |  |
| `payChange` | Change | Chenji | where: Payment > summary row (money back) |  |
| `payOnAccountSwitch` | Put the unpaid rest on account | Weka kilichobaki kwa mkopo | where: Payment > on-account switch title |  |
| `payOnAccountSwitchHint` | Take part payment now, or none — the rest is owed. | Pokea sehemu ya malipo sasa, au usipokee — kilichobaki ni deni. | where: Payment > on-account switch subtitle |  |
| `payNoTenders` | Quick-cash or add a tender | Chagua kiasi cha haraka au ongeza malipo | where: Payment > empty tender list (phone) | UNSURE: 'Quick-cash' rendered as 'kiasi cha haraka'; alt 'pesa ya haraka' |
| `payNoTendersArrow` | Quick-cash or add a tender → | Chagua kiasi cha haraka au ongeza malipo → | where: Payment > empty tender list (till, points at the keypad) |  |
| `payAmbiguous` | No answer from the ERP, so we cannot tell whether this sale went through. Press Retry — it is safe. If the sale was already recorded you will get that same receipt back, never a second charge. | Hakuna jibu kutoka ERP, kwa hiyo hatujui kama mauzo haya yamepita. Bonyeza Rudia mauzo haya — ni salama. Kama mauzo yalisharekodiwa utapata risiti ileile, mteja hatatozwa mara ya pili. | where: Payment > yellow banner when the outcome is unknown | UNSURE: tells the cashier to press 'Rudia mauzo haya' (the Swahili Retry button text) rather than a literal 'Retry' |
| `payFinishOffline` | No connection — finish this sale offline | Hakuna muunganisho — maliza mauzo haya nje ya mtandao | where: Payment > button under the unknown-outcome banner | UNSURE: long button text; alt 'Hakuna mtandao — maliza nje ya mtandao' |
| `payServerSaid` | The ERP said: {message} | ERP imesema: {message} | where: Payment > note under the unknown-outcome banner; message = server text |  |
| `payNothingCharged` | Nothing was charged. Fix it and try again. | Hakuna pesa iliyotozwa. Rekebisha kisha jaribu tena. | where: Payment > red refusal banner |  |
| `payApproveCreditLimit` | Get manager approval to go over the limit | Pata idhini ya meneja kuzidi kikomo | where: Payment > refusal banner button (credit limit) |  |
| `payApproveDiscount` | Get manager approval for the discount | Pata idhini ya meneja kwa punguzo | where: Payment > refusal banner button (discount) |  |
| `payAddTender` | Add tender | Ongeza malipo | where: Payment > button adding one payment of a split |  |
| `payRecording` | Recording the sale… | Inarekodi mauzo… | where: Payment > pay button while posting |  |
| `payRetrySale` | Retry this sale | Rudia mauzo haya | where: Payment > pay button after an unknown outcome |  |
| `payCompleteSale` | Complete sale | Kamilisha mauzo | where: Payment / split bill > pay button |  |
| `payDiscount` | Discount | Punguzo | where: Restaurant payment > discount row label; discount dialog title |  |
| `payRemoveDiscount` | Remove discount | Ondoa punguzo | where: Restaurant payment > discount row > tooltip |  |
| `payDiscountChange` | Change | Badilisha | where: Restaurant payment > discount row > button to change the discount (verb) |  |
| `payDiscountApplied` | Discount applied. Amount due {amount}. | Punguzo limewekwa. Kiasi cha kulipa {amount}. | where: Restaurant payment > toast after a discount |  |
| `paySplitBill` | Split bill | Gawanya bili | where: Payment > split bill button |  |
| `payUnpricedNoSplit` | An item has no price yet, so the total is not known. Fix the price first. | Bidhaa moja haina bei bado, kwa hiyo jumla haijulikani. Rekebisha bei kwanza. | where: Payment > toast on Split bill with an unpriced line |  |
| `payExact` | Exact | Kamili | where: Payment / offline payment > quick-cash button for the exact amount | UNSURE: 'Kamili' on a narrow quick-cash tile; alt 'Sawa kabisa' |
| `payPercentOption` | Percent (%) | Asilimia (%) | where: Discount dialog > segment |  |
| `payAmountOption` | Amount ({currency}) | Kiasi ({currency}) | where: Discount dialog > segment |  |
| `payPercentOff` | Percent off | Asilimia ya punguzo | where: Discount dialog > field label |  |
| `payAmountOff` | Amount off | Kiasi cha punguzo | where: Discount dialog > field label |  |
| `payMax100` | Not more than 100%. | Isizidi 100%. | where: Discount dialog > error under the field |  |
| `payCompGivenToTitle` | Complimentary — given to | Bure (ofa) — amepewa | where: Complimentary dialog > title | UNSURE: 'Bure (ofa) — amepewa' (given to); alt 'Bure (ofa) — kwa nani' |
| `payCompName` | Name | Jina | where: Complimentary dialog > field label |  |
| `payCompHint` | Who is this for? | Ni kwa ajili ya nani? | where: Complimentary dialog > field hint |  |
| `payMobileRefTitle` | Mobile money reference | Kumbukumbu ya pesa kwa simu | where: Tender reference dialog > title (mobile money) |  |
| `payCardApprovalTitle` | Card approval number | Namba ya idhini ya kadi | where: Tender reference dialog > title (card) |  |
| `payMobileRefBody` | {type} {amount}. Key the transaction ID from the payment message. | {type} {amount}. Andika namba ya muamala kutoka kwenye ujumbe wa malipo. | where: Tender reference dialog > text (mobile money); type = tender name |  |
| `payCardRefBody` | {type} {amount}. Key the approval number from the card slip, or skip. | {type} {amount}. Andika namba ya idhini kutoka kwenye karatasi ya kadi, au ruka. | where: Tender reference dialog > text (card); type = tender name |  |
| `payTxnRefRequired` | Transaction reference (required) | Kumbukumbu ya muamala (lazima) | where: Tender reference dialog / debt payment > field label |  |
| `payApprovalOptional` | Approval number (optional) | Namba ya idhini (si lazima) | where: Tender reference dialog > field label (card) |  |
| `payCardApprovalRequired` | Card approval number (required) | Namba ya idhini ya kadi (lazima) | where: Offline payment / debt payment > field label |  |
| `paySkip` | Skip | Ruka | where: Tender reference dialog > button (card only) |  |
| `paySplitEnterAmounts` | Enter the amount for each payment type. | Weka kiasi kwa kila aina ya malipo. | where: Split bill > problem line |  |
| `paySplitOnlyCashChange` | Only cash gives change. Card, mobile, cheque and complimentary together cannot be more than {due}. | Taslimu pekee ndiyo hutoa chenji. Kadi, simu, hundi na bure kwa pamoja haviwezi kuzidi {due}. | where: Split bill > problem line |  |
| `paySplitStillToPay` | Still to pay: {amount}. | Bado kulipa: {amount}. | where: Split bill > problem line |  |
| `paySplitRest` | Rest | Kilichobaki | where: Split bill > small button filling the rest into this payment type | UNSURE: 'Kilichobaki' is long for the small TextButton beside each split row (English 'Rest'); alt 'Baki' |
| `paySplitTitle` | Split the bill | Gawanya bili | where: Split bill dialog > title |  |
| `paySplitAmountDue` | Amount due ({currency}) | Kiasi cha kulipa ({currency}) | where: Split bill dialog > first summary row |  |
| `paySplitEntered` | Entered | Kilichowekwa | where: Split bill dialog > summary row |  |
| `payChangeCash` | Change (cash) | Chenji (taslimu) | where: Split bill / offline payment > summary row |  |
| `pendingCannotReach` | Cannot reach the ERP to check. Try again when the connection is back. | Imeshindikana kufikia ERP kuhakiki. Jaribu tena muunganisho ukirudi. | where: Unfinished sale > toast when the check cannot reach the server |  |
| `pendingStillGoing` | That sale is still going through. Give it a moment, then check again. | Mauzo hayo bado yanapita. Subiri kidogo, kisha hakiki tena. | where: Unfinished sale > toast while an attempt is in flight |  |
| `pendingWentThroughAs` | That sale went through as {invoice}. Nothing more to do. | Mauzo hayo yamepita kama {invoice}. Hakuna kingine cha kufanya. | where: Unfinished sale > toast when the server has it; invoice = receipt number |  |
| `pendingWentThrough` | That sale went through as a receipt. Nothing more to do. | Mauzo hayo yamepita na risiti imetolewa. Hakuna kingine cha kufanya. | where: Unfinished sale > toast when the server has it (no number) |  |
| `pendingDiscarded` | Discarded — nothing was charged. | Yameondolewa — hakuna pesa iliyotozwa. | where: Unfinished sale > toast after Discard |  |
| `pendingSettled` | That sale is settled — here is the receipt. | Mauzo hayo yamekamilika — hii hapa risiti. | where: Unfinished sale > toast after completing it |  |
| `pendingStillNoAnswer` | Still no answer from the ERP. Check the connection and try again. | Bado hakuna jibu kutoka ERP. Angalia muunganisho kisha jaribu tena. | where: Unfinished sale > toast when completing gets no answer |  |
| `pendingBasketTooOld` | That basket is too old to complete. Nothing was charged — ring it again. | Kikapu hicho ni cha zamani mno kukamilishwa. Hakuna pesa iliyotozwa — anza mauzo upya. | where: Unfinished sale > toast on a stale replay |  |
| `pendingAbandonDetail` | Sale of {amount} started {at}. | Mauzo ya {amount} yaliyoanza {at}. | where: Manager approval dialog > detail when leaving a sale unresolved; at = date and time |  |
| `pendingNotApproved` | Not approved — the sale is still unresolved. | Haijaidhinishwa — mauzo bado hayajatatuliwa. | where: Unfinished sale > toast when the manager did not approve |  |
| `pendingLeftUnresolved` | Left unresolved. Check Today's sales before ringing it again. | Yameachwa bila kutatuliwa. Angalia Mauzo ya leo kabla ya kuyaingiza tena. | where: Unfinished sale > toast after leaving it unresolved | UNSURE: 'Mauzo ya leo' must match whatever the Today's sales screen is called in Swahili |
| `pendingLeftUnresolvedBy` | Left unresolved, approved by {name}. Check Today's sales before ringing it again. | Yameachwa bila kutatuliwa, imeidhinishwa na {name}. Angalia Mauzo ya leo kabla ya kuyaingiza tena. | where: Unfinished sale > toast after leaving it unresolved with a manager | UNSURE: same as pendingLeftUnresolved (Today's sales menu name) |
| `pendingTitle` | Unfinished sale | Mauzo ambayo hayajakamilika | where: Unfinished sale dialog > title | UNSURE: 'Mauzo ambayo hayajakamilika' is long for a dialog title; alt 'Mauzo yaliyokatizwa' |
| `pendingBody` | A sale of {amount} started at {at} was interrupted before we knew whether it went through. | Mauzo ya {amount} yaliyoanza {at} yalikatizwa kabla hatujajua kama yamepita. | where: Unfinished sale dialog > text; at = date and time |  |
| `pendingLeaveUnresolvedEllipsis` | Leave unresolved… | Acha bila kutatua… | where: Unfinished sale dialog > button |  |
| `pendingNotNow` | Not now | Si sasa | where: Unfinished sale dialog > button and its explanation |  |
| `pendingCheckSale` | Check sale | Hakiki mauzo | where: Unfinished sale dialog > button and its explanation |  |
| `pendingCheckSaleWhat` | asks the ERP what happened. This only reads — it charges nothing and it decides nothing. | inauliza ERP kilichotokea. Inasoma tu — haitozi pesa na haiamui chochote. | where: Unfinished sale dialog > explanation after 'Check sale — ' (starts lower case) |  |
| `pendingNotNowWhat` | leaves the question open. The till stays blocked until it is settled. | inaacha swali wazi. Kaunta inabaki imezuiwa hadi litatuliwe. | where: Unfinished sale dialog > explanation after 'Not now — ' (starts lower case) | UNSURE: 'Kaunta inabaki imezuiwa' (till stays blocked) |
| `pendingLeaveUnresolved` | Leave unresolved | Acha bila kutatua | where: Unfinished sale dialog > explanation heading |  |
| `pendingLeaveUnresolvedWhat` | gives up without an answer. Needs a manager, and is recorded on the ERP. | inaacha bila jibu. Inahitaji meneja, na inarekodiwa kwenye ERP. | where: Unfinished sale dialog > explanation after 'Leave unresolved — ' (starts lower case) |  |
| `pendingNothingRecorded` | Nothing was recorded | Hakuna kilichorekodiwa | where: Never-posted dialog > title |  |
| `pendingNeverPostedBody` | The ERP has no sale under this reference, so the customer was not charged. The basket ({amount}) is still here. | ERP haina mauzo yenye kumbukumbu hii, kwa hiyo mteja hakutozwa. Kikapu ({amount}) bado kipo hapa. | where: Never-posted dialog > text |  |
| `pendingCompleteAdvice` | Complete it now — this is the safe option. It is sent under the same reference, so even if the first attempt lands this second, you get that same receipt back, never a second charge. | Kamilisha sasa — hili ndilo chaguo salama. Yanatumwa kwa kumbukumbu ileile, kwa hiyo hata jaribio la kwanza likifika sasa hivi, utapata risiti ileile, mteja hatatozwa mara ya pili. | where: Never-posted dialog > advice |  |
| `pendingDiscardAdvice` | Discard if the customer has left or no longer wants it. | Ondoa kama mteja ameondoka au hayataki tena. | where: Never-posted dialog > advice |  |
| `pendingDiscard` | Discard | Ondoa | where: Never-posted dialog > button |  |
| `pendingComplete` | Complete the sale | Kamilisha mauzo | where: Never-posted dialog > button |  |
| `offPayCannotSell` | Cannot sell this offline | Haiwezekani kuuza hii nje ya mtandao | where: Offline payment > blocked dialog title |  |
| `offPaySwitchWalkIn` | Switch to walk-in | Badili kwa mteja wa papo hapo | where: Offline payment > blocked dialog > button |  |
| `offPayEarlierUnconfirmed` | An earlier sale is still unconfirmed | Mauzo ya awali bado hayajathibitishwa | where: Offline payment > earlier-sale dialog title |  |
| `offPayEarlierBody` | A sale of {amount} at {time} got no answer from the server before the connection dropped. It is checked when the server is back.<br><br>If the customer already paid for it, do not ring it again. | Mauzo ya {amount} saa {time} hayakupata jibu kutoka seva kabla muunganisho haujakatika. Yatahakikiwa seva ikirudi.<br><br>Kama mteja alishayalipia, usiyaingize tena. | where: Offline payment > earlier-sale dialog text; time = HH:mm |  |
| `offPayNewSale` | This is a new sale | Haya ni mauzo mapya | where: Offline payment > earlier-sale dialog > button |  |
| `offPayEnterReference` | Enter the {what}. | Weka {what}. | where: Offline payment > problem line; what = reference name e.g. 'mobile money reference' | UNSURE: {what} comes from offlineReferenceLabel (offline_sale.dart, not this group) and stays English until that file is converted |
| `offPayAgeBody` | Confirm you have checked the customer meets the minimum age. Offline, the age check cannot be overridden. | Thibitisha kwamba umehakiki mteja amefikia umri unaotakiwa. Nje ya mtandao, ukaguzi wa umri hauwezi kurukwa. | where: Offline payment > age check dialog text |  |
| `offPayStoreFailed` | The sale could not be stored on this till, so it was not recorded. Try again. | Mauzo hayakuweza kuhifadhiwa kwenye kaunta hii, kwa hiyo hayajarekodiwa. Jaribu tena. | where: Offline payment > problem line |  |
| `offPayTitle` | Payment — OFFLINE | Malipo — NJE YA MTANDAO | where: Offline payment > header | UNSURE: 'NJE YA MTANDAO' in capitals; long beside the close button |
| `offPaySubtitle` | Kept on this till and sent to the ERP when the server is back. The receipt is marked OFFLINE. | Yanahifadhiwa kwenye kaunta hii na kutumwa ERP seva ikirudi. Risiti inaandikwa NJE YA MTANDAO. | where: Offline payment > text under the header | UNSURE: keeps the word OFFLINE because it describes the mark printed on the receipt; if the Swahili receipt prints another word, change this to match |
| `offPayAmount` | Amount | Kiasi | where: Offline payment > amount field label |  |
| `offPayMobileRefRequired` | Mobile money reference (required) | Kumbukumbu ya pesa kwa simu (lazima) | where: Offline payment > reference field label |  |
| `offPayRef` | Ref {ref} | Kumb. {ref} | where: Offline payment > tender list > reference under a payment | UNSURE: 'Kumb.' as short for Kumbukumbu |
| `offPayAddSplit` | Add payment (split) | Ongeza malipo (gawanya) | where: Offline payment > button |  |
| `offPaySaving` | Saving the sale… | Inahifadhi mauzo… | where: Offline payment > pay button while saving |  |
| `offPayComplete` | Complete offline sale | Kamilisha mauzo nje ya mtandao | where: Offline payment > pay button |  |
| `acctLoadingBalance` | Loading balance… | Inapakia salio… | where: Customer account strip > while loading |  |
| `acctTakePayment` | Take payment | Pokea malipo | where: Customer account strip / account dialog / debt payment > button |  |
| `acctOwes` | Owes | Anadaiwa | where: Customer account figures > label |  |
| `acctOverdue` | Overdue | Imechelewa | where: Customer account figures > label (overdue amount) | UNSURE: 'Imechelewa' for the overdue amount; alt 'Deni lililochelewa' (longer) |
| `acctLimit` | Limit | Kikomo | where: Customer account figures > label (credit limit) |  |
| `acctNoneSet` | none set | hakijawekwa | where: Customer account figures > credit limit value when none |  |
| `acctAvailable` | Available | Kinachopatikana | where: Customer account figures > label (credit still available) | UNSURE: 'Kinachopatikana' for credit still available; alt 'Kilichobaki' |
| `acctOnHoldBadge` | ON HOLD | IMESIMAMISHWA | where: Customer account figures > badge (capitals) | UNSURE: 'IMESIMAMISHWA' for an account on hold; alt 'IMEZUIWA' |
| `acctChooseNamed` | Choose a named customer to see their account. | Chagua mteja mwenye jina ili kuona akaunti yake. | where: Customer account > toast |  |
| `acctTitle` | Customer account | Akaunti ya mteja | where: Customer account dialog > title when the customer has no name |  |
| `acctOnHoldReason` | On hold: {reason} | Imesimamishwa: {reason} | where: Customer account dialog > hold reason; reason = server text |  |
| `acctOpenShift` | Open a shift to take a payment. | Fungua zamu ili kupokea malipo. | where: Customer account dialog / debt payment > note |  |
| `acctPaymentRecorded` | Payment {number} recorded. {customer} now owes {amount}. | Malipo {number} yamerekodiwa. {customer} sasa anadaiwa {amount}. | where: Debt payment > toast after recording; customer = name or 'The customer' |  |
| `acctTheCustomer` | The customer | Mteja | where: Debt payment toast > stands in for a customer with no name |  |
| `acctNoPrinter` | No receipt printer set — configure one in Setup. | Hakuna printa ya risiti — weka moja kwenye Mipangilio. | where: Debt payment > toast when no printer | UNSURE: 'Setup' rendered as 'Mipangilio' - must match the Swahili name of the Setup screen |
| `acctPrintFailed` | Could not print the payment receipt. | Imeshindikana kuchapisha risiti ya malipo. | where: Debt payment > toast when printing failed |  |
| `acctAmbiguous` | No answer from the ERP, so we cannot tell whether this payment was recorded. Press Take payment again — it is safe, it will not be recorded twice. | Hakuna jibu kutoka ERP, kwa hiyo hatujui kama malipo haya yamerekodiwa. Bonyeza Pokea malipo tena — ni salama, hayatarekodiwa mara mbili. | where: Debt payment dialog > error when the outcome is unknown |  |
| `acctDebtTitle` | Take a debt payment | Pokea malipo ya deni | where: Debt payment dialog > title |  |
| `acctAmountPaid` | Amount paid ({currency}) | Kiasi kilicholipwa ({currency}) | where: Debt payment dialog > amount field label |  |
| `acctClearsOldest` | The payment clears the oldest unpaid invoices first. Anything over what is owed stays on the account as credit. | Malipo yanalipa kwanza ankara za zamani zaidi ambazo hazijalipwa. Kinachozidi deni kinabaki kwenye akaunti kama salio la mteja. | where: Debt payment dialog > note | UNSURE: 'invoices' rendered as 'ankara'; 'as credit' rendered as 'kama salio la mteja' |

### Supermarket and pharmacy registers, pickers, add product, dashboard, keypads (150)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `uiSlowConnection` | Slow connection — still waiting for the ERP… | Mtandao uko polepole — bado tunasubiri ERP… | where: Register/payment > slow-wait hint under a busy action |  |
| `uiBranchFallback` | Using branch {branch} — we couldn't confirm your usual branch. Check this is correct before selling. | Unatumia tawi {branch} — hatukuweza kuthibitisha tawi lako la kawaida. Hakikisha ni sahihi kabla ya kuuza. | where: Register top > amber branch-fallback strip |  |
| `uiDismiss` | Dismiss | Ondoa | where: Amber notice strip > close button tooltip |  |
| `uiPinEnterYourPin` | Enter your PIN | Weka PIN yako | where: Waiter PIN pad > prompt under the name |  |
| `uiPinDigitsEntered` | {count} of 4 digits entered | Tarakimu {count} kati ya 4 zimewekwa | where: Waiter PIN pad > screen-reader label of the four dots | UNSURE: Screen-reader text; "tarakimu" = digits. |
| `uiPinUsePassword` | Use password instead | Tumia nenosiri badala yake | where: Waiter PIN pad > button |  |
| `uiCategoryAll` | All | Zote | where: Register > category buttons > first button (all categories) |  |
| `uiKeyBackspace` | Backspace | Futa nyuma | where: On-screen keyboard > backspace key (screen-reader label) |  |
| `uiKeyLetters` | Letters | Herufi | where: On-screen keyboard > back-to-letters key (screen-reader label) |  |
| `uiKeyShift` | Shift | Herufi kubwa | where: On-screen keyboard > shift key (screen-reader label) | UNSURE: Screen-reader label for the shift key; "Herufi kubwa" (capital letters). |
| `uiKeySymbols` | Symbols | Alama | where: On-screen keyboard > symbols key (screen-reader label) |  |
| `uiKeySpace` | Space | Nafasi | where: On-screen keyboard > space bar (screen-reader label) |  |
| `uiKeySpaceCap` | space | nafasi | where: On-screen keyboard > text on the space bar |  |
| `uiKeyEnter` | Enter | Ingiza | where: On-screen keyboard > default text on the Enter key | UNSURE: Enter key text = "Ingiza"; alternative "Endelea". |
| `regRestaurantOfflineTitle` | Restaurant orders need the server | Oda za mgahawa zinahitaji seva | where: Restaurant register while offline > heading |  |
| `regRestaurantOfflineBody` | Tables, kitchen and bar slips and bills are kept on the server, so they cannot be worked while the till is offline. Open orders are safe — nothing is lost — and are billed as usual once the till is back online. | Meza, oda za jikoni na baa, na bili zinahifadhiwa kwenye seva, kwa hiyo haziwezi kushughulikiwa kaunta ikiwa nje ya mtandao. Oda zilizo wazi ziko salama — hakuna kinachopotea — na zitapigiwa bili kama kawaida kaunta ikirudi mtandaoni. | where: Restaurant register while offline > explanation |  |
| `regUseQuickSale` | Use the quick-sale register | Tumia kaunta ya mauzo ya haraka | where: Restaurant register while offline > button |  |
| `regRestaurantOnlyOffline` | This till runs the restaurant only, so it cannot sell until it is back online. | Kaunta hii ni ya mgahawa tu, kwa hiyo haiwezi kuuza hadi irudi mtandaoni. | where: Restaurant register while offline > note when there is no quick-sale register |  |
| `regChipSession` | Session | Zamu | where: Register top bar > session chip label |  |
| `regChipWaiter` | Waiter | Mhudumu | where: Register top bar > waiter chip label |  |
| `regChipOrdersOnly` | Orders only | Oda tu | where: Register top bar > waiter chip value |  |
| `regChipKitchenPrinter` | Kitchen printer | Printa ya jikoni | where: Register top bar > kitchen-printer chip label |  |
| `regChipPrintsSlips` | Prints slips | Inachapisha oda | where: Register top bar > kitchen-printer chip value | UNSURE: English "Prints slips" (kitchen order slips). "Inachapisha oda" is short; alternative "Inachapisha tiketi za oda". |
| `regSessionMenu` | Session menu | Menyu ya zamu | where: Register top bar > menu button tooltip |  |
| `regFinishBeforeSwitch` | Finish or clear the current sale before switching mode. | Maliza au futa mauzo ya sasa kabla ya kubadilisha aina ya kaunta. | where: Register top bar > toast when switching mode with a basket | UNSURE: "mode" (supermarket / pharmacy / restaurant register) rendered as "aina ya kaunta"; alternative "hali" or "mfumo". |
| `regChangeMode` | Change mode | Badilisha aina ya kaunta | where: Register top bar (narrow) > mode menu tooltip | UNSURE: Same "mode" wording as regFinishBeforeSwitch. |
| `regSellBy` | Sell by | Uza kwa | where: Unit picker > title |  |
| `regUnitBase` | {code} · base unit | {code} · kipimo cha msingi | where: Unit picker > subtitle of the base unit |  |
| `regUnitPerPack` | {code} · {factor} per pack | {code} · {factor} kwa pakiti | where: Unit picker > subtitle of a pack unit | UNSURE: "pack" = "pakiti"; alternative "kifurushi". |
| `regOfflineWalkInOnly` | Offline sales are for the walk-in customer only. | Mauzo nje ya mtandao ni kwa mteja wa papo hapo tu. | where: Customer picker > toast when offline |  |
| `regPricesNotUpdated` | Couldn't update prices for {name} — check the connection. The sale will be charged at their price. | Imeshindikana kubadilisha bei za {name} — angalia muunganisho. Mauzo yatatozwa kwa bei yake. | where: Customer picker > toast when re-pricing fails |  |
| `regCustomer` | Customer | Mteja | where: Customer picker title; register customer chip label |  |
| `regCustomerSearchHint` | Search name / code / phone… | Tafuta jina / namba / simu… | where: Customer picker > search box hint | UNSURE: "code" (customer code) rendered as "namba". |
| `regCodeWalkIn` | {code} · Walk-in | {code} · Papo hapo | where: Customer picker > subtitle of the walk-in customer |  |
| `dashMobileMoney` | Mobile money | Pesa kwa simu | where: Sales dashboard > by payment type > mobile money row |  |
| `dashTitle` | Sales dashboard | Dashibodi ya mauzo | where: Sales dashboard > title |  |
| `dashTitleBranch` | Sales dashboard · {branch} | Dashibodi ya mauzo · {branch} | where: Sales dashboard > title with the branch |  |
| `dashToday` | Today | Leo | where: Sales dashboard > range button |  |
| `dashYesterday` | Yesterday | Jana | where: Sales dashboard > range button |  |
| `dashLast7Days` | Last 7 days | Siku 7 zilizopita | where: Sales dashboard > range button |  |
| `dashThisMonth` | This month | Mwezi huu | where: Sales dashboard > range button |  |
| `dashChooseDates` | Choose dates… | Chagua tarehe… | where: Sales dashboard > range button |  |
| `dashNoSales` | No sales in these dates. | Hakuna mauzo katika tarehe hizi. | where: Sales dashboard > empty state |  |
| `dashSalesCurrency` | Sales ({currency}) | Mauzo ({currency}) | where: Sales dashboard > totals tile |  |
| `dashNumberOfSales` | Number of sales | Idadi ya mauzo | where: Sales dashboard > totals tile |  |
| `dashAverageSale` | Average sale | Wastani wa mauzo | where: Sales dashboard > totals tile |  |
| `dashByDay` | By day | Kwa siku | where: Sales dashboard > card title |  |
| `dashDaySales` | {count} sales | mauzo {count} | where: Sales dashboard > by day > note beside a day | UNSURE: English always says "sales" (no plural rule), kept identical. |
| `dashByPaymentType` | By payment type | Kwa aina ya malipo | where: Sales dashboard > card title |  |
| `dashByDepartment` | By department | Kwa idara | where: Sales dashboard > card title |  |
| `dashDeptItems` | {count} items | bidhaa {count} | where: Sales dashboard > by department > note beside a department |  |
| `addProdUnroutedProblem` | "{department}" will print at the default station until a manager sets it in Restaurant Setup ({error}) | "{department}" itachapishwa kwenye kituo cha kawaida hadi meneja aiweke kwenye Restaurant Setup ({error}) | where: Add product > problems after saving > clause: department station not saved |  |
| `addProdNoPriceListProblem` | no price list was found, so it has no price yet | hakuna orodha ya bei iliyopatikana, kwa hiyo bado haina bei | where: Add product > problems after saving > clause |  |
| `addProdPriceNotSaved` | the price was not saved ({error}) | bei haikuhifadhiwa ({error}) | where: Add product > problems after saving > clause |  |
| `addProdBarcodeNotSaved` | the barcode was not saved ({error}) | barcode haikuhifadhiwa ({error}) | where: Add product > problems after saving > clause |  |
| `addProdWasAdded` | {name} was added | {name} imeongezwa | where: Add product > problems dialog > title |  |
| `addProdProblemsBody` | But {problems}. Fix it in the ERP under Products. | Lakini {problems}. Rekebisha kwenye ERP chini ya Products. | where: Add product > problems dialog > body; {problems} is the clauses joined | UNSURE: Body is built from clauses (addProdUnroutedProblem, addProdNoPriceListProblem, addProdPriceNotSaved, addProdBarcodeNotSaved) joined with addProdProblemsJoin, as the English code does; the clauses start lower case. "Products" / "Restaurant Setup" kept as the ERP screen names. |
| `addProdProblemsJoin` | , and  | , na  | where: Add product > problems dialog > joins two clauses |  |
| `addProdDefaultStation` | the default station | kituo cha kawaida | where: Add product > prints-at note > when no default station is known |  |
| `addProdNoDeptPrintsAt` | No department: orders print at {station}. | Hakuna idara: oda zinachapishwa kwenye {station}. | where: Add product > prints-at note when no department is typed |  |
| `addProdOrdersPrintAt` | Orders print at {station}, like the rest of this department. To change it, use Restaurant Setup in the ERP. | Oda zinachapishwa kwenye {station}, kama bidhaa nyingine za idara hii. Kubadilisha, tumia Restaurant Setup kwenye ERP. | where: Add product > prints-at note for a routed department |  |
| `addProdPrintsAt` | Prints at | Inachapishwa kwenye | where: Add product > station chips label | UNSURE: "Prints at" (station chips) = "Inachapishwa kwenye"; alternative "Chapisha kwenye". |
| `addProdNewDeptChoose` | A new department: choose where its orders print. | Idara mpya: chagua mahali oda zake zitachapishwa. | where: Add product > note under the station chips |  |
| `addProdNoPriceListNote` | No price list in the ERP: the product is added without a price. | Hakuna orodha ya bei kwenye ERP: bidhaa itaongezwa bila bei. | where: Add product > note under the price |  |
| `addProdPriceVatIncluded` | Selling price in {currency}, VAT included. | Bei ya kuuza kwa {currency}, VAT imejumuishwa. | where: Add product > note under the price |  |
| `addProdPriceBeforeVat` | Selling price in {currency}, before VAT. | Bei ya kuuza kwa {currency}, kabla ya VAT. | where: Add product > note under the price |  |
| `addProdTitle` | Add a product | Ongeza bidhaa | where: Add product > dialog title |  |
| `addProdName` | Name | Jina | where: Add product > field label |  |
| `addProdSellingPrice` | Selling price | Bei ya kuuza | where: Add product > field label |  |
| `addProdDepartment` | Department | Idara | where: Add product > field label |  |
| `addProdDepartmentHint` | e.g. Drinks | mf. Vinywaji | where: Add product > department field hint |  |
| `addProdSoldBy` | Sold by | Inauzwa kwa | where: Add product > unit dropdown label |  |
| `addProdChargeVat` | Charge VAT | Toza VAT | where: Add product > switch |  |
| `addProdStandardRate` | Standard rate | Kiwango cha kawaida | where: Add product > VAT switch subtitle when on |  |
| `addProdExempt` | Exempt | Imesamehewa | where: Add product > VAT switch subtitle when off | UNSURE: "Exempt" (VAT) = "Imesamehewa"; alternative "Haina VAT". |
| `addProdTrackStock` | Track stock | Fuatilia stoku | where: Add product > switch |  |
| `addProdTrackStockHint` | Turn off for services or items made to order | Zima kwa huduma au bidhaa zinazotengenezwa kwa oda | where: Add product > stock switch subtitle |  |
| `addProdBarcodeOptional` | Barcode (optional) | Barcode (si lazima) | where: Add product > field label |  |
| `addProdCodeOptional` | Code (optional) | Namba ya bidhaa (si lazima) | where: Add product > field label | UNSURE: "Code" rendered as "Namba ya bidhaa"; "Kodi" avoided (tax). |
| `addProdCodeHint` | Left blank, the ERP numbers it | Ukiacha wazi, ERP itaweka namba | where: Add product > code field hint |  |
| `addProdAddProduct` | Add product | Ongeza bidhaa | where: Add product > save button |  |
| `regOnlySoldIn` | {name} is only sold in {unit}. | {name} inauzwa kwa {unit} tu. | where: Register > toast when a line has no other unit |  |
| `regPriceEmbedded` | Price-embedded labels aren't supported yet — enter {name} manually. | Lebo zenye bei ndani bado hazitumiki — weka {name} kwa mkono. | where: Register > toast after scanning a price label |  |
| `regNoMatch` | No match for "{query}". | Hakuna kinacholingana na "{query}". | where: Register > toast when a scan or search finds nothing |  |
| `regOutOfStockTag` | out of stock | imeisha | where: Register > red tag on a basket line |  |
| `regOnlyLeft` | only {qty} left | zimebaki {qty} tu | where: Register > red tag on a basket line; {qty} is the quantity with its unit |  |
| `regAddItemFirst` | Add an item first. | Ongeza bidhaa kwanza. | where: Register > toast on Pay / Qty with an empty basket |  |
| `regSelectCustomer` | Select customer | Chagua mteja | where: Register > customer chip when none is chosen |  |
| `regWalkIn` | Walk-in | Mteja wa papo hapo | where: Register > patient chip / sales on hold > the walk-in customer |  |
| `regTotalCurrency` | Total ({currency}) | Jumla ({currency}) | where: Pharmacy register > totals |  |
| `regPreviewNote` | preview — ERP is authoritative | makadirio — ERP ndiyo sahihi | where: Register > note under the total | UNSURE: "preview — ERP is authoritative" = "makadirio — ERP ndiyo sahihi" (estimate, the ERP is right). Alternative "awali — ERP ndiyo ya mwisho". |
| `regPayKey` | PAY  ·  F12 | LIPA  ·  F12 | where: Register > pay button with its key |  |
| `regPay` | PAY | LIPA | where: Register > pay button |  |
| `pharmNoUsableUnit` | {name}: no usable unit. | {name}: hakuna kipimo kinachotumika. | where: Pharmacy register > toast |  |
| `pharmSearchHintKeys` | Scan or search a drug…  (F2) | Skani au tafuta dawa…  (F2) | where: Pharmacy register > search box hint (keyboard till) |  |
| `pharmSearchHint` | Scan or search a drug… | Skani au tafuta dawa… | where: Pharmacy register > search box hint |  |
| `pharmPatient` | Patient | Mgonjwa | where: Pharmacy register > patient chip label |  |
| `pharmPrescriber` | Prescriber | Daktari | where: Pharmacy register > prescriber field hint | UNSURE: Glossary: Prescriber = Daktari. |
| `pharmRxNo` | Rx # | Cheti # | where: Pharmacy register > prescription number field hint (narrow) | UNSURE: "Rx #" in a 110-130 px field; "Cheti #" (prescription number). Alternative keep "Rx #". |
| `pharmEmpty` | Scan or search to dispense | Skani au tafuta ili kutoa dawa | where: Pharmacy register > empty basket |  |
| `pharmItems` | Items | Bidhaa | where: Pharmacy register > totals row |  |
| `pharmLines` | Lines | Mistari | where: Pharmacy register > totals row |  |
| `regNothingInCategory` | Nothing in {category} yet. | Bado hakuna bidhaa kwenye {category}. | where: Register > toast after tapping an empty category |  |
| `regNoUsableUnitConfigured` | {name}: no usable unit configured. | {name}: hakuna kipimo kinachotumika kilichowekwa. | where: Register > toast |  |
| `regSelectLineFirst` | Select a line first. | Chagua mstari kwanza. | where: Register > toast |  |
| `regNoDiscountOffline` | Discounts cannot be given while the till is offline. | Punguzo haliwezi kutolewa kaunta ikiwa nje ya mtandao. | where: Register > toast |  |
| `regHoldFailed` | Couldn't put this sale on hold on this till. Finish it or remove it. | Imeshindikana kuweka mauzo haya kando kwenye kaunta hii. Yamalize au uyafute. | where: Register > toast when hold fails |  |
| `regOnHold` | Sale on hold. Use Recall when the customer is back. | Mauzo yamewekwa kando. Bonyeza Rudisha mteja akirudi. | where: Register > toast after hold | UNSURE: Refers to the Recall button by its Swahili name "Rudisha"; keep in step with regRecall. |
| `regHoldOrFinishFirst` | Hold or finish the current sale first. | Weka kando au maliza mauzo ya sasa kwanza. | where: Register > toast on Recall with a basket |  |
| `regNoSalesOnHold` | No sales on hold. | Hakuna mauzo yaliyowekwa kando. | where: Register > toast on Recall |  |
| `regItemsNotRestored` | {count} item(s) could not be restored — their unit is no longer set up. Scan them again. | Bidhaa {count} hazikuweza kurudishwa — kipimo chake hakipo tena. Ziskani tena. | where: Register > toast after Recall | UNSURE: English keeps "item(s)" (no plural rule); Swahili "Bidhaa {count}" works for any number. "Ziskani" = scan them. |
| `regKeyQty` | Qty | Idadi | where: Register > F-key legend; grid column |  |
| `regKeyUnit` | Unit | Kipimo | where: Register > F-key legend; grid column |  |
| `regKeyVoidLine` | Void line | Futa mstari | where: Register > F-key legend |  |
| `regHold` | Hold | Weka kando | where: Register > hold button; F-key legend | UNSURE: "Weka kando" on a half-width button next to Recall + key cap F9; check it fits. |
| `regRecall` | Recall | Rudisha | where: Register > recall button; F-key legend | UNSURE: "Recall" (bring back a held sale) = "Rudisha"; could be confused with Rejesha (return). Alternative "Endelea" (glossary Resume) or "Fungua". |
| `regRecallCount` | Recall ({count}) | Rudisha ({count}) | where: Register > recall button with the number on hold | UNSURE: Same as regRecall. |
| `regKeyPay` | Pay | Lipa | where: Register > F-key legend |  |
| `regHideNumberPad` | Hide the number pad | Ficha vitufe vya namba | where: Phone register > number pad button tooltip |  |
| `regNumberPad` | Number pad | Vitufe vya namba | where: Phone register > number pad button tooltip |  |
| `regPayLines` | PAY · {count} lines | LIPA · mistari {count} | where: Phone register > pay button |  |
| `regDiscLabel` | Disc  | Punguzo  | where: Phone register > discount chip label (keep the trailing space) |  |
| `regUndoVoid` | Undo void | Rudisha mstari | where: Phone register > void box tooltip when voided | UNSURE: "Undo void" = "Rudisha mstari" (bring the line back); alternative "Ondoa ufutaji". |
| `regVoid` | Void | Futa | where: Phone register > void box tooltip |  |
| `regSearchHintKeys` | Scan a barcode or search by code / name…  (F2) | Skani barcode au tafuta kwa namba / jina…  (F2) | where: Register > search box hint (keyboard till) |  |
| `regSearchHint` | Scan a barcode or search by code / name… | Skani barcode au tafuta kwa namba / jina… | where: Register > search box hint |  |
| `regColCode` | Code | Namba | where: Register grid > column heading (shown upper case) | UNSURE: "Code" (product code) rendered as "Namba"; "Kodi" avoided (means tax). |
| `regColItem` | Item | Bidhaa | where: Register grid > column heading (shown upper case) |  |
| `regColPrice` | Price | Bei | where: Register grid > column heading (shown upper case) |  |
| `regColDisc` | Disc | Punguzo | where: Register grid > column heading (shown upper case, narrow) | UNSURE: Column is 70-82 px and shown upper case: "PUNGUZO" at 11 px may be cut with an ellipsis. Alternative "PUNG." . |
| `regColTotal` | Total | Jumla | where: Register grid > column heading (shown upper case) |  |
| `regEmptyGrid` | Scan or search to add items | Skani au tafuta ili kuongeza bidhaa | where: Register > empty basket |  |
| `regNoPrice` | no price | hakuna bei | where: Register > search results > product with no price |  |
| `regOutOfStock` | Out of stock | Imeisha | where: Register > search results > stock hint |  |
| `regQtyAvailable` | {qty} available | {qty} zinapatikana | where: Register > search results > stock hint (server figure) |  |
| `regQtyInStock` | {qty} in stock | {qty} kwenye stoku | where: Register > search results > stock hint (shelf count) |  |
| `regSetDiscountFirst` | Set a discount on the line first. | Weka punguzo kwenye mstari kwanza. | where: Register > toast on Approve discount |  |
| `regDiscountApprovalDetail` | {name}: less {amount} {currency} | {name}: punguzo {amount} {currency} | where: Register > manager approval dialog > what is being approved |  |
| `regApprovedBy` | Approved by {name}. | Imeidhinishwa na {name}. | where: Register > toast after a discount approval |  |
| `regTotalCaps` | TOTAL ({currency}) | JUMLA ({currency}) | where: Register > total card heading |  |
| `regLinesItems` | {lines} lines · {items} items | mistari {lines} · bidhaa {items} | where: Register > total card > line and item count |  |
| `regQtyToggleKeys` | × Qty  F4 | × Idadi  F4 | where: Register > number pad target toggle (keyboard till) |  |
| `regQtyToggle` | × Qty | × Idadi | where: Register > number pad target toggle |  |
| `regDiscToggle` | − Disc | − Punguzo | where: Register > number pad target toggle | UNSURE: "− Punguzo" on a half-width toggle; check it fits. |
| `regDiscountApprovedBy` | Discount approved by {name} | Punguzo limeidhinishwa na {name} | where: Register > note under the toggle |  |
| `regApproveDiscount` | Approve discount… | Idhinisha punguzo… | where: Register > button under the toggle |  |
| `regSetQty` | Set qty | Weka idadi | where: Register > number pad apply button |  |
| `regSetDisc` | Set disc | Weka punguzo | where: Register > number pad apply button | UNSURE: "Weka punguzo" on a half-width button; check it fits. |
| `regSalesOnHold` | Sales on hold | Mauzo yaliyowekwa kando | where: Recall dialog > title |  |
| `regHeldAt` | {who} · held at {time} | {who} · imewekwa kando saa {time} | where: Recall dialog > row subtitle; {time} is HH:mm | UNSURE: "saa {time}" with a 24-hour HH:mm clock; a Swahili reader may expect Swahili time. Alternative "{who} · kando tangu {time}". |

### Sign-in, open shift, manager approval, sync, receipt screen, returns (178)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `shiftPickTillFirst` | Pick a till first. | Chagua kaunta kwanza. | where: Open shift screen > toast when Open session is pressed with no till picked |  |
| `shiftBusinessMode` | Business mode | Aina ya biashara | where: Open shift screen > section label above the mode cards |  |
| `shiftChooseTill` | Choose a till | Chagua kaunta | where: Open shift screen > section label above the till grid |  |
| `shiftNewTill` | New till | Kaunta mpya | where: Open shift screen > button and dialog title to create a till |  |
| `shiftOpenShiftTitle` | Open shift | Fungua zamu | where: Open shift screen > page title |  |
| `shiftSalesDashboard` | Sales dashboard | Muhtasari wa mauzo | where: Open shift screen > manager button to open the sales dashboard | UNSURE: "Dashboard" rendered as "Muhtasari wa mauzo" (sales summary); align with whatever the dashboard group uses for the dashboard screen title. |
| `shiftTodaysSales` | Today's sales | Mauzo ya leo | where: Open shift screen > manager button to open today's sales |  |
| `shiftSignOut` | Sign out | Toka | where: Open shift screen > tooltip on the sign-out icon |  |
| `shiftTillsOffline` | The till is offline, so the till list cannot be read. | Kaunta iko nje ya mtandao, kwa hiyo orodha ya kaunta haiwezi kusomwa. | where: Open shift screen > till grid message while offline |  |
| `shiftCouldNotLoadTills` | Could not load tills. | Imeshindwa kupakia kaunta. | where: Open shift screen > till grid message when the list failed |  |
| `shiftNoActiveTills` | No active tills on this branch yet. | Bado hakuna kaunta zinazotumika kwenye tawi hili. | where: Open shift screen > till grid empty message |  |
| `shiftTileYourShift` | {code} · Your shift | {code} · Zamu yako | where: Open shift screen > till tile subtitle when the till holds your own shift |  |
| `shiftOfflineNoTillYet` | No till has been used on this device yet, so an offline shift cannot be opened. Wait for the connection. | Bado hakuna kaunta iliyotumika kwenye kifaa hiki, kwa hiyo zamu ya nje ya mtandao haiwezi kufunguliwa. Subiri muunganisho urudi. | where: Open shift screen > offline shift note |  |
| `shiftOfflineTillNotAllowed` | {till} is not allowed to sell offline. Wait for the connection. | {till} hairuhusiwi kuuza nje ya mtandao. Subiri muunganisho urudi. | where: Open shift screen > offline shift note; till = till name |  |
| `shiftOfflineServerShiftOpen` | {till} has a shift open on the server ({holder}), so an offline shift cannot be opened on it. | {till} ina zamu iliyo wazi kwenye seva ({holder}), kwa hiyo zamu ya nje ya mtandao haiwezi kufunguliwa juu yake. | where: Open shift screen > offline shift note; holder = who holds the shift |  |
| `shiftResumeOfflineOn` | Resume your shift on {till} offline | Endelea na zamu yako kwenye {till} nje ya mtandao | where: Open shift screen > offline shift card title (own shift) |  |
| `shiftSellOfflineOn` | Sell offline on {till} | Uza nje ya mtandao kwenye {till} | where: Open shift screen > offline shift card title |  |
| `shiftResumeOfflineBody` | Your shift is still open on the server. Sales are kept on this till and added to that shift when the connection is back. | Zamu yako bado iko wazi kwenye seva. Mauzo yanahifadhiwa kwenye kaunta hii na kuongezwa kwenye zamu hiyo muunganisho ukirudi. | where: Open shift screen > offline shift card text (own shift) |  |
| `shiftSellOfflineBody` | Opens a provisional shift with the float below. Sales are kept on this till; the server creates the shift and posts them when the connection is back. | Inafungua zamu ya muda kwa pesa ya kuanzia iliyo hapa chini. Mauzo yanahifadhiwa kwenye kaunta hii; seva itaunda zamu na kuyaingiza muunganisho ukirudi. | where: Open shift screen > offline shift card text |  |
| `shiftResumeOffline` | Resume offline | Endelea nje ya mtandao | where: Open shift screen > offline shift card button (own shift) |  |
| `shiftOpenOfflineShift` | Open offline shift | Fungua zamu nje ya mtandao | where: Open shift screen > offline shift card button |  |
| `shiftSwitchOfflineAndOpen` | Switch to offline and open shift | Hamia nje ya mtandao, fungua zamu | where: Open shift screen > offline shift card button while still online | UNSURE: Button; Swahili is longer than English ("Hamia nje ya mtandao, fungua zamu"). Full-width-ish button, should fit. |
| `shiftOpeningFloat` | Opening float ({currency}) | Pesa ya kuanzia ({currency}) | where: Open shift screen > float field label |  |
| `shiftOpenSession` | Open session | Fungua zamu | where: Open shift screen > main button |  |
| `shiftYourShift` | Your shift | Zamu yako | where: Open shift screen > occupied-till dialog title (own shift, not loaded) |  |
| `shiftOwnShiftNotLoaded` | You have a shift open on {till}{since}, but we could not load it just now. Refresh and try again. | Una zamu iliyo wazi kwenye {till}{since}, lakini hatukuweza kuipakia sasa hivi. Onyesha upya ujaribu tena. | where: Open shift screen > occupied-till dialog; since = shiftSince text or empty |  |
| `shiftGotIt` | Got it | Sawa | where: Open shift screen > dialog button |  |
| `shiftTillInUse` | Till in use | Kaunta inatumika | where: Open shift screen > occupied-till dialog title |  |
| `shiftHeldByColleague` | {holder} has a shift open on {till}{since}. A shift only ends once the drawer is counted — that cashier can close it from their own sign-in, or an administrator can close it in the ERP. | {holder} ana zamu iliyo wazi kwenye {till}{since}. Zamu inaisha tu baada ya droo ya pesa kuhesabiwa — keshia huyo anaweza kuifunga akiingia kwa akaunti yake, au msimamizi wa mfumo anaweza kuifunga kwenye ERP. | where: Open shift screen > occupied-till dialog; since = shiftSince text or empty | UNSURE: "administrator" = "msimamizi wa mfumo" (system admin) to keep it apart from a shop supervisor "msimamizi". |
| `shiftStillOpenTitle` | Your shift is still open | Zamu yako bado iko wazi | where: Open shift screen > own-shift dialog title |  |
| `shiftStillOpenBody` | You already have a shift open on {till}{since}. Carry on where you left off, or count the drawer and close it. | Tayari una zamu iliyo wazi kwenye {till}{since}. Endelea ulipoishia, au hesabu droo ya pesa uifunge. | where: Open shift screen > own-shift dialog text; since = shiftSince text or empty |  |
| `shiftAskSupervisorToClose` | If you're not carrying on, ask a supervisor to close it for you. | Kama huendelei, mwombe msimamizi akufungie. | where: Open shift screen > own-shift dialog hint |  |
| `shiftCloseShift` | Close shift | Funga zamu | where: Open shift screen > dialog button |  |
| `shiftResumeShift` | Resume shift | Endelea na zamu | where: Open shift screen > own-shift dialog button |  |
| `shiftResumeFailedTitle` | Couldn't reopen your shift | Imeshindwa kufungua tena zamu yako | where: Open shift screen > resume-failed dialog title |  |
| `shiftResumeFailedBody` | Your shift on {till} is still open, so nothing has been lost. Ask a supervisor for POS session access, or count the drawer and close the shift. | Zamu yako kwenye {till} bado iko wazi, kwa hiyo hakuna kilichopotea. Mwombe msimamizi akupe ruhusa ya zamu za POS, au hesabu droo ya pesa ufunge zamu. | where: Open shift screen > resume-failed dialog text |  |
| `shiftNotNow` | Not now | Si sasa | where: Open shift screen > resume-failed dialog button |  |
| `shiftClosedTillFree` | Shift closed. The till is free again. | Zamu imefungwa. Kaunta iko huru tena. | where: Open shift screen > toast after closing an orphaned shift |  |
| `shiftSince` |  since {time} |  tangu {time} | where: Open shift screen > appended to the till name in the occupied-till dialogs (note the leading space); time = 09:14 or Aug 1, 09:14 | UNSURE: Glued into sentences as " tangu 09:14"; the earlier-day form uses DateFormat("MMM d") so the month name stays English (e.g. "tangu Aug 1, 09:14"). Lead may want a Swahili-aware date format. |
| `shiftTillName` | Till name | Jina la kaunta | where: Open shift screen > New till dialog field |  |
| `shiftCreate` | Create | Tengeneza | where: Open shift screen > New till dialog button | UNSURE: "Tengeneza" for Create (new till); alternative "Ongeza". |
| `shiftTillCreated` | Till created. | Kaunta imetengenezwa. | where: Open shift screen > toast after creating a till |  |
| `shiftCountDrawerFirst` | Count the drawer and enter the cash total. | Hesabu droo ya pesa kisha weka jumla ya taslimu. | where: Open shift screen > cash-up dialog toast when no count was entered |  |
| `shiftCloseYourShift` | Close your shift | Funga zamu yako | where: Open shift screen > cash-up dialog title |  |
| `shiftClosed` | Shift closed | Zamu imefungwa | where: Open shift screen > cash-up dialog title after closing |  |
| `shiftCountCashIn` | Count the cash in the {till} drawer and enter the total. This is what the shift is settled against. | Hesabu taslimu iliyo kwenye droo ya {till} kisha weka jumla. Zamu inafungwa kwa kulinganisha na kiasi hiki. | where: Open shift screen > cash-up dialog text |  |
| `shiftCountedCash` | Counted cash ({currency}) | Pesa iliyohesabiwa ({currency}) | where: Open shift screen > cash-up dialog field label |  |
| `shiftExpected` | Expected | Inayotarajiwa | where: Open shift screen > cash-up result row |  |
| `shiftCounted` | Counted | Iliyohesabiwa | where: Open shift screen > cash-up result row |  |
| `shiftVariance` | Variance | Tofauti | where: Open shift screen > cash-up result row |  |
| `shiftSupervisorReconciles` | A supervisor reconciles the shift to post the variance. The till is free to use now. | Msimamizi atahakiki zamu ili kuingiza tofauti. Kaunta iko tayari kutumika sasa. | where: Open shift screen > cash-up result note | UNSURE: "atahakiki zamu ili kuingiza tofauti" for "reconciles ... to post the variance"; reviewer check wording. |
| `loginTapsLeft` | {count, plural, =1{1 more tap for Server setup.} other{{count} more taps for Server setup.}} | {count, plural, =1{Gusa mara 1 zaidi kufungua Mipangilio ya seva.} other{Gusa mara {count} zaidi kufungua Mipangilio ya seva.}} | where: Sign-in screen > toast while tapping the version line |  |
| `loginSignIn` | Sign in | Ingia | where: Sign-in screen > title, main button and keyboard Enter key on the password field |  |
| `loginEnter` | Enter | Ingiza | where: Sign-in screen > on-screen keyboard Enter key | UNSURE: On-screen keyboard Enter key: "Ingiza"; key is narrow, alternative "Sawa". |
| `loginWaiters` | Waiters | Wahudumu | where: Sign-in screen > waiter tiles heading |  |
| `loginTapYourName` | Tap your name, then enter your PIN or password. | Gusa jina lako, kisha weka PIN au nenosiri lako. | where: Sign-in screen > waiter tiles hint |  |
| `loginSearchWaiters` | Search waiters | Tafuta mhudumu | where: Sign-in screen > waiter search field hint |  |
| `loginSubtitle` | Open your till and start your shift. | Fungua kaunta yako uanze zamu yako. | where: Sign-in screen > subtitle under Sign in |  |
| `loginUsername` | Username | Jina la mtumiaji | where: Sign-in screen > field label |  |
| `loginPassword` | Password | Nenosiri | where: Sign-in screen > field label |  |
| `loginNoConnection` | No connection to the ERP | Hakuna muunganisho na ERP | where: Sign-in screen > offline sign-in box title |  |
| `loginOfflineHelp` | If you signed in on this till while it was online in the last 14 days, you can sign in offline and keep selling. Sales are kept on the till and sent once you sign in online again. | Kama uliingia kwenye kaunta hii ikiwa mtandaoni ndani ya siku 14 zilizopita, unaweza kuingia nje ya mtandao na kuendelea kuuza. Mauzo yanahifadhiwa kwenye kaunta na kutumwa utakapoingia mtandaoni tena. | where: Sign-in screen > offline sign-in box text |  |
| `loginSignInOffline` | Sign in offline | Ingia nje ya mtandao | where: Sign-in screen > offline sign-in button |  |
| `loginHideKeyboard` | Hide keyboard | Ficha kibodi | where: Sign-in screen > keyboard toggle |  |
| `loginShowKeyboard` | Show keyboard | Onyesha kibodi | where: Sign-in screen > keyboard toggle |  |
| `loginServerSetup` | Server setup | Mipangilio ya seva | where: Sign-in screen > link shown when the ERP cannot be reached |  |
| `loginAsideHeadline` | A fast, dependable till for every counter. | Kaunta ya haraka na ya kuaminika kwa kila biashara. | where: Sign-in screen > wide-screen side panel headline | UNSURE: "for every counter" rendered as "kwa kila biashara" (for every business) to avoid repeating kaunta. |
| `loginAsideTick1` | Fast, scanner-first checkout | Malipo ya haraka kwa kuskani bidhaa | where: Sign-in screen > side panel feature list | UNSURE: "scanner-first checkout" rendered loosely as "Malipo ya haraka kwa kuskani bidhaa". |
| `loginAsideTick2` | Multi-tender: cash, card, mobile money, cheque & split | Njia nyingi za malipo: taslimu, kadi, pesa kwa simu, hundi na kugawanya | where: Sign-in screen > side panel feature list |  |
| `loginAsideTick3` | Server-authoritative pricing, VAT & totals | Bei, VAT na jumla zinatoka kwenye seva | where: Sign-in screen > side panel feature list |  |
| `loginAsideTick4` | Reliable sales that ride out brief network blips | Mauzo yanaendelea hata mtandao ukikatika kwa muda mfupi | where: Sign-in screen > side panel feature list | UNSURE: "ride out brief network blips" rendered loosely ("continue even if the network drops briefly"). |
| `loginAsideTick5` | Built-in X-read, close, and Z-read reconcile | X-read, kufunga zamu na Z-read vimo ndani | where: Sign-in screen > side panel feature list | UNSURE: "X-read, kufunga zamu na Z-read vimo ndani" — loose; reviewer check. |
| `approvalEnterCredentials` | Enter the manager username and password. | Weka jina la mtumiaji na nenosiri la meneja. | where: Manager approval dialog > error when a field is empty |  |
| `approvalManagerUsername` | Manager username | Jina la mtumiaji la meneja | where: Manager approval dialog > field label |  |
| `approvalManagerPassword` | Manager password | Nenosiri la meneja | where: Manager approval dialog > field label |  |
| `approvalStaySignedIn` | You stay signed in — this only checks the manager’s authority for this one action. | Bado umeingia — hii inakagua tu ruhusa ya meneja kwa kitendo hiki kimoja. | where: Manager approval dialog > note under the fields |  |
| `approvalApprove` | Approve | Idhinisha | where: Manager approval dialog > main button |  |
| `syncAllOnServer` | All offline sales are on the server. | Mauzo yote ya nje ya mtandao yamefika kwenye seva. | where: Offline sales sheet > toast after Sync now |  |
| `syncStillWaiting` | {count} still waiting — the till keeps trying. | {count} bado yanasubiri — kaunta inaendelea kujaribu. | where: Offline sales sheet > toast after Sync now |  |
| `syncServerAnswers` | The server answers. | Seva inajibu. | where: Offline sales sheet > toast after Check the connection |  |
| `syncStillNoAnswer` | Still no answer from the server. | Bado seva haijibu. | where: Offline sales sheet > toast after Check the connection |  |
| `syncTitle` | Offline sales | Mauzo ya nje ya mtandao | where: Offline sales sheet > title |  |
| `syncTillIs` | Till is | Kaunta iko | where: Offline sales sheet > row label |  |
| `syncOfflineSinceManual` | OFFLINE since {when} (switched by a manager) | NJE YA MTANDAO tangu {when} (imehamishwa na meneja) | where: Offline sales sheet > Till is row value |  |
| `syncOfflineSinceNoConnection` | OFFLINE since {when} (no connection) | NJE YA MTANDAO tangu {when} (hakuna muunganisho) | where: Offline sales sheet > Till is row value |  |
| `syncOnline` | Online | Mtandaoni | where: Offline sales sheet > Till is row value |  |
| `syncWaitingToSync` | Waiting to sync | Inasubiri kusawazishwa | where: Offline sales sheet > row label |  |
| `syncSellingStops` | Offline selling stops | Kuuza nje ya mtandao kunasimama | where: Offline sales sheet > row label (value is a date/time) |  |
| `syncLastSync` | Last sync | Ilisawazishwa mwisho | where: Offline sales sheet > row label | UNSURE: "Ilisawazishwa mwisho" (last synced); alternative "Usawazishaji wa mwisho". |
| `syncLastProblem` | Last problem | Tatizo la mwisho | where: Offline sales sheet > row label |  |
| `syncPricesAsOf` | Prices as of | Bei zilisasishwa | where: Offline sales sheet > row label (value is a date/time) | UNSURE: Row label "Prices as of" rendered "Bei zilisasishwa" (prices updated), value is a date; 150 px label column. |
| `syncOfflineSelling` | Offline selling | Kuuza nje ya mtandao | where: Offline sales sheet > row label |  |
| `syncAllowedOnTill` | Allowed on this till | Kunaruhusiwa kwenye kaunta hii | where: Offline sales sheet > Offline selling row value |  |
| `syncNotAllowedOnTill` | Not allowed on this till | Hakuruhusiwi kwenye kaunta hii | where: Offline sales sheet > Offline selling row value |  |
| `syncStoredWith` | Sales stored with | Mauzo yamehifadhiwa kwa | where: Offline sales sheet > row label (value is the encryption name) | UNSURE: "Sales stored with" + encryption name: "Mauzo yamehifadhiwa kwa"; reviewer check. |
| `syncStoredSales` | Stored sales | Mauzo yaliyohifadhiwa | where: Offline sales sheet > row label |  |
| `syncCannotOpen` | Cannot be opened on this device (another Windows user, or the device key changed). Nothing is written over them. | Hayawezi kufunguliwa kwenye kifaa hiki (mtumiaji mwingine wa Windows, au ufunguo wa kifaa umebadilika). Hakuna kinachoandikwa juu yake. | where: Offline sales sheet > Stored sales row value |  |
| `syncHeldForManager` | Held for a manager | Yamezuiliwa kwa meneja | where: Offline sales sheet > section label | UNSURE: "Held" = "Yamezuiliwa" (held back); alternative "Yanasubiri meneja". |
| `syncHeldExplain` | The server did not post these. They are on the manager’s offline review list; nothing more to do on the till. | Seva haikuyaingiza haya. Yako kwenye orodha ya meneja ya kukagua mauzo ya nje ya mtandao; hakuna zaidi cha kufanya kwenye kaunta. | where: Offline sales sheet > held sales explanation |  |
| `syncDismiss` | Dismiss | Ondoa | where: Offline sales sheet > tooltip on a held sale |  |
| `syncCheckConnection` | Check the connection | Kagua muunganisho | where: Offline sales sheet > button |  |
| `syncBackOnlineNow` | Back online now | Rudi mtandaoni sasa | where: Offline sales sheet > button |  |
| `syncGoOffline` | Go offline | Hamia nje ya mtandao | where: Offline sales sheet > button |  |
| `syncRefreshingPrices` | Refreshing prices… | Inasasisha bei… | where: Offline sales sheet > button while busy |  |
| `syncRefreshPrices` | Refresh prices | Sasisha bei | where: Offline sales sheet > button |  |
| `syncSyncing` | Syncing… | Inasawazisha… | where: Offline sales sheet > button while busy |  |
| `syncSyncNow` | Sync now | Sawazisha sasa | where: Offline sales sheet > button |  |
| `offlineSwitchDetail` | The server is answering. Till {till} will sell offline until it answers quickly again. | Seva inajibu. Kaunta {till} itauza nje ya mtandao hadi seva ijibu haraka tena. | where: Offline strip / switch > manager approval detail when switching offline |  |
| `offlineNotSwitched` | Not switched — the till stays online. | Haijahamishwa — kaunta inabaki mtandaoni. | where: Offline strip / switch > toast |  |
| `offlineSwitched` | Offline. Sales are kept on this till and sent when the server is back. | Nje ya mtandao. Mauzo yanahifadhiwa kwenye kaunta hii na kutumwa seva ikirudi. | where: Offline strip / switch > toast after switching offline |  |
| `offlineTillNotAllowed` | This till is not allowed to sell offline. An administrator can allow it under POS › Tills. | Kaunta hii hairuhusiwi kuuza nje ya mtandao. Msimamizi wa mfumo anaweza kuiruhusu kwenye POS › Tills. | where: Offline strip / switch > toast; "POS › Tills" is the ERP web menu path (kept in English) |  |
| `offlineDetails` | Details | Maelezo | where: Offline strip / switch > button on the strip | UNSURE: "Details" = "Maelezo" (same word the glossary uses for Note); alternative "Zaidi". |
| `offlineBanner` | OFFLINE — sales are kept on this till until the server is back | NJE YA MTANDAO — mauzo yanahifadhiwa kwenye kaunta hii hadi seva irudi | where: Offline strip / switch > offline banner first line |  |
| `offlineBannerDetail` | {count} waiting to sync · prices as of {time} · cash, mobile money or card only — no discounts or refunds | {count} yanasubiri kusawazishwa · bei za {time} · taslimu, pesa kwa simu au kadi tu — hakuna punguzo wala kurejesha pesa | where: Offline strip / switch > offline banner second line; time = HH:mm | UNSURE: "prices as of {time}" rendered "bei za {time}"; time is HH:mm or a dash. |
| `offlineSellingStopsAt` | Offline selling stops at {time} unless the till reaches the server. | Kuuza nje ya mtandao kutasimama saa {time} kama kaunta haitafika kwenye seva. | where: Offline strip / switch > offline banner warning; time = HH:mm |  |
| `offlineSignedInOffline` | Signed in offline: sales are sent after the next online sign-in. | Umeingia nje ya mtandao: mauzo yatatumwa baada ya kuingia mtandaoni tena. | where: Offline strip / switch > offline banner line |  |
| `offlineServerBackSignIn` | The server is back. Finish this sale, then sign in online so the offline sales can be sent (by {time} at the latest). | Seva imerudi. Maliza mauzo haya, kisha ingia mtandaoni ili mauzo ya nje ya mtandao yatumwe (si zaidi ya saa {time}). | where: Offline strip / switch > offline banner line; time = HH:mm | UNSURE: "by {time} at the latest" rendered "si zaidi ya saa {time}". |
| `offlineServerBackReturn` | The server is back. Finish this sale — the till returns online after it (by {time} at the latest). | Seva imerudi. Maliza mauzo haya — kaunta itarudi mtandaoni baada yake (si zaidi ya saa {time}). | where: Offline strip / switch > offline banner line; time = HH:mm |  |
| `offlineSignInOnline` | Sign in online | Ingia mtandaoni | where: Offline strip / switch > offline banner button |  |
| `offlineNoConnection` | No connection to the ERP. | Hakuna muunganisho na ERP. | where: Offline strip / switch > no-connection strip title |  |
| `offlineSwitchPrompt` | Switch to offline to keep selling? Sales are kept on this till and sent when the connection is back. | Hamia nje ya mtandao ili uendelee kuuza? Mauzo yanahifadhiwa kwenye kaunta hii na kutumwa muunganisho ukirudi. | where: Offline strip / switch > no-connection strip text |  |
| `offlineTillNotSetUp` | This till is not set up to sell offline. Wait for the connection, or ask an administrator to allow offline selling for it. | Kaunta hii haijawekwa kuuza nje ya mtandao. Subiri muunganisho, au mwombe msimamizi wa mfumo airuhusu kuuza nje ya mtandao. | where: Offline strip / switch > no-connection strip text |  |
| `offlineSwitchToOffline` | Switch to offline | Hamia nje ya mtandao | where: Offline strip / switch > no-connection strip button |  |
| `offlineCannotOpen` | Offline sales on this device cannot be opened. Ask your supervisor. | Mauzo ya nje ya mtandao kwenye kifaa hiki hayawezi kufunguliwa. Muulize msimamizi wako. | where: Offline strip / switch > sync strip message |  |
| `offlineSending` | {count, plural, =1{Sending 1 offline sale…} other{Sending {count} offline sales…}} | {count, plural, =1{Inatuma mauzo 1 ya nje ya mtandao…} other{Inatuma mauzo {count} ya nje ya mtandao…}} | where: Offline strip / switch > sync strip message |  |
| `offlineWaiting` | {count, plural, =1{1 offline sale waiting to sync} other{{count} offline sales waiting to sync}} | {count, plural, =1{Mauzo 1 ya nje ya mtandao yanasubiri kusawazishwa} other{Mauzo {count} ya nje ya mtandao yanasubiri kusawazishwa}} | where: Offline strip / switch > sync strip message |  |
| `offlineWaitingError` | {count, plural, =1{1 offline sale waiting to sync — {error}} other{{count} offline sales waiting to sync — {error}}} | {count, plural, =1{Mauzo 1 ya nje ya mtandao yanasubiri kusawazishwa — {error}} other{Mauzo {count} ya nje ya mtandao yanasubiri kusawazishwa — {error}}} | where: Offline strip / switch > sync strip message with the last sync problem |  |
| `offlineHeld` | {count, plural, =1{1 offline sale was held for a manager to review} other{{count} offline sales were held for a manager to review}} | {count, plural, =1{Mauzo 1 ya nje ya mtandao yamezuiliwa ili meneja ayakague} other{Mauzo {count} ya nje ya mtandao yamezuiliwa ili meneja ayakague}} | where: Offline strip / switch > sync strip message |  |
| `receiptViewSaleReversed` | Sale reversed | Mauzo yamebatilishwa | where: Receipt screen > title |  |
| `receiptViewRecordedOffline` | Sale recorded offline | Mauzo yamerekodiwa nje ya mtandao | where: Receipt screen > title |  |
| `receiptViewSaleComplete` | Sale complete | Mauzo yamekamilika | where: Receipt screen > title |  |
| `receiptViewShowPrices` | Show prices | Onyesha bei | where: Receipt screen > gift toggle button |  |
| `receiptViewGiftReceipt` | Gift receipt | Risiti ya zawadi | where: Receipt screen > gift toggle button |  |
| `receiptViewRefundReverse` | Refund / reverse | Rejesha pesa / batilisha | where: Receipt screen > button |  |
| `receiptViewReturned` | Returned: {amount} | Imerejeshwa: {amount} | where: Receipt screen > returns stamp; amount = formatted money |  |
| `receiptViewItemsReturned` | Items on this sale were returned | Bidhaa za mauzo haya zilirejeshwa | where: Receipt screen > returns stamp |  |
| `receiptViewReprintSlip` | Reprint slip | Chapisha stakabadhi tena | where: Receipt screen > tooltip on a return row | UNSURE: Refund slip = "stakabadhi" (also returnPrintSlip, returnSlipPrinted); align with the lead's printed refund-slip wording. |
| `receiptViewNoPrinter` | No receipt printer set — configure one in Setup. | Hakuna printa ya risiti — weka moja kwenye Mipangilio. | where: Receipt screen / Return items > toast when no printer is set |  |
| `receiptViewPrinted` | Printed. | Imechapishwa. | where: Receipt screen > toast |  |
| `receiptViewCouldNotPrint` | Could not print the receipt. | Imeshindwa kuchapisha risiti. | where: Receipt screen > toast |  |
| `receiptViewReverseTitle` | Reverse this sale? | Batilisha mauzo haya? | where: Receipt screen > reverse dialog title |  |
| `receiptViewReverseBody` | This voids the whole sale and reverses revenue, VAT, cash and stock. Allowed while the session is open, and it needs a manager. | Hii inafuta mauzo yote na kurudisha mapato, VAT, taslimu na stoku. Inaruhusiwa zamu ikiwa wazi, na inahitaji meneja. | where: Receipt screen > reverse dialog text | UNSURE: "voids the whole sale" = "inafuta mauzo yote"; "reverses revenue" = "kurudisha mapato". Reviewer check accounting wording. |
| `receiptViewReason` | Reason | Sababu | where: Receipt screen / Return items > reason field label |  |
| `receiptViewReverseDetail` | Receipt {number} — {amount} | Risiti {number} — {amount} | where: Receipt screen > manager approval detail for a reversal |  |
| `receiptViewNotApproved` | Not approved — the sale stands. | Haijaidhinishwa — mauzo yanabaki. | where: Receipt screen > toast |  |
| `receiptViewReversedToast` | Sale reversed. | Mauzo yamebatilishwa. | where: Receipt screen > toast |  |
| `receiptViewReversedBy` | Sale reversed — approved by {name}. | Mauzo yamebatilishwa — yameidhinishwa na {name}. | where: Receipt screen > toast |  |
| `returnItemsTitle` | Return items | Rejesha bidhaa | where: Return items dialog > title; also the Receipt screen button |  |
| `returnItemsReturned` | Items returned | Bidhaa zimerejeshwa | where: Return items dialog > title when done |  |
| `returnSlipPrinted` | Refund slip printed. | Stakabadhi ya kurejesha pesa imechapishwa. | where: Return items dialog > toast |  |
| `returnCouldNotPrintSlip` | Could not print the refund slip. | Imeshindwa kuchapisha stakabadhi ya kurejesha pesa. | where: Return items dialog > toast |  |
| `returnTickItems` | Tick the items coming back and enter how many of each. | Weka alama kwenye bidhaa zinazorudishwa na uandike idadi ya kila moja. | where: Return items dialog > error when nothing is ticked |  |
| `returnEnterReason` | Enter the reason for the return. | Andika sababu ya kurejesha. | where: Return items dialog > error |  |
| `returnReasonTooLong` | Keep the reason under 255 characters. | Sababu isizidi herufi 255. | where: Return items dialog > error |  |
| `returnApprovalDetail` | {count, plural, =1{Receipt {number} — return 1 item, about {amount} in cash} other{Receipt {number} — return {count} items, about {amount} in cash}} | {count, plural, =1{Risiti {number} — rejesha bidhaa 1, takriban {amount} kwa taslimu} other{Risiti {number} — rejesha bidhaa {count}, takriban {amount} kwa taslimu}} | where: Return items dialog > manager approval detail |  |
| `returnNotApproved` | Not approved — nothing was returned. | Haijaidhinishwa — hakuna kilichorejeshwa. | where: Return items dialog > toast |  |
| `returnConfirmTitle` | Return these items? | Rejesha bidhaa hizi? | where: Return items dialog > supervisor confirm title |  |
| `returnConfirmBody` | {count, plural, =1{Return 1 item and give about {amount} back in cash from the drawer.} other{Return {count} items and give about {amount} back in cash from the drawer.}} | {count, plural, =1{Rejesha bidhaa 1 na umrudishie mteja takriban {amount} taslimu kutoka droo ya pesa.} other{Rejesha bidhaa {count} na umrudishie mteja takriban {amount} taslimu kutoka droo ya pesa.}} | where: Return items dialog > supervisor confirm text |  |
| `returnAndRefund` | Return & refund | Rejesha na rudisha pesa | where: Return items dialog > main button | UNSURE: "Return & refund" = "Rejesha na rudisha pesa" on a half-width danger button; may be tight on phones. Alternative "Rejesha bidhaa". |
| `returnReceiptNo` | Receipt {number} | Risiti {number} | where: Return items dialog > subtitle |  |
| `returnCannotReturn` | Items on this sale cannot be returned at the till. | Bidhaa za mauzo haya haziwezi kurejeshwa kwenye kaunta. | where: Return items dialog > message |  |
| `returnAlreadyReturned` | Already returned from this sale: {amount} | Tayari zimerejeshwa kutoka mauzo haya: {amount} | where: Return items dialog > note |  |
| `returnTickHowMany` | Tick the items coming back and how many of each. | Weka alama kwenye bidhaa zinazorudishwa na idadi ya kila moja. | where: Return items dialog > instruction |  |
| `returnReasonHint` | e.g. damaged bottle | mf. chupa imeharibika | where: Return items dialog > reason field hint |  |
| `returnEstimatedRefund` | Estimated cash refund | Makadirio ya pesa ya kurejesha | where: Return items dialog > estimate box label |  |
| `returnEstimateNote` | An estimate. The ERP works out the exact amount, and that is what you give back. | Ni makadirio. ERP itakokotoa kiasi kamili, na hicho ndicho utakachorudisha. | where: Return items dialog > estimate box note | UNSURE: "works out" = "itakokotoa" (will calculate); simpler alternative "itapiga hesabu". |
| `returnLineStats` | Sold {sold} · returned {returned} · left {left} | Imeuzwa {sold} · imerejeshwa {returned} · imebaki {left} | where: Return items dialog > line quantities |  |
| `returnLineStatsUnit` | Sold {sold} {unit} · returned {returned} · left {left} | Imeuzwa {sold} {unit} · imerejeshwa {returned} · imebaki {left} | where: Return items dialog > line quantities with a unit name |  |
| `returnFullyReturned` | Fully returned | Zote zimerejeshwa | where: Return items dialog > line status |  |
| `returnReturnLabel` | Return | Rejesha | where: Return items dialog > label before the quantity stepper |  |
| `returnOneLess` | One less | Punguza moja | where: Return items dialog > stepper tooltip |  |
| `returnOneMore` | One more | Ongeza moja | where: Return items dialog > stepper tooltip |  |
| `returnPendingBody` | The ERP did not answer, so we can't tell whether the refund went through. Do not hand over any cash yet.<br><br>Press Retry: the same request is sent again, and the ERP will not refund it twice. | ERP haikujibu, kwa hiyo hatujui kama pesa imerejeshwa. Usitoe pesa yoyote bado.<br><br>Bonyeza Jaribu tena: ombi lilelile litatumwa tena, na ERP haitarejesha pesa mara mbili. | where: Return items dialog > unknown-outcome message (names the Retry button) |  |
| `returnGiveCustomer` | Give the customer | Mpe mteja | where: Return items dialog > done panel, above the amount |  |
| `returnInCashFromDrawer` | in cash from the drawer | taslimu kutoka droo ya pesa | where: Return items dialog > done panel, below the amount |  |
| `returnRefundNo` | Refund {number} | Marejesho {number} | where: Return items dialog > done panel | UNSURE: "Refund R-123" rendered "Marejesho R-123" (returns); alternative "Urejeshaji pesa". |
| `returnRefundNoApproved` | Refund {number} · approved by {name} | Marejesho {number} · yameidhinishwa na {name} | where: Return items dialog > done panel |  |
| `returnPrintSlip` | Print slip | Chapisha stakabadhi | where: Return items dialog > done panel button |  |

### Restaurant dialogs and waiter sign-in tiles (97)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `restDlgGuestsTitle` | Table {table} — how many guests? | Meza {table} — wageni wangapi? | where: Restaurant > guest count dialog > title |  |
| `restDlgSkip` | Skip | Ruka | where: Restaurant > guest count dialog > skip button |  |
| `restDlgCustomerNameTitle` | {where} — customer name | {where} — jina la mteja | where: Restaurant > customer name dialog > title (where = table or takeaway) |  |
| `restDlgCustomerNameLabel` | Customer name (optional) | Jina la mteja (si lazima) | where: Restaurant > guest count / customer name dialog > name field label |  |
| `restDlgCustomerNameHint` | A person or a company | Mtu au kampuni | where: Restaurant > customer name field > hint |  |
| `restDlgHideKeys` | Hide keys | Ficha kibodi | where: Restaurant > customer name field > keyboard button tooltip (keys shown) |  |
| `restDlgShowKeys` | On-screen keys | Kibodi ya skrini | where: Restaurant > customer name field > keyboard button tooltip (keys hidden) |  |
| `restDlgTableTitle` | Table {table} | Meza {table} | where: Restaurant > busy table order picker > title |  |
| `restDlgOrderAtTableSub` | {waiter} · {count} items | {waiter} · bidhaa {count} | where: Restaurant > busy table order picker > order row subtitle (count is always "items" in English) |  |
| `restDlgOrderAtTableSubBilled` | {waiter} · {count} items · bill printed | {waiter} · bidhaa {count} · bili imechapishwa | where: Restaurant > busy table order picker > order row subtitle when the bill is printed |  |
| `restDlgNewOrderAtTable` | New order at this table | Oda mpya kwenye meza hii | where: Restaurant > busy table order picker > button |  |
| `restDlgVoidTitle` | Void {product} | Futa {product} | where: Restaurant > void sent item dialog > title |  |
| `restDlgVoidSentTo` | {station} has already been asked to make this. A VOID slip will print there. | Hii tayari imeagizwa kwa {station}. Karatasi ya VOID itachapishwa huko. | where: Restaurant > void sent item dialog > explanation (station = kitchen/bar station name) | UNSURE: Reworded to 'Hii tayari imeagizwa kwa {station}' (station = Kitchen/Bar name) for natural word order. |
| `restDlgVoidSentKitchen` | The kitchen has already been asked to make this. A VOID slip will print there. | Hii tayari imeagizwa jikoni. Karatasi ya VOID itachapishwa huko. | where: Restaurant > void sent item dialog > explanation when the item has no station |  |
| `restDlgHowMany` | How many? | Ngapi? | where: Restaurant > void sent item dialog > quantity label |  |
| `restDlgOfTotal` |  of {total} |  kati ya {total} | where: Restaurant > void sent item dialog > after the quantity (leading space kept) |  |
| `restDlgVoidReasonChangedMind` | Customer changed mind | Mteja amebadili mawazo | where: Restaurant > void sent item dialog > quick reason chip (also becomes the reason text) |  |
| `restDlgVoidReasonWrongItem` | Wrong item | Bidhaa si sahihi | where: Restaurant > void sent item dialog > quick reason chip (also becomes the reason text) |  |
| `restDlgVoidReasonOutOfStock` | Out of stock | Imeisha | where: Restaurant > void sent item dialog > quick reason chip (also becomes the reason text) |  |
| `restDlgReason` | Reason | Sababu | where: Restaurant > void item / cancel order dialogs > reason field label |  |
| `restDlgKeepIt` | Keep it | Usifute | where: Restaurant > void sent item dialog > back-out button | UNSURE: 'Usifute' (don't void) for 'Keep it'; alt 'Iache'. |
| `restDlgVoid` | Void | Futa | where: Restaurant > void sent item dialog > confirm button |  |
| `restDlgCancelOrderTitle` | Cancel {number}? | Ghairi {number}? | where: Restaurant > cancel order dialog > title (number = order number) |  |
| `restDlgCancelSomeSent` | Some items were already sent. VOID slips will print at the kitchen and bar. | Baadhi ya bidhaa zilishatumwa. Karatasi za VOID zitachapishwa jikoni na baa. | where: Restaurant > cancel order dialog > body when items were sent |  |
| `restDlgCancelNothingSent` | Nothing was sent yet, so nothing was made. | Hakuna kilichotumwa bado, kwa hiyo hakuna kilichoandaliwa. | where: Restaurant > cancel order dialog > body when nothing was sent |  |
| `restDlgKeepOrder` | Keep the order | Endelea na oda | where: Restaurant > cancel order dialog > back-out button | UNSURE: 'Endelea na oda' (carry on with the order); alt 'Usighairi'. |
| `restDlgCancelOrder` | Cancel order | Ghairi oda | where: Restaurant > cancel order dialog > confirm button |  |
| `restDlgNotSentTitle` | {count, plural, =1{1 item not sent yet} other{{count} items not sent yet}} | {count, plural, =1{Bidhaa 1 bado haijatumwa} other{Bidhaa {count} bado hazijatumwa}} | where: Restaurant > send-first dialog (billing/paying with unsent items) > title |  |
| `restDlgSendFirstBodyBill` | Send them to the kitchen and bar before you print the bill? Items poured or served at the counter can be billed without sending. | Zitume jikoni na baa kabla ya kuchapisha bili? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa. | where: Restaurant > send-first dialog > body when printing the bill |  |
| `restDlgSendFirstBodyPay` | Send them to the kitchen and bar before you take payment? Items poured or served at the counter can be billed without sending. | Zitume jikoni na baa kabla ya kupokea malipo? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa. | where: Restaurant > send-first dialog > body when taking payment |  |
| `restDlgSendFirstBodyOther` | Send them to the kitchen and bar before you {doing}? Items poured or served at the counter can be billed without sending. | Zitume jikoni na baa kabla ya: {doing}? Vinywaji vilivyomiminwa au bidhaa zilizotolewa kaunta zinaweza kuwekwa kwenye bili bila kutumwa. | where: Restaurant > send-first dialog > body for any other action (fallback; doing = action text from the caller) | UNSURE: Fallback only — caller passes English action text; Swahili glues it after 'kabla ya:'. Normally the Bill/Pay keys are used. |
| `restDlgSkipSendBill` | Print the bill without sending | Chapisha bili bila kutuma | where: Restaurant > send-first dialog > skip button when printing the bill |  |
| `restDlgSkipSendPay` | Take payment without sending | Pokea malipo bila kutuma | where: Restaurant > send-first dialog > skip button when taking payment |  |
| `restDlgSkipSendOther` | {doing} without sending | {doing} bila kutuma | where: Restaurant > send-first dialog > skip button for any other action (fallback; doing is capitalised) | UNSURE: Fallback only — same as above. |
| `restDlgSendFirst` | Send first | Tuma kwanza | where: Restaurant > send-first dialog > send button |  |
| `restDlgSlipsNotPrinted` | Some slips did not print | Baadhi ya karatasi hazikuchapishwa | where: Restaurant > slip failures dialog > title |  |
| `restDlgSlipsNotPrintedBody` | The order IS sent — only the paper is missing. Reprint, or tell the station by hand. | Oda IMETUMWA — karatasi tu ndiyo haipo. Chapisha tena, au waambie wa kituo hicho kwa mdomo. | where: Restaurant > slip failures dialog > explanation | UNSURE: 'tell the station by hand' = 'waambie wa kituo hicho kwa mdomo' (tell them verbally). |
| `restDlgPrinted` | Printed. | Imechapishwa. | where: Restaurant > slip failures dialog > station row status after a good reprint |  |
| `restDlgBill` | Bill | Bili | where: Restaurant > bill preview dialog > title |  |
| `restDlgNotPrinted` | Not printed: {error} | Haikuchapishwa: {error} | where: Restaurant > bill preview dialog > print error line |  |
| `restDlgPrintAgain` | Print again | Chapisha tena | where: Restaurant > bill preview dialog > button |  |
| `restDlgCourse` | Course | Mlo | where: Restaurant > item choices dialog > course section label | UNSURE: Lead unified the restaurant terms: course = "Mlo" (mlo wa kwanza), round of sending = "Awamu", fire = "Agiza". Workers had "Kozi"/"Awamu" and "Anzisha". / Meal course = 'Awamu'; alternative 'Mlo' (Course 2 = 'Mlo wa 2'). Used on fire-course buttons too. |
| `restDlgCourseStarters` | 1 · Starters/Drinks | 1 · Vitangulizi/Vinywaji | where: Restaurant > item choices dialog > course segment 1 | UNSURE: 'Vitangulizi' for starters; some places just say 'Starters' — check with Tulia staff. |
| `restDlgCourseMains` | 2 · Mains | 2 · Chakula kikuu | where: Restaurant > item choices dialog > course segment 2 |  |
| `restDlgCourseDessert` | 3 · Dessert | 3 · Kitindamlo | where: Restaurant > item choices dialog > course segment 3 | UNSURE: 'Kitindamlo' is standard but may feel formal; alternative 'Dessert'/'Kitamu'. |
| `restDlgHold` | Hold — send when I fire it | Shikilia — tuma nikiagiza | where: Restaurant > item choices dialog > hold switch | UNSURE: 'Shikilia — tuma nikiagiza' (hold, send when I order it); 'fire' has no plain Swahili; alt 'Subirisha — tuma nikisema'. |
| `restDlgKitchenNote` | Note for the kitchen (optional) | Maelezo kwa jikoni (si lazima) | where: Restaurant > item choices dialog > note field label |  |
| `restDlgChooseGroup` | Choose {group} | Chagua {group} | where: Restaurant > item choices dialog > add button while a required choice group is not met |  |
| `restDlgFireWhichCourse` | Fire which course? | Agiza mlo upi? | where: Restaurant > fire course dialog > title | UNSURE: 'Fire' rendered as 'Agiza' (order it to the kitchen); alt 'Tuma awamu ipi jikoni?'. |
| `restDlgCourseN` | Course {course} | Mlo {course} | where: Restaurant > fire course dialog > course button |  |
| `restDlgSplitTitle` | Split the bill — move items to a new check | Gawanya bili — hamisha bidhaa kwenda bili mpya | where: Restaurant > split bill dialog > title | UNSURE: 'check' (split bill part) rendered as 'bili mpya' per glossary Bill = Bili. |
| `restDlgSplitMove` | Move {count} to a new check | Hamisha {count} kwenda bili mpya | where: Restaurant > split bill dialog > confirm button (count = formatted quantity) |  |
| `restDlgMergeTitle` | Merge another order into this one | Unganisha oda nyingine na hii | where: Restaurant > merge order dialog > title |  |
| `restDlgMergeNone` | There are no other open orders in this branch. | Hakuna oda nyingine iliyo wazi katika tawi hili. | where: Restaurant > merge order dialog > empty list |  |
| `restDlgMergeSub` | {count} items · {waiter} | Bidhaa {count} · {waiter} | where: Restaurant > merge order dialog > order row subtitle (count is always "items" in English) |  |
| `restDlgMoveToTable` | Move to table | Hamishia meza nyingine | where: Restaurant > move table dialog > title | UNSURE: 'Hamishia meza nyingine' (move to another table). |
| `restDlgSettingsTitle` | Restaurant settings — this device | Mipangilio ya mgahawa — kifaa hiki | where: Restaurant > device settings dialog > title |  |
| `restDlgPromptOff` | Don't ask | Usiulize | where: Restaurant > device settings > who is serving > option |  |
| `restDlgPromptOffDetail` | Orders go to whoever is signed in on this till. | Oda zinaenda kwa aliyeingia kwenye kaunta hii. | where: Restaurant > device settings > who is serving > option detail |  |
| `restDlgPromptNewOrder` | Ask before a new order | Uliza kabla ya oda mpya | where: Restaurant > device settings > who is serving > option |  |
| `restDlgPromptNewOrderDetail` | A waiter taps their name and types their password before opening a table or takeaway; the till remembers them for 3 idle minutes. | Mhudumu anagusa jina lake na kuandika nenosiri kabla ya kufungua meza au oda ya kubeba; kaunta inamkumbuka kwa dakika 3 bila shughuli. | where: Restaurant > device settings > who is serving > option detail |  |
| `restDlgPromptEveryTable` | Ask every time a table is opened | Uliza kila meza inapofunguliwa | where: Restaurant > device settings > who is serving > option |  |
| `restDlgPromptEveryTableDetail` | Name and password on every tap of a table, a takeaway or an order. Nothing is remembered; the cashier confirms with their own password too. | Jina na nenosiri kila unapogusa meza, oda ya kubeba au oda. Hakuna kinachokumbukwa; keshia pia anathibitisha kwa nenosiri lake. | where: Restaurant > device settings > who is serving > option detail |  |
| `restDlgTeamService` | Team service — any waiter can serve any table | Huduma ya pamoja — mhudumu yeyote anahudumia meza yoyote | where: Restaurant > device settings > team service switch |  |
| `restDlgTeamServiceDetail` | Off: a table belongs to the waiter serving it; other waiters can see it but not change it, and a manager moves it to another waiter. | Ikizimwa: meza ni ya mhudumu anayeihudumia; wahudumu wengine wanaiona lakini hawawezi kuibadilisha, na meneja ndiye anaihamishia kwa mhudumu mwingine. | where: Restaurant > device settings > team service switch detail |  |
| `restDlgRestaurantOnly` | Restaurant only — this till | Mgahawa tu — kaunta hii | where: Restaurant > device settings > restaurant-only switch |  |
| `restDlgRestaurantOnlyDetail` | This till shows only the Restaurant register: Supermarket and Pharmacy are hidden for everyone who signs in here. | Kaunta hii inaonyesha rejista ya Mgahawa tu: Supermarket na Pharmacy zimefichwa kwa kila anayeingia hapa. | where: Restaurant > device settings > restaurant-only switch detail | UNSURE: Register names Supermarket/Pharmacy left in English as module names; Restaurant rendered 'Mgahawa' — align with whatever the register-picker worker chose. |
| `restDlgPrintersSection` | Kitchen & bar printers | Printa za jikoni na baa | where: Restaurant > device settings > section label |  |
| `restDlgNoStations` | No stations are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup). | Hakuna vituo vilivyowekwa kwa tawi hili. Meneja anaviongeza kwenye ERP (Point of Sale → Restaurant Setup). | where: Restaurant > device settings > no kitchen/bar stations (ERP menu path kept in English) | UNSURE: ERP menu path 'Point of Sale → Restaurant Setup' kept in English (the ERP web is English). |
| `restDlgTest` | Test | Jaribu | where: Restaurant > device settings > station card > test print button |  |
| `restDlgPrinter` | Printer | Printa | where: Restaurant > device settings > station card > printer dropdown label |  |
| `restDlgNoneOnDevice` | None on this device | Hakuna kwenye kifaa hiki | where: Restaurant > device settings > station card > printer option |  |
| `restDlgNetworkPrinter` | Network — {address} | Mtandao — {address} | where: Restaurant > device settings > station card > printer option (network printer address) |  |
| `restDlgThisDevicePrinter` | This device — {printer} | Kifaa hiki — {printer} | where: Restaurant > device settings > station card > printer option (printer on this device) |  |
| `restDlgPaper` | Paper | Karatasi | where: Restaurant > device settings > station card > paper width dropdown label |  |
| `restDlgPrintAllHere` | Print ALL {station} slips here, from every till | Chapisha karatasi ZOTE za {station} hapa, kutoka kila kaunta | where: Restaurant > device settings > station card > print-for-all-tills checkbox |  |
| `restDlgPrintAllHereDetail` | For the PC the station printer is plugged into. Keep OrbixPOS open on it. | Kwa kompyuta ambayo printa ya kituo imechomekwa. Iache OrbixPOS wazi kwenye kompyuta hiyo. | where: Restaurant > device settings > station card > print-for-all-tills checkbox detail |  |
| `restDlgTestSent` | Test sent to {station}. | Jaribio limetumwa kwa {station}. | where: Restaurant > device settings > toast after a station test print |  |
| `restDlgSummaryAgent` | This device prints every {station} slip, from all tills, on "{printer}". | Kifaa hiki kinachapisha kila karatasi ya {station}, kutoka kaunta zote, kwenye "{printer}". | where: Restaurant > device settings > station card > how this station prints |  |
| `restDlgSummaryLocal` | Slips sent from this device print on "{printer}". | Karatasi zinazotumwa kutoka kifaa hiki zinachapishwa kwenye "{printer}". | where: Restaurant > device settings > station card > how this station prints |  |
| `restDlgSummaryNetwork` | Prints on the network printer {address}. | Inachapisha kwenye printa ya mtandao {address}. | where: Restaurant > device settings > station card > how this station prints |  |
| `restDlgSummaryNone` | No printer from here: slips go to a device that prints {station} (OrbixPOS on the kitchen PC) and to the Kitchen Display. | Hakuna printa kutoka hapa: karatasi zinaenda kwa kifaa kinachochapisha {station} (OrbixPOS kwenye kompyuta ya jikoni) na kwenye Kitchen Display. | where: Restaurant > device settings > station card > how this station prints | UNSURE: 'Kitchen Display' kept in English (product screen name). |
| `waiterSignInTitle` | Who is serving? | Nani anahudumia? | where: Restaurant > waiter sign-in dialog title; device settings section label |  |
| `waiterSignInHelpTyped` | Waiter, sign in with your own username and password. | Mhudumu, ingia kwa jina lako la mtumiaji na nenosiri lako. | where: Restaurant > waiter sign-in dialog > help when there are no waiter tiles |  |
| `waiterSignInHelpTiles` | Waiter, tap your name and type your password. | Mhudumu, gusa jina lako kisha andika nenosiri lako. | where: Restaurant > waiter sign-in dialog > help with waiter tiles |  |
| `waiterSearch` | Search waiters | Tafuta wahudumu | where: Restaurant > waiter sign-in dialog > search field label |  |
| `waiterUsername` | Username | Jina la mtumiaji | where: Restaurant > waiter sign-in dialog > username field |  |
| `waiterPassword` | Password | Nenosiri | where: Restaurant > waiter sign-in dialog > password field |  |
| `waiterSignIn` | Sign in | Ingia | where: Restaurant > waiter sign-in dialog > button and on-screen enter key |  |
| `waiterNext` | Next | Endelea | where: Restaurant > waiter sign-in dialog > on-screen enter key (username/search field) | UNSURE: On-screen keyboard enter key; 'Endelea' — alt 'Mbele'. Narrow key. |
| `waiterPinNotAccepted` | That PIN was not accepted. | PIN hiyo haikukubaliwa. | where: Restaurant > waiter PIN pad > error when the server gives no message |  |
| `waiterSignInNotAccepted` | That sign-in was not accepted. | Kuingia huko hakukukubaliwa. | where: Restaurant > waiter sign-in dialog > error when the server gives no message | UNSURE: 'Kuingia huko hakukukubaliwa' — alt 'Imeshindwa kuingia.' |
| `waiterAll` | All | Wote | where: Restaurant > waiter tiles > A–Z strip > show everyone chip |  |
| `waiterNoMatch` | No waiter matches. | Hakuna mhudumu anayelingana. | where: Restaurant > waiter tiles > empty search result |  |
| `waiterSignInAs` | Sign in as {name} | Ingia kama {name} | where: Restaurant > waiter tiles > tile screen-reader label |  |
| `waiterAllWaiters` | All waiters | Wahudumu wote | where: Restaurant > waiter tiles > All chip screen-reader label |  |
| `waiterStartingWith` | Waiters starting with {letter} | Wahudumu wanaoanza na {letter} | where: Restaurant > waiter tiles > letter chip screen-reader label |  |

### Restaurant register (floor, orders board, order ticket) (113)

| key | English | Swahili | where it appears | note |
|---|---|---|---|---|
| `restRegWaiterServing` | {name} is serving. | {name} anahudumia. | where: Restaurant register > toast after a waiter signs in on a shared till |  |
| `restRegCashierTile` | {name} (cashier) | {name} (keshia) | where: Restaurant register > Who is serving tile for the signed-in cashier |  |
| `restRegServedByToast` | Served by {waiter}. Ask a manager to move this table to you (More → Transfer). | Inahudumiwa na {waiter}. Muombe meneja akuhamishie meza hii (Zaidi → Hamisha). | where: Restaurant register > toast when a waiter tries to change another waiter's table |  |
| `restRegNoUsableUnit` | {product}: no usable unit. | {product}: hakuna kipimo kinachotumika. | where: Restaurant register > toast when a menu item has no unit |  |
| `restRegCourseSent` | Course {course} sent | Mlo {course} umetumwa | where: Restaurant register > first part of the toast after firing a held course (followed by stations) | UNSURE: Course = 'Kozi' (loanword, hotels); alternatives 'Mlo wa 2' / 'Awamu'. Must match the course wording in restaurant_dialogs (askItemChoices/askFireCourse). |
| `restRegSent` | Sent | Imetumwa | where: Restaurant register > first part of the toast after Send (followed by stations) |  |
| `restRegSentNoPrinter` | {action}. No kitchen or bar printer is set up for this branch. | {action}. Hakuna printa ya jikoni au baa iliyowekwa kwa tawi hili. | where: Restaurant register > toast after sending when the branch has no station printers; action = Sent / Course 2 sent / Void sent / Reprinted |  |
| `restRegNotPrintedOne` | {action}, but {stations} was not printed: no printer is chosen for it on this till. Choose one in Restaurant > Settings, then reprint. | {action}, lakini {stations} haikuchapishwa: hakuna printa iliyochaguliwa kwenye kaunta hii. Chagua moja kwenye Restaurant > Mipangilio, kisha chapisha tena. | where: Restaurant register > toast when one station slip was handed off but no printer is chosen on this till | UNSURE: Path 'Restaurant > Mipangilio' keeps 'Restaurant' as the module/menu name; align with however the nav label for Restaurant is translated (Mgahawa?). |
| `restRegNotPrintedMany` | {action}, but {stations} were not printed: no printer is chosen for them on this till. Choose one in Restaurant > Settings, then reprint. | {action}, lakini {stations} hazikuchapishwa: hakuna printa iliyochaguliwa kwenye kaunta hii. Chagua moja kwenye Restaurant > Mipangilio, kisha chapisha tena. | where: Restaurant register > toast when several station slips were handed off but no printer is chosen on this till | UNSURE: Same path note as restRegNotPrintedOne. |
| `restRegSentTo` | {action} to {stations}. | {action} kwa {stations}. | where: Restaurant register > toast after slips printed; stations = e.g. "Kitchen and Bar" |  |
| `restRegListAnd` |  and  |  na  | where: Restaurant register > joins station names in a list, e.g. "Kitchen and Bar" (keep the spaces) |  |
| `restRegNothingSent` | Nothing has been sent for this order yet. | Bado hakuna kilichotumwa kwa oda hii. | where: Restaurant register > toast on More > Reprint last slips |  |
| `restRegReprinted` | Reprinted | Imechapishwa tena | where: Restaurant register > first part of the toast after reprinting slips (followed by stations) |  |
| `restRegAddItemFirst` | Add an item first. | Ongeza bidhaa kwanza. | where: Restaurant register > toast on Bill / Pay with an empty order |  |
| `restRegBillPrinted` | Bill printed: {amount}. | Bili imechapishwa: {amount}. | where: Restaurant register > toast after the bill prints; amount already formatted |  |
| `restRegVoidSent` | Void sent | Taarifa ya kufuta imetumwa | where: Restaurant register > first part of the toast after voiding an item (followed by stations) | UNSURE: 'Taarifa ya kufuta imetumwa' (void notice sent) is long but it is a toast; shorter 'Kufuta kumetumwa'. |
| `restRegCancelDetail` | Cancel {order} — {reason} | Ghairi {order} — {reason} | where: Restaurant register > manager approval dialog detail when cancelling a sent order |  |
| `restRegOrderCancelled` | {order} cancelled. | {order} imeghairiwa. | where: Restaurant register > toast after cancelling an order |  |
| `restRegNothingToSplit` | There is only one item — nothing to split. | Kuna bidhaa moja tu — hakuna cha kugawanya. | where: Restaurant register > toast on More > Split the bill |  |
| `restRegMovedToNewCheck` | Moved to a new check, {order}. Open it from the floor. | Zimehamishiwa bili mpya, {order}. Ifungue kutoka ukumbini. | where: Restaurant register > toast after splitting the bill by item | UNSURE: 'ukumbini' = from the floor view; follows restRegFloor choice. |
| `restRegMerged` | {other} merged into {order}. | {other} imeunganishwa na {order}. | where: Restaurant register > toast after merging another order into this one |  |
| `restRegNoOtherWaiters` | No other waiters on this till yet. They appear after someone signs in on it. | Bado hakuna wahudumu wengine kwenye kaunta hii. Wataonekana baada ya mtu kuingia humo. | where: Restaurant register > toast on More > Transfer when no other waiter is known |  |
| `restRegMoveToWhichWaiter` | Move {where} to which waiter? | Hamisha {where} kwa mhudumu yupi? | where: Restaurant register > title of the waiter picker on More > Transfer; where = Table 5 / Takeaway |  |
| `restRegNowServedBy` | {where} is now served by {name}. | {where} sasa inahudumiwa na {name}. | where: Restaurant register > toast after transferring an order to another waiter |  |
| `restRegMovedToTable` | Moved to table {table}. | Imehamishiwa meza {table}. | where: Restaurant register > toast after moving an order to another table |  |
| `restRegTabMenu` | Menu | Menyu | where: Restaurant register > tab on the order screen (tablet portrait) |  |
| `restRegTabOrder` | Order ({count}) | Oda ({count}) | where: Restaurant register > tab on the order screen (tablet portrait); count = items |  |
| `restRegFloor` | Floor | Ukumbi | where: Restaurant register > floor screen title, and the back button on the order screen | UNSURE: 'Ukumbi' (dining hall) for the floor/tables view; alternative 'Meza' (tables). |
| `restRegSignOut` | Sign out | Toka | where: Restaurant register > floor > button for a waiter signed in on their own device |  |
| `restRegPrintingFor` | Printing for | Inachapisha kwa | where: Restaurant register > floor > chip label when this device prints for every till |  |
| `restRegAllTills` | all tills | kaunta zote | where: Restaurant register > floor > chip value when this device prints for every till |  |
| `restRegSettings` | Settings | Mipangilio | where: Restaurant register > floor and kitchen printer screen > Settings button |  |
| `restRegNewTakeaway` | New takeaway | Oda mpya ya kubeba | where: Restaurant register > floor > button | UNSURE: 'Oda mpya ya kubeba' is long for a floor button; shorter 'Ya kubeba mpya'. |
| `restRegTables` | Tables | Meza | where: Restaurant register > floor > view switch |  |
| `restRegOrdersCount` | Orders ({count}) | Oda ({count}) | where: Restaurant register > floor > view switch; count = open orders |  |
| `restRegForbidden` | Restaurant orders are not enabled for your login. Ask a manager to give you the "Restaurant orders" permission. | Oda za mgahawa hazijawashwa kwa akaunti yako. Muombe meneja akupe ruhusa ya "Restaurant orders". | where: Restaurant register > floor notice when the login lacks the permission (permission name stays as in the ERP) | UNSURE: Permission name "Restaurant orders" kept in English because it is the ERP (English) permission label. |
| `restRegUnsupported` | This ERP server does not support restaurant orders yet. Update the ERP server, then try again. | Seva hii ya ERP bado haina oda za mgahawa. Sasisha seva ya ERP, kisha jaribu tena. | where: Restaurant register > floor notice against an old server | UNSURE: 'haina oda za mgahawa' (does not have restaurant orders) for 'does not support'; 'Sasisha' = update. |
| `restRegLoadError` | Could not load the floor. Check the connection to the ERP. | Imeshindwa kupakia ukumbi. Angalia muunganisho na ERP. | where: Restaurant register > floor notice on a load error | UNSURE: 'ukumbi' = floor; follows restRegFloor choice. |
| `restRegNoTables` | No tables are set up for this branch. A manager adds them in the ERP (Point of Sale → Restaurant Setup). Takeaway works meanwhile. | Hakuna meza zilizowekwa kwa tawi hili. Meneja huziongeza kwenye ERP (Point of Sale → Restaurant Setup). Kwa sasa oda za kubeba zinafanya kazi. | where: Restaurant register > floor notice with no tables (ERP menu path stays in English) | UNSURE: ERP menu path 'Point of Sale → Restaurant Setup' kept in English (web ERP is English). |
| `restRegPending` | Pending ({count}) | Zinasubiri ({count}) | where: Restaurant register > orders board > switch: open orders |  |
| `restRegCompletedTodayCount` | Completed today ({count}) | Zilizolipwa leo ({count}) | where: Restaurant register > orders board > switch: paid bills, with count | UNSURE: 'Zilizolipwa leo' (paid today) for 'Completed today' - completed means paid here; literal would be 'Zilizokamilika leo'. |
| `restRegCompletedToday` | Completed today | Zilizolipwa leo | where: Restaurant register > orders board > switch: paid bills | UNSURE: See restRegCompletedTodayCount. |
| `restRegAllWaiters` | All waiters | Wahudumu wote | where: Restaurant register > orders board / open orders > waiter filter |  |
| `restRegNoPaidToday` | No bills paid today yet. | Bado hakuna bili zilizolipwa leo. | where: Restaurant register > orders board > empty, completed view |  |
| `restRegNoOpenOrders` | No open orders. | Hakuna oda zilizo wazi. | where: Restaurant register > orders board > empty, pending view |  |
| `restRegOpenOrders` | Open orders | Oda zilizo wazi | where: Restaurant register > floor > open orders panel heading |  |
| `restRegNoneOpen` | None open. | Hakuna iliyo wazi. | where: Restaurant register > floor > open orders panel, empty |  |
| `restRegItemCount` | {count} items | bidhaa {count} | where: Restaurant register > floor > open orders panel, order line subtitle |  |
| `restRegBillAmount` | bill {amount} | bili {amount} | where: Restaurant register > floor > open orders panel, subtitle of a billed order; amount formatted |  |
| `restRegBillPrintedLower` | bill printed | bili imechapishwa | where: Restaurant register > open orders panel subtitle and order header, after a dot |  |
| `restRegWhoServing` | Who's serving? | Nani anahudumia? | where: Restaurant register > floor > button on a shared till |  |
| `restRegServingName` | Serving: {name} | Anahudumia: {name} | where: Restaurant register > floor > chip with the waiter signed in |  |
| `restRegSignOutName` | Sign out {name} | Mtoe {name} | where: Restaurant register > floor > waiter chip delete tooltip | UNSURE: Chip delete tooltip; 'Mtoe {name}' (take {name} out); alternative 'Ondoa {name}'. |
| `restRegKitchenPrinter` | Kitchen printer | Printa ya jikoni | where: Restaurant register > kitchen printer screen title |  |
| `restRegAgentActive` | Printing new kitchen and bar slips from every till. Keep this screen open. | Inachapisha oda mpya za jikoni na baa kutoka kaunta zote. Acha skrini hii wazi. | where: Restaurant register > kitchen printer screen, printing |  |
| `restRegAgentInactive` | Not printing yet. Open Settings, choose this PC's printer for a station, and tick "Print ALL slips here". | Bado haichapishi. Fungua Mipangilio, chagua printa ya kompyuta hii kwa kituo, kisha weka tiki kwenye "Print ALL slips here". | where: Restaurant register > kitchen printer screen, not printing; the quoted label is the Settings checkbox | UNSURE: Quotes the Settings checkbox "Print ALL slips here" (restaurant_dialogs.dart, other worker) in English; align with that worker's Swahili label once known. |
| `restRegStationsForbidden` | This login may not see the stations. Ask a manager. | Akaunti hii haiwezi kuona vituo. Muombe meneja. | where: Restaurant register > kitchen printer screen, no permission |  |
| `restRegNothingPrinted` | Nothing printed yet. | Bado hakuna kilichochapishwa. | where: Restaurant register > kitchen printer screen, empty log |  |
| `restRegWaitingForOrders` | Waiting for orders… | Inasubiri oda… | where: Restaurant register > kitchen printer screen, empty log while running |  |
| `restRegSearchMenu` | Search the menu… | Tafuta kwenye menyu… | where: Restaurant register > order screen > menu search hint |  |
| `restRegNoMenuItems` | No menu items | Hakuna bidhaa kwenye menyu | where: Restaurant register > order screen > empty menu |  |
| `restRegNoPrice` | No price | Hakuna bei | where: Restaurant register > order screen > menu tile without a price |  |
| `restRegGuestCount` | {count} guests | wageni {count} | where: Restaurant register > order header, after the order number |  |
| `restRegWaiterName` | Waiter: {name} | Mhudumu: {name} | where: Restaurant register > order header |  |
| `restRegAddCustomerName` | Add customer name | Ongeza jina la mteja | where: Restaurant register > order header > tooltip |  |
| `restRegChangeCustomerName` | Change customer name | Badilisha jina la mteja | where: Restaurant register > order header > tooltip |  |
| `restRegMore` | More | Zaidi | where: Restaurant register > order header > menu tooltip |  |
| `restRegMenuTransfer` | Transfer to another waiter… | Hamisha kwa mhudumu mwingine… | where: Restaurant register > order header > More menu |  |
| `restRegMenuMove` | Move to another table | Hamia meza nyingine | where: Restaurant register > order header > More menu |  |
| `restRegMenuSplit` | Split the bill… | Gawanya bili… | where: Restaurant register > order header > More menu |  |
| `restRegMenuMerge` | Merge another order into this… | Unganisha oda nyingine hapa… | where: Restaurant register > order header > More menu |  |
| `restRegMenuReprint` | Reprint last kitchen/bar slips | Chapisha tena oda za mwisho za jikoni/baa | where: Restaurant register > order header > More menu |  |
| `restRegMenuCancel` | Cancel order | Ghairi oda | where: Restaurant register > order header > More menu |  |
| `restRegReadOnlyBanner` | Served by {waiter}. You can see this order but not change it — ask a manager to move the table to you (More → Transfer). | Inahudumiwa na {waiter}. Unaweza kuona oda hii lakini huwezi kuibadilisha — muombe meneja akuhamishie meza hii (Zaidi → Hamisha). | where: Restaurant register > order screen banner on another waiter's table |  |
| `restRegEmptyTicket` | Tap menu items to build the order.<br>Long-press for choices, a course or a note. | Gusa bidhaa za menyu kuandaa oda.<br>Bonyeza kwa muda kwa machaguo, mlo au maelezo. | where: Restaurant register > order ticket, empty |  |
| `restRegNewNotSent` | NEW — NOT SENT YET | MPYA — BADO HAZIJATUMWA | where: Restaurant register > order ticket > group heading | UNSURE: 'MPYA — BADO HAZIJATUMWA' group heading (plural items). |
| `restRegSentGroup` | SENT | ZIMETUMWA | where: Restaurant register > order ticket > group heading |  |
| `restRegSend` | Send | Tuma | where: Restaurant register > order ticket > button |  |
| `restRegSendCount` | Send ({count}) | Tuma ({count}) | where: Restaurant register > order ticket > button with items to send |  |
| `restRegFireCount` | Fire ({count}) | Agiza ({count}) | where: Restaurant register > order ticket > button: send held items to the kitchen now | UNSURE: Fire (start held items) = 'Anzisha'; alternatives 'Pika', 'Achilia'. Half-width button. |
| `restRegReprintBill` | Reprint bill | Chapisha bili tena | where: Restaurant register > order ticket > button | UNSURE: Half-width ticket button; 'Chapisha bili tena' may wrap; shorter 'Chapisha tena'. |
| `restRegBill` | Bill | Bili | where: Restaurant register > order ticket > button |  |
| `restRegBillCurrency` | Bill ({currency}) | Bili ({currency}) | where: Restaurant register > order ticket > total label once billed |  |
| `restRegEstimated` | Estimated | Makadirio | where: Restaurant register > order ticket > total label before billing |  |
| `restRegPay` | PAY | LIPA | where: Restaurant register > order ticket > pay button |  |
| `restRegPaymentAtCashier` | Payment is taken at the cashier | Malipo hupokelewa kwa keshia | where: Restaurant register > order ticket on a waiter device |  |
| `restRegCourseChip` | Course {course} | Mlo {course} | where: Restaurant register > order ticket > unsent item chip | UNSURE: Course = 'Kozi'; see restRegCourseSent. Small chip. |
| `restRegNextCourseTip` | Move to the next course | Hamia mlo unaofuata | where: Restaurant register > order ticket > course chip tooltip |  |
| `restRegHeld` | Held | Imeshikwa | where: Restaurant register > order ticket > hold chip, held | UNSURE: 'Imeshikwa' for a held item (small chip); alternative 'Imesimamishwa' (longer). |
| `restRegHold` | Hold | Shikilia | where: Restaurant register > order ticket > hold chip, not held | UNSURE: 'Shikilia' = hold back; small chip. |
| `restRegReleaseTip` | Release: send with the next Send | Achilia: itatumwa na Tuma inayofuata | where: Restaurant register > order ticket > hold chip tooltip, held |  |
| `restRegHoldTip` | Hold until fired | Shikilia hadi ianzishwe | where: Restaurant register > order ticket > hold chip tooltip | UNSURE: 'ianzishwe' follows the 'Anzisha' choice for Fire. |
| `restRegVoided` | Voided: {reason} | Imefutwa: {reason} | where: Restaurant register > order ticket > sent item, voided |  |
| `restRegReady` | READY | TAYARI | where: Restaurant register > order ticket sent item status, and orders board item tag |  |
| `restRegNoStation` | No station | Hakuna kituo | where: Restaurant register > order ticket > sent item with no prep station |  |
| `restRegRound` | round {round} | awamu {round} | where: Restaurant register > order ticket > sent item, which send it went in | UNSURE: Fire round = 'awamu' (which send batch). |
| `restRegCourseLower` | course {course} | mlo {course} | where: Restaurant register > order ticket > sent item course | UNSURE: Course = 'kozi'; see restRegCourseSent. |
| `restRegVoid` | Void | Futa | where: Restaurant register > order ticket > sent item button |  |
| `restRegOpenUnderMinute` | <1m | <dk 1 | where: Restaurant register > orders board > time open, under a minute |  |
| `restRegOpenMinutes` | {minutes}m | dk {minutes} | where: Restaurant register > orders board > time open in minutes | UNSURE: Time-open abbreviations 'dk' (dakika) and 'saa'; narrow card header. |
| `restRegOpenHours` | {hours}h {minutes}m | saa {hours} dk {minutes} | where: Restaurant register > orders board > time open in hours and minutes | UNSURE: 'saa {h} dk {m}'; see restRegOpenMinutes. |
| `restRegBillPrintedTag` | BILL PRINTED | BILI IMECHAPISHWA | where: Restaurant register > orders board > card tag | UNSURE: 'BILI IMECHAPISHWA' tag in a 130-px column on the board card; may be tight. |
| `restRegPaidTag` | PAID | IMELIPWA | where: Restaurant register > orders board > card tag and footer label |  |
| `restRegNoItemsYet` | No items yet. | Bado hakuna bidhaa. | where: Restaurant register > orders board > empty card |  |
| `restRegNewTag` | NEW | MPYA | where: Restaurant register > orders board > item not yet sent |  |
| `restRegHeldTag` | HELD | IMESHIKWA | where: Restaurant register > orders board > item held | UNSURE: 'IMESHIKWA' small tag; see restRegHeld. |
| `restRegBillTag` | BILL | BILI | where: Restaurant register > orders board > card footer label |  |
| `restRegTotalTag` | TOTAL | JUMLA | where: Restaurant register > orders board > card footer label |  |
| `restRegTableFree` | Free | Wazi | where: Restaurant register > floor > table tile state |  |
| `restRegTableOccupied` | Occupied | Ina wateja | where: Restaurant register > floor > table tile state | UNSURE: 'Ina wateja' (has customers) on a table tile; alternative 'Imekaliwa'. |
| `restRegTableBillPrinted` | Bill printed | Bili imechapishwa | where: Restaurant register > floor > table tile state |  |
| `restRegFoodReady` | Food ready | Chakula tayari | where: Restaurant register > floor > table tile state |  |
| `restRegSeats` | seats {seats} | viti {seats} | where: Restaurant register > floor > table tile, seat count |  |

