/** Tenant subscription plans (ADR-0069). Mirrors the backend DTOs; BigDecimal amounts are numbers. */

export type PlanCode = 'BASIC' | 'STANDARD' | 'PREMIUM' | 'ENTERPRISE';
export type SubscriptionStage =
  | 'UNRESTRICTED'
  | 'TRIAL'
  | 'ACTIVE'
  | 'GRACE'
  | 'READ_ONLY'
  | 'SUSPENDED';
export type BillingCycle = 'MONTHLY' | 'QUARTERLY' | 'HALF_YEARLY' | 'ANNUAL' | 'CUSTOM';
export type CapResource = 'USERS' | 'BRANCHES' | 'TILLS' | 'COMPANIES' | 'PRODUCTS';

export interface ModuleRef {
  code: string;
  name: string;
}

/** GET /subscription-plans. A null max is unlimited. */
export interface PlanCatalogue {
  plans: PlanDefinition[];
  addOns: { code: 'RESTAURANT' | 'ORBIXHQ' | 'MOBILE_POS'; name: string }[];
}

export interface PlanDefinition {
  code: PlanCode;
  name: string;
  rank: number;
  maxUsers: number | null;
  maxBranches: number | null;
  maxTills: number | null;
  maxCompanies: number | null;
  /** Null is unlimited (Enterprise). */
  maxProducts: number | null;
  modules: ModuleRef[];
}

export interface CapUsage {
  resource: CapResource;
  planLimit: number | null;
  override: number | null;
  effectiveLimit: number | null;
  inUse: number;
}

export interface SubscriptionPayment {
  uid: string;
  amount: number;
  currencyCode: string;
  paidOn: string;
  /** Null for a payment on a one-off or SMS invoice, the only ones that can be cancelled. */
  paidUntil: string | null;
  reference: string | null;
  note: string | null;
  /** ISO instant. */
  recordedAt: string;
  recordedBy: string | null;
  invoiceNo: string | null;
  /** ISO instant; a cancelled payment no longer counts. */
  cancelledAt: string | null;
  cancelReason: string | null;
}

/** GET/PUT /organisations/uid/{uid}/subscription. */
export interface TenantSubscription {
  organisationUid: string;
  organisationName: string;
  /** False: no plan yet, so the tenant is unrestricted. */
  assigned: boolean;
  planCode: PlanCode | null;
  planName: string | null;
  addOnRestaurant: boolean;
  addOnOrbixHq: boolean;
  /** ADR-0074: selling from the OrbixHQ app. Only together with OrbixHQ. */
  addOnMobilePos: boolean;
  billingCycle: BillingCycle | null;
  trialEndsOn: string | null;
  paidUntil: string | null;
  graceDays: number;
  readOnlyDays: number;
  notes: string | null;
  stage: SubscriptionStage;
  dueDate: string | null;
  readOnlyFrom: string | null;
  suspendedFrom: string | null;
  caps: CapUsage[];
  modules: ModuleRef[];
  payments: SubscriptionPayment[];
  /** Negotiated price per period, excluding VAT; replaces the price list. Both or neither. */
  contractAmount: number | null;
  contractCurrency: string | null;
  /** Newest first. */
  invoices: SubscriptionInvoice[];
  /** Where invoices are emailed; null = the tenant's administrators. */
  billingEmail: string | null;
  /** How to pay, as shown on unpaid invoices. */
  paymentMethods: PaymentMethod[];
}

export interface SaveSubscriptionRequest {
  planCode: PlanCode;
  addOnRestaurant: boolean;
  addOnOrbixHq: boolean;
  /** ADR-0074: selling from the OrbixHQ app. Only together with OrbixHQ. */
  addOnMobilePos: boolean;
  billingCycle: BillingCycle;
  trialEndsOn: string | null;
  paidUntil: string | null;
  graceDays: number;
  readOnlyDays: number;
  maxUsersOverride: number | null;
  maxBranchesOverride: number | null;
  maxTillsOverride: number | null;
  maxCompaniesOverride: number | null;
  /** Null = the plan's product cap. */
  maxProductsOverride: number | null;
  contractAmount: number | null;
  contractCurrency: string | null;
  notes: string | null;
}

export interface RecordPaymentRequest {
  amount: number;
  currencyCode: string;
  paidOn: string;
  paidUntil: string | null;
  reference: string | null;
  note: string | null;
  /**
   * Pays this invoice; paidUntil is ignored. A subscription invoice needs exactly its total, a one-off
   * invoice takes any part of its balance, an SMS invoice its whole balance.
   */
  invoiceUid?: string;
  /** Explicit confirmation to move paid-until earlier than it is now (free-form payments only). */
  allowEarlierPaidUntil?: boolean;
}

