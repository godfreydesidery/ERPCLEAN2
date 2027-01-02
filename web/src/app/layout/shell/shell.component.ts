import { Component, ElementRef, HostListener, computed, inject, signal, viewChild } from '@angular/core';
import { lockedModuleFor } from '../../features/admin/platform/subscription.model';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { filter } from 'rxjs';
import { NgClass } from '@angular/common';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { HealthService } from '../../core/health/health.service';
import { AuthService } from '../../core/auth/auth.service';
import { SessionStore } from '../../core/auth/session.store';
import { LoadingService } from '../../core/feedback/loading.service';
import { ToastContainerComponent } from '../../core/feedback/toast-container.component';
import { AlertHostComponent } from '../../core/feedback/alert-host.component';
import { ConfirmHostComponent } from '../../core/feedback/confirm-host.component';
import { UserBranch } from '../../features/admin/models/user-branch.model';
import { OrganisationService } from '../../features/admin/organisation/organisation.service';
import { NavSearchComponent, NavDestination } from './nav-search.component';
import { subscriptionBanner } from './subscription-banner';
import { BrandThemeService } from '../../core/theme/brand-theme.service';

/**
 * A single sidebar navigation entry.
 * - `available`: false renders the item as a "soon" badge (route does not exist yet).
 * - `permission`: when set, the item is hidden from users who lack that permission (root sees all).
 *   Items without a `permission` key are always shown to authenticated users.
 * - `anyPermission`: when set (instead of `permission`), the item is shown to a user holding ANY of
 *   the listed codes — mirrors the route's `requireAnyPermission` guard for a screen reachable by
 *   more than one atomic permission (e.g. the generic bulk-import wizard, gated per entity type).
 * - `allPermissions`: shown only to a user holding EVERY listed code — mirrors
 *   `requireAllPermissions`, for a screen whose endpoint is gated on a conjunction (Item Inquiry
 *   needs PRODUCT.VIEW and STOCK.VIEW). Showing such a link on one of the two codes puts a link in
 *   front of a user the guard then turns away.
 * - `keywords`: extra search terms for the Ctrl+K palette only (never rendered). They exist because
 *   users search for a screen by the words THEY use, not the words we labelled it with — a client
 *   asked for "a stock report with opening balance, purchases, sales and closing" and concluded the
 *   feature did not exist, because the only label carrying those words was "Stock Movement Report".
 */
interface NavItem {
  readonly label: string;
  readonly route: string;
  readonly icon: string;
  readonly available: boolean;
  readonly permission?: string;
  readonly anyPermission?: readonly string[];
  readonly allPermissions?: readonly string[];
  readonly keywords?: readonly string[];
  /**
   * A restaurant screen whose permission is not a RESTAURANT.* code. Those codes disappear with a
   * plan that has no restaurant module; this hides the entry in the same case.
   */
  readonly restaurantOnly?: boolean;
}

interface NavGroup {
  readonly label: string;
  readonly items: readonly NavItem[];
}

/**
 * The application shell (theme adopted from the Orbix Engine reference): a fixed white topbar
 * (brand, current-user menu, live API status) and a dark off-canvas sidebar with grouped nav, plus
 * a router outlet for feature pages. On construction the shell calls /auth/me to re-hydrate the
 * effective permission codes after a page refresh (the login flow already populates them, but they
 * would be lost without this call on reload).
 */
