import { CastChoice, CastPick, CastRole, Person, TmdbCastMember } from '../models/cast.model';

/** What the user chose for one TMDB role in the cast picker. */
export interface PickState {
  ticked: boolean;
  character: string;
  voice: boolean;
}

/** One row of the cast picker: a TMDB role of an actor. */
export interface CastPickRow {
  /** The row's key in the picker (`<tmdbPersonId>/<position>`); never sent. */
  key: string;
  tmdbPersonId: number;
  /** TMDB's character as the server sent it (null = none); sent back as `CastPick.tmdbCharacter`. */
  tmdbCharacter: string | null;
  /** TMDB's character (the input starts from it). */
  character: string;
  /** TMDB's voice suggestion. */
  voice: boolean;
  episodeCount?: number;
  /** The entry already has this role (the comparison screen; the server decides, review R60). */
  attached: boolean;
  /** The ids of the entry's roles that are this TMDB role; unticking the row removes them on save. */
  attachedRoleIds: string[];
}

/** One actor of the cast picker with its rows. */
export interface CastPickActor {
  tmdbPersonId: number;
  name: string;
  /** TMDB's photo path (step 18, U9), absent without one. */
  profilePath?: string;
  rows: CastPickRow[];
}

/** The picker's actors and rows, in TMDB's billing order; a role with `attachedRoleIds` is attached. */
export function castRows(cast: readonly TmdbCastMember[]): CastPickActor[] {
  return cast.map((member) => ({
    tmdbPersonId: member.tmdbPersonId,
    name: member.name,
    profilePath: member.profilePath,
    rows: member.roles.map((role, i) => ({
      key: `${member.tmdbPersonId}/${i}`,
      tmdbPersonId: member.tmdbPersonId,
      tmdbCharacter: role.character ?? null,
      character: role.character ?? '',
      voice: role.voice,
      episodeCount: role.episodeCount,
      attached: (role.attachedRoleIds?.length ?? 0) > 0,
      attachedRoleIds: role.attachedRoleIds ?? [],
    })),
  }));
}

/** The state a row starts from: ticked when attached, TMDB's character and voice suggestion. */
export function startState(row: CastPickRow): PickState {
  return { ticked: row.attached, character: row.character, voice: row.voice };
}

/**
 * What the rows' states mean for the save, in the picker's order: ticked rows that are not attached become `addCast`
 * items (the character trimmed, blank = none; the voice flag as chosen), unticked attached rows `removeCast` ids.
 * Attached rows that stay ticked change nothing.
 */
export function choiceOf(actors: readonly CastPickActor[], state: Readonly<Record<string, PickState>>): CastChoice {
  const addCast: CastPick[] = [];
  const removeCast: string[] = [];
  for (const actor of actors) {
    for (const row of actor.rows) {
      const s = state[row.key] ?? startState(row);
      if (row.attached && !s.ticked) {
        removeCast.push(...row.attachedRoleIds);
      } else if (!row.attached && s.ticked) {
        const character = s.character.trim();
        addCast.push({
          tmdbPersonId: row.tmdbPersonId,
          tmdbCharacter: row.tmdbCharacter,
          character: character || null,
          voice: s.voice,
        });
      }
    }
  }
  return { addCast, removeCast };
}

/** "1 episode", "8 episodes". */
export function episodesText(count: number): string {
  return count === 1 ? '1 episode' : `${count} episodes`;
}

/** One actor of the entry's cast with all their roles on it (step 30). */
export interface CastActorGroup {
  person: Person;
  /** The actor's roles, in the server's order. */
  roles: CastRole[];
}

/**
 * Groups the entry's roles by actor (`person.id` only; plan.md Feature 22 D2). A group sits where its actor's first
 * role sits in `roles` (the server's billing order) and keeps its roles in that order. The person of a group is the
 * first role's.
 */
export function groupRolesByActor(roles: readonly CastRole[]): CastActorGroup[] {
  const groups = new Map<string, CastActorGroup>();
  for (const role of roles) {
    const group = groups.get(role.person.id);
    if (group) {
      group.roles.push(role);
    } else {
      groups.set(role.person.id, { person: role.person, roles: [role] });
    }
  }
  return [...groups.values()];
}
