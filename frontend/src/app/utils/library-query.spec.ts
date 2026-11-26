import { FilterNode } from '../models/search.model';
import {
  ADVANCED_PATH,
  DEFAULT_STATE,
  LibraryState,
  QUICK_FILTERS,
  conditionCount,
  defaultSort,
  effectiveSort,
  fieldSortKey,
  fieldSortOf,
  fixedConditions,
  libraryRequest,
  parseLibraryParams,
  VIEW_OPTIONS,
  sameRequest,
  sameFilter,
  sortKeyOf,
  sortOf,
  toLibraryParams,
  viewParam,
  watchingShown,
} from './library-query';
import { buildFilter, newCondition, newGroup } from './search-query';
import { RELEASE_DATE, STATUS, TITLE } from '../testing/test-fields';

function params(values: Record<string, string>) {
  return { get: (name: string) => values[name] ?? null };
}

const ADV: FilterNode = { op: 'AND', children: [{ field: 'releaseDate', cmp: 'LT', value: '2000-01-01' }] };

describe('library-query: URL parameters', () => {
  it('no parameters is the default state', () => {
    expect(parseLibraryParams(params({}))).toEqual(DEFAULT_STATE);
    expect(toLibraryParams(DEFAULT_STATE)).toEqual({});
  });

  it('round-trips every parameter', () => {
    const state: LibraryState = {
      q: 'star wars',
      filter: 'watching',
      view: 'cards',
      type: 'SERIES',
      sort: 'releaseDate.desc',
      page: 2,
      size: 25,
      adv: ADV,
      panel: true,
      add: true,
    };
    const url = toLibraryParams(state);
    expect(url).toEqual({
      q: 'star wars',
      filter: 'watching',
      view: 'cards',
      type: 'series',
      sort: 'releaseDate.desc',
      page: '3',
      size: '25',
      adv: JSON.stringify(ADV),
      panel: 'advanced',
      add: '1',
    });
    expect(parseLibraryParams(params(url))).toEqual(state);
  });

  it('round-trips each quick filter, type and preset sort', () => {
    for (const filter of ['all', 'watchlist', 'watched', 'watching'] as const) {
      for (const type of [null, 'MOVIE', 'SERIES'] as const) {
        for (const sort of [null, 'title', 'added', 'changed', 'release', 'started', 'score', 'title.asc']) {
          const state = { ...DEFAULT_STATE, filter, type, sort };
          expect(parseLibraryParams(params(toLibraryParams(state)))).toEqual(state);
        }
      }
    }
  });

  it('view: cards is written, list (the default) is not, and an unreadable view is the list', () => {
    expect(toLibraryParams({ ...DEFAULT_STATE, view: 'cards' })).toEqual({ view: 'cards' });
    expect(toLibraryParams({ ...DEFAULT_STATE, view: 'list' })).toEqual({});
    expect(parseLibraryParams(params({ view: 'cards' })).view).toBe('cards');
    expect(parseLibraryParams(params({ view: 'list' })).view).toBe('list');
    expect(parseLibraryParams(params({ view: 'grid' })).view).toBe('list');
    expect(parseLibraryParams(params({})).view).toBe('list');
  });

  it('viewParam tells a view named in the URL from none (where the stored choice applies)', () => {
    expect(viewParam(params({ view: 'cards' }))).toBe('cards');
    expect(viewParam(params({ view: 'list' }))).toBe('list');
    expect(viewParam(params({ view: 'grid' }))).toBeNull();
    expect(viewParam(params({}))).toBeNull();
  });

  it('the view is not part of the search request', () => {
    const list = libraryRequest({ ...DEFAULT_STATE, filter: 'watched' });
    expect(libraryRequest({ ...DEFAULT_STATE, filter: 'watched', view: 'cards' })).toEqual(list);
    expect(sameRequest({ ...DEFAULT_STATE, view: 'cards' }, DEFAULT_STATE)).toBe(true);
    expect(sameRequest({ ...DEFAULT_STATE, page: 1 }, DEFAULT_STATE)).toBe(false);
    expect(sameRequest({ ...DEFAULT_STATE, panel: true }, DEFAULT_STATE)).toBe(true);
    expect(sameRequest({ ...DEFAULT_STATE, add: true }, DEFAULT_STATE)).toBe(true);
  });

  it('the view switch offers list then cards, icon only', () => {
    expect(VIEW_OPTIONS.map((o) => [o.value, o.label, o.icon, o.iconOnly])).toEqual([
      ['list', 'List view', 'list', true],
      ['cards', 'Card view', 'grid_view', true],
    ]);
  });

  it('leaves the defaults out', () => {
    expect(toLibraryParams({ ...DEFAULT_STATE, q: '   ', size: 50, page: 0 })).toEqual({});
  });

  it('ignores unreadable parameters', () => {
    const state = parseLibraryParams(
      params({
        q: '   ',
        filter: 'everything',
        type: 'book',
        sort: 'nonsense key',
        page: 'abc',
        size: '100000',
        adv: '{not json',
        panel: 'yes',
        add: 'true',
      }),
    );
    expect(state).toEqual(DEFAULT_STATE);
    expect(parseLibraryParams(params({ page: '0', size: '0' }))).toEqual(DEFAULT_STATE);
    expect(parseLibraryParams(params({ page: '-3', size: '-1' }))).toEqual(DEFAULT_STATE);
  });

  it('ignores an adv that is not a filter tree', () => {
    for (const adv of [
      '[]',
      '"x"',
      'null',
      '{"op":"XOR","children":[]}',
      '{"op":"AND"}',
      '{"field":"title"}',
      '{"field":"title","cmp":"LIKE","value":"x"}',
      '{"field":"title","cmp":"EQ","value":{"a":1}}',
      '{"op":"AND","children":[{"op":"AND","children":[{"field":"a","cmp":"EQ","value":[{}]}]}]}',
    ]) {
      expect(parseLibraryParams(params({ adv })).adv, adv).toBeNull();
    }
    const lone = '{"field":"title","cmp":"CONTAINS","value":"x"}';
    expect(parseLibraryParams(params({ adv: lone })).adv).toEqual({ field: 'title', cmp: 'CONTAINS', value: 'x' });
  });

  it('ignores an adv deeper than the builder allows', () => {
    let node: FilterNode = { field: 'title', cmp: 'EQ', value: 'x' };
    for (let i = 0; i < 4; i++) node = { op: 'AND', children: [node] };
    expect(parseLibraryParams(params({ adv: JSON.stringify(node) })).adv).toEqual(node); // 5 levels
    node = { op: 'AND', children: [node] };
    expect(parseLibraryParams(params({ adv: JSON.stringify(node) })).adv).toBeNull(); // 6 levels
  });
});

