import { NotificationDto } from './models/notifications.model';

/**
 * Web route for the document a notification is about, or null when there is nothing to open.
 *
 * The server's `linkRoute` is a template of the backend catalogue (e.g. `/stock/on-hand/{uid}`) and
 * does not match the web app's routes, so the link is derived from the source aggregate type the
 * notification was raised for. Types with no detail screen link to their list; unknown types get no
 * link rather than a broken one.
 */
export function notificationLink(n: Pick<NotificationDto, 'sourceAggregateType' | 'sourceUid'>): string[] | null {
  const uid = n.sourceUid?.trim();
  switch (n.sourceAggregateType) {
    case 'DELIVERY':
      return uid ? ['/admin/deliveries/uid', uid] : null;
    case 'GOODS_RECEIPT':
      return uid ? ['/admin/goods-receipts/uid', uid] : null;
    case 'AR_RECEIPT':
      return uid ? ['/admin/ar/receipts/uid', uid] : null;
    case 'APPROVAL_REQUEST':
      return uid ? ['/admin/approvals/requests/uid', uid] : null;
    case 'POS_SESSION':
      return uid ? ['/admin/pos/sessions/uid', uid] : ['/admin/pos/sessions'];
    case 'AR_INVOICE':
      return ['/admin/ar/invoices']; // no invoice detail screen — the open-items list
    case 'STOCK_ON_HAND':
      return ['/admin/stock'];
    default:
      return null;
  }
}
