import { EntryRequest } from '../models/entry.model';
import { TmdbKeyword } from '../models/tmdb.model';
import {
  KEYWORDS_SHOWN,
  firstTicked,
  isKeywordTicked,
  keywordToggled,
  sendKeywords,
  tickedNames,
} from './keyword-ticks';

/** `n` keywords with ids 1..n named k1..kn. */
function keywords(n: number): TmdbKeyword[] {
  return Array.from({ length: n }, (_, i) => ({ tmdbId: i + 1, name: `k${i + 1}` }));
}

describe('keyword-ticks', () => {
  it('shows and ticks the first 15', () => {
    expect(KEYWORDS_SHOWN).toBe(15);
    expect(firstTicked(keywords(20))).toEqual(keywords(15).map((k) => k.tmdbId));
    expect(firstTicked(keywords(3))).toEqual([1, 2, 3]);
    expect(firstTicked(undefined)).toEqual([]);
  });

  it('ticks and unticks one keyword', () => {
    const [a, b] = keywords(2);
    expect(keywordToggled([1, 2], a, false)).toEqual([2]);
    expect(keywordToggled([2], a, true)).toEqual([2, 1]);
    expect(keywordToggled([1], a, true)).toEqual([1]);
    expect(isKeywordTicked(b, [2])).toBe(true);
    expect(isKeywordTicked(a, [2])).toBe(false);
  });

  it("names the ticked ones in TMDB's order", () => {
    expect(tickedNames(keywords(4), [4, 1, 3])).toEqual(['k1', 'k3', 'k4']);
    expect(tickedNames(undefined, [1])).toEqual([]);
  });

  it('sends the ticked names as addTags, nothing without any', () => {
    expect(sendKeywords({} as EntryRequest, ['heist', 'police']).addTags).toEqual(['heist', 'police']);
    expect('addTags' in sendKeywords({} as EntryRequest, [])).toBe(false);
  });
});
