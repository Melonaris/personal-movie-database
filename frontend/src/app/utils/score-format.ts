import { Entry } from '../models/entry.model';

/**
 * The ranking's score as the app shows it (step 23.8, plan.md → Feature 14 "Display", ranking-spec 8 and 16.1): one
 * decimal, the certainty with its label and the likely range on demand. No rank numbers, ratings, RD or round counts.
 */

/** What an entry response carries of the ranking. */
export type ScoredEntry = Pick<Entry, 'score' | 'certainty' | 'scoreRange' | 'unranked'>;

/** The words for a certainty (ranking-spec 8.1): below 60 % provisional, 60 to 80 % fairly settled, above settled. */
export type CertaintyLabel = 'provisional' | 'fairly settled' | 'settled';

/** The lowest and the highest score text: the score lies between 1 and 10 and never reaches either (Feature 14 "Score"). */
const LOWEST_TEXT = 1.1;
const HIGHEST_TEXT = 9.9;

/** A score with one decimal ("7.4"), kept within "1.1" to "9.9", so one decimal never shows an end it can't reach. */
export function scoreText(score: number): string {
  const shown = Number(score.toFixed(1));
  return Math.min(HIGHEST_TEXT, Math.max(LOWEST_TEXT, shown)).toFixed(1);
}

export function certaintyLabel(certainty: number): CertaintyLabel {
  return certainty < 60 ? 'provisional' : certainty <= 80 ? 'fairly settled' : 'settled';
}

/** "Certainty 78 % (fairly settled)"; the percent sign stays on the number's line. */
export function certaintyText(certainty: number): string {
  return `Certainty ${certainty} % (${certaintyLabel(certainty)})`;
}

/**
 * What the score's popover says, one line each: "Score 7.4", "Certainty 78 % (fairly settled)", "Likely between 6.9
 * and 7.8". Empty for an entry without a score (unranked or no watch history: no certainty, spec 16.1).
 */
export function scoreDetails(entry: ScoredEntry): string[] {
  if (entry.score === undefined || entry.score === null) return [];
  const lines = [`Score ${scoreText(entry.score)}`];
  if (entry.certainty !== undefined && entry.certainty !== null) lines.push(certaintyText(entry.certainty));
  if (entry.scoreRange) {
    lines.push(`Likely between ${scoreText(entry.scoreRange.low)} and ${scoreText(entry.scoreRange.high)}`);
  }
  return lines;
}

/**
 * Whether the entry takes part in the ranking (it has watch history and isn't in the trash): the responses then carry
 * a score or `unranked`, and nothing otherwise (step 23.5).
 */
export function isRankable(entry: ScoredEntry): boolean {
  return (entry.score !== undefined && entry.score !== null) || entry.unranked === true;
}