describe('library-query: sort', () => {
  it('defaults to Title, and to Recently started under Currently watching', () => {
    expect(defaultSort('all')).toBe('title');
    expect(defaultSort('watching')).toBe('started');
    expect(effectiveSort(DEFAULT_STATE)).toBe('title');
    expect(effectiveSort({ ...DEFAULT_STATE, filter: 'watching' })).toBe('started');
  });

  it('keeps a sort picked by hand when the quick filter changes', () => {
    const picked = { ...DEFAULT_STATE, sort: 'release' };
    expect(effectiveSort({ ...picked, filter: 'watching' })).toBe('release');
    expect(effectiveSort({ ...picked, filter: 'watched' })).toBe('release');
  });

  it('maps keys to search sorts', () => {
    expect(sortOf('title')).toEqual([{ field: 'title', dir: 'ASC' }]);
    expect(sortOf('added')).toEqual([{ field: 'createdAt', dir: 'DESC' }]);
    expect(sortOf('changed')).toEqual([{ field: 'updatedAt', dir: 'DESC' }]);
    expect(sortOf('release')).toEqual([{ field: 'releaseDate', dir: 'DESC' }]);
    expect(sortOf('started')).toEqual([{ field: 'watchStarted', dir: 'DESC' }]);
    // step 23.8: the score, best first
    expect(sortOf('score')).toEqual([{ field: 'score', dir: 'DESC' }]);
    expect(sortOf('runtimeMinutes.asc')).toEqual([{ field: 'runtimeMinutes', dir: 'ASC' }]);
    expect(sortOf('seasonCount.desc')).toEqual([{ field: 'seasonCount', dir: 'DESC' }]);
    expect(sortOf('???')).toEqual([{ field: 'title', dir: 'ASC' }]);
  });

  it('falls back to the default for a field the session cannot sort by', () => {
    const state = { ...DEFAULT_STATE, sort: 'hidden.asc' };
    expect(effectiveSort(state)).toBe('hidden.asc');
    expect(effectiveSort(state, new Set(['title', 'releaseDate']))).toBe('title');
    expect(effectiveSort({ ...state, sort: 'releaseDate.desc' }, new Set(['releaseDate']))).toBe('releaseDate.desc');
    expect(effectiveSort({ ...state, sort: 'release' }, new Set())).toBe('release');
  });

  it('builds and reads field sort keys', () => {
    expect(fieldSortKey('seasonCount', 'DESC')).toBe('seasonCount.desc');
    expect(fieldSortOf('seasonCount.desc')).toEqual({ field: 'seasonCount', dir: 'DESC' });
    expect(fieldSortOf('seasonCount.asc')).toEqual({ field: 'seasonCount', dir: 'ASC' });
    expect(fieldSortOf('added')).toBeNull();
  });
});

