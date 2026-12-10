import { DatePipe } from '@angular/common';
import {
  SubscriptionSummary,
  daysBetween,
  formatMoney,
  localToday,
} from '../../features/admin/platform/subscription.model';

/** How close to a due date the info banner starts (ADR-0069 D-6: "from 7 days out"). */
export const BANNER_LEAD_DAYS = 7;

export interface SubscriptionBanner {
  severity: 'info' | 'warning' | 'error';
  message: string;
}

/** 'yyyy-MM-dd' to a readable date, e.g. "14 Nov 2026". Date-only strings parse as local dates. */
function readable(iso: string): string {
  return new DatePipe('en-US').transform(iso, 'd MMM y') ?? iso;
}

/** " Invoice SUB-000012 (TZS 82,600.00) is open." or '' when none is open. */
function invoiceSentence(sub: SubscriptionSummary): string {
  if (!sub.openInvoiceNo) return '';
  const total =
    sub.openInvoiceTotal !== null && sub.openInvoiceTotal !== undefined && sub.openInvoiceCurrency
      ? ` (${formatMoney(sub.openInvoiceCurrency, sub.openInvoiceTotal)})`
      : '';
  return ` Invoice ${sub.openInvoiceNo}${total} is open.`;
}

/**
 * The banner a tenant user sees for their subscription, or null when there is nothing to say
 * (unrestricted, or still far from the due date). `today` is the browser's local date.
 * The wording is the owner's (ADR-0069).
 */
export function subscriptionBanner(
  sub: SubscriptionSummary | null,
  today: string = localToday(),
): SubscriptionBanner | null {
  const b = baseBanner(sub, today);
  return b && sub ? { ...b, message: b.message + invoiceSentence(sub) } : b;
}

function baseBanner(sub: SubscriptionSummary | null, today: string): SubscriptionBanner | null {
  if (!sub) return null;
  switch (sub.stage) {
    case 'TRIAL':
      return sub.dueDate && daysBetween(today, sub.dueDate) <= BANNER_LEAD_DAYS
        ? { severity: 'info', message: `Trial ends on ${readable(sub.dueDate)}.` }
        : null;
    case 'ACTIVE':
      return sub.dueDate && daysBetween(today, sub.dueDate) <= BANNER_LEAD_DAYS
        ? { severity: 'info', message: `Subscription due on ${readable(sub.dueDate)}.` }
        : null;
    case 'GRACE':
      return {
        severity: 'warning',
        message: sub.readOnlyFrom
          ? `Payment overdue. The system becomes read-only on ${readable(sub.readOnlyFrom)}.`
          : 'Payment overdue. The system will become read-only soon.',
      };
    case 'READ_ONLY':
      return {
        severity: 'error',
        message:
          'Your subscription is overdue, so the system is read-only. ' +
          (sub.suspendedFrom ? `It will be suspended on ${readable(sub.suspendedFrom)}. ` : '') +
          'Payment restores full access.',
      };
    case 'SUSPENDED':
      return {
        severity: 'error',
        message:
          'Your subscription has lapsed and access is suspended. You can read and export; ' +
          'ask your provider to restore it.',
      };
    default:
      return null;
  }
}