/** The slice of the subscription every tenant user sees (GET /auth/me). */
export interface SubscriptionSummary {
  planCode: PlanCode;
  planName: string;
  stage: SubscriptionStage;
  dueDate: string | null;
  readOnlyFrom: string | null;
  suspendedFrom: string | null;
  addOnRestaurant: boolean;
  addOnOrbixHq: boolean;
  /** ADR-0074: selling from the OrbixHQ app. Only together with OrbixHQ. */
  addOnMobilePos: boolean;
  /** Modules the plan does not include, with where they can be had. */
  lockedModules: LockedModuleDto[];
  openInvoiceNo: string | null;
  openInvoiceTotal: number | null;
  openInvoiceCurrency: string | null;
}

/**
 * A module outside the tenant's plan. A permission code belongs to it when it starts with one of
 * `prefixes` or equals one of `codes`, and is not in `exceptions`.
 */
export interface LockedModuleDto {
  code: string;
  name: string;
  /** e.g. 'Premium plan' or 'Restaurant add-on'. */
  availableOn: string;
  prefixes: string[];
  codes: string[];
  exceptions: string[];
}

export type PriceItemCode =
  | 'BASIC' | 'STANDARD' | 'PREMIUM' | 'ENTERPRISE' | 'RESTAURANT' | 'ORBIXHQ' | 'MOBILE_POS';
/** Cycles that carry a list price (CUSTOM has none). */
export type PricedCycle = 'MONTHLY' | 'QUARTERLY' | 'HALF_YEARLY' | 'ANNUAL';

/** GET /subscription-prices. Amounts exclude VAT. */
export interface SubscriptionPrice {
  itemCode: PriceItemCode;
  itemName: string;
  billingCycle: PricedCycle;
  currencyCode: string;
  amount: number;
  updatedAt: string;
}

export interface PriceChange {
  itemCode: PriceItemCode;
  billingCycle: PricedCycle;
  currencyCode: string;
  /** Null removes the price. */
  amount: number | null;
}

export type InvoiceStatus = 'OPEN' | 'PAID' | 'VOID';

export interface InvoiceParty {
  name: string;
  tin: string | null;
  vrn: string | null;
}

export interface InvoiceLine {
  lineNo: number;
  itemCode: string;
  description: string;
  amount: number;
  /** Quantity and unit price are null on a subscription invoice. */
  quantity: number | null;
  unitPrice: number | null;
}

export type OneOffItem = 'SETUP' | 'TRAINING' | 'DEVICE' | 'OTHER';

export interface OneOffLine {
  item: OneOffItem;
  description: string;
  quantity: number;
  /** Before VAT. */
  unitPrice: number;
}

export interface IssueOneOffInvoiceRequest {
  currencyCode: string;
  dueOn: string;
  lines: OneOffLine[];
}

/** GET /subscription-sms-bundles (ADR-0090). The price is before VAT. */
export interface SmsBundle {
  uid: string;
  name: string;
  messages: number;
  price: number;
  currencyCode: string;
  /** On sale. */
  active: boolean;
}

export type SaveSmsBundleRequest = Omit<SmsBundle, 'uid'>;

export interface IssueSmsInvoiceRequest {
  bundleUid: string;
  dueOn: string;
}

export interface SmsCreditMove {
  uid: string;
  kind: 'PURCHASE' | 'REVERSAL' | 'ADJUSTMENT';
  /** Below zero when messages were taken away. */
  messages: number;
  reason: string | null;
  createdAt: string;
  createdBy: string | null;
}

/** A tenant's prepaid SMS (ADR-0090). */
export interface SmsCredit {
  /** Below zero when a payment was cancelled after its messages were used. */
  balance: number;
  low: boolean;
  /** Newest first; always empty for the tenant itself. */
  moves: SmsCreditMove[];
}

/** Plan, billing cycle and period are null on a one-off (ADR-0089) or SMS (ADR-0090) invoice. */
export interface SubscriptionInvoice {
  uid: string;
  invoiceNo: string;
  organisationUid: string;
  organisationName: string;
  planCode: PlanCode | null;
  planName: string | null;
  billingCycle: BillingCycle | null;
  periodStart: string | null;
  periodEnd: string | null;
  issuedOn: string;
  dueOn: string;
  currencyCode: string;
  subtotal: number;
  /** Percent, e.g. 18. */
  vatRate: number;
  vatAmount: number;
  total: number;
  status: InvoiceStatus;
  paidOn: string | null;
  voidReason: string | null;
  seller: InvoiceParty;
  buyer: InvoiceParty;
  lines: InvoiceLine[];
  kind: 'SUBSCRIPTION' | 'ONE_OFF' | 'SMS';
  /** Without cancelled payments. */
  amountPaid: number;
  /** What is left to pay; 0 once it is paid or void. */
  balance: number;
  /** The messages an SMS invoice buys; null for the other kinds. */
  smsMessages: number | null;
}

