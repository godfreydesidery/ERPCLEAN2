import { Routes } from '@angular/router';
import {
  requireAllPermissions,
  requireAnyPermission,
  requirePermission,
} from '../../core/auth/permission.guard';

/**
 * Admin (IAM) feature routes, lazy-loaded from app.routes.ts.
 * Slice 1: companies + branches. Slice 3: roles + role-grants.
 * Each feature route is guarded by its view permission — a user lacking it is redirected to the
 * neutral admin home rather than landing on a screen they can't use. The default ('') goes to home,
 * NOT companies, so no user is dropped onto a permissioned screen by the redirect.
 * Path params (`:companyUid`, `:uid`) are bound to required component inputs via withComponentInputBinding.
 */
export const ADMIN_ROUTES: Routes = [
  {
    path: 'home',
    loadComponent: () =>
      import('./home/admin-home.component').then((m) => m.AdminHomeComponent),
  },
  {
    // Platform console (MULTITENANCY-PLAN R-2). Guard code == backend @perm.has('ORG.CREATE').
    path: 'platform/tenants',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () =>
      import('./platform/tenant-list.component').then((m) => m.TenantListComponent),
  },
  {
    // One tenant's subscription (ADR-0069). Reading needs ORG.CREATE, like the tenant list.
    path: 'platform/tenants/uid/:uid/subscription',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () =>
      import('./platform/tenant-subscription.component').then((m) => m.TenantSubscriptionComponent),
  },
  {
    // Subscriptions desk (ADR-0075): overview, due list, upgrade requests. Reads need ORG.CREATE.
    path: 'platform/subscriptions',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () =>
      import('./platform/subscriptions-desk.component').then((m) => m.SubscriptionsDeskComponent),
  },
  {
    // Price list (ADR-0075). Reading needs ORG.CREATE; saving needs ORG.SUSPEND (button gated).
    path: 'platform/subscription-prices',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () =>
      import('./platform/subscription-prices.component').then((m) => m.SubscriptionPricesComponent),
  },
  {
    // Bank and mobile money details tenants pay into (ADR-0089). Saving needs ORG.SUSPEND.
    path: 'platform/subscription-payment-methods',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () =>
      import('./platform/payment-methods.component').then((m) => m.PaymentMethodsComponent),
  },
  {
    // Prepaid SMS bundles sold to tenants (ADR-0090). Saving needs ORG.SUSPEND.
    path: 'platform/sms-bundles',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () => import('./platform/sms-bundles.component').then((m) => m.SmsBundlesComponent),
  },
  {
    // The platform's own sending accounts. Reading needs ORG.CREATE; the server lets only root save.
    path: 'platform/notification-accounts',
    canActivate: [requirePermission('ORG.CREATE')],
    data: { platform: true },
    loadComponent: () =>
      import('./notifications/notification-accounts.component').then((m) => m.NotificationAccountsComponent),
  },
  {
    // What each tenant sends, daily limits and stops. The server lets only root in.
    path: 'platform/notification-sending',
    canActivate: [requirePermission('ORG.CREATE')],
    loadComponent: () =>
      import('./notifications/platform-sending.component').then((m) => m.PlatformSendingComponent),
  },
  {
    // Each line follows the permission of the screen it links to (ADR-0094); these are all of them.
    path: 'setup-check',
    canActivate: [requireAnyPermission(
      'COMPANY.MANAGE', 'CASH.ACCOUNT.MANAGE', 'SALES.SETTINGS.MANAGE', 'CASH.ENTRY.RECORD',
      'PRODUCT.MANAGE', 'AP.BILL.ENTER', 'STOCK.COUNT.VIEW', 'USER.VIEW',
    )],
    loadComponent: () =>
      import('./setup-check/setup-check.component').then((m) => m.SetupCheckComponent),
  },
  {
    // The tenant administrator's own subscription. Guard == backend @perm.has('COMPANY.MANAGE').
    path: 'my-subscription',
    canActivate: [requirePermission('COMPANY.MANAGE')],
    loadComponent: () =>
      import('./my-subscription/my-subscription.component').then((m) => m.MySubscriptionComponent),
  },
  {
    // Where a permission guard sends a user whose missing permission belongs to a module outside
    // the plan (?module=<code>). Open to any signed-in user.
    path: 'not-in-plan',
    loadComponent: () =>
      import('./my-subscription/not-in-plan.component').then((m) => m.NotInPlanComponent),
  },
  {
    path: 'companies',
    canActivate: [requirePermission('COMPANY.VIEW')],
    loadComponent: () =>
      import('./company/company-list.component').then((m) => m.CompanyListComponent),
  },
  {
    // Standalone branch management: pick a company you can act in (scoped picker), then manage its
    // branches. Reachable with only BRANCH.VIEW — no COMPANY.VIEW needed (unlike the nested route
    // below, whose only entry point is the COMPANY.VIEW-gated Companies screen).
    path: 'branches',
    canActivate: [requirePermission('BRANCH.VIEW')],
    loadComponent: () =>
      import('./branch/branch-admin.component').then((m) => m.BranchAdminComponent),
  },
  {
    path: 'companies/:companyUid/branches',
    canActivate: [requirePermission('BRANCH.VIEW')],
    loadComponent: () =>
      import('./branch/branch-list.component').then((m) => m.BranchListComponent),
  },
  {
    path: 'roles',
    canActivate: [requirePermission('ROLE.VIEW')],
    loadComponent: () =>
      import('./role/role-list.component').then((m) => m.RoleListComponent),
  },
  {
    path: 'roles/uid/:uid',
    canActivate: [requirePermission('ROLE.ADMIN')],
    loadComponent: () =>
      import('./role/role-edit.component').then((m) => m.RoleEditComponent),
  },
  {
    path: 'role-grants',
    canActivate: [requirePermission('ROLE.MANAGE')],
    loadComponent: () =>
      import('./user-role/grant-role.component').then((m) => m.GrantRoleComponent),
  },
  {
    path: 'users',
    canActivate: [requirePermission('USER.VIEW')],
    loadComponent: () =>
      import('./user/user-list.component').then((m) => m.UserListComponent),
  },
  {
    path: 'users/uid/:uid',
    canActivate: [requirePermission('USER.VIEW')],
    loadComponent: () =>
      import('./user/user-detail.component').then((m) => m.UserDetailComponent),
  },
  {
    path: 'audit',
    canActivate: [requirePermission('AUDIT.VIEW')],
    loadComponent: () =>
      import('./audit/audit-list.component').then((m) => m.AuditListComponent),
  },
  // ── Parties ───────────────────────────────────────────────────────────────
  {
    path: 'customers',
    canActivate: [requirePermission('CUSTOMER.VIEW')],
    loadComponent: () =>
      import('./parties/customer-list.component').then((m) => m.CustomerListComponent),
  },
  {
    path: 'customers/uid/:uid',
    canActivate: [requirePermission('CUSTOMER.VIEW')],
    loadComponent: () =>
      import('./parties/customer-detail.component').then((m) => m.CustomerDetailComponent),
  },
  {
    path: 'suppliers',
    canActivate: [requirePermission('SUPPLIER.VIEW')],
    loadComponent: () =>
      import('./parties/supplier-list.component').then((m) => m.SupplierListComponent),
  },
  {
    path: 'suppliers/uid/:uid',
    canActivate: [requirePermission('SUPPLIER.VIEW')],
    loadComponent: () =>
      import('./parties/supplier-detail.component').then((m) => m.SupplierDetailComponent),
  },
  {
    path: 'agents',
    canActivate: [requirePermission('AGENT.VIEW')],
    loadComponent: () =>
      import('./parties/agent-list.component').then((m) => m.AgentListComponent),
  },
  {
    path: 'agents/uid/:uid',
    canActivate: [requirePermission('AGENT.VIEW')],
    loadComponent: () =>
      import('./parties/agent-detail.component').then((m) => m.AgentDetailComponent),
  },
  // ── Products ──────────────────────────────────────────────────────────────
  {
    path: 'products',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/product-list.component').then((m) => m.ProductListComponent),
  },
  {
    path: 'products/labels',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/product-labels.component').then((m) => m.ProductLabelsComponent),
  },
  {
    path: 'products/scale-labels',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/scale-labels.component').then((m) => m.ScaleLabelsComponent),
  },
  {
    path: 'products/variants',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/variant-groups.component').then((m) => m.VariantGroupsComponent),
  },
  {
    path: 'products/variants/uid/:uid',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/variant-group-detail.component').then((m) => m.VariantGroupDetailComponent),
  },
  {
    path: 'products/attributes',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/product-attributes.component').then((m) => m.ProductAttributesComponent),
  },
  {
    path: 'products/uid/:uid',
    canActivate: [requirePermission('PRODUCT.VIEW')],
    loadComponent: () =>
      import('./products/product-detail.component').then((m) => m.ProductDetailComponent),
  },
  // Product Master — full-wizard create + edit form.
  {
    path: 'products/master',
    canActivate: [requirePermission('PRODUCT.MANAGE')],
    loadComponent: () =>
      import('./products/product-master.component').then((m) => m.ProductMasterComponent),
  },
  {
    path: 'products/master/uid/:uid',
    canActivate: [requirePermission('PRODUCT.MANAGE')],
    loadComponent: () =>
      import('./products/product-master.component').then((m) => m.ProductMasterComponent),
  },
  {
    path: 'price-lists',
    canActivate: [requirePermission('PRICELIST.VIEW')],
    loadComponent: () =>
      import('./products/price-list-list.component').then((m) => m.PriceListListComponent),
  },
  {
    path: 'units',
    canActivate: [requirePermission('UOM.VIEW')],
    loadComponent: () =>
      import('./products/units-of-measure-list.component').then((m) => m.UnitsOfMeasureListComponent),
  },
  // ── Bulk / Mass Data Operations ──────────────────────────────────────────
  {
    // Generic Excel bulk-import wizard (template → validate → commit), driven off
    // GET /bulk/entities. Admitted by ANY of the import codes — including PRICE.MASS_UPDATE for the
    // "Product prices & cost" import and STOCK.IMPORT for the "Stock on-hand levels" import that live
    // in this wizard, so a role holding only one code can reach it. The endpoint itself 403s when the
    // caller can import nothing, which the component renders as its own calm "no permission" state
    // rather than a hard route bounce for a role holding only one code. PRODUCT.BRANCH.ASSIGN admits
    // the "Branch menu & prices" import (ADR-0073) — the code its single-item endpoints already use.
    path: 'bulk-import',
    canActivate: [
      requireAnyPermission(
        'PRODUCT.IMPORT',
        'CUSTOMER.IMPORT',
        'SUPPLIER.IMPORT',
        'PRICE.MASS_UPDATE',
        'STOCK.IMPORT',
        'PRODUCT.BRANCH.ASSIGN',
        // G-52 go-live imports — each entity's own endpoint code (opening trial balance, customer and
        // supplier open items, fixed-asset take-on, employees).
        'GL.MANAGE',
        'AR.OPENING.SET',
        'AP.OPENING.SET',
        'FA.REGISTER.MANAGE',
        'HR.EMPLOYEE.MANAGE',
      ),
    ],
    loadComponent: () =>
      import('./bulk/bulk-import.component').then((m) => m.BulkImportComponent),
  },
  {
    path: 'mass-price-change',
    canActivate: [requirePermission('PRICE.MASS_UPDATE')],
    loadComponent: () =>
      import('./bulk/mass-price-change.component').then((m) => m.MassPriceChangeComponent),
  },
  // ── Routes ───────────────────────────────────────────────────────────────
  {
    path: 'routes',
    canActivate: [requirePermission('ROUTE.VIEW')],
    loadComponent: () =>
      import('./routes/route-list.component').then((m) => m.RouteListComponent),
  },
  {
    path: 'routes/uid/:uid',
    canActivate: [requirePermission('ROUTE.VIEW')],
    loadComponent: () =>
      import('./routes/route-detail.component').then((m) => m.RouteDetailComponent),
  },
  // ── Sales Orders (O2C) ────────────────────────────────────────────────────
  {
    path: 'quotations',
    canActivate: [requirePermission('SALES.QUOTE.VIEW')],
    loadComponent: () =>
      import('./sales/quotation-list.component').then((m) => m.QuotationListComponent),
  },
  {
    path: 'quotations/uid/:uid',
    canActivate: [requirePermission('SALES.QUOTE.VIEW')],
    loadComponent: () =>
      import('./sales/quotation-detail.component').then((m) => m.QuotationDetailComponent),
  },
  {
    path: 'sales-orders',
    canActivate: [requirePermission('SALES.ORDER.VIEW')],
    loadComponent: () =>
      import('./sales/sales-order-list.component').then((m) => m.SalesOrderListComponent),
  },
  {
    path: 'sales-orders/uid/:uid',
    canActivate: [requirePermission('SALES.ORDER.VIEW')],
    loadComponent: () =>
      import('./sales/sales-order-detail.component').then((m) => m.SalesOrderDetailComponent),
  },
  {
    path: 'deliveries',
    canActivate: [requirePermission('SALES.DELIVERY.VIEW')],
    loadComponent: () =>
      import('./sales/delivery-list.component').then((m) => m.DeliveryListComponent),
  },
  {
    path: 'deliveries/create',
    canActivate: [requirePermission('SALES.DELIVERY.CREATE')],
    loadComponent: () =>
      import('./sales/delivery-create.component').then((m) => m.DeliveryCreateComponent),
  },
  {
    path: 'deliveries/uid/:uid',
    canActivate: [requirePermission('SALES.DELIVERY.VIEW')],
    loadComponent: () =>
      import('./sales/delivery-detail.component').then((m) => m.DeliveryDetailComponent),
  },
  // ── Sales Returns (RMA) ───────────────────────────────────────────────────
  {
    path: 'sales-returns',
    canActivate: [requirePermission('SALES.RETURN.VIEW')],
    loadComponent: () =>
      import('./sales/sales-return-list.component').then((m) => m.SalesReturnListComponent),
  },
  {
    path: 'sales-returns/create',
    canActivate: [requirePermission('SALES.RETURN.CREATE')],
    loadComponent: () =>
      import('./sales/sales-return-create.component').then((m) => m.SalesReturnCreateComponent),
  },
  {
    path: 'sales-returns/uid/:uid',
    canActivate: [requirePermission('SALES.RETURN.VIEW')],
    loadComponent: () =>
      import('./sales/sales-return-detail.component').then((m) => m.SalesReturnDetailComponent),
  },
  // ── Sales Invoices ─────────────────────────────────────────────────────────
  {
    path: 'sales-invoices',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./sales/sales-invoice-list.component').then((m) => m.SalesInvoiceListComponent),
  },
  {
    path: 'sales-invoices/uid/:uid',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./sales/sales-invoice-detail.component').then((m) => m.SalesInvoiceDetailComponent),
  },
  {
    path: 'tax-rates',
    canActivate: [requirePermission('TAXRATE.VIEW')],
    loadComponent: () =>
      import('./sales/tax-rate-list.component').then((m) => m.TaxRateListComponent),
  },
  // ── Stock ─────────────────────────────────────────────────────────────────
  {
    path: 'stock',
    canActivate: [requirePermission('STOCK.VIEW')],
    loadComponent: () =>
      import('./stock/stock-list.component').then((m) => m.StockListComponent),
  },
  // ADM-29: menu entry "Adjust Stock" — the On-Hand screen with its Adjust Stock form open.
  {
    path: 'stock/adjust',
    canActivate: [requirePermission('STOCK.VIEW')],
    data: { openAdjust: true },
    loadComponent: () =>
      import('./stock/stock-list.component').then((m) => m.StockListComponent),
  },
  // ── Stock Locations / Batches / Serials ──────────────────────────────────
  {
    path: 'stock/locations',
    canActivate: [requirePermission('STOCK.LOCATION.VIEW')],
    loadComponent: () =>
      import('./stock/locations/stock-location-list.component').then(
        (m) => m.StockLocationListComponent,
      ),
  },
  {
    path: 'stock/batches',
    canActivate: [requirePermission('INVENTORY.EXPIRY.VIEW')],
    loadComponent: () =>
      import('./stock/batches/stock-batch-list.component').then(
        (m) => m.StockBatchListComponent,
      ),
  },
  {
    path: 'stock/batches/trace',
    canActivate: [requirePermission('INVENTORY.BATCH.VIEW')],
    loadComponent: () =>
      import('./stock/batches/batch-trace.component').then((m) => m.BatchTraceComponent),
  },
  // Stock write-offs (ADR-0083). Someone who may only create sees their own documents (ADR-0085 B).
  {
    path: 'stock/write-offs',
    canActivate: [requireAnyPermission('INVENTORY.EXPIRY.VIEW', 'STOCK.WRITEOFF.CREATE')],
    loadComponent: () =>
      import('./stock/write-offs/write-off-list.component').then((m) => m.WriteOffListComponent),
  },
  {
    path: 'stock/write-offs/create',
    canActivate: [requirePermission('STOCK.WRITEOFF.CREATE')],
    loadComponent: () =>
      import('./stock/write-offs/write-off-edit.component').then((m) => m.WriteOffEditComponent),
  },
  {
    path: 'stock/write-offs/uid/:uid',
    canActivate: [requireAnyPermission('INVENTORY.EXPIRY.VIEW', 'STOCK.WRITEOFF.CREATE')],
    loadComponent: () =>
      import('./stock/write-offs/write-off-detail.component').then((m) => m.WriteOffDetailComponent),
  },
  {
    path: 'stock/write-offs/uid/:uid/edit',
    canActivate: [requirePermission('STOCK.WRITEOFF.CREATE')],
    loadComponent: () =>
      import('./stock/write-offs/write-off-edit.component').then((m) => m.WriteOffEditComponent),
  },
  {
    path: 'stock/serials',
    canActivate: [requirePermission('STOCK.VIEW')],
    loadComponent: () =>
      import('./stock/serials/stock-serial-list.component').then(
        (m) => m.StockSerialListComponent,
      ),
  },
  {
    path: 'stock/serials/register',
    canActivate: [requirePermission('STOCK.ADJUST')],
    loadComponent: () =>
      import('./stock/serials/register-serials.component').then(
        (m) => m.RegisterSerialsComponent,
      ),
  },
  // Counter lookup (K-2026-08-30 #3). Guard = PRODUCT.VIEW AND STOCK.VIEW, matching the
  // @PreAuthorize on ItemInquiryController exactly — guarding on only one of a conjunction opens
  // the page and then 403s its only request, which reads to the user as a broken screen.
  {
    path: 'stock/item-inquiry',
    canActivate: [requireAllPermissions('PRODUCT.VIEW', 'STOCK.VIEW')],
    loadComponent: () =>
      import('./stock/item-inquiry.component').then((m) => m.ItemInquiryComponent),
  },
  // ── Inventory Valuation ───────────────────────────────────────────────────
  {
    path: 'stock/valuation',
    canActivate: [requirePermission('INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/stock-valuation-report.component').then(
        (m) => m.StockValuationReportComponent,
      ),
  },
  {
    path: 'stock/valuation/opening',
    canActivate: [requirePermission('INVENTORY.OPENING.SET')],
    loadComponent: () =>
      import('./inventory-valuation/opening-valuation.component').then(
        (m) => m.OpeningValuationComponent,
      ),
  },
  // ── Purchases ─────────────────────────────────────────────────────────────
  {
    path: 'purchase-orders',
    canActivate: [requirePermission('PURCHASE.ORDER.VIEW')],
    loadComponent: () =>
      import('./purchases/purchase-order-list.component').then((m) => m.PurchaseOrderListComponent),
  },
  {
    path: 'purchase-orders/uid/:uid',
    canActivate: [requirePermission('PURCHASE.ORDER.VIEW')],
    loadComponent: () =>
      import('./purchases/purchase-order-detail.component').then((m) => m.PurchaseOrderDetailComponent),
  },
  {
    path: 'goods-receipts',
    canActivate: [requirePermission('PURCHASE.GOODS_RECEIPT.VIEW')],
    loadComponent: () =>
      import('./purchases/goods-receipt-list.component').then((m) => m.GoodsReceiptListComponent),
  },
  {
    path: 'goods-receipts/create',
    canActivate: [requirePermission('PURCHASE.RECEIVE')],
    loadComponent: () =>
      import('./purchases/goods-receipt-create.component').then((m) => m.GoodsReceiptCreateComponent),
  },
  {
    // K3 — receive stock that arrived with no LPO. The guard code must EQUAL the backend
    // permission on POST /goods-receipts/direct, or a 403 would read to the user as "cannot open".
    path: 'goods-receipts/direct',
    canActivate: [requirePermission('PURCHASE.RECEIVE.DIRECT')],
    loadComponent: () =>
      import('./purchases/direct-goods-receipt.component').then((m) => m.DirectGoodsReceiptComponent),
  },
  {
    path: 'goods-receipts/uid/:uid',
    canActivate: [requirePermission('PURCHASE.GOODS_RECEIPT.VIEW')],
    loadComponent: () =>
      import('./purchases/goods-receipt-detail.component').then((m) => m.GoodsReceiptDetailComponent),
  },
  // ── Purchase reports ──────────────────────────────────────────────────────
  // Each guard is IDENTICAL to its endpoint's @PreAuthorize on PurchaseReportController (and to
  // the nav entry), and reuses the code of the screen that already shows the same figures:
  // receipts at PURCHASE.GOODS_RECEIPT.VIEW, orders at PURCHASE.ORDER.VIEW, and price variance —
  // order prices beside receipt costs — at both.
  {
    path: 'reports/purchases/goods-received',
    canActivate: [requirePermission('PURCHASE.GOODS_RECEIPT.VIEW')],
    loadComponent: () =>
      import('./purchases/reports/goods-received-register.component').then(
        (m) => m.GoodsReceivedRegisterComponent,
      ),
  },
  {
    path: 'reports/purchases/by-supplier',
    canActivate: [requirePermission('PURCHASE.GOODS_RECEIPT.VIEW')],
    loadComponent: () =>
      import('./purchases/reports/purchases-by-supplier.component').then(
        (m) => m.PurchasesBySupplierComponent,
      ),
  },
  {
    path: 'reports/purchases/open-orders',
    canActivate: [requirePermission('PURCHASE.ORDER.VIEW')],
    loadComponent: () =>
      import('./purchases/reports/open-purchase-orders.component').then(
        (m) => m.OpenPurchaseOrdersComponent,
      ),
  },
  {
    path: 'reports/purchases/price-variance',
    canActivate: [requireAllPermissions('PURCHASE.ORDER.VIEW', 'PURCHASE.GOODS_RECEIPT.VIEW')],
    loadComponent: () =>
      import('./purchases/reports/purchase-price-variance.component').then(
        (m) => m.PurchasePriceVarianceComponent,
      ),
  },
  {
    // GRNI (B-15): receipts beside the supplier bills that claim them — both codes, as the endpoint.
    path: 'reports/purchases/grni',
    canActivate: [requireAllPermissions('PURCHASE.GOODS_RECEIPT.VIEW', 'AP.VIEW')],
    loadComponent: () =>
      import('./purchases/reports/grni-report.component').then((m) => m.GrniReportComponent),
  },
  // ── General Ledger (Accounting) ───────────────────────────────────────────
  {
    path: 'gl/accounts',
    canActivate: [requirePermission('GL.VIEW')],
    loadComponent: () =>
      import('./gl/chart-of-accounts-list.component').then((m) => m.ChartOfAccountsListComponent),
  },
  {
    path: 'gl/journals',
    canActivate: [requirePermission('GL.VIEW')],
    loadComponent: () =>
      import('./gl/journal-entry-list.component').then((m) => m.JournalEntryListComponent),
  },
  {
    path: 'gl/journals/post',
    canActivate: [requirePermission('GL.POST')],
    loadComponent: () =>
      import('./gl/post-journal.component').then((m) => m.PostJournalComponent),
  },
  {
    path: 'gl/journals/uid/:uid',
    canActivate: [requirePermission('GL.VIEW')],
    loadComponent: () =>
      import('./gl/journal-entry-detail.component').then((m) => m.JournalEntryDetailComponent),
  },
  {
    path: 'gl/trial-balance',
    canActivate: [requirePermission('GL.VIEW')],
    loadComponent: () =>
      import('./gl/trial-balance.component').then((m) => m.TrialBalanceComponent),
  },
  {
    path: 'gl/posting-exceptions',
    canActivate: [requirePermission('GL.VIEW')],
    loadComponent: () =>
      import('./gl/posting-exceptions.component').then((m) => m.PostingExceptionsComponent),
  },
  // G-59: the audit pack workbook. Gate = GET /api/v1/gl/audit-pack/export (GL.VIEW AND REPORT.EXPORT).
  {
    path: 'gl/audit-pack',
    canActivate: [requireAllPermissions('GL.VIEW', 'REPORT.EXPORT')],
    loadComponent: () =>
      import('./gl/audit-pack.component').then((m) => m.AuditPackComponent),
  },
  {
    path: 'gl/periods',
    canActivate: [requirePermission('GL.VIEW')],
    loadComponent: () =>
      import('./gl/fiscal-periods.component').then((m) => m.FiscalPeriodsComponent),
  },
  {
    path: 'gl/config',
    canActivate: [requirePermission('GL.MANAGE')],
    loadComponent: () =>
      import('./gl/gl-config.component').then((m) => m.GlConfigComponent),
  },
  // ── Accounts Receivable ───────────────────────────────────────────────────
  {
    path: 'ar/invoices',
    canActivate: [requirePermission('AR.VIEW')],
    loadComponent: () =>
      import('./ar/ar-invoices-list.component').then((m) => m.ArInvoicesListComponent),
  },
  {
    path: 'ar/receipts/record',
    canActivate: [requirePermission('AR.RECEIPT.RECORD')],
    loadComponent: () =>
      import('./ar/record-receipt.component').then((m) => m.RecordReceiptComponent),
  },
  {
    path: 'ar/statement',
    canActivate: [requirePermission('AR.STATEMENT.VIEW')],
    loadComponent: () =>
      import('./ar/customer-statement.component').then((m) => m.CustomerStatementComponent),
  },
  {
    // F-33: customer sub-ledger vs the AR control account. Gate = GET /ar/reconciliation (AR.VIEW).
    path: 'ar/reconciliation',
    canActivate: [requirePermission('AR.VIEW')],
    loadComponent: () =>
      import('./ar/ar-reconciliation.component').then((m) => m.ArReconciliationComponent),
  },
  {
    path: 'ar/opening-balance',
    canActivate: [requirePermission('AR.OPENING.SET')],
    loadComponent: () =>
      import('./ar/ar-opening-balance.component').then((m) => m.ArOpeningBalanceComponent),
  },
  // ── Accounts Payable ──────────────────────────────────────────────────────
  {
    path: 'ap/supplier-bills',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/supplier-bills-list.component').then((m) => m.SupplierBillsListComponent),
  },
  {
    path: 'ap/supplier-bills/enter',
    canActivate: [requirePermission('AP.BILL.ENTER')],
    loadComponent: () =>
      import('./ap/enter-bill.component').then((m) => m.EnterBillComponent),
  },
  {
    path: 'ap/supplier-bills/uid/:uid',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/bill-detail.component').then((m) => m.BillDetailComponent),
  },
  {
    path: 'ap/payments/record',
    canActivate: [requirePermission('AP.PAYMENT.RUN')],
    loadComponent: () =>
      import('./ap/record-payment.component').then((m) => m.RecordPaymentComponent),
  },
  {
    path: 'ap/statement',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/supplier-statement.component').then((m) => m.SupplierStatementComponent),
  },
  {
    path: 'ap/opening-balance',
    canActivate: [requirePermission('AP.OPENING.SET')],
    loadComponent: () =>
      import('./ap/ap-opening-balance.component').then((m) => m.ApOpeningBalanceComponent),
  },
  // ── Cash & Bank ───────────────────────────────────────────────────────────
  {
    path: 'cash/accounts',
    canActivate: [requirePermission('CASH.VIEW')],
    loadComponent: () =>
      import('./cashbank/cash-accounts-list.component').then((m) => m.CashAccountsListComponent),
  },
  {
    path: 'cash/transfers/record',
    canActivate: [requirePermission('CASH.TRANSFER')],
    loadComponent: () =>
      import('./cashbank/record-transfer.component').then((m) => m.RecordTransferComponent),
  },
  {
    path: 'cash/expenses/record',
    canActivate: [requirePermission('CASH.ENTRY.RECORD')],
    loadComponent: () =>
      import('./cashbank/record-expense.component').then((m) => m.RecordExpenseComponent),
  },
  {
    path: 'cash/entries/record',
    canActivate: [requirePermission('CASH.ENTRY.RECORD')],
    loadComponent: () =>
      import('./cashbank/record-entry.component').then((m) => m.RecordEntryComponent),
  },
  {
    path: 'cash/cheques',
    canActivate: [requirePermission('CHEQUE.MANAGE')],
    loadComponent: () =>
      import('./cashbank/cheque-register.component').then((m) => m.ChequeRegisterComponent),
  },
  {
    path: 'cash/reconciliations',
    canActivate: [requirePermission('CASH.RECONCILE')],
    loadComponent: () =>
      import('./cashbank/bank-reconciliation.component').then((m) => m.BankReconciliationComponent),
  },
  {
    path: 'cash/statement',
    canActivate: [requirePermission('CASH.VIEW')],
    loadComponent: () =>
      import('./cashbank/cash-account-statement.component').then((m) => m.CashAccountStatementComponent),
  },
  // ── Cash Counts (ADR-0050 D-7 PR-A — end-of-day till count) ──────────────
  // Bank deposits (ADR-0084 A-10).
  {
    path: 'cash/deposits',
    canActivate: [requireAnyPermission('CASH.VIEW', 'CASH.DEPOSIT.RECORD')],
    loadComponent: () =>
      import('./cashbank/bank-deposit-list.component').then((m) => m.BankDepositListComponent),
  },
  {
    path: 'cash/deposits/new',
    canActivate: [requirePermission('CASH.DEPOSIT.RECORD')],
    loadComponent: () =>
      import('./cashbank/record-deposit.component').then((m) => m.RecordDepositComponent),
  },
  {
    path: 'cash/deposits/uid/:uid',
    canActivate: [requireAnyPermission('CASH.VIEW', 'CASH.DEPOSIT.RECORD')],
    loadComponent: () =>
      import('./cashbank/bank-deposit-detail.component').then((m) => m.BankDepositDetailComponent),
  },
  {
    path: 'cash/counts',
    canActivate: [requireAnyPermission('CASH.COUNT.VIEW', 'CASH.COUNT.MANAGE')],
    loadComponent: () =>
      import('./cashbank/cash-counts-list.component').then((m) => m.CashCountsListComponent),
  },
  {
    path: 'cash/counts/new',
    canActivate: [requirePermission('CASH.COUNT.MANAGE')],
    loadComponent: () =>
      import('./cashbank/cash-count.component').then((m) => m.CashCountComponent),
  },
  {
    // GET-by-uid is gated CASH.COUNT.VIEW server-side (ScopeGuard 'cashcount'); write actions
    // (save/reconcile) inside the component are additionally gated on CASH.COUNT.MANAGE. Admit
    // either code so a MANAGE-only role (who opens via /new then redirects here) is not bounced.
    path: 'cash/counts/uid/:uid',
    canActivate: [requireAnyPermission('CASH.COUNT.VIEW', 'CASH.COUNT.MANAGE')],
    loadComponent: () =>
      import('./cashbank/cash-count.component').then((m) => m.CashCountComponent),
  },
  // ── Petty Cash (ADR-0050 D-7 PR-B — imprest fund + disbursement/replenishment ledger) ────
  {
    path: 'petty-cash/funds',
    canActivate: [requireAnyPermission('PETTY_CASH.VIEW', 'PETTY_CASH.MANAGE')],
    loadComponent: () =>
      import('./cashbank/petty-cash-funds-list.component').then((m) => m.PettyCashFundsListComponent),
  },
  {
    path: 'petty-cash/funds/new',
    canActivate: [requirePermission('PETTY_CASH.MANAGE')],
    loadComponent: () =>
      import('./cashbank/petty-cash-fund-detail.component').then((m) => m.PettyCashFundDetailComponent),
  },
  {
    // GET-by-uid is gated PETTY_CASH.VIEW server-side (ScopeGuard 'pettycashfund'); write actions
    // (record transaction) inside the component are additionally gated on PETTY_CASH.MANAGE. Admit
    // either code so a MANAGE-only role (who creates via /new then redirects here) is not bounced.
    path: 'petty-cash/funds/uid/:uid',
    canActivate: [requireAnyPermission('PETTY_CASH.VIEW', 'PETTY_CASH.MANAGE')],
    loadComponent: () =>
      import('./cashbank/petty-cash-fund-detail.component').then((m) => m.PettyCashFundDetailComponent),
  },
  // ── Tax (VAT Returns + WHT) ───────────────────────────────────────────────
  {
    path: 'tax/vat-returns',
    canActivate: [requirePermission('VAT.VIEW')],
    loadComponent: () =>
      import('./tax/vat-returns-list.component').then((m) => m.VatReturnsListComponent),
  },
  {
    path: 'tax/vat-returns/uid/:uid',
    canActivate: [requirePermission('VAT.VIEW')],
    loadComponent: () =>
      import('./tax/vat-return-detail.component').then((m) => m.VatReturnDetailComponent),
  },
  {
    path: 'tax/wht-types',
    canActivate: [requirePermission('WHT.VIEW')],
    loadComponent: () =>
      import('./tax/wht-types-list.component').then((m) => m.WhtTypesListComponent),
  },
  {
    path: 'tax/wht-register',
    canActivate: [requirePermission('WHT.VIEW')],
    loadComponent: () =>
      import('./tax/wht-register.component').then((m) => m.WhtRegisterComponent),
  },
  // ── Financial Reporting ───────────────────────────────────────────────────
  {
    path: 'reporting/income-statement',
    canActivate: [requirePermission('REPORT.PL.VIEW')],
    loadComponent: () =>
      import('./reporting/income-statement.component').then((m) => m.IncomeStatementComponent),
  },
  {
    path: 'reporting/balance-sheet',
    canActivate: [requirePermission('REPORT.BS.VIEW')],
    loadComponent: () =>
      import('./reporting/balance-sheet.component').then((m) => m.BalanceSheetComponent),
  },
  {
    path: 'reporting/cash-flow',
    canActivate: [requirePermission('REPORT.CASHFLOW.VIEW')],
    loadComponent: () =>
      import('./reporting/cash-flow-statement.component').then((m) => m.CashFlowStatementComponent),
  },
  {
    // Same gate as the Balance Sheet — its closing column IS the Balance Sheet's equity.
    path: 'reporting/changes-in-equity',
    canActivate: [requirePermission('REPORT.BS.VIEW')],
    loadComponent: () =>
      import('./reporting/changes-in-equity.component').then((m) => m.ChangesInEquityComponent),
  },
  {
    // Built from the P&L AND the Balance Sheet — the endpoint requires both, so does the route.
    path: 'reporting/ratios',
    canActivate: [requireAllPermissions('REPORT.PL.VIEW', 'REPORT.BS.VIEW')],
    loadComponent: () =>
      import('./reporting/financial-ratios.component').then((m) => m.FinancialRatiosComponent),
  },
  // ── Owner planning (G-60) — gates equal the endpoints' own ──────────────────
  {
    path: 'reporting/branch-comparison',
    canActivate: [requirePermission('REPORT.PL.VIEW')],
    loadComponent: () =>
      import('./reporting/branch-comparison.component').then((m) => m.BranchComparisonComponent),
  },
  {
    path: 'reporting/cash-forecast',
    canActivate: [requirePermission('REPORT.CASHFLOW.VIEW')],
    loadComponent: () =>
      import('./reporting/cash-forecast.component').then((m) => m.CashForecastComponent),
  },
  {
    // The pack is a download only: its endpoint needs both statements AND the export right.
    path: 'reporting/management-pack',
    canActivate: [requireAllPermissions('REPORT.PL.VIEW', 'REPORT.BS.VIEW', 'REPORT.EXPORT')],
    loadComponent: () =>
      import('./reporting/management-pack.component').then((m) => m.ManagementPackComponent),
  },
  {
    path: 'reporting/account-ledger',
    canActivate: [requirePermission('REPORT.LEDGER.VIEW')],
    loadComponent: () =>
      import('./reporting/account-ledger.component').then((m) => m.AccountLedgerComponent),
  },
  // ── Operational Reports (SAM Electronix go-live) — distinct from the P&L/BS/CF
  // financial-statement group above (`reporting/...`); these are print-style operational
  // reports gated on the module's own VIEW permission, not a REPORT.* code.
  {
    path: 'reports/sales',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./reporting/sales-report.component').then((m) => m.SalesReportComponent),
  },
  // K-2026-08-30 #2. Cost of sales and gross profit are cost data, so (owner ruling 2026-10-10,
  // ADM-14) the report also needs INVENTORY.VALUATION.VIEW — counter staff hold only
  // SALES.INVOICE.VIEW. Equal to the endpoint's @PreAuthorize and the menu's allPermissions.
  {
    path: 'reports/profitability',
    canActivate: [requireAllPermissions('SALES.INVOICE.VIEW', 'INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./reporting/profitability-report.component').then(
        (m) => m.ProfitabilityReportComponent,
      ),
  },
  {
    // PSL-09 — same code as GET /reports/sales-fulfilment/backorders and the nav entry.
    path: 'reports/sales/backorders',
    canActivate: [requirePermission('SALES.ORDER.VIEW')],
    loadComponent: () =>
      import('./sales/reports/backorders.component').then((m) => m.BackordersComponent),
  },
  {
    // S-02 — same code as GET /reports/sales-fulfilment/delivered-not-invoiced and the nav entry.
    path: 'reports/sales/delivered-not-invoiced',
    canActivate: [requirePermission('SALES.DELIVERY.VIEW')],
    loadComponent: () =>
      import('./sales/reports/delivered-not-invoiced.component').then(
        (m) => m.DeliveredNotInvoicedComponent,
      ),
  },
  // Sales Summary (sales by customer / agent / route / branch / day / cashier) — same guard as the
  // Sales Report, which already discloses margin at it; equal to the endpoint's @PreAuthorize.
  {
    path: 'reports/sales-summary',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./reporting/sales-summary-report.component').then(
        (m) => m.SalesSummaryReportComponent,
      ),
  },
  // Conflicting duties (ADR-0084 B-4).
  {
    path: 'reports/duty-conflicts',
    canActivate: [requirePermission('AUDIT.VIEW')],
    loadComponent: () =>
      import('./reporting/duty-conflicts-report.component').then((m) => m.DutyConflictsReportComponent),
  },
  // G-29 Cashier exceptions — same code as GET /reports/cashier-exceptions and the nav entry
  // (POS.CASHUP.VIEW, managers: it shows every cashier's till).
  {
    path: 'reports/cashier-exceptions',
    canActivate: [requirePermission('POS.CASHUP.VIEW')],
    loadComponent: () =>
      import('./reporting/cashier-exceptions-report.component').then(
        (m) => m.CashierExceptionsReportComponent,
      ),
  },
  // G-29 Leakage feed — same code as GET /reports/leakage and the nav entry (POS.CASHUP.VIEW, the
  // cashier exceptions code: it shows every cashier's till).
  {
    path: 'reports/leakage',
    canActivate: [requirePermission('POS.CASHUP.VIEW')],
    loadComponent: () =>
      import('./reporting/leakage-feed.component').then((m) => m.LeakageFeedComponent),
  },
  // Daily cash-up by payment method — POS.CASHUP.VIEW (managers): it shows every cashier's takings.
  {
    path: 'reports/payment-summary',
    canActivate: [requirePermission('POS.CASHUP.VIEW')],
    loadComponent: () =>
      import('./reporting/payment-summary-report.component').then(
        (m) => m.PaymentSummaryReportComponent,
      ),
  },
  // Reorder Report — STOCK.VIEW (cost columns appear only with INVENTORY.VALUATION.VIEW).
  {
    path: 'reports/reorder',
    canActivate: [requirePermission('STOCK.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/reorder-report.component').then(
        (m) => m.ReorderReportComponent,
      ),
  },
  // Stock and Sales by Variant (#489) — either code opens it and the other side's figures are left
  // out by the server. Same pair as GET /reports/variants and the nav entry.
  {
    path: 'reports/variants',
    canActivate: [requireAnyPermission('STOCK.VIEW', 'SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./reporting/variant-report.component').then((m) => m.VariantReportComponent),
  },
  // Stock Ageing — discloses stock value, so INVENTORY.VALUATION.VIEW like the other value reports.
  {
    path: 'reports/stock-ageing',
    canActivate: [requirePermission('INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/stock-ageing-report.component').then(
        (m) => m.StockAgeingReportComponent,
      ),
  },
  {
    path: 'reports/stock',
    canActivate: [requirePermission('INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/stock-report.component').then((m) => m.StockReportComponent),
  },
  // K9: the period-windowed counterpart of reports/stock (which is a present-moment snapshot).
  // Same read gate — INVENTORY.VALUATION.VIEW — matching the backend's @PreAuthorize.
  {
    path: 'reports/stock-movement',
    canActivate: [requirePermission('INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/stock-movement-report.component').then(
        (m) => m.StockMovementReportComponent,
      ),
  },
  // The two standard product registers the shop floor asks for by name. Both read the company's
  // DEFAULT price list for the selling price; Stock Value adds cost/sale value per item and grand
  // totals, and can be run supplier-wise. Guard = INVENTORY.VALUATION.VIEW, IDENTICAL to the
  // @PreAuthorize on ProductStockReportController — a guard code that differs from the endpoint's
  // turns a 403 into what reads to the user as "the page won't open".
  {
    path: 'reports/product-list',
    canActivate: [requirePermission('INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/product-list-report.component').then(
        (m) => m.ProductListReportComponent,
      ),
  },
  {
    path: 'reports/stock-value',
    canActivate: [requirePermission('INVENTORY.VALUATION.VIEW')],
    loadComponent: () =>
      import('./inventory-valuation/stock-value-report.component').then(
        (m) => m.StockValueReportComponent,
      ),
  },
  // ── Approvals ─────────────────────────────────────────────────────────────
  {
    path: 'approvals/inbox',
    canActivate: [requirePermission('APPROVALS.DECIDE')],
    loadComponent: () =>
      import('./approvals/approval-inbox.component').then((m) => m.ApprovalInboxComponent),
  },
  {
    path: 'approvals/policies',
    canActivate: [requirePermission('APPROVALS.POLICY.VIEW')],
    loadComponent: () =>
      import('./approvals/approval-policy-list.component').then((m) => m.ApprovalPolicyListComponent),
  },
  {
    path: 'approvals/policies/uid/:uid',
    canActivate: [requirePermission('APPROVALS.POLICY.VIEW')],
    loadComponent: () =>
      import('./approvals/approval-policy-detail.component').then((m) => m.ApprovalPolicyDetailComponent),
  },
  {
    path: 'approvals/requests',
    canActivate: [requirePermission('APPROVALS.REQUEST.VIEW')],
    loadComponent: () =>
      import('./approvals/approval-request-list.component').then((m) => m.ApprovalRequestListComponent),
  },
  {
    path: 'approvals/requests/uid/:uid',
    canActivate: [requirePermission('APPROVALS.REQUEST.VIEW')],
    loadComponent: () =>
      import('./approvals/approval-request-detail.component').then((m) => m.ApprovalRequestDetailComponent),
  },
  // Payments and journals sent for approval, posted from here once approved (ADR-0084 B-2).
  {
    path: 'approvals/waiting',
    canActivate: [requireAnyPermission('AP.PAYMENT.RUN', 'GL.POST')],
    loadComponent: () =>
      import('./approvals/pending-operation-list.component').then((m) => m.PendingOperationListComponent),
  },
  {
    path: 'approvals/waiting/uid/:uid',
    canActivate: [requireAnyPermission('AP.PAYMENT.RUN', 'GL.POST', 'APPROVALS.DECIDE')],
    loadComponent: () =>
      import('./approvals/pending-operation-detail.component').then((m) => m.PendingOperationDetailComponent),
  },
  // ── Documents & PDF ───────────────────────────────────────────────────────
  {
    path: 'documents',
    canActivate: [requirePermission('DOCUMENT.VIEW')],
    loadComponent: () =>
      import('./documents/document-list.component').then((m) => m.DocumentListComponent),
  },
  {
    path: 'documents/uid/:uid',
    canActivate: [requirePermission('DOCUMENT.VIEW')],
    loadComponent: () =>
      import('./documents/document-detail.component').then((m) => m.DocumentDetailComponent),
  },
  {
    path: 'document-templates',
    canActivate: [requirePermission('DOCUMENT.TEMPLATE.MANAGE')],
    loadComponent: () =>
      import('./documents/document-template-list.component').then((m) => m.DocumentTemplateListComponent),
  },
  {
    path: 'document-branding',
    canActivate: [requirePermission('DOCUMENT.BRANDING.MANAGE')],
    loadComponent: () =>
      import('./documents/document-branding.component').then((m) => m.DocumentBrandingComponent),
  },
  // ── Notifications ─────────────────────────────────────────────────────────
  {
    path: 'notifications',
    canActivate: [requirePermission('NOTIFICATION.VIEW')],
    loadComponent: () =>
      import('./notifications/notification-inbox.component').then((m) => m.NotificationInboxComponent),
  },
  {
    path: 'notification-preferences',
    canActivate: [requirePermission('NOTIFICATION.PREFERENCE.MANAGE')],
    loadComponent: () =>
      import('./notifications/notification-preferences.component').then((m) => m.NotificationPreferencesComponent),
  },
  {
    path: 'notification-types',
    canActivate: [requirePermission('NOTIFICATION.ADMIN')],
    loadComponent: () =>
      import('./notifications/notification-types.component').then((m) => m.NotificationTypesComponent),
  },
  {
    path: 'notification-accounts',
    canActivate: [requirePermission('NOTIFICATION.PROVIDER.MANAGE')],
    loadComponent: () =>
      import('./notifications/notification-accounts.component').then((m) => m.NotificationAccountsComponent),
  },
  {
    path: 'notification-deliveries',
    canActivate: [requirePermission('NOTIFICATION.ADMIN')],
    loadComponent: () =>
      import('./notifications/notification-delivery-log.component').then((m) => m.NotificationDeliveryLogComponent),
  },
  // ── Costing (Cost Centres / Dimensions) ──────────────────────────────────
  {
    path: 'cost-centre/dimensions',
    canActivate: [requirePermission('COSTING.VIEW')],
    loadComponent: () =>
      import('./cost-centre/dimension-list.component').then((m) => m.DimensionListComponent),
  },
  {
    path: 'cost-centre/values',
    canActivate: [requirePermission('COSTING.VIEW')],
    loadComponent: () =>
      import('./cost-centre/dimension-value-list.component').then((m) => m.DimensionValueListComponent),
  },
  {
    path: 'cost-centre/values/uid/:uid',
    canActivate: [requirePermission('COSTING.VIEW')],
    loadComponent: () =>
      import('./cost-centre/dimension-value-detail.component').then((m) => m.DimensionValueDetailComponent),
  },
  {
    path: 'cost-centre/report',
    canActivate: [requirePermission('COSTING.VIEW')],
    loadComponent: () =>
      import('./cost-centre/costing-report.component').then((m) => m.CostingReportComponent),
  },
  // ── Fixed Assets ─────────────────────────────────────────────────────────────
  {
    path: 'asset-categories',
    canActivate: [requirePermission('FA.CATEGORY.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/asset-category-list.component').then((m) => m.AssetCategoryListComponent),
  },
  {
    path: 'asset-categories/uid/:uid',
    canActivate: [requirePermission('FA.CATEGORY.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/asset-category-detail.component').then((m) => m.AssetCategoryDetailComponent),
  },
  {
    path: 'fixed-assets',
    canActivate: [requirePermission('FA.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/fixed-asset-list.component').then((m) => m.FixedAssetListComponent),
  },
  {
    path: 'fixed-assets/create',
    canActivate: [requirePermission('FA.REGISTER.MANAGE')],
    loadComponent: () =>
      import('./fixed-assets/fixed-asset-create.component').then((m) => m.FixedAssetCreateComponent),
  },
  {
    path: 'fixed-assets/uid/:uid',
    canActivate: [requirePermission('FA.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/fixed-asset-detail.component').then((m) => m.FixedAssetDetailComponent),
  },
  {
    path: 'fixed-assets/reconciliation',
    canActivate: [requirePermission('FA.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/fa-reconciliation.component').then((m) => m.FaReconciliationComponent),
  },
  // FR-FA-17. Same gate as GET /api/v1/fixed-assets/register.
  {
    path: 'fixed-assets/register',
    canActivate: [requirePermission('FA.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/fa-register-report.component').then((m) => m.FaRegisterReportComponent),
  },
  {
    path: 'depreciation-runs',
    canActivate: [requirePermission('FA.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/depreciation-run-list.component').then((m) => m.DepreciationRunListComponent),
  },
  {
    path: 'depreciation-runs/post',
    canActivate: [requirePermission('FA.DEPRECIATE')],
    loadComponent: () =>
      import('./fixed-assets/depreciation-post.component').then((m) => m.DepreciationPostComponent),
  },
  {
    path: 'depreciation-runs/uid/:uid',
    canActivate: [requirePermission('FA.VIEW')],
    loadComponent: () =>
      import('./fixed-assets/depreciation-run-detail.component').then((m) => m.DepreciationRunDetailComponent),
  },
  // ── CRM ───────────────────────────────────────────────────────────────────
  {
    path: 'crm/leads',
    canActivate: [requirePermission('CRM.LEAD.VIEW')],
    loadComponent: () =>
      import('./crm/lead-list.component').then((m) => m.LeadListComponent),
  },
  {
    path: 'crm/leads/uid/:uid',
    canActivate: [requirePermission('CRM.LEAD.VIEW')],
    loadComponent: () =>
      import('./crm/lead-detail.component').then((m) => m.LeadDetailComponent),
  },
  {
    path: 'crm/opportunities',
    canActivate: [requirePermission('CRM.OPPORTUNITY.VIEW')],
    loadComponent: () =>
      import('./crm/opportunity-list.component').then((m) => m.OpportunityListComponent),
  },
  {
    path: 'crm/opportunities/create',
    canActivate: [requirePermission('CRM.OPPORTUNITY.MANAGE')],
    loadComponent: () =>
      import('./crm/opportunity-create.component').then((m) => m.OpportunityCreateComponent),
  },
  {
    path: 'crm/opportunities/uid/:uid',
    canActivate: [requirePermission('CRM.OPPORTUNITY.VIEW')],
    loadComponent: () =>
      import('./crm/opportunity-detail.component').then((m) => m.OpportunityDetailComponent),
  },
  {
    path: 'crm/pipeline',
    canActivate: [requirePermission('CRM.PIPELINE.VIEW')],
    loadComponent: () =>
      import('./crm/pipeline-dashboard.component').then((m) => m.PipelineDashboardComponent),
  },
  {
    path: 'crm/settings/pipeline-stages',
    canActivate: [requirePermission('CRM.STAGE.MANAGE')],
    loadComponent: () =>
      import('./crm/pipeline-stage-list.component').then((m) => m.PipelineStageListComponent),
  },
  // ── HR & Payroll ──────────────────────────────────────────────────────────────
  {
    path: 'hr/employees',
    canActivate: [requirePermission('HR.EMPLOYEE.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/employee-list.component').then((m) => m.EmployeeListComponent),
  },
  {
    path: 'hr/employees/uid/:uid',
    canActivate: [requirePermission('HR.EMPLOYEE.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/employee-detail.component').then((m) => m.EmployeeDetailComponent),
  },
  {
    path: 'hr/pay-components',
    canActivate: [requirePermission('HR.PAYCOMPONENT.MANAGE')],
    loadComponent: () =>
      import('./hr-payroll/pay-component-list.component').then((m) => m.PayComponentListComponent),
  },
  {
    path: 'hr/pay-components/uid/:uid',
    canActivate: [requirePermission('HR.PAYCOMPONENT.MANAGE')],
    loadComponent: () =>
      import('./hr-payroll/pay-component-detail.component').then((m) => m.PayComponentDetailComponent),
  },
  {
    path: 'hr/payroll-runs',
    canActivate: [requirePermission('HR.PAYROLL.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/payroll-run-list.component').then((m) => m.PayrollRunListComponent),
  },
  {
    path: 'hr/payroll-runs/uid/:uid',
    canActivate: [requirePermission('HR.PAYROLL.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/payroll-run-detail.component').then((m) => m.PayrollRunDetailComponent),
  },
  // FR-HR-23. Same gate as the payroll-run screens and GET /api/v1/reports/payroll-statutory.
  {
    path: 'reports/payroll-statutory',
    canActivate: [requirePermission('HR.PAYROLL.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/payroll-statutory-report.component').then(
        (m) => m.PayrollStatutoryReportComponent,
      ),
  },
  // G-59: payroll runs vs their GL journals. Same pair as GET /api/v1/reports/payroll-gl-reconciliation.
  {
    path: 'reports/payroll-gl-reconciliation',
    canActivate: [requireAllPermissions('HR.PAYROLL.VIEW', 'GL.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/payroll-gl-reconciliation.component').then(
        (m) => m.PayrollGlReconciliationComponent,
      ),
  },
  {
    path: 'hr/payslips/uid/:uid',
    canActivate: [requirePermission('HR.PAYROLL.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/payslip-detail.component').then((m) => m.PayslipDetailComponent),
  },
  {
    path: 'hr/leave-requests',
    canActivate: [requirePermission('HR.LEAVE.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/leave-request-list.component').then((m) => m.LeaveRequestListComponent),
  },
  {
    path: 'hr/leave-requests/uid/:uid',
    canActivate: [requirePermission('HR.LEAVE.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/leave-request-detail.component').then((m) => m.LeaveRequestDetailComponent),
  },
  {
    path: 'hr/loans',
    canActivate: [requirePermission('HR.LOAN.MANAGE')],
    loadComponent: () =>
      import('./hr-payroll/loan-list.component').then((m) => m.LoanListComponent),
  },
  {
    path: 'hr/loans/uid/:uid',
    canActivate: [requirePermission('HR.LOAN.MANAGE')],
    loadComponent: () =>
      import('./hr-payroll/loan-detail.component').then((m) => m.LoanDetailComponent),
  },
  // ── Projects ──────────────────────────────────────────────────────────────
  {
    path: 'projects',
    canActivate: [requirePermission('PROJECTS.PROJECT.VIEW')],
    loadComponent: () =>
      import('./projects/project-list.component').then((m) => m.ProjectListComponent),
  },
  {
    path: 'projects/uid/:uid',
    canActivate: [requirePermission('PROJECTS.PROJECT.VIEW')],
    loadComponent: () =>
      import('./projects/project-detail.component').then((m) => m.ProjectDetailComponent),
  },
  {
    path: 'projects/wip-report',
    canActivate: [requirePermission('PROJECTS.COSTING.VIEW')],
    loadComponent: () =>
      import('./projects/project-wip-report.component').then((m) => m.ProjectWipReportComponent),
  },
  // ── Budgeting & Management Accounting ────────────────────────────────────
  {
    path: 'budgets',
    canActivate: [requirePermission('BUDGETING.BUDGET.VIEW')],
    loadComponent: () =>
      import('./budgeting/budget-list.component').then((m) => m.BudgetListComponent),
  },
  {
    path: 'budgets/uid/:uid',
    canActivate: [requirePermission('BUDGETING.BUDGET.VIEW')],
    loadComponent: () =>
      import('./budgeting/budget-detail.component').then((m) => m.BudgetDetailComponent),
  },
  {
    path: 'budget-versions/uid/:uid',
    canActivate: [requirePermission('BUDGETING.BUDGET.VIEW')],
    loadComponent: () =>
      import('./budgeting/budget-version-detail.component').then((m) => m.BudgetVersionDetailComponent),
  },
  {
    path: 'budgeting/variance',
    canActivate: [requirePermission('BUDGETING.REPORT.VIEW')],
    loadComponent: () =>
      import('./budgeting/budget-variance-report.component').then((m) => m.BudgetVarianceReportComponent),
  },
  {
    path: 'budgeting/departmental-actuals',
    canActivate: [requirePermission('BUDGETING.REPORT.VIEW')],
    loadComponent: () =>
      import('./budgeting/departmental-actuals-report.component').then((m) => m.DepartmentalActualsReportComponent),
  },
  // ── Manufacturing ─────────────────────────────────────────────────────────
  {
    path: 'work-orders',
    canActivate: [requirePermission('MANUFACTURING.VIEW')],
    loadComponent: () =>
      import('./manufacturing/work-order-list.component').then((m) => m.WorkOrderListComponent),
  },
  {
    path: 'work-orders/uid/:uid',
    canActivate: [requirePermission('MANUFACTURING.VIEW')],
    loadComponent: () =>
      import('./manufacturing/work-order-detail.component').then(
        (m) => m.WorkOrderDetailComponent,
      ),
  },
  {
    path: 'work-orders/uid/:uid/cost-report',
    canActivate: [requirePermission('MANUFACTURING.VIEW')],
    loadComponent: () =>
      import('./manufacturing/work-order-cost-report.component').then(
        (m) => m.WorkOrderCostReportComponent,
      ),
  },
  {
    path: 'manufacturing/wip-reconciliation',
    canActivate: [requirePermission('MANUFACTURING.VIEW')],
    loadComponent: () =>
      import('./manufacturing/wip-reconciliation.component').then(
        (m) => m.WipReconciliationComponent,
      ),
  },
  // ── FX / Multi-currency ───────────────────────────────────────────────────
  {
    path: 'fx/currencies',
    canActivate: [requirePermission('CURRENCY.MANAGE')],
    loadComponent: () =>
      import('./fx/currency-enablement-list.component').then((m) => m.CurrencyEnablementListComponent),
  },
  {
    path: 'fx/rates',
    canActivate: [requirePermission('CURRENCY.VIEW')],
    loadComponent: () =>
      import('./fx/fx-rate-list.component').then((m) => m.FxRateListComponent),
  },
  {
    path: 'fx/revaluation-runs',
    canActivate: [requirePermission('FX.EXPOSURE.VIEW')],
    loadComponent: () =>
      import('./fx/fx-revaluation-list.component').then((m) => m.FxRevaluationListComponent),
  },
  // ── Analytics ──────────────────────────────────────────────────────────────
  {
    path: 'dashboard',
    canActivate: [requirePermission('BI.VIEW')],
    loadComponent: () =>
      import('./dashboard/dashboard.component').then((m) => m.DashboardComponent),
  },
  // ── POS ──────────────────────────────────────────────────────────────────────
  {
    path: 'pos/tills',
    canActivate: [requirePermission('POS.TILL.VIEW')],
    loadComponent: () =>
      import('./pos/pos-till-list.component').then((m) => m.PosTillListComponent),
  },
  {
    path: 'pos/sessions',
    canActivate: [requirePermission('POS.SESSION.VIEW')],
    loadComponent: () =>
      import('./pos/pos-session-list.component').then((m) => m.PosSessionListComponent),
  },
  {
    path: 'pos/sessions/uid/:uid',
    canActivate: [requirePermission('POS.SESSION.VIEW')],
    loadComponent: () =>
      import('./pos/pos-session-detail.component').then((m) => m.PosSessionDetailComponent),
  },
  {
    // G-54: till sync health — POS.TILL.VIEW, the GET /pos/till-health code.
    path: 'pos/till-health',
    canActivate: [requirePermission('POS.TILL.VIEW')],
    loadComponent: () =>
      import('./pos/pos-till-health.component').then((m) => m.PosTillHealthComponent),
  },
  {
    path: 'pos/offline-review',
    canActivate: [requirePermission('POS.OFFLINE.REVIEW')],
    loadComponent: () =>
      import('./pos/offline-review.component').then((m) => m.OfflineReviewComponent),
  },
  {
    path: 'pos/sell',
    canActivate: [requirePermission('POS.SALE.CREATE')],
    loadComponent: () =>
      import('./pos/pos-sale.component').then((m) => m.PosSaleComponent),
  },
  // ── Pharmacy (ADR-0087) — guards equal the endpoint codes ───────────────────
  {
    path: 'pharmacy/prescriptions',
    canActivate: [requirePermission('PHARMACY.PRESCRIPTION.VIEW')],
    loadComponent: () =>
      import('./pharmacy/prescription-list.component').then((m) => m.PrescriptionListComponent),
  },
  {
    path: 'pharmacy/prescriptions/uid/:uid',
    canActivate: [requirePermission('PHARMACY.PRESCRIPTION.VIEW')],
    loadComponent: () =>
      import('./pharmacy/prescription-detail.component').then((m) => m.PrescriptionDetailComponent),
  },
  {
    path: 'pharmacy/patients',
    canActivate: [requirePermission('PHARMACY.PRESCRIPTION.VIEW')],
    loadComponent: () =>
      import('./pharmacy/patient-list.component').then((m) => m.PatientListComponent),
  },
  {
    path: 'pharmacy/patients/uid/:uid',
    canActivate: [requirePermission('PHARMACY.PRESCRIPTION.VIEW')],
    loadComponent: () =>
      import('./pharmacy/patient-history.component').then((m) => m.PatientHistoryComponent),
  },
  {
    path: 'pharmacy/sales-to-check',
    canActivate: [requirePermission('PHARMACY.PRESCRIPTION.VIEW')],
    loadComponent: () =>
      import('./pharmacy/sales-to-check.component').then((m) => m.SalesToCheckComponent),
  },
  {
    path: 'pharmacy/controlled-register',
    canActivate: [requirePermission('PHARMACY.CONTROLLED.VIEW')],
    loadComponent: () =>
      import('./pharmacy/controlled-register.component').then((m) => m.ControlledRegisterComponent),
  },
  // ── Restaurant (ADR-0065) — guards equal the endpoint codes ─────────────────
  {
    path: 'restaurant/setup',
    canActivate: [requirePermission('RESTAURANT.SETUP.MANAGE')],
    loadComponent: () =>
      import('./restaurant/restaurant-setup.component').then((m) => m.RestaurantSetupComponent),
  },
  {
    path: 'restaurant/orders',
    canActivate: [requirePermission('RESTAURANT.ORDER.MANAGE')],
    loadComponent: () =>
      import('./restaurant/restaurant-orders.component').then((m) => m.RestaurantOrdersComponent),
  },
  {
    path: 'restaurant/kitchen',
    canActivate: [requirePermission('RESTAURANT.KITCHEN.MANAGE')],
    loadComponent: () =>
      import('./restaurant/restaurant-kitchen.component').then((m) => m.RestaurantKitchenComponent),
  },
  // ADR-0085: reading is open to the kitchen, order takers and tills; the screen gates the changes.
  {
    path: 'restaurant/sold-out',
    canActivate: [
      requireAnyPermission(
        'RESTAURANT.KITCHEN.MANAGE',
        'RESTAURANT.SETUP.MANAGE',
        'RESTAURANT.ORDER.MANAGE',
        'POS.SALE.CREATE',
      ),
    ],
    loadComponent: () =>
      import('./restaurant/sold-out.component').then((m) => m.SoldOutComponent),
  },
  {
    path: 'restaurant/bookings',
    canActivate: [requirePermission('RESTAURANT.ORDER.MANAGE')],
    loadComponent: () =>
      import('./restaurant/restaurant-bookings.component').then((m) => m.RestaurantBookingsComponent),
  },
  {
    path: 'restaurant/deliveries',
    canActivate: [requirePermission('RESTAURANT.ORDER.MANAGE')],
    loadComponent: () =>
      import('./restaurant/restaurant-deliveries.component').then((m) => m.RestaurantDeliveriesComponent),
  },
  {
    path: 'restaurant/batches',
    canActivate: [requirePermission('STOCK.WRITEOFF.CREATE')],
    loadComponent: () =>
      import('./restaurant/kitchen-batches.component').then((m) => m.KitchenBatchesComponent),
  },
  // The kitchen’s way to write off food: Waste or Staff meal only, sent for approval at once.
  {
    path: 'restaurant/waste',
    canActivate: [requirePermission('STOCK.WRITEOFF.CREATE')],
    data: { kitchen: true },
    loadComponent: () =>
      import('./stock/write-offs/write-off-edit.component').then((m) => m.WriteOffEditComponent),
  },
  {
    path: 'restaurant/service-reports',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./restaurant/service-reports.component').then((m) => m.ServiceReportsComponent),
  },
  // RST-G27 Kitchen speed — SALES.INVOICE.VIEW, the same code as GET
  // /reports/restaurant/kitchen-speed and the nav entry.
  {
    path: 'restaurant/kitchen-speed',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./restaurant/kitchen-speed-report.component').then(
        (m) => m.KitchenSpeedReportComponent,
      ),
  },
  // Reports per waiter (J COB 2026-10-30) — the Sales Report's code, equal to the endpoints.
  {
    path: 'restaurant/reports',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./restaurant/restaurant-reports.component').then((m) => m.RestaurantReportsComponent),
  },
  // Session Reports (2026-12-02): find a till session, see everything that happened in it.
  // POS.SESSION.VIEW = the Z-read's code and the endpoints' (/pos/sessions/search, /uid/{uid}/report).
  {
    path: 'restaurant/sessions',
    canActivate: [requirePermission('POS.SESSION.VIEW')],
    loadComponent: () =>
      import('./restaurant/session-reports.component').then((m) => m.SessionReportsComponent),
  },
  {
    path: 'restaurant/sessions/uid/:uid',
    canActivate: [requirePermission('POS.SESSION.VIEW')],
    loadComponent: () =>
      import('./restaurant/session-report.component').then((m) => m.SessionReportComponent),
  },
  // Restaurant dashboard (2026-11-03) — same code as the reports and its endpoint.
  {
    path: 'restaurant/dashboard',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./restaurant/restaurant-dashboard.component').then(
        (m) => m.RestaurantDashboardComponent,
      ),
  },
  // ── Stock Transfers ─────────────────���──────────────────────────��──────────
  {
    path: 'stock-transfers',
    canActivate: [requirePermission('STOCK.TRANSFER.VIEW')],
    loadComponent: () =>
      import('./stock/transfer/stock-transfer-list.component').then(
        (m) => m.StockTransferListComponent,
      ),
  },
  {
    path: 'stock-transfers/create',
    canActivate: [requirePermission('STOCK.TRANSFER.CREATE')],
    loadComponent: () =>
      import('./stock/transfer/stock-transfer-create.component').then(
        (m) => m.StockTransferCreateComponent,
      ),
  },
  {
    path: 'stock-transfers/uid/:uid',
    canActivate: [requirePermission('STOCK.TRANSFER.VIEW')],
    loadComponent: () =>
      import('./stock/transfer/stock-transfer-detail.component').then(
        (m) => m.StockTransferDetailComponent,
      ),
  },
  // ── Stock Counts (Physical / Cycle Count) ────────────────────────────────
  {
    path: 'stock-counts',
    canActivate: [requirePermission('STOCK.COUNT.VIEW')],
    loadComponent: () =>
      import('./stock/count/stock-count-list.component').then((m) => m.StockCountListComponent),
  },
  {
    path: 'stock-counts/create',
    canActivate: [requirePermission('STOCK.COUNT.CREATE')],
    loadComponent: () =>
      import('./stock/count/stock-count-create.component').then((m) => m.StockCountCreateComponent),
  },
  {
    path: 'stock-counts/uid/:uid',
    canActivate: [requirePermission('STOCK.COUNT.VIEW')],
    loadComponent: () =>
      import('./stock/count/stock-count-detail.component').then((m) => m.StockCountDetailComponent),
  },
  // ── Van-Stock Reconciliation (ADR-0051 D-8 — route-agent day-end worksheet) ──
  {
    path: 'van-reconciliations',
    canActivate: [requireAnyPermission('STOCK.VAN_RECON.VIEW', 'STOCK.VAN_RECON.MANAGE')],
    loadComponent: () =>
      import('./stock/van-reconciliation/van-reconciliation-list.component').then(
        (m) => m.VanReconciliationListComponent,
      ),
  },
  {
    path: 'van-reconciliations/new',
    canActivate: [requirePermission('STOCK.VAN_RECON.MANAGE')],
    loadComponent: () =>
      import('./stock/van-reconciliation/van-reconciliation.component').then(
        (m) => m.VanReconciliationComponent,
      ),
  },
  {
    // GET-by-uid is gated STOCK.VAN_RECON.VIEW server-side (ScopeGuard 'vanreconciliation'); write
    // actions (save lines/reconcile/cancel) inside the component are additionally gated on
    // STOCK.VAN_RECON.MANAGE. Admit either code so a MANAGE-only role (who creates via /new then
    // redirects here) is not bounced.
    path: 'van-reconciliations/uid/:uid',
    canActivate: [requireAnyPermission('STOCK.VAN_RECON.VIEW', 'STOCK.VAN_RECON.MANAGE')],
    loadComponent: () =>
      import('./stock/van-reconciliation/van-reconciliation.component').then(
        (m) => m.VanReconciliationComponent,
      ),
  },
  // ── Purchase Requisitions ─────────────────────────────────────────────────
  {
    path: 'purchase-requisitions',
    canActivate: [requirePermission('PURCHASE.REQUISITION.VIEW')],
    loadComponent: () =>
      import('./purchases/requisition/requisition-list.component').then(
        (m) => m.RequisitionListComponent,
      ),
  },
  {
    path: 'purchase-requisitions/create',
    canActivate: [requirePermission('PURCHASE.REQUISITION.CREATE')],
    loadComponent: () =>
      import('./purchases/requisition/requisition-create.component').then(
        (m) => m.RequisitionCreateComponent,
      ),
  },
  {
    path: 'purchase-requisitions/uid/:uid',
    canActivate: [requirePermission('PURCHASE.REQUISITION.VIEW')],
    loadComponent: () =>
      import('./purchases/requisition/requisition-detail.component').then(
        (m) => m.RequisitionDetailComponent,
      ),
  },
  // ── RFQ / Sourcing ────────────────────────────────────────────────────────
  {
    path: 'rfqs',
    canActivate: [requirePermission('PURCHASE.RFQ.VIEW')],
    loadComponent: () =>
      import('./purchases/rfq/rfq-list.component').then((m) => m.RfqListComponent),
  },
  {
    path: 'rfqs/create',
    canActivate: [requirePermission('PURCHASE.RFQ.MANAGE')],
    loadComponent: () =>
      import('./purchases/rfq/rfq-create.component').then((m) => m.RfqCreateComponent),
  },
  {
    path: 'rfqs/uid/:uid',
    canActivate: [requirePermission('PURCHASE.RFQ.VIEW')],
    loadComponent: () =>
      import('./purchases/rfq/rfq-detail.component').then((m) => m.RfqDetailComponent),
  },
  // ── Purchase Returns ──────────────────────────────────────────────────────
  {
    path: 'purchase-returns',
    canActivate: [requirePermission('PURCHASE.RETURN.VIEW')],
    loadComponent: () =>
      import('./purchases/returns/purchase-return-list.component').then((m) => m.PurchaseReturnListComponent),
  },
  {
    path: 'purchase-returns/create',
    canActivate: [requirePermission('PURCHASE.RETURN.CREATE')],
    loadComponent: () =>
      import('./purchases/returns/purchase-return-create.component').then((m) => m.PurchaseReturnCreateComponent),
  },
  {
    path: 'purchase-returns/uid/:uid',
    canActivate: [requirePermission('PURCHASE.RETURN.VIEW')],
    loadComponent: () =>
      import('./purchases/returns/purchase-return-detail.component').then((m) => m.PurchaseReturnDetailComponent),
  },
  // ── Landed Costs ──────────────────────────────────────────────────────────
  {
    path: 'landed-costs',
    canActivate: [requirePermission('PURCHASE.LANDEDCOST.VIEW')],
    loadComponent: () =>
      import('./purchases/landed-costs/landed-cost-list.component').then((m) => m.LandedCostListComponent),
  },
  {
    path: 'landed-costs/create',
    canActivate: [requirePermission('PURCHASE.LANDEDCOST.MANAGE')],
    loadComponent: () =>
      import('./purchases/landed-costs/landed-cost-create.component').then((m) => m.LandedCostCreateComponent),
  },
  {
    path: 'landed-costs/uid/:uid',
    canActivate: [requirePermission('PURCHASE.LANDEDCOST.VIEW')],
    loadComponent: () =>
      import('./purchases/landed-costs/landed-cost-detail.component').then((m) => m.LandedCostDetailComponent),
  },
  // ── Purchase Settings ─────────────────────────────────────────────────────
  {
    path: 'purchase-settings',
    canActivate: [requirePermission('PURCHASE.SETTINGS.MANAGE')],
    loadComponent: () =>
      import('./purchases/settings/purchase-settings.component').then((m) => m.PurchaseSettingsComponent),
  },
  // ── Blanket Orders ────────────────────────────────────────────────────────
  {
    path: 'blanket-orders',
    canActivate: [requirePermission('SALES.BLANKET.VIEW')],
    loadComponent: () =>
      import('./sales/blanket/blanket-order-list.component').then((m) => m.BlanketOrderListComponent),
  },
  {
    path: 'blanket-orders/uid/:uid',
    canActivate: [requirePermission('SALES.BLANKET.VIEW')],
    loadComponent: () =>
      import('./sales/blanket/blanket-order-detail.component').then((m) => m.BlanketOrderDetailComponent),
  },
  {
    path: 'blanket-orders/create',
    canActivate: [requirePermission('SALES.BLANKET.CREATE')],
    loadComponent: () =>
      import('./sales/blanket/blanket-order-create.component').then((m) => m.BlanketOrderCreateComponent),
  },
  // ── Bills of Materials ────────────────────────────────────────────────────
  {
    path: 'boms',
    canActivate: [requirePermission('BOM.VIEW')],
    loadComponent: () =>
      import('./manufacturing/bom/bom-list.component').then((m) => m.BomListComponent),
  },
  {
    path: 'boms/uid/:uid',
    canActivate: [requirePermission('BOM.VIEW')],
    loadComponent: () =>
      import('./manufacturing/bom/bom-detail.component').then((m) => m.BomDetailComponent),
  },
  // ── Standing Orders (Recurring Sales) ────────────────────────────────────────
  {
    path: 'standing-orders',
    canActivate: [requirePermission('SALES.STANDING.VIEW')],
    loadComponent: () =>
      import('./sales/standing/standing-order-list.component').then((m) => m.StandingOrderListComponent),
  },
  {
    path: 'standing-orders/create',
    canActivate: [requirePermission('SALES.STANDING.CREATE')],
    loadComponent: () =>
      import('./sales/standing/standing-order-create.component').then((m) => m.StandingOrderCreateComponent),
  },
  {
    path: 'standing-orders/uid/:uid',
    canActivate: [requirePermission('SALES.STANDING.VIEW')],
    loadComponent: () =>
      import('./sales/standing/standing-order-detail.component').then((m) => m.StandingOrderDetailComponent),
  },
  // ── Pricing Rules ──────────────────────────────────────────────────────────
  {
    path: 'pricing-rules',
    canActivate: [requirePermission('SALES.PRICING.RULE.VIEW')],
    loadComponent: () =>
      import('./sales/pricing/pricing-rules.component').then((m) => m.PricingRulesComponent),
  },
  // ── Offers (ADR-0086) — guards equal the endpoint codes ────────────────────
  {
    path: 'offers',
    canActivate: [requirePermission('SALES.PRICING.RULE.VIEW')],
    loadComponent: () =>
      import('./sales/offers/offer-list.component').then((m) => m.OfferListComponent),
  },
  {
    path: 'reports/offers',
    canActivate: [requirePermission('SALES.INVOICE.VIEW')],
    loadComponent: () =>
      import('./sales/offers/offers-report.component').then((m) => m.OffersReportComponent),
  },
  {
    path: 'customer-rewards',
    canActivate: [requirePermission('CUSTOMER.POINTS.MANAGE')],
    loadComponent: () =>
      import('./sales/rewards/rewards-settings.component').then((m) => m.RewardsSettingsComponent),
  },
  {
    path: 'vouchers',
    canActivate: [requirePermission('SALES.VOUCHER.MANAGE')],
    loadComponent: () =>
      import('./sales/rewards/voucher-list.component').then((m) => m.VoucherListComponent),
  },
  // ── Sales Settings (D-4: SO approval threshold) ───────────────────────────
  {
    path: 'sales-settings',
    canActivate: [requirePermission('SALES.SETTINGS.MANAGE')],
    loadComponent: () =>
      import('./sales/settings/sales-settings.component').then((m) => m.SalesSettingsComponent),
  },
  // ── Other Parties ─────────────────────────────────────────────────────────
  {
    path: 'other-parties',
    canActivate: [requirePermission('OTHERPARTY.VIEW')],
    loadComponent: () =>
      import('./parties/other/other-party-list.component').then((m) => m.OtherPartyListComponent),
  },
  {
    path: 'other-parties/uid/:uid',
    canActivate: [requirePermission('OTHERPARTY.VIEW')],
    loadComponent: () =>
      import('./parties/other/other-party-detail.component').then((m) => m.OtherPartyDetailComponent),
  },
  // ── CRM Activities ────────────────────────────────────────────────────────
  {
    path: 'crm/activities',
    canActivate: [requirePermission('CRM.ACTIVITY.VIEW')],
    loadComponent: () =>
      import('./crm/activity/activity-tasks.component').then((m) => m.ActivityTasksComponent),
  },
  // ── HR Departments ────────────────────────────────────────────────────────
  {
    path: 'hr/departments',
    canActivate: [requirePermission('HR.EMPLOYEE.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/departments/department-list.component').then((m) => m.DepartmentListComponent),
  },
  // ── HR Contracts ─────────────────────────────────────────────────────────
  {
    path: 'hr/contracts',
    canActivate: [requirePermission('HR.EMPLOYEE.VIEW')],
    loadComponent: () =>
      import('./hr-payroll/contracts/contract-list.component').then((m) => m.ContractListComponent),
  },
  // ── HR Statutory Setup ────────────────────────────────────────────────────
  {
    path: 'hr/statutory',
    canActivate: [requirePermission('HR.STATUTORY.MANAGE')],
    loadComponent: () =>
      import('./hr-payroll/statutory/statutory.component').then((m) => m.StatutoryComponent),
  },
  // ── GL Year-End Close ──────────────────────────────────────────────────────
  {
    path: 'gl/year-end',
    canActivate: [requirePermission('GL.YEAR.CLOSE')],
    loadComponent: () =>
      import('./gl/year-end/year-end-close.component').then((m) => m.YearEndCloseComponent),
  },
  // ── AR Receipts list + detail ─────────────────────────────────────────────
  {
    path: 'ar/receipts',
    canActivate: [requirePermission('AR.VIEW')],
    loadComponent: () =>
      import('./ar/ar-receipts-list.component').then((m) => m.ArReceiptsListComponent),
  },
  {
    path: 'ar/receipts/uid/:uid',
    canActivate: [requirePermission('AR.VIEW')],
    loadComponent: () =>
      import('./ar/ar-receipt-detail.component').then((m) => m.ArReceiptDetailComponent),
  },
  // ── AP debit notes list + apply (B-18) ────────────────────────────────────
  {
    path: 'ap/debit-notes',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/debit-notes-list.component').then((m) => m.DebitNotesListComponent),
  },
  // ── AR credit notes + write-offs lists (S-43) ─────────────────────────────
  {
    path: 'ar/credit-notes',
    canActivate: [requirePermission('AR.VIEW')],
    loadComponent: () =>
      import('./ar/ar-credit-notes-list.component').then((m) => m.ArCreditNotesListComponent),
  },
  {
    path: 'ar/write-offs',
    canActivate: [requirePermission('AR.VIEW')],
    loadComponent: () =>
      import('./ar/ar-write-offs-list.component').then((m) => m.ArWriteOffsListComponent),
  },
  // ── AR Ageing + Balance ───────────────────────────────────────────────────
  {
    path: 'ar/ageing',
    canActivate: [requirePermission('AR.STATEMENT.VIEW')],
    loadComponent: () =>
      import('./ar/ar-ageing.component').then((m) => m.ArAgeingComponent),
  },
  {
    path: 'ap/owed',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/who-we-owe.component').then((m) => m.WhoWeOweComponent),
  },
  {
    path: 'ap/ageing',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/ap-ageing.component').then((m) => m.ApAgeingComponent),
  },
  // ── AP Payments list + detail ─────────────────────────────────────────────
  {
    path: 'ap/payments',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/ap-payments-list.component').then((m) => m.ApPaymentsListComponent),
  },
  {
    path: 'ap/payments/uid/:uid',
    canActivate: [requirePermission('AP.VIEW')],
    loadComponent: () =>
      import('./ap/ap-payment-detail.component').then((m) => m.ApPaymentDetailComponent),
  },
  // ── Cash Transfers list + detail ──────────────────────────────────────────
  {
    path: 'cash/transfers',
    canActivate: [requirePermission('CASH.VIEW')],
    loadComponent: () =>
      import('./cashbank/cash-transfers-list.component').then((m) => m.CashTransfersListComponent),
  },
  {
    path: 'cash/transfers/uid/:uid',
    canActivate: [requirePermission('CASH.VIEW')],
    loadComponent: () =>
      import('./cashbank/cash-transfer-detail.component').then((m) => m.CashTransferDetailComponent),
  },
  { path: '', redirectTo: 'home', pathMatch: 'full' },
];
