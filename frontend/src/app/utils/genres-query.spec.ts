import {
  DEFAULT_GENRES_STATE,
  genreCountText,
  genreEntriesText,
  genreLibraryParams,
  genresRequest,
  parseGenresParams,
  toGenresParams,
} from './genres-query';

const params = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });

describe('genres query', () => {
  it('reads the URL, with the defaults for anything missing or unreadable', () => {
    expect(parseGenresParams(params({}))).toEqual(DEFAULT_GENRES_STATE);
    expect(parseGenresParams(params({ q: '  ', sort: 'sideways' }))).toEqual({ q: '', sort: 'name' });
    expect(parseGenresParams(params({ q: 'dra', sort: 'entries' }))).toEqual({ q: 'dra', sort: 'entries' });
  });

  it('writes only what is not the default', () => {
    expect(toGenresParams(DEFAULT_GENRES_STATE)).toEqual({});
    expect(toGenresParams({ q: ' dra ', sort: 'entries' })).toEqual({ q: 'dra', sort: 'entries' });
  });

  it('builds the request: trimmed text, blank text is no filter', () => {
    expect(genresRequest({ q: '   ', sort: 'name' })).toEqual({});
    expect(genresRequest({ q: ' Dra ', sort: 'entries' })).toEqual({ q: 'Dra', sort: 'entries' });
  });

  it('says the counts in words', () => {
    expect(genreCountText(1)).toBe('1 genre');
    expect(genreCountText(0)).toBe('0 genres');
    expect(genreCountText(23)).toBe('23 genres');
    expect(genreEntriesText(1)).toBe('1 entry');
    expect(genreEntriesText(12)).toBe('12 entries');
  });

  it('links to the library with the same genre filter the entry page uses', () => {
    expect(genreLibraryParams('Drama')).toEqual({
      adv: JSON.stringify({ field: 'genre', cmp: 'IN', value: ['Drama'] }),
    });
  });
});
