import { EntryType, FieldValue } from '../fields/field.model';

/**
 * A tag or genre label. `hidden` is only ever present in full mode; normal-mode responses don't have the property.
 */
export interface Label {
  id: string;
  name: string;
  hidden?: boolean;
}

/**
 * An entry as the API returns it. The `hidden` property exists only in full-mode responses; the UI renders the
 * hidden icon and the hide toggle only when it is present, so normal mode never shows any of it.
 */
export interface Entry {
  id: string;
  type: EntryType;
  title: string;
  hidden?: boolean;
  fields: Record<string, FieldValue>;
  tags: Label[];
  genres: Label[];
  createdAt: string;
  updatedAt: string;
  deletedAt?: string;
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

/** Create / update body. `hidden` is only sent from full mode. */
export interface EntryWrite {
  fields: Record<string, FieldValue>;
  hidden?: boolean;
}

export type ListFilter = 'ALL' | 'WATCHLIST' | 'WATCHED' | 'STATUS_NEEDS_INPUT';
export type ListSort = 'TITLE' | 'CREATED' | 'UPDATED' | 'RELEASE_DATE';

export interface ListQuery {
  filter?: ListFilter;
  type?: EntryType | null;
  sort?: ListSort;
  page?: number;
  size?: number;
  /** Full mode only: true = only hidden entries. */
  hiddenOnly?: boolean;
}

/** Field errors from a 400 response: field key → message. */
export type FieldErrors = Record<string, string>;

/** Whether the object carries the full-mode-only `hidden` property. */
export function hasHiddenProperty(item: { hidden?: boolean } | null | undefined): boolean {
  return !!item && Object.prototype.hasOwnProperty.call(item, 'hidden');
}