export interface DueTenant {
  organisationUid: string;
  organisationName: string;
  planName: string;
  stage: SubscriptionStage;
  dueDate: string | null;
  daysToDue: number | null;
  readOnlyFrom: string | null;
  suspendedFrom: string | null;
  openInvoiceUid: string | null;
  openInvoiceNo: string | null;
  openInvoiceTotal: number | null;
  openInvoiceCurrency: string | null;
  /** Why no invoice can be issued (e.g. no price), else null. */
  problem: string | null;
}

export interface MoneyByCurrency {
  currencyCode: string;
  amount: number;
}

export interface SubscriptionOverview {
  monthlyRecurringRevenue: MoneyByCurrency[];
  outstanding: MoneyByCurrency[];
  tenantsByStage: Partial<Record<SubscriptionStage, number>>;
  openUpgradeRequests: number;
  tenantsWithoutPrice: number;
}

export type PaymentMethodKind = 'BANK' | 'MOBILE_MONEY';

export interface SavePaymentMethodRequest {
  kind: PaymentMethodKind;
  providerName: string;
  accountName: string;
  accountNo: string;
  bankBranch: string | null;
  swiftBic: string | null;
  /** Null = any currency. */
  currencyCode: string | null;
  instructions: string | null;
  sortOrder: number;
  active: boolean;
}

/** GET /subscription-payment-methods (ADR-0089). */
export interface PaymentMethod extends SavePaymentMethodRequest {
  uid: string;
}

/** GET /organisations/uid/{uid}/subscription/emails. */
export interface BillingEmail {
  uid: string;
  kind: 'INVOICE' | 'PAYMENT' | 'REMINDER';
  invoiceNo: string | null;
  /** Empty when there was nobody to send to. */
  sentTo: string;
  /** UNKNOWN: it may or may not have arrived. */
  status: 'PENDING' | 'SENT' | 'FAILED' | 'UNKNOWN';
  problem: string | null;
  createdAt: string;
  /** Null = sent automatically. */
  requestedBy: string | null;
}

/** The server's user-safe text for a failed call, else the fallback. */
export function serverMessage(err: unknown, fallback: string): string {
  const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
  return errors?.length ? errors.join(' ') : fallback;
}

/** Number-input helper: '' / null / NaN reads as unset. */
export function toNumber(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null;
  const n = Number(v);
  return Number.isNaN(n) ? null : n;
}

export const hasTwoDecimals = (n: number): boolean => Math.abs(n * 100 - Math.round(n * 100)) < 1e-4;

export type UpgradeRequestStatus = 'OPEN' | 'DONE' | 'DECLINED';

export interface UpgradeRequest {
  uid: string;
  organisationUid: string;
  organisationName: string;
  moduleCode: string | null;
  moduleName: string | null;
  note: string | null;
  status: UpgradeRequestStatus;
  requestedBy: string | null;
  createdAt: string;
  handledBy: string | null;
  handledAt: string | null;
  handledNote: string | null;
}

/** GET /my-subscription (tenant administrators, COMPANY.MANAGE). planCode null + UNRESTRICTED: no plan. */
export interface MySubscription {
  planCode: PlanCode | null;
  planName: string | null;
  stage: SubscriptionStage;
  billingCycle: BillingCycle | null;
  trialEndsOn: string | null;
  paidUntil: string | null;
  dueDate: string | null;
  readOnlyFrom: string | null;
  suspendedFrom: string | null;
  addOnRestaurant: boolean;
  addOnOrbixHq: boolean;
  addOnMobilePos: boolean;
  caps: CapUsage[];
  modules: ModuleRef[];
  lockedModules: LockedModuleDto[];
  /** Never includes VOID. */
  invoices: SubscriptionInvoice[];
  payments: SubscriptionPayment[];
  upgradeRequestOpen: boolean;
  billingEmail: string | null;
  paymentMethods: PaymentMethod[];
  /** The SMS bundles on sale. */
  smsBundles: SmsBundle[];
  catalogue: PlanCatalogue;
}

