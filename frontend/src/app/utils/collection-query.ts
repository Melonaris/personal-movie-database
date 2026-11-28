import { CollectionEntriesRequest } from '../models/collection.model';
import { TRAIL_LIMIT } from './collection-graph';
import { LibraryView, ParamSource, viewParam } from './library-query';

/**
 * The collection page's state (docs/plan.md → Feature 20 "Collection page"): the Show filter, the entry list's page
 * and size, the list / card view, the breadcrumb's `via` trail and the add dialog, both ways between the URL's query
 * parameters and the state. Pure functions, like `utils/collections-query.ts`.
 *
 * URL: `/collections/:id?show=entries&page=2&size=50&view=cards&via=A,B&add=entries`; defaults are not written.
 */
export type CollectionShow = 'all' | 'collections' | 'entries' | 'movies' | 'series';

export interface CollectionState {
  show: CollectionShow;
  /** Zero-based (the URL's `page` is one-based). */
  page: number;
  size: number;
  view: LibraryView;
  /** The collections the user came through, oldest first (not yet checked: see `validTrail`). */
  via: string[];
  /**
   * The add dialog is open (step 28.10) at Fill for this collection's entries (Add entry) or sub-collections (Add
   * sub-collection, step 28.16); null = closed.
   */
  add: CollectionAddPart | null;
}

/** Which part of Fill a collection page's add button opens (step 28.16). */
export type CollectionAddPart = 'entries' | 'collections';

export const COLLECTION_PAGE_SIZES = [25, 50, 100];
export const DEFAULT_COLLECTION_SIZE = 25;

/** Where the browser remembers the page's list / card choice. */
export const COLLECTION_VIEW_STORAGE_KEY = 'pmdb.collection-view';

const SHOWS: readonly CollectionShow[] = ['all', 'collections', 'entries', 'movies', 'series'];

/** The ids of a `via` value: comma-separated, empty ones dropped, at most the last {@link TRAIL_LIMIT}. */
export function parseVia(raw: string | null): string[] {
  if (!raw) return [];
  return raw
    .split(',')
    .map((id) => id.trim())
    .filter((id) => id !== '')
    .slice(-TRAIL_LIMIT);
}

function integer(raw: string | null): number | null {
  return raw !== null && /^\d{1,6}$/.test(raw) ? Number(raw) : null;
}

/** The state of the URL's query parameters; an unreadable one is the default. `fallbackView` is the remembered view. */
export function parseCollectionParams(params: ParamSource, fallbackView: LibraryView = 'list'): CollectionState {
  const show = params.get('show');
  const page = integer(params.get('page'));
  const size = integer(params.get('size'));
  return {
    show: SHOWS.includes(show as CollectionShow) ? (show as CollectionShow) : 'all',
    page: page !== null && page >= 1 ? page - 1 : 0,
    size: size !== null && COLLECTION_PAGE_SIZES.includes(size) ? size : DEFAULT_COLLECTION_SIZE,
    view: viewParam(params) ?? fallbackView,
    via: parseVia(params.get('via')),
    add: addParam(params.get('add')),
  };
}

/** The `add` parameter: `entries` or `collections`; `1` (before step 28.16) is `entries`; anything else closed. */
function addParam(raw: string | null): CollectionAddPart | null {
  if (raw === 'entries' || raw === '1') return 'entries';
  if (raw === 'collections') return 'collections';
  return null;
}

/** The query parameters for a state: defaults are left out. */
export function toCollectionParams(state: CollectionState): Record<string, string> {
  const params: Record<string, string> = {};
  if (state.show !== 'all') params['show'] = state.show;
  if (state.page > 0) params['page'] = String(state.page + 1);
  if (state.size !== DEFAULT_COLLECTION_SIZE) params['size'] = String(state.size);
  if (state.view === 'cards') params['view'] = 'cards';
  if (state.via.length > 0) params['via'] = state.via.join(',');
  if (state.add) params['add'] = state.add;
  return params;
}

/** Whether the Show choice lists the sub-collections. */
export function showsCollections(show: CollectionShow): boolean {
  return show === 'all' || show === 'collections';
}

/** Whether the Show choice lists the entries. */
export function showsEntries(show: CollectionShow): boolean {
  return show !== 'collections';
}

/** The request for `GET /api/collections/{id}/entries` the state describes (Movies and Series send `type`). */
export function entriesRequest(state: CollectionState): CollectionEntriesRequest {
  const request: CollectionEntriesRequest = { page: state.page, size: state.size };
  if (state.show === 'movies') request.type = 'MOVIE';
  if (state.show === 'series') request.type = 'SERIES';
  return request;
}
