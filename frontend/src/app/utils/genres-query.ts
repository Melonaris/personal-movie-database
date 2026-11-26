import { GenreSort, GenresRequest } from '../models/genre.model';
import { DEFAULT_STATE, ParamSource, toLibraryParams } from './library-query';

/**
 * The Genres page's state (docs/drafts/genres-page.md): the name text and the sort, both ways between the URL's query
 * parameters and the state, and the request. Pure functions, like `utils/people-query.ts`.
 *
 * URL: `/genres?q=&sort=entries`; defaults (no text, `sort=name`) are not written.
 */
export interface GenresState {
  /** The name text as typed. */
  q: string;
  sort: GenreSort;
}

export const DEFAULT_GENRES_STATE: GenresState = { q: '', sort: 'name' };

/** The longest name text sent (like the library's title). */
export const MAX_GENRE_TEXT = 200;

/** The state of the URL's query parameters; an unreadable sort is the default. */
export function parseGenresParams(params: ParamSource): GenresState {
  const q = params.get('q');
  return {
    q: q !== null && q.trim() !== '' ? q : '',
    sort: params.get('sort') === 'entries' ? 'entries' : 'name',
  };
}

/** The query parameters for a state: defaults are left out. */
export function toGenresParams(state: GenresState): Record<string, string> {
  const params: Record<string, string> = {};
  const q = state.q.trim();
  if (q) params['q'] = q;
  if (state.sort !== 'name') params['sort'] = state.sort;
  return params;
}

/** The request of a state. */
export function genresRequest(state: GenresState): GenresRequest {
  const q = state.q.trim().slice(0, MAX_GENRE_TEXT);
  return { ...(q ? { q } : {}), ...(state.sort !== 'name' ? { sort: state.sort } : {}) };
}

/** "23 genres", "1 genre". */
export function genreCountText(count: number): string {
  return count === 1 ? '1 genre' : `${count} genres`;
}

/** "12 entries", "1 entry" (the card's count). */
export function genreEntriesText(count: number): string {
  return count === 1 ? '1 entry' : `${count} entries`;
}

/** The library's query parameters for "entries with this genre" (the `genre IN [name]` filter the entry page uses). */
export function genreLibraryParams(name: string): Record<string, string> {
  return toLibraryParams({ ...DEFAULT_STATE, adv: { field: 'genre', cmp: 'IN', value: [name] } });
}
