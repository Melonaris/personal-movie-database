/** Mirrors the backend's TMDB DTOs (controller/dto/tmdb) and the duplicate-check result. */
import { EntryType } from './field.model';
import { SeriesStatus } from './entry.model';

/** One season of a series with its episode count. */
export interface Season {
  seasonNumber: number;
  episodeCount: number;
}

/**
 * A genre in TMDB values. To apply it, send its `tmdbGenreId` in `EntryRequest.tmdbGenreIds` (the backend links the
 * genre with that TMDB id). The id is absent only for a genre of yours without one (the comparison screen's `current`).
 */
export interface TmdbGenre {
  tmdbGenreId?: number;
  name: string;
}

/** One result of GET /api/tmdb/search. `posterPath` is a path on TMDB's image CDN. */
export interface TmdbSearchResult {
  tmdbId: number;
  type: EntryType;
  title: string;
  originalTitle?: string;
  releaseDate?: string;
  year?: number;
  overview?: string;
  posterPath?: string;
}

/**
 * TMDB's values with the entry's property names (GET /api/tmdb/preview, and both sides of the comparison screen). A
 * property is absent when TMDB doesn't provide it. TMDB never provides the watch status or tags.
 */
export interface TmdbValues {
  type: EntryType;
  tmdbId: number;
  title?: string;
  originalTitle?: string;
  releaseDate?: string;
  description?: string;
  posterPath?: string;
  runtimeMinutes?: number;
  seriesStatus?: SeriesStatus;
  genres?: TmdbGenre[];
  seasons?: Season[];
  seasonCount?: number;
  totalEpisodes?: number;
  /**
   * Only in full-mode previews: the default of the hide toggle (true when TMDB flags the title adult or softcore).
   * Normal-mode responses never have it.
   */
  hidden?: boolean;
}

/**
 * GET /api/entries/{id}/tmdb-diff: only the fields where TMDB has a value that differs from the entry's. `differing`
 * holds field keys (`genre` for genres) plus `seasons`; `current` and `tmdb` carry exactly those values.
 */
export interface TmdbDiff {
  entryId: string;
  tmdbId: number;
  differing: string[];
  current: TmdbValues;
  tmdb: TmdbValues;
}

/**
 * A possible duplicate from GET /api/entries/similar. `sameTmdbId`: the stronger warning (same TMDB id). `hidden` only
 * exists in full-mode responses.
 */
export interface SimilarEntry {
  id: string;
  type: EntryType;
  title: string;
  originalTitle?: string;
  year?: number;
  sameTmdbId: boolean;
  hidden?: boolean;
}
