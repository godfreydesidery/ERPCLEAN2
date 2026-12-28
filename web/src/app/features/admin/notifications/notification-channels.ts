import { enumLabel } from '../../../shared/enum-label.pipe';

/** The ways a notification can be sent, in the words the screens use. */
export const CHANNELS: ReadonlyArray<{ code: string; label: string }> = [
  { code: 'IN_APP', label: 'In the app' },
  { code: 'EMAIL', label: 'Email' },
  { code: 'SMS', label: 'SMS' },
  { code: 'WHATSAPP', label: 'WhatsApp' },
  { code: 'PUSH', label: 'Phone notification' },
];

/** `IN_APP, EMAIL` as sent by the server, to its codes. */
export function channelCodes(csv: string | null | undefined): string[] {
  return (csv ?? '').split(',').map((c) => c.trim()).filter((c) => c.length > 0);
}

/** `IN_APP,EMAIL` to "In the app, Email". */
export function channelText(csv: string | null | undefined): string {
  return channelCodes(csv)
    .map((c) => CHANNELS.find((k) => k.code === c)?.label ?? enumLabel(c))
    .join(', ');
}
