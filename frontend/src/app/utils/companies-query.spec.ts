import {
  DEFAULT_COMPANIES_STATE,
  companiesRequest,
  companyCountText,
  companyEntriesText,
  companyLibraryParams,
  parseCompaniesParams,
  toCompaniesParams,
} from './companies-query';

const params = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });

describe('companies query', () => {
  it('reads the URL, with the defaults for anything missing or unreadable', () => {
    expect(parseCompaniesParams(params({}))).toEqual(DEFAULT_COMPANIES_STATE);
    expect(parseCompaniesParams(params({ kind: 'movies', q: '  ', sort: 'sideways' }))).toEqual(DEFAULT_COMPANIES_STATE);
    expect(parseCompaniesParams(params({ kind: 'networks', q: 'hb', sort: 'entries' }))).toEqual({
      kind: 'network',
      q: 'hb',
      sort: 'entries',
    });
  });

  it('writes only what is not the default', () => {
    expect(toCompaniesParams(DEFAULT_COMPANIES_STATE)).toEqual({});
    expect(toCompaniesParams({ kind: 'network', q: ' hb ', sort: 'entries' })).toEqual({
      kind: 'networks',
      q: 'hb',
      sort: 'entries',
    });
  });

  it('builds the request: trimmed text, blank text is no filter', () => {
    expect(companiesRequest({ kind: 'studio', q: '   ', sort: 'name' })).toEqual({});
    expect(companiesRequest({ kind: 'network', q: ' Hb ', sort: 'entries' })).toEqual({ q: 'Hb', sort: 'entries' });
  });

  it('says the counts in words', () => {
    expect(companyCountText('studio', 1)).toBe('1 studio');
    expect(companyCountText('studio', 0)).toBe('0 studios');
    expect(companyCountText('network', 1)).toBe('1 network');
    expect(companyCountText('network', 23)).toBe('23 networks');
    expect(companyEntriesText(1)).toBe('1 entry');
    expect(companyEntriesText(12)).toBe('12 entries');
  });

  it('links to the library with the same filter the entry page uses', () => {
    expect(companyLibraryParams('studio', 'A24')).toEqual({
      adv: JSON.stringify({ field: 'studio', cmp: 'IN', value: ['A24'] }),
    });
    expect(companyLibraryParams('network', 'HBO')).toEqual({
      adv: JSON.stringify({ field: 'network', cmp: 'IN', value: ['HBO'] }),
    });
  });
});
