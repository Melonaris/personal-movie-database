import { TagSort, TagsRequest } from '../models/tag.model';
import { DEFAULT_STATE, ParamSource, toLibraryParams } from './library-query';

/**
 * The Tags page's state (docs/drafts/tags-page.md): the name text and the sort, both ways between the URL's query
 * parameters and the state, and the request. Pure functions, like `utils/people-query.ts`.
 *
 * URL: `/tags?q=&sort=entries`; defaults (no text, `sort=name`) are not written.
 */
export interface TagsState {
  /** The name text as typed. */
  q: string;
  sort: TagSort;
}

export const DEFAULT_TAGS_STATE: TagsState = { q: '', sort: 'name' };

/** The longest name text sent (like the library's title). */
export const MAX_TAG_TEXT = 200;

/** The state of the URL's query parameters; an unreadable sort is the default. */
export function parseTagsParams(params: ParamSource): TagsState {
  const q = params.get('q');
  return {
    q: q !== null && q.trim() !== '' ? q : '',
    sort: params.get('sort') === 'entries' ? 'entries' : 'name',
  };
}

/** The query parameters for a state: defaults are left out. */
export function toTagsParams(state: TagsState): Record<string, string> {
  const params: Record<string, string> = {};
  const q = state.q.trim();
  if (q) params['q'] = q;
  if (state.sort !== 'name') params['sort'] = state.sort;
  return params;
}

/** The request of a state. */
export function tagsRequest(state: TagsState): TagsRequest {
  const q = state.q.trim().slice(0, MAX_TAG_TEXT);
  return { ...(q ? { q } : {}), ...(state.sort !== 'name' ? { sort: state.sort } : {}) };
}

/** "23 tags", "1 tag". */
export function tagCountText(count: number): string {
  return count === 1 ? '1 tag' : `${count} tags`;
}

/** "12 entries", "1 entry" (the card's count). */
export function tagEntriesText(count: number): string {
  return count === 1 ? '1 entry' : `${count} entries`;
}

/** The library's query parameters for "entries with this tag" (the `tag IN [name]` filter the entry page uses). */
export function tagLibraryParams(name: string): Record<string, string> {
  return toLibraryParams({ ...DEFAULT_STATE, adv: { field: 'tag', cmp: 'IN', value: [name] } });
}
