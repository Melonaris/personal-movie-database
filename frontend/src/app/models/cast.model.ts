/** Mirrors the backend's cast DTOs (controller/dto/cast, the TMDB cast in controller/dto/tmdb), step 13. */

/**
 * An actor. `pictureUrl` is the picture the user chose (absent = the stand-in); `tmdbProfilePath` is TMDB's profile
 * photo, which the picture input only offers as a preview (decision D3). `pictureUnknown` (step 25, only sent when
 * true): the picture was left empty on purpose ("Leave empty" on an actor picture task). Only the designated
 * full-build files read anything beyond these properties (docs/architecture.md → "Normal and full build").
 */
export interface Person {
  id: string;
  name: string;
  pictureUrl?: string;
  tmdbPersonId?: number;
  tmdbProfilePath?: string;
  pictureUnknown?: boolean;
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

/**
 * One TMDB role to pick (the preview and the comparison screen). A TMDB role is its actor and its character (review
 * R60): the character goes back as `CastPick.tmdbCharacter`.
 */
export interface TmdbRole {
  /** TMDB's character without "(voice)"; absent = none. */
  character?: string;
  /** TMDB's voice suggestion. */
  voice: boolean;
  /** Series only. */
  episodeCount?: number;
  /**
   * The comparison screen only: the ids of the entry's roles that are this TMDB role (the server decides: same actor,
   * same character ignoring case and extra spaces). Absent = not attached.
   */
  attachedRoleIds?: string[];
}

/**
 * One actor of TMDB's cast with its roles (the first 20 by billing order). `profilePath` (step 18, U9): TMDB's photo
 * path, absent when TMDB has none.
 */
export interface TmdbCastMember {
  tmdbPersonId: number;
  name: string;
  order?: number;
  profilePath?: string;
  roles: TmdbRole[];
}

/**
 * One item of `EntryRequest.addCast`: a ticked TMDB role (its actor's TMDB person id and TMDB's character, null =
 * none) with the user's character and voice flag.
 */
export interface CastPick {
  tmdbPersonId: number;
  tmdbCharacter: string | null;
  character: string | null;
  voice: boolean;
}

/**
 * What the cast picker's ticks mean for the save: the newly ticked roles (`EntryRequest.addCast`) and the ids of the
 * attached roles that were unticked (`EntryRequest.removeCast`, the comparison screen only).
 */
export interface CastChoice {
  addCast: CastPick[];
  removeCast: string[];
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

/** An actor's newest entry on the Actors page (step 22): "Latest: <title> (<year>)"; no release date when unknown. */
export interface LatestEntry {
  id: string;
  title: string;
  releaseDate?: string;
}

/**
 * One actor of the Actors page (GET /api/people/browse, step 22): the actor, the number of entries the session can
 * see with a role of it, and the newest of them (absent when none).
 */
export interface PersonListItem {
  person: Person;
  entryCount: number;
  latest?: LatestEntry;
}

/**
 * One actor picture task (GET /api/people/picture-tasks, step 25): an actor with a role on an entry the session can
 * see, without a picture and not marked as left empty, with the number of those entries.
 */
export interface PictureTask {
  person: Person;
  entryCount: number;
}

/** The Actors page's request (GET /api/people/browse): name filter, sort, the No picture yet filter, paging. */
export interface PeopleRequest {
  q?: string;
  sort?: 'name' | 'entries';
  noPicture?: boolean;
  page: number;
  size: number;
}
