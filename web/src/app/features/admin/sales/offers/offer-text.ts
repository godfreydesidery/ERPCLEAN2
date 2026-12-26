import { formatDate } from '../../../../shared/date.util';
import { OfferEffect, OfferSegment, PromotionDto } from './offer.model';

/** The types a shop user chooses from. "Spend" is a percent off with a minimum spend. */
export type OfferKind = 'PERCENT' | 'AMOUNT' | 'PRICE' | 'BUY_GET' | 'N_FOR' | 'SPEND';

export const OFFER_KINDS: readonly { kind: OfferKind; label: string; hint: string }[] = [
  { kind: 'PERCENT', label: 'Percent off', hint: 'For example 10% off.' },
  { kind: 'AMOUNT', label: 'Money off each', hint: 'For example 200 off each one.' },
  { kind: 'PRICE', label: 'Special price', hint: 'For example 900 each.' },
  { kind: 'BUY_GET', label: 'Buy some, get some free or cheaper', hint: 'For example buy 2 get 1 free.' },
  { kind: 'N_FOR', label: 'Several for one price', hint: 'For example 3 for 2,500, mixed or the same.' },
  { kind: 'SPEND', label: 'Spend an amount, get percent off', hint: 'For example spend 50,000, get 5% off.' },
];

export const DAY_NAMES = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'] as const;
export const EVERY_DAY = 127;

export const SEGMENT_LABELS: Record<OfferSegment, string> = {
  RETAIL: 'retail customers',
  WHOLESALE: 'wholesale customers',
  GOVERNMENT: 'government customers',
  OTHER: 'other customers',
};

export function kindOf(effect: OfferEffect, minThreshold: number | null | undefined): OfferKind {
  switch (effect) {
    case 'PERCENT_DISCOUNT':
      return minThreshold ? 'SPEND' : 'PERCENT';
    case 'AMOUNT_DISCOUNT':
      return 'AMOUNT';
    case 'OVERRIDE_PRICE':
      return 'PRICE';
    case 'BUY_X_GET_Y':
      return 'BUY_GET';
    case 'N_FOR_PRICE':
      return 'N_FOR';
  }
}

export function effectOf(kind: OfferKind): OfferEffect {
  switch (kind) {
    case 'PERCENT':
    case 'SPEND':
      return 'PERCENT_DISCOUNT';
    case 'AMOUNT':
      return 'AMOUNT_DISCOUNT';
    case 'PRICE':
      return 'OVERRIDE_PRICE';
    case 'BUY_GET':
      return 'BUY_X_GET_Y';
    case 'N_FOR':
      return 'N_FOR_PRICE';
  }
}

export interface OfferWords {
  kind: OfferKind;
  /** Percent, money per unit, or the price of `buyQty` units, by kind. */
  value: number | null;
  buyQty: number | null;
  getQty: number | null;
  minSpend: number | null;
  /** "Sugar 1kg", "Sugar and Rice", "everything in Drinks", "every item". */
  what: string;
  unitName?: string | null;
  runDays: number;
  startTime: string | null;
  endTime: string | null;
  from: string;
  to: string;
  branch?: string | null;
  who?: string | null;
}

const num = (v: number | null): string => (v === null || Number.isNaN(v) ? '…' : v.toLocaleString('en-US'));

export function daysText(runDays: number): string {
  if (runDays === EVERY_DAY) return 'every day';
  const days = DAY_NAMES.filter((_, i) => runDays & (1 << i));
  return days.length === 0 ? 'on no day' : `every ${listText(days)}`;
}

/** "A", "A and B", "A, B and C"; long lists are cut short. */
export function listText(items: readonly string[], max = 7): string {
  if (items.length > max) return `${items.slice(0, max).join(', ')} and ${items.length - max} more`;
  return items.length < 2 ? items.join('') : `${items.slice(0, -1).join(', ')} and ${items[items.length - 1]}`;
}

const hhmm = (t: string): string => t.slice(0, 5);

/** The offer read back in one plain sentence. Unfilled numbers show as "…". */
export function offerSentence(o: OfferWords): string {
  const unit = o.unitName ? ` ${o.unitName}` : '';
  let what: string;
  switch (o.kind) {
    case 'PERCENT':
      what = `${num(o.value)}% off ${o.what}${o.unitName ? `, by the ${o.unitName}` : ''}`;
      break;
    case 'AMOUNT':
      what = `${num(o.value)} off each${unit} of ${o.what}`;
      break;
    case 'PRICE':
      what = `${o.what} at ${num(o.value)} each${unit ? ` ${o.unitName}` : ''}`;
      break;
    case 'BUY_GET': {
      const reward = o.value === 100 ? 'free' : `at ${num(o.value)}% off`;
      what = `Buy ${num(o.buyQty)}${unit} get ${num(o.getQty)} ${reward} on ${o.what}`;
      break;
    }
    case 'N_FOR':
      what = `Any ${num(o.buyQty)}${unit} of ${o.what} for ${num(o.value)}`;
      break;
    case 'SPEND':
      what = `Spend ${num(o.minSpend)} on ${o.what}, get ${num(o.value)}% off them`;
      break;
  }
  const hours =
    o.startTime && o.endTime
      ? ` ${hhmm(o.startTime)} to ${hhmm(o.endTime)}${hhmm(o.endTime) < hhmm(o.startTime) ? ' the next morning' : ''}`
      : '';
  const dates = o.from && o.to ? `, from ${formatDate(o.from)} to ${formatDate(o.to)}` : '';
  const where = o.branch ? `, at ${o.branch}` : ', at all branches';
  const who = o.who ? `, for ${o.who}` : '';
  return `${what}, ${daysText(o.runDays)}${hours}${dates}${where}${who}.`;
}

/** What a saved offer applies to, from the fields the list carries. */
export function targetText(p: PromotionDto): string {
  switch (p.target) {
    case 'ALL':
      return 'every item';
    case 'CATEGORY':
      return `everything in ${p.targetCategory}`;
    default:
      return p.targetProducts?.length ? listText(p.targetProducts.map((x) => x.name), 3) : 'the chosen item';
  }
}

export function sentenceOf(p: PromotionDto, branch?: string | null, unitName?: string | null): string {
  return offerSentence({
    kind: kindOf(p.effect, p.minThreshold),
    value: p.effectValue,
    buyQty: p.buyQty,
    getQty: p.getQty,
    minSpend: p.minThreshold,
    what: targetText(p),
    unitName,
    runDays: p.runDays ?? EVERY_DAY,
    startTime: p.startTime,
    endTime: p.endTime,
    from: p.effectiveFrom,
    to: p.effectiveTo,
    branch: p.targetBranchUid || p.targetBranchId ? (branch ?? 'one branch') : null,
    who: p.targetCustomerUid || p.targetCustomerId ? 'one customer' : p.targetSegment ? SEGMENT_LABELS[p.targetSegment] : null,
  });
}
