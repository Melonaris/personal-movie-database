import { EntryType } from '../models/field.model';
import { EXTRA_FIELD_SORTS } from './sort-options';
import { FilterCondition, FilterNode, SearchRequest, SearchSort, SortDir } from '../models/search.model';

/**
 * The library page's state (step 17, plan.md → Feature 8): title text, quick filter, type, sort, paging, the advanced
 * filter and the open panel / dialog, in both directions between the URL's query parameters and the state, and from the
 * state to the one search request the list is loaded with. Pure functions.
 */

export type QuickFilter = 'all' | 'watchlist' | 'watched' | 'watching';

/** The quick filter's options in their order (step 18: "Watching", only while series are among the types shown). */
export const QUICK_FILTERS: { value: QuickFilter; label: string }[] = [
  { value: 'all', label: 'All' },
  { value: 'watchlist', label: 'Watchlist' },
  { value: 'watching', label: 'Watching' },
  { value: 'watched', label: 'Watched' },
];

/** Whether the Watching quick filter is there: only when series are among the types shown (not with Type "Movies"). */
export function watchingShown(type: EntryType | null): boolean {
  return type !== 'MOVIE';
}

/** How the results are shown (step 18): rows (the default, never written to the URL) or a card grid (`view=cards`). */
export type LibraryView = 'list' | 'cards';

/** The list / card switch's options: icon only, in this order. */
export const VIEW_OPTIONS: { value: LibraryView; label: string; icon: string; iconOnly: true }[] = [
  { value: 'list', label: 'List view', icon: 'list', iconOnly: true },
  { value: 'cards', label: 'Card view', icon: 'grid_view', iconOnly: true },
];

/** The view a URL asks for, or null when it names none (or an unreadable one): then the stored choice applies. */
export function viewParam(params: ParamSource): LibraryView | null {
  const view = params.get('view');
  return view === 'cards' || view === 'list' ? view : null;
}

/** One entry of the sort select: the sort field (a sortable field of /api/fields or a sort-only key) and its label. */
export interface SortOption {
  field: string;
  label: string;
}

/** The select's first options, "Recently ...": sort-only keys of the search (not in /api/fields), newest first by default. */
export const RECENT_SORTS: SortOption[] = [
  { field: 'createdAt', label: 'Recently added' },
  { field: 'updatedAt', label: 'Recently changed' },
  { field: 'watchStarted', label: 'Recently started' },
];

/**
 * The select's "Field" group in its order. The full build adds Hidden between Score and Composer (`sort-options`);
 * `score` is a sort-only key (step 23.5), always there.
 */
export const FIELD_SORTS: SortOption[] = [
  { field: 'title', label: 'Title' },
  { field: 'type', label: 'Type' },
  { field: 'status', label: 'Status' },
  { field: 'releaseDate', label: 'Release date' },
  { field: 'runtimeMinutes', label: 'Runtime' },
  { field: 'score', label: 'Score' },
  ...EXTRA_FIELD_SORTS,
  { field: 'composer', label: 'Composer' },
];

/** The sort keys of the search that are not fields (not in /api/fields, so never checked against it). */
const SORT_ONLY = new Set(['createdAt', 'updatedAt', 'watchStarted', 'score']);

/** The keys of the former presets, still valid in old URLs and bookmarks: each stands for a field sort key. */
const LEGACY_SORT_KEYS: Record<string, string> = {
  title: 'title.asc',
  added: 'createdAt.desc',
  changed: 'updatedAt.desc',
  release: 'releaseDate.desc',
  started: 'watchStarted.desc',
  score: 'score.desc',
};

/**
 * Whether the select offers a sort field for the type shown: Recently started not for Movies only, Type only for All
 * (it is the same for every entry of one type), Runtime only for Movies (series have none).
 */
export function sortOffered(field: string, type: EntryType | null): boolean {
  switch (field) {
    case 'watchStarted':
      return type !== 'MOVIE';
    case 'type':
      return type === null;
    case 'runtimeMinutes':
      return type === 'MOVIE';
    default:
      return RECENT_SORTS.some((o) => o.field === field) || FIELD_SORTS.some((o) => o.field === field);
  }
}

/** The direction a field starts with when picked in the select: newest, latest and best first, hidden entries first. */
export function defaultSortDir(field: string): SortDir {
  const desc = ['createdAt', 'updatedAt', 'watchStarted', 'releaseDate', 'score'].includes(field);
  return desc || EXTRA_FIELD_SORTS.some((o) => o.field === field && o.desc) ? 'DESC' : 'ASC';
}

/** A sort key in its field form: a former preset key (`added`) becomes `createdAt.desc`; any other key stays. */
export function normalizeSortKey(key: string): string {
  return LEGACY_SORT_KEYS[key] ?? key;
}

export const DEFAULT_SIZE = 50;
export const MAX_SIZE = 200;
/** The longest title text the search accepts. */
export const MAX_TITLE = 200;

