import { Entry, Page } from '../models/entry.model';
import { FieldDef } from '../models/field.model';
import { Label } from '../models/label.model';
import { ALL_FIELDS } from './test-fields';

/** The `hidden` field as only full-mode sessions get it from /api/fields. */
export const HIDDEN_FIELD: FieldDef = {
  key: 'hidden',
  label: 'Hidden',
  type: 'BOOLEAN',
  valueType: 'BOOLEAN',
  appliesTo: 'ALL',
  readOnly: false,
  required: true,
  needsInput: false,
  supportsUnknown: false,
  searchable: true,
  options: [],
  operators: ['EQ'],
  sortable: true,
  widget: 'boolean',
  unknownDisplay: 'unknown',
};

export const NORMAL_FIELDS: FieldDef[] = ALL_FIELDS;
export const FULL_FIELDS: FieldDef[] = [...ALL_FIELDS, HIDDEN_FIELD];

/** A normal-mode entry as the API returns it: no `hidden` property anywhere. */
export function normalEntry(id: string, title: string): Entry {
  return {
    id,
    type: 'MOVIE',
    title,
    status: 'WATCHED',
    releaseDate: '1995-12-15',
    runtimeMinutes: 170,
    tags: [{ id: 't1', name: 'crime' }],
    genres: [],
    studios: [],
    networks: [],
    fieldStates: {
      title: 'KNOWN',
      originalTitle: 'UNKNOWN',
      releaseDate: 'KNOWN',
      description: 'MISSING',
      runtimeMinutes: 'KNOWN',
      status: 'KNOWN',
      posterPath: 'MISSING',
      tag: 'KNOWN',
      lastWatched: 'MISSING',
    },
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
  };
}

/** What full-mode responses add to entries and labels (the shared models don't have it). */
interface Flagged {
  hidden: boolean;
}

/** A full-mode entry: `hidden` on the entry and its labels. */
export function fullEntry(id: string, title: string, hidden: boolean): Entry {
  const e = normalEntry(id, title);
  const tags: (Label & Flagged)[] = [
    { id: 't1', name: 'crime', hidden: false },
    { id: 't2', name: 'secret', hidden: true },
  ];
  const full: Entry & Flagged = { ...e, hidden, fieldStates: { ...e.fieldStates, hidden: 'KNOWN' }, tags };
  return full;
}

export function page(items: Entry[]): Page<Entry> {
  return { items, total: items.length, page: 0, size: 50 };
}
