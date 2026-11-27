import { LatestEntry, PeopleRequest } from '../models/cast.model';
import { LibraryView, ParamSource, VIEW_OPTIONS } from './library-query';

/**
 * The Actors page's state (step 22, plan.md → Feature 13 "URL state"): name text, sort, the No picture yet filter,
 * paging and the view, in both directions between the URL's query parameters and the state, and from the state to the
 * request. Pure functions, like `utils/library-query.ts`.
 *
 * URL: `/people?q=&sort=entries&nopicture=1&page=2&size=50&view=cards`; defaults (`sort=name`, no filter, the first
 * page, size 25, the list view) are not written; `page` is one-based in the URL.
 */

export type PeopleSort = 'name' | 'entries';

/** The sort control's options in their order. */
export const PEOPLE_SORTS: { value: PeopleSort; label: string }[] = [
  { value: 'name', label: 'By name' },
  { value: 'entries', label: 'Most entries' },
];

/** The list / card switch (the library's). */
export const PEOPLE_VIEWS = VIEW_OPTIONS;

export const PEOPLE_PAGE_SIZES = [25, 50, 100];
export const DEFAULT_PEOPLE_SIZE = 25;
/** The largest page size the backend accepts (`EntryListQuery.MAX_SIZE`). */
export const MAX_PEOPLE_SIZE = 200;
/** The longest name text sent (like the library's title). */
export const MAX_NAME_TEXT = 200;

export interface PeopleState {
  /** The name text as typed. */
  q: string;
  sort: PeopleSort;
  /** Only actors without a picture ("No picture yet"). */
  noPicture: boolean;
  /** Zero-based (the URL's `page` is one-based). */
  page: number;
  size: number;
  /** Rows or cards (not part of the request). */
  view: LibraryView;
}

export const DEFAULT_PEOPLE_STATE: PeopleState = {
  q: '',
  sort: 'name',
  noPicture: false,
  page: 0,
  size: DEFAULT_PEOPLE_SIZE,
  view: 'list',
};

/** The state of the URL's query parameters; an unreadable parameter is ignored (its default is used). */
export function parsePeopleParams(params: ParamSource): PeopleState {
  const q = params.get('q');
  const page = integer(params.get('page'));
  const size = integer(params.get('size'));
  return {
    q: q !== null && q.trim() !== '' ? q : '',
    sort: params.get('sort') === 'entries' ? 'entries' : 'name',
    noPicture: params.get('nopicture') === '1',
    page: page !== null && page >= 1 ? page - 1 : 0,
    size: size !== null && size >= 1 && size <= MAX_PEOPLE_SIZE ? size : DEFAULT_PEOPLE_SIZE,
    view: peopleViewParam(params) ?? 'list',
  };
}

/** The view a URL asks for, or null when it names none (or an unreadable one): then the stored choice applies. */
export function peopleViewParam(params: ParamSource): LibraryView | null {
  const view = params.get('view');
  return view === 'cards' || view === 'list' ? view : null;
}

/** The query parameters for a state: defaults are left out, so the plain page is the plain `/people`. */
export function toPeopleParams(state: PeopleState): Record<string, string> {
  const params: Record<string, string> = {};
  const q = state.q.trim();
  if (q) params['q'] = q;
  if (state.sort !== 'name') params['sort'] = state.sort;
  if (state.noPicture) params['nopicture'] = '1';
  if (state.page > 0) params['page'] = String(state.page + 1);
  if (state.size !== DEFAULT_PEOPLE_SIZE) params['size'] = String(state.size);
  if (state.view !== 'list') params['view'] = state.view;
  return params;
}

/** The request of a state (the view is not part of it). */
export function peopleRequest(state: PeopleState): PeopleRequest {
  const q = state.q.trim().slice(0, MAX_NAME_TEXT);
  return {
    ...(q ? { q } : {}),
    ...(state.sort !== 'name' ? { sort: state.sort } : {}),
    ...(state.noPicture ? { noPicture: true } : {}),
    page: state.page,
    size: state.size,
  };
}

/** Whether two states ask the server for the same page (everything but the view). */
export function samePeopleRequest(a: PeopleState, b: PeopleState): boolean {
  return (
    a.q.trim() === b.q.trim() && a.sort === b.sort && a.noPicture === b.noPicture && a.page === b.page && a.size === b.size
  );
}

/** "1 entry", "12 entries". */
export function entriesText(count: number): string {
  return count === 1 ? '1 entry' : `${count} entries`;
}

/** The row's second line: "Latest: Dune: Part Two (2024)", without the year when the release date is unknown. */
export function latestText(latest: LatestEntry): string {
  const year = latest.releaseDate?.slice(0, 4);
  return year ? `Latest: ${latest.title} (${year})` : `Latest: ${latest.title}`;
}

function integer(raw: string | null): number | null {
  return raw !== null && /^\d{1,6}$/.test(raw) ? Number(raw) : null;
}
