/** Mirrors the backend's cast DTOs (controller/dto/cast, the TMDB cast in controller/dto/tmdb), step 13. */

/**
 * An actor. `pictureUrl` is the picture the user chose (absent = the stand-in); `tmdbProfilePath` is TMDB's profile
 * photo, which the picture input only offers as a preview (decision D3). Only the designated full-build files read
 * anything beyond these properties (docs/architecture.md → "Normal and full build").
 */
export interface Person {
  id: string;
  name: string;
  pictureUrl?: string;
  tmdbPersonId?: number;
  tmdbProfilePath?: string;
}

/** One role of an entry (GET /api/entries/{id}/cast): an actor playing one character. */
export interface CastRole {
  id: string;
  person: Person;
  character?: string;
  voice: boolean;
  /** TMDB's billing order, 0 = first-billed. */
  order?: number;
  /** Series only. */
  episodeCount?: number;
}

/** PATCH /api/entries/{id}/cast/{roleId}: only present properties change; `character: null` removes it. */
export interface CastRoleChange {
  character?: string | null;
  voice?: boolean;
}

/** One TMDB role to pick (the preview and the comparison screen). */
export interface TmdbRole {
  /** Sent back in `EntryRequest.addCast`. */
  tmdbRoleKey: string;
  /** TMDB's character without "(voice)"; absent = none. */
  character?: string;
  /** TMDB's voice suggestion. */
  voice: boolean;
  /** Series only. */
  episodeCount?: number;
}

/** One actor of TMDB's cast with its roles (the first 20 by billing order). */
export interface TmdbCastMember {
  tmdbPersonId: number;
  name: string;
  order?: number;
  roles: TmdbRole[];
}

/** One item of `EntryRequest.addCast`: a ticked TMDB role with the user's character and voice flag. */
export interface CastPick {
  tmdbRoleKey: string;
  character: string | null;
  voice: boolean;
}

/**
 * POST /api/entries/{id}/cast (decision D4): an existing actor by `id` or a new one by `name` (exactly one), the
 * character and the voice flag.
 */
export interface NewRoleRequest {
  person: { id: string } | { name: string };
  character?: string | null;
  voice?: boolean;
}

/** GET /api/people/{id}/entries (decision D1): the actor and every entry the session can see with its roles there. */
export interface PersonEntries<E> {
  person: Person;
  entries: { entry: E; roles: Omit<CastRole, 'person'>[] }[];
}
