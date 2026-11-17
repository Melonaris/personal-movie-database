/** Mirrors the backend's GET /api/fields (FieldDto). */

export type FieldType =
  | 'TEXT'
  | 'LONG_TEXT'
  | 'NUMBER'
  | 'DATE'
  | 'DURATION'
  | 'ENUM'
  | 'BOOLEAN'
  | 'MULTI'
  | 'COMPUTED';

export type AppliesTo = 'MOVIE' | 'SERIES' | 'ALL';

export type EntryType = 'MOVIE' | 'SERIES';

export type Operator =
  | 'EQ'
  | 'NEQ'
  | 'LT'
  | 'LTE'
  | 'GT'
  | 'GTE'
  | 'BETWEEN'
  | 'CONTAINS'
  | 'IN'
  | 'HAS_VALUE'
  | 'IS_UNKNOWN'
  | 'IS_MISSING';

export type Widget =
  | 'text'
  | 'textarea'
  | 'number'
  | 'date'
  | 'duration'
  | 'select'
  | 'boolean'
  | 'chips'
  | 'readonly';

export interface FieldOption {
  value: string;
  label: string;
}

export interface FieldDef {
  key: string;
  label: string;
  /** Declared type; COMPUTED for read-only computed fields. */
  type: FieldType;
  /** Type of the values: operators, widgets and formatting follow it. */
  valueType: FieldType;
  appliesTo: AppliesTo;
  readOnly: boolean;
  /** Always has a value: no "unknown" checkbox, can't be cleared. */
  required: boolean;
  /** An empty value creates a task, and the create form asks for it. */
  needsInput: boolean;
  supportsUnknown: boolean;
  searchable: boolean;
  min?: number;
  max?: number;
  options: FieldOption[];
  operators: Operator[];
  widget: Widget;
  /** How an UNKNOWN value is shown, e.g. "unknown" or "–". */
  unknownDisplay: string;
}

export type FieldState = 'KNOWN' | 'UNKNOWN' | 'MISSING';

/**
 * One field's value, for reads and writes alike: {state:'KNOWN', value}, {state:'UNKNOWN'} or {state:'MISSING'}.
 * Writing MISSING clears the field.
 */
export type FieldValue =
  | { state: 'KNOWN'; value: unknown }
  | { state: 'UNKNOWN' }
  | { state: 'MISSING' };

export const UNKNOWN: FieldValue = { state: 'UNKNOWN' };
export const MISSING: FieldValue = { state: 'MISSING' };

export function known(value: unknown): FieldValue {
  return { state: 'KNOWN', value };
}

export function appliesTo(field: FieldDef, type: EntryType): boolean {
  return field.appliesTo === 'ALL' || field.appliesTo === type;
}
