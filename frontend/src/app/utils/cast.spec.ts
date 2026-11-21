import { TEST_CAST } from '../testing/test-tmdb';
import { castRows, episodesText, picksOf, startState } from './cast';

describe('cast utils', () => {
  it('turns the TMDB cast into rows per actor, marking attached roles', () => {
    const actors = castRows(TEST_CAST, ['c1#2']);
    expect(actors.map((a) => a.name)).toEqual(['Peter Sellers', 'Elijah Wood', 'Nobody']);
    expect(actors[0].rows.map((r) => [r.key, r.character, r.attached])).toEqual([
      ['c1#1', 'Mandrake', false],
      ['c1#2', 'Dr. Strangelove', true],
    ]);
    expect(actors[1].rows[0]).toEqual({ key: 'c2', character: 'Wirt', voice: true, episodeCount: 10, attached: false });
    expect(actors[2].rows[0].character).toBe('');
    expect(startState(actors[1].rows[0])).toEqual({ ticked: false, character: 'Wirt', voice: true });
  });

  it('sends only ticked rows that are not attached, the character trimmed and blank as none', () => {
    const actors = castRows(TEST_CAST, ['c1#2']);
    expect(picksOf(actors, {})).toEqual([]);
    expect(
      picksOf(actors, {
        'c1#1': { ticked: true, character: '  Lionel  ', voice: true },
        'c1#2': { ticked: true, character: 'x', voice: false },
        c2: { ticked: false, character: 'Wirt', voice: true },
        c3: { ticked: true, character: '   ', voice: false },
      }),
    ).toEqual([
      { tmdbRoleKey: 'c1#1', character: 'Lionel', voice: true },
      { tmdbRoleKey: 'c3', character: null, voice: false },
    ]);
  });

  it('words episode counts', () => {
    expect(episodesText(1)).toBe('1 episode');
    expect(episodesText(10)).toBe('10 episodes');
  });
});
