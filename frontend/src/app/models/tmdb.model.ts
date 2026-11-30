/** Mirrors the backend's TMDB DTOs (controller/dto/tmdb) and the duplicate-check result. */
import { TmdbCastMember } from './cast.model';
import { EntryType } from './field.model';
import { EntryStatus, SeriesStatus } from './entry.model';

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

/**
 * A composer in TMDB values (step 15): to take it over, send its `tmdbPersonId` as `EntryRequest.tmdbComposerId`. The
 * id is absent only for a composer of yours typed by hand (the comparison screen's `current`).
 */
export interface TmdbComposer {
  tmdbPersonId?: number;
  name: string;
}

/**
 * A director or creator in TMDB values (step 20): to take it over, send its `tmdbPersonId` in
 * `EntryRequest.tmdbDirectorIds` / `tmdbCreatorIds`. The id is absent only for a name of yours typed by hand (the
 * comparison screen's `current`).
 */
export interface TmdbFilmmaker {
  tmdbPersonId?: number;
  name: string;
}

/**
 * A studio or network in TMDB values (step 21): to take it over, send its `tmdbId` in `EntryRequest.tmdbStudioIds` /
 * `tmdbNetworkIds`. The id is absent only for a label of yours typed by hand (the comparison screen's `current`).
 */
export interface TmdbCompany {
  tmdbId?: number;
  name: string;
}

/**
 * A TMDB keyword (step 34, plan.md → Feature 25): offered as a tag. The names of the ticked ones go into
 * `EntryRequest.addTags`; the id only identifies the chip.
 */
export interface TmdbKeyword {
  tmdbId: number;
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
 * One title TMDB recommends for an entry (GET /api/entries/{id}/similar-media, step 33, plan.md → Feature 24), in
 * TMDB's order. `entryId` is the library entry with that TMDB id and type, absent when the library has none the session
 * may see.
 */
export interface SimilarMedia {
  tmdbId: number;
  type: EntryType;
  title: string;
  releaseDate?: string;
  year?: number;
  posterPath?: string;
  entryId?: string;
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
  /** TMDB's composer candidates, best first (step 15); on the comparison screen's `current`, the entry's composer. */
  composers?: TmdbComposer[];
  /** A movie's directors in TMDB's order (step 20); on the comparison screen's `current`, the entry's list. */
  directors?: TmdbFilmmaker[];
  /** A series' creators in TMDB's order (step 20); on the comparison screen's `current`, the entry's list. */
  creators?: TmdbFilmmaker[];
  /** TMDB's studios (production companies) in TMDB's order (step 21); on the comparison screen's `current`, the entry's. */
  studios?: TmdbCompany[];
  /** A series' networks in TMDB's order (step 21); on the comparison screen's `current`, the entry's. */
  networks?: TmdbCompany[];
  /** The YouTube key of TMDB's trailer (step 16, TMDB stays YouTube-only); on the comparison screen's `current`, the entry's trailer key (YouTube or Dailymotion). */
  trailer?: string;
  seasons?: Season[];
  seasonCount?: number;
  totalEpisodes?: number;
  /** The preview's cast (step 13): the first 20 actors to pick roles from, nothing ticked. Absent on diff sides. */
  cast?: TmdbCastMember[];
  /** The preview's keywords (step 34): all of TMDB's, in TMDB's order, offered as tags. Absent on diff sides. */
  keywords?: TmdbKeyword[];
}

/**
 * GET /api/entries/{id}/tmdb-diff: only the fields where TMDB has a value that differs from the entry's. `differing`
 * holds field keys (`genre` for genres) plus `seasons`; `current` and `tmdb` carry exactly those values. `cast` (step
 * 13): TMDB's cast, each role the entry already has with its `attachedRoleIds` (review R60); never part of
 * `differing`. `keywords` (step 34): TMDB's keywords the entry doesn't carry as a tag yet, offered as tags.
 */
export interface TmdbDiff {
  entryId: string;
  tmdbId: number;
  differing: string[];
  current: TmdbValues;
  tmdb: TmdbValues;
  cast?: TmdbCastMember[];
  keywords?: TmdbKeyword[];
}

/**
 * A possible duplicate from GET /api/entries/similar. `sameTmdbId`: the stronger warning (same TMDB id). Since step
 * 18: the entry's `posterPath` and `status` (absent when it has none) and `watching` (an IN_PROGRESS watchthrough).
 */
export interface SimilarEntry {
  id: string;
  type: EntryType;
  title: string;
  originalTitle?: string;
  year?: number;
  posterPath?: string;
  status?: EntryStatus;
  watching: boolean;
  sameTmdbId: boolean;
}
