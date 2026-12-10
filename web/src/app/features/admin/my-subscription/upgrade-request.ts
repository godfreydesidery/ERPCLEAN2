/** Fixed text shown in place of the Request upgrade button once a request is open. */
export const UPGRADE_SENT_MESSAGE = 'Your request has been sent; your provider will contact you.';

/** The text of a failed request: the server's user-safe string, else a fallback. */
export function upgradeErrorMessage(err: unknown): string {
  const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
  return errors?.length ? errors.join(' ') : 'Could not send the request. Please try again.';
}
