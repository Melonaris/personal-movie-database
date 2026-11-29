import { TEST_CAST, TEST_CAST_ATTACHED } from '../testing/test-tmdb';
import { CastRole } from '../models/cast.model';
import { castRows, choiceOf, episodesText, groupRolesByActor, startState } from './cast';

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

  describe('groupRolesByActor', () => {
    const a = { id: 'a', name: 'Anna' };
    const b = { id: 'b', name: 'Ben' };
    const role = (id: string, person: { id: string; name: string }, character?: string): CastRole => ({
      id,
      person,
      character,
      voice: false,
    });

    it('returns no groups for no roles', () => {
      expect(groupRolesByActor([])).toEqual([]);
    });

    it('keeps single roles as single-role groups, in order', () => {
      const roles = [role('r1', a, 'X'), role('r2', b, 'Y')];
      expect(groupRolesByActor(roles)).toEqual([
        { person: a, roles: [roles[0]] },
        { person: b, roles: [roles[1]] },
      ]);
    });

    it("puts an actor's roles in one group at the first role's place, also with another actor between", () => {
      const roles = [role('r1', a, 'X'), role('r2', b, 'Y'), role('r3', a, 'Z'), role('r4', a)];
      const groups = groupRolesByActor(roles);
      expect(groups.map((g) => g.person.id)).toEqual(['a', 'b']);
      expect(groups[0].roles.map((r) => r.id)).toEqual(['r1', 'r3', 'r4']);
      expect(groups[1].roles.map((r) => r.id)).toEqual(['r2']);
    });

    it('groups by person id only: the same name with another id stays apart', () => {
      const other = { id: 'c', name: 'Anna' };
      const withTmdb = { id: 'd', name: 'Anna', tmdbPersonId: 5 };
      const groups = groupRolesByActor([role('r1', a), role('r2', other), role('r3', withTmdb), role('r4', a)]);
      expect(groups.map((g) => g.roles.map((r) => r.id))).toEqual([['r1', 'r4'], ['r2'], ['r3']]);
    });
  });
});
