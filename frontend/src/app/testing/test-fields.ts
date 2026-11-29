import { FieldDef, Operator } from '../models/field.model';

const DATE_OPS: Operator[] = ['EQ', 'NEQ', 'LT', 'LTE', 'GT', 'GTE', 'BETWEEN'];
const STATE_OPS: Operator[] = ['HAS_VALUE', 'IS_UNKNOWN', 'IS_MISSING'];

/** Field definitions shaped like GET /api/fields returns them, for tests. */
function def(partial: Partial<FieldDef> & Pick<FieldDef, 'key' | 'label' | 'type' | 'widget'>): FieldDef {
  return {
    valueType: partial.type,
    appliesTo: 'ALL',
    readOnly: false,
    required: false,
    needsInput: true,
    supportsUnknown: true,
    searchable: true,
    options: [],
    operators: ['EQ', 'HAS_VALUE', 'IS_UNKNOWN', 'IS_MISSING'],
    sortable: false,
    unknownDisplay: 'unknown',
    ...partial,
  };
}

export const TITLE = def({
  key: 'title',
  label: 'Title',
  type: 'TEXT',
  widget: 'text',
  required: true,
  supportsUnknown: false,
  operators: ['EQ', 'NEQ', 'CONTAINS', 'IN'],
  sortable: true,
});
export const ORIGINAL_TITLE = def({ key: 'originalTitle', label: 'Original title', type: 'TEXT', widget: 'text' });
export const DESCRIPTION = def({
  key: 'description',
  label: 'Description',
  type: 'LONG_TEXT',
  widget: 'textarea',
  operators: ['CONTAINS', ...STATE_OPS],
});
export const RELEASE_DATE = def({
  key: 'releaseDate',
  label: 'Release date',
  type: 'DATE',
  widget: 'date',
  unknownDisplay: '–',
  operators: [...DATE_OPS, ...STATE_OPS],
  sortable: true,
});
export const RUNTIME = def({
  key: 'runtimeMinutes',
  label: 'Runtime',
  type: 'DURATION',
  widget: 'duration',
  appliesTo: 'MOVIE',
  min: 1,
  unknownDisplay: '–',
  operators: [...DATE_OPS, ...STATE_OPS],
  sortable: true,
});
/** A hypothetical NUMBER field with a minimum and a maximum (like FAVORITE, not a real field); not in ALL_FIELDS. */
export const COPIES = def({
  key: 'copies',
  label: 'Copies',
  type: 'NUMBER',
  widget: 'number',
  min: 1,
  max: 10,
  unknownDisplay: '–',
  operators: [...DATE_OPS, 'IN', ...STATE_OPS],
  sortable: true,
});
export const STATUS = def({
  key: 'status',
  label: 'Status',
  type: 'ENUM',
  widget: 'select',
  options: [
    { value: 'WANT_TO_WATCH', label: 'Want to watch' },
    { value: 'WATCHED', label: 'Watched' },
  ],
  operators: ['EQ', 'NEQ', 'IN', ...STATE_OPS],
  sortable: true,
});
export const SERIES_STATUS = def({
  key: 'seriesStatus',
  label: 'Airing status',
  type: 'ENUM',
  widget: 'select',
  appliesTo: 'SERIES',
  options: [
    { value: 'RETURNING', label: 'Returning' },
    { value: 'ENDED', label: 'Ended' },
  ],
});
export const FAVORITE = def({ key: 'favorite', label: 'Favorite', type: 'BOOLEAN', widget: 'boolean' });
export const POSTER = def({
  key: 'posterPath',
  label: 'Poster',
  type: 'TEXT',
  widget: 'text',
  needsInput: false,
  searchable: false,
  operators: [],
});
export const TAGS = def({
  key: 'tag',
  label: 'Tags',
  type: 'MULTI',
  widget: 'chips',
  needsInput: false,
  supportsUnknown: false,
  operators: ['EQ', 'NEQ', 'IN', 'HAS_VALUE', 'IS_MISSING'],
});
/** The composer (step 15): a REFERENCE field, one name with suggestions; not in ALL_FIELDS (specs add it). */
export const COMPOSER = def({
  key: 'composer',
  label: 'Composer',
  type: 'REFERENCE',
  widget: 'reference',
  needsInput: false,
  supportsUnknown: false,
  sortable: true,
  operators: ['EQ', 'NEQ', 'IN', 'HAS_VALUE', 'IS_MISSING'],
});
/** A movie's directors (step 20): a REFERENCE_LIST field, names in order; not in ALL_FIELDS (specs add it). */
export const DIRECTOR = def({
  key: 'director',
  label: 'Director',
  type: 'REFERENCE_LIST',
  widget: 'reference-list',
  appliesTo: 'MOVIE',
  needsInput: false,
  supportsUnknown: false,
  operators: ['IN', 'HAS_VALUE', 'IS_MISSING'],
});
/** Studios (step 21): a label field like the genres; not in ALL_FIELDS (specs add it). */
export const STUDIO = def({
  key: 'studio',
  label: 'Studio',
  type: 'MULTI',
  widget: 'chips',
  needsInput: false,
  supportsUnknown: false,
  operators: ['EQ', 'NEQ', 'IN', 'HAS_VALUE', 'IS_MISSING'],
});
/** A series' networks (step 21), like {@link STUDIO}. */
export const NETWORK = def({
  key: 'network',
  label: 'Network',
  type: 'MULTI',
  widget: 'chips',
  appliesTo: 'SERIES',
  needsInput: false,
  supportsUnknown: false,
  operators: ['EQ', 'NEQ', 'IN', 'HAS_VALUE', 'IS_MISSING'],
});
/** A series' creators (step 20), like {@link DIRECTOR}. */
export const CREATOR = def({
  key: 'creator',
  label: 'Creator',
  type: 'REFERENCE_LIST',
  widget: 'reference-list',
  appliesTo: 'SERIES',
  needsInput: false,
  supportsUnknown: false,
  operators: ['IN', 'HAS_VALUE', 'IS_MISSING'],
});
/** The trailer (step 16): a stored trailer key (YouTube or Dailymotion), entered as a link; not in ALL_FIELDS (specs add it). */
export const TRAILER = def({
  key: 'trailer',
  label: 'Trailer',
  type: 'TRAILER',
  widget: 'trailer',
  needsInput: false,
  searchable: false,
  operators: [],
});
/** The search-only "actor is ..." field (step 13, decision D2). */
export const ACTOR = def({
  key: 'actor',
  label: 'Actor',
  type: 'MULTI',
  widget: 'chips',
  readOnly: true,
  needsInput: false,
  supportsUnknown: false,
  operators: ['EQ', 'NEQ', 'IN'],
});
export const LAST_WATCHED = def({
  key: 'lastWatched',
  label: 'Last watched',
  type: 'COMPUTED',
  valueType: 'DATE',
  widget: 'readonly',
  appliesTo: 'MOVIE',
  readOnly: true,
  needsInput: false,
  supportsUnknown: false,
  unknownDisplay: '–',
  operators: [...DATE_OPS, 'HAS_VALUE'],
});

export const ALL_FIELDS: FieldDef[] = [
  TITLE,
  ORIGINAL_TITLE,
  DESCRIPTION,
  RELEASE_DATE,
  RUNTIME,
  STATUS,
  SERIES_STATUS,
  POSTER,
  TAGS,
  LAST_WATCHED,
];