describe('library-query: the search request', () => {
  it('the plain library sends no filter, the default sort and the first page', () => {
    expect(libraryRequest(DEFAULT_STATE)).toEqual({ sort: [{ field: 'title', dir: 'ASC' }], page: 0, size: 50 });
  });

  it('maps each quick filter', () => {
    const only = (filter: LibraryState['filter']) => fixedConditions({ ...DEFAULT_STATE, filter });
    expect(only('all')).toEqual([]);
    expect(only('watchlist')).toEqual([{ field: 'status', cmp: 'EQ', value: 'WANT_TO_WATCH' }]);
    expect(only('watched')).toEqual([{ field: 'status', cmp: 'EQ', value: 'WATCHED' }]);
    expect(only('watching')).toEqual([{ field: 'watchthroughStatus', cmp: 'EQ', value: 'IN_PROGRESS' }]);
  });

  it('maps the type and the trimmed title (left out when empty)', () => {
    expect(fixedConditions({ ...DEFAULT_STATE, type: 'MOVIE' })).toEqual([{ field: 'type', cmp: 'EQ', value: 'MOVIE' }]);
    expect(fixedConditions({ ...DEFAULT_STATE, type: 'SERIES' })).toEqual([
      { field: 'type', cmp: 'EQ', value: 'SERIES' },
    ]);
    expect(fixedConditions({ ...DEFAULT_STATE, q: '  heat ' })).toEqual([
      { field: 'title', cmp: 'CONTAINS', value: 'heat' },
    ]);
    expect(fixedConditions({ ...DEFAULT_STATE, q: '   ' })).toEqual([]);
    expect(fixedConditions({ ...DEFAULT_STATE, q: 'x'.repeat(300) })[0].value).toBe('x'.repeat(200));
  });

  it('combines everything with AND: advanced first, then title, quick filter, type and the options', () => {
    const state: LibraryState = {
      ...DEFAULT_STATE,
      q: 'lost',
      filter: 'watching',
      type: 'SERIES',
      adv: ADV,
      page: 1,
      size: 25,
      sort: 'seasonCount.desc',
    };
    const option = { field: 'extra', cmp: 'EQ' as const, value: true };
    expect(libraryRequest(state, [option])).toEqual({
      filter: {
        op: 'AND',
        children: [
          ADV,
          { field: 'title', cmp: 'CONTAINS', value: 'lost' },
          { field: 'watchthroughStatus', cmp: 'EQ', value: 'IN_PROGRESS' },
          { field: 'type', cmp: 'EQ', value: 'SERIES' },
          option,
        ],
      },
      sort: [{ field: 'seasonCount', dir: 'DESC' }],
      page: 1,
      size: 25,
    });
  });

  it('an advanced filter alone is still the first child of a root AND', () => {
    expect(libraryRequest({ ...DEFAULT_STATE, adv: ADV }).filter).toEqual({ op: 'AND', children: [ADV] });
  });

  it('Currently watching sorts by the start day unless a sort was picked', () => {
    expect(libraryRequest({ ...DEFAULT_STATE, filter: 'watching' }).sort).toEqual([
      { field: 'watchStarted', dir: 'DESC' },
    ]);
    expect(libraryRequest({ ...DEFAULT_STATE, filter: 'watching', sort: 'title' }).sort).toEqual([
      { field: 'title', dir: 'ASC' },
    ]);
  });

  it('the request positions of the advanced conditions are under filter.children[0]', () => {
    const fields = new Map([TITLE, STATUS, RELEASE_DATE].map((f) => [f.key, f]));
    const date = newCondition(RELEASE_DATE, 'LT', ['2000-01-01']);
    const incomplete = newCondition(STATUS, 'EQ', []);
    const title = newCondition(TITLE, 'CONTAINS', ['a']);
    const built = buildFilter(newGroup('AND', [incomplete, date, newGroup('OR', [title])]), fields, ADVANCED_PATH);
    expect(built.paths.get(`${ADVANCED_PATH}.children[0]`)).toBe(date.id);
    expect(built.paths.get(`${ADVANCED_PATH}.children[1].children[0]`)).toBe(title.id);
    const request = libraryRequest({ ...DEFAULT_STATE, q: 'x', adv: built.filter });
    const root = request.filter as { children: FilterNode[] };
    expect(root.children[0]).toEqual(built.filter);
  });
});

