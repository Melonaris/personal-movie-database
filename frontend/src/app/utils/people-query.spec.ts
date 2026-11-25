import {
  DEFAULT_PEOPLE_STATE,
  entriesText,
  latestText,
  parsePeopleParams,
  peopleRequest,
  peopleViewParam,
  samePeopleRequest,
  toPeopleParams,
} from './people-query';

const params = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });

describe('people-query', () => {
  it('reads the defaults from an empty URL and writes none of them', () => {
    expect(parsePeopleParams(params({}))).toEqual(DEFAULT_PEOPLE_STATE);
    expect(toPeopleParams(DEFAULT_PEOPLE_STATE)).toEqual({});
    expect(toPeopleParams({ ...DEFAULT_PEOPLE_STATE, sort: 'name', size: 25, page: 0, view: 'list' })).toEqual({});
  });

  it('round-trips every parameter through the URL', () => {
    const url = { q: 'kil', sort: 'entries', nopicture: '1', page: '2', size: '50', view: 'cards' };
    const state = parsePeopleParams(params(url));
    expect(state).toEqual({ q: 'kil', sort: 'entries', noPicture: true, page: 1, size: 50, view: 'cards' });
    expect(toPeopleParams(state)).toEqual(url);
  });

  it('ignores unreadable parameters', () => {
    const state = parsePeopleParams(
      params({ q: '   ', sort: 'newest', nopicture: 'yes', page: '0', size: '9999', view: 'grid' }),
    );
    expect(state).toEqual(DEFAULT_PEOPLE_STATE);
    expect(parsePeopleParams(params({ page: 'x', size: '-3' }))).toEqual(DEFAULT_PEOPLE_STATE);
    expect(peopleViewParam(params({}))).toBeNull();
    expect(peopleViewParam(params({ view: 'list' }))).toBe('list');
  });

  it('writes the name text trimmed', () => {
    expect(toPeopleParams({ ...DEFAULT_PEOPLE_STATE, q: '  Val ' })).toEqual({ q: 'Val' });
  });

  it('turns a state into the request without the view and without defaults', () => {
    expect(peopleRequest(DEFAULT_PEOPLE_STATE)).toEqual({ page: 0, size: 25 });
    expect(peopleRequest({ q: ' Val ', sort: 'entries', noPicture: true, page: 2, size: 100, view: 'cards' })).toEqual({
      q: 'Val',
      sort: 'entries',
      noPicture: true,
      page: 2,
      size: 100,
    });
    expect(peopleRequest({ ...DEFAULT_PEOPLE_STATE, q: 'x'.repeat(300) }).q).toHaveLength(200);
  });

  it('compares two states by their request only', () => {
    expect(samePeopleRequest(DEFAULT_PEOPLE_STATE, { ...DEFAULT_PEOPLE_STATE, view: 'cards' })).toBe(true);
    expect(samePeopleRequest({ ...DEFAULT_PEOPLE_STATE, q: 'a ' }, { ...DEFAULT_PEOPLE_STATE, q: 'a' })).toBe(true);
    expect(samePeopleRequest(DEFAULT_PEOPLE_STATE, { ...DEFAULT_PEOPLE_STATE, sort: 'entries' })).toBe(false);
    expect(samePeopleRequest(DEFAULT_PEOPLE_STATE, { ...DEFAULT_PEOPLE_STATE, noPicture: true })).toBe(false);
    expect(samePeopleRequest(DEFAULT_PEOPLE_STATE, { ...DEFAULT_PEOPLE_STATE, page: 1 })).toBe(false);
  });

  it('counts entries in words', () => {
    expect(entriesText(1)).toBe('1 entry');
    expect(entriesText(12)).toBe('12 entries');
    expect(entriesText(0)).toBe('0 entries');
  });

  it('writes the latest line with the year, or without when the date is unknown', () => {
    expect(latestText({ id: '1', title: 'Dune: Part Two', releaseDate: '2024-03-01' })).toBe(
      'Latest: Dune: Part Two (2024)',
    );
    expect(latestText({ id: '1', title: 'Untitled' })).toBe('Latest: Untitled');
  });
});
