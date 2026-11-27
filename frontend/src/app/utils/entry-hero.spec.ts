import { Entry } from '../models/entry.model';
import { normalEntry } from '../testing/test-entries';
import { heroMeta, shownInHero } from './entry-hero';

describe('entry hero utils (step 26)', () => {
  const series = (over: Partial<Entry>): Entry => ({
    ...normalEntry('s1', 'Lost'),
    type: 'SERIES',
    runtimeMinutes: undefined,
    ...over,
  });

  it('the hero shows the known overview, runtime, seasons and status; anything else keeps its row', () => {
    const e = normalEntry('e1', 'Heat');
    expect(shownInHero(e, 'runtimeMinutes')).toBe(true);
    expect(shownInHero(e, 'status')).toBe(true);
    // missing (needs input) and unknown values stay rows; the release date is a row although its year is shown
    expect(shownInHero(e, 'description')).toBe(false);
    expect(shownInHero({ ...e, fieldStates: { ...e.fieldStates, runtimeMinutes: 'UNKNOWN' } }, 'runtimeMinutes')).toBe(false);
    expect(shownInHero(e, 'releaseDate')).toBe(false);
    expect(shownInHero(e, 'originalTitle')).toBe(false);
  });

  it('a movie: the year and the runtime', () => {
    expect(heroMeta(normalEntry('e1', 'Heat'))).toEqual([
      { key: null, text: '1995' },
      { key: 'runtimeMinutes', text: '2 h 50 min' },
    ]);
    expect(heroMeta({ ...normalEntry('e1', 'Heat'), releaseDate: undefined, runtimeMinutes: undefined })).toEqual([]);
  });

  it('a series: the year and the seasons, "1 season" for one', () => {
    const states = { ...normalEntry('x', 'x').fieldStates, seasonCount: 'KNOWN' as const };
    expect(heroMeta(series({ seasonCount: 6, fieldStates: states }))).toEqual([
      { key: null, text: '1995' },
      { key: 'seasonCount', text: '6 seasons' },
    ]);
    expect(heroMeta(series({ seasonCount: 1, fieldStates: states }))[1].text).toBe('1 season');
    expect(heroMeta(series({ seasonCount: undefined }))).toEqual([{ key: null, text: '1995' }]);
  });
});