describe('library-query: helpers', () => {
  it('lists the quick filters as All · Watchlist · Watching · Watched', () => {
    expect(QUICK_FILTERS.map((f) => f.label)).toEqual(['All', 'Watchlist', 'Watching', 'Watched']);
    expect(QUICK_FILTERS.map((f) => f.value)).toEqual(['all', 'watchlist', 'watching', 'watched']);
  });

  it('shows Watching only when series are among the types shown', () => {
    expect(watchingShown(null)).toBe(true);
    expect(watchingShown('SERIES')).toBe(true);
    expect(watchingShown('MOVIE')).toBe(false);
  });

  it('counts the conditions of a tree', () => {
    expect(conditionCount(null)).toBe(0);
    expect(conditionCount({ field: 'title', cmp: 'EQ', value: 'x' })).toBe(1);
    expect(
      conditionCount({
        op: 'AND',
        children: [
          { field: 'title', cmp: 'EQ', value: 'x' },
          { op: 'OR', children: [ADV, { field: 'a', cmp: 'HAS_VALUE' }] },
        ],
      }),
    ).toBe(3);
  });

  it('compares trees by content', () => {
    expect(sameFilter(ADV, JSON.parse(JSON.stringify(ADV)))).toBe(true);
    expect(sameFilter(ADV, null)).toBe(false);
    expect(sameFilter(null, null)).toBe(true);
  });
});

describe('library-query: saved search sorts', () => {
  it('maps a saved sort to a preset when it equals one, else to a field sort, else to the default', () => {
    expect(sortKeyOf(undefined)).toBeNull();
    expect(sortKeyOf([])).toBeNull();
    expect(sortKeyOf([{ field: 'title', dir: 'ASC' }])).toBe('title');
    expect(sortKeyOf([{ field: 'releaseDate', dir: 'DESC' }])).toBe('release');
    expect(sortKeyOf([{ field: 'releaseDate', dir: 'ASC' }])).toBe('releaseDate.asc');
    expect(sortKeyOf([{ field: 'title', dir: 'DESC' }])).toBe('title.desc');
    expect(sortKeyOf([{ field: 'watchStarted', dir: 'DESC' }])).toBe('started');
    expect(sortKeyOf([{ field: 'score', dir: 'DESC' }])).toBe('score');
  });
});
