import { CastPick, TmdbCastMember } from '../models/cast.model';

/** What the user chose for one TMDB role in the cast picker. */
export interface PickState {
  ticked: boolean;
  character: string;
  voice: boolean;
}

/** One row of the cast picker: a TMDB role of an actor. */
export interface CastPickRow {
  key: string;
  /** TMDB's character (the input starts from it). */
  character: string;
  /** TMDB's voice suggestion. */
  voice: boolean;
  episodeCount?: number;
  /** The entry already has this role (the comparison screen). */
  attached: boolean;
}

/** One actor of the cast picker with its rows. */
export interface CastPickActor {
  tmdbPersonId: number;
  name: string;
  rows: CastPickRow[];
}

/** The picker's actors and rows, in TMDB's billing order; `attached` holds the entry's role keys. */
export function castRows(cast: readonly TmdbCastMember[], attached: readonly string[] = []): CastPickActor[] {
  const done = new Set(attached);
  return cast.map((member) => ({
    tmdbPersonId: member.tmdbPersonId,
    name: member.name,
    rows: member.roles.map((role) => ({
      key: role.tmdbRoleKey,
      character: role.character ?? '',
      voice: role.voice,
      episodeCount: role.episodeCount,
      attached: done.has(role.tmdbRoleKey),
    })),
  }));
}

/** The state a row starts from: not ticked, TMDB's character and voice suggestion. */
export function startState(row: CastPickRow): PickState {
  return { ticked: false, character: row.character, voice: row.voice };
}

/**
 * The ticked rows as `addCast` items, in the picker's order: the character trimmed (blank = none), the voice flag as
 * chosen. Attached rows are never sent.
 */
export function picksOf(actors: readonly CastPickActor[], state: Readonly<Record<string, PickState>>): CastPick[] {
  const picks: CastPick[] = [];
  for (const actor of actors) {
    for (const row of actor.rows) {
      const s = state[row.key];
      if (s?.ticked && !row.attached) {
        const character = s.character.trim();
        picks.push({ tmdbRoleKey: row.key, character: character || null, voice: s.voice });
      }
    }
  }
  return picks;
}

/** "1 episode", "8 episodes". */
export function episodesText(count: number): string {
  return count === 1 ? '1 episode' : `${count} episodes`;
}
