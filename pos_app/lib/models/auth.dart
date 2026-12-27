import 'package:intl/intl.dart';

import '../core/json.dart';
import '../l10n/l10n.dart';

/// The authenticated user thumbnail returned with a token (`TokenResponse.AuthUser`).
class AuthUser {
  AuthUser({
    required this.uid,
    required this.username,
    required this.displayName,
    required this.isRoot,
    required this.activeCompanyUid,
    required this.activeBranchUid,
    required this.hasBranch,
  });

  final String uid;
  final String username;
  final String displayName;
  final bool isRoot;
  final String? activeCompanyUid;
  final String? activeBranchUid;
  final bool hasBranch;

  factory AuthUser.fromJson(Map<String, dynamic> j) => AuthUser(
        uid: asStrOr(j['uid']),
        username: asStrOr(j['username']),
        displayName: asStrOr(j['displayName']),
        isRoot: asBool(j['isRoot']),
        activeCompanyUid: asStr(j['activeCompanyUid']),
        activeBranchUid: asStr(j['activeBranchUid']),
        hasBranch: asBool(j['hasBranch']),
      );
}

/// `POST /auth/login` and `/auth/refresh` response.
class TokenBundle {
  TokenBundle({
    required this.accessToken,
    required this.accessTokenExpiresAt,
    required this.refreshToken,
    required this.user,
  });

  final String accessToken;

  /// Absolute expiry (the server sends epoch-seconds).
  final DateTime accessTokenExpiresAt;
  final String refreshToken;
  final AuthUser user;

  factory TokenBundle.fromJson(Map<String, dynamic> j) => TokenBundle(
        accessToken: asStrOr(j['accessToken']),
        accessTokenExpiresAt: DateTime.fromMillisecondsSinceEpoch(
          asIntOr(j['accessTokenExpiresAt']) * 1000,
          isUtc: true,
        ),
        refreshToken: asStrOr(j['refreshToken']),
        user: AuthUser.fromJson(asMap(j['user'])),
      );
}

/// `GET /auth/me` — identity + EFFECTIVE permission codes for the active scope.
/// Drives permission-aware UI (the 403 gate is the real enforcement).
class Me {
  Me({
    required this.uid,
    required this.username,
    required this.displayName,
    required this.isRoot,
    required this.activeCompanyUid,
    required this.activeBranchUid,
    required this.permissions,
    this.subscription,
  });

  final String uid;
  final String username;
  final String displayName;
  final bool isRoot;
  final String? activeCompanyUid;
  final String? activeBranchUid;
  final Set<String> permissions;

  /// The tenant's subscription, for the banner (ERP ADR-0069 D-11, ADR-0075).
  /// Null for a tenant without a plan, and from servers that predate it.
  final SubscriptionSummary? subscription;

  /// Root bypasses every check (empty permission set but `isRoot`).
  bool can(String code) => isRoot || permissions.contains(code);

  factory Me.fromJson(Map<String, dynamic> j) => Me(
        uid: asStrOr(j['uid']),
        username: asStrOr(j['username']),
        displayName: asStrOr(j['displayName']),
        isRoot: asBool(j['isRoot']),
        activeCompanyUid: asStr(j['activeCompanyUid']),
        activeBranchUid: asStr(j['activeBranchUid']),
        permissions: (j['permissions'] as List? ?? const [])
            .map((e) => e.toString())
            .toSet(),
        subscription: j['subscription'] is Map
            ? SubscriptionSummary.fromJson(asMap(j['subscription']))
            : null,
      );
}

/// The slice of the tenant's subscription every user sees (`/auth/me`).
class SubscriptionSummary {
  const SubscriptionSummary({
    required this.planName,
    required this.stage,
    this.dueDate,
    this.readOnlyFrom,
    this.suspendedFrom,
    this.openInvoiceNo,
    this.openInvoiceTotal,
    this.openInvoiceCurrency,
  });

  final String planName;

  /// TRIAL, ACTIVE, GRACE, READ_ONLY, SUSPENDED.
  final String stage;
  final DateTime? dueDate;
  final DateTime? readOnlyFrom;
  final DateTime? suspendedFrom;
  final String? openInvoiceNo;
  final num? openInvoiceTotal;
  final String? openInvoiceCurrency;

  bool get readOnly => stage == 'READ_ONLY';

  static DateTime? _date(Object? v) =>
      v is String && v.isNotEmpty ? DateTime.tryParse(v) : null;

  factory SubscriptionSummary.fromJson(Map<String, dynamic> j) => SubscriptionSummary(
        planName: asStrOr(j['planName']),
        stage: asStrOr(j['stage']),
        dueDate: _date(j['dueDate']),
        readOnlyFrom: _date(j['readOnlyFrom']),
        suspendedFrom: _date(j['suspendedFrom']),
        openInvoiceNo: asStr(j['openInvoiceNo']),
        openInvoiceTotal: j['openInvoiceTotal'] is num ? j['openInvoiceTotal'] as num : null,
        openInvoiceCurrency: asStr(j['openInvoiceCurrency']),
      );

