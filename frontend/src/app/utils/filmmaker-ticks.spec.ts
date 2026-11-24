import { EntryRequest } from '../models/entry.model';
import { TmdbFilmmaker } from '../models/tmdb.model';
import {
  alreadyNamed,
  candidatesOf,
  firstTwo,
  isFilmmakerKey,
  isTicked,
  sendTicked,
  tickedOf,
  toggled,
} from './filmmaker-ticks';

const LANA: TmdbFilmmaker = { tmdbPersonId: 9339, name: 'Lana Wachowski' };
const LILLY: TmdbFilmmaker = { tmdbPersonId: 9340, name: 'Lilly Wachowski' };
const THIRD: TmdbFilmmaker = { tmdbPersonId: 1091, name: 'Third Person' };
const THREE = [LANA, LILLY, THIRD];

describe('filmmaker ticks (step 20)', () => {
  it('knows the two fields and reads their candidates', () => {
    expect(isFilmmakerKey('director')).toBe(true);
    expect(isFilmmakerKey('creator')).toBe(true);
    expect(isFilmmakerKey('composer')).toBe(false);
    const values = { type: 'MOVIE' as const, tmdbId: 603, directors: THREE };
    expect(candidatesOf(values, 'director')).toEqual(THREE);
    expect(candidatesOf(values, 'creator')).toEqual([]);
    expect(candidatesOf(values, 'title')).toEqual([]);
    expect(candidatesOf(null, 'director')).toEqual([]);
  });

  it('ticks at most the first two by default', () => {
    expect(firstTwo(THREE)).toEqual([9339, 9340]);
    expect(firstTwo([LANA])).toEqual([9339]);
    expect(firstTwo([])).toEqual([]);
    expect(firstTwo(undefined)).toEqual([]);
    expect(firstTwo([{ name: 'No id' }, LILLY])).toEqual([9340]);
  });

  it('on the comparison screen starts with the ones the entry names (TMDB id, else name), else the first two', () => {
    expect(alreadyNamed(THREE, [{ name: 'third person' }])).toEqual([1091]);
    expect(alreadyNamed(THREE, [{ tmdbPersonId: 9340, name: 'Other spelling' }])).toEqual([9340]);
    expect(alreadyNamed(THREE, [{ tmdbPersonId: 1, name: 'Lana Wachowski' }])).toEqual([9339, 9340]);
    expect(alreadyNamed(THREE, [])).toEqual([9339, 9340]);
    expect(alreadyNamed(undefined, undefined)).toEqual([]);
  });

  it('keeps TMDB order whatever order they were ticked in', () => {
    let ticked = toggled([], THIRD, true);
    ticked = toggled(ticked, LANA, true);
    expect(ticked).toEqual([1091, 9339]);
    expect(tickedOf(THREE, ticked)).toEqual([LANA, THIRD]);
    expect(isTicked(LANA, ticked)).toBe(true);
    expect(isTicked(LILLY, ticked)).toBe(false);
    expect(toggled(ticked, LANA, false)).toEqual([1091]);
    expect(toggled(ticked, { name: 'No id' }, true)).toEqual([1091, 9339]);
  });

  it('sends the ticked ones by TMDB person id instead of names; none ticked sends nothing', () => {
    const request: EntryRequest = { directors: ['Lana Wachowski'], title: 'x' };
    expect(sendTicked(request, 'director', [LANA, LILLY])).toEqual({ title: 'x', tmdbDirectorIds: [9339, 9340] });
    expect(sendTicked({ creators: ['A'] }, 'creator', [])).toEqual({});
  });
});
