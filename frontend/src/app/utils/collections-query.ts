import { Collection } from '../models/collection.model';
import { byName } from './collection-graph';
import { ParamSource } from './library-query';

/**
 * The Collections page's state (docs/plan.md → Feature 20 "Collections page"): the name text, the Show choice and the
 * sort, both ways between the URL's query parameters and the state, and the filtering of the flat list the page loads
 * once (`GET /api/collections`; search, Show and sort run in the browser). Pure functions, like `utils/genres-query.ts`.
 *
 * URL: `/collections?q=&show=top&sort=members`; defaults (no text, All, by name) are not written. The full build's
 * Only hidden option (`hidden=1`) is a list option of its own (`utils/collection-list-options`).
 */
export type CollectionsShow = 'all' | 'top';
export type CollectionsSort = 'name' | 'members';

export interface CollectionsState {
  /** The name text as typed. */
  q: string;
  show: CollectionsShow;
  sort: CollectionsSort;
}

export const DEFAULT_COLLECTIONS_STATE: CollectionsState = { q: '', show: 'all', sort: 'name' };

/** The longest name text kept (a collection's name has at most 100 characters). */
export const MAX_COLLECTION_TEXT = 100;

/** The state of the URL's query parameters; anything unreadable is the default. */
export function parseCollectionsParams(params: ParamSource): CollectionsState {
  const q = params.get('q');
  return {
    q: q !== null && q.trim() !== '' ? q : '',
    show: params.get('show') === 'top' ? 'top' : 'all',
    sort: params.get('sort') === 'members' ? 'members' : 'name',
  };
}

/** The query parameters for a state: defaults are left out. */
export function toCollectionsParams(state: CollectionsState): Record<string, string> {
  const params: Record<string, string> = {};
  const q = state.q.trim();
  if (q) params['q'] = q;
  if (state.show !== 'all') params['show'] = 'top';
  if (state.sort !== 'name') params['sort'] = state.sort;
  return params;
}

/**
 * The collections a state leaves in view: the name text (a part of the name, ignoring case), Top level (no parent),
 * then by name, or by members (most first, then by name).
 */
export function visibleCollections(items: readonly Collection[], state: CollectionsState): Collection[] {
  const q = state.q.trim().toLowerCase();
  const matching = items.filter(
    (c) => (state.show === 'all' || c.parentIds.length === 0) && (!q || c.name.toLowerCase().includes(q)),
  );
  const named = byName(matching);
  return state.sort === 'members' ? named.sort((a, b) => b.memberCount - a.memberCount) : named;
}

/** "8 collections", "1 collection", "3 matches", "1 match" (while a name text is set). */
export function collectionCountText(count: number, searching: boolean): string {
  if (searching) return count === 1 ? '1 match' : `${count} matches`;
  return count === 1 ? '1 collection' : `${count} collections`;
}