@Component({
  selector: 'app-shell',
  imports: [
    NgClass,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    ToastContainerComponent,
    AlertHostComponent,
    ConfirmHostComponent,
    NavSearchComponent,
  ],
  templateUrl: './shell.component.html',
  styleUrl: './shell.component.scss',
})
export class ShellComponent {
  private readonly healthService = inject(HealthService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly session = inject(SessionStore);
  private readonly organisations = inject(OrganisationService);
  private readonly brand = inject(BrandThemeService);
  /** The content scroller (the window no longer scrolls — see .shell-main). */
  private readonly mainScroll = viewChild<ElementRef<HTMLElement>>('mainScroll');
  /** The organisation this session is in (home, or the tenant entered). */
  readonly currentOrgAlias = signal<string | null>(null);
  /** The organisation being worked in (entered tenant for a platform operator), shown in the header. */
  readonly currentOrgName = signal<string | null>(null);
  /**
   * At home in the PLATFORM organisation (owner, 2026-11-07): it holds no business data, so the
   * sidebar shows platform administration only. Inside an entered tenant everything is back.
   */
  readonly atPlatformHome = computed(
    () => this.currentOrgAlias() === 'platform' && this.session.platformTenant() === null,
  );
  protected readonly loading = inject(LoadingService);

  readonly health = signal<{ status: string; service: string } | null>(null);
  readonly state = signal<'loading' | 'ok' | 'error'>('loading');
  readonly sidebarOpen = signal(false);
  readonly userMenuOpen = signal(false);
  readonly branchMenuOpen = signal(false);
  readonly branches = signal<UserBranch[]>([]);
  readonly switching = signal(false);

  /**
   * The branch from the loaded list whose branchUid matches the session's activeBranchUid.
   * Falls back to the default branch, then to the first in the list. Null until branches load.
   */
  /** The tenant the platform operator has entered, or null at home (owner, 2026-11-07). */
  readonly enteredTenant = computed(() => this.session.platformTenant());

  /** ADR-0069: trial / due / overdue / read-only notice from /auth/me; null when there is nothing to say. */
  readonly subscriptionBanner = computed(() => subscriptionBanner(this.session.subscription()));

  readonly activeBranch = computed<UserBranch | null>(() => {
    const entered = this.session.platformTenant();
    if (entered && entered.branchUid === this.session.activeBranchUid()) {
      // Not one of the operator's own assignments, so it is not in the list below.
      return {
        id: '', uid: '', userUid: '', companyUid: '', assignedAt: '', isDefault: false,
        branchUid: entered.branchUid, branchName: entered.branchName,
        branchCode: entered.branchCode,
      };
    }
    const list = this.branches();
    if (list.length === 0) return null;
    const activeUid = this.session.activeBranchUid();
    if (activeUid) {
      const match = list.find((b) => b.branchUid === activeUid);
      if (match) return match;
    }
    return list.find((b) => b.isDefault) ?? list[0];
  });

  readonly initials = computed(() => {
    const name = this.session.user()?.displayName ?? '';
    const parts = name.trim().split(/\s+/).filter((p) => p.length > 0);
    if (parts.length === 0) {
      return '?';
    }
    const first = parts[0].charAt(0);
    if (parts.length === 1) {
      return first.toUpperCase();
    }
    const last = parts.at(-1) ?? '';
    return (first + last.charAt(0)).toUpperCase();
  });

  private readonly allNav: readonly NavGroup[] = [
    {
      label: 'Administration',
      items: [
        {
          label: 'Companies',
          route: '/admin/companies',
          icon: 'bi-building',
          available: true,
          permission: 'COMPANY.VIEW',
        },
        {
          label: 'Branches',
          route: '/admin/branches',
          icon: 'bi-diagram-2',
          available: true,
          permission: 'BRANCH.VIEW',
        },
        { label: 'Users', route: '/admin/users', icon: 'bi-people', available: true, permission: 'USER.VIEW' },
        {
          label: 'Roles',
          route: '/admin/roles',
          icon: 'bi-shield-lock',
          available: true,
          permission: 'ROLE.VIEW',
        },
        { label: 'Audit', route: '/admin/audit', icon: 'bi-clipboard-data', available: true, permission: 'AUDIT.VIEW' },
        { label: 'Conflicting Duties', route: '/admin/reports/duty-conflicts', icon: 'bi-people', available: true, permission: 'AUDIT.VIEW', keywords: ['who can do what', 'separation of duties', 'access review', 'fraud'] },
        { label: 'Set-up Check', route: '/admin/setup-check', icon: 'bi-clipboard-check', available: true, anyPermission: ['COMPANY.MANAGE', 'CASH.ACCOUNT.MANAGE', 'SALES.SETTINGS.MANAGE', 'CASH.ENTRY.RECORD', 'PRODUCT.MANAGE', 'AP.BILL.ENTER', 'STOCK.COUNT.VIEW', 'USER.VIEW'], keywords: ['setup', 'what is missing', 'health', 'problems', 'getting started', 'go live', 'mipangilio'] },
        {
          label: 'My subscription',
          route: '/admin/my-subscription',
          icon: 'bi-credit-card-2-front',
          available: true,
          permission: 'COMPANY.MANAGE',
          keywords: ['plan', 'invoice', 'billing', 'upgrade', 'subscription'],
        },
      ],
    },
    // Platform operator only: ORG.CREATE is a platform permission (root holds it implicitly).
    {
      label: 'Platform',
      items: [
        {
          label: 'Tenants',
          route: '/admin/platform/tenants',
          icon: 'bi-buildings',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['organisations', 'organizations', 'new tenant', 'suspend', 'platform'],
        },
        {
          label: 'Subscriptions desk',
          route: '/admin/platform/subscriptions',
          icon: 'bi-receipt-cutoff',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['due', 'invoices', 'upgrade requests', 'revenue', 'billing'],
        },
        {
          label: 'Price list',
          route: '/admin/platform/subscription-prices',
          icon: 'bi-tags',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['prices', 'plans', 'pricing', 'subscription'],
        },
        {
          label: 'Payment details',
          route: '/admin/platform/subscription-payment-methods',
          icon: 'bi-bank',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['bank', 'mobile money', 'how to pay', 'm-pesa', 'subscription'],
        },
        {
          label: 'SMS bundles',
          route: '/admin/platform/sms-bundles',
          icon: 'bi-chat-dots',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['sms', 'prepaid', 'messages', 'price', 'subscription'],
        },
        {
          label: 'Platform sending accounts',
          route: '/admin/platform/notification-accounts',
          icon: 'bi-envelope-at',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['email', 'smtp', 'sms', 'notifications'],
        },
        {
          label: 'Email and SMS usage',
          route: '/admin/platform/notification-sending',
          icon: 'bi-speedometer2',
          available: true,
          permission: 'ORG.CREATE',
          keywords: ['stop', 'daily limit', 'usage', 'notifications'],
        },
      ],
    },
    {
      label: 'Parties',
      items: [
        { label: 'Customers', route: '/admin/customers', icon: 'bi-people-fill', available: true, permission: 'CUSTOMER.VIEW' },
        { label: 'Suppliers', route: '/admin/suppliers', icon: 'bi-truck', available: true, permission: 'SUPPLIER.VIEW' },
        { label: 'Sales Agents', route: '/admin/agents', icon: 'bi-person-badge', available: true, permission: 'AGENT.VIEW' },
        { label: 'Other Parties', route: '/admin/other-parties', icon: 'bi-person-rolodex', available: true, permission: 'OTHERPARTY.VIEW' },
        { label: 'Routes', route: '/admin/routes', icon: 'bi-signpost', available: true, permission: 'ROUTE.VIEW' },
      ],
    },
    {
      label: 'Products',
      items: [
        { label: 'Products', route: '/admin/products', icon: 'bi-box-seam', available: true, permission: 'PRODUCT.VIEW' },
        { label: 'Variants', route: '/admin/products/variants', icon: 'bi-grid-3x3-gap', available: true, permission: 'PRODUCT.VIEW', keywords: ['colour', 'color', 'size', 'storage', 'rangi', 'ukubwa'] },
        { label: 'Product Attributes', route: '/admin/products/attributes', icon: 'bi-palette', available: true, permission: 'PRODUCT.VIEW', keywords: ['colour', 'color', 'size', 'storage', 'rangi', 'ukubwa'] },
        { label: 'Print Labels', route: '/admin/products/labels', icon: 'bi-upc', available: true, permission: 'PRODUCT.VIEW' },
        { label: 'Price Lists', route: '/admin/price-lists', icon: 'bi-tags', available: true, permission: 'PRICELIST.VIEW' },
        { label: 'Units of Measure', route: '/admin/units', icon: 'bi-rulers', available: true, permission: 'UOM.VIEW' },
        { label: 'Scale Labels', route: '/admin/products/scale-labels', icon: 'bi-upc-scan', available: true, permission: 'PRODUCT.VIEW', keywords: ['weight', 'barcode', 'mizani'] },
      ],
    },
    // ── Bulk / mass data tools (Excel import wizard + rule-based price change) ─
    {
      label: 'Data Tools',
      items: [
        {
          label: 'Bulk Import',
          route: '/admin/bulk-import',
          icon: 'bi-file-earmark-spreadsheet',
          available: true,
          // Includes PRICE.MASS_UPDATE so a price-only role sees the link to the "Product prices &
          // cost" import that lives in this wizard, and STOCK.IMPORT for the "Stock on-hand levels"
          // import (LRB-07), and PRODUCT.BRANCH.ASSIGN for "Branch menu & prices" (ADR-0073) —
          // matching the route guard (admin.routes.ts).
          anyPermission: [
            'PRODUCT.IMPORT',
            'CUSTOMER.IMPORT',
            'SUPPLIER.IMPORT',
            'PRICE.MASS_UPDATE',
            'STOCK.IMPORT',
            'PRODUCT.BRANCH.ASSIGN',
            // G-52 go-live imports (same list as the route guard).
            'GL.MANAGE',
            'AR.OPENING.SET',
            'AP.OPENING.SET',
            'FA.REGISTER.MANAGE',
            'HR.EMPLOYEE.MANAGE',
          ],
        },
        {
          label: 'Mass Price Change',
          route: '/admin/mass-price-change',
          icon: 'bi-tag',
          available: true,
          permission: 'PRICE.MASS_UPDATE',
        },
      ],
    },
    {
      label: 'Sales',
      items: [
        { label: 'Quotations', route: '/admin/quotations', icon: 'bi-file-earmark-text', available: true, permission: 'SALES.QUOTE.VIEW' },
        { label: 'Sales Orders', route: '/admin/sales-orders', icon: 'bi-bag-check', available: true, permission: 'SALES.ORDER.VIEW' },
        { label: 'Deliveries', route: '/admin/deliveries', icon: 'bi-truck', available: true, permission: 'SALES.DELIVERY.VIEW' },
        { label: 'Backorders', route: '/admin/reports/sales/backorders', icon: 'bi-hourglass-split', available: true, permission: 'SALES.ORDER.VIEW', keywords: ['backorder', 'back order', 'outstanding orders', 'undelivered', 'not delivered', 'to deliver', 'pending delivery'] },
        { label: 'Delivered Not Invoiced', route: '/admin/reports/sales/delivered-not-invoiced', icon: 'bi-truck-flatbed', available: true, permission: 'SALES.DELIVERY.VIEW', keywords: ['uninvoiced', 'not invoiced', 'not billed', 'delivered not billed', 'deliveries to invoice', 'bado kutoza'] },
        { label: 'Invoices', route: '/admin/sales-invoices', icon: 'bi-receipt', available: true, permission: 'SALES.INVOICE.VIEW' },
        { label: 'Sales Returns', route: '/admin/sales-returns', icon: 'bi-arrow-return-left', available: true, permission: 'SALES.RETURN.VIEW' },
        // One grouped report behind five questions people ask by name — the keywords carry those
        // names (and the Swahili) so the Ctrl+K palette finds it whichever one is typed.
        { label: 'Sales Summary', route: '/admin/reports/sales-summary', icon: 'bi-people', available: true, permission: 'SALES.INVOICE.VIEW', keywords: ['sales by customer', 'customer sales', 'sales by route', 'route sales', 'agent performance', 'sales by agent', 'daily sales', 'sales per day', 'cashier sales', 'sales by cashier', 'sales by branch', 'margin', 'mauzo kwa mteja', 'mauzo ya kila siku', 'mauzo ya wakala'] },
        { label: 'Cashier Exceptions', route: '/admin/reports/cashier-exceptions', icon: 'bi-exclamation-diamond', available: true, permission: 'POS.CASHUP.VIEW', keywords: ['exceptions', 'voids', 'voided sales', 'returns', 'refunds', 'discounts', 'complimentary', 'comps', 'paid out', 'over short', 'till short', 'leakage', 'theft', 'upotevu'] },
        { label: 'Leakage Feed', route: '/admin/reports/leakage', icon: 'bi-droplet-half', available: true, permission: 'POS.CASHUP.VIEW', keywords: ['leakage', 'theft', 'exceptions feed', 'suspicious', 'voids', 'returns', 'discounts', 'price changes', 'cost changes', 'write offs', 'write-offs', 'stock adjustments', 'over short', 'upotevu', 'wizi'] },
        { label: 'Payment Summary (Cash-up)', route: '/admin/reports/payment-summary', icon: 'bi-wallet2', available: true, permission: 'POS.CASHUP.VIEW', keywords: ['cash up', 'cash-up', 'daily cash', 'takings', 'payment method', 'mobile money', 'm-pesa', 'card', 'cashier takings', 'end of day', 'makusanyo', 'pesa taslimu'] },
        { label: 'Tax Rates', route: '/admin/tax-rates', icon: 'bi-percent', available: true, permission: 'TAXRATE.VIEW' },
        { label: 'Blanket Orders', route: '/admin/blanket-orders', icon: 'bi-file-earmark-ruled', available: true, permission: 'SALES.BLANKET.VIEW' },
        { label: 'Standing Orders', route: '/admin/standing-orders', icon: 'bi-arrow-repeat', available: true, permission: 'SALES.STANDING.VIEW' },
        { label: 'Offers', route: '/admin/offers', icon: 'bi-tag', available: true, permission: 'SALES.PRICING.RULE.VIEW', keywords: ['discount', 'promotion', 'buy 2 get 1', 'special price', 'ofa', 'punguzo'] },
        { label: 'Gift Vouchers', route: '/admin/vouchers', icon: 'bi-gift', available: true, permission: 'SALES.VOUCHER.MANAGE', keywords: ['voucher', 'gift card', 'vocha', 'zawadi'] },
        { label: 'Points and Vouchers', route: '/admin/customer-rewards', icon: 'bi-star', available: true, permission: 'CUSTOMER.POINTS.MANAGE', keywords: ['loyalty', 'reward points', 'pointi'] },
        { label: 'Pricing Rules', route: '/admin/pricing-rules', icon: 'bi-tags-fill', available: true, permission: 'SALES.PRICING.RULE.VIEW' },
        { label: 'Sales Settings', route: '/admin/sales-settings', icon: 'bi-gear', available: true, permission: 'SALES.SETTINGS.MANAGE' },
      ],
    },
    {
      label: 'Inventory',
      items: [
        // The counter lookup (K-2026-08-30 #3). Keywords carry the words a shop actually uses —
        // "price check", "how many left" — because nobody searches for "item inquiry" unless they
        // already know we called it that.
        {
          label: 'Item Inquiry',
          route: '/admin/stock/item-inquiry',
          icon: 'bi-search',
          available: true,
          allPermissions: ['PRODUCT.VIEW', 'STOCK.VIEW'],
          keywords: ['price check', 'item lookup', 'how many left', 'available quantity', 'barcode', 'cost'],
        },
        { label: 'Stock On-Hand', route: '/admin/stock', icon: 'bi-boxes', available: true, permission: 'STOCK.VIEW' },
        // ADM-29: "where do I adjust stock?" was a daily question — the only way in was a per-row
        // action on Stock On-Hand. This opens the same screen with the Adjust Stock form open.
        {
          label: 'Adjust Stock',
          route: '/admin/stock/adjust',
          icon: 'bi-plus-slash-minus',
          available: true,
          allPermissions: ['STOCK.VIEW', 'STOCK.ADJUST'],
          keywords: ['adjust', 'adjustment', 'stock adjustment', 'damage', 'damaged', 'write-off', 'write off', 'breakage', 'expired', 'shrinkage', 'correct stock', 'marekebisho', 'rekebisha stock', 'kuharibika'],
        },
        { label: 'Stock Transfers', route: '/admin/stock-transfers', icon: 'bi-arrow-left-right', available: true, permission: 'STOCK.TRANSFER.VIEW' },
        { label: 'Stock Locations', route: '/admin/stock/locations', icon: 'bi-geo-alt', available: true, permission: 'STOCK.LOCATION.VIEW' },
        { label: 'Stock Batches', route: '/admin/stock/batches', icon: 'bi-layers', available: true, permission: 'INVENTORY.EXPIRY.VIEW', keywords: ['batch', 'expiry', 'expiring', 'expired', 'lot'] },
        { label: 'Stock Write-offs', route: '/admin/stock/write-offs', icon: 'bi-trash3', available: true, anyPermission: ['INVENTORY.EXPIRY.VIEW', 'STOCK.WRITEOFF.CREATE'], keywords: ['write off', 'write-off', 'expired', 'damaged', 'recall', 'supplier claim'] },
        { label: 'Serial Numbers', route: '/admin/stock/serials', icon: 'bi-upc-scan', available: true, permission: 'STOCK.VIEW' },
        { label: 'Stock Valuation', route: '/admin/stock/valuation', icon: 'bi-clipboard-data', available: true, permission: 'INVENTORY.VALUATION.VIEW' },
        { label: 'Opening Valuation', route: '/admin/stock/valuation/opening', icon: 'bi-pencil-square', available: true, permission: 'INVENTORY.OPENING.SET' },
        // Two stock reports sit side by side and are easy to confuse, so both labels say which
        // question they answer. Gate = INVENTORY.VALUATION.VIEW on both, matching the route guards
        // in admin.routes.ts and the backend @PreAuthorize — a link that only ever 403s reads as
        // a broken app, which is worse than no link at all.
        { label: 'Stock Report (Current Balances)', route: '/admin/reports/stock', icon: 'bi-file-earmark-bar-graph', available: true, permission: 'INVENTORY.VALUATION.VIEW', keywords: ['stock report', 'on hand', 'snapshot', 'today', 'valuation'] },
        // Label deliberately leads with "Stock Report" and names opening/closing: this is the screen
        // the client asked for as "stock report with opening balance, purchasing, sales and closing
        // balances", and "Stock Movement Report" alone did not read as that to them.
        { label: 'Stock Report (Opening & Closing)', route: '/admin/reports/stock-movement', icon: 'bi-arrow-left-right', available: true, permission: 'INVENTORY.VALUATION.VIEW', keywords: ['stock movement', 'movement report', 'opening balance', 'closing balance', 'purchases', 'sales', 'adjustments', 'date range', 'period', 'in and out'] },
        // The two standard registers, labelled the way the shop floor asks for them. Gate =
        // INVENTORY.VALUATION.VIEW on both, matching the route guards in admin.routes.ts and the
        // backend @PreAuthorize — a link that only ever 403s reads as a broken app. The Swahili
        // terms sit in `keywords` because that is the language the request arrived in, and the
        // palette is where a user goes when the English label is not the word in their head.
        { label: 'Product List', route: '/admin/reports/product-list', icon: 'bi-list-columns-reverse', available: true, permission: 'INVENTORY.VALUATION.VIEW', keywords: ['product list', 'item list', 'catalogue', 'catalog', 'buying price', 'selling price', 'supplier', 'orodha ya bidhaa', 'bei ya kununua', 'bei ya kuuza'] },
        { label: 'Stock Value', route: '/admin/reports/stock-value', icon: 'bi-cash-stack', available: true, permission: 'INVENTORY.VALUATION.VIEW', keywords: ['stock value', 'cost value', 'sale value', 'supplier wise', 'by supplier', 'total value', 'grand total', 'thamani ya bidhaa', 'thamani ya stoo'] },
        { label: 'Reorder Report', route: '/admin/reports/reorder', icon: 'bi-cart-plus', available: true, permission: 'STOCK.VIEW', keywords: ['reorder', 're-order', 'low stock', 'below reorder level', 'what to order', 'order list', 'running out', 'shortfall', 'bidhaa zinazoisha', 'agiza'] },
        { label: 'Stock and Sales by Variant', route: '/admin/reports/variants', icon: 'bi-diagram-2', available: true, anyPermission: ['STOCK.VIEW', 'SALES.INVOICE.VIEW'], keywords: ['variant report', 'variants', 'by colour', 'by color', 'by size', 'storage size', 'sales by variant', 'stock by variant', 'rangi', 'saizi'] },
        { label: 'Stock Ageing', route: '/admin/reports/stock-ageing', icon: 'bi-hourglass-split', available: true, permission: 'INVENTORY.VALUATION.VIEW', keywords: ['stock ageing', 'stock aging', 'old stock', 'slow moving', 'dead stock', 'not selling', 'days since last sale', 'age analysis', 'bidhaa zisizouzika'] },
        { label: 'Stock Counts', route: '/admin/stock-counts', icon: 'bi-clipboard2-check', available: true, permission: 'STOCK.COUNT.VIEW' },
        { label: 'Van Reconciliations', route: '/admin/van-reconciliations', icon: 'bi-truck', available: true, permission: 'STOCK.VAN_RECON.VIEW' },
      ],
    },
    {
      label: 'Purchasing',
      items: [
        { label: 'Purchase Orders', route: '/admin/purchase-orders', icon: 'bi-cart', available: true, permission: 'PURCHASE.ORDER.VIEW' },
        { label: 'Goods Receipts', route: '/admin/goods-receipts', icon: 'bi-box-arrow-in-down', available: true, permission: 'PURCHASE.GOODS_RECEIPT.VIEW' },
        // Sits directly under Goods Receipts and reuses the exact wording of the "Receive Without
        // Order" button on the receipts list, so the two read as the same action reached two ways
        // rather than as two different features. It is not redundant: goods arriving with no LPO
        // give a storekeeper no reason to open the receipts list first, which is precisely how the
        // client concluded the feature was missing. Gate = PURCHASE.RECEIVE.DIRECT, equal to the
        // route guard (admin.routes.ts) and to POST /goods-receipts/direct's @PreAuthorize.
        { label: 'Receive Without Order', route: '/admin/goods-receipts/direct', icon: 'bi-box-arrow-in-down-left', available: true, permission: 'PURCHASE.RECEIVE.DIRECT', keywords: ['direct receipt', 'direct goods receipt', 'no lpo', 'without lpo', 'without purchase order', 'grn', 'receive stock'] },
        { label: 'Purchase Requisitions', route: '/admin/purchase-requisitions', icon: 'bi-clipboard-plus', available: true, permission: 'PURCHASE.REQUISITION.VIEW' },
        { label: 'RFQs / Sourcing', route: '/admin/rfqs', icon: 'bi-search', available: true, permission: 'PURCHASE.RFQ.VIEW' },
        { label: 'Purchase Returns', route: '/admin/purchase-returns', icon: 'bi-arrow-return-left', available: true, permission: 'PURCHASE.RETURN.VIEW' },
        { label: 'Landed Costs', route: '/admin/landed-costs', icon: 'bi-box-arrow-in-right', available: true, permission: 'PURCHASE.LANDEDCOST.VIEW' },
        // Purchase reports. Each gate equals its route guard (admin.routes.ts) and the endpoint's
        // @PreAuthorize. Keywords carry the words a shopkeeper types — "grn report", "what is
        // still to come", "manunuzi" — not the report's formal name.
        { label: 'Goods Received Register', route: '/admin/reports/purchases/goods-received', icon: 'bi-journal-arrow-down', available: true, permission: 'PURCHASE.GOODS_RECEIPT.VIEW', keywords: ['grn report', 'goods received', 'receipts report', 'purchases report', 'stock received', 'bidhaa zilizopokelewa', 'ripoti ya manunuzi'] },
        { label: 'Purchases by Supplier', route: '/admin/reports/purchases/by-supplier', icon: 'bi-people', available: true, permission: 'PURCHASE.GOODS_RECEIPT.VIEW', keywords: ['supplier purchases', 'supplier wise', 'top suppliers', 'purchase returns', 'net purchases', 'manunuzi kwa msambazaji'] },
        { label: 'Open Purchase Orders', route: '/admin/reports/purchases/open-orders', icon: 'bi-hourglass-split', available: true, permission: 'PURCHASE.ORDER.VIEW', keywords: ['open lpo', 'pending orders', 'outstanding orders', 'not yet received', 'still to come', 'oda zilizobaki'] },
        { label: 'Purchase Price Variance', route: '/admin/reports/purchases/price-variance', icon: 'bi-arrow-down-up', available: true, allPermissions: ['PURCHASE.ORDER.VIEW', 'PURCHASE.GOODS_RECEIPT.VIEW'], keywords: ['ppv', 'price difference', 'price change', 'bill price', 'cost variance', 'tofauti ya bei'] },
        { label: 'Goods Received Not Invoiced', route: '/admin/reports/purchases/grni', icon: 'bi-receipt-cutoff', available: true, allPermissions: ['PURCHASE.GOODS_RECEIPT.VIEW', 'AP.VIEW'], keywords: ['grni', 'unbilled', 'not invoiced', 'received not billed', 'missing bills', 'bills to chase', 'input vat', 'hazijalipiwa'] },
        { label: 'Purchase Settings', route: '/admin/purchase-settings', icon: 'bi-gear', available: true, permission: 'PURCHASE.SETTINGS.MANAGE' },
      ],
    },
    {
      label: 'Accounting',
      items: [
        { label: 'Chart of Accounts', route: '/admin/gl/accounts', icon: 'bi-diagram-3', available: true, permission: 'GL.VIEW' },
        { label: 'Journal Entries', route: '/admin/gl/journals', icon: 'bi-journal-text', available: true, permission: 'GL.VIEW' },
        { label: 'Trial Balance', route: '/admin/gl/trial-balance', icon: 'bi-calculator', available: true, permission: 'GL.VIEW' },
        { label: 'Posting Exceptions', route: '/admin/gl/posting-exceptions', icon: 'bi-exclamation-triangle', available: true, permission: 'GL.VIEW', keywords: ['failed posting', 'missing journal', 're-post', 'repost', 'sales not in ledger', 'gl errors', 'tie-out'] },
        { label: 'Audit Pack', route: '/admin/gl/audit-pack', icon: 'bi-file-earmark-zip', available: true, allPermissions: ['GL.VIEW', 'REPORT.EXPORT'], keywords: ['audit', 'auditors', 'year end pack', 'tie-out', 'reconciliations', 'excel', 'workbook', 'ukaguzi'] },
        { label: 'Fiscal Periods', route: '/admin/gl/periods', icon: 'bi-calendar3', available: true, permission: 'GL.VIEW' },
        { label: 'Posting Accounts', route: '/admin/gl/config', icon: 'bi-gear', available: true, permission: 'GL.MANAGE' },
        { label: 'Year-End Close', route: '/admin/gl/year-end', icon: 'bi-calendar-check', available: true, permission: 'GL.YEAR.CLOSE' },
        { label: 'Receivables', route: '/admin/ar/invoices', icon: 'bi-cash-coin', available: true, permission: 'AR.VIEW' },
        { label: 'Record Receipt', route: '/admin/ar/receipts/record', icon: 'bi-receipt', available: true, permission: 'AR.RECEIPT.RECORD' },
        { label: 'Receipts', route: '/admin/ar/receipts', icon: 'bi-cash-coin', available: true, permission: 'AR.VIEW' },
        { label: 'Credit Notes', route: '/admin/ar/credit-notes', icon: 'bi-file-earmark-minus', available: true, permission: 'AR.VIEW' },
        { label: 'Write-offs', route: '/admin/ar/write-offs', icon: 'bi-x-octagon', available: true, permission: 'AR.VIEW' },
        { label: 'AR Ageing', route: '/admin/ar/ageing', icon: 'bi-bar-chart-steps', available: true, permission: 'AR.STATEMENT.VIEW' },
        { label: 'Customer Statement', route: '/admin/ar/statement', icon: 'bi-file-earmark-text', available: true, permission: 'AR.STATEMENT.VIEW' },
        { label: 'AR Reconciliation', route: '/admin/ar/reconciliation', icon: 'bi-bank', available: true, permission: 'AR.VIEW', keywords: ['ar control', 'debtors control', 'receivables reconciliation', 'sub-ledger', 'subledger', 'tie-out', '1200'] },
        { label: 'AR Opening Balance', route: '/admin/ar/opening-balance', icon: 'bi-pencil-square', available: true, permission: 'AR.OPENING.SET' },
        { label: 'Payables', route: '/admin/ap/supplier-bills', icon: 'bi-receipt-cutoff', available: true, permission: 'AP.VIEW' },
        { label: 'Who Do We Owe', route: '/admin/ap/owed', icon: 'bi-people', available: true, permission: 'AP.VIEW', keywords: ['owe', 'debts', 'unpaid bills', 'supplier balances', 'madeni', 'deni', 'wadai'] },
        { label: 'Enter Bill', route: '/admin/ap/supplier-bills/enter', icon: 'bi-file-earmark-plus', available: true, permission: 'AP.BILL.ENTER' },
        { label: 'Record Payment', route: '/admin/ap/payments/record', icon: 'bi-cash-stack', available: true, permission: 'AP.PAYMENT.RUN' },
        { label: 'Payments', route: '/admin/ap/payments', icon: 'bi-cash-stack', available: true, permission: 'AP.VIEW' },
        { label: 'Debit Notes', route: '/admin/ap/debit-notes', icon: 'bi-file-earmark-minus', available: true, permission: 'AP.VIEW' },
        { label: 'AP Ageing', route: '/admin/ap/ageing', icon: 'bi-bar-chart-steps', available: true, permission: 'AP.VIEW' },
        { label: 'Supplier Statement', route: '/admin/ap/statement', icon: 'bi-file-earmark-text', available: true, permission: 'AP.VIEW' },
        { label: 'AP Opening Balance', route: '/admin/ap/opening-balance', icon: 'bi-pencil-square', available: true, permission: 'AP.OPENING.SET' },
        { label: 'Cash & Bank Accounts', route: '/admin/cash/accounts', icon: 'bi-wallet2', available: true, permission: 'CASH.VIEW' },
        { label: 'Cash Transfer', route: '/admin/cash/transfers/record', icon: 'bi-arrow-left-right', available: true, permission: 'CASH.TRANSFER' },
        { label: 'Transfers', route: '/admin/cash/transfers', icon: 'bi-arrow-left-right', available: true, permission: 'CASH.VIEW' },
        { label: 'Record Expense', route: '/admin/cash/expenses/record', icon: 'bi-wallet', available: true, permission: 'CASH.ENTRY.RECORD', keywords: ['expense', 'expenses', 'pay expense', 'matumizi', 'gharama', 'rent', 'kodi', 'wages', 'mshahara', 'electricity', 'umeme', 'water', 'maji', 'transport', 'usafiri', 'fuel', 'mafuta'] },
        // ARC-12 / LBO-17: this is where a day-to-day expense is paid out of cash, so the palette
        // must find it by what the owner calls it.
        { label: 'Cash / Bank Entry', route: '/admin/cash/entries/record', icon: 'bi-cash', available: true, permission: 'CASH.ENTRY.RECORD', keywords: ['expense', 'expenses', 'record expense', 'pay expense', 'matumizi', 'gharama', 'rent', 'kodi', 'electricity', 'umeme', 'water', 'maji', 'transport', 'usafiri', 'fuel', 'mafuta', 'cash out', 'money paid', 'money received'] },
        { label: 'Cheques', route: '/admin/cash/cheques', icon: 'bi-card-checklist', available: true, permission: 'CHEQUE.MANAGE' },
        { label: 'Bank Reconciliation', route: '/admin/cash/reconciliations', icon: 'bi-bank', available: true, permission: 'CASH.RECONCILE' },
        { label: 'Cash Statement', route: '/admin/cash/statement', icon: 'bi-file-earmark-bar-graph', available: true, permission: 'CASH.VIEW' },
        { label: 'Bank Deposits', route: '/admin/cash/deposits', icon: 'bi-bank', available: true, anyPermission: ['CASH.VIEW', 'CASH.DEPOSIT.RECORD'], keywords: ['banking', 'deposit slip', 'cash to bank', 'safe', 'kuweka benki'] },
        { label: 'Cash Counts', route: '/admin/cash/counts', icon: 'bi-cash-coin', available: true, permission: 'CASH.COUNT.VIEW' },
        { label: 'Petty Cash', route: '/admin/petty-cash/funds', icon: 'bi-piggy-bank', available: true, permission: 'PETTY_CASH.VIEW' },
        { label: 'VAT Returns', route: '/admin/tax/vat-returns', icon: 'bi-file-earmark-ruled', available: true, permission: 'VAT.VIEW' },
        { label: 'WHT Types', route: '/admin/tax/wht-types', icon: 'bi-percent', available: true, permission: 'WHT.VIEW' },
        { label: 'WHT Register', route: '/admin/tax/wht-register', icon: 'bi-table', available: true, permission: 'WHT.VIEW' },
        { label: 'Income Statement', route: '/admin/reporting/income-statement', icon: 'bi-bar-chart-line', available: true, permission: 'REPORT.PL.VIEW' },
        { label: 'Balance Sheet', route: '/admin/reporting/balance-sheet', icon: 'bi-building-check', available: true, permission: 'REPORT.BS.VIEW' },
        { label: 'Cash-Flow Statement', route: '/admin/reporting/cash-flow', icon: 'bi-cash-stack', available: true, permission: 'REPORT.CASHFLOW.VIEW' },
        {
          label: 'Changes in Equity',
          route: '/admin/reporting/changes-in-equity',
          icon: 'bi-diagram-3',
          available: true,
          permission: 'REPORT.BS.VIEW',
          keywords: ['equity', 'capital', 'drawings', 'dividends', 'retained earnings', 'owner', 'mtaji'],
        },
        {
          label: 'Financial Ratios',
          route: '/admin/reporting/ratios',
          icon: 'bi-speedometer2',
          available: true,
          allPermissions: ['REPORT.PL.VIEW', 'REPORT.BS.VIEW'],
          keywords: [
            'ratios', 'current ratio', 'quick ratio', 'margin', 'gearing', 'debt to equity',
            'return on equity', 'debtor days', 'creditor days', 'stock turnover', 'uwiano',
          ],
        },
        // G-60 owner planning. Keywords carry the owner's own words for these questions.
        {
          label: 'Branch Comparison',
          route: '/admin/reporting/branch-comparison',
          icon: 'bi-diagram-3-fill',
          available: true,
          permission: 'REPORT.PL.VIEW',
          keywords: ['branch p&l', 'branch profit', 'compare branches', 'branch ranking', 'tawi', 'matawi'],
        },
        {
          label: 'Cash Forecast',
          route: '/admin/reporting/cash-forecast',
          icon: 'bi-calendar-week',
          available: true,
          permission: 'REPORT.CASHFLOW.VIEW',
          keywords: ['cash forecast', 'cash plan', 'next weeks', 'can we pay', 'payroll cash', 'liquidity'],
        },
        {
          label: 'Management Pack',
          route: '/admin/reporting/management-pack',
          icon: 'bi-journal-richtext',
          available: true,
          allPermissions: ['REPORT.PL.VIEW', 'REPORT.BS.VIEW', 'REPORT.EXPORT'],
          keywords: ['management accounts', 'monthly pack', 'month end pack', 'board pack', 'monthly report'],
        },
        { label: 'Account Ledger', route: '/admin/reporting/account-ledger', icon: 'bi-journal-text', available: true, permission: 'REPORT.LEDGER.VIEW' },
        { label: 'Sales Report', route: '/admin/reports/sales', icon: 'bi-receipt-cutoff', available: true, permission: 'SALES.INVOICE.VIEW' },
        { label: 'Offers Report', route: '/admin/reports/offers', icon: 'bi-tag', available: true, permission: 'SALES.INVOICE.VIEW', keywords: ['offers', 'promotions', 'savings given', 'discount report'] },
        // K-2026-08-30 #2. Keywords carry the words a shopkeeper uses — they ask for "profit",
        // "gross profit" or "margin report", never for "profitability".
        {
          label: 'Profitability Report',
          route: '/admin/reports/profitability',
          icon: 'bi-graph-up-arrow',
          available: true,
          // Cost data: also INVENTORY.VALUATION.VIEW (ADM-14), equal to the route guard.
          allPermissions: ['SALES.INVOICE.VIEW', 'INVENTORY.VALUATION.VIEW'],
          keywords: ['profit', 'gross profit', 'margin', 'cost of sales', 'net sales', 'vat amount'],
        },
      ],
    },
    // ── Approvals ─────────────────────────────────────────────────────────────
    {
      label: 'Approvals',
      items: [
        { label: 'My Inbox', route: '/admin/approvals/inbox', icon: 'bi-inbox', available: true, permission: 'APPROVALS.DECIDE' },
        { label: 'All Requests', route: '/admin/approvals/requests', icon: 'bi-clipboard-check', available: true, permission: 'APPROVALS.REQUEST.VIEW' },
        { label: 'Waiting to Post', route: '/admin/approvals/waiting', icon: 'bi-hourglass-split', available: true, anyPermission: ['AP.PAYMENT.RUN', 'GL.POST'], keywords: ['pending payments', 'pending journals', 'approved payments', 'send for approval'] },
        { label: 'Approval Policies', route: '/admin/approvals/policies', icon: 'bi-shield-check', available: true, permission: 'APPROVALS.POLICY.VIEW' },
      ],
    },
    // ── Documents & PDF ────────────────────────────────────────────────────────
    {
      label: 'Documents & PDF',
      items: [
        { label: 'Generated Documents', route: '/admin/documents', icon: 'bi-file-earmark-pdf', available: true, permission: 'DOCUMENT.VIEW' },
        { label: 'Document Templates', route: '/admin/document-templates', icon: 'bi-layout-text-sidebar', available: true, permission: 'DOCUMENT.TEMPLATE.MANAGE' },
        { label: 'Document Branding', route: '/admin/document-branding', icon: 'bi-palette', available: true, permission: 'DOCUMENT.BRANDING.MANAGE' },
      ],
    },
    // ── Notifications ──────────────────────────────────────────────────────────
    {
      label: 'Notifications',
      items: [
        { label: 'Inbox', route: '/admin/notifications', icon: 'bi-bell', available: true, permission: 'NOTIFICATION.VIEW' },
        { label: 'Preferences', route: '/admin/notification-preferences', icon: 'bi-sliders', available: true, permission: 'NOTIFICATION.PREFERENCE.MANAGE' },
        { label: 'Type Catalogue', route: '/admin/notification-types', icon: 'bi-toggles', available: true, permission: 'NOTIFICATION.ADMIN' },
        { label: 'Sending Accounts', route: '/admin/notification-accounts', icon: 'bi-envelope-at', available: true, permission: 'NOTIFICATION.PROVIDER.MANAGE', keywords: ['email', 'smtp', 'sms'] },
        { label: 'Delivery Log', route: '/admin/notification-deliveries', icon: 'bi-journal-text', available: true, permission: 'NOTIFICATION.ADMIN' },
      ],
    },
    // ── Costing ──────────────────────────────────────────────────────────────
    {
      label: 'Costing',
      items: [
        {
          label: 'Dimension Types',
          route: '/admin/cost-centre/dimensions',
          icon: 'bi-diagram-3',
          available: true,
          permission: 'COSTING.VIEW',
        },
        {
          label: 'Dimension Values',
          route: '/admin/cost-centre/values',
          icon: 'bi-tags',
          available: true,
          permission: 'COSTING.VIEW',
        },
        {
          label: 'Sliced Trial Balance',
          route: '/admin/cost-centre/report',
          icon: 'bi-bar-chart-steps',
          available: true,
          permission: 'COSTING.VIEW',
        },
      ],
    },
    // ── Finance / Fixed Assets ────────────────────────────────────────────────
    {
      label: 'Finance / Fixed Assets',
      items: [
        { label: 'Asset Categories', route: '/admin/asset-categories', icon: 'bi-folder2-open', available: true, permission: 'FA.CATEGORY.VIEW' },
        { label: 'Fixed Assets', route: '/admin/fixed-assets', icon: 'bi-building-gear', available: true, permission: 'FA.VIEW' },
        { label: 'Register Asset', route: '/admin/fixed-assets/create', icon: 'bi-plus-circle', available: true, permission: 'FA.REGISTER.MANAGE' },
        { label: 'FA Reconciliation', route: '/admin/fixed-assets/reconciliation', icon: 'bi-bar-chart-steps', available: true, permission: 'FA.VIEW' },
        {
          label: 'Fixed Asset Register',
          route: '/admin/fixed-assets/register',
          icon: 'bi-journal-bookmark',
          available: true,
          permission: 'FA.VIEW',
          keywords: ['asset register', 'nbv', 'net book value', 'book value', 'depreciation', 'mali', 'rejista ya mali'],
        },
        { label: 'Depreciation Runs', route: '/admin/depreciation-runs', icon: 'bi-calendar3', available: true, permission: 'FA.VIEW' },
        { label: 'Run Depreciation', route: '/admin/depreciation-runs/post', icon: 'bi-play-circle', available: true, permission: 'FA.DEPRECIATE' },
      ],
    },
    // ── CRM ──────────────────────────────────────────────────────────────────
    {
      label: 'CRM',
      items: [
        { label: 'Leads', route: '/admin/crm/leads', icon: 'bi-person-lines-fill', available: true, permission: 'CRM.LEAD.VIEW' },
        { label: 'Opportunities', route: '/admin/crm/opportunities', icon: 'bi-graph-up-arrow', available: true, permission: 'CRM.OPPORTUNITY.VIEW' },
        { label: 'Pipeline Dashboard', route: '/admin/crm/pipeline', icon: 'bi-bar-chart-line', available: true, permission: 'CRM.PIPELINE.VIEW' },
        { label: 'Pipeline Stages', route: '/admin/crm/settings/pipeline-stages', icon: 'bi-kanban', available: true, permission: 'CRM.STAGE.MANAGE' },
        { label: 'CRM Activities', route: '/admin/crm/activities', icon: 'bi-calendar2-check', available: true, permission: 'CRM.ACTIVITY.VIEW' },
      ],
    },
    // ── HR & Payroll ─────────────────────────────────────────────────────────────
    {
      label: 'HR & Payroll',
      items: [
        { label: 'Employees', route: '/admin/hr/employees', icon: 'bi-people', available: true, permission: 'HR.EMPLOYEE.VIEW' },
        { label: 'Departments', route: '/admin/hr/departments', icon: 'bi-diagram-3', available: true, permission: 'HR.EMPLOYEE.VIEW' },
        { label: 'Employee Contracts', route: '/admin/hr/contracts', icon: 'bi-file-earmark-person', available: true, permission: 'HR.EMPLOYEE.VIEW' },
        { label: 'Pay Components', route: '/admin/hr/pay-components', icon: 'bi-sliders', available: true, permission: 'HR.PAYCOMPONENT.MANAGE' },
        { label: 'Payroll Runs', route: '/admin/hr/payroll-runs', icon: 'bi-cash-stack', available: true, permission: 'HR.PAYROLL.VIEW' },
        {
          label: 'Payroll Statutory Report',
          route: '/admin/reports/payroll-statutory',
          icon: 'bi-shield-check',
          available: true,
          permission: 'HR.PAYROLL.VIEW',
          keywords: ['paye', 'nssf', 'wcf', 'sdl', 'heslb', 'tra', 'statutory', 'payroll tax', 'kodi', 'makato'],
        },
        {
          label: 'Payroll to GL Reconciliation',
          route: '/admin/reports/payroll-gl-reconciliation',
          icon: 'bi-bank',
          available: true,
          allPermissions: ['HR.PAYROLL.VIEW', 'GL.VIEW'],
          keywords: ['payroll reconciliation', 'salary control', 'paye payable', 'nssf payable', 'wages tie-out', 'tie-out', 'audit'],
        },
        { label: 'Leave Requests', route: '/admin/hr/leave-requests', icon: 'bi-calendar-check', available: true, permission: 'HR.LEAVE.VIEW' },
        { label: 'Employee Loans', route: '/admin/hr/loans', icon: 'bi-bank', available: true, permission: 'HR.LOAN.MANAGE' },
        { label: 'Statutory Setup', route: '/admin/hr/statutory', icon: 'bi-shield-check', available: true, permission: 'HR.STATUTORY.MANAGE' },
      ],
    },
    // ── Projects ──────────────────────────────────────────────────────────────
    {
      label: 'Projects',
      items: [
        { label: 'Projects', route: '/admin/projects', icon: 'bi-kanban', available: true, permission: 'PROJECTS.PROJECT.VIEW' },
        { label: 'WIP Report', route: '/admin/projects/wip-report', icon: 'bi-graph-up-arrow', available: true, permission: 'PROJECTS.COSTING.VIEW' },
      ],
    },
    // ── Budgeting & Management Accounting ────────────────────────────────────
    {
      label: 'Budgeting',
      items: [
        { label: 'Budgets', route: '/admin/budgets', icon: 'bi-calculator', available: true, permission: 'BUDGETING.BUDGET.VIEW' },
        { label: 'Budget Variance Report', route: '/admin/budgeting/variance', icon: 'bi-bar-chart', available: true, permission: 'BUDGETING.REPORT.VIEW' },
        { label: 'Departmental Actuals', route: '/admin/budgeting/departmental-actuals', icon: 'bi-table', available: true, permission: 'BUDGETING.REPORT.VIEW' },
      ],
    },
    // ── Manufacturing ─────────────────────────────────────────────────────────
    {
      label: 'Manufacturing',
      items: [
        { label: 'Work Orders', route: '/admin/work-orders', icon: 'bi-gear-wide-connected', available: true, permission: 'MANUFACTURING.VIEW' },
        { label: 'WIP Reconciliation', route: '/admin/manufacturing/wip-reconciliation', icon: 'bi-bank', available: true, permission: 'MANUFACTURING.VIEW' },
        { label: 'Bills of Materials', route: '/admin/boms', icon: 'bi-diagram-3', available: true, permission: 'BOM.VIEW' },
      ],
    },
    // ── FX / Currency ─────────────────────────────────────────────────────────
    {
      label: 'FX / Currency',
      items: [
        { label: 'Currencies', route: '/admin/fx/currencies', icon: 'bi-coin', available: true, permission: 'CURRENCY.MANAGE' },
        { label: 'Exchange Rates', route: '/admin/fx/rates', icon: 'bi-currency-exchange', available: true, permission: 'CURRENCY.VIEW' },
        { label: 'Revaluation Runs', route: '/admin/fx/revaluation-runs', icon: 'bi-arrow-repeat', available: true, permission: 'FX.EXPOSURE.VIEW' },
      ],
    },
    // ── Analytics ─────────────────────────────────────────────────────────────
    {
      label: 'Analytics',
      items: [
        { label: 'Dashboard', route: '/admin/dashboard', icon: 'bi-speedometer2', available: true, permission: 'BI.VIEW' },
      ],
    },
    // ── Pharmacy (ADR-0087) ───────────────────────────────────────────────────
    {
      label: 'Pharmacy',
      items: [
        { label: 'Prescriptions', route: '/admin/pharmacy/prescriptions', icon: 'bi-prescription2', available: true, permission: 'PHARMACY.PRESCRIPTION.VIEW', keywords: ['prescription', 'rx', 'repeat', 'dawa'] },
        { label: 'Patients', route: '/admin/pharmacy/patients', icon: 'bi-person-vcard', available: true, permission: 'PHARMACY.PRESCRIPTION.VIEW', keywords: ['patient', 'history'] },
        { label: 'Sales to Check', route: '/admin/pharmacy/sales-to-check', icon: 'bi-clipboard-check', available: true, permission: 'PHARMACY.PRESCRIPTION.VIEW', keywords: ['pharmacist', 'without prescription', 'dispensed'] },
        { label: 'Controlled Register', route: '/admin/pharmacy/controlled-register', icon: 'bi-journal-medical', available: true, permission: 'PHARMACY.CONTROLLED.VIEW', keywords: ['controlled drugs', 'register', 'narcotics', 'balance check'] },
      ],
    },
    // ── Point of Sale ─────────────────────────────────────────────────────────
    {
      label: 'Point of Sale',
      items: [
        { label: 'Point of Sale', route: '/admin/pos/sell', icon: 'bi-cart-check', available: true, permission: 'POS.SALE.CREATE' },
        { label: 'POS Sessions', route: '/admin/pos/sessions', icon: 'bi-shop', available: true, permission: 'POS.SESSION.VIEW' },
        { label: 'POS Tills', route: '/admin/pos/tills', icon: 'bi-safe2', available: true, permission: 'POS.TILL.VIEW' },
        { label: 'Till Health', route: '/admin/pos/till-health', icon: 'bi-activity', available: true, permission: 'POS.TILL.VIEW', keywords: ['sync', 'last seen', 'offline', 'till status', 'heartbeat'] },
        { label: 'Offline Sales Review', route: '/admin/pos/offline-review', icon: 'bi-wifi-off', available: true, permission: 'POS.OFFLINE.REVIEW', keywords: ['offline', 'review', 'held sales'] },
        { label: 'Restaurant Orders', route: '/admin/restaurant/orders', icon: 'bi-receipt', available: true, permission: 'RESTAURANT.ORDER.MANAGE' },
        { label: 'Kitchen Display', route: '/admin/restaurant/kitchen', icon: 'bi-fire', available: true, permission: 'RESTAURANT.KITCHEN.MANAGE' },
        { label: 'Sold Out Today', route: '/admin/restaurant/sold-out', icon: 'bi-slash-circle', available: true, anyPermission: ['RESTAURANT.KITCHEN.MANAGE', 'RESTAURANT.SETUP.MANAGE', 'RESTAURANT.ORDER.MANAGE'], keywords: ['sold out', 'finished', 'not available', 'only left', 'menu item'] },
        { label: 'Table Bookings', route: '/admin/restaurant/bookings', icon: 'bi-calendar-check', available: true, permission: 'RESTAURANT.ORDER.MANAGE', keywords: ['booking', 'reservation', 'reserve a table', 'deposit', 'no show'] },
        { label: 'Deliveries', route: '/admin/restaurant/deliveries', icon: 'bi-bicycle', available: true, permission: 'RESTAURANT.ORDER.MANAGE', keywords: ['delivery', 'rider', 'riders owe', 'send out'] },
        { label: 'Kitchen Batches', route: '/admin/restaurant/batches', icon: 'bi-basket', available: true, permission: 'STOCK.WRITEOFF.CREATE', restaurantOnly: true, keywords: ['batch', 'prepare', 'cook in advance', 'sauce'] },
        { label: 'Waste and Staff Meals', route: '/admin/restaurant/waste', icon: 'bi-trash3', available: true, permission: 'STOCK.WRITEOFF.CREATE', restaurantOnly: true, keywords: ['waste', 'spoiled food', 'staff meal', 'write off'] },
        { label: 'Restaurant Setup', route: '/admin/restaurant/setup', icon: 'bi-cup-hot', available: true, permission: 'RESTAURANT.SETUP.MANAGE' },
        { label: 'Restaurant Dashboard', route: '/admin/restaurant/dashboard', icon: 'bi-speedometer2', available: true, permission: 'SALES.INVOICE.VIEW', keywords: ['flash report', 'daily summary', 'restaurant sales', 'busy hours'] },
        { label: 'Session Reports', route: '/admin/restaurant/sessions', icon: 'bi-journal-text', available: true, permission: 'POS.SESSION.VIEW', keywords: ['session report', 'shift report', 'till session', 'z report', 'items sold', 'waiter', 'open bills'] },
        { label: 'Restaurant Reports', route: '/admin/restaurant/reports', icon: 'bi-person-badge', available: true, permission: 'SALES.INVOICE.VIEW', keywords: ['waiter', 'waiter sales', 'bills', 'pending bills', 'sales by hour', 'payments', 'cancelled orders', 'voided items'] },
        { label: 'Tips, Food Cost and Bookings', route: '/admin/restaurant/service-reports', icon: 'bi-clipboard-data', available: true, permission: 'SALES.INVOICE.VIEW', restaurantOnly: true, keywords: ['tips', 'service charge', 'food cost', 'ingredient use', 'bar report', 'deliveries report', 'bookings report', 'deposits'] },
        { label: 'Kitchen Speed', route: '/admin/restaurant/kitchen-speed', icon: 'bi-stopwatch', available: true, permission: 'SALES.INVOICE.VIEW', keywords: ['kitchen speed', 'ticket time', 'prep time', 'slow kitchen', 'bar speed', 'ready time', 'muda wa jikoni'] },
      ],
    },
  ];

  /**
   * Nav groups with permission-filtered items. Reactive: recomputes when permissions change.
   * Groups whose items are all filtered out are dropped entirely, so a user never sees a group
   * header with no items under it (UI/UX: no dangling empty groups).
   */
  /** What platform administration consists of; everything else is a tenant's business. */
  private static readonly PLATFORM_HOME_ROUTES = new Set([
    '/admin/platform/tenants',
    '/admin/platform/subscriptions',
    '/admin/platform/subscription-prices',
    '/admin/platform/subscription-payment-methods',
    '/admin/platform/sms-bundles',
    '/admin/platform/notification-accounts',
    '/admin/platform/notification-sending',
    '/admin/users',
    '/admin/roles',
    '/admin/audit',
  ]);

  readonly nav = computed<readonly NavGroup[]>(() =>
    this.allNav
      .map((group) => ({
        ...group,
        items: group.items.filter(
          (item) =>
            this.isNavItemVisible(item) &&
            (!this.atPlatformHome() || ShellComponent.PLATFORM_HOME_ROUTES.has(item.route)),
        ),
      }))
      .filter((group) => group.items.length > 0),
  );

  // ── Collapsible groups (owner, 2026-12-02: "like the pharmacy app") ────────────────────────

  /** Icon per group header; a group added later falls back to a folder. */
  private static readonly GROUP_ICONS: Readonly<Record<string, string>> = {
    Administration: 'bi-shield-lock',
    Platform: 'bi-hdd-network',
    Parties: 'bi-people',
    Products: 'bi-box-seam',
    'Data Tools': 'bi-database',
    Sales: 'bi-cart3',
    Inventory: 'bi-boxes',
    Purchasing: 'bi-bag',
    Accounting: 'bi-journal-bookmark',
    Approvals: 'bi-check2-square',
    'Documents & PDF': 'bi-file-earmark-pdf',
    Notifications: 'bi-bell',
    Costing: 'bi-diagram-2',
    'Finance / Fixed Assets': 'bi-building',
    CRM: 'bi-person-lines-fill',
    'HR & Payroll': 'bi-person-badge',
    Projects: 'bi-kanban',
    Budgeting: 'bi-pie-chart',
    Manufacturing: 'bi-gear-wide-connected',
    'FX / Currency': 'bi-currency-exchange',
    Analytics: 'bi-graph-up',
    'Point of Sale': 'bi-shop',
    Pharmacy: 'bi-capsule',
  };

  /** The current URL (path only), kept in step with the router. */
  private readonly currentPath = signal(this.router.url.split(/[?#]/)[0]);

  /**
   * The group the user opened or closed by hand since the last navigation: a label, '' for "all
   * closed", or null for "follow the current page".
   */
  private readonly manualOpenGroup = signal<string | null>(null);

  /**
   * The menu entry for the current page: the item whose route is the LONGEST prefix of it. Only this
   * one is highlighted — routerLinkActive lit both "Stock On-Hand" (/admin/stock) and "Item Inquiry"
   * (/admin/stock/item-inquiry) at once.
   */
  private readonly activeMatch = computed<{ group: string; route: string } | null>(() => {
    const path = this.currentPath();
    let best: { group: string; route: string } | null = null;
    for (const group of this.nav()) {
      for (const item of group.items) {
        const hit = path === item.route || path.startsWith(item.route + '/');
        if (hit && (!best || item.route.length > best.route.length)) {
          best = { group: group.label, route: item.route };
        }
      }
    }
    return best;
  });

  /** The group holding the current page. */
  readonly activeGroup = computed<string | null>(() => this.activeMatch()?.group ?? null);

  /** The route of the single highlighted menu item. */
  readonly activeRoute = computed<string | null>(() => this.activeMatch()?.route ?? null);

  isGroupOpen(label: string): boolean {
    const manual = this.manualOpenGroup();
    return (manual ?? this.activeGroup()) === label;
  }

  /** Accordion: opening a group closes the others; clicking the open one closes it. */
  toggleGroup(label: string): void {
    this.manualOpenGroup.set(this.isGroupOpen(label) ? '' : label);
  }

  groupIcon(label: string): string {
    return ShellComponent.GROUP_ICONS[label] ?? 'bi-folder2';
  }

  groupId(label: string): string {
    return 'nav-group-' + label.toLowerCase().replace(/[^a-z0-9]+/g, '-');
  }

  private isNavItemVisible(item: NavItem): boolean {
    if (
      item.restaurantOnly &&
      lockedModuleFor('RESTAURANT.ORDER.MANAGE', this.session.subscription()?.lockedModules)
    ) {
      return false;
    }
    if (item.allPermissions && item.allPermissions.length > 0) {
      return item.allPermissions.every((code) => this.session.hasPermission(code));
    }
    if (item.anyPermission && item.anyPermission.length > 0) {
      return item.anyPermission.some((code) => this.session.hasPermission(code));
    }
    return !item.permission || this.session.hasPermission(item.permission);
  }

  /**
   * Flattened, permission-filtered destinations for the command palette.
   * Only includes available items (available === true) so "soon" badges don't appear
   * as navigable targets.
   */
  readonly searchDestinations = computed<readonly NavDestination[]>(() =>
    this.nav().flatMap((g) =>
      g.items
        .filter((i) => i.available)
        .map((i) => ({
          label: i.label,
          route: i.route,
          group: g.label,
          icon: i.icon,
          keywords: i.keywords,
        })),
    ),
  );

  constructor() {
    // A new screen starts at its top: the content area is its own scroller, so the router's
    // window-based scroll handling does not reach it.
    this.router.events
      .pipe(filter((e) => e instanceof NavigationEnd), takeUntilDestroyed())
      .subscribe((e) => {
        this.mainScroll()?.nativeElement.scrollTo?.({ top: 0 });
        // The sidebar follows the page again: its group opens, others close.
        this.currentPath.set((e as NavigationEnd).urlAfterRedirects.split(/[?#]/)[0]);
        this.manualOpenGroup.set(null);
      });
    if (this.session.isAuthenticated()) {
      // Paint the last-known brand at once, then confirm it from the server (V118).
      this.brand.applyRemembered();
      this.organisations.current().subscribe({
        next: (o) => {
          this.currentOrgAlias.set(o.alias ?? null);
          this.currentOrgName.set(o.name ?? null);
          this.brand.apply(o.brandColor ?? null);
        },
        error: () => this.currentOrgAlias.set(null),
      });
    }
    this.healthService.getHealth().subscribe({
      next: (h) => {
        this.health.set(h);
        this.state.set('ok');
      },
      error: () => this.state.set('error'),
    });

    // Re-hydrate effective permissions after a page refresh. Failure is non-fatal — the user is
    // still authenticated; they just get a conservative (empty) permission set until next login.
    if (this.session.isAuthenticated()) {
      this.auth.me().subscribe({ error: () => undefined });
      this.auth.myBranches().subscribe({
        next: (list) => this.branches.set(list),
        error: () => this.branches.set([]),
      });
    }
  }

  /** Full reload, so every cached list and permission set is rebuilt. A seam for specs. */
  protected navigate(url: string): void {
    window.location.assign(url);
  }

  /** Leaves the entered tenant: back to the operator's own default branch, app reloaded. */
  returnHome(): void {
    this.session.setPlatformTenant(null);
    this.session.setActiveBranchUid(null);
    this.navigate('/admin/platform/tenants');
  }

  onBranchPick(branchUid: string): void {
    const entered = this.session.platformTenant();
    if (entered) {
      // Inside a tenant the list holds the TENANT's branches (/auth/my-branches answers with them
      // for the platform operator, owner 2026-11-12): moving between them stays inside the tenant.
      // Leaving is "Return to my organisation". Reload the page, as entering does, so every cached
      // list is rebuilt for the new branch.
      const picked = this.branches().find((b) => b.branchUid === branchUid);
      this.branchMenuOpen.set(false);
      if (!picked || branchUid === this.session.activeBranchUid()) return;
      this.session.setPlatformTenant({
        ...entered,
        branchUid: picked.branchUid,
        branchName: picked.branchName,
        branchCode: picked.branchCode,
      });
      this.session.setActiveBranchUid(picked.branchUid);
      this.navigate(window.location.pathname + window.location.search);
      return;
    }
    const active = this.activeBranch();
    if (active?.branchUid === branchUid) {
      this.branchMenuOpen.set(false);
      return;
    }
    this.switching.set(true);
    this.branchMenuOpen.set(false);
    this.auth.switchBranch(branchUid).subscribe({
      next: () => this.switching.set(false),
      error: () => this.switching.set(false),
    });
  }

  closeSidebar(): void {
    if (this.sidebarOpen()) {
      this.sidebarOpen.set(false);
    }
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    this.closeSidebar();
    this.userMenuOpen.set(false);
    this.branchMenuOpen.set(false);
  }

  // Close any open dropdown on an outside click; each menu stops propagation on its own click.
  @HostListener('document:click')
  onDocumentClick(): void {
    if (this.userMenuOpen()) this.userMenuOpen.set(false);
    if (this.branchMenuOpen()) this.branchMenuOpen.set(false);
  }

  logout(): void {
    this.auth.logout().subscribe({
      next: () => this.router.navigateByUrl('/login'),
      error: () => this.router.navigateByUrl('/login'),
    });
  }
}
