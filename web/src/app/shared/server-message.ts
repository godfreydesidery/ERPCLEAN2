/** Prefers the server's user-safe sentence (it names the remedy); otherwise the given fallback. */
export function serverMessage(err: unknown, fallback: string): string {
  const errors = (err as { error?: { errors?: unknown } } | null)?.error?.errors;
  if (Array.isArray(errors) && typeof errors[0] === 'string' && errors[0]) return errors[0];
  return fallback;
}
