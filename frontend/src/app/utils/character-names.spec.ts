import { CastRole } from '../models/cast.model';
import { characterKey, existingRole, sameCharacter } from './character-names';

describe('character names', () => {
  /** The same list as the backend's `CharacterNamesTest.SHARED_CASES`; change both together. */
  const SHARED_CASES: [string | null, string | null, boolean][] = [
    ['Lady Macbeth', ' lady  macbeth ', true],
    ['Lady Macbeth', 'LADY\tMACBETH', true],
    ['Lady Macbeth', 'Lady\nMacbeth', true],
    [' x', 'X', true],
    ['Lady Macbeth', 'Lady Macduff', false],
    ['Dr. Strangelove', 'Dr Strangelove', false],
    ['Hanna', 'Hanna (voice)', false],
    [null, '', true],
    [null, '   ', true],
    ['', '\t', true],
    [null, 'x', false],
    [' ', 'x', false],
    [' x', 'x', true],
    ['x ', 'x', false],
  ];

  it.each(SHARED_CASES)('"%s" and "%s": same is %s (like the backend)', (a, b, same) => {
    expect(sameCharacter(a, b)).toBe(same);
    expect(sameCharacter(b, a)).toBe(same);
  });

  it('absent is no character', () => {
    expect(characterKey(undefined)).toBe('');
    expect(sameCharacter(undefined, ' ')).toBe(true);
  });

  describe('existingRole', () => {
    const roles: CastRole[] = [
      { id: 'r1', person: { id: 'p1', name: 'Peter Sellers' }, character: 'Group Capt. Lionel Mandrake', voice: false },
      { id: 'r2', person: { id: 'p1', name: 'Peter Sellers' }, voice: false },
      { id: 'r3', person: { id: 'p2', name: 'George C. Scott' }, character: 'Gen. Buck Turgidson', voice: false },
    ];

    it('finds the same actor with the same character, ignoring case and extra spaces', () => {
      expect(existingRole(roles, 'p1', ' group capt.  LIONEL mandrake')?.id).toBe('r1');
      expect(existingRole(roles, 'p1', null)?.id).toBe('r2');
      expect(existingRole(roles, 'p1', '  ')?.id).toBe('r2');
    });

    it('another character or another actor is no duplicate', () => {
      expect(existingRole(roles, 'p1', 'Dr. Strangelove')).toBeUndefined();
      expect(existingRole(roles, 'p2', 'Group Capt. Lionel Mandrake')).toBeUndefined();
      expect(existingRole(roles, 'p2', null)).toBeUndefined();
      expect(existingRole([], 'p1', null)).toBeUndefined();
    });
  });
});
