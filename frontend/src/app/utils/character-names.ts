import { CastRole } from '../models/cast.model';

/**
 * When two character texts name the same character: the frontend copy of the backend's `service/CharacterNames`
 * (review R60, plan.md → Feature 5), for decision D4's duplicate dialog (the user's follow-up of 2026-11-22). Ignoring
 * case and extra spaces (leading, trailing, runs inside); no character (absent or blank) equals only no character.
 *
 * It copies Java exactly, so both sides agree on odd input too: `String.strip()` removes `Character.isWhitespace`
 * characters (not the non-breaking spaces U+00A0, U+2007, U+202F), and the runs inside are Java's ASCII `\s`.
 * The cases are shared with `CharacterNamesTest.SHARED_CASES` (backend); change both together.
 */
const JAVA_WHITESPACE = '[\\t\\n\\u000B\\f\\r\\u001C-\\u001F \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]';
const STRIP = new RegExp(`^${JAVA_WHITESPACE}+|${JAVA_WHITESPACE}+$`, 'g');
const INNER_RUNS = /[ \t\n\u000B\f\r]+/g;

/** The comparison form of a character text: stripped, whitespace runs as one space, lower case; '' for none. */
export function characterKey(character: string | null | undefined): string {
  return character == null ? '' : character.replace(STRIP, '').replace(INNER_RUNS, ' ').toLowerCase();
}

/** Whether the two texts name the same character. */
export function sameCharacter(a: string | null | undefined, b: string | null | undefined): boolean {
  return characterKey(a) === characterKey(b);
}

/** The role of `roles` that is this actor (by id) with this character, if the entry already has one (D4). */
export function existingRole(
  roles: readonly CastRole[],
  personId: string,
  character: string | null | undefined,
): CastRole | undefined {
  return roles.find((r) => r.person.id === personId && sameCharacter(r.character, character));
}
