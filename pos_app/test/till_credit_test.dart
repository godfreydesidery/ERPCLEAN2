import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/config/step_up_policy.dart';
import 'package:pos_app/features/receipt/debt_payment_text.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/models/customer_account.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/state/cart_controller.dart';

/// G-44 — credit sale and debt collection at the till.
void main() {
  Customer customer({String kind = 'CREDIT_ACCOUNT'}) => Customer(
        id: '42',
        uid: 'cust-uid-42',
        code: 'C042',
        displayName: 'Mama Neema Duka',
        customerKind: kind,
        defaultCurrency: 'TZS',
        status: 'ACTIVE',
      );

  group('on-account sale request', () {
    test('sends onAccount, the approval and an EMPTY tender list', () {
      final body = CartState(customer: customer()).buildRequest('sess-1',
          tenders: const [], onAccount: true, creditAuthorisedByUid: 'MGR0000000000000000000001');
      expect(body['onAccount'], isTrue);
      expect(body['creditAuthorisedByUid'], 'MGR0000000000000000000001');
      // Explicitly empty, never absent: absent would be settled as exact cash.
      expect(body['tenders'], isEmpty);
      expect(body.containsKey('tenders'), isTrue);
      expect(body['customerId'], '42');
    });

    test('a part payment travels with the rest on account', () {
      final body = CartState(customer: customer()).buildRequest('sess-1',
          tenders: [PosTender(tenderType: TenderType.cash, amount: 5000)],
          tenderedAmount: 5000,
          onAccount: true);
      expect(body['onAccount'], isTrue);
      expect(body.containsKey('creditAuthorisedByUid'), isFalse);
      final tenders = body['tenders'] as List;
      expect(tenders, hasLength(1));
      expect((tenders.first as Map)['amount'], 5000);
    });

    test('an ordinary sale carries neither field', () {
      final body = CartState(customer: customer()).buildRequest('sess-1');
      expect(body.containsKey('onAccount'), isFalse);
      expect(body.containsKey('creditAuthorisedByUid'), isFalse);
      expect(body.containsKey('tenders'), isFalse);
    });
  });

  group('credit refusals', () {
    test('over the limit, or a refused approval, offers the manager step-up', () {
      expect(
          refusalOffersCreditApproval(
              status: PosSaleFlowStatus.rejected, errorCode: kCreditLimitExceeded),
          isTrue);
      expect(
          refusalOffersCreditApproval(
              status: PosSaleFlowStatus.rejected, errorCode: kCreditApprovalRefused),
          isTrue);
    });

    test('on hold and walk-in have no remedy at the till', () {
      for (final code in [kCreditOnHold, kCreditWalkIn]) {
        expect(
            refusalOffersCreditApproval(status: PosSaleFlowStatus.rejected, errorCode: code),
            isFalse);
      }
    });

    test('a credit refusal never offers the discount approval', () {
      expect(
          refusalOffersDiscountApproval(
              status: PosSaleFlowStatus.rejected,
              errorCode: kCreditLimitExceeded,
              hasUnapprovedDiscount: true),
          isFalse);
    });

    test('the step-up asks for SALES.CREDIT.OVERRIDE', () {
      final rule = kStepUpPolicy[GatedAction.creditOverride]!;
      expect(rule.permissionCode, 'SALES.CREDIT.OVERRIDE');
      expect(rule.requiresApproval, isTrue);
    });
  });

  group('customer account', () {
    test('parses an account with no credit limit', () {
      final a = CustomerAccount.fromJson({
        'customerUid': 'cust-uid-42',
        'customerName': 'Mama Neema Duka',
        'customerKind': 'CREDIT_ACCOUNT',
        'creditAllowed': true,
        'onHold': false,
        'holdReason': null,
        'currency': 'TZS',
        'outstanding': 125000.5,
        'overdue': 20000,
        'creditLimit': null,
        'available': null,
        'message': null,
      });
      expect(a.outstanding, 125000.5);
      expect(a.overdue, 20000);
      expect(a.creditLimit, isNull);
      expect(a.available, isNull);
      expect(a.creditAllowed, isTrue);
      expect(a.isCreditAccount, isTrue);
    });

    test('parses a held account with a limit', () {
      final a = CustomerAccount.fromJson({
        'customerUid': 'u',
        'customerName': 'X',
        'customerKind': 'CREDIT_ACCOUNT',
        'creditAllowed': false,
        'onHold': true,
        'holdReason': 'Cheque bounced',
        'currency': 'TZS',
        'outstanding': 90000,
        'overdue': 0,
        'creditLimit': 100000,
        'available': 10000,
        'message': "This customer's account is on hold.",
      });
      expect(a.onHold, isTrue);
      expect(a.creditLimit, 100000);
      expect(a.available, 10000);
      expect(a.holdReason, 'Cheque bounced');
    });
  });

  group('on-account availability', () {
    test('offline hides the option and says why', () {
      final v = onAccountAvailability(offline: true, customerKind: 'CREDIT_ACCOUNT');
      expect(v.available, isFalse);
      expect(v.note, kCreditNeedsOnline);
    });

    test('never for the walk-in', () {
      final v = onAccountAvailability(offline: false, customerKind: 'CASH_WALK_IN');
      expect(v.available, isFalse);
      expect(v.note, isNull);
    });

    test('online, credit account, not held: offered', () {
      final v = onAccountAvailability(offline: false, customerKind: 'CREDIT_ACCOUNT');
      expect(v.available, isTrue);
    });

    test('a held account is not offered, with the server reason', () {
      final held = CustomerAccount.fromJson({
        'customerKind': 'CREDIT_ACCOUNT',
        'creditAllowed': false,
        'onHold': true,
        'message': 'On hold — take full payment.',
      });
      final v = onAccountAvailability(
          offline: false, customerKind: 'CREDIT_ACCOUNT', account: held);
      expect(v.available, isFalse);
      expect(v.note, 'On hold — take full payment.');
    });
  });

  group('debt payment', () {
    test('request body, reference trimmed and capped', () {
      final body = buildDebtPaymentRequest(
          customerUid: 'cust-uid-42',
          amount: 30000,
          tenderType: TenderType.mobileMoney,
          reference: '  QWE123  ');
      expect(body, {
        'customerUid': 'cust-uid-42',
        'amount': 30000,
        'tenderType': 'MOBILE_MONEY',
        'reference': 'QWE123',
      });
      final cash = buildDebtPaymentRequest(
          customerUid: 'c', amount: 1, tenderType: TenderType.cash);
      expect(cash['reference'], isNull);
    });

    test('mobile and card need a reference; cash does not', () {
      expect(debtPaymentProblem(amount: 100, tenderType: TenderType.cash), isNull);
      expect(debtPaymentProblem(amount: 100, tenderType: TenderType.mobileMoney), isNotNull);
      expect(debtPaymentProblem(amount: 100, tenderType: TenderType.card), isNull,
          reason: "optional, as on a sale");
      expect(debtPaymentProblem(amount: 0, tenderType: TenderType.cash), isNotNull);
      expect(debtPaymentProblem(amount: 5, tenderType: TenderType.complimentary), isNotNull);
    });

    DebtPayment payment() => DebtPayment.fromJson({
          'receiptUid': 'r1',
          'receiptNumber': 'RCT-0007',
          'receiptDate': '2026-12-23',
          'customerUid': 'cust-uid-42',
          'customerName': 'Mama Neema Duka',
          'currency': 'TZS',
          'amount': 50000,
          'tenderType': 'CASH',
          'reference': null,
          'allocations': [
            {'documentNumber': 'INV-0101', 'amount': 30000},
            {'documentNumber': 'INV-0102', 'amount': 15000},
          ],
          'onAccount': 5000,
          'balanceAfter': 0,
          'sessionUid': 's1',
          'cashierName': 'John Komba',
        });

    test('parses the response', () {
      final p = payment();
      expect(p.receiptNumber, 'RCT-0007');
      expect(p.tenderType, TenderType.cash);
      expect(p.allocations, hasLength(2));
      expect(p.allocations.first.documentNumber, 'INV-0101');
      expect(p.onAccount, 5000);
      expect(p.balanceAfter, 0);
      expect(p.receiptDate, DateTime(2026, 12, 23));
    });

    test('prints the receipt: number, customer, amount, invoices, balance', () {
      final text = buildDebtPaymentText(
          payment: payment(),
          companyName: 'Tembo',
          branchName: 'Dar',
          width: 42,
          now: DateTime(2026, 12, 23, 10, 15));
      expect(text, contains('PAYMENT RECEIPT'));
      expect(text, contains('RCT-0007'));
      expect(text, contains('Mama Neema Duka'));
      expect(text, contains('TZS 50,000.00'));
      expect(text, contains('INV-0101'));
      expect(text, contains('30,000.00'));
      expect(text, contains('KEPT AS CREDIT:'));
      expect(text, contains('BALANCE NOW OWED:'));
      expect(text, contains('John Komba'));
      for (final line in text.split('\n')) {
        expect(line.length, lessThanOrEqualTo(42), reason: line);
      }
      final copy = buildDebtPaymentText(
          payment: payment(), companyName: 'T', branchName: '', width: 32, copy: true);
      expect(copy, contains('COPY'));
    });

    test('a cash payment opens the drawer on its first print only', () {
      List<int> bytes({bool copy = false}) => buildDebtPaymentBytes(
          payment: payment(),
          companyName: 'T',
          branchName: '',
          width: 32,
          mode: 'escpos',
          copy: copy);
      // ESC p — the drawer kick.
      bool kicks(List<int> b) {
        for (var i = 0; i + 1 < b.length; i++) {
          if (b[i] == 0x1B && b[i + 1] == 0x70) return true;
        }
        return false;
      }

      expect(kicks(bytes()), isTrue);
      expect(kicks(bytes(copy: true)), isFalse);
    });
  });

  group('sales receipt on account', () {
    Receipt receipt({required List<InvoicePayment> payments}) => Receipt(
          invoice: SalesInvoice(
            id: '1',
            uid: 'inv',
            invoiceNumber: 'INV-0200',
            status: InvoiceStatus.finalised,
            customerId: '42',
            customerName: 'Mama Neema Duka',
            agentName: null,
            currency: 'TZS',
            netTotalAmount: 10000,
            vatTotalAmount: 1800,
            grossTotalAmount: 11800,
            taxSummary: null,
            finalisedAt: DateTime(2026, 12, 23, 9),
            notes: null,
          ),
          lines: [
            InvoiceLine(
              lineNo: 1,
              productCode: 'P1',
              productName: 'Cement 50kg',
              unitName: 'bag',
              quantity: 1,
              unitPriceAmount: 11800,
              lineDiscountAmount: 0,
              netAmount: 10000,
              vatAmount: 1800,
              grossAmount: 11800,
              vatRate: 0.18,
            ),
          ],
          payments: payments,
          clientTxnId: 't',
          tenderedAmount: null,
        );

    test('prints what went on account and a signature line', () {
      final r = receipt(payments: [
        InvoicePayment(
            tenderType: TenderType.cash, amount: 1800, changeAmount: 0, reference: null),
      ]);
      expect(r.onAccountAmount, 10000);
      final text = buildReceiptText(
          receipt: r,
          companyName: 'T',
          branchName: '',
          cashierName: 'c',
          width: 42,
          gift: false);
      expect(text, contains('ON ACCOUNT'));
      expect(text, contains('10,000.00'));
      expect(text, contains('Customer signature:'));
    });

    test('a fully paid sale prints no on-account line', () {
      final r = receipt(payments: [
        InvoicePayment(
            tenderType: TenderType.cash, amount: 20000, changeAmount: 8200, reference: null),
      ]);
      expect(r.onAccountAmount, 0);
      final text = buildReceiptText(
          receipt: r, companyName: 'T', branchName: '', cashierName: 'c', width: 42, gift: false);
      expect(text, isNot(contains('ON ACCOUNT')));
    });
  });
}
