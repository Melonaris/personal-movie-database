import { FieldDef } from '../models/field.model';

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
});
export const ORIGINAL_TITLE = def({ key: 'originalTitle', label: 'Original title', type: 'TEXT', widget: 'text' });
export const DESCRIPTION = def({ key: 'description', label: 'Description', type: 'LONG_TEXT', widget: 'textarea' });
export const RELEASE_DATE = def({
  key: 'releaseDate',
  label: 'Release date',
  type: 'DATE',
  widget: 'date',
  unknownDisplay: '–',
});
export const RUNTIME = def({
  key: 'runtimeMinutes',
  label: 'Runtime',
  type: 'DURATION',
  widget: 'duration',
  appliesTo: 'MOVIE',
  min: 1,
  unknownDisplay: '–',
});
export const RATING = def({
  key: 'rating',
  label: 'Rating',
  type: 'NUMBER',
  widget: 'number',
  min: 1,
  max: 10,
  unknownDisplay: '–',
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
