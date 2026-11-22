import { TEST_CAST, TEST_CAST_ATTACHED } from '../testing/test-tmdb';
import { castRows, choiceOf, episodesText, startState } from './cast';

describe('cast utils', () => {
  it('turns the TMDB cast into rows per actor, marking the roles the server says are attached', () => {
    const actors = castRows(TEST_CAST_ATTACHED);
    expect(actors.map((a) => a.name)).toEqual(['Peter Sellers', 'Elijah Wood', 'Nobody']);
    expect(actors[0].rows.map((r) => [r.key, r.character, r.attached, r.attachedRoleIds])).toEqual([
      ['12446/0', 'Mandrake', true, ['r1']],
      ['12446/1', 'Dr. Strangelove', false, []],
    ]);
    expect(actors[1].rows[0]).toEqual({
      key: '7/0',
      tmdbPersonId: 7,
      tmdbCharacter: 'Wirt',
      character: 'Wirt',
      voice: true,
      episodeCount: 10,
      attached: true,
      attachedRoleIds: ['r2', 'r3'],
    });
    expect(actors[2].rows[0].character).toBe('');
    expect(actors[2].rows[0].tmdbCharacter).toBeNull();
    expect(castRows(TEST_CAST)[0].rows[0].attached).toBe(false);
  });

  it('starts attached rows ticked and the others unticked', () => {
    const [sellers, wood] = castRows(TEST_CAST_ATTACHED);
    expect(startState(sellers.rows[0])).toEqual({ ticked: true, character: 'Mandrake', voice: false });
    expect(startState(sellers.rows[1])).toEqual({ ticked: false, character: 'Dr. Strangelove', voice: false });
    expect(startState(wood.rows[0])).toEqual({ ticked: true, character: 'Wirt', voice: true });
  });

  it('adds ticked rows that are not attached and removes unticked attached ones', () => {
    const actors = castRows(TEST_CAST_ATTACHED);
    expect(choiceOf(actors, {})).toEqual({ addCast: [], removeCast: [] });
    expect(
      choiceOf(actors, {
        '12446/0': { ticked: true, character: 'changed, but attached', voice: true },
        '12446/1': { ticked: true, character: '  Strangelove  ', voice: true },
        '7/0': { ticked: false, character: 'Wirt', voice: true },
        '8/0': { ticked: true, character: '   ', voice: false },
      }),
    ).toEqual({
      addCast: [
        { tmdbPersonId: 12446, tmdbCharacter: 'Dr. Strangelove', character: 'Strangelove', voice: true },
        { tmdbPersonId: 8, tmdbCharacter: null, character: null, voice: false },
      ],
      removeCast: ['r2', 'r3'],
    });
  });

  it('words episode counts', () => {
    expect(episodesText(1)).toBe('1 episode');
    expect(episodesText(10)).toBe('10 episodes');
  });
});
