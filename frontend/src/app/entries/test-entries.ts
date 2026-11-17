import { FieldDef, known, MISSING, UNKNOWN } from '../fields/field.model';
import { ALL_FIELDS } from '../fields/test-fields';
import { Entry, Page } from './entry.model';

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
  widget: 'boolean',
  unknownDisplay: 'unknown',
};

export const NORMAL_FIELDS: FieldDef[] = ALL_FIELDS;
export const FULL_FIELDS: FieldDef[] = [...ALL_FIELDS, HIDDEN_FIELD];

/** A normal-mode entry: no `hidden` property anywhere. */
export function normalEntry(id: string, title: string): Entry {
  return {
    id,
    type: 'MOVIE',
    title,
    fields: {
      title: known(title),
      originalTitle: UNKNOWN,
      releaseDate: known('1995-12-15'),
      description: MISSING,
      runtimeMinutes: known(170),
      status: known('WATCHED'),
      posterPath: MISSING,
      tag: known(['crime']),
      lastWatched: MISSING,
    },
    tags: [{ id: 't1', name: 'crime' }],
    genres: [],
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
  };
}

/** A full-mode entry: `hidden` on the entry and its labels. */
export function fullEntry(id: string, title: string, hidden: boolean): Entry {
  const e = normalEntry(id, title);
  return {
    ...e,
    hidden,
    fields: { ...e.fields, hidden: known(hidden), tag: known(['crime', 'secret']) },
    tags: [
      { id: 't1', name: 'crime', hidden: false },
      { id: 't2', name: 'secret', hidden: true },
    ],
  };
}

export function page(items: Entry[]): Page<Entry> {
  return { items, total: items.length, page: 0, size: 50 };
}