  static String _day(DateTime d) => DateFormat('d MMM y').format(d);

  /// The banner the till shows, or null when there is nothing to say. Same
  /// wording and 7-day lead as the web (ERP ADR-0069 D-6).
  String? bannerMessage({DateTime? today}) {
    final now = today ?? DateTime.now();
    final day = DateTime(now.year, now.month, now.day);
    final t = L10n.ui;
    final invoice = openInvoiceNo == null
        ? ''
        : ' ${openInvoiceTotal == null ? t.msgSubInvoiceOpen(openInvoiceNo!) : t.msgSubInvoiceOpenTotal(
                openInvoiceNo!, openInvoiceCurrency ?? '',
                NumberFormat('#,##0.00', 'en_US').format(openInvoiceTotal))}';
    switch (stage) {
      case 'TRIAL':
      case 'ACTIVE':
        final due = dueDate;
        if (due == null || due.difference(day).inDays > 7) return null;
        return '${stage == 'TRIAL' ? t.msgSubTrialEnds(_day(due)) : t.msgSubDue(_day(due))}$invoice';
      case 'GRACE':
        return '${readOnlyFrom == null ? t.msgSubGraceSoon : t.msgSubGraceOn(_day(readOnlyFrom!))}'
            '$invoice';
      case 'READ_ONLY':
        return '${t.msgSubReadOnly}$invoice';
      default:
        return null;
    }
  }
}

/// `GET /auth/my-branches` — a branch the caller may switch to (self-scoped).
/// NOTE: carries `branchUid` but no numeric branch id (see [Branch] resolution).
class UserBranch {
  UserBranch({
    required this.uid,
    required this.branchUid,
    required this.branchCode,
    required this.branchName,
    required this.companyUid,
    required this.isDefault,
  });

  final String uid;
  final String branchUid;
  final String branchCode;
  final String branchName;
  final String companyUid;
  final bool isDefault;

  factory UserBranch.fromJson(Map<String, dynamic> j) => UserBranch(
        uid: asStrOr(j['uid']),
        branchUid: asStrOr(j['branchUid']),
        branchCode: asStrOr(j['branchCode']),
        branchName: asStrOr(j['branchName']),
        companyUid: asStrOr(j['companyUid']),
        isDefault: asBool(j['isDefault']),
      );
}

/// The seven POS permission codes + the cross-module reads the client gates on.
class Perms {
  Perms._();
  static const saleCreate = 'POS.SALE.CREATE';
  static const saleVoid = 'POS.SALE.VOID';
  static const saleAgeOverride = 'POS.SALE.AGE_OVERRIDE';
  /// Approves discounts above the ceiling, and complimentary sales.
  static const discountOverride = 'SALES.DISCOUNT.OVERRIDE';
  static const sessionOpen = 'POS.SESSION.OPEN';
  static const sessionClose = 'POS.SESSION.CLOSE';
  static const sessionView = 'POS.SESSION.VIEW';
  static const sessionReconcile = 'POS.SESSION.RECONCILE';
  static const expenseRecord = 'POS.EXPENSE.RECORD';
  static const tillView = 'POS.TILL.VIEW';
  static const tillManage = 'POS.TILL.MANAGE';
  /// Switch a till offline by hand while the server answers (ADR-0068 D-1).
  static const offlineSwitch = 'POS.OFFLINE.SWITCH';
  // restaurant orders (ERP ADR-0065)
  static const restaurantOrderManage = 'RESTAURANT.ORDER.MANAGE';
  static const restaurantOrderVoid = 'RESTAURANT.ORDER.VOID';
  static const restaurantKitchenManage = 'RESTAURANT.KITCHEN.MANAGE';
  static const restaurantSetupManage = 'RESTAURANT.SETUP.MANAGE';
  // cross-module reads
  static const productView = 'PRODUCT.VIEW';
  static const productManage = 'PRODUCT.MANAGE';
  static const customerView = 'CUSTOMER.VIEW';
  static const agentView = 'AGENT.VIEW';
  static const branchView = 'BRANCH.VIEW';
  static const salesInvoiceView = 'SALES.INVOICE.VIEW';
  // G-44: credit at the till
  /// Read a customer's balance (the till's account panel).
  static const arView = 'AR.VIEW';
  /// Take a customer's payment against what they owe (debt payment).
  static const arReceiptRecord = 'AR.RECEIPT.RECORD';
  /// Approves a sale on account that goes over the customer's credit limit.
  static const creditOverride = 'SALES.CREDIT.OVERRIDE';
  // pharmacy (ERP ADR-0087)
  /// Selling a gift voucher (ERP ADR-0086).
  static const voucherSell = 'POS.VOUCHER.SELL';
  static const prescriptionView = 'PHARMACY.PRESCRIPTION.VIEW';
  static const prescriptionRecord = 'PHARMACY.PRESCRIPTION.RECORD';
  static const prescriptionOverride = 'PHARMACY.PRESCRIPTION.OVERRIDE';
}
