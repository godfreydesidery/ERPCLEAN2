/**
 * A new `Idempotency-Key`: one per entry the user makes, sent unchanged on every retry of that entry
 * so the server records it once.
 */
export function newIdempotencyKey(prefix: string): string {
  return (
    globalThis.crypto?.randomUUID?.() ??
    `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 11)}`
  );
}
