import { FieldDef } from '../models/field.model';
import { TmdbSearchResult, TmdbValues } from '../models/tmdb.model';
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
