/**
 * Bulk / mass data operations — generic Excel import wizard.
 * Mirrors the backend `com.erp.modules.bulk` DTOs (Template download → validate → commit).
 */

/** One importable master-data entity type, scoped to what the current user may import. */
export interface EntityDescriptor {
  readonly key: string;
  readonly label: string;
  readonly permissionCode: string;
  /** All-or-nothing per file (G-52 go-live imports): a commit with any error saves nothing. */
  readonly atomic?: boolean;
  /** Upload-level settings asked for above the file (e.g. a go-live date). */
  readonly options?: readonly ImportOption[];
  /** A short note on what this import books and in what order. */
  readonly guidance?: string | null;
}

export type ImportOptionType = 'DATE' | 'TEXT' | 'BOOLEAN' | 'CHOICE';

/** A setting for the whole upload, sent as a form field named `key` beside the file. */
export interface ImportOption {
  readonly key: string;
  readonly label: string;
  readonly type: ImportOptionType;
  readonly required: boolean;
  readonly help: string | null;
  readonly choices: readonly string[] | null;
}

/** SKIP is a deliberate no-op (e.g. a blank price row means "leave unchanged") — not an error. */
export type RowAction = 'CREATE' | 'UPDATE' | 'SKIP' | 'ERROR';

/** `rowNumber` 0 = a problem with the file as a whole, not one row. */
export interface RowOutcome {
  readonly rowNumber: number;
  readonly action: RowAction;
  readonly reference: string | null;
  readonly message: string | null;
}

export type ImportMode = 'VALIDATE' | 'COMMIT';

export interface ImportReport {
  readonly entityKey: string;
  readonly mode: ImportMode;
  readonly total: number;
  readonly created: number;
  readonly updated: number;
  readonly skipped: number;
  readonly errors: number;
  readonly rows: readonly RowOutcome[];
  /** File-level notes (e.g. how the GL ties to the open items). */
  readonly notes?: readonly string[];
  /** True when the file was handled all-or-nothing. */
  readonly atomic?: boolean;
}
