import { EntryRequest } from '../models/entry.model';
import { TmdbCompany } from '../models/tmdb.model';
import {
  alreadyCarried,
  companiesOf,
  companyToggled,
  firstOnly,
  isCompanyKey,
  isCompanyTicked,
  sendCompanies,
  tickedCompanies,
} from './company-ticks';

const WARNER: TmdbCompany = { tmdbId: 174, name: 'Warner Bros. Pictures' };
const REGENCY: TmdbCompany = { tmdbId: 508, name: 'Regency Enterprises' };
const FORWARD: TmdbCompany = { tmdbId: 675, name: 'Forward Pass' };
const THREE = [WARNER, REGENCY, FORWARD];

describe('company ticks (step 21)', () => {
  it('knows the two fields and reads their candidates', () => {
    expect(isCompanyKey('studio')).toBe(true);
    expect(isCompanyKey('network')).toBe(true);
    expect(isCompanyKey('genre')).toBe(false);
    const values = { type: 'SERIES' as const, tmdbId: 1396, studios: THREE, networks: [{ tmdbId: 174, name: 'AMC' }] };
    expect(companiesOf(values, 'studio')).toEqual(THREE);
    expect(companiesOf(values, 'network')).toEqual([{ tmdbId: 174, name: 'AMC' }]);
    expect(companiesOf(values, 'genre')).toEqual([]);
    expect(companiesOf(null, 'studio')).toEqual([]);
  });

  it('three candidates: only the first is ticked by default; none: nothing', () => {
    expect(firstOnly(THREE)).toEqual([174]);
    expect(firstOnly([])).toEqual([]);
    expect(firstOnly(undefined)).toEqual([]);
    expect(firstOnly([{ name: 'No id' }, REGENCY])).toEqual([508]);
  });

  it('on the comparison screen starts with the ones the entry has (TMDB id, else name), else the first', () => {
    expect(alreadyCarried(THREE, [{ name: 'forward pass' }, { tmdbId: 508, name: 'Other spelling' }])).toEqual([
      508, 675,
    ]);
    expect(alreadyCarried(THREE, [{ name: 'Someone else' }])).toEqual([174]);
    expect(alreadyCarried(THREE, undefined)).toEqual([174]);
    expect(alreadyCarried([], [{ name: 'x' }])).toEqual([]);
  });

  it('ticks and unticks, and lists the ticked ones in TMDB order', () => {
    let ticked = companyToggled([174], FORWARD, true);
    ticked = companyToggled(ticked, REGENCY, true);
    expect(tickedCompanies(THREE, ticked)).toEqual(THREE);
    ticked = companyToggled(ticked, WARNER, false);
    expect(tickedCompanies(THREE, ticked)).toEqual([REGENCY, FORWARD]);
    expect(isCompanyTicked(WARNER, ticked)).toBe(false);
    expect(isCompanyTicked(FORWARD, ticked)).toBe(true);
    expect(companyToggled(ticked, { name: 'No id' }, true)).toEqual(ticked);
  });

  it('sends the ticked ones by TMDB id instead of names; none ticked sends nothing', () => {
    const request: EntryRequest = { studios: ['Warner Bros. Pictures'], networks: ['AMC'] };
    expect(sendCompanies(request, 'studio', [WARNER, FORWARD])).toEqual({ tmdbStudioIds: [174, 675], networks: ['AMC'] });
    expect(sendCompanies({ networks: ['AMC'] }, 'network', [])).toEqual({});
    expect(sendCompanies({}, 'network', [{ tmdbId: 174, name: 'AMC' }])).toEqual({ tmdbNetworkIds: [174] });
  });
});
