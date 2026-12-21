/**
 * Puts real timers back at the end of every spec file.
 *
 * <p>The Angular Vitest runner sets {@code isolate: false}, so a worker reuses one environment for
 * many spec files, and between files Vitest restores mocks but not timers. About twenty specs call
 * {@code vi.useFakeTimers()} at the top of the file and never undo it. Whatever file ran next in
 * the same worker then had fake timers, and any real wait in it (for example
 * {@code await new Promise((r) => setTimeout(r))}) hung until the test timed out. Which files
 * share a worker changes from run to run, so this showed up as a random CI failure.
 *
 * <p>Setup files run once per spec file even with isolation off, so this afterAll closes every
 * file. It is file-level, not afterEach, so a spec that turns fake timers on once at the top keeps
 * them for all of its own tests.
 */
import { afterAll, vi } from 'vitest';

afterAll(() => {
  vi.useRealTimers();
});
