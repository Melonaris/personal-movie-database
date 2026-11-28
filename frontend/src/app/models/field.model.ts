/** Mirrors the backend's GET /api/fields (FieldResponse). Types only; helpers are in utils/field-values.ts. */

export type FieldType =
  | 'TEXT'
  | 'LONG_TEXT'
  | 'NUMBER'
  | 'DATE'
  | 'DURATION'
  | 'ENUM'
  | 'BOOLEAN'
  | 'MULTI'
  /** One row of another table named by its name (step 15: the composer). */
  | 'REFERENCE'
  /** An ordered list of rows of another table, each named by its name (step 20: directors, creators). */
  | 'REFERENCE_LIST'
  /** A trailer key (step 16, YouTube or Dailymotion): written as a YouTube or Dailymotion link, stored as the key. */
  | 'TRAILER'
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
  | 'reference'
  | 'reference-list'
  | 'trailer'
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
  /** Whether a search can sort by it. */
  sortable: boolean;
  widget: Widget;
  /** How an UNKNOWN value is shown, e.g. "unknown" or "–". */
  unknownDisplay: string;
}

export type FieldState = 'KNOWN' | 'UNKNOWN' | 'MISSING';

/**
 * One field's value in the form: {state:'KNOWN', value}, {state:'UNKNOWN'} or {state:'MISSING'}. The API itself has
 * typed properties plus `fieldStates`; utils/field-values.ts converts between the two.
 */
export type FieldValue =
  | { state: 'KNOWN'; value: unknown }
  | { state: 'UNKNOWN' }
  | { state: 'MISSING' };
