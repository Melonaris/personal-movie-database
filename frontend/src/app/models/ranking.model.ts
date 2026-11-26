import { EntryType } from './field.model';

/**
 * The entry ranking (step 23, plan.md → Feature 14): rounds of 5 entries the person puts in order. These mirror the
 * DTOs of `/api/ranking`. A round shows only what is needed to judge it: no score, certainty or rating (spec 16.2).
 */

/** One entry of a round: type and year tell remakes apart. */
export interface RankingEntry {
  id: string;
  type: EntryType;
  title: string;
  year?: number;
  posterPath?: string;
}

/** `GET /api/ranking/round`: 5 entries in a random display order, and the token the submit sends back. */
export interface RankingRound {
  token: string;
  entries: RankingEntry[];
}

/** One entry's place, 1 (best) to 5, competition numbering for ties (1, 2, 2, 4, 5). */
export interface RoundPlace {
  entry: string;
  place: number;
}

/** `POST /api/ranking/rounds`. */
export interface RoundSubmission {
  token: string;
  places: RoundPlace[];
}

/** `GET /api/ranking/status`, counted over the session's eligible entries only. */
export interface RankingStatus {
  /** Some eligible entry has fewer than 6 rounds (build-up). */
  needsRounds: boolean;
  /** At least 5 entries are eligible. */
  canRank: boolean;
  /** Eligible entries with 0 rounds. */
  unranked: number;
}
