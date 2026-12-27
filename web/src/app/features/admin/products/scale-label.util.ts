export type ScaleValueKind = 'WEIGHT' | 'PRICE';

/** Where things are on a scale label. Starts are 0-based, as the API stores them. */
export interface ScaleLayout {
  prefix: string;
  itemCodeStart: number;
  itemCodeLength: number;
  valueStart: number;
  valueLength: number;
  valueDecimals: number;
}

/** The usual 13-digit label: 2 first digits, 5 item code, 5 weight or price, 1 check digit. */
export function usualLayout(kind: ScaleValueKind): ScaleLayout {
  return {
    prefix: kind === 'WEIGHT' ? '21' : '22',
    itemCodeStart: 2,
    itemCodeLength: 5,
    valueStart: 7,
    valueLength: 5,
    valueDecimals: usualDecimals(kind),
  };
}

/** Weight is in grams, so three decimals of a kilogram; prices are in whole shillings. */
export function usualDecimals(kind: ScaleValueKind): number {
  return kind === 'WEIGHT' ? 3 : 0;
}

export type LabelReading =
  | { ok: true; itemCode: string; value: string }
  | { ok: false; reason: string };

/**
 * Reads a label with the same steps as the server's BarcodeSymbologyRuleServiceImpl.decode():
 * first digits, then length, then a whole number moved by the decimal places.
 */
export function readScaleLabel(layout: ScaleLayout, label: string): LabelReading {
  if (!label.startsWith(layout.prefix)) {
    return { ok: false, reason: `This label does not start with ${layout.prefix}.` };
  }
  const itemEnd = layout.itemCodeStart + layout.itemCodeLength;
  const valueEnd = layout.valueStart + layout.valueLength;
  if (itemEnd > label.length || valueEnd > label.length) {
    return {
      ok: false,
      reason: `This label is too short: it has ${label.length} digits and ${Math.max(itemEnd, valueEnd)} are needed.`,
    };
  }
  const raw = label.slice(layout.valueStart, valueEnd);
  if (!/^[+-]?\d+$/.test(raw)) {
    return { ok: false, reason: `"${raw}" is where the weight or price should be, but it is not a number.` };
  }
  return { ok: true, itemCode: label.slice(layout.itemCodeStart, itemEnd), value: moveDecimals(raw, layout.valueDecimals) };
}

/** 01500 with 3 decimals is 1.500. Done on the text, so no digit is ever rounded. */
function moveDecimals(raw: string, decimals: number): string {
  const sign = raw.startsWith('-') ? '-' : '';
  const digits = raw.replace(/^[+-]/, '').replace(/^0+(?=\d)/, '');
  if (decimals === 0) return sign + digits;
  const padded = digits.padStart(decimals + 1, '0');
  return `${sign}${padded.slice(0, -decimals)}.${padded.slice(-decimals)}`;
}

const MAX_LABEL = 64;
const MAX_VALUE = 18;

/** What is wrong with a layout on a label of this many digits, in plain words; '' when it can be used. */
export function layoutProblem(l: ScaleLayout, labelLength: number, kind: ScaleValueKind): string {
  const value = kind === 'WEIGHT' ? 'weight' : 'price';
  if (!/^\d{1,8}$/.test(l.prefix)) return 'Enter the first digits of the label: 1 to 8 digits.';
  if (!whole(labelLength, 1) || labelLength > MAX_LABEL) return `Enter how many digits the label has, up to ${MAX_LABEL}.`;
  if (!whole(l.itemCodeStart, 0) || !whole(l.itemCodeLength, 1)) {
    return 'Enter where the item code starts and how many digits it has.';
  }
  if (!whole(l.valueStart, 0) || !whole(l.valueLength, 1)) {
    return `Enter where the ${value} starts and how many digits it has.`;
  }
  const itemEnd = l.itemCodeStart + l.itemCodeLength;
  const valueEnd = l.valueStart + l.valueLength;
  if (itemEnd > labelLength) return `The item code ends at digit ${itemEnd}, but the label has only ${labelLength} digits.`;
  if (valueEnd > labelLength) return `The ${value} ends at digit ${valueEnd}, but the label has only ${labelLength} digits.`;
  if (l.itemCodeStart < valueEnd && l.valueStart < itemEnd) {
    return `The item code (${digits(l.itemCodeStart, l.itemCodeLength)}) and the ${value} (${digits(l.valueStart, l.valueLength)}) use the same digits. Give each its own.`;
  }
  if (l.valueStart < l.prefix.length) return `The ${value} starts inside the first digits (${l.prefix}). Start it after them.`;
  if (l.valueLength > MAX_VALUE) return `The ${value} can have at most ${MAX_VALUE} digits.`;
  if (!whole(l.valueDecimals, 0)) return 'Enter the decimal places: 0 or more.';
  if (l.valueDecimals > l.valueLength) return `The ${value} has ${l.valueLength} digits, so it cannot have ${l.valueDecimals} decimal places.`;
  return '';
}

/** "digits 3 to 7", counting from 1. */
export function digits(start: number, length: number): string {
  return length === 1 ? `digit ${start + 1}` : `digits ${start + 1} to ${start + length}`;
}

function whole(n: number, min: number): boolean {
  return Number.isInteger(n) && n >= min;
}
