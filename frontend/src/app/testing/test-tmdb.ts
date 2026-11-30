import { TmdbCastMember } from '../models/cast.model';
import { FieldDef } from '../models/field.model';
import { TmdbKeyword, TmdbSearchResult, TmdbValues } from '../models/tmdb.model';
import { ALL_FIELDS, TAGS } from './test-fields';

/** Test fixtures shaped like the TMDB endpoints of the backend return them. */

const def = (partial: Partial<FieldDef> & Pick<FieldDef, 'key' | 'label' | 'type' | 'widget'>): FieldDef => ({
  valueType: partial.type,
  appliesTo: 'ALL',
  readOnly: false,
  required: false,
  needsInput: true,
  supportsUnknown: true,
  searchable: true,
  options: [],
  operators: [],
  sortable: false,
  unknownDisplay: 'unknown',
  ...partial,
});

export const TMDB_ID = def({ key: 'tmdbId', label: 'TMDB id', type: 'NUMBER', widget: 'number', min: 1, unknownDisplay: '–' });
export const GENRES = def({
  key: 'genre',
  label: 'Genres',
  type: 'MULTI',
  widget: 'chips',
  needsInput: false,
  supportsUnknown: false,
});

/** The test field list plus TMDB id and genres, as /api/fields has them. */
export const TMDB_FIELDS: FieldDef[] = [...ALL_FIELDS.filter((f) => f !== TAGS), TMDB_ID, GENRES, TAGS];

export const HEAT_RESULT: TmdbSearchResult = {
  tmdbId: 949,
  type: 'MOVIE',
  title: 'Heat',
  originalTitle: 'Heat',
  releaseDate: '1995-12-15',
  year: 1995,
  overview: 'A crime saga.',
  posterPath: '/heat.jpg',
};

export const HEAT_PREVIEW: TmdbValues = {
  type: 'MOVIE',
  tmdbId: 949,
  title: 'Heat',
  originalTitle: 'Heat',
  releaseDate: '1995-12-15',
  description: 'A crime saga.',
  posterPath: '/heat.jpg',
  runtimeMinutes: 170,
  genres: [
    { tmdbGenreId: 28, name: 'Action' },
    { tmdbGenreId: 80, name: 'Crime' },
  ],
};

/**
 * A TMDB cast like the backend's (step 13): an actor in two roles (one split text), a voice role with episodes, a role
 * without a character. The picker's rows are keyed `<tmdbPersonId>/<position>`: `12446/0`, `12446/1`, `7/0`, `8/0`.
 */
export const TEST_CAST: TmdbCastMember[] = [
  {
    tmdbPersonId: 12446,
    name: 'Peter Sellers',
    order: 0,
    roles: [
      { character: 'Mandrake', voice: false },
      { character: 'Dr. Strangelove', voice: false },
    ],
  },
  { tmdbPersonId: 7, name: 'Elijah Wood', order: 1, roles: [{ character: 'Wirt', voice: true, episodeCount: 10 }] },
  { tmdbPersonId: 8, name: 'Nobody', order: 2, roles: [{ voice: false }] },
];

/**
 * `TEST_CAST` as the comparison screen sends it (review R60): the entry already has Mandrake (role `r1`) and, twice,
 * Wirt (`r2`, `r3`).
 */
export const TEST_CAST_ATTACHED: TmdbCastMember[] = [
  { ...TEST_CAST[0], roles: [{ ...TEST_CAST[0].roles[0], attachedRoleIds: ['r1'] }, TEST_CAST[0].roles[1]] },
  { ...TEST_CAST[1], roles: [{ ...TEST_CAST[1].roles[0], attachedRoleIds: ['r2', 'r3'] }] },
  TEST_CAST[2],
];

/**
 * TMDB keywords like the backend's (step 34): 18, so 15 show ticked and 3 wait behind "Show more". Ids 101 to 118,
 * names `heist`, `police`, `k3` … `k18`.
 */
export const TEST_KEYWORDS: TmdbKeyword[] = Array.from({ length: 18 }, (_, i) => ({
  tmdbId: 101 + i,
  name: i === 0 ? 'heist' : i === 1 ? 'police' : `k${i + 1}`,
}));

export const BREAKING_BAD_PREVIEW: TmdbValues = {
  type: 'SERIES',
  tmdbId: 1396,
  title: 'Breaking Bad',
  originalTitle: 'Breaking Bad',
  releaseDate: '2008-01-20',
  description: 'A chemistry teacher turns to crime.',
  seriesStatus: 'ENDED',
  genres: [{ tmdbGenreId: 18, name: 'Drama' }],
  seasons: [
    { seasonNumber: 1, episodeCount: 7 },
    { seasonNumber: 2, episodeCount: 13 },
  ],
  seasonCount: 2,
  totalEpisodes: 20,
};