/** True when the permission code belongs to the module (prefix or exact code, minus exceptions). */
export function lockedModuleFor(
  code: string,
  locked: readonly LockedModuleDto[] | null | undefined,
): LockedModuleDto | null {
  for (const m of locked ?? []) {
    if (m.exceptions?.includes(code)) continue;
    if (m.codes?.includes(code) || m.prefixes?.some((p) => code.startsWith(p))) return m;
  }
  return null;
}

/** "TZS 82,600.00" */
export function formatMoney(currency: string, amount: number): string {
  return `${currency} ${amount.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export const PRICED_CYCLES: { code: PricedCycle; label: string }[] = [
  { code: 'MONTHLY', label: 'Monthly' },
  { code: 'QUARTERLY', label: 'Quarterly' },
  { code: 'HALF_YEARLY', label: 'Half-yearly' },
  { code: 'ANNUAL', label: 'Annual' },
];

export const PRICE_ITEMS: { code: PriceItemCode; label: string }[] = [
  { code: 'BASIC', label: 'Basic plan' },
  { code: 'STANDARD', label: 'Standard plan' },
  { code: 'PREMIUM', label: 'Premium plan' },
  { code: 'ENTERPRISE', label: 'Enterprise plan' },
  { code: 'RESTAURANT', label: 'Restaurant add-on' },
  { code: 'ORBIXHQ', label: 'OrbixHQ app add-on' },
  { code: 'MOBILE_POS', label: 'Mobile POS add-on' },
];

export const BILLING_CYCLES: { code: BillingCycle; label: string }[] = [
  { code: 'MONTHLY', label: 'Monthly' },
  { code: 'QUARTERLY', label: 'Quarterly' },
  { code: 'HALF_YEARLY', label: 'Half-yearly' },
  { code: 'ANNUAL', label: 'Annual' },
  { code: 'CUSTOM', label: 'Custom' },
];

export const CAP_LABELS: Record<CapResource, string> = {
  USERS: 'Users',
  BRANCHES: 'Branches',
  TILLS: 'POS tills',
  COMPANIES: 'Companies',
  PRODUCTS: 'Products',
};

export function stageLabel(stage: SubscriptionStage): string {
  switch (stage) {
    case 'TRIAL': return 'Trial';
    case 'ACTIVE': return 'Active';
    case 'GRACE': return 'Payment overdue';
    case 'READ_ONLY': return 'Read-only';
    case 'SUSPENDED': return 'Suspended';
    default: return 'Unrestricted';
  }
}

/** status-tag modifier for a stage. */
export function stageTagClass(stage: SubscriptionStage): string {
  switch (stage) {
    case 'TRIAL': return 'status-tag--info';
    case 'ACTIVE': return 'status-tag--ok';
    case 'GRACE': return 'status-tag--warn';
    case 'READ_ONLY':
    case 'SUSPENDED': return 'status-tag--danger';
    default: return 'status-tag--neutral';
  }
}

// ── Local-date helpers (yyyy-MM-dd strings; no time zone drift) ──────────────

const pad = (n: number): string => String(n).padStart(2, '0');

/** Today in the browser's local calendar, as yyyy-MM-dd. */
export function localToday(now: Date = new Date()): string {
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

function parseIso(iso: string): { y: number; m: number; d: number } {
  const [y, m, d] = iso.split('-').map(Number);
  return { y, m, d };
}

/** Whole days from `from` to `to` (both yyyy-MM-dd). Negative when `to` is earlier. */
export function daysBetween(from: string, to: string): number {
  const a = parseIso(from);
  const b = parseIso(to);
  return Math.round((Date.UTC(b.y, b.m - 1, b.d) - Date.UTC(a.y, a.m - 1, a.d)) / 86_400_000);
}

/** Adds calendar months, clamping the day to the end of a shorter month. */
export function addMonths(iso: string, months: number): string {
  const { y, m, d } = parseIso(iso);
  const total = y * 12 + (m - 1) + months;
  const ny = Math.floor(total / 12);
  const nm = (total % 12) + 1;
  const last = new Date(Date.UTC(ny, nm, 0)).getUTCDate();
  return `${ny}-${pad(nm)}-${pad(Math.min(d, last))}`;
}

/** The suggested new paid-until: `from` plus one billing cycle. Null for CUSTOM or no cycle. */
export function addCycle(from: string, cycle: BillingCycle | null): string | null {
  switch (cycle) {
    case 'MONTHLY': return addMonths(from, 1);
    case 'QUARTERLY': return addMonths(from, 3);
    case 'HALF_YEARLY': return addMonths(from, 6);
    case 'ANNUAL': return addMonths(from, 12);
    default: return null;
  }
}
