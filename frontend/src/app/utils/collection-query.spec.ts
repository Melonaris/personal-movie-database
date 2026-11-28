import {
  CollectionState,
  entriesRequest,
  parseCollectionParams,
  parseVia,
  showsCollections,
  showsEntries,
  toCollectionParams,
} from './collection-query';

const params = (q: Record<string, string>) => ({ get: (k: string) => q[k] ?? null });

describe('collection-query', () => {
  it('reads the defaults from an empty URL', () => {
    expect(parseCollectionParams(params({}))).toEqual({ show: 'all', page: 0, size: 25, view: 'list', via: [], add: null });
  });

  it('reads every parameter and ignores unreadable ones', () => {
    expect(parseCollectionParams(params({ show: 'movies', page: '3', size: '50', view: 'cards', via: 'a,b', add: 'collections' }))).toEqual({
      show: 'movies',
      page: 2,
      size: 50,
      view: 'cards',
      via: ['a', 'b'],
      add: 'collections',
    });
    expect(parseCollectionParams(params({ show: 'x', page: '0', size: '7', view: 'grid' }))).toEqual({
      show: 'all',
      page: 0,
      size: 25,
      view: 'list',
      via: [],
      add: null,
    });
  });

  it('takes the remembered view when the URL names none, and the URL wins', () => {
    expect(parseCollectionParams(params({}), 'cards').view).toBe('cards');
    expect(parseCollectionParams(params({ view: 'list' }), 'cards').view).toBe('list');
  });

  it('writes no defaults and round-trips the rest', () => {
    const state: CollectionState = { show: 'series', page: 1, size: 100, view: 'cards', via: ['a', 'b'], add: 'entries' };
    expect(toCollectionParams({ show: 'all', page: 0, size: 25, view: 'list', via: [], add: null })).toEqual({});
    expect(toCollectionParams(state)).toEqual({ show: 'series', page: '2', size: '100', view: 'cards', via: 'a,b', add: 'entries' });
    expect(parseCollectionParams(params(toCollectionParams(state)))).toEqual(state);
  });

  it('keeps at most the last 20 steps of via and drops empty ones', () => {
    const ids = Array.from({ length: 25 }, (_, i) => `c${i}`);
    expect(parseVia(ids.join(','))).toEqual(ids.slice(5));
    expect(parseVia('a,,b, ')).toEqual(['a', 'b']);
    expect(parseVia(null)).toEqual([]);
  });

  it('says which blocks a Show choice lists', () => {
    expect(showsCollections('all')).toBe(true);
    expect(showsCollections('collections')).toBe(true);
    expect(showsCollections('movies')).toBe(false);
    expect(showsEntries('collections')).toBe(false);
    expect(showsEntries('series')).toBe(true);
  });

  it('builds the entries request: Movies and Series send the type', () => {
    const base: CollectionState = { show: 'all', page: 1, size: 50, view: 'list', via: [], add: null };
    expect(entriesRequest(base)).toEqual({ page: 1, size: 50 });
    expect(entriesRequest({ ...base, show: 'movies' })).toEqual({ page: 1, size: 50, type: 'MOVIE' });
    expect(entriesRequest({ ...base, show: 'series' })).toEqual({ page: 1, size: 50, type: 'SERIES' });
    expect(entriesRequest({ ...base, show: 'entries' })).toEqual({ page: 1, size: 50 });
  });

  it('step 28.16: add names the part of Fill; the old add=1 is entries, anything else closed', () => {
    expect(parseCollectionParams(params({ add: 'entries' })).add).toBe('entries');
    expect(parseCollectionParams(params({ add: '1' })).add).toBe('entries');
    expect(parseCollectionParams(params({ add: 'collections' })).add).toBe('collections');
    expect(parseCollectionParams(params({ add: 'x' })).add).toBeNull();
  });
});
