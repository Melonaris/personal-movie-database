import { fuzzyFilter, fuzzyMatch, highlightParts } from './fuzzy-match';

describe('fuzzyMatch', () => {
  it('matches the letters in order, ignoring case, and gives their positions', () => {
    expect(fuzzyMatch('cmd', 'Comedy')?.indices).toEqual([0, 2, 4]);
    expect(fuzzyMatch('COM', 'comedy')?.indices).toEqual([0, 1, 2]);
  });

  it('is null when a letter is missing or out of order', () => {
    expect(fuzzyMatch('xyz', 'Comedy')).toBeNull();
    expect(fuzzyMatch('dc', 'Comedy')).toBeNull();
    expect(fuzzyMatch('comedyy', 'Comedy')).toBeNull();
  });

  it('an empty or blank query matches with score 0 and nothing highlighted', () => {
    expect(fuzzyMatch('', 'Comedy')).toEqual({ score: 0, indices: [] });
    expect(fuzzyMatch('   ', 'Comedy')).toEqual({ score: 0, indices: [] });
  });

  it('ignores spaces around the query', () => {
    expect(fuzzyMatch('  com ', 'Comedy')?.indices).toEqual([0, 1, 2]);
  });

  it('prefers consecutive letters over the first possible ones', () => {
    // "ab" in "xaxab": the a at 3 directly before the b beats the a at 1 with a gap
    expect(fuzzyMatch('ab', 'xaxab')?.indices).toEqual([3, 4]);
  });

  it('prefers the start of the text and of words', () => {
    expect(fuzzyMatch('sf', 'sci-fi')?.indices).toEqual([0, 4]);
    expect(fuzzyMatch('nb', 'noir by night')?.indices).toEqual([0, 5]);
  });

  it('scores a start match above one inside a word, and consecutive letters above scattered ones', () => {
    const start = fuzzyMatch('com', 'Comedy')!.score;
    const inside = fuzzyMatch('com', 'sitcom')!.score;
    const scattered = fuzzyMatch('com', 'cozy mood')!.score;
    expect(start).toBeGreaterThan(inside);
    expect(inside).toBeGreaterThan(fuzzyMatch('com', 'xcxoxm')!.score);
    expect(start).toBeGreaterThan(scattered);
  });
});

describe('fuzzyFilter', () => {
  const tags = ['sitcom', 'Comedy', 'cozy mood', 'crime', 'comfort', 'drama'];
  const names = (q: string, limit = 5) => fuzzyFilter(q, tags, (t) => t, limit).map((r) => r.item);

  it('keeps only the matches, best first, then shorter, then by name', () => {
    expect(names('com')).toEqual(['Comedy', 'comfort', 'cozy mood', 'sitcom']);
  });

  it('gives at most `limit` results', () => {
    expect(names('c', 2)).toHaveLength(2);
    expect(names('c', 0)).toEqual([]);
  });

  it('an empty query keeps the order of the items', () => {
    expect(names('', 3)).toEqual(['sitcom', 'Comedy', 'cozy mood']);
  });

  it('nothing when no item matches', () => {
    expect(names('zzz')).toEqual([]);
  });
});

describe('highlightParts', () => {
  it('splits a text into runs of matched and plain letters', () => {
    expect(highlightParts('Comedy', [0, 1, 4])).toEqual([
      { text: 'Co', matched: true },
      { text: 'me', matched: false },
      { text: 'd', matched: true },
      { text: 'y', matched: false },
    ]);
  });

  it('one plain part without matches', () => {
    expect(highlightParts('drama', [])).toEqual([{ text: 'drama', matched: false }]);
  });
});