export interface LibraryState {
  /** The title text as typed. */
  q: string;
  filter: QuickFilter;
  /** Rows or cards (not part of the search request). */
  view: LibraryView;
  type: EntryType | null;
  /** A preset key, `<field>.asc|desc`, or null = the default (`defaultSort`). */
  sort: string | null;
  /** Zero-based (the URL's `page` is one-based). */
  page: number;
  size: number;
  /** The advanced conditions, as the search's filter tree; null = none. */
  adv: FilterNode | null;
  /** The Advanced panel is open. */
  panel: boolean;
  /** The add dialog is open. */
  add: boolean;
}

export const DEFAULT_STATE: LibraryState = {
  q: '',
  filter: 'all',
  view: 'list',
  type: null,
  sort: null,
  page: 0,
  size: DEFAULT_SIZE,
  adv: null,
  panel: false,
  add: false,
};

// ---------------------------------------------------------------------------------------------------------------------
// URL ⇄ state
// ---------------------------------------------------------------------------------------------------------------------

/** What `ParamMap` offers; a plain object with `get` works too. */
export interface ParamSource {
  get(name: string): string | null;
}

const OPERATORS = new Set([
  'EQ',
  'NEQ',
  'LT',
  'LTE',
  'GT',
  'GTE',
  'BETWEEN',
  'CONTAINS',
  'IN',
  'HAS_VALUE',
  'IS_UNKNOWN',
  'IS_MISSING',
]);
const FIELD_SORT = /^([A-Za-z][A-Za-z0-9]*)\.(asc|desc)$/;

/** The state of the URL's query parameters; an unreadable parameter is ignored (its default is used). */
export function parseLibraryParams(params: ParamSource): LibraryState {
  const q = params.get('q');
  const filter = params.get('filter');
  const type = params.get('type');
  const sort = params.get('sort');
  const page = integer(params.get('page'));
  const size = integer(params.get('size'));
  return {
    q: q !== null && q.trim() !== '' ? q : '',
    filter: filter === 'watchlist' || filter === 'watched' || filter === 'watching' ? filter : 'all',
    view: viewParam(params) ?? 'list',
    type: type === 'movie' ? 'MOVIE' : type === 'series' ? 'SERIES' : null,
    sort: sort !== null && isSortKey(sort) ? sort : null,
    page: page !== null && page >= 1 ? page - 1 : 0,
    size: size !== null && size >= 1 && size <= MAX_SIZE ? size : DEFAULT_SIZE,
    adv: parseFilter(params.get('adv')),
    panel: params.get('panel') === 'advanced',
    add: params.get('add') === '1',
  };
}

/** The query parameters for a state: defaults are left out, so the plain library is the plain `/`. */
export function toLibraryParams(state: LibraryState): Record<string, string> {
  const params: Record<string, string> = {};
  if (state.q.trim() !== '') params['q'] = state.q;
  if (state.filter !== 'all') params['filter'] = state.filter;
  if (state.view === 'cards') params['view'] = 'cards';
  if (state.type) params['type'] = state.type === 'MOVIE' ? 'movie' : 'series';
  if (state.sort !== null) params['sort'] = state.sort;
  if (state.page > 0) params['page'] = String(state.page + 1);
  if (state.size !== DEFAULT_SIZE) params['size'] = String(state.size);
  if (state.adv) params['adv'] = JSON.stringify(state.adv);
  if (state.panel) params['panel'] = 'advanced';
  if (state.add) params['add'] = '1';
  return params;
}

function integer(raw: string | null): number | null {
  return raw !== null && /^\d{1,6}$/.test(raw) ? Number(raw) : null;
}

function isSortKey(raw: string): boolean {
  return Object.hasOwn(LEGACY_SORT_KEYS, raw) || FIELD_SORT.test(raw);
}

function parseFilter(raw: string | null): FilterNode | null {
  if (raw === null || raw === '') return null;
  try {
    const value: unknown = JSON.parse(raw);
    return isFilterNode(value, 1) ? value : null;
  } catch {
    return null;
  }
}

/** The backend's own depth limit is 6 levels; the library's wrapper takes one (see `MAX_DEPTH` of search-query). */
const MAX_FILTER_DEPTH = 5;

function isFilterNode(value: unknown, depth: number): value is FilterNode {
  if (depth > MAX_FILTER_DEPTH || typeof value !== 'object' || value === null || Array.isArray(value)) return false;
  const node = value as Record<string, unknown>;
  if ('children' in node) {
    return (
      (node['op'] === 'AND' || node['op'] === 'OR') &&
      Array.isArray(node['children']) &&
      node['children'].every((c) => isFilterNode(c, depth + 1))
    );
  }
  return (
    typeof node['field'] === 'string' &&
    typeof node['cmp'] === 'string' &&
    OPERATORS.has(node['cmp']) &&
    (node['value'] === undefined || isSearchValue(node['value']))
  );
}

function isScalar(v: unknown): boolean {
  return typeof v === 'string' || typeof v === 'number' || typeof v === 'boolean';
}

function isSearchValue(v: unknown): boolean {
  return isScalar(v) || (Array.isArray(v) && v.every(isScalar));
}

