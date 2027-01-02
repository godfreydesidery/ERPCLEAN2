/** What each check means and where it is put right (ADR-0094). The codes come from the server. */
export interface SetupCheckText {
  readonly area: string;
  readonly title: string;
  readonly why: string;
  readonly action: string;
  readonly route: string;
}

/** Shown in this order. Each route is open to anyone the server sends the line to. */
export const SETUP_CHECK_TEXTS: Readonly<Record<string, SetupCheckText>> = {
  COMPANY_DETAILS: {
    area: 'Company and tax',
    title: 'Company details are missing',
    why: 'They are printed on receipts and invoices, and needed for tax.',
    action: 'Open Companies',
    route: '/admin/companies',
  },
  VRN_MISSING: {
    area: 'Company and tax',
    title: 'Set as VAT registered, but there is no VRN',
    why: 'If the company is not registered for VAT, it is charging VAT it should not. Turn VAT off, or enter the VRN.',
    action: 'Open Companies',
    route: '/admin/companies',
  },
  COST_WITH_VAT: {
    area: 'Company and tax',
    title: 'Most sales are below cost before VAT, but not after it',
    why: 'Costs were probably entered with VAT in them, or the company is not VAT registered. Profit looks lower than it is.',
    action: 'Check the VAT setting',
    route: '/admin/companies',
  },
  TAKINGS_IN_CASH: {
    area: 'Money',
    title: 'Card or mobile money is counted as cash',
    why: 'It has no account of its own, so the cash in the books is more than the cash in hand.',
    action: 'Choose the accounts',
    route: '/admin/cash/accounts',
  },
  SHIFTS_NOBODY_CAN_RECONCILE: {
    area: 'Money',
    title: 'Closed shifts are waiting, and nobody can reconcile them',
    why: 'A cashier may not reconcile their own shift, and nobody else who may has signed in for two weeks. '
      + 'Give another person that right, or allow cashiers to reconcile their own.',
    action: 'Open Sales Settings',
    route: '/admin/sales-settings',
  },
  NO_EXPENSE: {
    area: 'Money',
    title: 'No expense recorded for a month',
    why: 'Rent, wages and electricity are not in the books, so profit looks higher than it is.',
    action: 'Record an expense',
    route: '/admin/cash/expenses/record',
  },
  RECEIPTS_UNBILLED: {
    area: 'Money',
    title: 'Goods were received more than two weeks ago with no supplier bill',
    why: 'What you owe for them is not shown. Open each receipt and say whether it was paid.',
    action: 'Open Goods Receipts',
    route: '/admin/goods-receipts',
  },
  SOLD_NOT_STOCKED: {
    area: 'Products and stock',
    title: 'Goods sold often are not kept in stock and have no recipe',
    why: 'Their cost is unknown, so neither is the profit on them.',
    action: 'Open Products',
    route: '/admin/products',
  },
  SERIAL_IN_NAME: {
    area: 'Products and stock',
    title: 'An IMEI or serial number is typed in the product name',
    why: 'Every unit becomes a product of its own, and warranty and returns cannot find it. Keep one product per model '
      + 'and turn on serial number tracking in the full product form.',
    action: 'Open Products',
    route: '/admin/products',
  },
  OPENING_STOCK_CORRECTED: {
    area: 'Products and stock',
    title: 'Opening stock was corrected heavily in the first two weeks',
    why: 'The first count may not have been right. Count again, so that stock and profit can be trusted.',
    action: 'Open Stock Counts',
    route: '/admin/stock-counts',
  },
  NO_SELLING_PRICE: {
    area: 'Products and stock',
    title: 'Products with no selling price',
    why: 'They cannot be sold until they have one. If they are not for sale, switch that off on the product.',
    action: 'Open Products',
    route: '/admin/products',
  },
  NEVER_SIGNED_IN: {
    area: 'People and plan',
    title: 'Accounts that have never been used',
    why: 'Either people share a sign-in, or the account is not needed. An unused account is a risk.',
    action: 'Open Users',
    route: '/admin/users',
  },
  ONE_ACCOUNT_DOES_ALL: {
    area: 'People and plan',
    title: 'One account does every job',
    why: 'All sales, deliveries and shifts of the last month are in one name, so nobody can tell who did what.',
    action: 'Open Users',
    route: '/admin/users',
  },
  PLAN_LIMIT: {
    area: 'People and plan',
    title: 'Close to the limit of your plan',
    why: 'You cannot add more once it is reached.',
    action: 'Open My subscription',
    route: '/admin/my-subscription',
  },
};
