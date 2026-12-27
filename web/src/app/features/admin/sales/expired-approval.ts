import { serverMessage } from '../reporting/report-filter-options.service';

export const EXPIRED_OVERRIDE_PERMISSION = 'SALES.EXPIRED.OVERRIDE';

export interface ExpiredPrompt {
  message: string;
  retry: (authoriserUid: string) => void;
}

/** ADR-0083: the server marks an expired batch refusal with the words "has expired". */
export function expiredRefusal(err: unknown): string | null {
  const message = serverMessage(err, '');
  return message.includes('has expired') ? message : null;
}

/** The lines the refusal names by product; every line when it names none. */
export function linesNamedIn<T extends { productCode: string; productName: string }>(
  message: string,
  lines: readonly T[],
): T[] {
  const named = lines.filter((l) => message.includes(l.productName) || message.includes(l.productCode));
  return named.length > 0 ? named : [...lines];
}