// ---------------------------------------------------------------------------------------------------------------------
// State → request
// ---------------------------------------------------------------------------------------------------------------------

/** The sort of a state: its own, or Title (Recently started under Watching). */
export function defaultSort(filter: QuickFilter): string {
  return filter === 'watching' ? 'watchStarted.desc' : 'title.asc';
}

/**
 * The sort key in effect, in its field form. It falls back to the default when the select doesn't offer the sort for
 * the type shown (Recently started for Movies, Runtime for Series, ...) or, when the sortable keys are known, the
 * session can't sort by the field, so a stale bookmark or a type change doesn't leave an error on the page.
 */
export function effectiveSort(state: LibraryState, sortable?: ReadonlySet<string>): string {
  if (state.sort === null) return defaultSort(state.filter);
  const key = normalizeSortKey(state.sort);
  const field = FIELD_SORT.exec(key)?.[1];
  if (!field || !sortOffered(field, state.type)) return defaultSort(state.filter);
  if (sortable && !SORT_ONLY.has(field) && !sortable.has(field)) return defaultSort(state.filter);
  return key;
}

/** The search sort of a sort key; an unknown key sorts by title. */
export function sortOf(key: string): SearchSort[] {
  const field = fieldSortOf(key);
  return field ? [field] : [{ field: 'title', dir: 'ASC' }];
}

/** The field and direction of a sort key (`releaseDate.desc`, or a former preset key), or null for any other. */
export function fieldSortOf(key: string): { field: string; dir: SortDir } | null {
  const field = FIELD_SORT.exec(normalizeSortKey(key));
  return field ? { field: field[1], dir: field[2] === 'desc' ? 'DESC' : 'ASC' } : null;
}

/** The key of a field sort. */
export function fieldSortKey(field: string, dir: SortDir): string {
  return `${field}.${dir === 'DESC' ? 'desc' : 'asc'}`;
}

/**
 * The conditions every library view adds to the advanced ones, in this order: the title text, the quick filter, the
 * type and the list options' (the slot's own conditions, e.g. the full build's "only hidden").
 */
export function fixedConditions(state: LibraryState, options: FilterCondition[] = []): FilterCondition[] {
  const conditions: FilterCondition[] = [];
  const title = state.q.trim().slice(0, MAX_TITLE);
  if (title !== '') conditions.push({ field: 'title', cmp: 'CONTAINS', value: title });
  if (state.filter === 'watchlist') conditions.push({ field: 'status', cmp: 'EQ', value: 'WANT_TO_WATCH' });
  if (state.filter === 'watched') conditions.push({ field: 'status', cmp: 'EQ', value: 'WATCHED' });
  if (state.filter === 'watching') conditions.push({ field: 'watchthroughStatus', cmp: 'EQ', value: 'IN_PROGRESS' });
  if (state.type) conditions.push({ field: 'type', cmp: 'EQ', value: state.type });
  conditions.push(...options);
  return conditions;
}

/** Where the advanced filter sits in the request: the first child of the root AND group. */
export const ADVANCED_PATH = 'filter.children[0]';

/**
 * The search request of a state: `AND(advanced filter, fixed conditions)` (no root when there is nothing to combine),
 * the sort in effect, the page and the size. With an advanced filter it is always the first child of the root, so its
 * request positions (the backend keys its errors by them) are `ADVANCED_PATH` plus the position inside it.
 */
export function libraryRequest(
  state: LibraryState,
  options: FilterCondition[] = [],
  sortable?: ReadonlySet<string>,
): SearchRequest {
  const children: FilterNode[] = [];
  if (state.adv) children.push(state.adv);
  children.push(...fixedConditions(state, options));
  return {
    ...(children.length > 0 ? { filter: { op: 'AND' as const, children } } : {}),
    sort: sortOf(effectiveSort(state, sortable)),
    page: state.page,
    size: state.size,
  };
}

/** The number of conditions in a filter tree (the "2" of "Advanced · 2"). */
export function conditionCount(filter: FilterNode | null): number {
  if (!filter) return 0;
  if ('children' in filter) return filter.children.reduce((n, c) => n + conditionCount(c), 0);
  return 1;
}

/**
 * Whether two states send the same search: everything but the view, the Advanced panel and the add dialog, which only
 * change how the results are shown or what is open beside them.
 */
export function sameRequest(a: LibraryState, b: LibraryState): boolean {
  const strip = (s: LibraryState) => JSON.stringify({ ...s, view: null, panel: null, add: null });
  return strip(a) === strip(b);
}

/** Whether two advanced filters are the same tree. */
export function sameFilter(a: FilterNode | null, b: FilterNode | null): boolean {
  return JSON.stringify(a) === JSON.stringify(b);
}

/** The sort key for a saved search's sort (its first order); null when it has none (the default applies). */
export function sortKeyOf(sort: SearchSort[] | undefined): string | null {
  const first = sort?.[0];
  return first ? fieldSortKey(first.field, first.dir) : null;
}
