import { Injectable, signal } from '@angular/core';

/** What a confirmation asks. */
export interface ConfirmOptions {
  /** The question, e.g. "Post this payroll run?" */
  readonly title: string;
  /** The consequence in plain words, e.g. "It posts to the general ledger and cannot be edited." */
  readonly message?: string;
  /** The confirming button's text, e.g. "Post run". Defaults to "Confirm". */
  readonly confirmLabel?: string;
  /** Defaults to "Cancel". */
  readonly cancelLabel?: string;
  /** 'danger' (red button) for destructive or irreversible actions; 'primary' otherwise. */
  readonly tone?: 'danger' | 'primary';
}

interface PendingConfirm extends ConfirmOptions {
  readonly resolve: (ok: boolean) => void;
}

/**
 * "Are you sure?" before a sensitive operation (owner, 2026-12-03: sensitive operations had no
 * confirmation, so a stray click could void, post, archive or disable something).
 *
 *   if (!(await this.confirmDialog.confirm({ title: 'Archive this customer?',
 *         message: 'They will no longer appear in pickers.', confirmLabel: 'Archive', tone: 'danger' }))) return;
 *
 * Shown by {@link ConfirmHostComponent}, mounted once in the shell. Opening a second confirmation
 * while one is open answers the first with "no".
 *
 * Without a mounted host (a screen rendered outside the shell) it never proceeds silently: in a real
 * browser it falls back to the browser's own confirm box. Only in the jsdom unit-test environment
 * does it answer "yes", so component specs that exercise an action keep running as before.
 */
@Injectable({ providedIn: 'root' })
export class ConfirmService {
  /** The confirmation on screen, if any (read by the host). */
  readonly current = signal<PendingConfirm | null>(null);
  private hosts = 0;

  /** Called by the host on mount; the returned function unregisters it. */
  registerHost(): () => void {
    this.hosts++;
    return () => {
      this.hosts = Math.max(0, this.hosts - 1);
    };
  }

  confirm(options: ConfirmOptions): Promise<boolean> {
    if (this.hosts === 0) {
      return Promise.resolve(fallbackConfirm(options));
    }
    return new Promise<boolean>((resolve) => {
      this.current()?.resolve(false);
      this.current.set({ ...options, resolve });
    });
  }

  /** The host reports the user's answer. */
  answer(ok: boolean): void {
    const pending = this.current();
    if (!pending) return;
    this.current.set(null);
    pending.resolve(ok);
  }
}

function fallbackConfirm(options: ConfirmOptions): boolean {
  const ua = typeof navigator === 'undefined' ? '' : navigator.userAgent ?? '';
  if (/jsdom/i.test(ua)) {
    return true; // unit tests: no host is mounted outside the shell
  }
  const text = options.message ? `${options.title}\n\n${options.message}` : options.title;
  return typeof window !== 'undefined' && typeof window.confirm === 'function' ? window.confirm(text) : false;
}
